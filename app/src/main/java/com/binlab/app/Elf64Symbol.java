package com.binlab.app;

public final class Elf64Symbol {

    public final String name;
    public final long virtualAddress;
    public final long fileOffset;
    public final long size;
    public final String sectionLabel;

    public Elf64Symbol(String name, long virtualAddress, long fileOffset, long size, String sectionLabel) {
        this.name = name;
        this.virtualAddress = virtualAddress;
        this.fileOffset = fileOffset;
        this.size = size;
        this.sectionLabel = sectionLabel;
    }
}
