package com.binlab.app;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;
import java.util.UUID;

public final class PatchRecord {

    public final String id;
    public final long offset;
    public final byte[] oldBytes;
    public final byte[] newBytes;
    public final long timestampMs;
    public final String note;

    public PatchRecord(
            String id,
            long offset,
            byte[] oldBytes,
            byte[] newBytes,
            long timestampMs,
            String note
    ) {
        this.id = (id == null || id.isEmpty()) ? UUID.randomUUID().toString() : id;
        this.offset = offset;
        this.oldBytes = oldBytes != null ? oldBytes.clone() : new byte[0];
        this.newBytes = newBytes != null ? newBytes.clone() : new byte[0];
        this.timestampMs = timestampMs;
        this.note = (note == null) ? "" : note.trim();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("offset", offset);
        obj.put("oldHex", bytesToHex(oldBytes));
        obj.put("newHex", bytesToHex(newBytes));
        obj.put("timestampMs", timestampMs);
        obj.put("note", note);
        return obj;
    }

    public static PatchRecord fromJson(JSONObject obj) throws JSONException {
        String id = obj.optString("id", UUID.randomUUID().toString());
        long offset = obj.getLong("offset");
        byte[] oldBytes = hexToBytes(obj.getString("oldHex"));
        byte[] newBytes = hexToBytes(obj.getString("newHex"));
        long ts = obj.optLong("timestampMs", 0L);
        String note = obj.optString("note", "");
        if (oldBytes == null || newBytes == null || oldBytes.length != newBytes.length) {
            throw new JSONException("Mismatched oldHex/newHex byte lengths at offset " + offset);
        }
        return new PatchRecord(id, offset, oldBytes, newBytes, ts, note);
    }

    public static String bytesToHex(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) {
            sb.append(String.format(Locale.US, "%02X", b & 0xFF));
        }
        return sb.toString();
    }

    public static String formatSpacedHex(byte[] data, int maxBytes) {
        if (data == null || data.length == 0) {
            return "";
        }
        int limit = Math.min(data.length, maxBytes);
        StringBuilder sb = new StringBuilder(limit * 3 + 4);
        for (int i = 0; i < limit; i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format(Locale.US, "%02X", data[i] & 0xFF));
        }
        if (data.length > limit) {
            sb.append(" ...");
        }
        return sb.toString();
    }

    public static byte[] hexToBytes(String hex) {
        if (hex == null) return null;
        String clean = hex.replaceAll("\\s+", "");
        if ((clean.length() & 1) != 0) return null;
        byte[] out = new byte[clean.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(clean.charAt(i * 2), 16);
            int lo = Character.digit(clean.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }
}
