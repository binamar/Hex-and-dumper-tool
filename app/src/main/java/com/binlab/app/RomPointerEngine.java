package com.binlab.app;

import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RomPointerEngine {

    public static final int MAX_RESULTS = 2000;
    private static final int CHUNK_SIZE = 65536;

    public static final class SearchResult {
        public final long targetOffset;
        public final long baseAddress;
        public final int widthBytes;
        public final boolean bigEndian;
        public final byte[] patternBytes;
        public final List<Long> pointerOffsets;
        public final boolean truncated;

        public SearchResult(long targetOffset, long baseAddress, int widthBytes, boolean bigEndian,
                            byte[] patternBytes, List<Long> pointerOffsets, boolean truncated) {
            this.targetOffset = targetOffset;
            this.baseAddress = baseAddress;
            this.widthBytes = widthBytes;
            this.bigEndian = bigEndian;
            this.patternBytes = patternBytes;
            this.pointerOffsets = Collections.unmodifiableList(pointerOffsets);
            this.truncated = truncated;
        }
    }

    public interface Callback {
        void onProgress(long scannedBytes, long totalBytes, int matchCount);
        void onComplete(SearchResult result);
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

    public void findPointersAsync(
            final File file,
            final long targetOffset,
            final long baseAddress,
            final int widthBytes,
            final boolean bigEndian,
            final NavigableMap<Long, Byte> edits,
            final Callback callback
    ) {
        cancelCurrent();
        final AtomicBoolean cancel = new AtomicBoolean(false);
        activeCancelFlag = cancel;
        executor.execute(() -> {
            try {
                final SearchResult res = scanFile(file, targetOffset, baseAddress, widthBytes, bigEndian, edits, cancel,
                        (s, t, c) -> mainHandler.post(() -> { if (!cancel.get()) callback.onProgress(s, t, c); }));
                if (!cancel.get()) mainHandler.post(() -> callback.onComplete(res));
            } catch (IllegalArgumentException | IOException e) {
                if (!cancel.get()) mainHandler.post(() -> callback.onError("Pointer scan failed: " + e.getMessage()));
            }
        });
    }

    public static byte[] encodePointer(long targetOffset, long baseAddress, int widthBytes, boolean bigEndian) {
        if (widthBytes != 2 && widthBytes != 4) {
            throw new IllegalArgumentException("Pointer width must be 2 or 4 bytes.");
        }
        long val = targetOffset + baseAddress;
        long maxVal = (widthBytes == 2) ? 0xFFFFL : 0xFFFFFFFFL;
        if (val < 0 || val > maxVal) {
            throw new IllegalArgumentException(String.format(java.util.Locale.US,
                    "Pointer value 0x%X out of %d-bit range.", val, widthBytes * 8));
        }
        byte[] out = new byte[widthBytes];
        for (int i = 0; i < widthBytes; i++) {
            int shift = bigEndian ? (widthBytes - 1 - i) * 8 : i * 8;
            out[i] = (byte) ((val >>> shift) & 0xFFL);
        }
        return out;
    }

    public static SearchResult scanFile(
            File file,
            long targetOffset,
            long baseAddress,
            int widthBytes,
            boolean bigEndian,
            NavigableMap<Long, Byte> edits,
            AtomicBoolean cancelFlag,
            ProgressListener progress
    ) throws IOException {
        byte[] needle = encodePointer(targetOffset, baseAddress, widthBytes, bigEndian);
        List<Long> matches = new ArrayList<>();
        boolean truncated = false;
        int overlap = needle.length - 1;

        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long fileSize = raf.length();
            byte[] buf = new byte[CHUNK_SIZE + overlap];
            int carry = 0;
            long chunkOffset = 0L;
            long lastReport = 0L;

            while (cancelFlag == null || !cancelFlag.get()) {
                int read = raf.read(buf, carry, CHUNK_SIZE);
                if (read <= 0) break;
                int totalInBuf = carry + read;
                PatchSession.applyToBuffer(edits, chunkOffset, buf, totalInBuf);

                int limit = totalInBuf - needle.length + 1;
                for (int i = 0; i < limit; i++) {
                    if (matchesAt(buf, i, needle)) {
                        matches.add(chunkOffset + i);
                        if (matches.size() >= MAX_RESULTS) {
                            truncated = true;
                            break;
                        }
                    }
                }
                if (truncated) break;

                long scanned = Math.min(fileSize, chunkOffset + totalInBuf);
                if (progress != null && scanned - lastReport >= 1024L * 1024L) {
                    lastReport = scanned;
                    progress.onProgress(scanned, fileSize, matches.size());
                }
                if (chunkOffset + totalInBuf >= fileSize) break;
                carry = Math.min(overlap, totalInBuf);
                System.arraycopy(buf, totalInBuf - carry, buf, 0, carry);
                chunkOffset += (totalInBuf - carry);
            }
        }
        return new SearchResult(targetOffset, baseAddress, widthBytes, bigEndian, needle, matches, truncated);
    }

    private static boolean matchesAt(byte[] buf, int pos, byte[] pat) {
        for (int i = 0; i < pat.length; i++) {
            if (buf[pos + i] != pat[i]) return false;
        }
        return true;
    }

    public void shutdown() {
        cancelCurrent();
        executor.shutdownNow();
    }
}
