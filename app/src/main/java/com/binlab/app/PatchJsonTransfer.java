package com.binlab.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.NavigableMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PatchJsonTransfer {

    public interface ExportCallback {
        void onExported(int patchCount);
        void onError(String message);
    }

    public interface ImportCallback {
        void onVerified(PatchImportResult result);
        void onError(String message);
    }

    private static final long MAX_JSON_BYTES = 16L * 1024L * 1024L;
    private static final int MAX_SINGLE_PATCH_BYTES = 1024 * 1024;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static void launchExportPicker(Activity activity, String fileName, int requestCode) {
        String safe = (fileName == null ? "binary" : fileName).replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safe.isEmpty()) safe = "binary";
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, safe + "_patches.json");
        activity.startActivityForResult(intent, requestCode);
    }

    public static void launchImportPicker(Activity activity, int requestCode) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        activity.startActivityForResult(intent, requestCode);
    }

    public void exportAsync(
            Context context,
            final Uri destUri,
            final String fileName,
            final long fileSize,
            final List<PatchRecord> records,
            final ExportCallback callback
    ) {
        final Context appContext = context.getApplicationContext();
        executor.execute(() -> {
            try {
                byte[] jsonBytes = buildJsonBytes(fileName, fileSize, records);
                try (OutputStream out = appContext.getContentResolver().openOutputStream(destUri)) {
                    if (out == null) {
                        throw new IOException("Cannot open destination JSON file for writing.");
                    }
                    out.write(jsonBytes);
                    out.flush();
                }
                mainHandler.post(() -> callback.onExported(records.size()));
            } catch (final IOException e) {
                mainHandler.post(() -> callback.onError("Export patches failed: " + e.getMessage()));
            }
        });
    }

    public void verifyImportAsync(
            Context context,
            final Uri sourceUri,
            final File targetFile,
            final NavigableMap<Long, Byte> pendingEdits,
            final ImportCallback callback
    ) {
        final Context appContext = context.getApplicationContext();
        executor.execute(() -> {
            try {
                byte[] jsonRaw = readUriBytes(appContext, sourceUri);
                JSONObject root = new JSONObject(new String(jsonRaw, StandardCharsets.UTF_8));
                String srcName = root.optString("fileName", "");
                long srcSize = root.optLong("fileSize", -1L);
                JSONArray arr = root.optJSONArray("patches");
                if (arr == null || arr.length() == 0) {
                    throw new IOException("This JSON file contains no patches.");
                }
                List<PatchRecord> parsed = new ArrayList<>(arr.length());
                for (int i = 0; i < arr.length(); i++) {
                    parsed.add(PatchRecord.fromJson(arr.getJSONObject(i)));
                }
                final PatchImportResult result = verifyPatchesAgainstFile(
                        targetFile, pendingEdits, srcName, srcSize, parsed
                );
                mainHandler.post(() -> callback.onVerified(result));
            } catch (final JSONException e) {
                mainHandler.post(() -> callback.onError("Invalid patch JSON: " + e.getMessage()));
            } catch (final IOException e) {
                mainHandler.post(() -> callback.onError("Import patches failed: " + e.getMessage()));
            }
        });
    }

    public static byte[] buildJsonBytes(String fileName, long fileSize, List<PatchRecord> records) throws IOException {
        try {
            JSONObject root = new JSONObject();
            root.put("format", "BinLabPatchList");
            root.put("version", 1);
            root.put("fileName", fileName == null ? "" : fileName);
            root.put("fileSize", fileSize);
            JSONArray arr = new JSONArray();
            for (PatchRecord rec : records) {
                arr.put(rec.toJson());
            }
            root.put("patches", arr);
            return root.toString(2).getBytes(StandardCharsets.UTF_8);
        } catch (JSONException e) {
            throw new IOException("Failed to serialize patches: " + e.getMessage(), e);
        }
    }

    public static PatchImportResult verifyPatchesAgainstFile(
            File targetFile,
            NavigableMap<Long, Byte> pendingEdits,
            String sourceFileName,
            long sourceFileSize,
            List<PatchRecord> candidates
    ) throws IOException {
        List<PatchImportResult.VerifiedPatch> verified = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        NavigableMap<Long, Byte> workingEdits = (pendingEdits != null)
                ? new java.util.TreeMap<>(pendingEdits)
                : new java.util.TreeMap<>();

        try (RandomAccessFile raf = new RandomAccessFile(targetFile, "r")) {
            long targetLen = raf.length();
            for (int i = 0; i < candidates.size(); i++) {
                PatchRecord p = candidates.get(i);
                int len = p.oldBytes.length;
                if (len <= 0 || len > MAX_SINGLE_PATCH_BYTES) {
                    skipped.add(String.format(Locale.US,
                            "#%d (0x%X): skipped — invalid byte length (%d).", i + 1, p.offset, len));
                    continue;
                }
                if (p.offset < 0 || p.offset > targetLen - len) {
                    skipped.add(String.format(Locale.US,
                            "#%d (0x%X): skipped — range (+%d B) is outside target file (%s).",
                            i + 1, p.offset, len, HexLineFormatter.formatSize(targetLen)));
                    continue;
                }
                byte[] diskBase = new byte[len];
                raf.seek(p.offset);
                raf.readFully(diskBase);

                byte[] effectiveCurrent = diskBase.clone();
                PatchSession.applyToBuffer(workingEdits, p.offset, effectiveCurrent, len);

                if (!Arrays.equals(effectiveCurrent, p.oldBytes)) {
                    skipped.add(String.format(Locale.US,
                            "#%d (0x%X): skipped — old bytes mismatch (expected %s, found %s).",
                            i + 1, p.offset,
                            PatchRecord.formatSpacedHex(p.oldBytes, 8),
                            PatchRecord.formatSpacedHex(effectiveCurrent, 8)));
                    continue;
                }
                for (int b = 0; b < len; b++) {
                    if (p.newBytes[b] == diskBase[b]) {
                        workingEdits.remove(p.offset + b);
                    } else {
                        workingEdits.put(p.offset + b, p.newBytes[b]);
                    }
                }
                verified.add(new PatchImportResult.VerifiedPatch(p, diskBase));
            }
            return new PatchImportResult(sourceFileName, sourceFileSize, targetLen, verified, skipped);
        }
    }

    private static byte[] readUriBytes(Context context, Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("Cannot open selected JSON file.");
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            long total = 0L;
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > MAX_JSON_BYTES) {
                    throw new IOException("Patch JSON file exceeds 16 MB safety limit.");
                }
                baos.write(buf, 0, n);
            }
            return baos.toByteArray();
        }
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
