package com.binlab.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQUEST_OPEN_DOCUMENT = 1001;
    private static final int REQUEST_CREATE_DOCUMENT = 1002;

    private TextView fileInfoText, offsetStatusText, emptyText, loadingText;
    private LinearLayout loadingBar;
    private Button openButton, saveButton, goToButton, searchButton, nextButton, undoButton;
    private HorizontalScrollView hexScrollView;
    private ListView hexListView;

    private final FileCacheCopier copier = new FileCacheCopier();
    private final FileSaveManager saveManager = new FileSaveManager();
    private final PagedFileSearcher searcher = new PagedFileSearcher();
    private final PatchSession patchSession = new PatchSession();

    private PagedFileReader reader;
    private HexAdapter hexAdapter;
    private Uri currentSourceUri;
    private String currentDisplayName = "binary.bin";
    private float lastTapX = -1f;
    private long topVisibleOffset = 0L;

    private String lastSearchQuery = "";
    private boolean lastSearchHexMode = true;
    private boolean lastSearchIgnoreCase = false;
    private byte[] lastSearchPattern;
    private long lastMatchOffset = -1L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        updateActionStates();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0D1117);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(0xFF161B22);
        header.setPadding(dp(12), dp(8), dp(12), dp(6));

        TextView title = new TextView(this);
        title.setText("BinLab");
        title.setTextColor(0xFFE6EDF3);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        openButton = makeButton("Open", 0xFF238636, v -> launchOpenPicker());
        header.addView(openButton);
        saveButton = makeButton("Save", 0xFF1F6FEB, v -> launchSavePicker());
        addWithLeftMargin(header, saveButton, 8);
        root.addView(header, matchWrap());

        HorizontalScrollView actionScroll = new HorizontalScrollView(this);
        actionScroll.setBackgroundColor(0xFF161B22);
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setPadding(dp(12), dp(2), dp(12), dp(8));

        goToButton = makeButton("Go To", 0xFF21262D, v -> promptGoTo());
        searchButton = makeButton("Search", 0xFF21262D, v -> promptSearch());
        nextButton = makeButton("Next", 0xFF21262D, v -> findNext());
        undoButton = makeButton("Undo", 0xFF21262D, v -> performUndo());
        actionRow.addView(goToButton);
        addWithLeftMargin(actionRow, searchButton, 6);
        addWithLeftMargin(actionRow, nextButton, 6);
        addWithLeftMargin(actionRow, undoButton, 6);
        actionScroll.addView(actionRow);
        root.addView(actionScroll, matchWrap());

        LinearLayout infoBar = new LinearLayout(this);
        infoBar.setOrientation(LinearLayout.VERTICAL);
        infoBar.setBackgroundColor(0xFF161B22);
        infoBar.setPadding(dp(12), 0, dp(12), dp(8));

        fileInfoText = new TextView(this);
        fileInfoText.setText("No file opened.");
        fileInfoText.setTextColor(0xFF8B949E);
        fileInfoText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        infoBar.addView(fileInfoText);

        offsetStatusText = new TextView(this);
        offsetStatusText.setText("Offset: —");
        offsetStatusText.setTextColor(0xFF58A6FF);
        offsetStatusText.setTypeface(Typeface.MONOSPACE);
        offsetStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        infoBar.addView(offsetStatusText);
        root.addView(infoBar, matchWrap());

        loadingBar = new LinearLayout(this);
        loadingBar.setOrientation(LinearLayout.HORIZONTAL);
        loadingBar.setGravity(Gravity.CENTER_VERTICAL);
        loadingBar.setBackgroundColor(0xFF1F242C);
        loadingBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        loadingBar.setVisibility(View.GONE);
        loadingBar.addView(new ProgressBar(this));
        loadingText = new TextView(this);
        loadingText.setTextColor(0xFFE6EDF3);
        loadingText.setPadding(dp(10), 0, 0, 0);
        loadingBar.addView(loadingText);
        root.addView(loadingBar, matchWrap());

        emptyText = new TextView(this);
        emptyText.setText("Tap Open to select a binary file (e.g. libil2cpp.so)");
        emptyText.setTextColor(0xFF8B949E);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        root.addView(emptyText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        hexScrollView = new HorizontalScrollView(this);
        hexScrollView.setFillViewport(true);
        hexScrollView.setVisibility(View.GONE);
        hexListView = new ListView(this);
        hexListView.setDivider(null);
        hexListView.setFastScrollEnabled(true);
        hexListView.setBackgroundColor(0xFF0D1117);
        hexListView.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) lastTapX = event.getX();
            return false;
        });
        hexListView.setOnItemClickListener((AdapterView<?> parent, View view, int pos, long id) -> handleRowTap(pos));
        hexListView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) {}
            @Override public void onScroll(AbsListView view, int first, int visible, int total) {
                if (reader != null && total > 0) {
                    topVisibleOffset = (long) first * HexAdapter.BYTES_PER_ROW;
                    offsetStatusText.setText(String.format(Locale.US, "Offset: 0x%08X (%d)", topVisibleOffset, topVisibleOffset));
                }
            }
        });
        hexScrollView.addView(hexListView, new FrameLayout.LayoutParams(computeRowWidthPx(), ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(hexScrollView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private Button makeButton(String label, int bgColor, View.OnClickListener listener) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btn.setTextColor(0xFFFFFFFF);
        btn.setBackgroundColor(bgColor);
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setPadding(dp(12), dp(6), dp(12), dp(6));
        btn.setOnClickListener(listener);
        return btn;
    }

    private void addWithLeftMargin(LinearLayout parent, View child, int marginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(marginDp);
        parent.addView(child, lp);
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
                loadingText.setText(msg);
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
        lastSearchPattern = null;
        lastMatchOffset = -1L;
        currentDisplayName = displayName;
        try {
            reader = new PagedFileReader(cachedFile);
            int rowWidth = computeRowWidthPx();
            hexAdapter = new HexAdapter(this, reader, patchSession, rowWidth);
            hexListView.setLayoutParams(new FrameLayout.LayoutParams(rowWidth, ViewGroup.LayoutParams.MATCH_PARENT));
            hexListView.setAdapter(hexAdapter);
            emptyText.setVisibility(View.GONE);
            hexScrollView.setVisibility(View.VISIBLE);
            topVisibleOffset = 0L;
            offsetStatusText.setText("Offset: 0x00000000 (0)");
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
        hexListView.setSelection(row);
        refreshHeaderInfo();
        updateActionStates();
    }

    private void saveToUri(Uri destUri) {
        if (reader == null) return;
        setBusy(true, "Creating backup & saving...");
        saveManager.saveWithBackupAsync(this, reader.getFile(), currentDisplayName, destUri,
                patchSession.snapshotEdits(), new FileSaveManager.Callback() {
                    @Override public void onProgress(String status) { if (!isFinished()) loadingText.setText(status); }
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

    private void promptSearch() {
        if (reader == null || reader.getFileSize() <= 0) return;
        HexDialogs.showSearchDialog(this, lastSearchQuery, lastSearchHexMode, lastSearchIgnoreCase, (q, hexMode, ignoreCase) -> {
            byte[] pat = hexMode ? PagedFileSearcher.parseHexPattern(q) : PagedFileSearcher.parseTextPattern(q);
            if (pat == null) { toast(hexMode ? "Invalid hex pattern (e.g. 7F 45 4C 46)" : "Enter search text"); return; }
            lastSearchQuery = q;
            lastSearchHexMode = hexMode;
            lastSearchIgnoreCase = ignoreCase;
            lastSearchPattern = pat;
            lastMatchOffset = -1L;
            runSearchFrom(0L);
        });
    }

    private void findNext() {
        if (lastSearchPattern == null) { promptSearch(); return; }
        long start = (lastMatchOffset >= 0) ? (lastMatchOffset + 1L) : topVisibleOffset;
        runSearchFrom(start);
    }

    private void runSearchFrom(long startOffset) {
        if (reader == null || lastSearchPattern == null) return;
        setBusy(true, "Searching...");
        searcher.searchAsync(reader.getFile(), startOffset, lastSearchPattern,
                !lastSearchHexMode && lastSearchIgnoreCase, patchSession.snapshotEdits(),
                new PagedFileSearcher.Callback() {
                    @Override public void onProgress(long scanned, long total) {
                        if (!isFinished()) loadingText.setText("Searching: " + HexLineFormatter.formatSize(scanned) + " / " + HexLineFormatter.formatSize(total));
                    }
                    @Override public void onFound(long matchOffset, int matchLength) {
                        if (isFinished()) return;
                        setBusy(false, "");
                        lastMatchOffset = matchOffset;
                        jumpToOffset(matchOffset, matchOffset, matchLength);
                        updateActionStates();
                    }
                    @Override public void onNotFound() {
                        if (isFinished()) return;
                        setBusy(false, "");
                        toast("Pattern not found.");
                    }
                    @Override public void onError(String message) {
                        if (isFinished()) return;
                        setBusy(false, "");
                        toast(message);
                    }
                });
    }

    private void jumpToOffset(long offset, long matchStart, int matchLen) {
        if (reader == null || offset < 0 || offset >= reader.getFileSize()) { toast("Offset out of range"); return; }
        int row = (int) Math.min(offset / HexAdapter.BYTES_PER_ROW, Integer.MAX_VALUE);
        hexAdapter.setSearchHighlight(matchStart, matchLen);
        hexAdapter.setHighlightedRow(row);
        hexListView.setSelection(row);
        offsetStatusText.setText(String.format(Locale.US, "Offset: 0x%08X (%d)", offset, offset));
    }

    private void refreshHeaderInfo() {
        if (reader == null) return;
        String base = currentDisplayName + " • " + HexLineFormatter.formatSize(reader.getFileSize());
        int dirty = patchSession.getDirtyByteCount();
        fileInfoText.setText(dirty > 0 ? base + " • " + dirty + " edited" : base);
        fileInfoText.setTextColor(dirty > 0 ? 0xFFFFB86C : 0xFFE6EDF3);
    }

    private void updateActionStates() {
        boolean hasFile = (reader != null && reader.getFileSize() > 0);
        saveButton.setEnabled(reader != null);
        goToButton.setEnabled(hasFile);
        searchButton.setEnabled(hasFile);
        nextButton.setEnabled(hasFile && lastSearchPattern != null);
        undoButton.setEnabled(patchSession.canUndo());
        undoButton.setText(patchSession.canUndo() ? "Undo (" + patchSession.getUndoCount() + ")" : "Undo");
    }

    private void setBusy(boolean busy, String msg) {
        loadingBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        loadingText.setText(msg);
        openButton.setEnabled(!busy);
        if (busy) { saveButton.setEnabled(false); searchButton.setEnabled(false); nextButton.setEnabled(false); }
        else updateActionStates();
    }

    private static String buildPatchedName(String name) {
        int dot = name.lastIndexOf('.');
        return (dot > 0) ? name.substring(0, dot) + "_patched" + name.substring(dot) : name + "_patched";
    }

    private int computeRowWidthPx() {
        Paint paint = new Paint();
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, getResources().getDisplayMetrics()));
        int measured = (int) Math.ceil(paint.measureText("0000000000  00 00 00 00 00 00 00 00  00 00 00 00 00 00 00 00  |................|")) + dp(28);
        return Math.max(getResources().getDisplayMetrics().widthPixels, measured);
    }

    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }
    private boolean isFinished() { return isFinishing() || isDestroyed(); }
    private void toast(String msg) { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); }
    private void closeReader() { if (reader != null) { reader.close(); reader = null; } }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        copier.shutdown();
        saveManager.shutdown();
        searcher.shutdown();
        closeReader();
    }
}
