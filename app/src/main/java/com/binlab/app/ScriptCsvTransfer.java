package com.binlab.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ScriptCsvTransfer {

    public static final class CsvRow {
        public final long offset;
        public final int maxLength;
        public final String original;
        public final String translation;

        public CsvRow(long offset, int maxLength, String original, String translation) {
            this.offset = offset;
            this.maxLength = maxLength;
            this.original = original;
            this.translation = translation;
        }
    }

    public static final class ImportSummary {
        public final int appliedRows;
        public final int skippedRows;
        public final List<String> reasons;
        public final NavigableMap<Long, Byte> patchMap;
        public final Map<Long, String> importedTranslations;

        public ImportSummary(int appliedRows, int skippedRows, List<String> reasons,
                             NavigableMap<Long, Byte> patchMap, Map<Long, String> importedTranslations) {
            this.appliedRows = appliedRows;
            this.skippedRows = skippedRows;
            this.reasons = reasons;
            this.patchMap = patchMap;
            this.importedTranslations = importedTranslations;
        }
    }

    public interface ExportCallback { void onExported(int rowCount); void onError(String message); }
    public interface ParseCallback { void onPrepared(ImportSummary summary); void onError(String message); }
    public interface WriteCallback { void onWritten(long totalBytes); void onError(String message); }

    private static final int IO_BUFFER = 65536;
    private static final int MAX_CSV_BYTES = 16 * 1024 * 1024;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static String toCsv(List<ScriptStringEntry> entries) {
        StringBuilder sb = new StringBuilder();
        sb.append("offset,max_length,original,translation\n");
        for (ScriptStringEntry e : entries) {
            sb.append(String.format(Locale.US, "0x%08X", e.offset)).append(',');
            sb.append(e.maxTotalBytes).append(',');
            sb.append(escapeCsv(e.originalText)).append(',');
            sb.append(escapeCsv(e.translation)).append('\n');
        }
        return sb.toString();
    }

    public static List<CsvRow> parseCsv(String csvText) throws IOException {
        List<List<String>> table = parseRfc4180(csvText);
        List<CsvRow> rows = new ArrayList<>();
        int start = (!table.isEmpty() && !table.get(0).isEmpty()
                && table.get(0).get(0).trim().equalsIgnoreCase("offset")) ? 1 : 0;
        for (int i = start; i < table.size(); i++) {
            List<String> cols = table.get(i);
            if (cols.isEmpty() || (cols.size() == 1 && cols.get(0).trim().isEmpty())) continue;
            if (cols.size() < 4) throw new IOException("CSV row " + (i + 1) + " has fewer than 4 columns.");
            String offStr = cols.get(0).trim();
            if (offStr.startsWith("0x") || offStr.startsWith("0X")) offStr = offStr.substring(2);
            try {
                long off = Long.parseLong(offStr, 16);
                int maxLen = Integer.parseInt(cols.get(1).trim());
                rows.add(new CsvRow(off, maxLen, cols.get(2), cols.get(3)));
            } catch (NumberFormatException e) {
                throw new IOException("Invalid offset or max_length at CSV row " + (i + 1));
            }
        }
        return rows;
    }

    public static ImportSummary preparePatchFromCsv(
            List<CsvRow> rows, long fileSize, CharTable table, List<ScriptTag> tags, int terminatorByte
    ) {
        int applied = 0, skipped = 0;
        List<String> reasons = new ArrayList<>();
        NavigableMap<Long, Byte> patches = new TreeMap<>();
        Map<Long, String> transMap = new LinkedHashMap<>();

        for (CsvRow r : rows) {
            if (r.translation == null || r.translation.isEmpty()) continue;
            if (r.offset < 0 || r.maxLength <= 0 || r.offset + r.maxLength > fileSize) {
                skipped++;
                reasons.add(String.format(Locale.US, "0x%08X: offset/length outside file bounds", r.offset));
                continue;
            }
            ScriptCodec.EncodeResult er = ScriptCodec.encode(r.translation, table, tags, terminatorByte, r.maxLength);
            if (!er.ok) {
                skipped++;
                reasons.add(String.format(Locale.US, "0x%08X: %s", r.offset, er.error));
                continue;
            }
            for (int i = 0; i < er.paddedBytes.length; i++) {
                patches.put(r.offset + i, er.paddedBytes[i]);
            }
            transMap.put(r.offset, r.translation);
            applied++;
        }
        return new ImportSummary(applied, skipped, reasons, patches, transMap);
    }

    public void exportCsvAsync(Context context, Uri destUri, final List<ScriptStringEntry> snapshot, final ExportCallback cb) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try (OutputStream out = app.getContentResolver().openOutputStream(destUri)) {
                if (out == null) throw new IOException("Cannot open destination CSV file.");
                out.write(toCsv(snapshot).getBytes(StandardCharsets.UTF_8));
                out.flush();
                mainHandler.post(() -> cb.onExported(snapshot.size()));
            } catch (IOException e) {
                mainHandler.post(() -> cb.onError("CSV export failed: " + e.getMessage()));
            }
        });
    }

    public void prepareCsvImportAsync(
            Context context, final Uri csvUri, final long fileSize, final CharTable table,
            final List<ScriptTag> tags, final int terminatorByte, final ParseCallback cb
    ) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try (InputStream in = app.getContentResolver().openInputStream(csvUri)) {
                if (in == null) throw new IOException("Cannot open CSV file.");
                byte[] raw = readStreamCapped(in);
                List<CsvRow> rows = parseCsv(new String(raw, StandardCharsets.UTF_8));
                final ImportSummary summary = preparePatchFromCsv(rows, fileSize, table, tags, terminatorByte);
                mainHandler.post(() -> cb.onPrepared(summary));
            } catch (IOException e) {
                mainHandler.post(() -> cb.onError("CSV import failed: " + e.getMessage()));
            }
        });
    }

    public void writePatchedCopyAsync(
            Context context, final File sourceFile, final Uri destUri,
            final NavigableMap<Long, Byte> mergedEdits, final WriteCallback cb
    ) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try (FileInputStream in = new FileInputStream(sourceFile);
                 OutputStream out = app.getContentResolver().openOutputStream(destUri)) {
                if (out == null) throw new IOException("Cannot open destination binary file.");
                byte[] buf = new byte[IO_BUFFER];
                long offset = 0L;
                int n;
                while ((n = in.read(buf)) != -1) {
                    PatchSession.applyToBuffer(mergedEdits, offset, buf, n);
                    out.write(buf, 0, n);
                    offset += n;
                }
                out.flush();
                final long written = offset;
                mainHandler.post(() -> cb.onWritten(written));
            } catch (IOException e) {
                mainHandler.post(() -> cb.onError("Write new file failed: " + e.getMessage()));
            }
        });
    }

    private static String escapeCsv(String v) {
        if (v == null) return "";
        if (v.indexOf(',') < 0 && v.indexOf('"') < 0 && v.indexOf('\n') < 0 && v.indexOf('\r') < 0) return v;
        return '"' + v.replace("\"", "\"\"") + '"';
    }

    private static List<List<String>> parseRfc4180(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') { field.append('"'); i++; }
                    else inQuotes = false;
                } else field.append(c);
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                row.add(field.toString()); field.setLength(0);
            } else if (c == '\r') {
                if (i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(field.toString()); field.setLength(0);
                rows.add(row); row = new ArrayList<>();
            } else if (c == '\n') {
                row.add(field.toString()); field.setLength(0);
                rows.add(row); row = new ArrayList<>();
            } else {
                field.append(c);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) { row.add(field.toString()); rows.add(row); }
        return rows;
    }

    private static byte[] readStreamCapped(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0, n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > MAX_CSV_BYTES) throw new IOException("CSV file exceeds 16 MB limit.");
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
