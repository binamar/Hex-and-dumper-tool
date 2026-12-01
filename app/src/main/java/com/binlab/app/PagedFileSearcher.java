package com.binlab.app;

import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.NavigableMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PagedFileSearcher {

    public interface Callback {
        void onProgress(long scannedBytes, long totalBytes);
        void onFound(long matchOffset, int matchLength);
        void onNotFound();
        void onError(String message);
    }

    private static final int CHUNK_SIZE = 65536;
    private static final int MAX_PATTERN_BYTES = 4096;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private AtomicBoolean activeCancelFlag;

    public static byte[] parseHexPattern(String raw) {
        if (raw == null) {
            return null;
        }
        String cleaned = raw.replace("0x", "").replace("0X", "").replaceAll("\\s+", "");
        if (cleaned.isEmpty() || (cleaned.length() % 2) != 0 || cleaned.length() > MAX_PATTERN_BYTES * 2) {
            return null;
        }
        int len = cleaned.length() / 2;
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) {
            int hi = Character.digit(cleaned.charAt(i * 2), 16);
            int lo = Character.digit(cleaned.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) {
                return null;
            }
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    public static byte[] parseTextPattern(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_PATTERN_BYTES) {
            return null;
        }
        return bytes;
    }

    public void cancelCurrent() {
        if (activeCancelFlag != null) {
            activeCancelFlag.set(true);
        }
    }

    public void searchAsync(
            final File file,
            final long startOffset,
            final byte[] pattern,
            final boolean ignoreAsciiCase,
            final NavigableMap<Long, Byte> editsSnapshot,
            final Callback callback
    ) {
        searchAsync(file, startOffset, pattern, null, ignoreAsciiCase, editsSnapshot, callback);
    }

    public void searchAsync(
            final File file,
            final long startOffset,
            final byte[] pattern,
            final boolean[] wildcardMask,
            final boolean ignoreAsciiCase,
            final NavigableMap<Long, Byte> editsSnapshot,
            final Callback callback
    ) {
        cancelCurrent();
        final AtomicBoolean cancelFlag = new AtomicBoolean(false);
        activeCancelFlag = cancelFlag;

        executor.execute(new Runnable() {
            @Override
            public void run() {
                if (pattern == null || pattern.length == 0) {
                    postError(callback, "Empty search pattern.");
                    return;
                }
                final byte[] normalizedPattern = ignoreAsciiCase ? toLowerAsciiCopy(pattern) : pattern;
                final int patLen = normalizedPattern.length;
                final int overlap = patLen - 1;

                try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
                    final long fileSize = raf.length();
                    if (startOffset < 0 || startOffset + patLen > fileSize) {
                        postNotFound(callback);
                        return;
                    }

                    raf.seek(startOffset);
                    byte[] buffer = new byte[CHUNK_SIZE + overlap];
                    int carry = 0;
                    long chunkStartOffset = startOffset;
                    long lastReported = startOffset;

                    while (!cancelFlag.get()) {
                        int read = raf.read(buffer, carry, CHUNK_SIZE);
                        if (read <= 0) {
                            break;
                        }
                        int totalInBuffer = carry + read;
                        PatchSession.applyToBuffer(editsSnapshot, chunkStartOffset, buffer, totalInBuffer);

                        int limit = totalInBuffer - patLen;
                        for (int i = 0; i <= limit; i++) {
                            if (matchesAt(buffer, i, normalizedPattern, wildcardMask, ignoreAsciiCase)) {
                                final long matchOffset = chunkStartOffset + i;
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (!cancelFlag.get()) {
                                            callback.onFound(matchOffset, patLen);
                                        }
                                    }
                                });
                                return;
                            }
                        }

                        long scannedTo = chunkStartOffset + totalInBuffer;
                        if (scannedTo - lastReported >= 2L * 1024L * 1024L) {
                            lastReported = scannedTo;
                            final long s = scannedTo;
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (!cancelFlag.get()) {
                                        callback.onProgress(s, fileSize);
                                    }
                                }
                            });
                        }

                        if (totalInBuffer < carry + CHUNK_SIZE && scannedTo >= fileSize) {
                            break;
                        }
                        if (overlap > 0 && totalInBuffer >= overlap) {
                            System.arraycopy(buffer, totalInBuffer - overlap, buffer, 0, overlap);
                            carry = overlap;
                            chunkStartOffset += (totalInBuffer - overlap);
                        } else {
                            carry = 0;
                            chunkStartOffset += totalInBuffer;
                        }
                    }

                    if (!cancelFlag.get()) {
                        postNotFound(callback);
                    }
                } catch (IOException e) {
                    if (!cancelFlag.get()) {
                        postError(callback, "Search failed: " + e.getMessage());
                    }
                }
            }
        });
    }

    private static boolean matchesAt(
            byte[] buf, int pos, byte[] pattern, boolean[] wildcardMask, boolean ignoreAsciiCase
    ) {
        for (int j = 0; j < pattern.length; j++) {
            if (wildcardMask != null && j < wildcardMask.length && wildcardMask[j]) {
                continue;
            }
            byte b = buf[pos + j];
            if (ignoreAsciiCase && b >= 'A' && b <= 'Z') {
                b = (byte) (b + 32);
            }
            if (b != pattern[j]) {
                return false;
            }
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

    private void postNotFound(final Callback callback) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                callback.onNotFound();
            }
        });
    }

    private void postError(final Callback callback, final String message) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                callback.onError(message);
            }
        });
    }

    public void shutdown() {
        cancelCurrent();
        executor.shutdownNow();
    }
}
