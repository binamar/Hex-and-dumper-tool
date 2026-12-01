package com.binlab.app;

public final class UnityFsNode {

    public final long offset;
    public final long size;
    public final int flags;
    public final String path;

    public UnityFsNode(long offset, long size, int flags, String path) {
        this.offset = offset;
        this.size = size;
        this.flags = flags;
        this.path = path;
    }

    public String fileNameOnly() {
        if (path == null || path.isEmpty()) {
            return "extracted.bin";
        }
        int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        String name = (slash >= 0) ? path.substring(slash + 1) : path;
        return name.isEmpty() ? "extracted.bin" : name;
    }
}
