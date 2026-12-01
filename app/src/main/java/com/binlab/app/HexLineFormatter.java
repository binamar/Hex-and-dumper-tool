package com.binlab.app;

import java.util.Locale;

public final class HexLineFormatter {

    private static final char[] HEX_CHARS = "0123456789ABCDEF".toCharArray();

    private HexLineFormatter() {
    }

    public static int computeOffsetHexDigits(long fileSize) {
        if (fileSize <= 0xFFFFFFFFL) {
            return 8;
        }
        return Math.max(8, Long.toHexString(fileSize - 1).length());
    }

    public static String formatOffset(long offset, int hexDigits) {
        return String.format(Locale.US, "%0" + hexDigits + "X", offset);
    }

    public static int hexCharStart(int byteIndex, int offsetDigits) {
        return offsetDigits + 2 + byteIndex * 3 + (byteIndex >= 8 ? 1 : 0);
    }

    public static int asciiCharIndex(int byteIndex, int offsetDigits) {
        return offsetDigits + 2 + 51 + byteIndex;
    }

    public static int getByteIndexAtChar(int charIndex, int offsetDigits) {
        int hexStart = offsetDigits + 2;
        int asciiStart = hexStart + 51;
        if (charIndex >= asciiStart && charIndex < asciiStart + 16) {
            return charIndex - asciiStart;
        }
        if (charIndex >= hexStart && charIndex < hexStart + 49) {
            int rel = charIndex - hexStart;
            if (rel == 24) {
                return 7;
            }
            if (rel > 24) {
                rel -= 1;
            }
            int idx = rel / 3;
            if (idx >= 0 && idx < 16) {
                return idx;
            }
        }
        return -1;
    }

    public static String formatLine(
            long lineOffset,
            byte[] pageData,
            int pageOffset,
            int availableBytes,
            int offsetDigits
    ) {
        return formatLine(lineOffset, pageData, pageOffset, availableBytes, offsetDigits, null);
    }

    public static String formatLine(
            long lineOffset,
            byte[] pageData,
            int pageOffset,
            int availableBytes,
            int offsetDigits,
            CharTable activeTable
    ) {
        StringBuilder sb = new StringBuilder(offsetDigits + 70);
        sb.append(formatOffset(lineOffset, offsetDigits));
        sb.append("  ");

        for (int i = 0; i < 16; i++) {
            if (i == 8) {
                sb.append(' ');
            }
            if (i < availableBytes) {
                int b = pageData[pageOffset + i] & 0xFF;
                sb.append(HEX_CHARS[b >>> 4]);
                sb.append(HEX_CHARS[b & 0x0F]);
                sb.append(' ');
            } else {
                sb.append("   ");
            }
        }

        sb.append(" |");
        if (activeTable != null) {
            activeTable.appendRowText(pageData, pageOffset, availableBytes, sb);
            for (int i = availableBytes; i < 16; i++) {
                sb.append(' ');
            }
        } else {
            for (int i = 0; i < 16; i++) {
                if (i < availableBytes) {
                    int b = pageData[pageOffset + i] & 0xFF;
                    sb.append((b >= 0x20 && b <= 0x7E) ? (char) b : '.');
                } else {
                    sb.append(' ');
                }
            }
        }
        sb.append('|');
        return sb.toString();
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB (%,d B)", bytes / 1024.0, bytes);
        }
        if (bytes < 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.2f MB (%,d B)", bytes / (1024.0 * 1024.0), bytes);
        }
        return String.format(Locale.US, "%.2f GB (%,d B)", bytes / (1024.0 * 1024.0 * 1024.0), bytes);
    }

    public static String formatBytesHex(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "";
        StringBuilder sb = new StringBuilder(bytes.length * 3);
        for (int i = 0; i < bytes.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format(java.util.Locale.US, "%02X", bytes[i] & 0xFF));
        }
        return sb.toString();
    }
}
