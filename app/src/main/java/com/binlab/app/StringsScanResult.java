package com.binlab.app;

import java.io.File;
import java.util.Collections;
import java.util.List;

public final class StringsScanResult {

    public final File outputFile;
    public final long bytesScanned;
    public final int minLength;
    public final int totalCount;
    public final List<ExtractedString> previewItems;

    public StringsScanResult(
            File outputFile,
            long bytesScanned,
            int minLength,
            int totalCount,
            List<ExtractedString> previewItems
    ) {
        this.outputFile = outputFile;
        this.bytesScanned = bytesScanned;
        this.minLength = minLength;
        this.totalCount = totalCount;
        this.previewItems = Collections.unmodifiableList(previewItems);
    }
}
