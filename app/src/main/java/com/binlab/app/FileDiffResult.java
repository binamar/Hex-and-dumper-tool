package com.binlab.app;

import java.util.Collections;
import java.util.List;

public final class FileDiffResult {

    public final String origName;
    public final String patchedName;
    public final long origSize;
    public final long patchedSize;
    public final long bytesCompared;
    public final long totalChangedBytes;
    public final boolean truncated;
    public final List<DiffRange> ranges;

    public FileDiffResult(
            String origName,
            String patchedName,
            long origSize,
            long patchedSize,
            long bytesCompared,
            long totalChangedBytes,
            boolean truncated,
            List<DiffRange> ranges
    ) {
        this.origName = (origName == null) ? "" : origName;
        this.patchedName = (patchedName == null) ? "" : patchedName;
        this.origSize = origSize;
        this.patchedSize = patchedSize;
        this.bytesCompared = bytesCompared;
        this.totalChangedBytes = totalChangedBytes;
        this.truncated = truncated;
        this.ranges = Collections.unmodifiableList(ranges);
    }
}
