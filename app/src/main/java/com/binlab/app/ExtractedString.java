package com.binlab.app;

public final class ExtractedString {

    public final long offset;
    public final String encoding;
    public final String text;

    public ExtractedString(long offset, String encoding, String text) {
        this.offset = offset;
        this.encoding = encoding;
        this.text = text;
    }
}
