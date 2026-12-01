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

public final class RomFreeSpaceEngine {

    public static final int MAX_RESULTS = 2000;
    private static final int CHUNK_SIZE = 65536;

    public static final class FreeRun {
        public final long offset;
        public final int length;
        public final int fillByte;

        public FreeRun(long offset, int length, int fillByte) {
            this.offset = offset;
            this.length = length;
            this.fillByte = fillByte & 0xFF;
        }
    }

    public static final class ScanResult {
        public final List<FreeRun> runs;
        public final boolean truncated;

        public ScanResult(List<FreeRun> runs, boolean truncated) {
            this.runs = Collections.unmodifiableList(runs);
            this.truncated = truncated;
        }
    }

    public interface Callback {
        void onProgress(long scannedBytes, long totalBytes, int count);
        void onComplete(ScanResult result);
        void onError(String message);
    }

    public interface ProgressListener {
        void onProgress(long scannedBytes, long totalBytes, int count);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private AtomicBoolean activeCancelFlag;

    public void cancelCurrent() {
        if (activeCancelFlag != null) activeCancelFlag.set(true);
    }

    public void scanAsync(
            final File file,
            final int fillByte,
            final int minLength,
            final NavigableMap<Long, Byte> edits,
            final Callback callback
    ) {
        cancelCurrent();
        final AtomicBoolean cancel = new AtomicBoolean(false);
        activeCancelFlag = cancel;
        executor.execute(() -> {
            try {
                final ScanResult res = scanFile(file, fillByte, minLength, edits, cancel,
                        (s, t, c) -> mainHandler.post(() -> { if (!cancel.get()) callback.onProgress(s, t, c); }));
                if (!cancel.get()) mainHandler.post(() -> callback.onComplete(res));
            } catch (IOException e) {
                if (!cancel.get()) mainHandler.post(() -> callback.onError("Free space scan failed: " + e.getMessage()));
            }
        });
    }

    public static ScanResult scanFile(
            File file,
            int fillByte,
            int minLength,
            NavigableMap<Long, Byte> edits,
            AtomicBoolean cancelFlag,
            ProgressListener progress
    ) throws IOException {
        int safeMin = Math.max(4, minLength);
        byte target = (byte) (fillByte & 0xFF);
        List<FreeRun> runs = new ArrayList<>();
        boolean truncated = false;

        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long fileSize = raf.length();
            byte[] buf = new byte[CHUNK_SIZE];
            long chunkOffset = 0L;
            long runStart = -1L;
            long runLen = 0L;
            long lastReport = 0L;

            while (cancelFlag == null || !cancelFlag.get()) {
                int read = raf.read(buf);
                if (read <= 0) break;
                PatchSession.applyToBuffer(edits, chunkOffset, buf, read);

                for (int i = 0; i < read; i++) {
                    if (buf[i] == target) {
                        if (runStart < 0) {
                            runStart = chunkOffset + i;
                            runLen = 1L;
                        } else {
                            runLen++;
                        }
                    } else {
                        if (runStart >= 0 && runLen >= safeMin) {
                            runs.add(new FreeRun(runStart, (int) Math.min(runLen, Integer.MAX_VALUE), target));
                            if (runs.size() >= MAX_RESULTS) {
                                truncated = true;
                                break;
                            }
                        }
                        runStart = -1L;
                        runLen = 0L;
                    }
                }
                if (truncated) break;

                chunkOffset += read;
                if (progress != null && chunkOffset - lastReport >= 1024L * 1024L) {
                    lastReport = chunkOffset;
                    progress.onProgress(chunkOffset, fileSize, runs.size());
                }
            }
            if (!truncated && (cancelFlag == null || !cancelFlag.get()) && runStart >= 0 && runLen >= safeMin) {
                runs.add(new FreeRun(runStart, (int) Math.min(runLen, Integer.MAX_VALUE), target));
            }
        }
        return new ScanResult(runs, truncated);
    }

    public void shutdown() {
        cancelCurrent();
        executor.shutdownNow();
    }
}
