package com.binlab.app;

import java.util.Collections;
import java.util.List;

public final class UnityFsArchive {

    public final String signature;
    public final int version;
    public final String unityVersion;
    public final String unityRevision;
    public final long totalSize;
    public final int flags;
    public final List<UnityFsBlock> blocks;
    public final List<UnityFsNode> nodes;

    public UnityFsArchive(
            String signature,
            int version,
            String unityVersion,
            String unityRevision,
            long totalSize,
            int flags,
            List<UnityFsBlock> blocks,
            List<UnityFsNode> nodes
    ) {
        this.signature = signature;
        this.version = version;
        this.unityVersion = unityVersion;
        this.unityRevision = unityRevision;
        this.totalSize = totalSize;
        this.flags = flags;
        this.blocks = Collections.unmodifiableList(blocks);
        this.nodes = Collections.unmodifiableList(nodes);
    }
}
