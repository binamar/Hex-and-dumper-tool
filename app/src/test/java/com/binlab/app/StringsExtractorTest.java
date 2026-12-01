package com.binlab.app;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StringsExtractorTest {

    @Test
    public void extractsAsciiAndUtf16LeAndCapsMemoryPreview() throws Exception {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        raw.write(new byte[]{0x00, 0x01, 0x02});
        raw.write("InitSdk".getBytes(StandardCharsets.US_ASCII));
        raw.write(new byte[]{0x00, 0x00});
        byte[] u16 = "Player".getBytes(StandardCharsets.UTF_16LE);
        raw.write(u16);
        raw.write(new byte[]{0x00, 0x00});
        for (int i = 0; i < 2005; i++) {
            raw.write(String.format("S%04d\0", i).getBytes(StandardCharsets.US_ASCII));
        }

        File inFile = File.createTempFile("binlab_str_in", ".bin");
        File outFile = File.createTempFile("binlab_str_out", ".txt");
        inFile.deleteOnExit();
        outFile.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(inFile)) {
            fos.write(raw.toByteArray());
        }

        StringsScanResult res = StringsExtractorEngine.scanFileToDisk(inFile, outFile, 4, null);
        assertEquals(2007, res.totalCount);
        assertEquals(StringsExtractorEngine.MAX_PREVIEW_ITEMS, res.previewItems.size());
        assertEquals("InitSdk", res.previewItems.get(0).text);
        assertEquals("ASCII", res.previewItems.get(0).encoding);
        assertEquals("Player", res.previewItems.get(1).text);
        assertEquals("UTF-16LE", res.previewItems.get(1).encoding);
        assertTrue(outFile.length() > 10000);
    }
}
