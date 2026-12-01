package com.binlab.app;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.util.TreeMap;

import static org.junit.Assert.*;

public class NumberWildcardSearchTest {

    @Test
    public void parsesWildcardAndNumberPatternsAndScansFile() throws Exception {
        SearchPattern wp = SearchPattern.parseWildcardHex("4D ?? 5A");
        assertNotNull(wp);
        assertEquals(3, wp.bytes.length);
        assertFalse(wp.wildcard[0]);
        assertTrue(wp.wildcard[1]);
        assertFalse(wp.wildcard[2]);

        byte[] num32Le = SearchPattern.encodeNumber("1000", 32, false);
        assertArrayEquals(new byte[]{(byte) 0xE8, 0x03, 0x00, 0x00}, num32Le);
        byte[] num16Be = SearchPattern.encodeNumber("0x1234", 16, true);
        assertArrayEquals(new byte[]{0x12, 0x34}, num16Be);
        byte[] num64Le = SearchPattern.encodeNumber("-1", 64, false);
        assertEquals(8, num64Le.length);
        assertEquals((byte) 0xFF, num64Le[7]);

        File tmp = File.createTempFile("binlab_wildnum", ".bin");
        tmp.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] data = new byte[128];
            data[10] = 0x4D; data[11] = (byte) 0x99; data[12] = 0x5A;
            data[40] = (byte) 0xE8; data[41] = 0x03; data[42] = 0x00; data[43] = 0x00;
            fos.write(data);
        }

        SearchAllEngine.Result wildRes = SearchAllEngine.scanAll(
                tmp, "4D ?? 5A", true, false, wp.bytes, wp.wildcard, false, new TreeMap<>(), null, null);
        assertEquals(1, wildRes.items.size());
        assertEquals(10L, wildRes.items.get(0).offset);

        SearchAllEngine.Result numRes = SearchAllEngine.scanAll(
                tmp, "1000", false, true, num32Le, null, false, new TreeMap<>(), null, null);
        assertEquals(1, numRes.items.size());
        assertEquals(40L, numRes.items.get(0).offset);
        assertTrue(numRes.items.get(0).isNumber);
    }
}
