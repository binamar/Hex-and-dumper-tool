package com.binlab.app;

import java.util.Locale;

public final class Arm64Templates {

    private static final int INSN_NOP = 0xD503201F;
    private static final int INSN_RET = 0xD65F03C0;
    private static final int INSN_MOVZ_W0_BASE = 0x52800000;
    private static final int INSN_MOVN_W0_BASE = 0x12800000;
    private static final int INSN_MOVK_W0_LSL16_BASE = 0x72A00000;

    private Arm64Templates() {
    }

    public static byte[] returnTrue() {
        return returnInt(1);
    }

    public static byte[] returnFalse() {
        return returnInt(0);
    }

    public static byte[] nop() {
        byte[] out = new byte[4];
        putLe32(out, 0, INSN_NOP);
        return out;
    }

    public static byte[] returnInt(int value) {
        if (value >= 0 && value <= 0xFFFF) {
            byte[] out = new byte[8];
            putLe32(out, 0, INSN_MOVZ_W0_BASE | (value << 5));
            putLe32(out, 4, INSN_RET);
            return out;
        }
        if (value < 0 && value >= -65536) {
            int inv = (~value) & 0xFFFF;
            byte[] out = new byte[8];
            putLe32(out, 0, INSN_MOVN_W0_BASE | (inv << 5));
            putLe32(out, 4, INSN_RET);
            return out;
        }
        int lo = value & 0xFFFF;
        int hi = (value >>> 16) & 0xFFFF;
        byte[] out = new byte[12];
        putLe32(out, 0, INSN_MOVZ_W0_BASE | (lo << 5));
        putLe32(out, 4, INSN_MOVK_W0_LSL16_BASE | (hi << 5));
        putLe32(out, 8, INSN_RET);
        return out;
    }

    public static String describeReturnInt(int value) {
        if (value >= 0 && value <= 0xFFFF) {
            return String.format(Locale.US, "MOV W0, #%d; RET", value);
        }
        if (value < 0 && value >= -65536) {
            return String.format(Locale.US, "MOV W0, #%d; RET", value);
        }
        return String.format(Locale.US, "MOVZ/MOVK W0, #0x%08X; RET", value);
    }

    public static String toHexString(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 3);
        for (int i = 0; i < bytes.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(String.format(Locale.US, "%02X", bytes[i] & 0xFF));
        }
        return sb.toString();
    }

    private static void putLe32(byte[] out, int index, int insn) {
        out[index] = (byte) (insn & 0xFF);
        out[index + 1] = (byte) ((insn >>> 8) & 0xFF);
        out[index + 2] = (byte) ((insn >>> 16) & 0xFF);
        out[index + 3] = (byte) ((insn >>> 24) & 0xFF);
    }
}
