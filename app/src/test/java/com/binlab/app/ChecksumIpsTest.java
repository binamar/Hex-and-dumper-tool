package com.binlab.app;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.TreeMap;

import static org.junit.Assert.*;

public class ChecksumIpsTest {

    @Test
    public void verifiesGbaAndGbChecksumsAndSkipsInes() throws Exception {
        // GBA header checksum at 0xBD
        File gba = File.createTempFile("test_gba", ".gba");
        gba.deleteOnExit();
        byte[] gbaData = new byte[0xC0];
        gbaData[0xB2] = (byte) 0x96;
        gbaData[0xA0] = 'T'; gbaData[0xA1] = 'E'; gbaData[0xA2] = 'S'; gbaData[0xA3] = 'T';
        int expectedGba = RomChecksumFixer.computeGbaComplement(gbaData);
        gbaData[0xBD] = (byte) (expectedGba ^ 0xFF); // wrong initially
        try (FileOutputStream fos = new FileOutputStream(gba)) { fos.write(gbaData); }

        RomChecksumFixer.ChecksumReport repGba = RomChecksumFixer.analyzeFile(gba, new TreeMap<>());
        assertEquals(RomChecksumFixer.SystemType.GBA, repGba.system);
        assertTrue(repGba.supported);
        assertFalse(repGba.allMatch);
        assertEquals((byte) expectedGba, (byte) repGba.checksumPatches.get(0xBDL));

        // GB header checksum at 0x014D and global checksum at 0x014E..0x014F
        File gb = File.createTempFile("test_gb", ".gb");
        gb.deleteOnExit();
        byte[] gbData = new byte[0x200];
        gbData[0x0104] = (byte) 0xCE; gbData[0x0105] = (byte) 0xED;
        gbData[0x0106] = 0x66; gbData[0x0107] = 0x66;
        gbData[0x0134] = 'G'; gbData[0x0135] = 'B';
        int expectedGbHdr = RomChecksumFixer.computeGbHeaderChecksum(gbData);
        try (FileOutputStream fos = new FileOutputStream(gb)) { fos.write(gbData); }
        RomChecksumFixer.ChecksumReport repGb = RomChecksumFixer.analyzeFile(gb, new TreeMap<>());
        assertEquals(RomChecksumFixer.SystemType.GB_GBC, repGb.system);
        assertEquals((byte) expectedGbHdr, (byte) repGb.checksumPatches.get(0x014DL));

        // iNES intentionally unsupported
        File nes = File.createTempFile("test_nes", ".nes");
        nes.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(nes)) { fos.write(new byte[]{'N', 'E', 'S', 0x1A, 1, 1, 0, 0}); }
        RomChecksumFixer.ChecksumReport repNes = RomChecksumFixer.analyzeFile(nes, new TreeMap<>());
        assertEquals(RomChecksumFixer.SystemType.UNSUPPORTED, repNes.system);
        assertFalse(repNes.supported);
    }

    @Test
    public void ipsExportHandlesEofSentinelAndStreamingApplyHandlesRleExpansion() throws Exception {
        // Force a 1-byte edit at exact 0x454F46 ("EOF" sentinel offset)
        File big = File.createTempFile("ips_src", ".bin");
        big.deleteOnExit();
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(big, "rw")) {
            raf.setLength(0x455000L);
            raf.seek(0x454F45L);
            raf.write(0x7A);
        }
        TreeMap<Long, Byte> edits = new TreeMap<>();
        edits.put(0x10L, (byte) 0x41);
        edits.put(0x11L, (byte) 0x42);
        edits.put(0x454F46L, (byte) 0x99);

        ByteArrayOutputStream ipsBytes = new ByteArrayOutputStream();
        int[] counts = IpsPatchEngine.writeIpsFromEdits(big, edits, ipsBytes);
        assertEquals(2, counts[0]);

        IpsPatchEngine.IpsSummary parsed = IpsPatchEngine.parseIpsStream(new ByteArrayInputStream(ipsBytes.toByteArray()));
        assertEquals(2, parsed.records.size());
        // Record 2 shifted back to 0x454F45 with 2 bytes [0x7A, 0x99]
        assertEquals(0x454F45L, parsed.records.get(1).offset);
        assertArrayEquals(new byte[]{0x7A, (byte) 0x99}, parsed.records.get(1).data);

        // Build RLE IPS expanding a 4-byte source to 10 bytes
        ByteArrayOutputStream rleIps = new ByteArrayOutputStream();
        rleIps.write("PATCH".getBytes("US-ASCII"));
        rleIps.write(new byte[]{0, 0, 6, 0, 0, 0, 4, (byte) 0xEE}); // offset 6, len 0 (RLE), count 4, byte EE
        rleIps.write("EOF".getBytes("US-ASCII"));
        IpsPatchEngine.IpsSummary rleSum = IpsPatchEngine.parseIpsStream(new ByteArrayInputStream(rleIps.toByteArray()));
        assertEquals(1, rleSum.rleCount);
        assertEquals(10L, rleSum.maxEndOffset);

        ByteArrayOutputStream outRom = new ByteArrayOutputStream();
        long written = IpsPatchEngine.applyIpsStreaming(new ByteArrayInputStream(new byte[]{1, 2, 3, 4}), 4L, rleSum, outRom);
        assertEquals(10L, written);
        assertArrayEquals(new byte[]{1, 2, 3, 4, 0, 0, (byte) 0xEE, (byte) 0xEE, (byte) 0xEE, (byte) 0xEE}, outRom.toByteArray());
    }
}
