package com.binlab.app;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class ValueInspector {

    public static final class Report {
        public final int byteCount;
        public final String hexBytes;
        public final String int8Signed;
        public final String int8Unsigned;
        public final String int16LeSigned;
        public final String int16LeUnsigned;
        public final String int16BeSigned;
        public final String int16BeUnsigned;
        public final String int32LeSigned;
        public final String int32LeUnsigned;
        public final String int32BeSigned;
        public final String int32BeUnsigned;
        public final String int64LeSigned;
        public final String int64LeUnsigned;
        public final String int64BeSigned;
        public final String int64BeUnsigned;
        public final String float32Le;
        public final String float32Be;
        public final String float64Le;
        public final String float64Be;
        public final String asciiText;
        public final String utf16LeText;
        public final String utf16BeText;
        public final String tableText;

        Report(int byteCount, String hexBytes,
               String int8Signed, String int8Unsigned,
               String int16LeSigned, String int16LeUnsigned, String int16BeSigned, String int16BeUnsigned,
               String int32LeSigned, String int32LeUnsigned, String int32BeSigned, String int32BeUnsigned,
               String int64LeSigned, String int64LeUnsigned, String int64BeSigned, String int64BeUnsigned,
               String float32Le, String float32Be, String float64Le, String float64Be,
               String asciiText, String utf16LeText, String utf16BeText, String tableText) {
            this.byteCount = byteCount;
            this.hexBytes = hexBytes;
            this.int8Signed = int8Signed;
            this.int8Unsigned = int8Unsigned;
            this.int16LeSigned = int16LeSigned;
            this.int16LeUnsigned = int16LeUnsigned;
            this.int16BeSigned = int16BeSigned;
            this.int16BeUnsigned = int16BeUnsigned;
            this.int32LeSigned = int32LeSigned;
            this.int32LeUnsigned = int32LeUnsigned;
            this.int32BeSigned = int32BeSigned;
            this.int32BeUnsigned = int32BeUnsigned;
            this.int64LeSigned = int64LeSigned;
            this.int64LeUnsigned = int64LeUnsigned;
            this.int64BeSigned = int64BeSigned;
            this.int64BeUnsigned = int64BeUnsigned;
            this.float32Le = float32Le;
            this.float32Be = float32Be;
            this.float64Le = float64Le;
            this.float64Be = float64Be;
            this.asciiText = asciiText;
            this.utf16LeText = utf16LeText;
            this.utf16BeText = utf16BeText;
            this.tableText = tableText;
        }
    }

    private ValueInspector() {
    }

    public static Report inspect(byte[] data, int count, CharTable activeTable) {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("At least 1 byte is required.");
        }
        int n = Math.max(1, Math.min(8, Math.min(count, data.length)));
        StringBuilder hex = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) hex.append(' ');
            hex.append(String.format(Locale.US, "%02X", data[i] & 0xFF));
        }

        byte b0 = data[0];
        String i8s = String.valueOf((int) b0);
        String i8u = String.valueOf(b0 & 0xFF);

        String i16LeS = "(need 2+ bytes)", i16LeU = "(need 2+ bytes)";
        String i16BeS = "(need 2+ bytes)", i16BeU = "(need 2+ bytes)";
        if (n >= 2) {
            int le16 = (data[0] & 0xFF) | ((data[1] & 0xFF) << 8);
            int be16 = ((data[0] & 0xFF) << 8) | (data[1] & 0xFF);
            i16LeS = String.valueOf((short) le16);
            i16LeU = String.valueOf(le16);
            i16BeS = String.valueOf((short) be16);
            i16BeU = String.valueOf(be16);
        }

        String i32LeS = "(need 4+ bytes)", i32LeU = "(need 4+ bytes)";
        String i32BeS = "(need 4+ bytes)", i32BeU = "(need 4+ bytes)";
        String f32Le = "(need 4+ bytes)", f32Be = "(need 4+ bytes)";
        if (n >= 4) {
            int le32 = (data[0] & 0xFF) | ((data[1] & 0xFF) << 8)
                    | ((data[2] & 0xFF) << 16) | ((data[3] & 0xFF) << 24);
            int be32 = ((data[0] & 0xFF) << 24) | ((data[1] & 0xFF) << 16)
                    | ((data[2] & 0xFF) << 8) | (data[3] & 0xFF);
            i32LeS = String.valueOf(le32);
            i32LeU = Integer.toUnsignedString(le32);
            i32BeS = String.valueOf(be32);
            i32BeU = Integer.toUnsignedString(be32);
            f32Le = formatFloat(Float.intBitsToFloat(le32));
            f32Be = formatFloat(Float.intBitsToFloat(be32));
        }

        String i64LeS = "(need 8 bytes)", i64LeU = "(need 8 bytes)";
        String i64BeS = "(need 8 bytes)", i64BeU = "(need 8 bytes)";
        String f64Le = "(need 8 bytes)", f64Be = "(need 8 bytes)";
        if (n == 8) {
            long le64 = 0L;
            long be64 = 0L;
            for (int i = 0; i < 8; i++) {
                le64 |= ((long) (data[i] & 0xFF)) << (8 * i);
                be64 = (be64 << 8) | (data[i] & 0xFFL);
            }
            i64LeS = String.valueOf(le64);
            i64LeU = Long.toUnsignedString(le64);
            i64BeS = String.valueOf(be64);
            i64BeU = Long.toUnsignedString(be64);
            f64Le = formatDouble(Double.longBitsToDouble(le64));
            f64Be = formatDouble(Double.longBitsToDouble(be64));
        }

        String ascii = decodeAscii(data, n);
        String utf16Le = (n >= 2) ? sanitizeText(new String(data, 0, n - (n & 1), StandardCharsets.UTF_16LE)) : "(need 2+ bytes)";
        String utf16Be = (n >= 2) ? sanitizeText(new String(data, 0, n - (n & 1), StandardCharsets.UTF_16BE)) : "(need 2+ bytes)";
        String tbl = (activeTable != null) ? decodeTable(data, n, activeTable) : null;

        return new Report(n, hex.toString(), i8s, i8u,
                i16LeS, i16LeU, i16BeS, i16BeU,
                i32LeS, i32LeU, i32BeS, i32BeU,
                i64LeS, i64LeU, i64BeS, i64BeU,
                f32Le, f32Be, f64Le, f64Be,
                ascii, utf16Le, utf16Be, tbl);
    }

    public static String formatFullText(long offset, Report r) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "Offset:   0x%08X (%d)\n", offset, offset));
        sb.append("Bytes(").append(r.byteCount).append("): ").append(r.hexBytes).append("\n\n");

        sb.append("-- 8-bit --\n");
        sb.append("int8:     ").append(r.int8Signed).append("\n");
        sb.append("uint8:    ").append(r.int8Unsigned).append("\n\n");

        sb.append("-- Little Endian (LE) --\n");
        sb.append("int16:    ").append(r.int16LeSigned).append("  (u: ").append(r.int16LeUnsigned).append(")\n");
        sb.append("int32:    ").append(r.int32LeSigned).append("  (u: ").append(r.int32LeUnsigned).append(")\n");
        sb.append("int64:    ").append(r.int64LeSigned).append("\n");
        sb.append("uint64:   ").append(r.int64LeUnsigned).append("\n");
        sb.append("float:    ").append(r.float32Le).append("\n");
        sb.append("double:   ").append(r.float64Le).append("\n\n");

        sb.append("-- Big Endian (BE) --\n");
        sb.append("int16:    ").append(r.int16BeSigned).append("  (u: ").append(r.int16BeUnsigned).append(")\n");
        sb.append("int32:    ").append(r.int32BeSigned).append("  (u: ").append(r.int32BeUnsigned).append(")\n");
        sb.append("int64:    ").append(r.int64BeSigned).append("\n");
        sb.append("uint64:   ").append(r.int64BeUnsigned).append("\n");
        sb.append("float:    ").append(r.float32Be).append("\n");
        sb.append("double:   ").append(r.float64Be).append("\n\n");

        sb.append("-- Text --\n");
        sb.append("ASCII:    \"").append(r.asciiText).append("\"\n");
        sb.append("UTF-16LE: \"").append(r.utf16LeText).append("\"\n");
        sb.append("UTF-16BE: \"").append(r.utf16BeText).append("\"\n");
        if (r.tableText != null) {
            sb.append("Table:    \"").append(r.tableText).append("\"\n");
        }
        return sb.toString();
    }

    private static String decodeAscii(byte[] data, int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            int u = data[i] & 0xFF;
            sb.append((u >= 0x20 && u <= 0x7E) ? (char) u : '.');
        }
        return sb.toString();
    }

    private static String decodeTable(byte[] data, int n, CharTable table) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) sb.append(table.mapByte(data[i] & 0xFF));
        return sb.toString();
    }

    private static String sanitizeText(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            sb.append((c >= 0x20 && c != 0x7F && c != '\uFFFD') ? c : '.');
        }
        return sb.toString();
    }

    private static String formatFloat(float v) {
        if (Float.isNaN(v)) return "NaN";
        if (Float.isInfinite(v)) return v > 0 ? "+Infinity" : "-Infinity";
        return String.valueOf(v);
    }

    private static String formatDouble(double v) {
        if (Double.isNaN(v)) return "NaN";
        if (Double.isInfinite(v)) return v > 0 ? "+Infinity" : "-Infinity";
        return String.valueOf(v);
    }
}
