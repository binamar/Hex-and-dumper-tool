package com.binlab.app;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

public final class FileDiffController {

    public interface Host {
        void setBusy(boolean busy, String message);
        void updateBusyMessage(String message);
        void onJumpToOffset(long offset, long matchStart, int matchLen);
        void onToast(String message);
        boolean isFinished();
    }

    private static final int REQUEST_PICK_ORIG = 1007;
    private static final int REQUEST_PICK_PATCHED = 1008;
    private static final int REQUEST_SAVE_DIFF_JSON = 1009;

    private final FileDiffEngine engine = new FileDiffEngine();
    private final DiffPatchExporter exporter = new DiffPatchExporter();
    private FileDiffEngine.StreamSource origSource;
    private FileDiffEngine.StreamSource patchedSource;
    private FileDiffResult lastResult;
    private FileDiffSetupDialog.Handle setupHandle;

    public void clearFileBackedSources() {
        if (origSource != null && origSource.isFileBacked()) { origSource = null; lastResult = null; }
        if (patchedSource != null && patchedSource.isFileBacked()) { patchedSource = null; lastResult = null; }
    }

    public void openDiff(
            final Activity activity,
            final PagedFileReader openReader,
            final String openName,
            final Host host
    ) {
        if (lastResult != null && origSource != null && patchedSource != null) {
            showResultsDialog(activity, openReader, openName, host);
            return;
        }
        showSetupDialog(activity, openReader, openName, host);
    }

    private void showSetupDialog(
            final Activity activity,
            final PagedFileReader openReader,
            final String openName,
            final Host host
    ) {
        setupHandle = FileDiffSetupDialog.show(
                activity, openReader != null, origSource, patchedSource,
                new FileDiffSetupDialog.Listener() {
                    @Override public void onPickOriginal() { launchOpenDoc(activity, REQUEST_PICK_ORIG); }
                    @Override public void onUseOpenOriginal() {
                        if (openReader != null) {
                            origSource = FileDiffEngine.fromFile(openReader.getFile(), openName);
                            refreshSetupHandle();
                        }
                    }
                    @Override public void onPickPatched() { launchOpenDoc(activity, REQUEST_PICK_PATCHED); }
                    @Override public void onUseOpenPatched() {
                        if (openReader != null) {
                            patchedSource = FileDiffEngine.fromFile(openReader.getFile(), openName);
                            refreshSetupHandle();
                        }
                    }
                    @Override public void onCompare() { runDiff(activity, openReader, openName, host); }
                }
        );
    }

    public boolean handleActivityResult(
            final Activity activity,
            int requestCode,
            Intent data,
            final Host host
    ) {
        if (requestCode == REQUEST_PICK_ORIG) {
            origSource = readUriSource(activity, data.getData(), "original.bin");
            refreshSetupHandle();
            return true;
        }
        if (requestCode == REQUEST_PICK_PATCHED) {
            patchedSource = readUriSource(activity, data.getData(), "patched.bin");
            refreshSetupHandle();
            return true;
        }
        if (requestCode == REQUEST_SAVE_DIFF_JSON) {
            exportDiffJson(activity, data.getData(), host);
            return true;
        }
        return false;
    }

    private void runDiff(
            final Activity activity,
            final PagedFileReader openReader,
            final String openName,
            final Host host
    ) {
        if (origSource == null || patchedSource == null) return;
        host.setBusy(true, "Comparing files in pages...");
        engine.compareAsync(activity, origSource, patchedSource, new FileDiffEngine.DiffCallback() {
            @Override public void onProgress(long bytesCompared, long totalExpected) {
                if (host.isFinished()) return;
                String msg = "Comparing: " + HexLineFormatter.formatSize(bytesCompared);
                if (totalExpected > 0) msg += " / " + HexLineFormatter.formatSize(totalExpected);
                host.updateBusyMessage(msg);
            }
            @Override public void onSuccess(FileDiffResult result) {
                if (host.isFinished()) return;
                host.setBusy(false, "");
                lastResult = result;
                showResultsDialog(activity, openReader, openName, host);
            }
            @Override public void onError(String message) {
                if (!host.isFinished()) {
                    host.setBusy(false, "");
                    ErrorScreen.show(activity, "File Diff Error", message,
                            "Ensure both files are still accessible.");
                }
            }
        });
    }

    private void showResultsDialog(
            final Activity activity,
            final PagedFileReader openReader,
            final String openName,
            final Host host
    ) {
        FileDiffDialog.show(activity, lastResult, new FileDiffDialog.Listener() {
            @Override public void onJumpToRange(DiffRange range) {
                host.onJumpToOffset(range.offset, range.offset, (int) Math.min(Math.max(1L, range.length), 64L));
            }
            @Override public void onSaveAsPatchList() {
                String safe = (lastResult.origName.isEmpty() ? "diff" : lastResult.origName)
                        .replaceAll("[^a-zA-Z0-9._-]", "_");
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, safe + "_diff_patches.json");
                activity.startActivityForResult(intent, REQUEST_SAVE_DIFF_JSON);
            }
            @Override public void onPickNewDiff() {
                lastResult = null;
                showSetupDialog(activity, openReader, openName, host);
            }
        });
    }

    private void exportDiffJson(final Activity activity, Uri destUri, final Host host) {
        if (origSource == null || patchedSource == null || lastResult == null) return;
        host.setBusy(true, "Saving diff as JSON patch list...");
        exporter.exportJsonAsync(activity, destUri, origSource, patchedSource, lastResult,
                new DiffPatchExporter.Callback() {
                    @Override public void onExported(int patchCount) {
                        if (!host.isFinished()) {
                            host.setBusy(false, "");
                            host.onToast("Saved " + patchCount + " diff patches to JSON.");
                        }
                    }
                    @Override public void onError(String message) {
                        if (!host.isFinished()) {
                            host.setBusy(false, "");
                            ErrorScreen.show(activity, "Export Diff Error", message);
                        }
                    }
                });
    }

    private void refreshSetupHandle() {
        if (setupHandle != null) setupHandle.update(origSource, patchedSource);
    }

    private static void launchOpenDoc(Activity activity, int requestCode) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        activity.startActivityForResult(intent, requestCode);
    }

    private static FileDiffEngine.StreamSource readUriSource(Activity activity, Uri uri, String fallbackName) {
        try {
            activity.getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
        }
        String name = fallbackName;
        long size = -1L;
        try (Cursor c = activity.getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int si = c.getColumnIndex(OpenableColumns.SIZE);
                if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni);
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si);
            }
        } catch (Exception ignored) {
        }
        return FileDiffEngine.fromUri(uri, name, size);
    }

    public void shutdown() {
        engine.shutdown();
        exporter.shutdown();
    }
}
