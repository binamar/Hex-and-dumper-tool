package com.binlab.app;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class Elf64ConversionTest {

    @Test
    public void etDynSegmentConversionHandlesOffsetGapAndBss() {
        Elf64ProgramHeader rx = new Elf64ProgramHeader(
                0, Elf64ProgramHeader.PT_LOAD, Elf64ProgramHeader.PF_R | Elf64ProgramHeader.PF_X,
                0x0L, 0x0L, 0x0L, 0x180000L, 0x180000L, 0x1000L
        );
        Elf64ProgramHeader rw = new Elf64ProgramHeader(
                1, Elf64ProgramHeader.PT_LOAD, Elf64ProgramHeader.PF_R | Elf64ProgramHeader.PF_W,
                0x180000L, 0x181000L, 0x181000L, 0x4000L, 0x10000L, 0x1000L
        );
        Elf64Info info = new Elf64Info(3, Elf64Info.EM_AARCH64, 0x1000L, 0x40L, 2, Arrays.asList(rx, rw));

        Elf64Info.ConversionResult dataRes = info.rvaToFileOffset(0x182500L);
        assertTrue(dataRes.success);
        assertEquals(0x181500L, dataRes.fileOffset);
        assertEquals(1, dataRes.segmentIndex);

        Elf64Info.ConversionResult back = info.fileOffsetToAddress(0x181500L);
        assertTrue(back.success);
        assertEquals(0x182500L, back.rva);

        Elf64Info.ConversionResult bssRes = info.vaToFileOffset(0x188000L);
        assertFalse(bssRes.success);
    }

    @Test
    public void parsedElf64FileDistinguishesRvaAndNonZeroImageBase() throws Exception {
        byte[] elf = new byte[64 + 56];
        elf[0] = 0x7F;
        elf[1] = 'E';
        elf[2] = 'L';
        elf[3] = 'F';
        elf[4] = 2; // ELFCLASS64
        elf[5] = 1; // ELFDATA2LSB

        ByteBuffer bb = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN);
        bb.putShort(0x10, (short) 2); // ET_EXEC
        bb.putShort(0x12, (short) Elf64Info.EM_AARCH64);
        bb.putLong(0x20, 64L); // e_phoff
        bb.putShort(0x36, (short) 56); // e_phentsize
        bb.putShort(0x38, (short) 1); // e_phnum

        int ph = 64;
        bb.putInt(ph, Elf64ProgramHeader.PT_LOAD);
        bb.putInt(ph + 0x04, Elf64ProgramHeader.PF_R | Elf64ProgramHeader.PF_X);
        bb.putLong(ph + 0x08, 0x0L);      // p_offset
        bb.putLong(ph + 0x10, 0x400000L); // p_vaddr
        bb.putLong(ph + 0x18, 0x400000L); // p_paddr
        bb.putLong(ph + 0x20, 0x2000L);   // p_filesz
        bb.putLong(ph + 0x28, 0x2000L);   // p_memsz
        bb.putLong(ph + 0x30, 0x1000L);

        File temp = File.createTempFile("binlab_elf_test", ".so");
        temp.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(temp)) {
            fos.write(elf);
        }

        Elf64Info parsed = Elf64Parser.parse(temp);
        assertEquals(0x400000L, parsed.imageBase);

        Elf64Info.ConversionResult fromRva = parsed.rvaToFileOffset(0x1234L);
        assertTrue(fromRva.success);
        assertEquals(0x1234L, fromRva.fileOffset);
        assertEquals(0x401234L, fromRva.virtualAddress);

        Elf64Info.ConversionResult fromVa = parsed.vaToFileOffset(0x401234L);
        assertTrue(fromVa.success);
        assertEquals(0x1234L, fromVa.fileOffset);
    }
}
