package com.binlab.app;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FileCacheCopier {

    public interface Callback {
        void onProgress(long bytesCopied, long totalBytes);
        void onSuccess(File cachedFile, String displayName);
        void onError(String message);
    }

    private static final int BUFFER_SIZE = 65536;
    private static final long PROGRESS_STEP = 512L * 1024L;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled = false;

    public void copyToCacheAsync(Context context, final Uri uri, final Callback callback) {
        final Context appContext = context.getApplicationContext();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                String displayName = "binary.bin";
                long totalSize = -1L;

                try (Cursor cursor = appContext.getContentResolver().query(
                        uri,
                        new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                        null,
                        null,
                        null
                )) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                        int sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE);
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            displayName = cursor.getString(nameIdx);
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            totalSize = cursor.getLong(sizeIdx);
                        }
                    }
                } catch (Exception ignored) {
                }

                String safeName = displayName.replaceAll("[^a-zA-Z0-9._-]", "_");
                if (safeName.isEmpty()) {
                    safeName = "binary.bin";
                }

                File workspace = new File(appContext.getCacheDir(), "workspace");
                deleteChildren(workspace);
                if (!workspace.exists() && !workspace.mkdirs()) {
                    postError(callback, "Failed to create cache workspace.");
                    return;
                }

                final File outFile = new File(workspace, safeName);
                final String finalName = displayName;
                final long expectedTotal = totalSize;

                try (InputStream in = appContext.getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(outFile)) {
                    if (in == null) {
                        postError(callback, "Unable to open selected file.");
                        return;
                    }
                    byte[] buffer = new byte[BUFFER_SIZE];
                    long copied = 0L;
                    long lastReported = 0L;
                    int read;

                    while ((read = in.read(buffer)) != -1) {
                        if (cancelled) {
                            return;
                        }
                        out.write(buffer, 0, read);
                        copied += read;
                        if (copied - lastReported >= PROGRESS_STEP) {
                            lastReported = copied;
                            final long c = copied;
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    callback.onProgress(c, expectedTotal);
                                }
                            });
                        }
                    }
                    out.flush();
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onSuccess(outFile, finalName);
                        }
                    });
                } catch (IOException e) {
                    postError(callback, "Copy failed: " + e.getMessage());
                }
            }
        });
    }

    public void shutdown() {
        cancelled = true;
        executor.shutdownNow();
    }

    private void postError(final Callback callback, final String message) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                callback.onError(message);
            }
        });
    }

    private static void deleteChildren(File dir) {
        if (!dir.exists() || !dir.isDirectory()) {
            return;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File child : files) {
            if (child.isDirectory()) {
                deleteChildren(child);
            }
            child.delete();
        }
    }
}
