package com.binlab.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class DiffPatchExporter {

    public interface Callback {
        void onExported(int patchCount);
        void onError(String message);
    }

    private static final int PAGE_SIZE = 65536;
    private static final int MAX_PATCH_CHUNK = 512 * 1024;
    private static final long MAX_EXPORT_RAW_BYTES = 6L * 1024L * 1024L;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void exportJsonAsync(
            Context context,
            final Uri destUri,
            final FileDiffEngine.StreamSource orig,
            final FileDiffEngine.StreamSource patched,
            final FileDiffResult result,
            final Callback callback
    ) {
        final Context appContext = context.getApplicationContext();
        executor.execute(() -> {
            try (InputStream inA = orig.open(appContext);
                 InputStream inB = patched.open(appContext);
                 OutputStream out = appContext.getContentResolver().openOutputStream(destUri)) {
                if (out == null) {
                    throw new IOException("Cannot open destination JSON file for writing.");
                }
                final int count = exportStreamsToJson(inA, inB, out, result);
                mainHandler.post(() -> callback.onExported(count));
            } catch (final IOException e) {
                mainHandler.post(() -> callback.onError("Save diff JSON failed: " + e.getMessage()));
            }
        });
    }

    public static int exportStreamsToJson(
            InputStream origIn,
            InputStream patchedIn,
            OutputStream out,
            FileDiffResult result
    ) throws IOException {
        if (result == null || result.ranges.isEmpty()) {
            throw new IOException("No changed ranges to save.");
        }
        BufferedWriter w = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        w.write("{\n  \"format\": \"BinLabPatchList\",\n  \"version\": 1,\n");
        w.write("  \"fileName\": ");
        writeJsonString(w, result.origName);
        w.write(",\n  \"fileSize\": ");
        w.write(Long.toString(result.origSize));
        w.write(",\n  \"patches\": [\n");

        byte[] skipBuf = new byte[PAGE_SIZE];
        byte[] oldBuf = new byte[PAGE_SIZE];
        byte[] newBuf = new byte[PAGE_SIZE];
        long pos = 0L;
        long totalExportedBytes = 0L;
        int patchCount = 0;
        long now = System.currentTimeMillis();

        for (DiffRange r : result.ranges) {
            long gap = r.offset - pos;
            if (gap < 0) throw new IOException("Invalid unsorted diff range at 0x" + Long.toHexString(r.offset));
            if (gap > 0) {
                skipExact(origIn, gap, skipBuf);
                skipExact(patchedIn, gap, skipBuf);
                pos += gap;
            }
            long rem = r.length;
            while (rem > 0) {
                int chunk = (int) Math.min(rem, MAX_PATCH_CHUNK);
                if (totalExportedBytes + chunk > MAX_EXPORT_RAW_BYTES) {
                    throw new IOException("Diff exceeds 6 MB changed-byte limit for Batch 8 JSON format.");
                }
                if (chunk > oldBuf.length) {
                    oldBuf = new byte[chunk];
                    newBuf = new byte[chunk];
                }
                readExact(origIn, oldBuf, chunk);
                readExact(patchedIn, newBuf, chunk);
                if (patchCount > 0) w.write(",\n");
                w.write("    {\"id\": \"");
                w.write(UUID.randomUUID().toString());
                w.write("\", \"offset\": ");
                w.write(Long.toString(pos));
                w.write(", \"oldHex\": \"");
                writeHex(w, oldBuf, chunk);
                w.write("\", \"newHex\": \"");
                writeHex(w, newBuf, chunk);
                w.write("\", \"timestampMs\": ");
                w.write(Long.toString(now));
                w.write(", \"note\": \"File diff\"}");
                patchCount++;
                totalExportedBytes += chunk;
                pos += chunk;
                rem -= chunk;
            }
        }
        w.write("\n  ]\n}\n");
        w.flush();
        return patchCount;
    }

    private static void readExact(InputStream in, byte[] buf, int len) throws IOException {
        int total = 0;
        while (total < len) {
            int n = in.read(buf, total, len - total);
            if (n == -1) throw new IOException("Unexpected EOF while reading diff bytes.");
            total += n;
        }
    }

    private static void skipExact(InputStream in, long bytes, byte[] scratch) throws IOException {
        long rem = bytes;
        while (rem > 0) {
            int want = (int) Math.min(rem, scratch.length);
            int n = in.read(scratch, 0, want);
            if (n == -1) throw new IOException("Unexpected EOF while skipping to diff offset.");
            rem -= n;
        }
    }

    private static void writeHex(Writer w, byte[] buf, int len) throws IOException {
        final char[] hex = "0123456789ABCDEF".toCharArray();
        for (int i = 0; i < len; i++) {
            int v = buf[i] & 0xFF;
            w.write(hex[v >>> 4]);
            w.write(hex[v & 0x0F]);
        }
    }

    private static void writeJsonString(Writer w, String s) throws IOException {
        w.write('"');
        if (s != null) {
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '"' || c == '\\') {
                    w.write('\\');
                    w.write(c);
                } else if (c == '\n') {
                    w.write("\\n");
                } else if (c == '\r') {
                    w.write("\\r");
                } else if (c == '\t') {
                    w.write("\\t");
                } else if (c < 0x20) {
                    w.write(String.format(Locale.US, "\\u%04x", (int) c));
                } else {
                    w.write(c);
                }
            }
        }
        w.write('"');
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
