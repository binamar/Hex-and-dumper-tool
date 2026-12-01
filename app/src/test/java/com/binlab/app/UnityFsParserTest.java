package com.binlab.app;

import net.jpountz.lz4.LZ4Compressor;
import net.jpountz.lz4.LZ4Factory;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class UnityFsParserTest {

    @Test
    public void parsesLz4UnityFsBundleAndExtractsInternalFile() throws Exception {
        byte[] fileA = "CAB-ASSET-DATA-ONE".getBytes(StandardCharsets.UTF_8);
        byte[] fileB = "RES-STREAM-TWO".getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[fileA.length + fileB.length];
        System.arraycopy(fileA, 0, payload, 0, fileA.length);
        System.arraycopy(fileB, 0, payload, fileA.length, fileB.length);

        LZ4Compressor comp = LZ4Factory.safeInstance().fastCompressor();
        byte[] compBlock = comp.compress(payload);

        byte[] pathA = "CAB-test".getBytes(StandardCharsets.UTF_8);
        byte[] pathB = "CAB-test.resS".getBytes(StandardCharsets.UTF_8);
        int infoSize = 16 + 4 + (4 + 4 + 2) + 4 + (8 + 8 + 4 + pathA.length + 1) + (8 + 8 + 4 + pathB.length + 1);
        ByteBuffer infoBuf = ByteBuffer.allocate(infoSize).order(ByteOrder.BIG_ENDIAN);
        infoBuf.position(16);
        infoBuf.putInt(1); // 1 block
        infoBuf.putInt(payload.length);
        infoBuf.putInt(compBlock.length);
        infoBuf.putShort((short) UnityFsDecompressor.COMP_LZ4);
        infoBuf.putInt(2); // 2 nodes
        infoBuf.putLong(0L);
        infoBuf.putLong(fileA.length);
        infoBuf.putInt(4);
        infoBuf.put(pathA);
        infoBuf.put((byte) 0);
        infoBuf.putLong(fileA.length);
        infoBuf.putLong(fileB.length);
        infoBuf.putInt(0);
        infoBuf.put(pathB);
        infoBuf.put((byte) 0);

        byte[] compInfo = comp.compress(infoBuf.array());
        ByteArrayOutputStream headerPrefix = new ByteArrayOutputStream();
        headerPrefix.write("UnityFS\0".getBytes(StandardCharsets.UTF_8));
        ByteBuffer hdrFields = ByteBuffer.allocate(4 + 6 + 12 + 8 + 4 + 4 + 4).order(ByteOrder.BIG_ENDIAN);
        hdrFields.putInt(6); // version 6
        hdrFields.put("5.x.x\0".getBytes(StandardCharsets.UTF_8));
        hdrFields.put("2022.3.10f1\0".getBytes(StandardCharsets.UTF_8));
        int flags = UnityFsDecompressor.COMP_LZ4 | 0x40; // LZ4 + combined info at start
        int totalSize = headerPrefix.size() + hdrFields.capacity() + compInfo.length + compBlock.length;
        hdrFields.putLong(totalSize);
        hdrFields.putInt(compInfo.length);
        hdrFields.putInt(infoSize);
        hdrFields.putInt(flags);
        headerPrefix.write(hdrFields.array());
        headerPrefix.write(compInfo);
        headerPrefix.write(compBlock);

        File bundle = File.createTempFile("test_bundle", ".bundle");
        bundle.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(bundle)) {
            fos.write(headerPrefix.toByteArray());
        }

        UnityFsArchive archive = UnityFsParser.parse(bundle);
        assertEquals(2, archive.nodes.size());
        assertEquals("CAB-test.resS", archive.nodes.get(1).path);

        ByteArrayOutputStream extracted = new ByteArrayOutputStream();
        new UnityFsExtractor().extractNode(bundle, archive, archive.nodes.get(1), extracted, null);
        assertArrayEquals(fileB, extracted.toByteArray());
    }
}
