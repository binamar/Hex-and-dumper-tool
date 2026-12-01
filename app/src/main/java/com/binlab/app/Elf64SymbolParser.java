package com.binlab.app;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Elf64SymbolParser {

    public interface Callback {
        void onSuccess(List<Elf64Symbol> symbols);
        void onError(String message);
    }

    private static final int SHT_SYMTAB = 2;
    private static final int SHT_STRTAB = 3;
    private static final int SHT_DYNSYM = 11;
    private static final int STT_FUNC = 2;
    private static final int MAX_SHNUM = 4096;
    private static final int MAX_TABLE_BYTES = 16 * 1024 * 1024;
    private static final int MAX_SYMBOLS = 100_000;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static List<Elf64Symbol> parseFunctions(File file, Elf64Info elfInfo) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long fileLen = raf.length();
            if (fileLen < 64) {
                throw new IOException("File too small to read ELF64 section headers.");
            }
            byte[] ehdr = new byte[64];
            raf.readFully(ehdr);
            ByteBuffer eb = ByteBuffer.wrap(ehdr).order(ByteOrder.LITTLE_ENDIAN);

            long eShoff = eb.getLong(0x28);
            int eShentsize = eb.getShort(0x3A) & 0xFFFF;
            int eShnum = eb.getShort(0x3C) & 0xFFFF;
            if (eShoff == 0 || eShnum == 0) {
                return Collections.emptyList();
            }
            if (eShnum > MAX_SHNUM || eShentsize < 64) {
                throw new IOException("Invalid ELF64 section header table.");
            }
            long tableBytes = (long) eShnum * eShentsize;
            if (eShoff < 0 || eShoff + tableBytes > fileLen || tableBytes > MAX_TABLE_BYTES) {
                throw new IOException("ELF64 section table out of bounds.");
            }

            byte[] shBytes = new byte[(int) tableBytes];
            raf.seek(eShoff);
            raf.readFully(shBytes);
            ByteBuffer shBuf = ByteBuffer.wrap(shBytes).order(ByteOrder.LITTLE_ENDIAN);

            List<Elf64Symbol> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < eShnum; i++) {
                int base = i * eShentsize;
                int shType = shBuf.getInt(base + 0x04);
                if (shType != SHT_SYMTAB && shType != SHT_DYNSYM) {
                    continue;
                }
                long symOff = shBuf.getLong(base + 0x18);
                long symSize = shBuf.getLong(base + 0x20);
                int shLink = shBuf.getInt(base + 0x28);
                long symEntSize = shBuf.getLong(base + 0x38);
                if (symEntSize < 24 || symSize <= 0 || shLink < 0 || shLink >= eShnum) {
                    continue;
                }
                if (symOff < 0 || symOff + symSize > fileLen || symSize > MAX_TABLE_BYTES) {
                    continue;
                }

                int linkBase = shLink * eShentsize;
                if (shBuf.getInt(linkBase + 0x04) != SHT_STRTAB) {
                    continue;
                }
                long strOff = shBuf.getLong(linkBase + 0x18);
                long strSize = shBuf.getLong(linkBase + 0x20);
                if (strOff < 0 || strSize <= 0 || strOff + strSize > fileLen || strSize > MAX_TABLE_BYTES) {
                    continue;
                }

                byte[] symRaw = new byte[(int) symSize];
                raf.seek(symOff);
                raf.readFully(symRaw);
                byte[] strRaw = new byte[(int) strSize];
                raf.seek(strOff);
                raf.readFully(strRaw);

                String secLabel = (shType == SHT_SYMTAB) ? ".symtab" : ".dynsym";
                readSymSection(symRaw, (int) symEntSize, strRaw, elfInfo, secLabel, out, seen);
                if (out.size() >= MAX_SYMBOLS) {
                    break;
                }
            }

            Collections.sort(out, Comparator.comparingLong(s -> s.fileOffset));
            return out;
        }
    }

    private static void readSymSection(
            byte[] symRaw,
            int entSize,
            byte[] strRaw,
            Elf64Info elfInfo,
            String secLabel,
            List<Elf64Symbol> out,
            Set<String> seen
    ) {
        ByteBuffer sb = ByteBuffer.wrap(symRaw).order(ByteOrder.LITTLE_ENDIAN);
        int count = symRaw.length / entSize;
        for (int i = 0; i < count && out.size() < MAX_SYMBOLS; i++) {
            int pos = i * entSize;
            int stName = sb.getInt(pos);
            int stInfo = sb.get(pos + 0x04) & 0xFF;
            int stShndx = sb.getShort(pos + 0x06) & 0xFFFF;
            long stValue = sb.getLong(pos + 0x08);
            long stSize = sb.getLong(pos + 0x10);

            if ((stInfo & 0x0F) != STT_FUNC || stShndx == 0 || stValue == 0L) {
                continue;
            }
            Elf64Info.ConversionResult conv = elfInfo.vaToFileOffset(stValue);
            if (!conv.success) {
                continue;
            }
            String name = readStr(strRaw, stName);
            if (name.isEmpty()) {
                continue;
            }
            String key = conv.fileOffset + ":" + name;
            if (seen.add(key)) {
                out.add(new Elf64Symbol(name, stValue, conv.fileOffset, stSize, secLabel));
            }
        }
    }

    private static String readStr(byte[] strRaw, int offset) {
        if (offset <= 0 || offset >= strRaw.length) {
            return "";
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream(64);
        int limit = Math.min(strRaw.length, offset + 512);
        for (int i = offset; i < limit; i++) {
            byte b = strRaw[i];
            if (b == 0) {
                break;
            }
            baos.write(b);
        }
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    public void parseAsync(final File file, final Elf64Info elfInfo, final Callback callback) {
        executor.execute(() -> {
            try {
                final List<Elf64Symbol> symbols = parseFunctions(file, elfInfo);
                mainHandler.post(() -> callback.onSuccess(symbols));
            } catch (final IOException e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
