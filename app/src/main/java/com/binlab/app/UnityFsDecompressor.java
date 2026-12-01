package com.binlab.app;

import net.jpountz.lz4.LZ4Factory;

import org.tukaani.xz.LZMAInputStream;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;

public final class UnityFsDecompressor {

    public static final int COMP_NONE = 0;
    public static final int COMP_LZMA = 1;
    public static final int COMP_LZ4 = 2;
    public static final int COMP_LZ4HC = 3;

    private UnityFsDecompressor() {
    }

    public static byte[] decompressBytes(byte[] compressed, int uncompressedSize, int compType) throws IOException {
        if (uncompressedSize < 0) {
            throw new IOException("Negative uncompressed size: " + uncompressedSize);
        }
        if (uncompressedSize == 0) {
            return new byte[0];
        }
        if (compType == COMP_NONE) {
            if (compressed.length < uncompressedSize) {
                throw new IOException("Truncated uncompressed block.");
            }
            byte[] out = new byte[uncompressedSize];
            System.arraycopy(compressed, 0, out, 0, uncompressedSize);
            return out;
        }
        if (compType == COMP_LZ4 || compType == COMP_LZ4HC) {
            byte[] out = new byte[uncompressedSize];
            try {
                LZ4Factory.safeInstance().fastDecompressor().decompress(compressed, 0, out, 0, uncompressedSize);
                return out;
            } catch (RuntimeException e) {
                throw new IOException("LZ4 decompression failed: " + e.getMessage(), e);
            }
        }
        if (compType == COMP_LZMA) {
            if (compressed.length < 5) {
                throw new IOException("Truncated LZMA properties header.");
            }
            byte props = compressed[0];
            int dictSize = (compressed[1] & 0xFF)
                    | ((compressed[2] & 0xFF) << 8)
                    | ((compressed[3] & 0xFF) << 16)
                    | ((compressed[4] & 0xFF) << 24);
            byte[] out = new byte[uncompressedSize];
            try (LZMAInputStream lzmaIn = new LZMAInputStream(
                    new ByteArrayInputStream(compressed, 5, compressed.length - 5),
                    uncompressedSize, props, dictSize)) {
                int off = 0;
                while (off < uncompressedSize) {
                    int n = lzmaIn.read(out, off, uncompressedSize - off);
                    if (n <= 0) {
                        throw new IOException("Truncated LZMA stream.");
                    }
                    off += n;
                }
            }
            return out;
        }
        throw new IOException("Unsupported UnityFS compression type: " + compType);
    }

    public static void streamLzmaSlice(
            RandomAccessFile raf,
            UnityFsBlock block,
            long sliceStart,
            long sliceEnd,
            OutputStream out,
            byte[] scratch
    ) throws IOException {
        if (block.compressedSize < 5) {
            throw new IOException("Truncated LZMA block header.");
        }
        raf.seek(block.fileOffset);
        byte[] hdr = new byte[5];
        raf.readFully(hdr);
        byte props = hdr[0];
        int dictSize = (hdr[1] & 0xFF)
                | ((hdr[2] & 0xFF) << 8)
                | ((hdr[3] & 0xFF) << 16)
                | ((hdr[4] & 0xFF) << 24);

        InputStream bounded = new BoundedRafInputStream(raf, block.compressedSize - 5);
        try (LZMAInputStream lzmaIn = new LZMAInputStream(
                new BufferedInputStream(bounded, 16384),
                block.uncompressedSize, props, dictSize)) {
            long pos = 0L;
            while (pos < sliceEnd) {
                int toRead = (int) Math.min(scratch.length, sliceEnd - pos);
                int n = lzmaIn.read(scratch, 0, toRead);
                if (n <= 0) {
                    throw new IOException("Unexpected EOF in LZMA block.");
                }
                long chunkEnd = pos + n;
                if (chunkEnd > sliceStart) {
                    int writeStart = (int) Math.max(0L, sliceStart - pos);
                    int writeLen = (int) (Math.min(chunkEnd, sliceEnd) - (pos + writeStart));
                    if (writeLen > 0) {
                        out.write(scratch, writeStart, writeLen);
                    }
                }
                pos = chunkEnd;
            }
        }
    }

    private static final class BoundedRafInputStream extends InputStream {
        private final RandomAccessFile raf;
        private long remaining;

        BoundedRafInputStream(RandomAccessFile raf, long remaining) {
            this.raf = raf;
            this.remaining = remaining;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) return -1;
            int b = raf.read();
            if (b >= 0) remaining--;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (remaining <= 0) return -1;
            int toRead = (int) Math.min(len, remaining);
            int n = raf.read(b, off, toRead);
            if (n > 0) remaining -= n;
            return n;
        }
    }
}
