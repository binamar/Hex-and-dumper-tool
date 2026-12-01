package com.binlab.app;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class CharTableTest {

    @Test
    public void parsesTblPreservingSpacesAndMultiByteKeys() {
        String raw = "# Comment\n2D=H\nFF= \n8140=あ\n";
        List<TblEntry> entries = CharTable.parseTblText(raw);
        assertEquals(3, entries.size());

        CharTable table = new CharTable("1", "Test", entries);
        assertEquals('H', table.mapByte(0x2D));
        assertEquals(' ', table.mapByte(0xFF));
        assertEquals('.', table.mapByte(0x00));

        byte[] row = new byte[]{0x2D, (byte) 0x81, 0x40, (byte) 0xFF};
        StringBuilder sb = new StringBuilder();
        table.appendRowText(row, 0, row.length, sb);
        assertEquals("Hあ  ", sb.toString());

        table.toggleEntry(0);
        assertEquals('.', table.mapByte(0x2D));
    }

    @Test
    public void presetsDecodePokemonGen3AndUtf16LeAndShiftJis() {
        CharTable pkmn = TblPresets.create(TblPresets.Preset.POKEMON_GEN3_EN);
        byte[] pkmnBytes = new byte[]{(byte) 0xBB, (byte) 0xD5, (byte) 0xA1, 0x00, (byte) 0xAB}; // "Aa0 !"
        StringBuilder sb1 = new StringBuilder();
        pkmn.appendRowText(pkmnBytes, 0, pkmnBytes.length, sb1);
        assertEquals("Aa0 !", sb1.toString());

        CharTable u16 = TblPresets.create(TblPresets.Preset.UTF16_LE);
        byte[] u16Bytes = new byte[]{0x48, 0x00, 0x69, 0x00}; // "Hi"
        StringBuilder sb2 = new StringBuilder();
        u16.appendRowText(u16Bytes, 0, u16Bytes.length, sb2);
        assertEquals("H i ", sb2.toString());

        CharTable sjis = TblPresets.create(TblPresets.Preset.SHIFT_JIS);
        byte[] sjisBytes = new byte[]{(byte) 0x82, (byte) 0xA0, 0x41}; // 'あ' + 'A'
        StringBuilder sb3 = new StringBuilder();
        sjis.appendRowText(sjisBytes, 0, sjisBytes.length, sb3);
        assertEquals("あ A", sb3.toString());
    }
}
