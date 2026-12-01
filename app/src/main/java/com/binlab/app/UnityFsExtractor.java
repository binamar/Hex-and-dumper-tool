package com.binlab.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class UnityFsExtractor {

    public interface Callback {
        void onProgress(String status);
        void onSuccess(String fileName, long size);
        void onError(String message);
    }

    private static final int IO_BUF_SIZE = 65536;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled = false;

    public void extractNodeAsync(
            Context context,
            final File bundleFile,
            final UnityFsArchive archive,
            final UnityFsNode node,
            final Uri destUri,
            final Callback callback
    ) {
        final Context appContext = context.getApplicationContext();
        executor.execute(() -> {
            try (OutputStream out = appContext.getContentResolver().openOutputStream(destUri)) {
                if (out == null) {
                    throw new IOException("Cannot open destination URI for writing.");
                }
                extractNode(bundleFile, archive, node, out, status ->
                        mainHandler.post(() -> callback.onProgress(status)));
                out.flush();
                mainHandler.post(() -> callback.onSuccess(node.fileNameOnly(), node.size));
            } catch (final IOException e) {
                mainHandler.post(() -> callback.onError("Extract failed: " + e.getMessage()));
            }
        });
    }

    public void extractNode(
            File bundleFile,
            UnityFsArchive archive,
            UnityFsNode node,
            OutputStream out,
            ProgressSink progress
    ) throws IOException {
        if (node.offset < 0 || node.size < 0) {
            throw new IOException("Invalid internal file range.");
        }
        if (node.size == 0) {
            return;
        }
        long targetStart = node.offset;
        long targetEnd = node.offset + node.size;
        byte[] scratch = new byte[IO_BUF_SIZE];
        long totalWritten = 0L;

        try (RandomAccessFile raf = new RandomAccessFile(bundleFile, "r")) {
            for (UnityFsBlock block : archive.blocks) {
                if (cancelled) {
                    throw new IOException("Cancelled");
                }
                long blkStart = block.virtualStart;
                long blkEnd = block.virtualEnd();
                if (blkEnd <= targetStart || blkStart >= targetEnd) {
                    continue;
                }
                long sliceStart = Math.max(0L, targetStart - blkStart);
                long sliceEnd = Math.min(block.uncompressedSize, targetEnd - blkStart);
                if (progress != null) {
                    progress.onStatus("Extracting block " + (block.index + 1) + "/" + archive.blocks.size());
                }
                writeBlockSlice(raf, block, sliceStart, sliceEnd, out, scratch);
                totalWritten += (sliceEnd - sliceStart);
            }
        }
        if (totalWritten != node.size) {
            throw new IOException("Incomplete extraction: expected " + node.size + " bytes, got " + totalWritten);
        }
    }

    private static void writeBlockSlice(
            RandomAccessFile raf,
            UnityFsBlock block,
            long sliceStart,
            long sliceEnd,
            OutputStream out,
            byte[] scratch
    ) throws IOException {
        int compType = block.compressionType();
        if (compType == UnityFsDecompressor.COMP_NONE) {
            raf.seek(block.fileOffset + sliceStart);
            long remaining = sliceEnd - sliceStart;
            while (remaining > 0) {
                int toRead = (int) Math.min(scratch.length, remaining);
                int n = raf.read(scratch, 0, toRead);
                if (n <= 0) {
                    throw new IOException("Unexpected EOF in uncompressed block.");
                }
                out.write(scratch, 0, n);
                remaining -= n;
            }
            return;
        }
        if (compType == UnityFsDecompressor.COMP_LZMA) {
            UnityFsDecompressor.streamLzmaSlice(raf, block, sliceStart, sliceEnd, out, scratch);
            return;
        }
        if (compType == UnityFsDecompressor.COMP_LZ4 || compType == UnityFsDecompressor.COMP_LZ4HC) {
            if (block.compressedSize > 64 * 1024 * 1024 || block.uncompressedSize > 64 * 1024 * 1024) {
                throw new IOException("LZ4 block exceeds 64MB safety bound.");
            }
            byte[] comp = new byte[(int) block.compressedSize];
            raf.seek(block.fileOffset);
            raf.readFully(comp);
            byte[] decomp = UnityFsDecompressor.decompressBytes(comp, (int) block.uncompressedSize, compType);
            out.write(decomp, (int) sliceStart, (int) (sliceEnd - sliceStart));
            return;
        }
        throw new IOException("Unsupported block compression type: " + compType);
    }

    public interface ProgressSink {
        void onStatus(String status);
    }

    public void shutdown() {
        cancelled = true;
        executor.shutdownNow();
    }
}
