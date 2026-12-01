package com.binlab.app;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class UnityFsParser {

    public interface Callback {
        void onSuccess(UnityFsArchive archive);
        void onError(String message);
    }

    private static final int FLAG_COMPRESSION_MASK = 0x3F;
    private static final int FLAG_COMBINED_INFO = 0x40;
    private static final int FLAG_BLOCKS_INFO_AT_END = 0x80;
    private static final int FLAG_BLOCK_INFO_PADDING_AT_START = 0x200;
    private static final int MAX_BLOCKS_INFO_BYTES = 32 * 1024 * 1024;
    private static final int MAX_ENTRIES = 500_000;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static UnityFsArchive parse(File file) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long fileLen = raf.length();
            if (fileLen < 32) {
                throw new IOException("File too small to be a UnityFS bundle.");
            }
            String signature = readCString(raf, 64);
            if (!"UnityFS".equals(signature)) {
                throw new IOException("Not a UnityFS bundle (signature: \"" + signature + "\").");
            }
            int version = raf.readInt();
            String unityVersion = readCString(raf, 128);
            String unityRevision = readCString(raf, 128);
            long totalSize = raf.readLong();
            int compressedInfoSize = raf.readInt();
            int uncompressedInfoSize = raf.readInt();
            int flags = raf.readInt();

            if (compressedInfoSize <= 0 || compressedInfoSize > MAX_BLOCKS_INFO_BYTES
                    || uncompressedInfoSize < 0 || uncompressedInfoSize > MAX_BLOCKS_INFO_BYTES) {
                throw new IOException("Invalid UnityFS blocksInfo size.");
            }

            if (version >= 7) {
                align16(raf);
            }

            long blocksInfoOffset;
            long blocksDataOffset;
            if ((flags & FLAG_BLOCKS_INFO_AT_END) != 0) {
                blocksDataOffset = raf.getFilePointer();
                long refEnd = (totalSize > 0 && totalSize <= fileLen) ? totalSize : fileLen;
                blocksInfoOffset = refEnd - compressedInfoSize;
            } else {
                blocksInfoOffset = raf.getFilePointer();
                blocksDataOffset = blocksInfoOffset + compressedInfoSize;
            }
            if ((flags & FLAG_BLOCK_INFO_PADDING_AT_START) != 0) {
                blocksDataOffset = (blocksDataOffset + 15L) & ~15L;
            }
            if (blocksInfoOffset < 0 || blocksInfoOffset + compressedInfoSize > fileLen) {
                throw new IOException("UnityFS blocksInfo extends outside file bounds.");
            }

            byte[] compressedInfo = new byte[compressedInfoSize];
            raf.seek(blocksInfoOffset);
            raf.readFully(compressedInfo);

            byte[] infoBytes = UnityFsDecompressor.decompressBytes(
                    compressedInfo, uncompressedInfoSize, flags & FLAG_COMPRESSION_MASK
            );
            return parseBlocksAndDirectory(
                    signature, version, unityVersion, unityRevision, totalSize, flags,
                    blocksDataOffset, fileLen, infoBytes
            );
        }
    }

    private static UnityFsArchive parseBlocksAndDirectory(
            String signature,
            int version,
            String unityVersion,
            String unityRevision,
            long totalSize,
            int flags,
            long blocksDataOffset,
            long fileLen,
            byte[] infoBytes
    ) throws IOException {
        if (infoBytes.length < 20) {
            throw new IOException("Truncated UnityFS blocksInfo payload.");
        }
        ByteBuffer bb = ByteBuffer.wrap(infoBytes).order(ByteOrder.BIG_ENDIAN);
        bb.position(16); // skip 16-byte uncompressedDataHash

        int blockCount = bb.getInt();
        if (blockCount < 0 || blockCount > MAX_ENTRIES) {
            throw new IOException("Invalid blockCount: " + blockCount);
        }

        List<UnityFsBlock> blocks = new ArrayList<>(blockCount);
        long curFilePos = blocksDataOffset;
        long curVirtualPos = 0L;
        for (int i = 0; i < blockCount; i++) {
            if (bb.remaining() < 10) {
                throw new IOException("Truncated UnityFS block table at index " + i);
            }
            long uncomp = bb.getInt() & 0xFFFFFFFFL;
            long comp = bb.getInt() & 0xFFFFFFFFL;
            int bFlags = bb.getShort() & 0xFFFF;
            if (curFilePos + comp > fileLen) {
                throw new IOException("Block #" + i + " extends past file end.");
            }
            blocks.add(new UnityFsBlock(i, curFilePos, comp, uncomp, bFlags, curVirtualPos));
            curFilePos += comp;
            curVirtualPos += uncomp;
        }

        List<UnityFsNode> nodes = new ArrayList<>();
        if ((flags & FLAG_COMBINED_INFO) != 0 && bb.remaining() >= 4) {
            int nodeCount = bb.getInt();
            if (nodeCount < 0 || nodeCount > MAX_ENTRIES) {
                throw new IOException("Invalid nodeCount: " + nodeCount);
            }
            for (int i = 0; i < nodeCount; i++) {
                if (bb.remaining() < 20) {
                    throw new IOException("Truncated UnityFS directory table at index " + i);
                }
                long offset = bb.getLong();
                long size = bb.getLong();
                int nFlags = bb.getInt();
                String path = readBufferCString(bb);
                nodes.add(new UnityFsNode(offset, size, nFlags, path));
            }
        }
        return new UnityFsArchive(signature, version, unityVersion, unityRevision, totalSize, flags, blocks, nodes);
    }

    private static String readCString(RandomAccessFile raf, int maxLen) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(32);
        for (int i = 0; i < maxLen; i++) {
            int b = raf.read();
            if (b <= 0) {
                break;
            }
            baos.write(b);
        }
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String readBufferCString(ByteBuffer bb) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(64);
        while (bb.hasRemaining()) {
            byte b = bb.get();
            if (b == 0) {
                break;
            }
            baos.write(b);
        }
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void align16(RandomAccessFile raf) throws IOException {
        long pos = raf.getFilePointer();
        long aligned = (pos + 15L) & ~15L;
        if (aligned != pos) {
            raf.seek(aligned);
        }
    }

    public void parseAsync(final File file, final Callback callback) {
        executor.execute(() -> {
            try {
                final UnityFsArchive archive = parse(file);
                mainHandler.post(() -> callback.onSuccess(archive));
            } catch (final IOException e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
