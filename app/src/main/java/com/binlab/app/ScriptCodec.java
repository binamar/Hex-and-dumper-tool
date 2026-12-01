package com.binlab.app;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ScriptCodec {

    public static final class EncodeResult {
        public final boolean ok;
        public final boolean tooLong;
        public final int requiredBytes;
        public final byte[] paddedBytes;
        public final String error;

        private EncodeResult(boolean ok, boolean tooLong, int requiredBytes, byte[] paddedBytes, String error) {
            this.ok = ok;
            this.tooLong = tooLong;
            this.requiredBytes = requiredBytes;
            this.paddedBytes = paddedBytes;
            this.error = error;
        }
    }

    private static final Charset SJIS = Charset.isSupported("Shift_JIS") ? Charset.forName("Shift_JIS") : null;

    private ScriptCodec() {
    }

    public static String decodePayload(byte[] data, int payloadLen, CharTable table, List<ScriptTag> tags) {
        if (data == null || payloadLen <= 0) return "";
        List<ScriptTag> sortedTags = sortTagsLongestFirst(tags);
        List<TblEntry> sortedTbl = sortEnabledTblLongestKeyFirst(table);
        CharTable.EncodingMode mode = (table != null) ? table.mode : CharTable.EncodingMode.CUSTOM;
        boolean asciiFallback = (table == null) || (mode == CharTable.EncodingMode.CUSTOM && table.size() == 0);

        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < payloadLen) {
            ScriptTag tag = matchTagBytes(data, i, payloadLen - i, sortedTags);
            if (tag != null) {
                sb.append(tag.token());
                i += tag.bytes.length;
                continue;
            }
            TblEntry entry = matchTblBytes(data, i, payloadLen - i, sortedTbl);
            if (entry != null) {
                sb.append(entry.mappedText);
                i += entry.keyBytes.length;
                continue;
            }
            int b = data[i] & 0xFF;
            if (mode == CharTable.EncodingMode.UTF16_LE && i + 1 < payloadLen) {
                char c = (char) (((data[i + 1] & 0xFF) << 8) | b);
                sb.append(c);
                i += 2;
                continue;
            }
            if (mode == CharTable.EncodingMode.SHIFT_JIS && SJIS != null) {
                if (i + 1 < payloadLen && isSjisLead(b) && isSjisTrail(data[i + 1] & 0xFF)) {
                    sb.append(new String(data, i, 2, SJIS));
                    i += 2;
                    continue;
                }
                if ((b >= 0x20 && b <= 0x7E) || (b >= 0xA1 && b <= 0xDF)) {
                    sb.append(new String(data, i, 1, SJIS));
                    i++;
                    continue;
                }
            }
            if (asciiFallback && b >= 0x20 && b <= 0x7E) {
                sb.append((char) b);
            } else {
                sb.append(String.format(java.util.Locale.US, "<$%02X>", b));
            }
            i++;
        }
        return sb.toString();
    }

    public static EncodeResult encode(
            String text,
            CharTable table,
            List<ScriptTag> tags,
            int terminatorByte,
            int maxTotalBytes
    ) {
        if (text == null) text = "";
        List<TblEntry> byText = sortEnabledTblLongestTextFirst(table);
        CharTable.EncodingMode mode = (table != null) ? table.mode : CharTable.EncodingMode.CUSTOM;
        boolean asciiFallback = (table == null) || (mode == CharTable.EncodingMode.CUSTOM && table.size() == 0);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < text.length()) {
            if (text.charAt(i) == '<') {
                int close = text.indexOf('>', i + 1);
                if (close > i + 1) {
                    String inner = text.substring(i + 1, close);
                    ScriptTag matchedTag = findTagByName(tags, inner);
                    if (matchedTag != null) {
                        out.write(matchedTag.bytes, 0, matchedTag.bytes.length);
                        i = close + 1;
                        continue;
                    }
                    if (inner.startsWith("$") && inner.length() == 3) {
                        byte[] raw = TblEntry.parseHexKey(inner.substring(1));
                        if (raw != null) {
                            out.write(raw, 0, raw.length);
                            i = close + 1;
                            continue;
                        }
                    }
                }
            }

            TblEntry tblMatch = matchTblText(text, i, byText);
            if (tblMatch != null) {
                out.write(tblMatch.keyBytes, 0, tblMatch.keyBytes.length);
                i += tblMatch.mappedText.length();
                continue;
            }

            char c = text.charAt(i);
            if (mode == CharTable.EncodingMode.UTF16_LE) {
                byte[] b = String.valueOf(c).getBytes(StandardCharsets.UTF_16LE);
                out.write(b, 0, b.length);
                i++;
                continue;
            }
            if (mode == CharTable.EncodingMode.SHIFT_JIS && SJIS != null) {
                String ch = String.valueOf(c);
                byte[] b = ch.getBytes(SJIS);
                String round = new String(b, SJIS);
                if (!round.equals(ch)) {
                    return new EncodeResult(false, false, 0, null, "Not encodable in Shift-JIS: '" + c + "'");
                }
                out.write(b, 0, b.length);
                i++;
                continue;
            }
            if (asciiFallback && c >= 0x20 && c <= 0x7E) {
                out.write((byte) c);
                i++;
                continue;
            }
            return new EncodeResult(false, false, 0, null, "Unmapped character '" + c + "' in active table.");
        }

        out.write(terminatorByte & 0xFF);
        byte[] rawEncoded = out.toByteArray();
        int required = rawEncoded.length;
        if (required > maxTotalBytes) {
            return new EncodeResult(false, true, required, null,
                    "Too long: " + required + " bytes > allowed " + maxTotalBytes + " bytes.");
        }
        byte[] padded = new byte[maxTotalBytes];
        System.arraycopy(rawEncoded, 0, padded, 0, required);
        for (int p = required; p < maxTotalBytes; p++) {
            padded[p] = (byte) (terminatorByte & 0xFF);
        }
        return new EncodeResult(true, false, required, padded, null);
    }

    private static List<ScriptTag> sortTagsLongestFirst(List<ScriptTag> tags) {
        if (tags == null || tags.isEmpty()) return Collections.emptyList();
        List<ScriptTag> copy = new ArrayList<>(tags);
        Collections.sort(copy, (a, b) -> Integer.compare(b.bytes.length, a.bytes.length));
        return copy;
    }

    private static List<TblEntry> sortEnabledTblLongestKeyFirst(CharTable table) {
        if (table == null) return Collections.emptyList();
        List<TblEntry> out = new ArrayList<>();
        for (TblEntry e : table.getEntries()) if (e.enabled && !e.mappedText.isEmpty()) out.add(e);
        Collections.sort(out, (a, b) -> Integer.compare(b.keyBytes.length, a.keyBytes.length));
        return out;
    }

    private static List<TblEntry> sortEnabledTblLongestTextFirst(CharTable table) {
        if (table == null) return Collections.emptyList();
        List<TblEntry> out = new ArrayList<>();
        for (TblEntry e : table.getEntries()) if (e.enabled && !e.mappedText.isEmpty()) out.add(e);
        Collections.sort(out, (a, b) -> Integer.compare(b.mappedText.length(), a.mappedText.length()));
        return out;
    }

    private static ScriptTag matchTagBytes(byte[] data, int pos, int remain, List<ScriptTag> tags) {
        for (int i = 0; i < tags.size(); i++) {
            ScriptTag t = tags.get(i);
            if (t.bytes.length <= remain && startsWith(data, pos, t.bytes)) return t;
        }
        return null;
    }

    private static TblEntry matchTblBytes(byte[] data, int pos, int remain, List<TblEntry> entries) {
        for (int i = 0; i < entries.size(); i++) {
            TblEntry e = entries.get(i);
            if (e.keyBytes.length <= remain && startsWith(data, pos, e.keyBytes)) return e;
        }
        return null;
    }

    private static TblEntry matchTblText(String text, int pos, List<TblEntry> entries) {
        for (int i = 0; i < entries.size(); i++) {
            TblEntry e = entries.get(i);
            if (text.startsWith(e.mappedText, pos)) return e;
        }
        return null;
    }

    private static ScriptTag findTagByName(List<ScriptTag> tags, String name) {
        if (tags == null) return null;
        for (int i = 0; i < tags.size(); i++) {
            if (tags.get(i).name.equalsIgnoreCase(name)) return tags.get(i);
        }
        return null;
    }

    private static boolean startsWith(byte[] data, int pos, byte[] pat) {
        for (int i = 0; i < pat.length; i++) if (data[pos + i] != pat[i]) return false;
        return true;
    }

    private static boolean isSjisLead(int b) { return (b >= 0x81 && b <= 0x9F) || (b >= 0xE0 && b <= 0xFC); }
    private static boolean isSjisTrail(int b) { return (b >= 0x40 && b <= 0x7E) || (b >= 0x80 && b <= 0xFC); }
}
