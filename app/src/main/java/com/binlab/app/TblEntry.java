package com.binlab.app;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

public final class TblEntry {

    public final String hexKey;
    public final byte[] keyBytes;
    public final int byteValue;
    public final String mappedText;
    public final boolean enabled;

    public TblEntry(int byteValue, String mappedText, boolean enabled) {
        this(String.format(Locale.US, "%02X", byteValue & 0xFF), mappedText, enabled);
    }

    public TblEntry(String hexKey, String mappedText, boolean enabled) {
        byte[] parsed = parseHexKey(hexKey);
        if (parsed == null || parsed.length == 0) {
            throw new IllegalArgumentException("Invalid hex key: " + hexKey);
        }
        this.keyBytes = parsed;
        this.hexKey = toHex(parsed);
        this.byteValue = (parsed.length == 1) ? (parsed[0] & 0xFF) : -1;
        this.mappedText = (mappedText == null) ? "" : mappedText;
        this.enabled = enabled;
    }

    public boolean isSingleByte() {
        return keyBytes.length == 1;
    }

    public TblEntry withEnabled(boolean nextEnabled) {
        return new TblEntry(hexKey, mappedText, nextEnabled);
    }

    public char displayChar() {
        if (!enabled || mappedText.isEmpty()) return '.';
        char c = mappedText.charAt(0);
        return (c >= 0x20 && c != 0x7F) ? c : '.';
    }

    public static byte[] parseHexKey(String raw) {
        if (raw == null) return null;
        String clean = raw.trim();
        if (clean.startsWith("0x") || clean.startsWith("0X")) clean = clean.substring(2);
        clean = clean.replaceAll("\\s+", "").toUpperCase(Locale.US);
        if (clean.isEmpty() || clean.length() > 8) return null;
        if (clean.length() == 1) clean = "0" + clean;
        if ((clean.length() & 1) != 0) return null;
        int len = clean.length() / 2;
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) {
            int hi = Character.digit(clean.charAt(i * 2), 16);
            int lo = Character.digit(clean.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format(Locale.US, "%02X", b & 0xFF));
        return sb.toString();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("hexKey", hexKey);
        obj.put("byteValue", byteValue);
        obj.put("mappedText", mappedText);
        obj.put("enabled", enabled);
        return obj;
    }

    public static TblEntry fromJson(JSONObject obj) throws JSONException {
        String hk = obj.optString("hexKey", "");
        String text = obj.getString("mappedText");
        boolean en = obj.optBoolean("enabled", true);
        if (!hk.isEmpty()) {
            return new TblEntry(hk, text, en);
        }
        int bv = obj.getInt("byteValue") & 0xFF;
        return new TblEntry(bv, text, en);
    }
}
