package com.binlab.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class IpsPatchEngine {

    private static final int IO_CHUNK = 65536;
    private static final long EOF_SENTINEL = 0x454F46L;
    private static final long MAX_IPS_OFFSET = 0xFFFFFFL;

    public static final class IpsRecord {
        public final long offset;
        public final int length;
        public final boolean rle;
        public final byte rleByte;
        public final byte[] data;
        public IpsRecord(long offset, byte[] data) {
            this.offset = offset; this.length = data.length; this.rle = false; this.rleByte = 0; this.data = data;
        }
        public IpsRecord(long offset, int rleCount, byte rleByte) {
            this.offset = offset; this.length = rleCount; this.rle = true; this.rleByte = rleByte; this.data = null;
        }
    }

    public static final class IpsSummary {
        public final List<IpsRecord> records;
        public final int rleCount;
        public final long totalPatchedBytes;
        public final long maxEndOffset;
        IpsSummary(List<IpsRecord> records, int rleCount, long totalPatchedBytes, long maxEndOffset) {
            this.records = Collections.unmodifiableList(records);
            this.rleCount = rleCount; this.totalPatchedBytes = totalPatchedBytes; this.maxEndOffset = maxEndOffset;
        }
    }

    public interface ExportCallback { void onExported(int recordCount, long totalBytes); void onError(String msg); }
    public interface ParseCallback { void onParsed(IpsSummary summary); void onError(String msg); }
    public interface ApplyCallback { void onApplied(long outputBytes); void onError(String msg); }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void exportIpsAsync(Context context, Uri destUri, File baseFile, NavigableMap<Long, Byte> edits, ExportCallback cb) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try (OutputStream raw = app.getContentResolver().openOutputStream(destUri)) {
                if (raw == null) throw new IOException("Cannot open destination .ips file.");
                BufferedOutputStream out = new BufferedOutputStream(raw);
                int[] counts = writeIpsFromEdits(baseFile, edits, out);
                out.flush();
                mainHandler.post(() -> cb.onExported(counts[0], counts[1]));
            } catch (IOException e) {
                mainHandler.post(() -> cb.onError("IPS export failed: " + e.getMessage()));
            }
        });
    }

    public void parseIpsAsync(Context context, Uri ipsUri, ParseCallback cb) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try (InputStream raw = app.getContentResolver().openInputStream(ipsUri)) {
                if (raw == null) throw new IOException("Cannot open .ips file.");
                final IpsSummary summary = parseIpsStream(new BufferedInputStream(raw));
                mainHandler.post(() -> cb.onParsed(summary));
            } catch (IOException e) {
                mainHandler.post(() -> cb.onError("IPS parse failed: " + e.getMessage()));
            }
        });
    }

    public void applyIpsToNewFileAsync(Context context, File sourceFile, Uri destUri, IpsSummary ips, ApplyCallback cb) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try (FileInputStream in = new FileInputStream(sourceFile);
                 OutputStream rawOut = app.getContentResolver().openOutputStream(destUri)) {
                if (rawOut == null) throw new IOException("Cannot open output file.");
                BufferedOutputStream out = new BufferedOutputStream(rawOut);
                long written = applyIpsStreaming(in, sourceFile.length(), ips, out);
                out.flush();
                mainHandler.post(() -> cb.onApplied(written));
            } catch (IOException e) {
                mainHandler.post(() -> cb.onError("Apply IPS failed: " + e.getMessage()));
            }
        });
    }

    public static int[] writeIpsFromEdits(File baseFile, NavigableMap<Long, Byte> edits, OutputStream out) throws IOException {
        if (edits == null || edits.isEmpty()) throw new IOException("No pending edits to export to IPS.");
        List<long[]> runs = groupContiguousRuns(edits);
        out.write("PATCH".getBytes(StandardCharsets.US_ASCII));
        int recCount = 0;
        int totalBytes = 0;
        byte[] oneByte = new byte[1];

        try (FileInputStream fis = new FileInputStream(baseFile)) {
            java.nio.channels.FileChannel ch = fis.getChannel();
            for (long[] run : runs) {
                long start = run[0];
                int len = (int) run[1];
                if (start + len - 1 > MAX_IPS_OFFSET) {
                    throw new IOException(String.format(Locale.US, "Offset 0x%X exceeds 16 MB IPS 24-bit limit.", start + len - 1));
                }
                int idx = 0;
                while (idx < len) {
                    long recOff = start + idx;
                    int chunkLen = Math.min(0xFFFF, len - idx);
                    boolean padBefore = (recOff == EOF_SENTINEL);
                    long writeOff = padBefore ? recOff - 1 : recOff;
                    if (padBefore && chunkLen == 0xFFFF) chunkLen = 0xFFFE;
                    int writeLen = padBefore ? chunkLen + 1 : chunkLen;

                    out.write((int) ((writeOff >> 16) & 0xFF));
                    out.write((int) ((writeOff >> 8) & 0xFF));
                    out.write((int) (writeOff & 0xFF));
                    out.write((writeLen >> 8) & 0xFF);
                    out.write(writeLen & 0xFF);

                    if (padBefore) {
                        Byte prevEd = edits.get(writeOff);
                        if (prevEd != null) oneByte[0] = prevEd;
                        else {
                            ch.position(writeOff);
                            java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(oneByte);
                            ch.read(bb);
                        }
                        out.write(oneByte[0] & 0xFF);
                    }
                    for (int k = 0; k < chunkLen; k++) {
                        Byte b = edits.get(recOff + k);
                        out.write((b != null ? b : 0) & 0xFF);
                    }
                    idx += chunkLen;
                    totalBytes += writeLen;
                    recCount++;
                }
            }
        }
        out.write("EOF".getBytes(StandardCharsets.US_ASCII));
        return new int[]{recCount, totalBytes};
    }

    public static IpsSummary parseIpsStream(InputStream in) throws IOException {
        byte[] hdr = readExactly(in, 5);
        if (!"PATCH".equals(new String(hdr, StandardCharsets.US_ASCII))) {
            throw new IOException("Invalid IPS header (expected PATCH).");
        }
        List<IpsRecord> recs = new ArrayList<>();
        int rleCount = 0;
        long totalPatched = 0L;
        long maxEnd = 0L;
        byte[] offBuf = new byte[3];
        byte[] lenBuf = new byte[2];

        while (true) {
            int n = readUpTo(in, offBuf, 3);
            if (n < 3) throw new IOException("Unexpected end of IPS file (missing EOF marker).");
            long offset = ((offBuf[0] & 0xFFL) << 16) | ((offBuf[1] & 0xFFL) << 8) | (offBuf[2] & 0xFFL);
            if (offset == EOF_SENTINEL) break;

            if (readUpTo(in, lenBuf, 2) < 2) throw new IOException("Truncated IPS record length.");
            int size = ((lenBuf[0] & 0xFF) << 8) | (lenBuf[1] & 0xFF);
            if (size > 0) {
                byte[] data = readExactly(in, size);
                recs.add(new IpsRecord(offset, data));
                totalPatched += size;
                maxEnd = Math.max(maxEnd, offset + size);
            } else {
                byte[] rleLenBuf = readExactly(in, 2);
                int rleLen = ((rleLenBuf[0] & 0xFF) << 8) | (rleLenBuf[1] & 0xFF);
                int val = in.read();
                if (val < 0) throw new IOException("Truncated IPS RLE record.");
                if (rleLen > 0) {
                    recs.add(new IpsRecord(offset, rleLen, (byte) val));
                    rleCount++;
                    totalPatched += rleLen;
                    maxEnd = Math.max(maxEnd, offset + rleLen);
                }
            }
        }
        return new IpsSummary(recs, rleCount, totalPatched, maxEnd);
    }

    public static long applyIpsStreaming(InputStream sourceIn, long sourceSize, IpsSummary ips, OutputStream out)
            throws IOException {
        long targetSize = Math.max(sourceSize, ips.maxEndOffset);
        byte[] buf = new byte[IO_CHUNK];
        long chunkOff = 0L;
        while (chunkOff < targetSize) {
            int chunkLen = (int) Math.min(IO_CHUNK, targetSize - chunkOff);
            for (int i = 0; i < chunkLen; i++) buf[i] = 0;
            if (chunkOff < sourceSize) {
                int toRead = (int) Math.min(chunkLen, sourceSize - chunkOff);
                int filled = 0;
                while (filled < toRead) {
                    int r = sourceIn.read(buf, filled, toRead - filled);
                    if (r <= 0) break;
                    filled += r;
                }
            }
            applyRecordsToChunk(ips.records, chunkOff, buf, chunkLen);
            out.write(buf, 0, chunkLen);
            chunkOff += chunkLen;
        }
        return targetSize;
    }

    private static void applyRecordsToChunk(List<IpsRecord> records, long chunkOff, byte[] buf, int chunkLen) {
        long chunkEnd = chunkOff + chunkLen;
        for (int i = 0; i < records.size(); i++) {
            IpsRecord rec = records.get(i);
            long recEnd = rec.offset + rec.length;
            if (recEnd <= chunkOff || rec.offset >= chunkEnd) continue;
            long lo = Math.max(chunkOff, rec.offset);
            long hi = Math.min(chunkEnd, recEnd);
            int bufStart = (int) (lo - chunkOff);
            int recStart = (int) (lo - rec.offset);
            int count = (int) (hi - lo);
            if (rec.rle) {
                for (int k = 0; k < count; k++) buf[bufStart + k] = rec.rleByte;
            } else {
                System.arraycopy(rec.data, recStart, buf, bufStart, count);
            }
        }
    }

    private static List<long[]> groupContiguousRuns(NavigableMap<Long, Byte> edits) {
        List<long[]> runs = new ArrayList<>();
        long start = -1L, prev = -2L;
        for (Map.Entry<Long, Byte> e : edits.entrySet()) {
            long off = e.getKey();
            if (start < 0) { start = off; prev = off; }
            else if (off == prev + 1) { prev = off; }
            else { runs.add(new long[]{start, prev - start + 1}); start = off; prev = off; }
        }
        if (start >= 0) runs.add(new long[]{start, prev - start + 1});
        return runs;
    }

    private static byte[] readExactly(InputStream in, int len) throws IOException {
        byte[] b = new byte[len];
        int got = readUpTo(in, b, len);
        if (got < len) throw new IOException("Unexpected end of IPS stream.");
        return b;
    }

    private static int readUpTo(InputStream in, byte[] dst, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int n = in.read(dst, off, len - off);
            if (n < 0) break;
            off += n;
        }
        return off;
    }

    public NavigableMap<Long, Byte> buildSessionEditsFromIps(IpsSummary ips, long maxFileSize) throws IOException {
        if (ips.maxEndOffset > maxFileSize) {
            throw new IOException("IPS expands file beyond current size; use Save NEW File instead.");
        }
        if (ips.totalPatchedBytes > 8L * 1024L * 1024L) {
            throw new IOException("IPS patches > 8 MB; use Save NEW File instead.");
        }
        TreeMap<Long, Byte> out = new TreeMap<>();
        for (IpsRecord rec : ips.records) {
            for (int i = 0; i < rec.length; i++) {
                out.put(rec.offset + i, rec.rle ? rec.rleByte : rec.data[i]);
            }
        }
        return out;
    }

    public void shutdown() { executor.shutdownNow(); }
}
