package com.binlab.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;
import java.util.NavigableMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FileSaveManager {

    public interface Callback {
        void onProgress(String status);
        void onSuccess(String backupFileName);
        void onError(String message);
    }

    private static final int BUFFER_SIZE = 65536;
    private static final int MAX_BACKUPS = 5;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled = false;

    public void saveWithBackupAsync(
            Context context,
            final File sourceCacheFile,
            final String displayName,
            final Uri destUri,
            final NavigableMap<Long, Byte> editsSnapshot,
            final Callback callback
    ) {
        final Context appContext = context.getApplicationContext();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    postProgress(callback, "Creating automatic backup...");
                    File backupFile = createBackup(appContext, sourceCacheFile, displayName);

                    postProgress(callback, "Writing patched file...");
                    writePatchedFile(appContext, sourceCacheFile, destUri, editsSnapshot, callback);

                    final String backupName = backupFile.getName();
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onSuccess(backupName);
                        }
                    });
                } catch (final IOException e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onError("Save failed: " + e.getMessage());
                        }
                    });
                }
            }
        });
    }

    private File createBackup(Context appContext, File sourceCacheFile, String displayName) throws IOException {
        File backupDir = new File(appContext.getFilesDir(), "backups");
        if (!backupDir.exists() && !backupDir.mkdirs()) {
            throw new IOException("Cannot create backup folder.");
        }
        pruneOldBackups(backupDir);

        String safeBase = displayName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safeBase.isEmpty()) {
            safeBase = "binary.bin";
        }
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        File backupFile = new File(backupDir, safeBase + "_" + stamp + ".bak");

        byte[] buffer = new byte[BUFFER_SIZE];
        try (FileInputStream in = new FileInputStream(sourceCacheFile);
             FileOutputStream out = new FileOutputStream(backupFile)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (cancelled) {
                    throw new IOException("Cancelled");
                }
                out.write(buffer, 0, read);
            }
            out.flush();
        }
        return backupFile;
    }

    private void writePatchedFile(
            Context appContext,
            File sourceCacheFile,
            Uri destUri,
            NavigableMap<Long, Byte> editsSnapshot,
            Callback callback
    ) throws IOException {
        long total = sourceCacheFile.length();
        long written = 0L;
        long lastReport = 0L;
        byte[] buffer = new byte[BUFFER_SIZE];

        try (FileInputStream in = new FileInputStream(sourceCacheFile);
             OutputStream out = appContext.getContentResolver().openOutputStream(destUri)) {
            if (out == null) {
                throw new IOException("Cannot open destination URI for writing.");
            }
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (cancelled) {
                    throw new IOException("Cancelled");
                }
                PatchSession.applyToBuffer(editsSnapshot, written, buffer, read);
                out.write(buffer, 0, read);
                written += read;
                if (written - lastReport >= 1024L * 1024L) {
                    lastReport = written;
                    postProgress(callback, "Saving: " + HexLineFormatter.formatSize(written)
                            + " / " + HexLineFormatter.formatSize(total));
                }
            }
            out.flush();
        }
    }

    private static void pruneOldBackups(File backupDir) {
        File[] files = backupDir.listFiles();
        if (files == null || files.length < MAX_BACKUPS) {
            return;
        }
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(a.lastModified(), b.lastModified());
            }
        });
        int toDelete = files.length - MAX_BACKUPS + 1;
        for (int i = 0; i < toDelete; i++) {
            files[i].delete();
        }
    }

    private void postProgress(final Callback callback, final String status) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                callback.onProgress(status);
            }
        });
    }

    public void shutdown() {
        cancelled = true;
        executor.shutdownNow();
    }
}
