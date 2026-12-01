package com.binlab.app;

import java.io.IOException;
import java.util.Locale;

public final class MetadataHeader {

    public static final int MAGIC = 0xFAB11BAF;
    private static final int MIN_HEADER_BYTES = 0xA8;

    public final int sanity;
    public final int version;
    public final int stringOffset;
    public final int stringSize;
    public final int methodsOffset;
    public final int methodsSize;
    public final int fieldsOffset;
    public final int fieldsSize;
    public final int typeDefinitionsOffset;
    public final int typeDefinitionsSize;

    private MetadataHeader(
            int sanity,
            int version,
            int stringOffset,
            int stringSize,
            int methodsOffset,
            int methodsSize,
            int fieldsOffset,
            int fieldsSize,
            int typeDefinitionsOffset,
            int typeDefinitionsSize
    ) {
        this.sanity = sanity;
        this.version = version;
        this.stringOffset = stringOffset;
        this.stringSize = stringSize;
        this.methodsOffset = methodsOffset;
        this.methodsSize = methodsSize;
        this.fieldsOffset = fieldsOffset;
        this.fieldsSize = fieldsSize;
        this.typeDefinitionsOffset = typeDefinitionsOffset;
        this.typeDefinitionsSize = typeDefinitionsSize;
    }

    public static MetadataHeader read(PagedMetadataStream stream) throws IOException {
        if (stream.length() < MIN_HEADER_BYTES) {
            throw new IOException("File too small to be a global-metadata.dat file.");
        }
        int sanity = stream.readLeInt(0x00);
        if (sanity != MAGIC) {
            throw new IOException(String.format(
                    Locale.US, "Invalid metadata magic: 0x%08X (expected 0xFAB11BAF).", sanity
            ));
        }
        int version = stream.readLeInt(0x04);
        if (version != 24 && version != 27 && version != 29) {
            throw new IOException(
                    "Unsupported IL2CPP metadata version: v" + version
                            + ". Supported versions in reader v1: 24, 27, 29."
            );
        }

        int stringOffset = stream.readLeInt(0x18);
        int stringSize = stream.readLeInt(0x1C);
        int methodsOffset = stream.readLeInt(0x30);
        int methodsSize = stream.readLeInt(0x34);
        int fieldsOffset = stream.readLeInt(0x60);
        int fieldsSize = stream.readLeInt(0x64);
        int typeDefinitionsOffset = stream.readLeInt(0xA0);
        int typeDefinitionsSize = stream.readLeInt(0xA4);

        validateSpan("strings", stringOffset, stringSize, stream.length());
        validateSpan("methods", methodsOffset, methodsSize, stream.length());
        validateSpan("fields", fieldsOffset, fieldsSize, stream.length());
        validateSpan("typeDefinitions", typeDefinitionsOffset, typeDefinitionsSize, stream.length());

        return new MetadataHeader(
                sanity, version,
                stringOffset, stringSize,
                methodsOffset, methodsSize,
                fieldsOffset, fieldsSize,
                typeDefinitionsOffset, typeDefinitionsSize
        );
    }

    private static void validateSpan(String name, int offset, int size, long fileLength) throws IOException {
        if (offset < 0 || size < 0 || (long) offset + size > fileLength) {
            throw new IOException("Corrupt metadata header: " + name + " table is out of bounds.");
        }
    }
}
