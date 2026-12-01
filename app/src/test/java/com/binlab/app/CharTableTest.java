package com.binlab.app;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;

public class CharTableTest {

    @Test
    public void parsesStandardTblPreservingSpacesAndRespectsToggle() {
        String raw = "# comment\n2D=H\nFF= \n0x3A=Z\nbadline\n";
        List<TblEntry> entries = CharTable.parseTblText(raw);
        assertEquals(3, entries.size());

        CharTable tbl = new CharTable("t1", "GameFont", entries);
        assertEquals('H', tbl.mapByte(0x2D));
        assertEquals(' ', tbl.mapByte(0xFF));
        assertEquals('Z', tbl.mapByte(0x3A));
        assertEquals('.', tbl.mapByte(0x99));

        tbl.toggleEntry(0); // disable 0x2D
        assertEquals('.', tbl.mapByte(0x2D));
        assertEquals('Z', tbl.mapByte(0x3A));
    }
}
