package com.binlab.app;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;

import static org.junit.Assert.*;

public class ScriptWorkflowTest {

    @Test
    public void extractsDecodesEncodesWithTagsAndLengthGuard() throws Exception {
        CharTable tbl = TblPresets.create(TblPresets.Preset.POKEMON_GEN3_EN);
        List<ScriptTag> tags = Arrays.asList(
                new ScriptTag("LINE", "FE", 0xFF1F6FEB),
                new ScriptTag("NAME", "FD01", 0xFF8957E5)
        );

        File tmp = File.createTempFile("binlab_script", ".bin");
        tmp.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] data = new byte[]{
                    0x01, 0x02,
                    (byte) 0xC2, (byte) 0xD9, (byte) 0xFE, (byte) 0xFD, 0x01, (byte) 0xFF, // "He<LINE><NAME>" + FF (6 bytes)
                    0x03
            };
            fos.write(data);
        }

        ScriptExtractorEngine.ExtractResult res = ScriptExtractorEngine.scanFile(
                tmp, tbl, tags, 0xFF, 2, new TreeMap<>(), null, null);
        assertEquals(1, res.entries.size());
        ScriptStringEntry entry = res.entries.get(0);
        assertEquals(2L, entry.offset);
        assertEquals(6, entry.maxTotalBytes);
        assertEquals("He<LINE><NAME>", entry.originalText);

        ScriptCodec.EncodeResult okFit = ScriptCodec.encode("Hi<LINE>", tbl, tags, 0xFF, 6);
        assertTrue(okFit.ok);
        assertEquals(4, okFit.requiredBytes); // H, i, FE, FF
        assertEquals(6, okFit.paddedBytes.length);
        assertEquals((byte) 0xFE, okFit.paddedBytes[2]);
        assertEquals((byte) 0xFF, okFit.paddedBytes[3]);
        assertEquals((byte) 0xFF, okFit.paddedBytes[5]);

        ScriptCodec.EncodeResult tooLong = ScriptCodec.encode("Hello!", tbl, tags, 0xFF, 6);
        assertFalse(tooLong.ok);
        assertTrue(tooLong.tooLong);
        assertEquals(7, tooLong.requiredBytes);
    }

    @Test
    public void csvRoundtripAndFindReplaceRespectsLengthGuard() throws Exception {
        CharTable tbl = TblPresets.create(TblPresets.Preset.ASCII);
        TranslationProject p = new TranslationProject("test.bin_100");
        p.terminatorByte = 0x00;
        p.entries.add(new ScriptStringEntry(0x10L, 10, "Hello", "Hi!!", ScriptStringEntry.Status.DONE));
        p.entries.add(new ScriptStringEntry(0x20L, 6, "World", "Hi", ScriptStringEntry.Status.DONE));

        String csv = ScriptCsvTransfer.toCsv(p.entries);
        List<ScriptCsvTransfer.CsvRow> rows = ScriptCsvTransfer.parseCsv(csv);
        assertEquals(2, rows.size());

        ScriptCsvTransfer.ImportSummary summary = ScriptCsvTransfer.preparePatchFromCsv(
                Arrays.asList(
                        new ScriptCsvTransfer.CsvRow(0x10L, 6, "Hello", "Hey"),
                        new ScriptCsvTransfer.CsvRow(0x20L, 6, "World", "TooLongHere")
                ),
                128L, tbl, Collections.emptyList(), 0x00);
        assertEquals(1, summary.appliedRows);
        assertEquals(1, summary.skippedRows);
        assertEquals(6, summary.patchMap.size());

        TranslationProject.ReplaceReport rep = p.findAndReplaceTranslations("Hi", "Hello!", true, tbl);
        assertEquals(1, rep.updatedCount);
        assertEquals(1, rep.skippedTooLong);
        TranslationProject.ReplaceReport rep2 = p.findAndReplaceTranslations("e", "a", true, tbl);
        assertEquals(1, rep2.updatedCount);
        assertEquals(0, rep2.skippedTooLong);
    }
}
