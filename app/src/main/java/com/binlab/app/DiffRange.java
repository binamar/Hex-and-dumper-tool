package com.binlab.app;

public final class DiffRange {

    public final long offset;
    public final long length;
    public final byte[] oldPreview;
    public final byte[] newPreview;

    public DiffRange(long offset, long length, byte[] oldPreview, byte[] newPreview) {
        this.offset = offset;
        this.length = length;
        this.oldPreview = (oldPreview != null) ? oldPreview.clone() : new byte[0];
        this.newPreview = (newPreview != null) ? newPreview.clone() : new byte[0];
    }
}
