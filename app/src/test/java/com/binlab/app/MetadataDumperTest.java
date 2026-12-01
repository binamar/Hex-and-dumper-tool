package com.binlab.app;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class MetadataDumperTest {

    @Test
    public void rejectsUnsupportedMetadataVersionClearly() throws Exception {
        byte[] data = new byte[0xB0];
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        bb.putInt(0x00, MetadataHeader.MAGIC);
        bb.putInt(0x04, 99);

        File meta = File.createTempFile("meta_v99", ".dat");
        meta.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(meta)) {
            fos.write(data);
        }
        File outTxt = File.createTempFile("dump_v99", ".txt");
        outTxt.deleteOnExit();

        try {
            MetadataDumper.dumpToFile(meta, outTxt, null);
            fail("Expected IOException for unsupported version");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("Unsupported IL2CPP metadata version: v99"));
        }
    }

    @Test
    public void dumpsV29ClassMethodAndFieldNames() throws Exception {
        byte[] strBytes = "\0Player\0Game\0health\0TakeDamage\0".getBytes(StandardCharsets.UTF_8);
        int headerSize = 0xB0;
        int strOff = headerSize;
        int fieldOff = strOff + strBytes.length;
        int fieldSize = 12;
        int methodOff = fieldOff + fieldSize;
        int methodSize = 32;
        int typeOff = methodOff + methodSize;
        int typeSize = 88;
        byte[] blob = new byte[typeOff + typeSize];

        ByteBuffer bb = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN);
        bb.putInt(0x00, MetadataHeader.MAGIC);
        bb.putInt(0x04, 29);
        bb.putInt(0x18, strOff);
        bb.putInt(0x1C, strBytes.length);
        bb.putInt(0x30, methodOff);
        bb.putInt(0x34, methodSize);
        bb.putInt(0x60, fieldOff);
        bb.putInt(0x64, fieldSize);
        bb.putInt(0xA0, typeOff);
        bb.putInt(0xA4, typeSize);

        System.arraycopy(strBytes, 0, blob, strOff, strBytes.length);
        bb.putInt(fieldOff, 13); // "health"
        bb.putInt(fieldOff + 8, 0x04000001);

        bb.putInt(methodOff, 20); // "TakeDamage"
        bb.putInt(methodOff + 4, 0);
        bb.putInt(methodOff + methodSize - 12, 0x06000001);

        bb.putInt(typeOff, 1); // "Player"
        bb.putInt(typeOff + 4, 8); // "Game"
        bb.putInt(typeOff + typeSize - 56, 0); // fieldStart
        bb.putInt(typeOff + typeSize - 52, 0); // methodStart
        bb.putShort(typeOff + typeSize - 24, (short) 1); // method_count
        bb.putShort(typeOff + typeSize - 20, (short) 1); // field_count
        bb.putInt(typeOff + typeSize - 4, 0x02000001);

        File meta = File.createTempFile("meta_v29", ".dat");
        meta.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(meta)) {
            fos.write(blob);
        }
        File outTxt = File.createTempFile("dump_v29", ".txt");
        outTxt.deleteOnExit();

        MetadataDumper.DumpSummary summary = MetadataDumper.dumpToFile(meta, outTxt, null);
        assertEquals(29, summary.version);
        assertEquals(1, summary.typeCount);
        assertEquals(1, summary.methodCount);
        assertEquals(1, summary.fieldCount);

        byte[] dumpBytes = java.nio.file.Files.readAllBytes(outTxt.toPath());
        String dumpText = new String(dumpBytes, StandardCharsets.UTF_8);
        assertTrue(dumpText.contains("class Game.Player  // meta:0x"));
        assertTrue(dumpText.contains("  method TakeDamage  // meta:0x"));
    }
}
