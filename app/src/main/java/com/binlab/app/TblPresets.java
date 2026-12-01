package com.binlab.app;

import java.util.ArrayList;
import java.util.List;

public final class TblPresets {

    public enum Preset {
        ASCII,
        SHIFT_JIS,
        UTF16_LE,
        POKEMON_GEN3_EN
    }

    private TblPresets() {
    }

    public static CharTable create(Preset preset) {
        switch (preset) {
            case ASCII:
                return createAscii();
            case SHIFT_JIS:
                return new CharTable(null, "Shift-JIS", CharTable.EncodingMode.SHIFT_JIS, null);
            case UTF16_LE:
                return new CharTable(null, "UTF-16LE", CharTable.EncodingMode.UTF16_LE, null);
            case POKEMON_GEN3_EN:
                return createPokemonGen3En();
            default:
                return createAscii();
        }
    }

    private static CharTable createAscii() {
        List<TblEntry> entries = new ArrayList<>();
        for (int b = 0x20; b <= 0x7E; b++) {
            entries.add(new TblEntry(b, String.valueOf((char) b), true));
        }
        return new CharTable(null, "ASCII (0x20-0x7E)", CharTable.EncodingMode.CUSTOM, entries);
    }

    /**
     * International/English Pokemon Gen 3 character mappings (confirmed subset):
     * 0x00=space, 0xA1..0xAA='0'..'9', 0xAB='!', 0xAC='?', 0xAD='.', 0xAE='-',
     * 0xB8=',', 0xBA='/', 0xBB..0xD4='A'..'Z', 0xD5..0xEE='a'..'z', 0xF0=':'.
     * Omitted (not guessed): accented European letters, Japanese kana, special symbols, control codes FA..FF.
     */
    private static CharTable createPokemonGen3En() {
        List<TblEntry> entries = new ArrayList<>();
        entries.add(new TblEntry(0x00, " ", true));
        for (int i = 0; i < 10; i++) {
            entries.add(new TblEntry(0xA1 + i, String.valueOf((char) ('0' + i)), true));
        }
        entries.add(new TblEntry(0xAB, "!", true));
        entries.add(new TblEntry(0xAC, "?", true));
        entries.add(new TblEntry(0xAD, ".", true));
        entries.add(new TblEntry(0xAE, "-", true));
        entries.add(new TblEntry(0xB8, ",", true));
        entries.add(new TblEntry(0xBA, "/", true));
        for (int i = 0; i < 26; i++) {
            entries.add(new TblEntry(0xBB + i, String.valueOf((char) ('A' + i)), true));
        }
        for (int i = 0; i < 26; i++) {
            entries.add(new TblEntry(0xD5 + i, String.valueOf((char) ('a' + i)), true));
        }
        entries.add(new TblEntry(0xF0, ":", true));
        return new CharTable(null, "Pokemon Gen3 (EN)", CharTable.EncodingMode.CUSTOM, entries);
    }
}
