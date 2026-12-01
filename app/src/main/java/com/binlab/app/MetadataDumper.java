package com.binlab.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MetadataDumper {

    public static final class DumpSummary {
        public final int version;
        public final int typeCount;
        public final int methodCount;
        public final int fieldCount;
        public final File dumpFile;
        public final int totalLines;

        public DumpSummary(int version, int typeCount, int methodCount, int fieldCount, File dumpFile, int totalLines) {
            this.version = version;
            this.typeCount = typeCount;
            this.methodCount = methodCount;
            this.fieldCount = fieldCount;
            this.dumpFile = dumpFile;
            this.totalLines = totalLines;
        }
    }

    public interface Callback {
        void onProgress(String status);
        void onSuccess(DumpSummary summary);
        void onError(String message);
    }

    public interface ExportCallback {
        void onSuccess();
        void onError(String message);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled = false;

    public static DumpSummary dumpToFile(File metadataFile, File outTxtFile, Callback progressCallback) throws IOException {
        File parent = outTxtFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Cannot create dumps folder.");
        }

        try (PagedMetadataStream stream = new PagedMetadataStream(metadataFile);
             BufferedWriter writer = new BufferedWriter(
                     new OutputStreamWriter(new FileOutputStream(outTxtFile), StandardCharsets.UTF_8), 32768)) {

            MetadataHeader h = MetadataHeader.read(stream);
            MetadataLayout layout = MetadataLayout.detect(stream, h);

            writer.write("// BinLab IL2CPP Metadata Dump v1\n");
            writer.write("// libil2cpp.so RVAs skipped: CodeRegistration/MetadataRegistration lookup varies per Unity sub-version and stripped binary.\n");
            writer.write(String.format(
                    Locale.US,
                    "// Version: v%d | Types: %d | Methods: %d | Fields: %d\n\n",
                    h.version, layout.typeCount, layout.methodCount, layout.fieldCount
            ));
            int lines = 4;

            if (layout.hasTypeMemberRanges) {
                lines += dumpGrouped(stream, h, layout, writer, progressCallback);
            } else {
                lines += dumpFlat(stream, h, layout, writer, progressCallback);
            }
            writer.flush();
            return new DumpSummary(h.version, layout.typeCount, layout.methodCount, layout.fieldCount, outTxtFile, lines);
        }
    }

    private static int dumpGrouped(
            PagedMetadataStream s,
            MetadataHeader h,
            MetadataLayout l,
            BufferedWriter writer,
            Callback progressCallback
    ) throws IOException {
        int lines = 0;
        for (int i = 0; i < l.typeCount; i++) {
            if (i > 0 && i % 500 == 0 && progressCallback != null) {
                progressCallback.onProgress("Dumping types: " + i + " / " + l.typeCount);
            }
            long base = (long) h.typeDefinitionsOffset + (long) i * l.typeStride;
            String name = s.readCString(h.stringOffset, h.stringSize, s.readLeInt(base), 256);
            String ns = s.readCString(h.stringOffset, h.stringSize, s.readLeInt(base + 4), 256);
            String fullName = ns.isEmpty() ? name : (ns + "." + name);
            writer.write(String.format(Locale.US, "class %s  // meta:0x%X\n", fullName, base));
            lines++;

            int fieldStart = s.readLeInt(base + l.typeStride - 56);
            int methodStart = s.readLeInt(base + l.typeStride - 52);
            int methodCount = s.readLeUShort(base + l.typeStride - 24);
            int fieldCount = s.readLeUShort(base + l.typeStride - 20);

            for (int f = 0; f < fieldCount && fieldStart >= 0 && (fieldStart + f) < l.fieldCount; f++) {
                long fBase = (long) h.fieldsOffset + (long) (fieldStart + f) * l.fieldStride;
                String fName = s.readCString(h.stringOffset, h.stringSize, s.readLeInt(fBase), 256);
                writer.write(String.format(Locale.US, "  field %s  // meta:0x%X\n", fName, fBase));
                lines++;
            }
            for (int m = 0; m < methodCount && methodStart >= 0 && (methodStart + m) < l.methodCount; m++) {
                long mBase = (long) h.methodsOffset + (long) (methodStart + m) * l.methodStride;
                String mName = s.readCString(h.stringOffset, h.stringSize, s.readLeInt(mBase), 256);
                writer.write(String.format(Locale.US, "  method %s  // meta:0x%X\n", mName, mBase));
                lines++;
            }
        }
        return lines;
    }

    private static int dumpFlat(
            PagedMetadataStream s,
            MetadataHeader h,
            MetadataLayout l,
            BufferedWriter writer,
            Callback progressCallback
    ) throws IOException {
        int lines = 0;
        for (int i = 0; i < l.typeCount; i++) {
            if (i > 0 && i % 1000 == 0 && progressCallback != null) {
                progressCallback.onProgress("Dumping classes: " + i + " / " + l.typeCount);
            }
            long base = (long) h.typeDefinitionsOffset + (long) i * l.typeStride;
            String name = s.readCString(h.stringOffset, h.stringSize, s.readLeInt(base), 256);
            String ns = s.readCString(h.stringOffset, h.stringSize, s.readLeInt(base + 4), 256);
            writer.write(String.format(Locale.US, "class %s  // meta:0x%X\n",
                    (ns.isEmpty() ? name : ns + "." + name), base));
            lines++;
        }
        for (int i = 0; i < l.fieldCount; i++) {
            long base = (long) h.fieldsOffset + (long) i * l.fieldStride;
            String fName = s.readCString(h.stringOffset, h.stringSize, s.readLeInt(base), 256);
            writer.write(String.format(Locale.US, "field %s  // meta:0x%X\n", fName, base));
            lines++;
        }
        for (int i = 0; i < l.methodCount; i++) {
            long base = (long) h.methodsOffset + (long) i * l.methodStride;
            String mName = s.readCString(h.stringOffset, h.stringSize, s.readLeInt(base), 256);
            writer.write(String.format(Locale.US, "method %s  // meta:0x%X\n", mName, base));
            lines++;
        }
        return lines;
    }

    public void dumpAsync(Context context, final File metadataFile, final String displayName, final Callback callback) {
        final Context appContext = context.getApplicationContext();
        executor.execute(() -> {
            String safe = displayName.replaceAll("[^a-zA-Z0-9._-]", "_");
            if (safe.isEmpty()) safe = "global-metadata";
            File outFile = new File(new File(appContext.getFilesDir(), "dumps"), safe + "_dump.txt");
            try {
                DumpSummary summary = dumpToFile(metadataFile, outFile, new Callback() {
                    @Override public void onProgress(final String status) {
                        if (!cancelled) mainHandler.post(() -> callback.onProgress(status));
                    }
                    @Override public void onSuccess(DumpSummary s) {}
                    @Override public void onError(String m) {}
                });
                if (!cancelled) mainHandler.post(() -> callback.onSuccess(summary));
            } catch (final IOException e) {
                if (!cancelled) mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }

    public void exportDumpAsync(Context context, final File dumpFile, final Uri destUri, final ExportCallback callback) {
        final Context appContext = context.getApplicationContext();
        executor.execute(() -> {
            byte[] buf = new byte[65536];
            try (FileInputStream in = new FileInputStream(dumpFile);
                 OutputStream out = appContext.getContentResolver().openOutputStream(destUri)) {
                if (out == null) throw new IOException("Cannot open destination URI.");
                int read;
                while ((read = in.read(buf)) != -1) {
                    if (cancelled) return;
                    out.write(buf, 0, read);
                }
                out.flush();
                mainHandler.post(callback::onSuccess);
            } catch (final IOException e) {
                mainHandler.post(() -> callback.onError("Export failed: " + e.getMessage()));
            }
        });
    }

    public void shutdown() {
        cancelled = true;
        executor.shutdownNow();
    }
}
