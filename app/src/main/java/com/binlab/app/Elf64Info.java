package com.binlab.app;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class Elf64Info {

    public static final int EM_AARCH64 = 183;

    public static final class ConversionResult {
        public final boolean success;
        public final long fileOffset;
        public final long virtualAddress;
        public final long rva;
        public final int segmentIndex;
        public final String segmentFlags;
        public final String error;

        private ConversionResult(
                boolean success,
                long fileOffset,
                long virtualAddress,
                long rva,
                int segmentIndex,
                String segmentFlags,
                String error
        ) {
            this.success = success;
            this.fileOffset = fileOffset;
            this.virtualAddress = virtualAddress;
            this.rva = rva;
            this.segmentIndex = segmentIndex;
            this.segmentFlags = segmentFlags;
            this.error = error;
        }

        public static ConversionResult ok(long fileOffset, long va, long rva, Elf64ProgramHeader ph) {
            return new ConversionResult(true, fileOffset, va, rva, ph.index, ph.flagsString(), null);
        }

        public static ConversionResult fail(String error) {
            return new ConversionResult(false, -1L, -1L, -1L, -1, "", error);
        }
    }

    public final int eType;
    public final int eMachine;
    public final long eEntry;
    public final long ePhoff;
    public final int ePhnum;
    public final long imageBase;
    public final List<Elf64ProgramHeader> programHeaders;

    public Elf64Info(
            int eType,
            int eMachine,
            long eEntry,
            long ePhoff,
            int ePhnum,
            List<Elf64ProgramHeader> programHeaders
    ) {
        this.eType = eType;
        this.eMachine = eMachine;
        this.eEntry = eEntry;
        this.ePhoff = ePhoff;
        this.ePhnum = ePhnum;
        this.programHeaders = Collections.unmodifiableList(programHeaders);
        this.imageBase = computeImageBase(programHeaders);
    }

    private static long computeImageBase(List<Elf64ProgramHeader> headers) {
        long minBase = Long.MAX_VALUE;
        boolean found = false;
        for (Elf64ProgramHeader ph : headers) {
            if (ph.isLoad()) {
                if (!found || Long.compareUnsigned(ph.vaddr, minBase) < 0) {
                    minBase = ph.vaddr;
                    found = true;
                }
            }
        }
        return found ? minBase : 0L;
    }

    public ConversionResult rvaToFileOffset(long rva) {
        return vaToFileOffset(imageBase + rva);
    }

    public ConversionResult vaToFileOffset(long va) {
        for (Elf64ProgramHeader ph : programHeaders) {
            if (!ph.isLoad()) {
                continue;
            }
            long delta = va - ph.vaddr;
            if (Long.compareUnsigned(va, ph.vaddr) >= 0 && Long.compareUnsigned(delta, ph.memsz) < 0) {
                if (Long.compareUnsigned(delta, ph.filesz) >= 0) {
                    return ConversionResult.fail(String.format(
                            Locale.US,
                            "VA 0x%X is in BSS (PT_LOAD #%d, no file bytes).",
                            va, ph.index
                    ));
                }
                long fileOffset = ph.offset + delta;
                return ConversionResult.ok(fileOffset, va, va - imageBase, ph);
            }
        }
        return ConversionResult.fail(String.format(Locale.US, "VA 0x%X not mapped in any PT_LOAD segment.", va));
    }

    public ConversionResult fileOffsetToAddress(long fileOffset) {
        for (Elf64ProgramHeader ph : programHeaders) {
            if (!ph.isLoad()) {
                continue;
            }
            long delta = fileOffset - ph.offset;
            if (Long.compareUnsigned(fileOffset, ph.offset) >= 0 && Long.compareUnsigned(delta, ph.filesz) < 0) {
                long va = ph.vaddr + delta;
                return ConversionResult.ok(fileOffset, va, va - imageBase, ph);
            }
        }
        return ConversionResult.fail(String.format(Locale.US, "Offset 0x%X not inside any PT_LOAD segment.", fileOffset));
    }

    public String machineName() {
        if (eMachine == EM_AARCH64) {
            return "AArch64 (0xB7)";
        }
        if (eMachine == 40) {
            return "ARM (0x28)";
        }
        return String.format(Locale.US, "0x%X", eMachine);
    }

    public String typeName() {
        switch (eType) {
            case 2: return "ET_EXEC";
            case 3: return "ET_DYN";
            default: return String.format(Locale.US, "0x%X", eType);
        }
    }
}
