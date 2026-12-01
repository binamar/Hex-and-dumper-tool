package com.binlab.app;

import android.app.Activity;

import java.util.NavigableMap;

public final class ValueInspectorController {

    public void open(
            final Activity activity,
            final PagedFileReader reader,
            final PatchSession patchSession,
            final long offset,
            final int initialBytes,
            final CharTable activeTable,
            final HexExtrasCoordinator.Host host
    ) {
        if (reader == null || reader.getFileSize() <= 0) return;
        final long safeOffset = Math.max(0L, Math.min(offset, reader.getFileSize() - 1L));
        int fetchLen = (int) Math.min(8L, reader.getFileSize() - safeOffset);
        final NavigableMap<Long, Byte> edits = patchSession.snapshotEdits();

        reader.readRangeAsync(safeOffset, fetchLen, new PagedFileReader.RangeCallback() {
            @Override
            public void onRangeRead(byte[] data) {
                if (host.isFinished()) return;
                PatchSession.applyToBuffer(edits, safeOffset, data, data.length);
                final ValueInspectorDialog.Handle[] handleRef = new ValueInspectorDialog.Handle[1];
                handleRef[0] = ValueInspectorDialog.show(
                        activity,
                        reader.getFileSize(),
                        safeOffset,
                        data,
                        initialBytes,
                        activeTable,
                        (newOffset, selectedBytes) -> loadOffsetIntoHandle(
                                activity, reader, patchSession, newOffset, selectedBytes, handleRef[0], host)
                );
            }

            @Override
            public void onError(String message) {
                if (!host.isFinished()) {
                    ErrorScreen.show(activity, "Value Inspector Error", message);
                }
            }
        });
    }

    private void loadOffsetIntoHandle(
            final Activity activity,
            final PagedFileReader reader,
            final PatchSession patchSession,
            final long offset,
            final int selectedBytes,
            final ValueInspectorDialog.Handle handle,
            final HexExtrasCoordinator.Host host
    ) {
        if (handle == null || offset < 0 || offset >= reader.getFileSize()) return;
        int fetchLen = (int) Math.min(8L, reader.getFileSize() - offset);
        final NavigableMap<Long, Byte> edits = patchSession.snapshotEdits();

        reader.readRangeAsync(offset, fetchLen, new PagedFileReader.RangeCallback() {
            @Override
            public void onRangeRead(byte[] data) {
                if (host.isFinished()) return;
                PatchSession.applyToBuffer(edits, offset, data, data.length);
                handle.updateData(offset, data, selectedBytes);
            }

            @Override
            public void onError(String message) {
                if (!host.isFinished()) {
                    ErrorScreen.show(activity, "Value Inspector Error", message);
                }
            }
        });
    }
}
