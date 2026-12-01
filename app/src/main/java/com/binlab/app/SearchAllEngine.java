package com.binlab.app;

import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SearchAllEngine {

    public static final int MAX_MATCHES = 2000;
    private static final int CHUNK_SIZE = 65536;

    public static final class Result {
        public final String query;
        public final boolean isHexMode;
        public final List<SearchMatchItem> items;
        public final boolean truncated;

        public Result(String query, boolean isHexMode, List<SearchMatchItem> items, boolean truncated) {
            this.query = query;
            this.isHexMode = isHexMode;
            this.items = Collections.unmodifiableList(items);
            this.truncated = truncated;
        }
    }

    public interface Callback {
        void onProgress(long scannedBytes, long totalBytes, int matchCount);
        void onComplete(Result result);
        void onError(String message);
    }

    public interface ProgressListener {
        void onProgress(long scannedBytes, long totalBytes, int matchCount);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private AtomicBoolean activeCancelFlag;

    public void cancelCurrent() {
        if (activeCancelFlag != null) activeCancelFlag.set(true);
    }

    public void searchAllAsync(
            final File file,
            final String query,
            final boolean isHexMode,
            final byte[] pattern,
            final boolean ignoreAsciiCase,
            final NavigableMap<Long, Byte> edits,
            final Callback callback
    ) {
        searchAllAsync(file, query, isHexMode, false, pattern, null, ignoreAsciiCase, edits, callback);
    }

    public void searchAllAsync(
            final File file,
            final String query,
            final boolean isHexMode,
            final boolean forceNumberType,
            final byte[] pattern,
            final boolean[] wildcardMask,
            final boolean ignoreAsciiCase,
            final NavigableMap<Long, Byte> edits,
            final Callback callback
    ) {
        cancelCurrent();
        final AtomicBoolean cancel = new AtomicBoolean(false);
        activeCancelFlag = cancel;
        executor.execute(() -> {
            try {
                final Result res = scanAll(file, query, isHexMode, forceNumberType, pattern, wildcardMask,
                        ignoreAsciiCase, edits, cancel,
                        (s, t, c) -> mainHandler.post(() -> { if (!cancel.get()) callback.onProgress(s, t, c); }));
                if (!cancel.get()) mainHandler.post(() -> callback.onComplete(res));
            } catch (final IOException e) {
                if (!cancel.get()) mainHandler.post(() -> callback.onError("Search all failed: " + e.getMessage()));
            }
        });
    }

    public static Result scanAll(
            File file,
            String query,
            boolean isHexMode,
            byte[] pattern,
            boolean ignoreAsciiCase,
            NavigableMap<Long, Byte> edits,
            AtomicBoolean cancelFlag,
            ProgressListener progress
    ) throws IOException {
        return scanAll(file, query, isHexMode, false, pattern, null, ignoreAsciiCase, edits, cancelFlag, progress);
    }

    public static Result scanAll(
            File file,
            String query,
            boolean isHexMode,
            boolean forceNumberType,
            byte[] pattern,
            boolean[] wildcardMask,
            boolean ignoreAsciiCase,
            NavigableMap<Long, Byte> edits,
            AtomicBoolean cancelFlag,
            ProgressListener progress
    ) throws IOException {
        if (pattern == null || pattern.length == 0) {
            throw new IOException("Empty search pattern.");
        }
        byte[] normalized = ignoreAsciiCase ? toLowerAsciiCopy(pattern) : pattern;
        int patLen = normalized.length;
        int overlap = patLen - 1;
        List<SearchMatchItem> items = new ArrayList<>();
        boolean truncated = false;

        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long fileSize = raf.length();
            if (fileSize < patLen) return new Result(query, isHexMode, items, false);

            byte[] buffer = new byte[CHUNK_SIZE + overlap];
            int carry = 0;
            long chunkOffset = 0L;
            long lastReport = 0L;

            while (cancelFlag == null || !cancelFlag.get()) {
                int read = raf.read(buffer, carry, CHUNK_SIZE);
                if (read <= 0) break;
                int totalInBuf = carry + read;
                PatchSession.applyToBuffer(edits, chunkOffset, buffer, totalInBuf);

                int limit = totalInBuf - patLen;
                for (int i = 0; i <= limit; i++) {
                    if (matchesAt(buffer, i, normalized, wildcardMask, ignoreAsciiCase)) {
                        if (items.size() >= MAX_MATCHES) {
                            truncated = true;
                            break;
                        }
                        items.add(buildItem(buffer, totalInBuf, i, chunkOffset + i, patLen, isHexMode, forceNumberType));
                    }
                }
                if (truncated) break;

                long scannedTo = chunkOffset + totalInBuf;
                if (progress != null && scannedTo - lastReport >= 1024L * 1024L) {
                    lastReport = scannedTo;
                    progress.onProgress(scannedTo, fileSize, items.size());
                }
                if (totalInBuf < carry + CHUNK_SIZE && scannedTo >= fileSize) break;
                if (overlap > 0 && totalInBuf >= overlap) {
                    System.arraycopy(buffer, totalInBuf - overlap, buffer, 0, overlap);
                    carry = overlap;
                    chunkOffset += (totalInBuf - overlap);
                } else {
                    carry = 0;
                    chunkOffset += totalInBuf;
                }
            }
        }
        return new Result(query, isHexMode, items, truncated);
    }

    private static SearchMatchItem buildItem(
            byte[] buf, int bufLen, int pos, long offset, int patLen, boolean isHexMode, boolean forceNumberType
    ) {
        byte[] matched = Arrays.copyOfRange(buf, pos, pos + patLen);
        String hexPreview = PatchRecord.formatSpacedHex(matched, 12);

        boolean allPrintable = true;
        for (byte b : matched) {
            int u = b & 0xFF;
            if (u < 0x20 || u > 0x7E) {
                allPrintable = false;
                break;
            }
        }

        String textPreview;
        int spanLen = patLen;
        if (!forceNumberType && allPrintable) {
            int left = pos;
            while (left > 0 && (pos - left) < 24 && isWordPrintable(buf[left - 1] & 0xFF)) left--;
            int right = pos + patLen;
            while (right < bufLen && (right - pos) < 64 && isWordPrintable(buf[right] & 0xFF)) right++;
            spanLen = right - left;
            StringBuilder sb = new StringBuilder(spanLen);
            for (int k = left; k < right; k++) sb.append((char) (buf[k] & 0xFF));
            textPreview = sb.toString();
        } else {
            StringBuilder sb = new StringBuilder(patLen);
            for (int k = 0; k < Math.min(patLen, 24); k++) {
                int u = matched[k] & 0xFF;
                sb.append((u >= 0x20 && u <= 0x7E) ? (char) u : '.');
            }
            textPreview = sb.toString();
        }

        boolean numericToken = allPrintable && SearchFilterCriteria.isNumericToken(textPreview);
        boolean isNumber = forceNumberType || numericToken || !allPrintable;
        boolean isText = !forceNumberType && allPrintable && !numericToken;
        if (isHexMode && allPrintable && numericToken) isNumber = true;
        return new SearchMatchItem(offset, patLen, spanLen, isNumber, isText, textPreview, hexPreview);
    }

    private static boolean isWordPrintable(int u) {
        return u >= 0x20 && u <= 0x7E;
    }

    private static boolean matchesAt(
            byte[] buf, int pos, byte[] pattern, boolean[] wildcardMask, boolean ignoreAsciiCase
    ) {
        for (int j = 0; j < pattern.length; j++) {
            if (wildcardMask != null && j < wildcardMask.length && wildcardMask[j]) continue;
            byte b = buf[pos + j];
            if (ignoreAsciiCase && b >= 'A' && b <= 'Z') b = (byte) (b + 32);
            if (b != pattern[j]) return false;
        }
        return true;
    }

    private static byte[] toLowerAsciiCopy(byte[] src) {
        byte[] copy = new byte[src.length];
        for (int i = 0; i < src.length; i++) {
            byte b = src[i];
            copy[i] = (b >= 'A' && b <= 'Z') ? (byte) (b + 32) : b;
        }
        return copy;
    }

    public void shutdown() {
        cancelCurrent();
        executor.shutdownNow();
    }
}
