package com.binlab.app;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RelativeSearchTest {

    @Test
    public void findsShiftedWordAcrossPageBoundaryAndBuildsTable() throws Exception {
        byte[] data = new byte[70000];
        int shift = 0x20;
        String word = "COIN";
        int targetPos = 65534;
        for (int i = 0; i < word.length(); i++) {
            data[targetPos + i] = (byte) (word.charAt(i) + shift);
        }

        File f = File.createTempFile("binlab_rel", ".bin");
        f.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(data);
        }

        RelativeSearchEngine.Result res = RelativeSearchEngine.scanFile(
                f, word, new TreeMap<>(), null, null
        );
        assertFalse(res.truncated);
        assertEquals(1, res.matches.size());
        assertEquals(targetPos, res.matches.get(0).offset);

        Map<Integer, Character> table = RelativeSearchEngine.buildTableFromMatch(word, res.matches.get(0).matchedBytes);
        assertEquals(Character.valueOf('A'), table.get('A' + shift));
        assertEquals(Character.valueOf('C'), table.get('C' + shift));
        assertEquals(Character.valueOf('Z'), table.get('Z' + shift));
    }

    @Test
    public void capsRelativeMatchesAtTwoThousand() throws Exception {
        byte[] data = new byte[5000];
        for (int i = 0; i < data.length; i += 2) {
            data[i] = 0x10;
            data[i + 1] = 0x11;
        }
        File f = File.createTempFile("binlab_rel_cap", ".bin");
        f.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(data);
        }

        RelativeSearchEngine.Result res = RelativeSearchEngine.scanFile(f, "AB", new TreeMap<>(), null, null);
        assertTrue(res.truncated);
        assertEquals(RelativeSearchEngine.MAX_MATCHES, res.matches.size());
    }
}
