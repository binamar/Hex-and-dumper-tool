package com.binlab.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class TranslationProject {

    public static final class ReplaceReport {
        public final int updatedCount;
        public final int skippedTooLong;

        public ReplaceReport(int updatedCount, int skippedTooLong) {
            this.updatedCount = updatedCount;
            this.skippedTooLong = skippedTooLong;
        }
    }

    public final String fileKey;
    public int terminatorByte = 0xFF;
    public int minLength = 3;
    public final List<ScriptTag> tags = new ArrayList<>();
    public final Map<String, String> glossary = new LinkedHashMap<>();
    public final List<ScriptStringEntry> entries = new ArrayList<>();

    public TranslationProject(String fileKey) {
        this.fileKey = (fileKey == null || fileKey.isEmpty()) ? "project" : fileKey;
    }

    public static String makeFileKey(String fileName, long fileSize) {
        String safe = (fileName == null || fileName.isEmpty()) ? "binary" : fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        return safe + "_" + fileSize;
    }

    public void replaceEntriesPreservingTranslations(List<ScriptStringEntry> extracted) {
        Map<Long, ScriptStringEntry> existingByOff = new LinkedHashMap<>();
        for (ScriptStringEntry e : entries) existingByOff.put(e.offset, e);
        entries.clear();
        for (ScriptStringEntry fresh : extracted) {
            ScriptStringEntry prev = existingByOff.get(fresh.offset);
            if (prev != null && prev.maxTotalBytes == fresh.maxTotalBytes) {
                entries.add(new ScriptStringEntry(fresh.offset, fresh.maxTotalBytes,
                        fresh.originalText, prev.translation, prev.status));
            } else {
                entries.add(fresh);
            }
        }
    }

    public int countDone() {
        int c = 0;
        for (ScriptStringEntry e : entries) if (e.status == ScriptStringEntry.Status.DONE) c++;
        return c;
    }

    public int countNeedsReview() {
        int c = 0;
        for (ScriptStringEntry e : entries) if (e.status == ScriptStringEntry.Status.NEEDS_REVIEW) c++;
        return c;
    }

    public double percentDone() {
        return entries.isEmpty() ? 0.0 : (countDone() * 100.0) / entries.size();
    }

    public String formatProgressSummary() {
        return String.format(Locale.US, "Strings: %,d • Done: %,d (%.1f%%) • Review: %,d",
                entries.size(), countDone(), percentDone(), countNeedsReview());
    }

    public ReplaceReport findAndReplaceTranslations(
            String find, String replaceWith, boolean caseSensitive, CharTable table
    ) {
        if (find == null || find.isEmpty()) return new ReplaceReport(0, 0);
        String rep = (replaceWith != null) ? replaceWith : "";
        int updated = 0;
        int skipped = 0;
        for (ScriptStringEntry e : entries) {
            if (e.translation.isEmpty()) continue;
            String next = replaceText(e.translation, find, rep, caseSensitive);
            if (next.equals(e.translation)) continue;
            ScriptCodec.EncodeResult er = ScriptCodec.encode(next, table, tags, terminatorByte, e.maxTotalBytes);
            if (er.ok) {
                e.translation = next;
                updated++;
            } else {
                skipped++;
            }
        }
        return new ReplaceReport(updated, skipped);
    }

    private static String replaceText(String src, String find, String rep, boolean caseSensitive) {
        if (caseSensitive) return src.replace(find, rep);
        String lowerSrc = src.toLowerCase(Locale.US);
        String lowerFind = find.toLowerCase(Locale.US);
        StringBuilder out = new StringBuilder();
        int idx = 0;
        int hit;
        while ((hit = lowerSrc.indexOf(lowerFind, idx)) >= 0) {
            out.append(src, idx, hit).append(rep);
            idx = hit + find.length();
        }
        out.append(src, idx, src.length());
        return out.toString();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("fileKey", fileKey);
        obj.put("terminatorByte", terminatorByte & 0xFF);
        obj.put("minLength", minLength);
        JSONArray tArr = new JSONArray();
        for (ScriptTag t : tags) tArr.put(t.toJson());
        obj.put("tags", tArr);
        JSONObject gObj = new JSONObject();
        for (Map.Entry<String, String> g : glossary.entrySet()) gObj.put(g.getKey(), g.getValue());
        obj.put("glossary", gObj);
        JSONArray eArr = new JSONArray();
        for (ScriptStringEntry e : entries) eArr.put(e.toJson());
        obj.put("entries", eArr);
        return obj;
    }

    public static TranslationProject fromJson(JSONObject obj) throws JSONException {
        TranslationProject p = new TranslationProject(obj.optString("fileKey", "project"));
        p.terminatorByte = obj.optInt("terminatorByte", 0xFF) & 0xFF;
        p.minLength = Math.max(1, obj.optInt("minLength", 3));
        JSONArray tArr = obj.optJSONArray("tags");
        if (tArr != null) {
            for (int i = 0; i < tArr.length(); i++) p.tags.add(ScriptTag.fromJson(tArr.getJSONObject(i)));
        }
        JSONObject gObj = obj.optJSONObject("glossary");
        if (gObj != null) {
            Iterator<String> keys = gObj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                p.glossary.put(k, gObj.optString(k, ""));
            }
        }
        JSONArray eArr = obj.optJSONArray("entries");
        if (eArr != null) {
            for (int i = 0; i < eArr.length(); i++) p.entries.add(ScriptStringEntry.fromJson(eArr.getJSONObject(i)));
        }
        return p;
    }
}
