package com.binlab.app;

import org.junit.Test;

import java.io.File;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

public class PatchHistoryTest {

    @Test
    public void patchRecordHexRoundTripAndRevertWithoutUndo() {
        byte[] oldBytes = new byte[]{0x1F, 0x20, 0x03, (byte) 0xD5};
        String hex = PatchRecord.bytesToHex(oldBytes);
        assertEquals("1F2003D5", hex);
        assertArrayEquals(oldBytes, PatchRecord.hexToBytes(hex));

        PatchSession session = new PatchSession();
        session.setByte(0x100L, (byte) 0x1F, (byte) 0x20);
        assertEquals(1, session.getDirtyByteCount());

        session.setByteWithoutUndo(0x100L, (byte) 0x1F, (byte) 0x1F);
        assertEquals(0, session.getDirtyByteCount());
        assertNull(session.getEditedByte(0x100L));
    }

    @Test
    public void storeFileKeyDiffersByFileNameAndSize() {
        File dir = new File("/tmp/binlab_test");
        File a = PatchHistoryStore.resolveStoreFile(dir, "libil2cpp.so", 70_000_000L);
        File b = PatchHistoryStore.resolveStoreFile(dir, "libil2cpp.so", 70_000_001L);
        File c = PatchHistoryStore.resolveStoreFile(dir, "other.so", 70_000_000L);
        assertNotEquals(a.getName(), b.getName());
        assertNotEquals(a.getName(), c.getName());
    }
}
