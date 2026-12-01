package com.binlab.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQUEST_OPEN_DOCUMENT = 1001;
    private static final int REQUEST_CREATE_DOCUMENT = 1002;

    private MainUiLayout ui;
    private final FileCacheCopier copier = new FileCacheCopier();
    private final FileSaveManager saveManager = new FileSaveManager();
    private final SearchController searchController = new SearchController();
    private final Elf64Parser elfParser = new Elf64Parser();
    private final PatchSession patchSession = new PatchSession();

    private PagedFileReader reader;
    private HexAdapter hexAdapter;
    private Elf64Info cachedElfInfo;
    private String cachedElfError;
    private boolean elfParsedForFile = false;
    private Uri currentSourceUri;
    private String currentDisplayName = "binary.bin";
    private float lastTapX = -1f;
    private long topVisibleOffset = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ui = new MainUiLayout(this);
        setContentView(ui.root);
        wireListeners();
        updateActionStates();
    }

    private void wireListeners() {
        ui.openButton.setOnClickListener(v -> launchOpenPicker());
        ui.saveButton.setOnClickListener(v -> launchSavePicker());
        ui.goToButton.setOnClickListener(v -> promptGoTo());
        ui.searchButton.setOnClickListener(v -> startSearch(false));
        ui.nextButton.setOnClickListener(v -> startSearch(true));
        ui.undoButton.setOnClickListener(v -> performUndo());
        ui.elfButton.setOnClickListener(v -> openElfArm64Dialog());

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
                    ui.offsetStatusText.setText(String.format(
                            Locale.US, "Offset: 0x%08X (%d)", topVisibleOffset, topVisibleOffset
                    ));
                }
            }
        });
    }

    private void launchOpenPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQUEST_OPEN_DOCUMENT);
    }

    private void launchSavePicker() {
        if (reader == null) return;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_TITLE, buildPatchedName(currentDisplayName));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && currentSourceUri != null) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, currentSourceUri);
        }
        startActivityForResult(intent, REQUEST_CREATE_DOCUMENT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode == REQUEST_OPEN_DOCUMENT) importUri(data.getData());
        else if (requestCode == REQUEST_CREATE_DOCUMENT) saveToUri(data.getData());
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
                if (isFinished()) return;
                setBusy(false, "");
                openCachedFile(cachedFile, displayName);
            }
            @Override public void onError(String message) {
                if (isFinished()) return;
                setBusy(false, "");
                toast(message);
            }
        });
    }

    private void openCachedFile(File cachedFile, String displayName) {
        closeReader();
        patchSession.clear();
        searchController.reset();
        cachedElfInfo = null;
        cachedElfError = null;
        elfParsedForFile = false;
        currentDisplayName = displayName;
        try {
            reader = new PagedFileReader(cachedFile);
            int rowWidth = MainUiLayout.computeRowWidthPx(this);
            hexAdapter = new HexAdapter(this, reader, patchSession, rowWidth);
            ui.hexListView.setLayoutParams(new FrameLayout.LayoutParams(rowWidth, ViewGroup.LayoutParams.MATCH_PARENT));
            ui.hexListView.setAdapter(hexAdapter);
            ui.emptyText.setVisibility(View.GONE);
            ui.hexScrollView.setVisibility(View.VISIBLE);
            topVisibleOffset = 0L;
            ui.offsetStatusText.setText("Offset: 0x00000000 (0)");
            refreshHeaderInfo();
            updateActionStates();
        } catch (IOException e) {
            toast("Open failed: " + e.getMessage());
        }
    }

    private void handleRowTap(int position) {
        if (reader == null || hexAdapter == null) return;
        int byteIdx = hexAdapter.resolveByteIndexFromTouchX(lastTapX);
        if (byteIdx < 0) byteIdx = 0;
        long offset = (long) position * HexAdapter.BYTES_PER_ROW + byteIdx;
        if (offset >= reader.getFileSize()) return;
        Byte orig = reader.getByteFromCache(offset);
        if (orig == null) { toast("Loading page, tap again"); return; }
        Byte edited = patchSession.getEditedByte(offset);
        byte current = (edited != null) ? edited : orig;
        HexDialogs.showEditByteDialog(this, offset, current, (off, newVal) -> {
            Byte base = reader.getByteFromCache(off);
            if (base != null) {
                patchSession.setByte(off, base, newVal);
                hexAdapter.notifyDataSetChanged();
                refreshHeaderInfo();
                updateActionStates();
            }
        });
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
                        if (isFinished()) return;
                        setBusy(false, "");
                        toast("Saved! Auto-backup: " + backupName);
                    }
                    @Override public void onError(String message) {
                        if (isFinished()) return;
                        setBusy(false, "");
                        toast(message);
                    }
                });
    }

    private void promptGoTo() {
        if (reader == null || reader.getFileSize() <= 0) return;
        HexDialogs.showGoToDialog(this, raw -> {
            if (raw.isEmpty()) return;
            String hex = (raw.startsWith("0x") || raw.startsWith("0X")) ? raw.substring(2) : raw;
            try {
                jumpToOffset(Long.parseLong(hex, 16), -1L, 0);
            } catch (NumberFormatException e) { toast("Invalid hex offset"); }
        });
    }

    private void startSearch(boolean next) {
        if (reader == null || reader.getFileSize() <= 0) return;
        SearchController.Host host = new SearchController.Host() {
            @Override public void onSearchBusy(boolean busy, String message) { if (!isFinished()) setBusy(busy, message); }
            @Override public void onSearchMatch(long off, int len) {
                if (isFinished()) return;
                jumpToOffset(off, off, len);
                updateActionStates();
            }
            @Override public void onSearchMessage(String message) { if (!isFinished()) toast(message); }
        };
        if (next) searchController.findNext(this, reader.getFile(), topVisibleOffset, patchSession, host);
        else searchController.promptSearch(this, reader.getFile(), patchSession, host);
    }

    private void openElfArm64Dialog() {
        if (reader == null) return;
        if (elfParsedForFile) { showElfDialogNow(); return; }
        setBusy(true, "Parsing ELF64 headers...");
        elfParser.parseAsync(reader.getFile(), new Elf64Parser.Callback() {
            @Override public void onSuccess(Elf64Info info) {
                if (isFinished()) return;
                elfParsedForFile = true; cachedElfInfo = info; cachedElfError = null;
                setBusy(false, ""); showElfDialogNow();
            }
            @Override public void onError(String message) {
                if (isFinished()) return;
                elfParsedForFile = true; cachedElfInfo = null; cachedElfError = message;
                setBusy(false, ""); showElfDialogNow();
            }
        });
    }

    private void showElfDialogNow() {
        ElfArm64Dialog.show(this, reader, patchSession, cachedElfInfo, cachedElfError,
                topVisibleOffset, new ElfArm64Dialog.Host() {
                    @Override public void onJumpToFileOffset(long fileOffset) {
                        jumpToOffset(fileOffset, fileOffset, 1);
                    }
                    @Override public void onPatchApplied(long fileOffset, int length, String label) {
                        jumpToOffset(fileOffset, fileOffset, length);
                        refreshHeaderInfo();
                        updateActionStates();
                    }
                });
    }

    private void jumpToOffset(long offset, long matchStart, int matchLen) {
        if (reader == null || offset < 0 || offset >= reader.getFileSize()) { toast("Offset out of range"); return; }
        int row = (int) Math.min(offset / HexAdapter.BYTES_PER_ROW, Integer.MAX_VALUE);
        hexAdapter.setSearchHighlight(matchStart, matchLen);
        hexAdapter.setHighlightedRow(row);
        ui.hexListView.setSelection(row);
        ui.offsetStatusText.setText(String.format(Locale.US, "Offset: 0x%08X (%d)", offset, offset));
    }

    private void refreshHeaderInfo() {
        if (reader == null) return;
        String base = currentDisplayName + " • " + HexLineFormatter.formatSize(reader.getFileSize());
        int dirty = patchSession.getDirtyByteCount();
        ui.fileInfoText.setText(dirty > 0 ? base + " • " + dirty + " edited" : base);
        ui.fileInfoText.setTextColor(dirty > 0 ? 0xFFFFB86C : 0xFFE6EDF3);
    }

    private void updateActionStates() {
        boolean hasFile = (reader != null && reader.getFileSize() > 0);
        ui.saveButton.setEnabled(reader != null);
        ui.goToButton.setEnabled(hasFile);
        ui.searchButton.setEnabled(hasFile);
        ui.nextButton.setEnabled(hasFile && searchController.hasActivePattern());
        ui.elfButton.setEnabled(hasFile);
        ui.undoButton.setEnabled(patchSession.canUndo());
        ui.undoButton.setText(patchSession.canUndo() ? "Undo (" + patchSession.getUndoCount() + ")" : "Undo");
    }

    private void setBusy(boolean busy, String msg) {
        ui.loadingBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        ui.loadingText.setText(msg);
        ui.openButton.setEnabled(!busy);
        if (busy) {
            ui.saveButton.setEnabled(false);
            ui.searchButton.setEnabled(false);
            ui.nextButton.setEnabled(false);
            ui.elfButton.setEnabled(false);
        } else {
            updateActionStates();
        }
    }

    private static String buildPatchedName(String name) {
        int dot = name.lastIndexOf('.');
        return (dot > 0) ? name.substring(0, dot) + "_patched" + name.substring(dot) : name + "_patched";
    }

    private boolean isFinished() { return isFinishing() || isDestroyed(); }
    private void toast(String msg) { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); }
    private void closeReader() { if (reader != null) { reader.close(); reader = null; } }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        copier.shutdown();
        saveManager.shutdown();
        searchController.shutdown();
        elfParser.shutdown();
        closeReader();
    }
}
