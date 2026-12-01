package com.binlab.app;

import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Elf64Parser {

    public interface Callback {
        void onSuccess(Elf64Info info);
        void onError(String message);
    }

    private static final int ELF_HEADER_SIZE = 64;
    private static final int ELF64_PHDR_MIN_SIZE = 56;
    private static final int MAX_PHNUM = 4096;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static Elf64Info parse(File file) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long fileLen = raf.length();
            if (fileLen < ELF_HEADER_SIZE) {
                throw new IOException("File too small to be an ELF64 binary.");
            }
            byte[] ehdr = new byte[ELF_HEADER_SIZE];
            raf.readFully(ehdr);

            if (ehdr[0] != 0x7F || ehdr[1] != 'E' || ehdr[2] != 'L' || ehdr[3] != 'F') {
                throw new IOException("Not an ELF file (missing 0x7F 'ELF' magic).");
            }
            if ((ehdr[4] & 0xFF) != 2) {
                throw new IOException("Not an ELF64 binary (EI_CLASS=" + (ehdr[4] & 0xFF) + ").");
            }
            if ((ehdr[5] & 0xFF) != 1) {
                throw new IOException("Only little-endian ELF64 is supported.");
            }

            ByteBuffer bb = ByteBuffer.wrap(ehdr).order(ByteOrder.LITTLE_ENDIAN);
            int eType = bb.getShort(0x10) & 0xFFFF;
            int eMachine = bb.getShort(0x12) & 0xFFFF;
            long eEntry = bb.getLong(0x18);
            long ePhoff = bb.getLong(0x20);
            int ePhentsize = bb.getShort(0x36) & 0xFFFF;
            int ePhnum = bb.getShort(0x38) & 0xFFFF;

            if (ePhnum > MAX_PHNUM) {
                throw new IOException("Unreasonable program header count: " + ePhnum);
            }
            if (ePhnum > 0 && ePhentsize < ELF64_PHDR_MIN_SIZE) {
                throw new IOException("Invalid e_phentsize: " + ePhentsize);
            }
            long tableBytes = (long) ePhnum * ePhentsize;
            if (ePhoff < 0 || ePhoff + tableBytes > fileLen) {
                throw new IOException("Program header table extends beyond file size.");
            }

            List<Elf64ProgramHeader> headers = new ArrayList<>(ePhnum);
            if (ePhnum > 0) {
                byte[] phBytes = new byte[(int) tableBytes];
                raf.seek(ePhoff);
                raf.readFully(phBytes);
                ByteBuffer phBuf = ByteBuffer.wrap(phBytes).order(ByteOrder.LITTLE_ENDIAN);

                for (int i = 0; i < ePhnum; i++) {
                    int base = i * ePhentsize;
                    int pType = phBuf.getInt(base);
                    int pFlags = phBuf.getInt(base + 0x04);
                    long pOffset = phBuf.getLong(base + 0x08);
                    long pVaddr = phBuf.getLong(base + 0x10);
                    long pPaddr = phBuf.getLong(base + 0x18);
                    long pFilesz = phBuf.getLong(base + 0x20);
                    long pMemsz = phBuf.getLong(base + 0x28);
                    long pAlign = phBuf.getLong(base + 0x30);
                    headers.add(new Elf64ProgramHeader(
                            i, pType, pFlags, pOffset, pVaddr, pPaddr, pFilesz, pMemsz, pAlign
                    ));
                }
            }
            return new Elf64Info(eType, eMachine, eEntry, ePhoff, ePhnum, headers);
        }
    }

    public void parseAsync(final File file, final Callback callback) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final Elf64Info info = parse(file);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onSuccess(info);
                        }
                    });
                } catch (final IOException e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onError(e.getMessage());
                        }
                    });
                }
            }
        });
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
