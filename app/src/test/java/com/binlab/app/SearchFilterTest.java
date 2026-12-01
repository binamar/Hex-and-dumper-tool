package com.binlab.app;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TreeMap;

import static org.junit.Assert.*;

public class SearchFilterTest {

    @Test
    public void filtersByTypeOffsetLengthIncludeExcludeAndChips() {
        SearchFilterCriteria c = new SearchFilterCriteria();
        c.type = SearchFilterCriteria.TypeFilter.TEXT;
        c.minOffset = 0x100L;
        c.maxOffset = 0x200L;
        c.minLength = 6;
        c.setMustContainWords("coin");
        c.setMustNotContainWords("debug");

        assertTrue(c.matches(0x150L, 12, false, true, "player_coins_total"));
        assertFalse(c.matches(0x150L, 12, true, false, "123456")); // wrong type
        assertFalse(c.matches(0x50L, 12, false, true, "player_coins_total")); // below minOffset
        assertFalse(c.matches(0x150L, 4, false, true, "coin")); // too short
        assertFalse(c.matches(0x150L, 12, false, true, "player_gems_total")); // missing mustContain
        assertFalse(c.matches(0x150L, 18, false, true, "debug_player_coins")); // hits exclude

        List<SearchFilterCriteria.Chip> chips = c.buildActiveChips();
        assertEquals(6, chips.size());
        chips.get(chips.size() - 1).remove(); // remove -debug chip
        assertTrue(c.matches(0x150L, 18, false, true, "debug_player_coins"));
    }

    @Test
    public void scansAllMatchesInPagedChunks() throws Exception {
        File tmp = File.createTempFile("binlab_searchall", ".bin");
        tmp.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] pad = new byte[70000];
            System.arraycopy("coin_gold".getBytes(StandardCharsets.US_ASCII), 0, pad, 100, 9);
            System.arraycopy("123456".getBytes(StandardCharsets.US_ASCII), 0, pad, 65533, 6); // crosses 64KB boundary
            System.arraycopy("coin_debug".getBytes(StandardCharsets.US_ASCII), 0, pad, 69000, 10);
            fos.write(pad);
        }

        SearchAllEngine.Result textRes = SearchAllEngine.scanAll(
                tmp, "coin", false, "coin".getBytes(StandardCharsets.US_ASCII),
                true, new TreeMap<>(), null, null);
        assertEquals(2, textRes.items.size());
        assertEquals(100L, textRes.items.get(0).offset);
        assertEquals(69000L, textRes.items.get(1).offset);

        SearchAllEngine.Result numRes = SearchAllEngine.scanAll(
                tmp, "1234", false, "1234".getBytes(StandardCharsets.US_ASCII),
                false, new TreeMap<>(), null, null);
        assertEquals(1, numRes.items.size());
        assertTrue(numRes.items.get(0).isNumber);
        assertEquals(6, numRes.items.get(0).spanLength);
    }
}
