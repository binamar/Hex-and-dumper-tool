package com.binlab.app;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PagedMetadataStream implements Closeable {

    public static final int PAGE_SIZE = 4096;
    private static final int MAX_PAGES = 32;

    private final RandomAccessFile raf;
    private final long fileLength;
    private final LinkedHashMap<Long, byte[]> cache;

    public PagedMetadataStream(File file) throws IOException {
        this.raf = new RandomAccessFile(file, "r");
        this.fileLength = raf.length();
        this.cache = new LinkedHashMap<Long, byte[]>(MAX_PAGES + 1, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, byte[]> eldest) {
                return size() > MAX_PAGES;
            }
        };
    }

    public long length() {
        return fileLength;
    }

    public int readByte(long offset) throws IOException {
        if (offset < 0 || offset >= fileLength) {
            throw new IOException("Read out of bounds at " + offset);
        }
        long pageIndex = offset / PAGE_SIZE;
        int pageOffset = (int) (offset % PAGE_SIZE);
        byte[] page = getPage(pageIndex);
        if (pageOffset >= page.length) {
            throw new IOException("Unexpected EOF at " + offset);
        }
        return page[pageOffset] & 0xFF;
    }

    public int readLeInt(long offset) throws IOException {
        int b0 = readByte(offset);
        int b1 = readByte(offset + 1);
        int b2 = readByte(offset + 2);
        int b3 = readByte(offset + 3);
        return b0 | (b1 << 8) | (b2 << 16) | (b3 << 24);
    }

    public int readLeUShort(long offset) throws IOException {
        int b0 = readByte(offset);
        int b1 = readByte(offset + 1);
        return b0 | (b1 << 8);
    }

    public String readCString(int tableOffset, int tableSize, int stringIndex, int maxLen) throws IOException {
        if (stringIndex < 0 || stringIndex >= tableSize) {
            return "";
        }
        long pos = (long) tableOffset + stringIndex;
        int limit = Math.min(maxLen, tableSize - stringIndex);
        byte[] buf = new byte[Math.min(limit, 512)];
        int len = 0;
        for (int i = 0; i < limit; i++) {
            int b = readByte(pos + i);
            if (b == 0) {
                break;
            }
            if (len == buf.length) {
                byte[] grown = new byte[buf.length * 2];
                System.arraycopy(buf, 0, grown, 0, len);
                buf = grown;
            }
            buf[len++] = (byte) b;
        }
        return new String(buf, 0, len, StandardCharsets.UTF_8);
    }

    private byte[] getPage(long pageIndex) throws IOException {
        byte[] page = cache.get(pageIndex);
        if (page != null) {
            return page;
        }
        long pageStart = pageIndex * PAGE_SIZE;
        int toRead = (int) Math.min(PAGE_SIZE, fileLength - pageStart);
        byte[] buf = new byte[toRead];
        raf.seek(pageStart);
        raf.readFully(buf);
        cache.put(pageIndex, buf);
        return buf;
    }

    @Override
    public void close() throws IOException {
        cache.clear();
        raf.close();
    }
}
