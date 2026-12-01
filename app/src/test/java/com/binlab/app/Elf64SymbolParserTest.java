package com.binlab.app;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class Elf64SymbolParserTest {

    @Test
    public void parsesDynsymFunctionAndMapsVaToFileOffset() throws Exception {
        byte[] strtab = "\0il2cpp_init\0".getBytes(StandardCharsets.UTF_8);
        int phOff = 64;
        int shOff = phOff + 56;
        int strOff = shOff + 3 * 64;
        int symOff = strOff + strtab.length;
        int symSize = 2 * 24;
        byte[] elf = new byte[symOff + symSize];

        elf[0] = 0x7F;
        elf[1] = 'E';
        elf[2] = 'L';
        elf[3] = 'F';
        elf[4] = 2; // ELFCLASS64
        elf[5] = 1; // ELFDATA2LSB

        ByteBuffer bb = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN);
        bb.putShort(0x10, (short) 3); // ET_DYN
        bb.putShort(0x12, (short) Elf64Info.EM_AARCH64);
        bb.putLong(0x20, phOff);
        bb.putLong(0x28, shOff);
        bb.putShort(0x36, (short) 56);
        bb.putShort(0x38, (short) 1);
        bb.putShort(0x3A, (short) 64);
        bb.putShort(0x3C, (short) 3);

        // PT_LOAD: off 0 -> VA 0x1000
        bb.putInt(phOff, Elf64ProgramHeader.PT_LOAD);
        bb.putInt(phOff + 0x04, Elf64ProgramHeader.PF_R | Elf64ProgramHeader.PF_X);
        bb.putLong(phOff + 0x08, 0L);
        bb.putLong(phOff + 0x10, 0x1000L);
        bb.putLong(phOff + 0x18, 0x1000L);
        bb.putLong(phOff + 0x20, elf.length);
        bb.putLong(phOff + 0x28, elf.length);

        // Section 1: SHT_STRTAB
        int sh1 = shOff + 64;
        bb.putInt(sh1 + 0x04, 3);
        bb.putLong(sh1 + 0x18, strOff);
        bb.putLong(sh1 + 0x20, strtab.length);

        // Section 2: SHT_DYNSYM -> sh_link = 1
        int sh2 = shOff + 128;
        bb.putInt(sh2 + 0x04, 11);
        bb.putLong(sh2 + 0x18, symOff);
        bb.putLong(sh2 + 0x20, symSize);
        bb.putInt(sh2 + 0x28, 1);
        bb.putLong(sh2 + 0x38, 24);

        System.arraycopy(strtab, 0, elf, strOff, strtab.length);

        // Symbol 1 (index 1): STT_FUNC = 2, STB_GLOBAL = 1 -> st_info = 0x12, VA 0x1040 -> offset 0x40
        int sym1 = symOff + 24;
        bb.putInt(sym1, 1); // "il2cpp_init"
        bb.put(sym1 + 0x04, (byte) 0x12);
        bb.putShort(sym1 + 0x06, (short) 1);
        bb.putLong(sym1 + 0x08, 0x1040L);
        bb.putLong(sym1 + 0x10, 16L);

        File temp = File.createTempFile("binlab_sym_test", ".so");
        temp.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(temp)) {
            fos.write(elf);
        }

        Elf64Info info = Elf64Parser.parse(temp);
        List<Elf64Symbol> symbols = Elf64SymbolParser.parseFunctions(temp, info);
        assertEquals(1, symbols.size());
        assertEquals("il2cpp_init", symbols.get(0).name);
        assertEquals(0x40L, symbols.get(0).fileOffset);
    }
}
