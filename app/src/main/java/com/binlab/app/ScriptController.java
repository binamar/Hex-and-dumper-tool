package com.binlab.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;

public final class ScriptController {

    public interface PointerBridge {
        void onFindPointers(long offset, String text, List<ScriptTag> tags, int terminatorByte);
    }

    private static final int REQUEST_EXPORT_CSV = 1013;
    private static final int REQUEST_IMPORT_CSV = 1014;
    private static final int REQUEST_WRITE_CSV_BIN = 1015;
    private static final int REQUEST_EXPORT_PROJECT = 1016;
    private static final int REQUEST_IMPORT_PROJECT = 1017;

    private final ScriptExtractorEngine extractor = new ScriptExtractorEngine();
    private final TranslationProjectStore store = new TranslationProjectStore();
    private final ScriptCsvTransfer csvTransfer = new ScriptCsvTransfer();

    private TranslationProject currentProject;
    private boolean lastTruncated = false;
    private ScriptEditorDialog.Handle openHandle;
    private PagedFileReader activeReader;
    private PatchSession activePatchSession;
    private CharTable activeTable;
    private String activeFileName = "binary.bin";
    private ScriptCsvTransfer.ImportSummary pendingCsvSummary;

    public void resetForNewFile() {
        extractor.cancelCurrent();
        currentProject = null;
        lastTruncated = false;
        pendingCsvSummary = null;
    }

    public void open(
            Activity activity, PagedFileReader reader, String fileName, PatchSession patchSession,
            CharTable table, HexExtrasCoordinator.Host host, PointerBridge bridge
    ) {
        if (reader == null || reader.getFileSize() <= 0) return;
        this.activeReader = reader; this.activePatchSession = patchSession; this.activeTable = table;
        this.activeFileName = (fileName == null || fileName.isEmpty()) ? "binary.bin" : fileName;

        final String key = TranslationProject.makeFileKey(this.activeFileName, reader.getFileSize());
        if (currentProject != null && key.equals(currentProject.fileKey)) {
            showEditor(activity, host, bridge);
            return;
        }
        host.setBusy(true, "Loading translation project...");
        store.loadAsync(activity, key, new TranslationProjectStore.LoadCallback() {
            @Override public void onLoaded(TranslationProject project) {
                if (host.isFinished()) return;
                host.setBusy(false, ""); currentProject = project; showEditor(activity, host, bridge);
            }
            @Override public void onError(String message) {
                if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Load Project Error", message); }
            }
        });
    }

    public void onTableUpdated(CharTable table) { this.activeTable = table; }

    private void showEditor(final Activity activity, final HexExtrasCoordinator.Host host, final PointerBridge bridge) {
        openHandle = ScriptEditorDialog.show(activity, currentProject, lastTruncated, new ScriptEditorDialog.Listener() {
            @Override public void onExtractRequested() { promptExtract(activity, host); }
            @Override public void onManageTags() { ScriptTagsGlossaryDialog.showTags(activity, currentProject, () -> saveAndRefresh(activity, host)); }
            @Override public void onManageGlossary() { ScriptTagsGlossaryDialog.showGlossary(activity, currentProject, () -> saveAndRefresh(activity, host)); }
            @Override public void onFindReplace() { ScriptTagsGlossaryDialog.showFindReplace(activity, currentProject, activeTable, () -> saveAndRefresh(activity, host)); }
            @Override public void onExportCsv() { launchCreate(activity, safeName() + "_script.csv", "text/csv", REQUEST_EXPORT_CSV); }
            @Override public void onImportCsv() { launchOpen(activity, REQUEST_IMPORT_CSV); }
            @Override public void onExportProject() { launchCreate(activity, safeName() + "_project.json", "application/json", REQUEST_EXPORT_PROJECT); }
            @Override public void onImportProject() { launchOpen(activity, REQUEST_IMPORT_PROJECT); }
            @Override public void onFindPointers(ScriptStringEntry e, String cur) {
                if (bridge != null) bridge.onFindPointers(e.offset, cur, currentProject.tags, currentProject.terminatorByte);
            }
            @Override public void onRowSelected(ScriptStringEntry entry) {
                ScriptRowEditorDialog.show(activity, entry, currentProject, activeTable, new ScriptRowEditorDialog.Listener() {
                    @Override public void onSaveRow(ScriptStringEntry e, String txt, ScriptStringEntry.Status st, byte[] encoded) {
                        applyRowEdit(activity, e, txt, st, encoded, host);
                    }
                    @Override public void onJumpToOffset(ScriptStringEntry e) { host.onJumpToOffset(e.offset, e.offset, Math.min(e.maxTotalBytes, 64)); }
                    @Override public void onFindPointersAndMove(ScriptStringEntry e, String cur) { onFindPointers(e, cur); }
                });
            }
        });
    }

    private void promptExtract(final Activity activity, final HexExtrasCoordinator.Host host) {
        ScriptTagsGlossaryDialog.promptExtractParams(activity, currentProject.terminatorByte, currentProject.minLength, (term, minLen) -> {
            currentProject.terminatorByte = term;
            currentProject.minLength = minLen;
            host.setBusy(true, "Extracting script strings...");
            extractor.extractAsync(activeReader.getFile(), activeTable, currentProject.tags, term, minLen,
                    activePatchSession.snapshotEdits(), new ScriptExtractorEngine.Callback() {
                        @Override public void onProgress(long s, long t, int count) {
                            if (!host.isFinished()) host.updateBusyMessage(String.format(Locale.US, "Extracting (%d): %s / %s",
                                    count, HexLineFormatter.formatSize(s), HexLineFormatter.formatSize(t)));
                        }
                        @Override public void onComplete(ScriptExtractorEngine.ExtractResult result) {
                            if (host.isFinished()) return;
                            host.setBusy(false, "");
                            lastTruncated = result.truncated;
                            currentProject.replaceEntriesPreservingTranslations(result.entries);
                            saveAndRefresh(activity, host);
                            host.onToast("Extracted " + result.entries.size() + " strings.");
                        }
                        @Override public void onError(String msg) {
                            if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Extract Error", msg); }
                        }
                    });
        });
    }

    private void applyRowEdit(
            final Activity activity,
            final ScriptStringEntry entry,
            final String newTranslation,
            final ScriptStringEntry.Status status,
            final byte[] encodedPadded,
            final HexExtrasCoordinator.Host host
    ) {
        entry.translation = newTranslation;
        entry.status = status;
        saveAndRefresh(activity, host);
        if (encodedPadded == null || activeReader == null || activePatchSession == null) return;

        activeReader.readRangeAsync(entry.offset, encodedPadded.length, new PagedFileReader.RangeCallback() {
            @Override public void onRangeRead(byte[] orig) {
                if (host.isFinished() || orig.length < encodedPadded.length) return;
                byte[] prevVisible = new byte[encodedPadded.length];
                for (int i = 0; i < encodedPadded.length; i++) {
                    long off = entry.offset + i;
                    Byte ed = activePatchSession.getEditedByte(off);
                    prevVisible[i] = (ed != null) ? ed : orig[i];
                    activePatchSession.setByte(off, orig[i], encodedPadded[i]);
                }
                host.onPatchApplied(entry.offset, prevVisible, encodedPadded, "Script translation");
                host.onToast("Applied translation patch.");
            }
            @Override public void onError(String message) {
                if (!host.isFinished()) ErrorScreen.show(activity, "Patch Row Error", message);
            }
        });
    }

    public boolean handleActivityResult(final Activity activity, int requestCode, Intent data, final HexExtrasCoordinator.Host host) {
        Uri uri = data.getData();
        if (uri == null) return false;
        switch (requestCode) {
            case REQUEST_EXPORT_CSV:
                handleExportCsv(activity, uri, host); return true;
            case REQUEST_IMPORT_CSV:
                handleImportCsv(activity, uri, host); return true;
            case REQUEST_WRITE_CSV_BIN:
                handleWriteCsvBin(activity, uri, host); return true;
            case REQUEST_EXPORT_PROJECT:
                handleExportProject(activity, uri, host); return true;
            case REQUEST_IMPORT_PROJECT:
                handleImportProject(activity, uri, host); return true;
            default:
                return false;
        }
    }

    private void handleExportCsv(Activity activity, Uri uri, HexExtrasCoordinator.Host host) {
        if (currentProject == null) return;
        host.setBusy(true, "Exporting CSV...");
        csvTransfer.exportCsvAsync(activity, uri, currentProject.entries, new ScriptCsvTransfer.ExportCallback() {
            @Override public void onExported(int count) {
                if (!host.isFinished()) { host.setBusy(false, ""); host.onToast("Exported " + count + " rows to CSV."); }
            }
            @Override public void onError(String msg) {
                if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "CSV Export Error", msg); }
            }
        });
    }

    private void handleImportCsv(Activity activity, Uri uri, HexExtrasCoordinator.Host host) {
        if (activeReader == null || currentProject == null) return;
        host.setBusy(true, "Verifying CSV translations...");
        csvTransfer.prepareCsvImportAsync(activity, uri, activeReader.getFileSize(), activeTable,
                currentProject.tags, currentProject.terminatorByte, new ScriptCsvTransfer.ParseCallback() {
                    @Override public void onPrepared(ScriptCsvTransfer.ImportSummary summary) {
                        if (host.isFinished()) return;
                        host.setBusy(false, "");
                        pendingCsvSummary = summary;
                        applyCsvToProject(activity, summary, host);
                        if (summary.appliedRows == 0) ScriptTagsGlossaryDialog.showCsvSummaryDialog(activity, summary, null);
                        else launchCreate(activity, buildTranslatedFileName(), "*/*", REQUEST_WRITE_CSV_BIN);
                    }
                    @Override public void onError(String msg) {
                        if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "CSV Import Error", msg); }
                    }
                });
    }

    private void handleWriteCsvBin(Activity activity, Uri uri, HexExtrasCoordinator.Host host) {
        if (pendingCsvSummary == null || activeReader == null || activePatchSession == null) return;
        final ScriptCsvTransfer.ImportSummary summary = pendingCsvSummary;
        pendingCsvSummary = null;
        NavigableMap<Long, Byte> merged = activePatchSession.snapshotEdits();
        merged.putAll(summary.patchMap);
        host.setBusy(true, "Writing translated copy...");
        csvTransfer.writePatchedCopyAsync(activity, activeReader.getFile(), uri, merged, new ScriptCsvTransfer.WriteCallback() {
            @Override public void onWritten(long totalBytes) {
                if (!host.isFinished()) {
                    host.setBusy(false, "");
                    ScriptTagsGlossaryDialog.showCsvSummaryDialog(activity, summary,
                            "Saved NEW file (" + HexLineFormatter.formatSize(totalBytes) + ")");
                }
            }
            @Override public void onError(String msg) {
                if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Write New File Error", msg); }
            }
        });
    }

    private void handleExportProject(Activity activity, Uri uri, HexExtrasCoordinator.Host host) {
        if (currentProject == null) return;
        host.setBusy(true, "Exporting project JSON...");
        store.exportJsonAsync(activity, uri, currentProject, new TranslationProjectStore.OpCallback() {
            @Override public void onDone() { if (!host.isFinished()) { host.setBusy(false, ""); host.onToast("Project exported."); } }
            @Override public void onError(String msg) { if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Export Project Error", msg); } }
        });
    }

    private void handleImportProject(Activity activity, Uri uri, HexExtrasCoordinator.Host host) {
        host.setBusy(true, "Importing project JSON...");
        store.importJsonAsync(activity, uri, new TranslationProjectStore.LoadCallback() {
            @Override public void onLoaded(TranslationProject project) {
                if (host.isFinished()) return;
                host.setBusy(false, "");
                currentProject = new TranslationProject(currentProject != null ? currentProject.fileKey : project.fileKey);
                currentProject.terminatorByte = project.terminatorByte;
                currentProject.minLength = project.minLength;
                currentProject.tags.addAll(project.tags);
                currentProject.glossary.putAll(project.glossary);
                currentProject.entries.addAll(project.entries);
                saveAndRefresh(activity, host);
                host.onToast("Imported " + currentProject.entries.size() + " rows.");
            }
            @Override public void onError(String msg) {
                if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Import Project Error", msg); }
            }
        });
    }

    private void applyCsvToProject(Activity activity, ScriptCsvTransfer.ImportSummary summary, HexExtrasCoordinator.Host host) {
        Map<Long, String> map = summary.importedTranslations;
        for (ScriptStringEntry e : currentProject.entries) {
            String t = map.get(e.offset);
            if (t != null) { e.translation = t; e.status = ScriptStringEntry.Status.DONE; }
        }
        saveAndRefresh(activity, host);
    }

    private void saveAndRefresh(Activity activity, HexExtrasCoordinator.Host host) {
        if (openHandle != null && openHandle.isShowing()) openHandle.refresh();
        if (currentProject != null) {
            store.saveAsync(activity, currentProject, new TranslationProjectStore.OpCallback() {
                @Override public void onDone() {}
                @Override public void onError(String m) { if (!host.isFinished()) ErrorScreen.show(activity, "Save Project Error", m); }
            });
        }
    }

    private String safeName() { return activeFileName.replaceAll("[^a-zA-Z0-9._-]", "_"); }
    private String buildTranslatedFileName() {
        int dot = activeFileName.lastIndexOf('.');
        return (dot > 0) ? activeFileName.substring(0, dot) + "_tl" + activeFileName.substring(dot) : activeFileName + "_tl";
    }
    private static void launchOpen(Activity a, int rc) {
        a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), rc);
    }
    private static void launchCreate(Activity a, String title, String mime, int rc) {
        a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, title), rc);
    }

    public void shutdown() { extractor.shutdown(); store.shutdown(); csvTransfer.shutdown(); }
}
