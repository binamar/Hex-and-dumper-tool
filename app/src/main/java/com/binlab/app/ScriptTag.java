package com.binlab.app;

import org.json.JSONException;
import org.json.JSONObject;

public final class ScriptTag {

    public final String name;
    public final String hexKey;
    public final byte[] bytes;
    public final int color;

    public ScriptTag(String name, String hexKey, int color) {
        String clean = sanitizeName(name);
        byte[] parsed = TblEntry.parseHexKey(hexKey);
        if (clean.isEmpty() || parsed == null || parsed.length == 0) {
            throw new IllegalArgumentException("Invalid tag name or hex bytes.");
        }
        this.name = clean;
        this.bytes = parsed;
        this.hexKey = toHex(parsed);
        this.color = (color != 0) ? color : 0xFF388BFD;
    }

    public String token() {
        return "<" + name + ">";
    }

    public static String sanitizeName(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.startsWith("<")) s = s.substring(1);
        if (s.endsWith(">")) s = s.substring(0, s.length() - 1);
        return s.trim().replaceAll("[<>\\r\\n]+", "");
    }

    private static String toHex(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) sb.append(String.format(java.util.Locale.US, "%02X", b & 0xFF));
        return sb.toString();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("name", name);
        obj.put("hexKey", hexKey);
        obj.put("color", color);
        return obj;
    }

    public static ScriptTag fromJson(JSONObject obj) throws JSONException {
        return new ScriptTag(
                obj.getString("name"),
                obj.getString("hexKey"),
                obj.optInt("color", 0xFF388BFD)
        );
    }
}
