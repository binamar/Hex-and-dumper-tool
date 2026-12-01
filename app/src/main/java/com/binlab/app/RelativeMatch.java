package com.binlab.app;

public final class RelativeMatch {

    public final long offset;
    public final byte[] matchedBytes;

    public RelativeMatch(long offset, byte[] matchedBytes) {
        this.offset = offset;
        this.matchedBytes = (matchedBytes != null) ? matchedBytes.clone() : new byte[0];
    }
}
