package com.binlab.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PatchHistoryStore {

    public interface LoadCallback {
        void onLoaded(List<PatchRecord> records);
        void onError(String message);
    }

    public interface SaveCallback {
        void onSaved();
        void onError(String message);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static File resolveStoreFile(File filesDir, String fileName, long fileSize) {
        File dir = new File(filesDir, "patch_history");
        String safe = (fileName == null ? "binary" : fileName).replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safe.isEmpty()) safe = "binary";
        if (safe.length() > 80) safe = safe.substring(0, 80);
        int nameHash = (fileName == null) ? 0 : fileName.hashCode();
        String key = String.format(Locale.US, "%s_%d_%08x.json", safe, fileSize, nameHash);
        return new File(dir, key);
    }

    public static List<PatchRecord> loadSync(File storeFile) throws IOException {
        if (!storeFile.exists()) {
            return new ArrayList<>();
        }
        byte[] raw = readAllSmallFile(storeFile);
        if (raw.length == 0) {
            return new ArrayList<>();
        }
        try {
            JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            JSONArray arr = root.optJSONArray("patches");
            List<PatchRecord> out = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    out.add(PatchRecord.fromJson(arr.getJSONObject(i)));
                }
            }
            return out;
        } catch (JSONException e) {
            throw new IOException("Corrupt patch history JSON: " + e.getMessage(), e);
        }
    }

    public static void saveSync(File storeFile, String fileName, long fileSize, List<PatchRecord> records)
            throws IOException {
        File dir = storeFile.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) {
            throw new IOException("Cannot create patch history folder.");
        }
        if (records.isEmpty()) {
            if (storeFile.exists() && !storeFile.delete()) {
                throw new IOException("Failed to clear patch history file.");
            }
            return;
        }
        try {
            JSONObject root = new JSONObject();
            root.put("fileName", fileName);
            root.put("fileSize", fileSize);
            JSONArray arr = new JSONArray();
            for (PatchRecord rec : records) {
                arr.put(rec.toJson());
            }
            root.put("patches", arr);
            byte[] data = root.toString(2).getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(storeFile)) {
                fos.write(data);
                fos.flush();
            }
        } catch (JSONException e) {
            throw new IOException("Failed to serialize patch history: " + e.getMessage(), e);
        }
    }

    private static byte[] readAllSmallFile(File file) throws IOException {
        if (file.length() > 16L * 1024L * 1024L) {
            throw new IOException("Patch history JSON exceeds 16 MB safety limit.");
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        try (FileInputStream fis = new FileInputStream(file)) {
            int n;
            while ((n = fis.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
        }
        return baos.toByteArray();
    }

    public void loadAsync(Context context, final String fileName, final long fileSize, final LoadCallback cb) {
        final File storeFile = resolveStoreFile(context.getApplicationContext().getFilesDir(), fileName, fileSize);
        executor.execute(() -> {
            try {
                final List<PatchRecord> list = loadSync(storeFile);
                mainHandler.post(() -> cb.onLoaded(list));
            } catch (final IOException e) {
                mainHandler.post(() -> cb.onError(e.getMessage()));
            }
        });
    }

    public void saveAsync(
            Context context,
            final String fileName,
            final long fileSize,
            final List<PatchRecord> snapshot,
            final SaveCallback cb
    ) {
        final File storeFile = resolveStoreFile(context.getApplicationContext().getFilesDir(), fileName, fileSize);
        executor.execute(() -> {
            try {
                saveSync(storeFile, fileName, fileSize, snapshot);
                mainHandler.post(() -> { if (cb != null) cb.onSaved(); });
            } catch (final IOException e) {
                mainHandler.post(() -> { if (cb != null) cb.onError(e.getMessage()); });
            }
        });
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
