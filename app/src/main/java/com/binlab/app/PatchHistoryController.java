package com.binlab.app;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

public final class PatchHistoryController {

    public interface Host {
        void setBusy(boolean busy, String message);
        void onJumpToOffset(long offset, long matchStart, int matchLen);
        void onHistoryChanged();
        void onToast(String message);
        boolean isFinished();
    }

    private final PatchHistoryStore store = new PatchHistoryStore();
    private final PatchJsonTransfer jsonTransfer = new PatchJsonTransfer();
    private final List<PatchRecord> records = new ArrayList<>();
    private String currentFileName = "";
    private long currentFileSize = -1L;

    public void loadForFile(final Activity activity, final String fileName, final long fileSize, final Host host) {
        records.clear();
        currentFileName = fileName;
        currentFileSize = fileSize;
        store.loadAsync(activity, fileName, fileSize, new PatchHistoryStore.LoadCallback() {
            @Override public void onLoaded(List<PatchRecord> loaded) {
                if (host.isFinished() || !fileName.equals(currentFileName) || fileSize != currentFileSize) return;
                records.clear();
                records.addAll(loaded);
                host.onHistoryChanged();
            }
            @Override public void onError(String message) {
                if (!host.isFinished()) ErrorScreen.show(activity, "Patch History Error", message);
            }
        });
    }

    public void recordPatch(Activity activity, long offset, byte[] oldBytes, byte[] newBytes, String note, Host host) {
        if (currentFileSize < 0) return;
        records.add(new PatchRecord(null, offset, oldBytes, newBytes, System.currentTimeMillis(), note));
        persist(activity, host);
        host.onHistoryChanged();
    }

    public int getCount() { return records.size(); }
    public List<PatchRecord> snapshotRecords() { return new ArrayList<>(records); }

    public void openHistory(
            final Activity activity, final PagedFileReader reader, final PatchSession patchSession,
            final int exportJsonRequestCode, final int importJsonRequestCode, final Host host
    ) {
        if (reader == null) return;
        PatchHistoryDialog.show(activity, currentFileName, records, new PatchHistoryDialog.Listener() {
            @Override public void onJumpRequested(PatchRecord record) {
                host.onJumpToOffset(record.offset, record.offset, record.newBytes.length);
            }
            @Override public void onRevertSingleRequested(PatchRecord record, Runnable onListUpdated) {
                revertSingle(activity, reader, patchSession, record, onListUpdated, host);
            }
            @Override public void onRevertAllRequested(Runnable onListUpdated) {
                revertAll(activity, reader, patchSession, onListUpdated, host);
            }
            @Override public void onExportJsonRequested() {
                PatchJsonTransfer.launchExportPicker(activity, currentFileName, exportJsonRequestCode);
            }
            @Override public void onImportJsonRequested() {
                PatchJsonTransfer.launchImportPicker(activity, importJsonRequestCode);
            }
        });
    }

    public void exportJsonToUri(final Activity activity, Uri destUri, final Host host) {
        if (currentFileSize < 0 || records.isEmpty()) return;
        host.setBusy(true, "Exporting patches JSON...");
        jsonTransfer.exportAsync(activity, destUri, currentFileName, currentFileSize,
                snapshotRecords(), new PatchJsonTransfer.ExportCallback() {
                    @Override public void onExported(int patchCount) {
                        if (!host.isFinished()) { host.setBusy(false, ""); host.onToast("Exported " + patchCount + " patches to JSON."); }
                    }
                    @Override public void onError(String message) {
                        if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Export Patches Error", message); }
                    }
                });
    }

    public void importJsonFromUri(
            final Activity activity, final PagedFileReader reader, final PatchSession patchSession,
            Uri sourceUri, final Host host
    ) {
        if (reader == null) return;
        host.setBusy(true, "Verifying patches against file...");
        jsonTransfer.verifyImportAsync(activity, sourceUri, reader.getFile(),
                patchSession.snapshotEdits(), new PatchJsonTransfer.ImportCallback() {
                    @Override public void onVerified(PatchImportResult result) {
                        if (!host.isFinished()) { host.setBusy(false, ""); applyVerifiedImport(activity, patchSession, result, host); }
                    }
                    @Override public void onError(String message) {
                        if (!host.isFinished()) {
                            host.setBusy(false, "");
                            ErrorScreen.show(activity, "Import Patches Error", message, "Pick a valid BinLab .json patch file.");
                        }
                    }
                });
    }

    private void applyVerifiedImport(
            Activity activity,
            PatchSession patchSession,
            PatchImportResult result,
            Host host
    ) {
        long firstOffset = -1L;
        int firstLen = 0;
        for (PatchImportResult.VerifiedPatch vp : result.verifiedPatches) {
            PatchRecord p = vp.record;
            for (int i = 0; i < p.newBytes.length; i++) {
                patchSession.setByte(p.offset + i, vp.diskBaseBytes[i], p.newBytes[i]);
            }
            String note = p.note.isEmpty() ? "Imported JSON patch" : p.note;
            records.add(new PatchRecord(null, p.offset, p.oldBytes, p.newBytes, System.currentTimeMillis(), note));
            if (firstOffset < 0) {
                firstOffset = p.offset;
                firstLen = p.newBytes.length;
            }
        }
        if (!result.verifiedPatches.isEmpty()) {
            persist(activity, host);
            host.onHistoryChanged();
            host.onJumpToOffset(firstOffset, firstOffset, firstLen);
        }
        PatchImportSummaryDialog.show(activity, result);
    }

    private void revertSingle(
            final Activity activity,
            PagedFileReader reader,
            final PatchSession patchSession,
            final PatchRecord record,
            final Runnable onListUpdated,
            final Host host
    ) {
        if (record.offset < 0 || record.offset + record.oldBytes.length > reader.getFileSize()) {
            ErrorScreen.show(activity, "Revert Error", "Patch offset is outside the current file.");
            return;
        }
        reader.readRangeAsync(record.offset, record.oldBytes.length, new PagedFileReader.RangeCallback() {
            @Override
            public void onRangeRead(byte[] baseBytes) {
                if (host.isFinished()) return;
                for (int i = 0; i < record.oldBytes.length; i++) {
                    patchSession.setByteWithoutUndo(record.offset + i, baseBytes[i], record.oldBytes[i]);
                }
                removeById(record.id);
                persist(activity, host);
                onListUpdated.run();
                host.onHistoryChanged();
                host.onToast(String.format("Reverted patch at 0x%X", record.offset));
            }

            @Override
            public void onError(String message) {
                if (!host.isFinished()) {
                    ErrorScreen.show(activity, "Revert Error", message);
                }
            }
        });
    }

    private void revertAll(
            final Activity activity,
            final PagedFileReader reader,
            final PatchSession patchSession,
            final Runnable onListUpdated,
            final Host host
    ) {
        if (records.isEmpty()) return;
        final List<PatchRecord> toRevert = new ArrayList<>();
        for (int i = records.size() - 1; i >= 0; i--) {
            toRevert.add(records.get(i));
        }
        revertNextInChain(activity, reader, patchSession, toRevert, 0, onListUpdated, host);
    }

    private void revertNextInChain(
            final Activity activity,
            final PagedFileReader reader,
            final PatchSession patchSession,
            final List<PatchRecord> list,
            final int index,
            final Runnable onListUpdated,
            final Host host
    ) {
        if (host.isFinished()) return;
        if (index >= list.size()) {
            records.clear();
            persist(activity, host);
            onListUpdated.run();
            host.onHistoryChanged();
            host.onToast("All patches reverted.");
            return;
        }
        final PatchRecord rec = list.get(index);
        if (rec.offset < 0 || rec.offset + rec.oldBytes.length > reader.getFileSize()) {
            revertNextInChain(activity, reader, patchSession, list, index + 1, onListUpdated, host);
            return;
        }
        reader.readRangeAsync(rec.offset, rec.oldBytes.length, new PagedFileReader.RangeCallback() {
            @Override
            public void onRangeRead(byte[] baseBytes) {
                for (int i = 0; i < rec.oldBytes.length; i++) {
                    patchSession.setByteWithoutUndo(rec.offset + i, baseBytes[i], rec.oldBytes[i]);
                }
                revertNextInChain(activity, reader, patchSession, list, index + 1, onListUpdated, host);
            }

            @Override
            public void onError(String message) {
                if (!host.isFinished()) {
                    ErrorScreen.show(activity, "Revert All Error", message);
                }
            }
        });
    }

    private void removeById(String id) {
        for (int i = 0; i < records.size(); i++) {
            if (records.get(i).id.equals(id)) {
                records.remove(i);
                return;
            }
        }
    }

    private void persist(final Context context, final Host host) {
        store.saveAsync(context, currentFileName, currentFileSize, snapshotRecords(),
                new PatchHistoryStore.SaveCallback() {
                    @Override public void onSaved() {}
                    @Override public void onError(String message) {
                        if (!host.isFinished() && context instanceof Activity) {
                            ErrorScreen.show(context, "Save History Error", message);
                        }
                    }
                });
    }

    public void shutdown() {
        store.shutdown();
        jsonTransfer.shutdown();
    }
}
