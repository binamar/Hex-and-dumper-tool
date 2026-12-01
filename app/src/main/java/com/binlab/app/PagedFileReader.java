package com.binlab.app;

import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PagedFileReader {

    public static final int PAGE_SIZE = 4096;
    private static final int MAX_CACHED_PAGES = 32;

    private final File file;
    private final RandomAccessFile raf;
    private final long fileSize;
    private final LruCache<Long, byte[]> pageCache;
    private final Set<Long> pendingPages;
    private final ExecutorService executor;
    private final Handler mainHandler;
    private volatile boolean closed = false;

    public PagedFileReader(File file) throws IOException {
        this.file = file;
        this.raf = new RandomAccessFile(file, "r");
        this.fileSize = raf.length();
        this.pageCache = new LruCache<>(MAX_CACHED_PAGES);
        this.pendingPages = Collections.newSetFromMap(new ConcurrentHashMap<Long, Boolean>());
        this.executor = Executors.newSingleThreadExecutor();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public File getFile() {
        return file;
    }

    public long getFileSize() {
        return fileSize;
    }

    public byte[] getCachedPage(long pageIndex) {
        synchronized (pageCache) {
            return pageCache.get(pageIndex);
        }
    }

    public interface RangeCallback {
        void onRangeRead(byte[] data);
        void onError(String message);
    }

    public Byte getByteFromCache(long offset) {
        if (offset < 0 || offset >= fileSize) {
            return null;
        }
        long pageIndex = offset / PAGE_SIZE;
        int pageOffset = (int) (offset % PAGE_SIZE);
        byte[] page = getCachedPage(pageIndex);
        if (page == null || pageOffset >= page.length) {
            return null;
        }
        return page[pageOffset];
    }

    public void readRangeAsync(final long offset, final int length, final RangeCallback callback) {
        if (closed || offset < 0 || length <= 0 || offset + length > fileSize) {
            if (callback != null) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onError("Offset range is outside file bounds.");
                    }
                });
            }
            return;
        }
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final byte[] data = new byte[length];
                    synchronized (raf) {
                        if (closed) {
                            return;
                        }
                        raf.seek(offset);
                        raf.readFully(data);
                    }
                    if (!closed && callback != null) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                callback.onRangeRead(data);
                            }
                        });
                    }
                } catch (final IOException e) {
                    if (!closed && callback != null) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                callback.onError("Read failed: " + e.getMessage());
                            }
                        });
                    }
                }
            }
        });
    }

    public void loadPageAsync(final long pageIndex, final Runnable onLoaded) {
        if (closed || pageIndex < 0) {
            return;
        }
        final long pageStart = pageIndex * PAGE_SIZE;
        if (pageStart >= fileSize) {
            return;
        }
        if (!pendingPages.add(pageIndex)) {
            return;
        }

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (closed) {
                        return;
                    }
                    if (getCachedPage(pageIndex) != null) {
                        if (onLoaded != null) {
                            mainHandler.post(onLoaded);
                        }
                        return;
                    }
                    int toRead = (int) Math.min(PAGE_SIZE, fileSize - pageStart);
                    byte[] buffer = new byte[toRead];
                    int totalRead = 0;

                    synchronized (raf) {
                        if (closed) {
                            return;
                        }
                        raf.seek(pageStart);
                        while (totalRead < toRead) {
                            int n = raf.read(buffer, totalRead, toRead - totalRead);
                            if (n <= 0) {
                                break;
                            }
                            totalRead += n;
                        }
                    }

                    if (totalRead < toRead) {
                        buffer = Arrays.copyOf(buffer, totalRead);
                    }
                    synchronized (pageCache) {
                        pageCache.put(pageIndex, buffer);
                    }
                    if (!closed && onLoaded != null) {
                        mainHandler.post(onLoaded);
                    }
                } catch (IOException ignored) {
                } finally {
                    pendingPages.remove(pageIndex);
                }
            }
        });
    }

    public void close() {
        closed = true;
        executor.shutdownNow();
        synchronized (raf) {
            try {
                raf.close();
            } catch (IOException ignored) {
            }
        }
        synchronized (pageCache) {
            pageCache.evictAll();
        }
    }
}
