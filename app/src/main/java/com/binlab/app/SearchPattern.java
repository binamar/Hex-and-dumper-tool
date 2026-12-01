package com.binlab.app;

import java.util.Locale;

public final class SearchPattern {

    public static final int MAX_PATTERN_BYTES = 4096;

    public final byte[] bytes;
    public final boolean[] wildcard;

    public SearchPattern(byte[] bytes, boolean[] wildcard) {
        this.bytes = bytes;
        this.wildcard = wildcard;
    }

    public static SearchPattern parseWildcardHex(String raw) {
        if (raw == null) return null;
        String cleaned = raw.replace("0x", "").replace("0X", "").replaceAll("\\s+", "");
        if (cleaned.isEmpty() || (cleaned.length() & 1) != 0 || cleaned.length() > MAX_PATTERN_BYTES * 2) {
            return null;
        }
        int len = cleaned.length() / 2;
        byte[] out = new byte[len];
        boolean[] mask = new boolean[len];
        int concrete = 0;
        for (int i = 0; i < len; i++) {
            char c0 = cleaned.charAt(i * 2);
            char c1 = cleaned.charAt(i * 2 + 1);
            if (c0 == '?' && c1 == '?') {
                mask[i] = true;
            } else {
                int hi = Character.digit(c0, 16);
                int lo = Character.digit(c1, 16);
                if (hi < 0 || lo < 0) return null;
                out[i] = (byte) ((hi << 4) | lo);
                concrete++;
            }
        }
        return (concrete > 0) ? new SearchPattern(out, mask) : null;
    }

    public static byte[] encodeNumber(String raw, int bits, boolean bigEndian) {
        if (raw == null || (bits != 16 && bits != 32 && bits != 64)) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;

        long val;
        boolean negative = s.startsWith("-");
        try {
            if (s.startsWith("0x") || s.startsWith("0X")) {
                String hex = s.substring(2);
                if (hex.isEmpty() || hex.length() > bits / 4) return null;
                val = Long.parseUnsignedLong(hex, 16);
            } else if (negative) {
                val = Long.parseLong(s, 10);
                if (bits == 16 && (val < Short.MIN_VALUE || val > Short.MAX_VALUE)) return null;
                if (bits == 32 && (val < Integer.MIN_VALUE || val > Integer.MAX_VALUE)) return null;
            } else {
                val = Long.parseUnsignedLong(s, 10);
                if (bits == 16 && Long.compareUnsigned(val, 0xFFFFL) > 0) return null;
                if (bits == 32 && Long.compareUnsigned(val, 0xFFFFFFFFL) > 0) return null;
            }
        } catch (NumberFormatException e) {
            return null;
        }

        int byteCount = bits / 8;
        byte[] out = new byte[byteCount];
        for (int i = 0; i < byteCount; i++) {
            int shift = bigEndian ? ((byteCount - 1 - i) * 8) : (i * 8);
            out[i] = (byte) ((val >>> shift) & 0xFFL);
        }
        return out;
    }

    public static String previewNumberBytes(String raw, int bits, boolean bigEndian) {
        if (raw == null || raw.trim().isEmpty()) {
            return "Target bytes: —";
        }
        byte[] encoded = encodeNumber(raw, bits, bigEndian);
        if (encoded == null) {
            return String.format(Locale.US, "Invalid %d-bit value", bits);
        }
        return "Target bytes: " + PatchRecord.formatSpacedHex(encoded, encoded.length);
    }
}
