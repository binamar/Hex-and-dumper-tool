package com.binlab.app;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.TreeMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PatchJsonVerificationTest {

    @Test
    public void verifiesMatchingPatchesAndSkipsMismatchOrOutOfBounds() throws Exception {
        byte[] data = new byte[]{
                0x1F, 0x20, 0x03, (byte) 0xD5,
                0x11, 0x22, 0x33, 0x44,
                0x55, 0x66, 0x77, (byte) 0x88
        };
        File target = File.createTempFile("binlab_verify", ".bin");
        target.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(target)) {
            fos.write(data);
        }

        PatchRecord matching = new PatchRecord(
                "1", 0x0L,
                new byte[]{0x1F, 0x20, 0x03, (byte) 0xD5},
                new byte[]{0x20, 0x00, (byte) 0x80, 0x52},
                1000L, "return true"
        );
        PatchRecord mismatched = new PatchRecord(
                "2", 0x4L,
                new byte[]{(byte) 0xAA, (byte) 0xBB},
                new byte[]{0x00, 0x00},
                1000L, "wrong old bytes"
        );
        PatchRecord outOfBounds = new PatchRecord(
                "3", 0x100L,
                new byte[]{0x01},
                new byte[]{0x02},
                1000L, "oob"
        );

        PatchImportResult res = PatchJsonTransfer.verifyPatchesAgainstFile(
                target, new TreeMap<Long, Byte>(), "libil2cpp.so", data.length,
                Arrays.asList(matching, mismatched, outOfBounds)
        );

        assertEquals(1, res.verifiedPatches.size());
        assertEquals(0x0L, res.verifiedPatches.get(0).record.offset);
        assertEquals(2, res.skippedReasons.size());
        assertTrue(res.skippedReasons.get(0).contains("mismatch"));
        assertTrue(res.skippedReasons.get(1).contains("outside target file"));
    }
}
