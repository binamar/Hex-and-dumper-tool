package com.binlab.app;

import java.util.Locale;

public final class Elf64ProgramHeader {

    public static final int PT_LOAD = 1;
    public static final int PF_X = 1;
    public static final int PF_W = 2;
    public static final int PF_R = 4;

    public final int index;
    public final int type;
    public final int flags;
    public final long offset;
    public final long vaddr;
    public final long paddr;
    public final long filesz;
    public final long memsz;
    public final long align;

    public Elf64ProgramHeader(
            int index,
            int type,
            int flags,
            long offset,
            long vaddr,
            long paddr,
            long filesz,
            long memsz,
            long align
    ) {
        this.index = index;
        this.type = type;
        this.flags = flags;
        this.offset = offset;
        this.vaddr = vaddr;
        this.paddr = paddr;
        this.filesz = filesz;
        this.memsz = memsz;
        this.align = align;
    }

    public boolean isLoad() {
        return type == PT_LOAD;
    }

    public String flagsString() {
        return ((flags & PF_R) != 0 ? "R" : "-")
                + ((flags & PF_W) != 0 ? "W" : "-")
                + ((flags & PF_X) != 0 ? "X" : "-");
    }

    public String typeString() {
        switch (type) {
            case 0: return "NULL";
            case 1: return "LOAD";
            case 2: return "DYNAMIC";
            case 3: return "INTERP";
            case 4: return "NOTE";
            case 6: return "PHDR";
            case 7: return "TLS";
            case 0x6474E550: return "EH_FRAME";
            case 0x6474E551: return "STACK";
            case 0x6474E552: return "RELRO";
            default: return String.format(Locale.US, "0x%X", type);
        }
    }
}
