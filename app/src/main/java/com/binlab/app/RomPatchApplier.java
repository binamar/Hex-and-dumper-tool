package com.binlab.app;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RomPatchApplier {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void applyBatchRanges(
            final Activity activity,
            final File sourceFile,
            final PatchSession patchSession,
            final Map<Long, byte[]> ranges,
            final String note,
            final HexExtrasCoordinator.Host host,
            final Runnable onDone
    ) {
        host.setBusy(true, "Applying ROM patches...");
        executor.execute(() -> {
            try (RandomAccessFile raf = new RandomAccessFile(sourceFile, "r")) {
                final List<long[]> offsets = new ArrayList<>();
                final List<byte[]> originals = new ArrayList<>();
                final List<byte[]> targets = new ArrayList<>();
                for (Map.Entry<Long, byte[]> e : ranges.entrySet()) {
                    long off = e.getKey();
                    byte[] dst = e.getValue();
                    if (off < 0 || off + dst.length > raf.length()) {
                        throw new IOException("Patch range out of bounds: 0x" + Long.toHexString(off));
                    }
                    byte[] orig = new byte[dst.length];
                    raf.seek(off);
                    raf.readFully(orig);
                    offsets.add(new long[]{off});
                    originals.add(orig);
                    targets.add(dst);
                }
                mainHandler.post(() -> {
                    if (host.isFinished()) return;
                    host.setBusy(false, "");
                    for (int i = 0; i < offsets.size(); i++) {
                        long off = offsets.get(i)[0];
                        byte[] orig = originals.get(i);
                        byte[] dst = targets.get(i);
                        byte[] prevVis = new byte[dst.length];
                        for (int k = 0; k < dst.length; k++) {
                            Byte ed = patchSession.getEditedByte(off + k);
                            prevVis[k] = (ed != null) ? ed : orig[k];
                            patchSession.setByte(off + k, orig[k], dst[k]);
                        }
                        host.onPatchApplied(off, prevVis, dst, note);
                    }
                    if (onDone != null) onDone.run();
                });
            } catch (IOException e) {
                mainHandler.post(() -> {
                    if (!host.isFinished()) {
                        host.setBusy(false, "");
                        ErrorScreen.show(activity, "Batch Patch Error", e.getMessage());
                    }
                });
            }
        });
    }

    public static Map<Long, byte[]> toRangeMap(Map<Long, Byte> singleBytes) {
        TreeMap<Long, byte[]> out = new TreeMap<>();
        TreeMap<Long, Byte> sorted = new TreeMap<>(singleBytes);
        long start = -1L, prev = -2L;
        List<Byte> cur = new ArrayList<>();
        for (Map.Entry<Long, Byte> e : sorted.entrySet()) {
            long off = e.getKey();
            if (start < 0 || off != prev + 1) {
                if (!cur.isEmpty()) out.put(start, toArr(cur));
                cur.clear();
                start = off;
            }
            cur.add(e.getValue());
            prev = off;
        }
        if (!cur.isEmpty()) out.put(start, toArr(cur));
        return out;
    }

    private static byte[] toArr(List<Byte> list) {
        byte[] b = new byte[list.size()];
        for (int i = 0; i < list.size(); i++) b[i] = list.get(i);
        return b;
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
