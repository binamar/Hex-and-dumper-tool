package com.binlab.app;

import org.junit.Test;

import static org.junit.Assert.*;

public class TileCodecTest {

    @Test
    public void roundTripsAllSupportedTileFormats() {
        for (RomTileCodec.Format fmt : RomTileCodec.Format.values()) {
            int[] orig = new int[64];
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    orig[y * 8 + x] = (x + y * 3) % fmt.colorCount;
                }
            }
            byte[] encoded = RomTileCodec.encodeTile(orig, fmt);
            assertEquals(fmt.bytesPerTile, encoded.length);
            int[] decoded = RomTileCodec.decodeTile(encoded, 0, fmt);
            assertArrayEquals("Mismatch for format " + fmt.name(), orig, decoded);
        }
    }

    @Test
    public void verifiesExact4bppGbaNibblePackingAnd2bppGbPlanes() {
        // GBA 4bpp: byte0 low nibble = left pixel (0xA), high nibble = right pixel (0x5)
        byte[] gba = new byte[32];
        gba[0] = (byte) 0x5A;
        int[] pxGba = RomTileCodec.decodeTile(gba, 0, RomTileCodec.Format.BPP4_GBA);
        assertEquals(0x0A, pxGba[0]);
        assertEquals(0x05, pxGba[1]);

        // GB 2bpp: lo=0x80 (bit7=1), hi=0x00 -> pixel 0 has value 1; lo=0x00, hi=0x40 (bit6=1) -> pixel 1 has value 2
        byte[] gb = new byte[16];
        gb[0] = (byte) 0x80;
        gb[1] = (byte) 0x40;
        int[] pxGb = RomTileCodec.decodeTile(gb, 0, RomTileCodec.Format.BPP2_GB);
        assertEquals(1, pxGb[0]);
        assertEquals(2, pxGb[1]);
        assertEquals(0, pxGb[2]);
    }
}
