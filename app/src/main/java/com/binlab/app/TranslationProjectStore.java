package com.binlab.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class TranslationProjectStore {

    public interface LoadCallback {
        void onLoaded(TranslationProject project);
        void onError(String message);
    }

    public interface OpCallback {
        void onDone();
        void onError(String message);
    }

    private static final int MAX_JSON_BYTES = 16 * 1024 * 1024;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void loadAsync(Context context, final String fileKey, final LoadCallback cb) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            File file = resolveProjectFile(app, fileKey);
            if (!file.exists()) {
                mainHandler.post(() -> cb.onLoaded(new TranslationProject(fileKey)));
                return;
            }
            try {
                byte[] raw = readFileCapped(file);
                final TranslationProject p = TranslationProject.fromJson(new JSONObject(new String(raw, StandardCharsets.UTF_8)));
                mainHandler.post(() -> cb.onLoaded(p));
            } catch (IOException | JSONException e) {
                mainHandler.post(() -> cb.onError("Load translation project failed: " + e.getMessage()));
            }
        });
    }

    public void saveAsync(Context context, final TranslationProject project, final OpCallback cb) {
        final Context app = context.getApplicationContext();
        final String jsonText;
        try {
            jsonText = project.toJson().toString(2);
        } catch (JSONException e) {
            if (cb != null) mainHandler.post(() -> cb.onError("Serialize project failed: " + e.getMessage()));
            return;
        }
        executor.execute(() -> {
            File file = resolveProjectFile(app, project.fileKey);
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                if (cb != null) mainHandler.post(() -> cb.onError("Cannot create translation project folder."));
                return;
            }
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write(jsonText.getBytes(StandardCharsets.UTF_8));
                fos.flush();
                if (cb != null) mainHandler.post(cb::onDone);
            } catch (IOException e) {
                if (cb != null) mainHandler.post(() -> cb.onError("Save project failed: " + e.getMessage()));
            }
        });
    }

    public void exportJsonAsync(Context context, final Uri destUri, final TranslationProject project, final OpCallback cb) {
        final Context app = context.getApplicationContext();
        final String jsonText;
        try {
            jsonText = project.toJson().toString(2);
        } catch (JSONException e) {
            mainHandler.post(() -> cb.onError("Export JSON failed: " + e.getMessage()));
            return;
        }
        executor.execute(() -> {
            try (OutputStream out = app.getContentResolver().openOutputStream(destUri)) {
                if (out == null) throw new IOException("Cannot open destination JSON file.");
                out.write(jsonText.getBytes(StandardCharsets.UTF_8));
                out.flush();
                mainHandler.post(cb::onDone);
            } catch (IOException e) {
                mainHandler.post(() -> cb.onError("Export project JSON failed: " + e.getMessage()));
            }
        });
    }

    public void importJsonAsync(Context context, final Uri srcUri, final LoadCallback cb) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try (InputStream in = app.getContentResolver().openInputStream(srcUri)) {
                if (in == null) throw new IOException("Cannot open project JSON file.");
                byte[] raw = readStreamCapped(in);
                final TranslationProject loaded = TranslationProject.fromJson(new JSONObject(new String(raw, StandardCharsets.UTF_8)));
                mainHandler.post(() -> cb.onLoaded(loaded));
            } catch (IOException | JSONException e) {
                mainHandler.post(() -> cb.onError("Import project JSON failed: " + e.getMessage()));
            }
        });
    }

    private static File resolveProjectFile(Context context, String fileKey) {
        File dir = new File(context.getFilesDir(), "translation_projects");
        String safe = (fileKey == null || fileKey.isEmpty()) ? "project" : fileKey.replaceAll("[^a-zA-Z0-9._-]", "_");
        return new File(dir, safe + ".json");
    }

    private static byte[] readFileCapped(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file)) {
            return readStreamCapped(fis);
        }
    }

    private static byte[] readStreamCapped(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > MAX_JSON_BYTES) throw new IOException("Project file exceeds 16 MB limit.");
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
