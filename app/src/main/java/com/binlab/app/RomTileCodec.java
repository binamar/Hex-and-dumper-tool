package com.binlab.app;

public final class RomTileCodec {

    public enum Format {
        BPP1_LINEAR("1bpp Linear (8B)", 8, 2),
        BPP2_GB("2bpp GB/SNES (16B)", 16, 4),
        BPP2_NES("2bpp NES (16B)", 16, 4),
        BPP4_GBA("4bpp GBA (32B)", 32, 16),
        BPP8_GBA("8bpp GBA (64B)", 64, 256);

        public final String label;
        public final int bytesPerTile;
        public final int colorCount;

        Format(String label, int bytesPerTile, int colorCount) {
            this.label = label;
            this.bytesPerTile = bytesPerTile;
            this.colorCount = colorCount;
        }
    }

    public static final int[] PAL_GRAYSCALE = buildGray16();
    public static final int[] PAL_DMG_GREEN = new int[]{
            0xFFE0F8D0, 0xFF88C070, 0xFF346856, 0xFF081820,
            0xFFE0F8D0, 0xFF88C070, 0xFF346856, 0xFF081820,
            0xFFE0F8D0, 0xFF88C070, 0xFF346856, 0xFF081820,
            0xFFE0F8D0, 0xFF88C070, 0xFF346856, 0xFF081820
    };
    public static final int[] PAL_HEAT16 = new int[]{
            0xFF0D1117, 0xFF1F2A44, 0xFF284B63, 0xFF3C6E71,
            0xFF4EA8DE, 0xFF56CFE1, 0xFF64DFDF, 0xFF80FFDB,
            0xFF90BE6D, 0xFFF9C74F, 0xFFF8961E, 0xFFF3722C,
            0xFFF94144, 0xFFC9184A, 0xFFE6EDF3, 0xFFFFFFFF
    };

    private RomTileCodec() {
    }

    private static int[] buildGray16() {
        int[] pal = new int[16];
        for (int i = 0; i < 16; i++) {
            int c = (i * 255) / 15;
            pal[i] = 0xFF000000 | (c << 16) | (c << 8) | c;
        }
        return pal;
    }

    public static int resolveColor(Format fmt, int colorIdx, int[] palette16) {
        if (fmt == Format.BPP8_GBA) {
            int g = colorIdx & 0xFF;
            return 0xFF000000 | (g << 16) | (g << 8) | g;
        }
        if (fmt == Format.BPP1_LINEAR) {
            int pIdx = ((colorIdx & 1) == 0) ? 0 : palette16.length - 1;
            return palette16[pIdx];
        }
        if (fmt == Format.BPP2_GB || fmt == Format.BPP2_NES) {
            int mapped = (colorIdx & 3);
            if (palette16 == PAL_GRAYSCALE || palette16 == PAL_HEAT16) {
                mapped = (mapped * (palette16.length - 1)) / 3;
            }
            return palette16[mapped % palette16.length];
        }
        return palette16[(colorIdx & 0x0F) % palette16.length];
    }

    public static int[] decodeTile(byte[] data, int offset, Format fmt) {
        int[] pixels = new int[64];
        if (data == null || offset < 0 || offset + fmt.bytesPerTile > data.length) {
            return pixels;
        }
        switch (fmt) {
            case BPP1_LINEAR:
                for (int y = 0; y < 8; y++) {
                    int b = data[offset + y] & 0xFF;
                    for (int x = 0; x < 8; x++) {
                        pixels[y * 8 + x] = (b >> (7 - x)) & 1;
                    }
                }
                break;
            case BPP2_GB:
                for (int y = 0; y < 8; y++) {
                    int lo = data[offset + y * 2] & 0xFF;
                    int hi = data[offset + y * 2 + 1] & 0xFF;
                    for (int x = 0; x < 8; x++) {
                        int shift = 7 - x;
                        pixels[y * 8 + x] = (((hi >> shift) & 1) << 1) | ((lo >> shift) & 1);
                    }
                }
                break;
            case BPP2_NES:
                for (int y = 0; y < 8; y++) {
                    int lo = data[offset + y] & 0xFF;
                    int hi = data[offset + 8 + y] & 0xFF;
                    for (int x = 0; x < 8; x++) {
                        int shift = 7 - x;
                        pixels[y * 8 + x] = (((hi >> shift) & 1) << 1) | ((lo >> shift) & 1);
                    }
                }
                break;
            case BPP4_GBA:
                for (int y = 0; y < 8; y++) {
                    for (int bx = 0; bx < 4; bx++) {
                        int b = data[offset + y * 4 + bx] & 0xFF;
                        pixels[y * 8 + bx * 2] = b & 0x0F;
                        pixels[y * 8 + bx * 2 + 1] = (b >> 4) & 0x0F;
                    }
                }
                break;
            case BPP8_GBA:
                for (int i = 0; i < 64; i++) {
                    pixels[i] = data[offset + i] & 0xFF;
                }
                break;
        }
        return pixels;
    }

    public static byte[] encodeTile(int[] pixels, Format fmt) {
        byte[] out = new byte[fmt.bytesPerTile];
        if (pixels == null || pixels.length < 64) return out;
        switch (fmt) {
            case BPP1_LINEAR:
                for (int y = 0; y < 8; y++) {
                    int b = 0;
                    for (int x = 0; x < 8; x++) {
                        if ((pixels[y * 8 + x] & 1) != 0) b |= (1 << (7 - x));
                    }
                    out[y] = (byte) b;
                }
                break;
            case BPP2_GB:
                for (int y = 0; y < 8; y++) {
                    int lo = 0, hi = 0;
                    for (int x = 0; x < 8; x++) {
                        int v = pixels[y * 8 + x] & 3;
                        int bit = 1 << (7 - x);
                        if ((v & 1) != 0) lo |= bit;
                        if ((v & 2) != 0) hi |= bit;
                    }
                    out[y * 2] = (byte) lo;
                    out[y * 2 + 1] = (byte) hi;
                }
                break;
            case BPP2_NES:
                for (int y = 0; y < 8; y++) {
                    int lo = 0, hi = 0;
                    for (int x = 0; x < 8; x++) {
                        int v = pixels[y * 8 + x] & 3;
                        int bit = 1 << (7 - x);
                        if ((v & 1) != 0) lo |= bit;
                        if ((v & 2) != 0) hi |= bit;
                    }
                    out[y] = (byte) lo;
                    out[8 + y] = (byte) hi;
                }
                break;
            case BPP4_GBA:
                for (int y = 0; y < 8; y++) {
                    for (int bx = 0; bx < 4; bx++) {
                        int left = pixels[y * 8 + bx * 2] & 0x0F;
                        int right = pixels[y * 8 + bx * 2 + 1] & 0x0F;
                        out[y * 4 + bx] = (byte) ((right << 4) | left);
                    }
                }
                break;
            case BPP8_GBA:
                for (int i = 0; i < 64; i++) {
                    out[i] = (byte) (pixels[i] & 0xFF);
                }
                break;
        }
        return out;
    }
}
