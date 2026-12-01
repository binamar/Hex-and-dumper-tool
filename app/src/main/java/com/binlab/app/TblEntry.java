package com.binlab.app;

import org.json.JSONException;
import org.json.JSONObject;

public final class TblEntry {

    public final int byteValue;
    public final String mappedText;
    public final boolean enabled;

    public TblEntry(int byteValue, String mappedText, boolean enabled) {
        this.byteValue = byteValue & 0xFF;
        this.mappedText = (mappedText == null) ? "" : mappedText;
        this.enabled = enabled;
    }

    public TblEntry withEnabled(boolean nextEnabled) {
        return new TblEntry(byteValue, mappedText, nextEnabled);
    }

    public TblEntry withMapping(int nextByte, String nextText) {
        return new TblEntry(nextByte, nextText, enabled);
    }

    public char displayChar() {
        if (!enabled || mappedText.isEmpty()) return '.';
        char c = mappedText.charAt(0);
        return (c >= 0x20 && c != 0x7F) ? c : '.';
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("byteValue", byteValue);
        obj.put("mappedText", mappedText);
        obj.put("enabled", enabled);
        return obj;
    }

    public static TblEntry fromJson(JSONObject obj) throws JSONException {
        int bv = obj.getInt("byteValue") & 0xFF;
        String text = obj.getString("mappedText");
        boolean en = obj.optBoolean("enabled", true);
        return new TblEntry(bv, text, en);
    }
}
