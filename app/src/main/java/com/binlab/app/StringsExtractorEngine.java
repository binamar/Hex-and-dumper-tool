package com.binlab.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class StringsExtractorEngine {

    public static final int MAX_PREVIEW_ITEMS = 2000;
    private static final int BUFFER_SIZE = 65536;
    private static final int MAX_STRING_LEN = 512;
    private static final long PROGRESS_STEP = 512L * 1024L;

    public interface ScanCallback {
        void onProgress(long bytesScanned, long totalBytes, int foundCount);
        void onSuccess(StringsScanResult result);
        void onError(String message);
    }

    public interface ExportCallback {
        void onExported(int totalCount);
        void onError(String message);
    }

    public interface ProgressListener {
        void onProgress(long bytesScanned, int foundCount);
    }

    private static final class Utf16Lane {
        final StringBuilder buf = new StringBuilder();
        long startOffset = 0L;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled = false;

    public void scanAsync(
            Context context,
            final File inputFile,
            final int minLength,
            final ScanCallback callback
    ) {
        final Context appContext = context.getApplicationContext();
        cancelled = false;
        executor.execute(() -> {
            File dir = new File(appContext.getCacheDir(), "strings");
            if (!dir.exists() && !dir.mkdirs()) {
                mainHandler.post(() -> callback.onError("Cannot create strings cache folder."));
                return;
            }
            File outFile = new File(dir, "strings_extract.txt");
            final long total = inputFile.length();
            try {
                final StringsScanResult result = scanFileToDisk(
                        inputFile, outFile, minLength,
                        (scanned, found) -> mainHandler.post(() -> callback.onProgress(scanned, total, found))
                );
                if (!cancelled) {
                    mainHandler.post(() -> callback.onSuccess(result));
                }
            } catch (final IOException e) {
                if (!cancelled) {
                    mainHandler.post(() -> callback.onError("Strings scan failed: " + e.getMessage()));
                }
            }
        });
    }

    public void exportTxtAsync(
            Context context,
            final File sourceTxtFile,
            final Uri destUri,
            final int totalCount,
            final ExportCallback callback
    ) {
        final Context appContext = context.getApplicationContext();
        executor.execute(() -> {
            try (InputStream in = new FileInputStream(sourceTxtFile);
                 OutputStream out = appContext.getContentResolver().openOutputStream(destUri)) {
                if (out == null) throw new IOException("Cannot open destination .txt file.");
                byte[] buf = new byte[BUFFER_SIZE];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                out.flush();
                mainHandler.post(() -> callback.onExported(totalCount));
            } catch (final IOException e) {
                mainHandler.post(() -> callback.onError("Export strings failed: " + e.getMessage()));
            }
        });
    }

    public static StringsScanResult scanFileToDisk(
            File inputFile,
            File outputFile,
            int minLength,
            ProgressListener progress
    ) throws IOException {
        int safeMin = Math.max(2, minLength);
        List<ExtractedString> preview = new ArrayList<>();
        int[] totalHolder = new int[]{0};

        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(inputFile), BUFFER_SIZE);
             BufferedWriter writer = new BufferedWriter(
                     new OutputStreamWriter(new FileOutputStream(outputFile), StandardCharsets.UTF_8), BUFFER_SIZE)) {
            byte[] buf = new byte[BUFFER_SIZE];
            StringBuilder asciiBuf = new StringBuilder();
            long asciiStart = 0L;
            Utf16Lane[] lanes = new Utf16Lane[]{new Utf16Lane(), new Utf16Lane()};
            boolean hasPrev = false;
            int prevByte = 0;

            long offset = 0L;
            long lastProgress = 0L;
            int read;
            while ((read = in.read(buf)) != -1) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new IOException("Strings scan interrupted.");
                }
                for (int i = 0; i < read; i++) {
                    int b = buf[i] & 0xFF;
                    long pos = offset + i;

                    if (b >= 0x20 && b <= 0x7E) {
                        if (asciiBuf.length() == 0) asciiStart = pos;
                        asciiBuf.append((char) b);
                        if (asciiBuf.length() >= MAX_STRING_LEN) {
                            emit(writer, preview, totalHolder, asciiStart, "ASCII", asciiBuf.toString());
                            asciiBuf.setLength(0);
                        }
                    } else if (asciiBuf.length() > 0) {
                        if (asciiBuf.length() >= safeMin) {
                            emit(writer, preview, totalHolder, asciiStart, "ASCII", asciiBuf.toString());
                        }
                        asciiBuf.setLength(0);
                    }

                    if (!hasPrev) {
                        prevByte = b;
                        hasPrev = true;
                    } else {
                        long lowPos = pos - 1L;
                        Utf16Lane lane = lanes[(int) (lowPos & 1L)];
                        if (prevByte >= 0x20 && prevByte <= 0x7E && b == 0x00) {
                            if (lane.buf.length() == 0) lane.startOffset = lowPos;
                            lane.buf.append((char) prevByte);
                            if (lane.buf.length() >= MAX_STRING_LEN) {
                                emit(writer, preview, totalHolder, lane.startOffset, "UTF-16LE", lane.buf.toString());
                                lane.buf.setLength(0);
                            }
                        } else if (lane.buf.length() > 0) {
                            if (lane.buf.length() >= safeMin) {
                                emit(writer, preview, totalHolder, lane.startOffset, "UTF-16LE", lane.buf.toString());
                            }
                            lane.buf.setLength(0);
                        }
                        prevByte = b;
                    }
                }
                offset += read;
                if (progress != null && offset - lastProgress >= PROGRESS_STEP) {
                    lastProgress = offset;
                    progress.onProgress(offset, totalHolder[0]);
                }
            }

            if (asciiBuf.length() >= safeMin) {
                emit(writer, preview, totalHolder, asciiStart, "ASCII", asciiBuf.toString());
            }
            for (Utf16Lane lane : lanes) {
                if (lane.buf.length() >= safeMin) {
                    emit(writer, preview, totalHolder, lane.startOffset, "UTF-16LE", lane.buf.toString());
                }
            }
            writer.flush();
            return new StringsScanResult(outputFile, offset, safeMin, totalHolder[0], preview);
        }
    }

    private static void emit(
            BufferedWriter writer,
            List<ExtractedString> preview,
            int[] totalHolder,
            long offset,
            String encoding,
            String text
    ) throws IOException {
        writer.write(String.format(Locale.US, "0x%08X [%s] %s\n", offset, encoding, text));
        totalHolder[0]++;
        if (preview.size() < MAX_PREVIEW_ITEMS) {
            preview.add(new ExtractedString(offset, encoding, text));
        }
    }

    public void shutdown() {
        cancelled = true;
        executor.shutdownNow();
    }
}
