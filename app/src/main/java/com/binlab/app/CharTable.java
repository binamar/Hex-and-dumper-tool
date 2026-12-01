package com.binlab.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class CharTable {

    public enum EncodingMode {
        CUSTOM,
        SHIFT_JIS,
        UTF16_LE
    }

    private static final Charset SJIS_CHARSET = Charset.isSupported("Shift_JIS")
            ? Charset.forName("Shift_JIS") : null;

    public final String id;
    public String name;
    public EncodingMode mode;
    private final List<TblEntry> entries = new ArrayList<>();
    private final char[] lookup = new char[256];
    private final boolean[] mapped = new boolean[256];
    private final List<TblEntry> multiEntries = new ArrayList<>();

    public CharTable(String id, String name, List<TblEntry> initialEntries) {
        this(id, name, EncodingMode.CUSTOM, initialEntries);
    }

    public CharTable(String id, String name, EncodingMode mode, List<TblEntry> initialEntries) {
        this.id = (id == null || id.isEmpty()) ? UUID.randomUUID().toString() : id;
        String clean = (name == null) ? "" : name.trim();
        this.name = clean.isEmpty() ? "Table" : clean;
        this.mode = (mode != null) ? mode : EncodingMode.CUSTOM;
        if (initialEntries != null) entries.addAll(initialEntries);
        rebuildLookup();
    }

    public List<TblEntry> getEntries() { return Collections.unmodifiableList(entries); }
    public int size() { return entries.size(); }

    public char mapByte(int unsignedByte) {
        int b = unsignedByte & 0xFF;
        if (mapped[b]) return lookup[b];
        if (mode == EncodingMode.SHIFT_JIS) {
            if (b >= 0x20 && b <= 0x7E) return (char) b;
            if (b >= 0xA1 && b <= 0xDF && SJIS_CHARSET != null) {
                String s = new String(new byte[]{(byte) b}, SJIS_CHARSET);
                if (!s.isEmpty()) return s.charAt(0);
            }
        }
        return '.';
    }

    public void appendRowText(byte[] data, int start, int available, StringBuilder dest) {
        int i = 0;
        while (i < available) {
            TblEntry multi = matchMultiByte(data, start + i, available - i);
            if (multi != null) {
                dest.append(multi.displayChar());
                for (int k = 1; k < multi.keyBytes.length; k++) dest.append(' ');
                i += multi.keyBytes.length;
                continue;
            }
            int b = data[start + i] & 0xFF;
            if (mapped[b]) {
                dest.append(lookup[b]);
                i++;
                continue;
            }
            if (mode == EncodingMode.UTF16_LE && i + 1 < available) {
                int lo = data[start + i] & 0xFF;
                int hi = data[start + i + 1] & 0xFF;
                char c = (char) ((hi << 8) | lo);
                dest.append((c >= 0x20 && c != 0x7F && !Character.isISOControl(c)) ? c : '.');
                dest.append(' ');
                i += 2;
                continue;
            }
            if (mode == EncodingMode.SHIFT_JIS && i + 1 < available && isSjisLead(b)) {
                int b2 = data[start + i + 1] & 0xFF;
                if (isSjisTrail(b2) && SJIS_CHARSET != null) {
                    String s = new String(new byte[]{(byte) b, (byte) b2}, SJIS_CHARSET);
                    char c = s.isEmpty() ? '\uFFFD' : s.charAt(0);
                    if (c != '\uFFFD' && !Character.isISOControl(c)) {
                        dest.append(c).append(' ');
                        i += 2;
                        continue;
                    }
                }
            }
            dest.append(mapByte(b));
            i++;
        }
    }

    private TblEntry matchMultiByte(byte[] data, int pos, int remain) {
        for (int i = 0; i < multiEntries.size(); i++) {
            TblEntry e = multiEntries.get(i);
            byte[] k = e.keyBytes;
            if (k.length <= remain && matchesBytes(data, pos, k)) return e;
        }
        return null;
    }

    private static boolean matchesBytes(byte[] data, int pos, byte[] key) {
        for (int i = 0; i < key.length; i++) if (data[pos + i] != key[i]) return false;
        return true;
    }

    private static boolean isSjisLead(int b) {
        return (b >= 0x81 && b <= 0x9F) || (b >= 0xE0 && b <= 0xFC);
    }

    private static boolean isSjisTrail(int b) {
        return (b >= 0x40 && b <= 0x7E) || (b >= 0x80 && b <= 0xFC);
    }

    public void setEntry(int byteValue, String text, boolean enabled) {
        setEntry(String.format(java.util.Locale.US, "%02X", byteValue & 0xFF), text, enabled);
    }

    public void setEntry(String hexKey, String text, boolean enabled) {
        TblEntry next = new TblEntry(hexKey, text, enabled);
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).hexKey.equals(next.hexKey)) {
                entries.set(i, next);
                rebuildLookup();
                return;
            }
        }
        entries.add(next);
        sortEntries();
        rebuildLookup();
    }

    public void replaceEntryAt(int index, TblEntry updated) {
        if (index < 0 || index >= entries.size()) return;
        entries.remove(index);
        setEntry(updated.hexKey, updated.mappedText, updated.enabled);
    }

    public void toggleEntry(int index) {
        if (index < 0 || index >= entries.size()) return;
        entries.set(index, entries.get(index).withEnabled(!entries.get(index).enabled));
        rebuildLookup();
    }

    public void removeEntryAt(int index) {
        if (index < 0 || index >= entries.size()) return;
        entries.remove(index);
        rebuildLookup();
    }

    private void sortEntries() {
        Collections.sort(entries, (a, b) -> {
            int cmp = Integer.compare(a.keyBytes.length, b.keyBytes.length);
            return (cmp != 0) ? cmp : a.hexKey.compareTo(b.hexKey);
        });
    }

    private void rebuildLookup() {
        for (int i = 0; i < 256; i++) {
            mapped[i] = false;
            lookup[i] = '.';
        }
        multiEntries.clear();
        for (TblEntry e : entries) {
            if (!e.enabled || e.mappedText.isEmpty()) continue;
            if (e.isSingleByte()) {
                mapped[e.byteValue] = true;
                lookup[e.byteValue] = e.displayChar();
            } else {
                multiEntries.add(e);
            }
        }
        Collections.sort(multiEntries, (a, b) -> Integer.compare(b.keyBytes.length, a.keyBytes.length));
    }

    public String toTblFormat() {
        StringBuilder sb = new StringBuilder();
        sb.append("# BinLab Character Table: ").append(name).append('\n');
        for (TblEntry e : entries) {
            if (e.enabled && !e.mappedText.isEmpty()) {
                sb.append(e.hexKey).append('=').append(e.mappedText).append('\n');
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
            String val = line.substring(eq + 1);
            if (val.isEmpty() || TblEntry.parseHexKey(hex) == null) continue;
            upsert(parsed, new TblEntry(hex, val, true));
        }
        Collections.sort(parsed, (a, b) -> {
            int cmp = Integer.compare(a.keyBytes.length, b.keyBytes.length);
            return (cmp != 0) ? cmp : a.hexKey.compareTo(b.hexKey);
        });
        return parsed;
    }

    private static void upsert(List<TblEntry> list, TblEntry item) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).hexKey.equals(item.hexKey)) { list.set(i, item); return; }
        }
        list.add(item);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("name", name);
        obj.put("mode", mode.name());
        JSONArray arr = new JSONArray();
        for (TblEntry e : entries) arr.put(e.toJson());
        obj.put("entries", arr);
        return obj;
    }

    public static CharTable fromJson(JSONObject obj) throws JSONException {
        String id = obj.optString("id", UUID.randomUUID().toString());
        String name = obj.optString("name", "Table");
        EncodingMode mode = EncodingMode.CUSTOM;
        try {
            mode = EncodingMode.valueOf(obj.optString("mode", "CUSTOM"));
        } catch (IllegalArgumentException ignored) {}
        JSONArray arr = obj.optJSONArray("entries");
        List<TblEntry> list = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) list.add(TblEntry.fromJson(arr.getJSONObject(i)));
        }
        return new CharTable(id, name, mode, list);
    }
}
