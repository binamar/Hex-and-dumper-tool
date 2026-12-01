package com.binlab.app;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.util.TreeMap;

import static org.junit.Assert.*;

public class PointerFreeSpaceTest {

    @Test
    public void findsGbaAnd16BitPointersAcrossChunkBoundary() throws Exception {
        File tmp = File.createTempFile("binlab_ptr", ".gba");
        tmp.deleteOnExit();
        byte[] rom = new byte[70000];
        // Target offset 0x00012340 + GBA base 0x08000000 -> 0x08012340 -> LE: 40 23 01 08
        // Place one at offset 0x10 and one spanning the 65536 boundary at 65534..65537
        rom[0x10] = 0x40; rom[0x11] = 0x23; rom[0x12] = 0x01; rom[0x13] = 0x08;
        rom[65534] = 0x40; rom[65535] = 0x23; rom[65536] = 0x01; rom[65537] = 0x08;
        try (FileOutputStream fos = new FileOutputStream(tmp)) { fos.write(rom); }

        RomPointerEngine.SearchResult res = RomPointerEngine.scanFile(
                tmp, 0x12340L, 0x08000000L, 4, false, new TreeMap<>(), null, null);
        assertEquals(2, res.pointerOffsets.size());
        assertEquals(0x10L, (long) res.pointerOffsets.get(0));
        assertEquals(65534L, (long) res.pointerOffsets.get(1));

        // Working-session overlay edit adds a 16-bit BE pointer for offset 0x1234 -> 12 34
        TreeMap<Long, Byte> edits = new TreeMap<>();
        edits.put(200L, (byte) 0x12);
        edits.put(201L, (byte) 0x34);
        RomPointerEngine.SearchResult res16 = RomPointerEngine.scanFile(
                tmp, 0x1234L, 0L, 2, true, edits, null, null);
        assertEquals(1, res16.pointerOffsets.size());
        assertEquals(200L, (long) res16.pointerOffsets.get(0));
    }

    @Test
    public void findsFreeSpaceRunsAcrossChunkBoundaryAndRespectsEdits() throws Exception {
        File tmp = File.createTempFile("binlab_free", ".bin");
        tmp.deleteOnExit();
        byte[] rom = new byte[70000];
        for (int i = 0; i < rom.length; i++) rom[i] = 0x55;
        for (int i = 65520; i < 65560; i++) rom[i] = (byte) 0xFF; // 40 bytes crossing 64 KB chunk boundary
        for (int i = 100; i < 120; i++) rom[i] = 0x00;           // 20 bytes of 0x00
        try (FileOutputStream fos = new FileOutputStream(tmp)) { fos.write(rom); }

        RomFreeSpaceEngine.ScanResult ffRuns = RomFreeSpaceEngine.scanFile(
                tmp, 0xFF, 32, new TreeMap<>(), null, null);
        assertEquals(1, ffRuns.runs.size());
        assertEquals(65520L, ffRuns.runs.get(0).offset);
        assertEquals(40, ffRuns.runs.get(0).length);

        // Break the 0xFF run with an edit in middle
        TreeMap<Long, Byte> edits = new TreeMap<>();
        edits.put(65530L, (byte) 0x41);
        RomFreeSpaceEngine.ScanResult broken = RomFreeSpaceEngine.scanFile(
                tmp, 0xFF, 32, edits, null, null);
        assertTrue(broken.runs.isEmpty());

        RomFreeSpaceEngine.ScanResult zeroRuns = RomFreeSpaceEngine.scanFile(
                tmp, 0x00, 16, new TreeMap<>(), null, null);
        assertEquals(1, zeroRuns.runs.size());
        assertEquals(100L, zeroRuns.runs.get(0).offset);
        assertEquals(20, zeroRuns.runs.get(0).length);
    }
}
