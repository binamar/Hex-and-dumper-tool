package com.binlab.app;

public final class ByteEdit {

    public final long offset;
    public final byte previousValue;
    public final boolean wasPreviouslyEdited;
    public final byte newValue;

    public ByteEdit(long offset, byte previousValue, boolean wasPreviouslyEdited, byte newValue) {
        this.offset = offset;
        this.previousValue = previousValue;
        this.wasPreviouslyEdited = wasPreviouslyEdited;
        this.newValue = newValue;
    }
}
