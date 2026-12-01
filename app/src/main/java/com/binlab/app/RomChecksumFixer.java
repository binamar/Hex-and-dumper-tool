package com.binlab.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RomChecksumFixer {

    public enum SystemType { GBA, GB_GBC, UNSUPPORTED }

    public static final class ChecksumReport {
        public final SystemType system;
        public final String title;
        public final String details;
        public final boolean supported;
        public final Map<Long, Byte> checksumPatches;
        public final boolean allMatch;

        ChecksumReport(SystemType system, String title, String details, boolean supported,
                       Map<Long, Byte> checksumPatches, boolean allMatch) {
            this.system = system;
            this.title = title;
            this.details = details;
            this.supported = supported;
            this.checksumPatches = checksumPatches;
            this.allMatch = allMatch;
        }
    }

    public interface AnalyzeCallback {
        void onAnalyzed(ChecksumReport report);
        void onError(String message);
    }

    public interface WriteCallback {
        void onWritten(long bytesWritten);
        void onError(String message);
    }

    private static final int IO_CHUNK = 65536;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void analyzeAsync(final File file, final NavigableMap<Long, Byte> edits, final AnalyzeCallback cb) {
        executor.execute(() -> {
            try {
                final ChecksumReport rep = analyzeFile(file, edits);
                mainHandler.post(() -> cb.onAnalyzed(rep));
            } catch (IOException e) {
                mainHandler.post(() -> cb.onError("Checksum inspection failed: " + e.getMessage()));
            }
        });
    }

    public void writeFixedCopyAsync(
            final Context context, final File sourceFile, final Uri destUri,
            final NavigableMap<Long, Byte> mergedEdits, final WriteCallback cb
    ) {
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try (FileInputStream in = new FileInputStream(sourceFile);
                 OutputStream out = app.getContentResolver().openOutputStream(destUri)) {
                if (out == null) throw new IOException("Cannot open destination ROM file.");
                byte[] buf = new byte[IO_CHUNK];
                long offset = 0L;
                int n;
                while ((n = in.read(buf)) != -1) {
                    PatchSession.applyToBuffer(mergedEdits, offset, buf, n);
                    out.write(buf, 0, n);
                    offset += n;
                }
                out.flush();
                final long total = offset;
                mainHandler.post(() -> cb.onWritten(total));
            } catch (IOException e) {
                mainHandler.post(() -> cb.onError("Save fixed ROM failed: " + e.getMessage()));
            }
        });
    }

    public static ChecksumReport analyzeFile(File file, NavigableMap<Long, Byte> edits) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long len = raf.length();
            int headLen = (int) Math.min(len, 0x200L);
            byte[] head = new byte[headLen];
            raf.readFully(head);
            PatchSession.applyToBuffer(edits, 0L, head, headLen);

            if (headLen >= 0x150 && (head[0x0104] & 0xFF) == 0xCE && (head[0x0105] & 0xFF) == 0xED
                    && (head[0x0106] & 0xFF) == 0x66 && (head[0x0107] & 0xFF) == 0x66) {
                return analyzeGb(raf, len, head, edits);
            }
            if (headLen >= 0xC0 && (head[0xB2] & 0xFF) == 0x96) {
                return analyzeGba(head);
            }
            String extra = (headLen >= 4 && head[0] == 'N' && head[1] == 'E' && head[2] == 'S' && head[3] == 0x1A)
                    ? "Detected iNES (.nes): standard iNES headers have no checksum field."
                    : "Unrecognized header. Only Game Boy (0x014D + Global) and GBA (0xBD) are supported.";
            return new ChecksumReport(SystemType.UNSUPPORTED, "Unsupported", extra, false, new LinkedHashMap<>(), true);
        }
    }

    public static int computeGbaComplement(byte[] header) {
        int chk = 0;
        for (int i = 0xA0; i <= 0xBC; i++) chk = (chk - (header[i] & 0xFF)) & 0xFF;
        return (chk - 0x19) & 0xFF;
    }

    public static int computeGbHeaderChecksum(byte[] header) {
        int x = 0;
        for (int i = 0x0134; i <= 0x014C; i++) x = (x - (header[i] & 0xFF) - 1) & 0xFF;
        return x;
    }

    private static ChecksumReport analyzeGba(byte[] head) {
        String title = asciiTrim(head, 0xA0, 12);
        int cur = head[0xBD] & 0xFF;
        int fix = computeGbaComplement(head);
        boolean match = (cur == fix);
        Map<Long, Byte> patches = new LinkedHashMap<>();
        patches.put(0xBDL, (byte) fix);
        String msg = String.format(Locale.US,
                "System: Game Boy Advance (GBA)\nTitle: %s\nHeader Complement @ 0xBD:\n  Current: 0x%02X\n  Expected: 0x%02X (%s)",
                title, cur, fix, match ? "VALID" : "MISMATCH");
        return new ChecksumReport(SystemType.GBA, title, msg, true, patches, match);
    }

    private static ChecksumReport analyzeGb(RandomAccessFile raf, long fileSize, byte[] head, NavigableMap<Long, Byte> edits)
            throws IOException {
        String title = asciiTrim(head, 0x0134, 15);
        int curHdr = head[0x014D] & 0xFF;
        int fixHdr = computeGbHeaderChecksum(head);

        int curGlobal = ((head[0x014E] & 0xFF) << 8) | (head[0x014F] & 0xFF);
        int fixGlobal = computeGbGlobalChecksum(raf, fileSize, edits, fixHdr);

        boolean hdrMatch = (curHdr == fixHdr);
        boolean glbMatch = (curGlobal == fixGlobal);
        Map<Long, Byte> patches = new LinkedHashMap<>();
        patches.put(0x014DL, (byte) fixHdr);
        patches.put(0x014EL, (byte) ((fixGlobal >> 8) & 0xFF));
        patches.put(0x014FL, (byte) (fixGlobal & 0xFF));

        String msg = String.format(Locale.US,
                "System: Game Boy / GBC\nTitle: %s\nHeader Checksum @ 0x014D:\n  Current: 0x%02X  Expected: 0x%02X (%s)\n"
                        + "Global ROM Checksum @ 0x014E..0x014F:\n  Current: 0x%04X  Expected: 0x%04X (%s)",
                title, curHdr, fixHdr, hdrMatch ? "VALID" : "MISMATCH",
                curGlobal, fixGlobal, glbMatch ? "VALID" : "MISMATCH");
        return new ChecksumReport(SystemType.GB_GBC, title, msg, true, patches, hdrMatch && glbMatch);
    }

    private static int computeGbGlobalChecksum(RandomAccessFile raf, long fileSize, NavigableMap<Long, Byte> edits, int new014D)
            throws IOException {
        raf.seek(0L);
        byte[] buf = new byte[IO_CHUNK];
        long off = 0L;
        int sum = 0;
        while (off < fileSize) {
            int n = raf.read(buf);
            if (n <= 0) break;
            PatchSession.applyToBuffer(edits, off, buf, n);
            for (int i = 0; i < n; i++) {
                long pos = off + i;
                if (pos == 0x014EL || pos == 0x014FL) continue;
                int b = (pos == 0x014DL) ? (new014D & 0xFF) : (buf[i] & 0xFF);
                sum = (sum + b) & 0xFFFF;
            }
            off += n;
        }
        return sum;
    }

    private static String asciiTrim(byte[] b, int off, int len) {
        byte[] slice = new byte[len];
        for (int i = 0; i < len; i++) {
            int v = b[off + i] & 0xFF;
            slice[i] = (v >= 0x20 && v <= 0x7E) ? (byte) v : (byte) ' ';
        }
        return new String(slice, StandardCharsets.US_ASCII).trim();
    }

    public void shutdown() { executor.shutdownNow(); }
}
