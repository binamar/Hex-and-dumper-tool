package com.binlab.app;

import java.io.IOException;

public final class MetadataLayout {

    private static final int[] TYPE_CANDIDATES = {88, 92, 96, 100, 104, 108};
    private static final int[] METHOD_CANDIDATES = {32, 36, 40, 44, 48, 52, 56};
    private static final int[] FIELD_CANDIDATES = {12, 16};

    public final int typeStride;
    public final int typeCount;
    public final int methodStride;
    public final int methodCount;
    public final int fieldStride;
    public final int fieldCount;
    public final boolean hasTypeMemberRanges;

    private MetadataLayout(
            int typeStride,
            int typeCount,
            int methodStride,
            int methodCount,
            int fieldStride,
            int fieldCount,
            boolean hasTypeMemberRanges
    ) {
        this.typeStride = typeStride;
        this.typeCount = typeCount;
        this.methodStride = methodStride;
        this.methodCount = methodCount;
        this.fieldStride = fieldStride;
        this.fieldCount = fieldCount;
        this.hasTypeMemberRanges = hasTypeMemberRanges;
    }

    public static MetadataLayout detect(PagedMetadataStream stream, MetadataHeader h) throws IOException {
        int typeStride = detectTypeStride(stream, h);
        int typeCount = h.typeDefinitionsSize / typeStride;

        int methodStride = detectMethodStride(stream, h, typeCount);
        int methodCount = h.methodsSize / methodStride;

        int fieldStride = detectFieldStride(stream, h);
        int fieldCount = h.fieldsSize / fieldStride;

        boolean hasRanges = checkTypeMemberRanges(stream, h, typeStride, typeCount, methodCount, fieldCount);
        return new MetadataLayout(typeStride, typeCount, methodStride, methodCount, fieldStride, fieldCount, hasRanges);
    }

    private static int detectTypeStride(PagedMetadataStream s, MetadataHeader h) throws IOException {
        if (h.typeDefinitionsSize == 0) {
            throw new IOException("No type definitions present in metadata.");
        }
        for (int stride : TYPE_CANDIDATES) {
            if (h.typeDefinitionsSize % stride != 0) {
                continue;
            }
            int count = h.typeDefinitionsSize / stride;
            int samples = Math.min(count, 16);
            boolean valid = true;
            for (int i = 0; i < samples; i++) {
                long base = (long) h.typeDefinitionsOffset + (long) i * stride;
                int nameIdx = s.readLeInt(base);
                int nsIdx = s.readLeInt(base + 4);
                int token = s.readLeInt(base + stride - 4);
                if (nameIdx < 0 || nameIdx >= h.stringSize || nsIdx < 0 || nsIdx >= h.stringSize) {
                    valid = false;
                    break;
                }
                if ((token >>> 24) != 0x02) {
                    valid = false;
                    break;
                }
            }
            if (valid) {
                return stride;
            }
        }
        throw new IOException("Unsupported v" + h.version + " TypeDefinition record layout.");
    }

    private static int detectMethodStride(PagedMetadataStream s, MetadataHeader h, int typeCount) throws IOException {
        if (h.methodsSize == 0) {
            return 36;
        }
        for (int stride : METHOD_CANDIDATES) {
            if (h.methodsSize % stride != 0) {
                continue;
            }
            int count = h.methodsSize / stride;
            int samples = Math.min(count, 20);
            boolean valid = true;
            for (int i = 0; i < samples; i++) {
                long base = (long) h.methodsOffset + (long) i * stride;
                int nameIdx = s.readLeInt(base);
                int declType = s.readLeInt(base + 4);
                int token = s.readLeInt(base + stride - 12);
                if (nameIdx < 0 || nameIdx >= h.stringSize || declType < 0 || declType >= typeCount) {
                    valid = false;
                    break;
                }
                if ((token >>> 24) != 0x06) {
                    valid = false;
                    break;
                }
            }
            if (valid) {
                return stride;
            }
        }
        throw new IOException("Unsupported v" + h.version + " MethodDefinition record layout.");
    }

    private static int detectFieldStride(PagedMetadataStream s, MetadataHeader h) throws IOException {
        if (h.fieldsSize == 0) {
            return 16;
        }
        for (int stride : FIELD_CANDIDATES) {
            if (h.fieldsSize % stride != 0) {
                continue;
            }
            int count = h.fieldsSize / stride;
            int samples = Math.min(count, 20);
            boolean valid = true;
            for (int i = 0; i < samples; i++) {
                long base = (long) h.fieldsOffset + (long) i * stride;
                int nameIdx = s.readLeInt(base);
                int token = s.readLeInt(base + stride - 4);
                if (nameIdx < 0 || nameIdx >= h.stringSize || (token >>> 24) != 0x04) {
                    valid = false;
                    break;
                }
            }
            if (valid) {
                return stride;
            }
        }
        throw new IOException("Unsupported v" + h.version + " FieldDefinition record layout.");
    }

    private static boolean checkTypeMemberRanges(
            PagedMetadataStream s,
            MetadataHeader h,
            int stride,
            int typeCount,
            int methodCount,
            int fieldCount
    ) throws IOException {
        if (stride < 56) {
            return false;
        }
        int samples = Math.min(typeCount, 32);
        for (int i = 0; i < samples; i++) {
            long base = (long) h.typeDefinitionsOffset + (long) i * stride;
            int fieldStart = s.readLeInt(base + stride - 56);
            int methodStart = s.readLeInt(base + stride - 52);
            int mCount = s.readLeUShort(base + stride - 24);
            int fCount = s.readLeUShort(base + stride - 20);
            if (fCount > 0 && (fieldStart < 0 || (long) fieldStart + fCount > fieldCount)) {
                return false;
            }
            if (mCount > 0 && (methodStart < 0 || (long) methodStart + mCount > methodCount)) {
                return false;
            }
        }
        return true;
    }
}
