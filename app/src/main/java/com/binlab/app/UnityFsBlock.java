package com.binlab.app;

public final class UnityFsBlock {

    public final int index;
    public final long fileOffset;
    public final long compressedSize;
    public final long uncompressedSize;
    public final int flags;
    public final long virtualStart;

    public UnityFsBlock(
            int index,
            long fileOffset,
            long compressedSize,
            long uncompressedSize,
            int flags,
            long virtualStart
    ) {
        this.index = index;
        this.fileOffset = fileOffset;
        this.compressedSize = compressedSize;
        this.uncompressedSize = uncompressedSize;
        this.flags = flags;
        this.virtualStart = virtualStart;
    }

    public int compressionType() {
        return flags & 0x3F;
    }

    public long virtualEnd() {
        return virtualStart + uncompressedSize;
    }
}
