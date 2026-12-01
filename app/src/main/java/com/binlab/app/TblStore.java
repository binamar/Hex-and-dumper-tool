package com.binlab.app;

import android.content.Context;
import android.net.Uri;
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
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class TblStore {

    public static final class Library {
        public final String activeTableId;
        public final List<CharTable> tables;

        public Library(String activeTableId, List<CharTable> tables) {
            this.activeTableId = activeTableId;
            this.tables = tables;
        }
    }

    public interface LoadCallback {
        void onLoaded(Library library);
        void onError(String message);
    }

    public interface ImportCallback {
        void onImported(List<TblEntry> entries);
        void onError(String message);
    }

    public interface OpCallback {
        void onDone();
        void onError(String message);
    }

    private static final long MAX_TBL_BYTES = 2L * 1024L * 1024L;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static File resolveStoreFile(File filesDir) {
        return new File(new File(filesDir, "char_tables"), "tables.json");
    }

    public void loadLibraryAsync(Context context, final LoadCallback cb) {
        final File storeFile = resolveStoreFile(context.getApplicationContext().getFilesDir());
        executor.execute(() -> {
            try {
                final Library lib = loadSync(storeFile);
                mainHandler.post(() -> cb.onLoaded(lib));
            } catch (final IOException e) {
                mainHandler.post(() -> cb.onError(e.getMessage()));
            }
        });
    }

    public void saveLibraryAsync(Context context, final String activeId, final List<CharTable> snapshot, final OpCallback cb) {
        final File storeFile = resolveStoreFile(context.getApplicationContext().getFilesDir());
        executor.execute(() -> {
            try {
                saveSync(storeFile, activeId, snapshot);
                mainHandler.post(() -> { if (cb != null) cb.onDone(); });
            } catch (final IOException e) {
                mainHandler.post(() -> { if (cb != null) cb.onError(e.getMessage()); });
            }
        });
    }

    public void importTblAsync(Context context, final Uri uri, final ImportCallback cb) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try (InputStream in = app.getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("Cannot open selected .tbl file.");
                byte[] raw = readCapped(in, MAX_TBL_BYTES);
                final List<TblEntry> entries = CharTable.parseTblText(new String(raw, StandardCharsets.UTF_8));
                if (entries.isEmpty()) throw new IOException("No valid entries (e.g. 2D=H) found in .tbl file.");
                mainHandler.post(() -> cb.onImported(entries));
            } catch (final IOException e) {
                mainHandler.post(() -> cb.onError("Import .tbl failed: " + e.getMessage()));
            }
        });
    }

    public void exportTblAsync(Context context, final Uri uri, final String tblText, final OpCallback cb) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try (OutputStream out = app.getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IOException("Cannot open destination .tbl file.");
                out.write(tblText.getBytes(StandardCharsets.UTF_8));
                out.flush();
                mainHandler.post(cb::onDone);
            } catch (final IOException e) {
                mainHandler.post(() -> cb.onError("Export .tbl failed: " + e.getMessage()));
            }
        });
    }

    private static Library loadSync(File file) throws IOException {
        if (!file.exists()) return new Library(null, new ArrayList<>());
        byte[] raw;
        try (FileInputStream fis = new FileInputStream(file)) {
            raw = readCapped(fis, 8L * 1024L * 1024L);
        }
        if (raw.length == 0) return new Library(null, new ArrayList<>());
        try {
            JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            String activeId = root.has("activeTableId") && !root.isNull("activeTableId")
                    ? root.optString("activeTableId", null) : null;
            JSONArray arr = root.optJSONArray("tables");
            List<CharTable> list = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    list.add(CharTable.fromJson(arr.getJSONObject(i)));
                }
            }
            return new Library(activeId, list);
        } catch (JSONException e) {
            throw new IOException("Corrupt character tables JSON: " + e.getMessage(), e);
        }
    }

    private static void saveSync(File file, String activeId, List<CharTable> tables) throws IOException {
        File dir = file.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) {
            throw new IOException("Cannot create character tables directory.");
        }
        try {
            JSONObject root = new JSONObject();
            root.put("activeTableId", activeId != null ? activeId : JSONObject.NULL);
            JSONArray arr = new JSONArray();
            for (CharTable t : tables) arr.put(t.toJson());
            root.put("tables", arr);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
        } catch (JSONException e) {
            throw new IOException("Serialize tables failed: " + e.getMessage(), e);
        }
    }

    private static byte[] readCapped(InputStream in, long limit) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0L;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > limit) throw new IOException("File exceeds size limit (" + HexLineFormatter.formatSize(limit) + ").");
            baos.write(buf, 0, n);
        }
        return baos.toByteArray();
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
