package com.binlab.app;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FileDiffEngineTest {

    @Test
    public void comparesAcrossPageBoundaryAndExportsPatchJson() throws Exception {
        int size = 70000;
        byte[] orig = new byte[size];
        byte[] patched = new byte[size];
        for (int i = 0; i < size; i++) {
            orig[i] = (byte) (i & 0x7F);
            patched[i] = orig[i];
        }
        patched[10] = (byte) 0xAA;
        patched[11] = (byte) 0xBB;
        patched[65535] = (byte) 0x11;
        patched[65536] = (byte) 0x22;

        FileDiffResult res = FileDiffEngine.compareStreams(
                new ByteArrayInputStream(orig),
                new ByteArrayInputStream(patched),
                "orig.bin", "patched.bin", size, size, null
        );

        assertFalse(res.truncated);
        assertEquals(2, res.ranges.size());
        assertEquals(10L, res.ranges.get(0).offset);
        assertEquals(2L, res.ranges.get(0).length);
        assertArrayEquals(new byte[]{10, 11}, res.ranges.get(0).oldPreview);
        assertArrayEquals(new byte[]{(byte) 0xAA, (byte) 0xBB}, res.ranges.get(0).newPreview);
        assertEquals(65535L, res.ranges.get(1).offset);
        assertEquals(2L, res.ranges.get(1).length);

        ByteArrayOutputStream jsonOut = new ByteArrayOutputStream();
        int exported = DiffPatchExporter.exportStreamsToJson(
                new ByteArrayInputStream(orig),
                new ByteArrayInputStream(patched),
                jsonOut,
                res
        );
        assertEquals(2, exported);
        String json = new String(jsonOut.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(json.contains("\"BinLabPatchList\""));
        assertTrue(json.contains("\"AABB\""));
        assertTrue(json.contains("\"1122\""));
    }

    @Test
    public void truncatesAtFiveThousandRanges() throws Exception {
        int size = 12000;
        byte[] orig = new byte[size];
        byte[] patched = new byte[size];
        for (int i = 0; i < size; i += 2) {
            patched[i] = 1;
        }
        FileDiffResult res = FileDiffEngine.compareStreams(
                new ByteArrayInputStream(orig),
                new ByteArrayInputStream(patched),
                "a.bin", "b.bin", size, size, null
        );
        assertTrue(res.truncated);
        assertEquals(FileDiffEngine.MAX_RANGES, res.ranges.size());
    }
}
