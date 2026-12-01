package com.binlab.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FileDiffEngine {

    public static final int MAX_RANGES = 5000;
    private static final int PAGE_SIZE = 65536;
    private static final int PREVIEW_LEN = 8;
    private static final long PROGRESS_STEP = 512L * 1024L;

    public interface StreamSource {
        InputStream open(Context context) throws IOException;
        String getName();
        long getKnownSize();
        boolean isFileBacked();
    }

    public interface DiffCallback {
        void onProgress(long bytesCompared, long totalExpected);
        void onSuccess(FileDiffResult result);
        void onError(String message);
    }

    public interface ProgressListener {
        void onProgress(long bytesCompared);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled = false;

    public static StreamSource fromUri(final Uri uri, final String name, final long knownSize) {
        return new StreamSource() {
            @Override public InputStream open(Context context) throws IOException {
                InputStream in = context.getContentResolver().openInputStream(uri);
                if (in == null) throw new IOException("Cannot open selected file: " + name);
                return in;
            }
            @Override public String getName() { return name; }
            @Override public long getKnownSize() { return knownSize; }
            @Override public boolean isFileBacked() { return false; }
        };
    }

    public static StreamSource fromFile(final File file, final String name) {
        return new StreamSource() {
            @Override public InputStream open(Context context) throws IOException {
                return new FileInputStream(file);
            }
            @Override public String getName() { return name; }
            @Override public long getKnownSize() { return file.length(); }
            @Override public boolean isFileBacked() { return true; }
        };
    }

    public void compareAsync(
            Context context,
            final StreamSource orig,
            final StreamSource patched,
            final DiffCallback callback
    ) {
        final Context appContext = context.getApplicationContext();
        cancelled = false;
        executor.execute(() -> {
            long expected = (orig.getKnownSize() >= 0 && patched.getKnownSize() >= 0)
                    ? Math.min(orig.getKnownSize(), patched.getKnownSize())
                    : -1L;
            try (InputStream inA = orig.open(appContext);
                 InputStream inB = patched.open(appContext)) {
                final FileDiffResult res = compareStreams(
                        inA, inB, orig.getName(), patched.getName(),
                        orig.getKnownSize(), patched.getKnownSize(),
                        bytes -> mainHandler.post(() -> callback.onProgress(bytes, expected))
                );
                if (!cancelled) {
                    mainHandler.post(() -> callback.onSuccess(res));
                }
            } catch (final IOException e) {
                if (!cancelled) {
                    mainHandler.post(() -> callback.onError("Diff failed: " + e.getMessage()));
                }
            }
        });
    }

    public static FileDiffResult compareStreams(
            InputStream origIn,
            InputStream patchedIn,
            String origName,
            String patchedName,
            long origSize,
            long patchedSize,
            ProgressListener progress
    ) throws IOException {
        byte[] bufA = new byte[PAGE_SIZE];
        byte[] bufB = new byte[PAGE_SIZE];
        List<DiffRange> ranges = new ArrayList<>();
        long offset = 0L;
        long lastProgress = 0L;
        long totalChanged = 0L;
        boolean inRange = false;
        long rangeStart = 0L;
        long rangeLen = 0L;
        byte[] oldPrev = new byte[PREVIEW_LEN];
        byte[] newPrev = new byte[PREVIEW_LEN];
        int oldPrevLen = 0;
        int newPrevLen = 0;
        boolean truncated = false;
        long measuredA = 0L;
        long measuredB = 0L;

        while (!Thread.currentThread().isInterrupted()) {
            int nA = readUpTo(origIn, bufA);
            int nB = readUpTo(patchedIn, bufB);
            measuredA += nA;
            measuredB += nB;
            int common = Math.min(nA, nB);
            if (common == 0) break;

            for (int i = 0; i < common; i++) {
                if (bufA[i] != bufB[i]) {
                    if (!inRange) {
                        if (ranges.size() >= MAX_RANGES) {
                            truncated = true;
                            offset += i;
                            break;
                        }
                        inRange = true;
                        rangeStart = offset + i;
                        rangeLen = 0L;
                        oldPrevLen = 0;
                        newPrevLen = 0;
                    }
                    totalChanged++;
                    if (oldPrevLen < PREVIEW_LEN) {
                        oldPrev[oldPrevLen++] = bufA[i];
                        newPrev[newPrevLen++] = bufB[i];
                    }
                    rangeLen++;
                } else if (inRange) {
                    ranges.add(new DiffRange(rangeStart, rangeLen,
                            Arrays.copyOf(oldPrev, oldPrevLen), Arrays.copyOf(newPrev, newPrevLen)));
                    inRange = false;
                }
            }
            if (truncated) break;

            offset += common;
            if (progress != null && offset - lastProgress >= PROGRESS_STEP) {
                lastProgress = offset;
                progress.onProgress(offset);
            }
            if (nA < PAGE_SIZE || nB < PAGE_SIZE) break;
        }

        if (inRange && !truncated && ranges.size() < MAX_RANGES) {
            ranges.add(new DiffRange(rangeStart, rangeLen,
                    Arrays.copyOf(oldPrev, oldPrevLen), Arrays.copyOf(newPrev, newPrevLen)));
        }

        long finalOrigSize = (origSize >= 0) ? origSize : measuredA;
        long finalPatchedSize = (patchedSize >= 0) ? patchedSize : measuredB;
        return new FileDiffResult(
                origName, patchedName, finalOrigSize, finalPatchedSize,
                offset, totalChanged, truncated, ranges
        );
    }

    private static int readUpTo(InputStream in, byte[] buf) throws IOException {
        int total = 0;
        while (total < buf.length) {
            int n = in.read(buf, total, buf.length - total);
            if (n == -1) break;
            total += n;
        }
        return total;
    }

    public void shutdown() {
        cancelled = true;
        executor.shutdownNow();
    }
}
