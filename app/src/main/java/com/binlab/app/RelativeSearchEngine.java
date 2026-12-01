package com.binlab.app;

import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RelativeSearchEngine {

    public static final int MAX_MATCHES = 2000;
    private static final int CHUNK_SIZE = 65536;
    private static final int MAX_WORD_LEN = 64;

    public static final class Result {
        public final String word;
        public final List<RelativeMatch> matches;
        public final boolean truncated;

        public Result(String word, List<RelativeMatch> matches, boolean truncated) {
            this.word = word;
            this.matches = Collections.unmodifiableList(matches);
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

    public void searchAsync(
            final File file,
            final String word,
            final NavigableMap<Long, Byte> edits,
            final Callback callback
    ) {
        cancelCurrent();
        final AtomicBoolean cancel = new AtomicBoolean(false);
        activeCancelFlag = cancel;
        executor.execute(() -> {
            try {
                final Result res = scanFile(file, word, edits, cancel,
                        (s, t, c) -> mainHandler.post(() -> { if (!cancel.get()) callback.onProgress(s, t, c); }));
                if (!cancel.get()) mainHandler.post(() -> callback.onComplete(res));
            } catch (final IOException e) {
                if (!cancel.get()) mainHandler.post(() -> callback.onError("Relative search failed: " + e.getMessage()));
            }
        });
    }

    public static Result scanFile(
            File file,
            String word,
            NavigableMap<Long, Byte> edits,
            AtomicBoolean cancelFlag,
            ProgressListener progress
    ) throws IOException {
        if (word == null || word.length() < 2 || word.length() > MAX_WORD_LEN) {
            throw new IOException("Enter a word between 2 and 64 characters.");
        }
        int patLen = word.length();
        int[] diffs = new int[patLen - 1];
        for (int i = 0; i < diffs.length; i++) {
            diffs[i] = word.charAt(i + 1) - word.charAt(i);
        }

        List<RelativeMatch> matches = new ArrayList<>();
        boolean truncated = false;
        int overlap = patLen - 1;

        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long fileSize = raf.length();
            if (fileSize < patLen) return new Result(word, matches, false);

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
                    if (matchesPattern(buffer, i, diffs)) {
                        if (matches.size() >= MAX_MATCHES) {
                            truncated = true;
                            break;
                        }
                        matches.add(new RelativeMatch(chunkOffset + i, Arrays.copyOfRange(buffer, i, i + patLen)));
                    }
                }
                if (truncated) break;

                long scannedTo = chunkOffset + totalInBuf;
                if (progress != null && scannedTo - lastReport >= 1024L * 1024L) {
                    lastReport = scannedTo;
                    progress.onProgress(scannedTo, fileSize, matches.size());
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
        return new Result(word, matches, truncated);
    }

    private static boolean matchesPattern(byte[] buf, int pos, int[] diffs) {
        for (int j = 0; j < diffs.length; j++) {
            int cur = buf[pos + j] & 0xFF;
            int next = buf[pos + j + 1] & 0xFF;
            if ((next - cur) != diffs[j]) return false;
        }
        return true;
    }

    public static Map<Integer, Character> buildTableFromMatch(String word, byte[] matchedBytes) {
        Map<Integer, Character> map = new LinkedHashMap<>();
        if (word == null || matchedBytes == null || word.isEmpty() || matchedBytes.length != word.length()) {
            return map;
        }
        int shift = (matchedBytes[0] & 0xFF) - word.charAt(0);
        boolean hasUpper = false, hasLower = false, hasDigit = false;
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            if (c >= 'A' && c <= 'Z') hasUpper = true;
            else if (c >= 'a' && c <= 'z') hasLower = true;
            else if (c >= '0' && c <= '9') hasDigit = true;
        }
        if (hasUpper) addRange(map, 'A', 'Z', shift);
        if (hasLower) addRange(map, 'a', 'z', shift);
        if (hasDigit) addRange(map, '0', '9', shift);
        for (int i = 0; i < word.length(); i++) {
            map.put(matchedBytes[i] & 0xFF, word.charAt(i));
        }
        return map;
    }

    private static void addRange(Map<Integer, Character> map, char start, char end, int shift) {
        for (char c = start; c <= end; c++) {
            int b = c + shift;
            if (b >= 0 && b <= 255) map.put(b, c);
        }
    }

    public void shutdown() {
        cancelCurrent();
        executor.shutdownNow();
    }
}
