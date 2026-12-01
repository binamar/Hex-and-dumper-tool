package com.binlab.app;

import java.util.Collections;
import java.util.List;

public final class PatchImportResult {

    public static final class VerifiedPatch {
        public final PatchRecord record;
        public final byte[] diskBaseBytes;

        public VerifiedPatch(PatchRecord record, byte[] diskBaseBytes) {
            this.record = record;
            this.diskBaseBytes = diskBaseBytes;
        }
    }

    public final String sourceFileName;
    public final long sourceFileSize;
    public final long targetFileSize;
    public final List<VerifiedPatch> verifiedPatches;
    public final List<String> skippedReasons;

    public PatchImportResult(
            String sourceFileName,
            long sourceFileSize,
            long targetFileSize,
            List<VerifiedPatch> verifiedPatches,
            List<String> skippedReasons
    ) {
        this.sourceFileName = sourceFileName == null ? "" : sourceFileName;
        this.sourceFileSize = sourceFileSize;
        this.targetFileSize = targetFileSize;
        this.verifiedPatches = Collections.unmodifiableList(verifiedPatches);
        this.skippedReasons = Collections.unmodifiableList(skippedReasons);
    }
}
