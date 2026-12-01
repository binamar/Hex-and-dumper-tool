package com.binlab.app;

public final class SearchMatchItem {

    public final long offset;
    public final int matchLength;
    public final int spanLength;
    public final boolean isNumber;
    public final boolean isText;
    public final String textPreview;
    public final String hexPreview;

    public SearchMatchItem(
            long offset,
            int matchLength,
            int spanLength,
            boolean isNumber,
            boolean isText,
            String textPreview,
            String hexPreview
    ) {
        this.offset = offset;
        this.matchLength = matchLength;
        this.spanLength = spanLength;
        this.isNumber = isNumber;
        this.isText = isText;
        this.textPreview = textPreview != null ? textPreview : "";
        this.hexPreview = hexPreview != null ? hexPreview : "";
    }

    public String searchableText() {
        return textPreview + " " + hexPreview;
    }
}
