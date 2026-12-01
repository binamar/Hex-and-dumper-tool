package com.binlab.app;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ScriptExtractorEngine {

    public static final int MAX_STRINGS = 4000;
    private static final int CHUNK_SIZE = 65536;
    private static final int OVERLAP = 8;
    private static final int MAX_STRING_BYTES = 512;
    private static final Charset SJIS = Charset.isSupported("Shift_JIS") ? Charset.forName("Shift_JIS") : null;

    public static final class ExtractResult {
        public final List<ScriptStringEntry> entries;
        public final boolean truncated;

        public ExtractResult(List<ScriptStringEntry> entries, boolean truncated) {
            this.entries = Collections.unmodifiableList(entries);
            this.truncated = truncated;
        }
    }

    public interface Callback {
        void onProgress(long scannedBytes, long totalBytes, int foundCount);
        void onComplete(ExtractResult result);
        void onError(String message);
    }

    public interface ProgressListener {
        void onProgress(long scannedBytes, long totalBytes, int foundCount);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private AtomicBoolean activeCancelFlag;

    public void cancelCurrent() {
        if (activeCancelFlag != null) activeCancelFlag.set(true);
    }

    public void extractAsync(
            final File file,
            final CharTable table,
            final List<ScriptTag> tags,
            final int terminatorByte,
            final int minLength,
            final NavigableMap<Long, Byte> edits,
            final Callback callback
    ) {
        cancelCurrent();
        final AtomicBoolean cancel = new AtomicBoolean(false);
        activeCancelFlag = cancel;
        executor.execute(() -> {
            try {
                final ExtractResult res = scanFile(file, table, tags, terminatorByte, minLength, edits, cancel,
                        (s, t, c) -> mainHandler.post(() -> { if (!cancel.get()) callback.onProgress(s, t, c); }));
                if (!cancel.get()) mainHandler.post(() -> callback.onComplete(res));
            } catch (final IOException e) {
                if (!cancel.get()) mainHandler.post(() -> callback.onError("Script extraction failed: " + e.getMessage()));
            }
        });
    }

    public static ExtractResult scanFile(
            File file,
            CharTable table,
            List<ScriptTag> tags,
            int terminatorByte,
            int minLength,
            NavigableMap<Long, Byte> edits,
            AtomicBoolean cancelFlag,
            ProgressListener progress
    ) throws IOException {
        int safeMin = Math.max(1, minLength);
        int term = terminatorByte & 0xFF;
        CharTable.EncodingMode mode = (table != null) ? table.mode : CharTable.EncodingMode.CUSTOM;
        boolean asciiFallback = (table == null) || (mode == CharTable.EncodingMode.CUSTOM && table.size() == 0);
        List<ScriptTag> sortedTags = sortTags(tags);
        List<TblEntry> sortedTbl = sortTbl(table);

        List<ScriptStringEntry> results = new ArrayList<>();
        boolean truncated = false;
        ByteArrayOutputStream runBytes = new ByteArrayOutputStream();
        long runStart = -1L;
        int charUnits = 0;

        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long fileSize = raf.length();
            byte[] buf = new byte[CHUNK_SIZE + OVERLAP];
            int carry = 0;
            long chunkOffset = 0L;
            long lastReport = 0L;

            while (cancelFlag == null || !cancelFlag.get()) {
                int read = raf.read(buf, carry, CHUNK_SIZE);
                if (read <= 0) break;
                int totalInBuf = carry + read;
                PatchSession.applyToBuffer(edits, chunkOffset, buf, totalInBuf);
                int safeLimit = (chunkOffset + totalInBuf >= fileSize) ? totalInBuf : Math.max(0, totalInBuf - OVERLAP);

                int i = 0;
                while (i < safeLimit) {
                    int b = buf[i] & 0xFF;
                    long pos = chunkOffset + i;

                    if (b == term) {
                        if (runStart >= 0 && charUnits >= safeMin) {
                            byte[] payload = runBytes.toByteArray();
                            String decoded = ScriptCodec.decodePayload(payload, payload.length, table, tags);
                            results.add(new ScriptStringEntry(runStart, payload.length + 1, decoded, "",
                                    ScriptStringEntry.Status.UNTRANSLATED));
                            if (results.size() >= MAX_STRINGS) { truncated = true; break; }
                        }
                        runBytes.reset(); runStart = -1L; charUnits = 0;
                        i++;
                        continue;
                    }

                    int step = 0;
                    boolean countsAsText = false;
                    ScriptTag tag = matchTag(buf, i, totalInBuf - i, sortedTags);
                    if (tag != null) {
                        step = tag.bytes.length;
                    } else {
                        TblEntry te = matchTbl(buf, i, totalInBuf - i, sortedTbl);
                        if (te != null) {
                            step = te.keyBytes.length;
                            countsAsText = true;
                        } else if (mode == CharTable.EncodingMode.UTF16_LE && i + 1 < totalInBuf) {
                            char c = (char) (((buf[i + 1] & 0xFF) << 8) | b);
                            if (c >= 0x20 && c != 0x7F && !Character.isISOControl(c)) { step = 2; countsAsText = true; }
                        } else if (mode == CharTable.EncodingMode.SHIFT_JIS && SJIS != null) {
                            if (i + 1 < totalInBuf && isSjisLead(b) && isSjisTrail(buf[i + 1] & 0xFF)) {
                                String s = new String(buf, i, 2, SJIS);
                                if (!s.isEmpty() && s.charAt(0) != '\uFFFD') { step = 2; countsAsText = true; }
                            } else if ((b >= 0x20 && b <= 0x7E) || (b >= 0xA1 && b <= 0xDF)) {
                                step = 1; countsAsText = true;
                            }
                        } else if (asciiFallback && b >= 0x20 && b <= 0x7E) {
                            step = 1; countsAsText = true;
                        }
                    }

                    if (step > 0 && runBytes.size() + step <= MAX_STRING_BYTES) {
                        if (runStart < 0) runStart = pos;
                        runBytes.write(buf, i, step);
                        if (countsAsText) charUnits++;
                        i += step;
                    } else {
                        runBytes.reset(); runStart = -1L; charUnits = 0;
                        i++;
                    }
                }
                if (truncated) break;

                long scannedTo = chunkOffset + i;
                if (progress != null && scannedTo - lastReport >= 1024L * 1024L) {
                    lastReport = scannedTo;
                    progress.onProgress(scannedTo, fileSize, results.size());
                }
                if (chunkOffset + totalInBuf >= fileSize) break;
                carry = totalInBuf - i;
                System.arraycopy(buf, i, buf, 0, carry);
                chunkOffset += i;
            }
        }
        return new ExtractResult(results, truncated);
    }

    private static List<ScriptTag> sortTags(List<ScriptTag> tags) {
        if (tags == null || tags.isEmpty()) return Collections.emptyList();
        List<ScriptTag> out = new ArrayList<>(tags);
        Collections.sort(out, (a, b) -> Integer.compare(b.bytes.length, a.bytes.length));
        return out;
    }

    private static List<TblEntry> sortTbl(CharTable table) {
        if (table == null) return Collections.emptyList();
        List<TblEntry> out = new ArrayList<>();
        for (TblEntry e : table.getEntries()) if (e.enabled && !e.mappedText.isEmpty()) out.add(e);
        Collections.sort(out, (a, b) -> Integer.compare(b.keyBytes.length, a.keyBytes.length));
        return out;
    }

    private static ScriptTag matchTag(byte[] buf, int pos, int rem, List<ScriptTag> tags) {
        for (int i = 0; i < tags.size(); i++) {
            ScriptTag t = tags.get(i);
            if (t.bytes.length <= rem && startsWith(buf, pos, t.bytes)) return t;
        }
        return null;
    }

    private static TblEntry matchTbl(byte[] buf, int pos, int rem, List<TblEntry> tbl) {
        for (int i = 0; i < tbl.size(); i++) {
            TblEntry e = tbl.get(i);
            if (e.keyBytes.length <= rem && startsWith(buf, pos, e.keyBytes)) return e;
        }
        return null;
    }

    private static boolean startsWith(byte[] buf, int pos, byte[] pat) {
        for (int i = 0; i < pat.length; i++) if (buf[pos + i] != pat[i]) return false;
        return true;
    }

    private static boolean isSjisLead(int b) { return (b >= 0x81 && b <= 0x9F) || (b >= 0xE0 && b <= 0xFC); }
    private static boolean isSjisTrail(int b) { return (b >= 0x40 && b <= 0x7E) || (b >= 0x80 && b <= 0xFC); }

    public void shutdown() {
        cancelCurrent();
        executor.shutdownNow();
    }
}
