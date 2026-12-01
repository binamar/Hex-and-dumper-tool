package com.binlab.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class CharTable {

    public final String id;
    public String name;
    private final List<TblEntry> entries = new ArrayList<>();
    private final char[] lookup = new char[256];
    private final boolean[] mapped = new boolean[256];

    public CharTable(String id, String name, List<TblEntry> initialEntries) {
        this.id = (id == null || id.isEmpty()) ? UUID.randomUUID().toString() : id;
        String clean = (name == null) ? "" : name.trim();
        this.name = clean.isEmpty() ? "Table" : clean;
        if (initialEntries != null) {
            entries.addAll(initialEntries);
        }
        rebuildLookup();
    }

    public List<TblEntry> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    public int size() {
        return entries.size();
    }

    public char mapByte(int unsignedByte) {
        int b = unsignedByte & 0xFF;
        return mapped[b] ? lookup[b] : '.';
    }

    public void setEntry(int byteValue, String text, boolean enabled) {
        int b = byteValue & 0xFF;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).byteValue == b) {
                entries.set(i, new TblEntry(b, text, enabled));
                rebuildLookup();
                return;
            }
        }
        entries.add(new TblEntry(b, text, enabled));
        sortEntries();
        rebuildLookup();
    }

    public void replaceEntryAt(int index, TblEntry updated) {
        if (index < 0 || index >= entries.size()) return;
        entries.remove(index);
        setEntry(updated.byteValue, updated.mappedText, updated.enabled);
    }

    public void toggleEntry(int index) {
        if (index < 0 || index >= entries.size()) return;
        TblEntry cur = entries.get(index);
        entries.set(index, cur.withEnabled(!cur.enabled));
        rebuildLookup();
    }

    public void removeEntryAt(int index) {
        if (index < 0 || index >= entries.size()) return;
        entries.remove(index);
        rebuildLookup();
    }

    private void sortEntries() {
        Collections.sort(entries, Comparator.comparingInt(e -> e.byteValue));
    }

    private void rebuildLookup() {
        for (int i = 0; i < 256; i++) {
            mapped[i] = false;
            lookup[i] = '.';
        }
        for (TblEntry e : entries) {
            if (e.enabled && !e.mappedText.isEmpty()) {
                int b = e.byteValue & 0xFF;
                mapped[b] = true;
                lookup[b] = e.displayChar();
            }
        }
    }

    public String toTblFormat() {
        StringBuilder sb = new StringBuilder();
        sb.append("# BinLab Character Table: ").append(name).append('\n');
        for (TblEntry e : entries) {
            if (e.enabled && !e.mappedText.isEmpty()) {
                sb.append(String.format(Locale.US, "%02X=%s\n", e.byteValue, e.mappedText));
            }
        }
        return sb.toString();
    }

    public static List<TblEntry> parseTblText(String raw) {
        List<TblEntry> parsed = new ArrayList<>();
        if (raw == null) return parsed;
        String[] lines = raw.split("\n");
        for (String rawLine : lines) {
            String line = rawLine.endsWith("\r") ? rawLine.substring(0, rawLine.length() - 1) : rawLine;
            String trimmedLeft = line.trim();
            if (trimmedLeft.isEmpty() || trimmedLeft.startsWith("#") || trimmedLeft.startsWith(";")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0 || eq >= line.length() - 1) continue;
            String hex = line.substring(0, eq).trim();
            if (hex.startsWith("0x") || hex.startsWith("0X")) hex = hex.substring(2);
            if (hex.length() < 1 || hex.length() > 2) continue;
            String val = line.substring(eq + 1);
            if (val.isEmpty()) continue;
            try {
                int bv = Integer.parseInt(hex, 16);
                if (bv >= 0 && bv <= 255) {
                    upsert(parsed, new TblEntry(bv, val, true));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        Collections.sort(parsed, Comparator.comparingInt(e -> e.byteValue));
        return parsed;
    }

    private static void upsert(List<TblEntry> list, TblEntry item) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).byteValue == item.byteValue) {
                list.set(i, item);
                return;
            }
        }
        list.add(item);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("name", name);
        JSONArray arr = new JSONArray();
        for (TblEntry e : entries) arr.put(e.toJson());
        obj.put("entries", arr);
        return obj;
    }

    public static CharTable fromJson(JSONObject obj) throws JSONException {
        String id = obj.optString("id", UUID.randomUUID().toString());
        String name = obj.optString("name", "Table");
        JSONArray arr = obj.optJSONArray("entries");
        List<TblEntry> list = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                list.add(TblEntry.fromJson(arr.getJSONObject(i)));
            }
        }
        return new CharTable(id, name, list);
    }
}
