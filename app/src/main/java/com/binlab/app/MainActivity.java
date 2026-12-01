package com.binlab.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.*; import android.widget.*;
import java.io.*; import java.util.Locale;

public class MainActivity extends Activity implements ToolsController.Host, PatchHistoryController.Host,
        FileDiffController.Host, StringsController.Host, BookmarkController.Host, HexExtrasCoordinator.Host {

    private static final int REQUEST_OPEN_DOCUMENT = 1001, REQUEST_CREATE_DOCUMENT = 1002;
    private static final int REQUEST_EXPORT_DUMP = 1003, REQUEST_EXTRACT_BUNDLE = 1004;
    private static final int REQUEST_EXPORT_PATCHES = 1005, REQUEST_IMPORT_PATCHES = 1006;

    private MainUiLayout ui;
    private final FileCacheCopier copier = new FileCacheCopier();
    private final FileSaveManager saveManager = new FileSaveManager();
    private final SearchController searchController = new SearchController();
    private final ToolsController toolsController = new ToolsController();
    private final PatchHistoryController historyController = new PatchHistoryController();
    private final FileDiffController diffController = new FileDiffController();
    private final StringsController stringsController = new StringsController();
    private final BookmarkController bookmarkController = new BookmarkController();
    private final HexExtrasCoordinator extras = new HexExtrasCoordinator();
    private final PatchSession patchSession = new PatchSession();

    private PagedFileReader reader;
    private HexAdapter hexAdapter;
    private Uri currentSourceUri;
    private String currentDisplayName = "binary.bin";
    private float lastTapX = -1f;
    private long topVisibleOffset = 0L;
    private boolean saveWarningShown = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ui = new MainUiLayout(this);
        setContentView(ui.root);
        extras.init(this, this);
        wireListeners();
        updateActionStates();
    }

    private void wireListeners() {
        ui.openButton.setOnClickListener(v -> launchOpenPicker());
        ui.saveButton.setOnClickListener(v -> launchSavePicker());
        ui.goToButton.setOnClickListener(v -> promptGoTo());
        ui.searchButton.setOnClickListener(v -> startSearch(false));
        ui.nextButton.setOnClickListener(v -> startSearch(true));
        ui.relSearchButton.setOnClickListener(v -> extras.openRelativeSearch(this, reader, patchSession, this));
        ui.inspectButton.setOnClickListener(v -> extras.openInspector(this, reader, patchSession, topVisibleOffset, this));
        ui.scriptButton.setOnClickListener(v -> extras.openScriptEditor(this, reader, currentDisplayName, patchSession, this));
        ui.romToolsButton.setOnClickListener(v -> extras.openRomTools(this, reader, currentDisplayName, patchSession, topVisibleOffset, this));
        HelpTips.attach(this, ui);
        ui.undoButton.setOnClickListener(v -> performUndo());
        ui.historyButton.setOnClickListener(v -> historyController.openHistory(
                this, reader, patchSession, REQUEST_EXPORT_PATCHES, REQUEST_IMPORT_PATCHES, this));
        ui.elfButton.setOnClickListener(v -> toolsController.openElfArm64(this, reader, patchSession, topVisibleOffset, this));
        ui.metadataButton.setOnClickListener(v -> toolsController.openMetadataDumper(this, reader, currentDisplayName, REQUEST_EXPORT_DUMP, this));
        ui.bundleButton.setOnClickListener(v -> toolsController.openUnityFsInspector(this, reader, REQUEST_EXTRACT_BUNDLE, this));
        ui.diffButton.setOnClickListener(v -> diffController.openDiff(this, reader, currentDisplayName, this));
        ui.stringsButton.setOnClickListener(v -> stringsController.openStrings(this, reader, currentDisplayName, this));
        ui.tableButton.setOnClickListener(v -> extras.openTables(this, this));
        ui.bookmarkAddButton.setOnClickListener(v -> onBookmarkRequested("", topVisibleOffset, "Hex view offset"));
        ui.bookmarksButton.setOnClickListener(v -> bookmarkController.openBookmarks(this, reader, this));

        ui.hexListView.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) lastTapX = event.getX();
            return false;
        });
        ui.hexListView.setOnItemClickListener((parent, view, pos, id) -> handleRowTap(pos));
        ui.hexListView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) {}
            @Override public void onScroll(AbsListView view, int first, int visible, int total) {
                if (reader != null && total > 0) {
                    topVisibleOffset = (long) first * HexAdapter.BYTES_PER_ROW;
                    ui.offsetStatusText.setText(String.format(Locale.US, "Offset: 0x%08X (%d)", topVisibleOffset, topVisibleOffset));
                }
            }
        });
    }

    private void launchOpenPicker() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_OPEN_DOCUMENT);
    }

    private void launchSavePicker() {
        if (reader == null) return;
        if (!saveWarningShown) {
            new AlertDialog.Builder(this).setTitle("Save as New File")
                    .setMessage("BinLab never overwrites your original file. Saving writes a new patched copy and creates an automatic backup in app storage.")
                    .setPositiveButton("Choose Save Location", (d, w) -> { saveWarningShown = true; openSaveDocumentPicker(); })
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        openSaveDocumentPicker();
    }

    private void openSaveDocumentPicker() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_TITLE, buildPatchedName(currentDisplayName));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && currentSourceUri != null) intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, currentSourceUri);
        startActivityForResult(intent, REQUEST_CREATE_DOCUMENT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode == REQUEST_OPEN_DOCUMENT) importUri(data.getData());
        else if (requestCode == REQUEST_CREATE_DOCUMENT) saveToUri(data.getData());
        else if (requestCode == REQUEST_EXPORT_DUMP) toolsController.exportDumpToUri(this, data.getData(), this);
        else if (requestCode == REQUEST_EXTRACT_BUNDLE) toolsController.extractBundleNodeToUri(this, reader, data.getData(), this);
        else if (requestCode == REQUEST_EXPORT_PATCHES) historyController.exportJsonToUri(this, data.getData(), this);
        else if (requestCode == REQUEST_IMPORT_PATCHES) historyController.importJsonFromUri(this, reader, patchSession, data.getData(), this);
        else if (!diffController.handleActivityResult(this, requestCode, data, this)
                && !stringsController.handleActivityResult(this, requestCode, data, this)) {
            extras.handleActivityResult(this, requestCode, data, this);
        }
    }

    private void importUri(Uri uri) {
        currentSourceUri = uri;
        setBusy(true, "Copying file to cache...");
        copier.copyToCacheAsync(this, uri, new FileCacheCopier.Callback() {
            @Override public void onProgress(long bytesCopied, long totalBytes) {
                if (isFinished()) return;
                String msg = "Copying: " + HexLineFormatter.formatSize(bytesCopied);
                if (totalBytes > 0) msg += " / " + HexLineFormatter.formatSize(totalBytes);
                ui.loadingText.setText(msg);
            }
            @Override public void onSuccess(File cachedFile, String displayName) {
                if (!isFinished()) { setBusy(false, ""); openCachedFile(cachedFile, displayName); }
            }
            @Override public void onError(String message) {
                if (!isFinished()) { setBusy(false, ""); ErrorScreen.show(MainActivity.this, "Open File Error", message, "Ensure the file is accessible and enough free cache space is available."); }
            }
        });
    }

    private void openCachedFile(File cachedFile, String displayName) {
        closeReader();
        patchSession.clear();
        searchController.reset();
        toolsController.resetForNewFile();
        diffController.clearFileBackedSources();
        stringsController.resetForNewFile(); extras.resetForNewFile();
        currentDisplayName = displayName;
        try {
            reader = new PagedFileReader(cachedFile);
            int rowWidth = MainUiLayout.computeRowWidthPx(this);
            hexAdapter = new HexAdapter(this, reader, patchSession, rowWidth);
            hexAdapter.setCharTable(extras.getActiveTable());
            ui.hexListView.setLayoutParams(new FrameLayout.LayoutParams(rowWidth, ViewGroup.LayoutParams.MATCH_PARENT));
            ui.hexListView.setAdapter(hexAdapter);
            ui.emptyText.setVisibility(View.GONE);
            ui.hexScrollView.setVisibility(View.VISIBLE);
            topVisibleOffset = 0L;
            ui.offsetStatusText.setText("Offset: 0x00000000 (0)");
            historyController.loadForFile(this, displayName, reader.getFileSize(), this);
            bookmarkController.loadForFile(this, displayName, reader.getFileSize(), this);
            refreshHeaderInfo();
            updateActionStates();
        } catch (IOException e) {
            ErrorScreen.show(this, "Open File Error", "Open failed: " + e.getMessage());
        }
    }

    private void handleRowTap(int position) {
        if (reader == null || hexAdapter == null) return;
        int byteIdx = Math.max(0, hexAdapter.resolveByteIndexFromTouchX(lastTapX));
        long offset = (long) position * HexAdapter.BYTES_PER_ROW + byteIdx;
        if (offset >= reader.getFileSize()) return;
        Byte orig = reader.getByteFromCache(offset);
        if (orig == null) { onToast("Loading page, tap again"); return; }
        Byte edited = patchSession.getEditedByte(offset);
        byte current = (edited != null) ? edited : orig;
        HexDialogs.showEditByteDialog(this, offset, current, (off, newVal, note) -> {
            Byte base = reader.getByteFromCache(off);
            if (base != null && current != newVal) {
                patchSession.setByte(off, base, newVal);
                historyController.recordPatch(this, off, new byte[]{current}, new byte[]{newVal},
                        note.isEmpty() ? "Hex byte edit" : note, this);
            }
        }, () -> onBookmarkRequested("", offset, "Hex byte offset"),
                () -> extras.assignByteCharacter(this, current & 0xFF, this),
                () -> extras.openInspector(this, reader, patchSession, offset, this));
    }

    private void performUndo() {
        ByteEdit reverted = patchSession.undo();
        if (reverted == null || hexAdapter == null) return;
        int row = (int) Math.min(reverted.offset / HexAdapter.BYTES_PER_ROW, Integer.MAX_VALUE);
        hexAdapter.setHighlightedRow(row);
        ui.hexListView.setSelection(row);
        refreshHeaderInfo();
        updateActionStates();
    }

    private void saveToUri(Uri destUri) {
        if (reader == null) return;
        setBusy(true, "Creating backup & saving...");
        saveManager.saveWithBackupAsync(this, reader.getFile(), currentDisplayName, destUri,
                patchSession.snapshotEdits(), new FileSaveManager.Callback() {
                    @Override public void onProgress(String status) { if (!isFinished()) ui.loadingText.setText(status); }
                    @Override public void onSuccess(String backupName) {
                        if (!isFinished()) { setBusy(false, ""); onToast("Saved new file! Backup: " + backupName); }
                    }
                    @Override public void onError(String message) {
                        if (!isFinished()) { setBusy(false, ""); ErrorScreen.show(MainActivity.this, "Save Error", message, "Check destination write permission and free storage."); }
                    }
                });
    }

    private void promptGoTo() {
        if (reader == null || reader.getFileSize() <= 0) return;
        HexDialogs.showGoToDialog(this, raw -> {
            if (raw.isEmpty()) return;
            String hex = (raw.startsWith("0x") || raw.startsWith("0X")) ? raw.substring(2) : raw;
            try { onJumpToOffset(Long.parseLong(hex, 16), -1L, 0); }
            catch (NumberFormatException e) { ErrorScreen.show(this, "Invalid Offset", "Enter a valid hexadecimal offset."); }
        });
    }

    private void startSearch(boolean next) {
        if (reader == null || reader.getFileSize() <= 0) return;
        SearchController.Host host = new SearchController.Host() {
            @Override public void onSearchBusy(boolean busy, String message) { if (!isFinished()) setBusy(busy, message); }
            @Override public void onSearchMatch(long off, int len) { if (!isFinished()) { onJumpToOffset(off, off, len); updateActionStates(); } }
            @Override public void onSearchMessage(String message) { if (!isFinished()) onToast(message); }
            @Override public void onSearchError(String title, String message) { if (!isFinished()) ErrorScreen.show(MainActivity.this, title, message); }
        };
        if (next) searchController.findNext(this, reader.getFile(), topVisibleOffset, patchSession, host);
        else searchController.promptSearch(this, reader.getFile(), patchSession, host);
    }

    @Override
    public void onJumpToOffset(long offset, long matchStart, int matchLen) {
        if (reader == null) { ErrorScreen.show(this, "No File Open", "Open a file in the hex editor before jumping to an offset."); return; }
        if (offset < 0 || offset >= reader.getFileSize()) { ErrorScreen.show(this, "Offset Out of Range", String.format(Locale.US, "Requested offset 0x%X is outside this file.", offset)); return; }
        int row = (int) Math.min(offset / HexAdapter.BYTES_PER_ROW, Integer.MAX_VALUE);
        hexAdapter.setSearchHighlight(matchStart, matchLen);
        hexAdapter.setHighlightedRow(row);
        ui.hexListView.setSelection(row);
        ui.offsetStatusText.setText(String.format(Locale.US, "Offset: 0x%08X (%d)", offset, offset));
    }

    @Override public void onPatchApplied(long offset, byte[] oldBytes, byte[] newBytes, String note) {
        historyController.recordPatch(this, offset, oldBytes, newBytes, note, this);
    }
    @Override public void onHistoryChanged() {
        if (hexAdapter != null) hexAdapter.notifyDataSetChanged();
        refreshHeaderInfo(); updateActionStates();
    }

    @Override public void onTableChanged(CharTable activeTable) {
        if (hexAdapter != null) { hexAdapter.setCharTable(activeTable); ui.hexListView.invalidateViews(); }
    }
    @Override public void onBookmarkRequested(String name, long off, String note) { bookmarkController.promptAddBookmark(this, name, off, note, this); }
    @Override public void onBookmarksChanged() { updateActionStates(); }
    @Override public boolean isFinished() { return isFinishing() || isDestroyed(); }
    @Override public void onToast(String msg) { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); }
    @Override public void setBusy(boolean busy, String msg) { ui.setBusy(busy, msg); if (!busy) updateActionStates(); }
    @Override public void updateBusyMessage(String msg) { ui.loadingText.setText(msg); }

    private void refreshHeaderInfo() {
        if (reader != null) ui.updateHeaderInfo(currentDisplayName, reader.getFileSize(), patchSession.getDirtyByteCount());
    }

    private void updateActionStates() {
        boolean hasFile = (reader != null && reader.getFileSize() > 0);
        ui.updateActionStates(reader != null, hasFile, searchController.hasActivePattern(),
                historyController.getCount(), bookmarkController.getCount(), patchSession.canUndo(), patchSession.getUndoCount());
    }

    private static String buildPatchedName(String name) {
        int dot = name.lastIndexOf('.');
        return (dot > 0) ? name.substring(0, dot) + "_patched" + name.substring(dot) : name + "_patched";
    }

    private void closeReader() { if (reader != null) { reader.close(); reader = null; } }

    @Override protected void onDestroy() {
        super.onDestroy();
        copier.shutdown(); saveManager.shutdown(); searchController.shutdown(); toolsController.shutdown();
        historyController.shutdown(); diffController.shutdown(); stringsController.shutdown();
        bookmarkController.shutdown(); extras.shutdown(); closeReader();
    }
}
