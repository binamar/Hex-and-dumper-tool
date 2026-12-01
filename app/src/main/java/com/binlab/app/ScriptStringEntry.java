package com.binlab.app;

import org.json.JSONException;
import org.json.JSONObject;

public final class ScriptStringEntry {

    public enum Status {
        UNTRANSLATED("Untranslated"),
        DONE("Done"),
        NEEDS_REVIEW("Needs Review");

        public final String label;

        Status(String label) {
            this.label = label;
        }
    }

    public final long offset;
    public final int maxTotalBytes;
    public final String originalText;
    public String translation;
    public Status status;

    public ScriptStringEntry(long offset, int maxTotalBytes, String originalText, String translation, Status status) {
        this.offset = offset;
        this.maxTotalBytes = Math.max(1, maxTotalBytes);
        this.originalText = (originalText != null) ? originalText : "";
        this.translation = (translation != null) ? translation : "";
        this.status = (status != null) ? status : Status.UNTRANSLATED;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("offset", offset);
        obj.put("maxTotalBytes", maxTotalBytes);
        obj.put("originalText", originalText);
        obj.put("translation", translation);
        obj.put("status", status.name());
        return obj;
    }

    public static ScriptStringEntry fromJson(JSONObject obj) throws JSONException {
        Status st = Status.UNTRANSLATED;
        try {
            st = Status.valueOf(obj.optString("status", "UNTRANSLATED"));
        } catch (IllegalArgumentException ignored) {}
        return new ScriptStringEntry(
                obj.getLong("offset"),
                obj.getInt("maxTotalBytes"),
                obj.optString("originalText", ""),
                obj.optString("translation", ""),
                st
        );
    }
}
