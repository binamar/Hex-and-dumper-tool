package com.binlab.app;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

public final class MainUiLayout {

    public final LinearLayout root;
    public final TextView fileInfoText;
    public final TextView offsetStatusText;
    public final TextView emptyText;
    public final LinearLayout loadingBar;
    public final TextView loadingText;
    public final Button openButton;
    public final Button saveButton;
    public final Button goToButton;
    public final Button searchButton;
    public final Button nextButton;
    public final Button undoButton;
    public final Button historyButton;
    public final Button elfButton;
    public final Button metadataButton;
    public final Button bundleButton;
    public final Button diffButton;
    public final Button stringsButton;
    public final Button bookmarkAddButton;
    public final Button bookmarksButton;
    public final Button tableButton;
    public final Button relSearchButton;
    public final Button inspectButton;
    public final Button scriptButton;
    public final Button romToolsButton;
    public final HorizontalScrollView hexScrollView;
    public final ListView hexListView;

    public MainUiLayout(Context context) {
        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0D1117);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(0xFF161B22);
        header.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 6));

        TextView title = new TextView(context);
        title.setText("BinLab");
        title.setTextColor(0xFFE6EDF3);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        openButton = makeButton(context, "Open", 0xFF238636);
        header.addView(openButton);
        saveButton = makeButton(context, "Save", 0xFF1F6FEB);
        addWithLeftMargin(context, header, saveButton, 8);
        root.addView(header, matchWrap());

        HorizontalScrollView actionScroll = new HorizontalScrollView(context);
        actionScroll.setBackgroundColor(0xFF161B22);
        LinearLayout actionRow = new LinearLayout(context);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setPadding(dp(context, 12), dp(context, 2), dp(context, 12), dp(context, 8));

        goToButton = makeButton(context, "Go To", 0xFF21262D);
        searchButton = makeButton(context, "Search", 0xFF21262D);
        nextButton = makeButton(context, "Next", 0xFF21262D);
        undoButton = makeButton(context, "Undo", 0xFF21262D);
        historyButton = makeButton(context, "History", 0xFF21262D);
        elfButton = makeButton(context, "ELF/ARM64", 0xFF21262D);
        metadataButton = makeButton(context, "Metadata", 0xFF21262D);
        bundleButton = makeButton(context, "UnityFS", 0xFF21262D);
        diffButton = makeButton(context, "Diff", 0xFF21262D);
        stringsButton = makeButton(context, "Strings", 0xFF21262D);
        bookmarkAddButton = makeButton(context, "Bookmark", 0xFF21262D);
        bookmarksButton = makeButton(context, "Bookmarks", 0xFF21262D);
        tableButton = makeButton(context, "Table", 0xFF21262D);
        relSearchButton = makeButton(context, "RelSearch", 0xFF21262D);
        inspectButton = makeButton(context, "Inspect", 0xFF21262D);
        scriptButton = makeButton(context, "Script", 0xFF21262D);
        romToolsButton = makeButton(context, "ROM Tools", 0xFF21262D);
        actionRow.addView(goToButton);
        addWithLeftMargin(context, actionRow, searchButton, 6);
        addWithLeftMargin(context, actionRow, nextButton, 6);
        addWithLeftMargin(context, actionRow, relSearchButton, 6);
        addWithLeftMargin(context, actionRow, inspectButton, 6);
        addWithLeftMargin(context, actionRow, scriptButton, 6);
        addWithLeftMargin(context, actionRow, romToolsButton, 6);
        addWithLeftMargin(context, actionRow, undoButton, 6);
        addWithLeftMargin(context, actionRow, historyButton, 6);
        addWithLeftMargin(context, actionRow, elfButton, 6);
        addWithLeftMargin(context, actionRow, metadataButton, 6);
        addWithLeftMargin(context, actionRow, bundleButton, 6);
        addWithLeftMargin(context, actionRow, diffButton, 6);
        addWithLeftMargin(context, actionRow, stringsButton, 6);
        addWithLeftMargin(context, actionRow, tableButton, 6);
        addWithLeftMargin(context, actionRow, bookmarkAddButton, 6);
        addWithLeftMargin(context, actionRow, bookmarksButton, 6);
        actionScroll.addView(actionRow);
        root.addView(actionScroll, matchWrap());

        LinearLayout infoBar = new LinearLayout(context);
        infoBar.setOrientation(LinearLayout.VERTICAL);
        infoBar.setBackgroundColor(0xFF161B22);
        infoBar.setPadding(dp(context, 12), 0, dp(context, 12), dp(context, 8));

        fileInfoText = new TextView(context);
        fileInfoText.setText("No file opened.");
        fileInfoText.setTextColor(0xFF8B949E);
        fileInfoText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        infoBar.addView(fileInfoText);

        offsetStatusText = new TextView(context);
        offsetStatusText.setText("Offset: —");
        offsetStatusText.setTextColor(0xFF58A6FF);
        offsetStatusText.setTypeface(Typeface.MONOSPACE);
        offsetStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        infoBar.addView(offsetStatusText);
        root.addView(infoBar, matchWrap());

        loadingBar = new LinearLayout(context);
        loadingBar.setOrientation(LinearLayout.HORIZONTAL);
        loadingBar.setGravity(Gravity.CENTER_VERTICAL);
        loadingBar.setBackgroundColor(0xFF1F242C);
        loadingBar.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8));
        loadingBar.setVisibility(View.GONE);
        loadingBar.addView(new ProgressBar(context));
        loadingText = new TextView(context);
        loadingText.setTextColor(0xFFE6EDF3);
        loadingText.setPadding(dp(context, 10), 0, 0, 0);
        loadingBar.addView(loadingText);
        root.addView(loadingBar, matchWrap());

        emptyText = new TextView(context);
        emptyText.setText("Tap Open to select a binary file (e.g. libil2cpp.so)");
        emptyText.setTextColor(0xFF8B949E);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        root.addView(emptyText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        hexScrollView = new HorizontalScrollView(context);
        hexScrollView.setFillViewport(true);
        hexScrollView.setVisibility(View.GONE);
        hexListView = new ListView(context);
        hexListView.setDivider(null);
        hexListView.setFastScrollEnabled(true);
        hexListView.setBackgroundColor(0xFF0D1117);
        hexScrollView.addView(hexListView, new FrameLayout.LayoutParams(
                computeRowWidthPx(context), ViewGroup.LayoutParams.MATCH_PARENT
        ));
        root.addView(hexScrollView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    public static int computeRowWidthPx(Context context) {
        Paint paint = new Paint();
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 12f, context.getResources().getDisplayMetrics()
        ));
        String sample = "0000000000  00 00 00 00 00 00 00 00  00 00 00 00 00 00 00 00  |................|";
        int measured = (int) Math.ceil(paint.measureText(sample)) + dp(context, 28);
        return Math.max(context.getResources().getDisplayMetrics().widthPixels, measured);
    }

    private static Button makeButton(Context context, String label, int bgColor) {
        Button btn = new Button(context);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btn.setTextColor(0xFFFFFFFF);
        btn.setBackgroundColor(bgColor);
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6));
        return btn;
    }

    private static void addWithLeftMargin(Context context, LinearLayout parent, View child, int marginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.leftMargin = dp(context, marginDp);
        parent.addView(child, lp);
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    public void setBusy(boolean busy, String msg) {
        loadingBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        loadingText.setText(msg);
        openButton.setEnabled(!busy);
        diffButton.setEnabled(!busy);
        tableButton.setEnabled(!busy);
        if (busy) {
            saveButton.setEnabled(false);
            searchButton.setEnabled(false);
            nextButton.setEnabled(false);
            historyButton.setEnabled(false);
            elfButton.setEnabled(false);
            metadataButton.setEnabled(false);
            bundleButton.setEnabled(false);
            stringsButton.setEnabled(false);
            relSearchButton.setEnabled(false);
            inspectButton.setEnabled(false);
            scriptButton.setEnabled(false);
            romToolsButton.setEnabled(false);
            bookmarkAddButton.setEnabled(false);
            bookmarksButton.setEnabled(false);
        }
    }

    public void updateHeaderInfo(String fileName, long fileSize, int dirtyCount) {
        String base = fileName + " • " + HexLineFormatter.formatSize(fileSize);
        String changes = dirtyCount + " unsaved " + (dirtyCount == 1 ? "change" : "changes");
        fileInfoText.setText(base + " • " + changes);
        fileInfoText.setTextColor(dirtyCount > 0 ? 0xFFFFB86C : 0xFFE6EDF3);
    }

    public void updateActionStates(
            boolean hasReader,
            boolean hasFile,
            boolean hasPattern,
            int historyCount,
            int bookmarkCount,
            boolean canUndo,
            int undoCount
    ) {
        saveButton.setEnabled(hasReader);
        goToButton.setEnabled(hasFile);
        searchButton.setEnabled(hasFile);
        nextButton.setEnabled(hasFile && hasPattern);
        relSearchButton.setEnabled(hasFile);
        inspectButton.setEnabled(hasFile);
        scriptButton.setEnabled(hasFile);
        romToolsButton.setEnabled(hasFile);
        historyButton.setEnabled(hasFile);
        historyButton.setText(historyCount > 0 ? "History (" + historyCount + ")" : "History");
        elfButton.setEnabled(hasFile);
        metadataButton.setEnabled(hasFile);
        bundleButton.setEnabled(hasFile);
        stringsButton.setEnabled(hasFile);
        bookmarkAddButton.setEnabled(hasFile);
        bookmarksButton.setEnabled(hasFile);
        bookmarksButton.setText(bookmarkCount > 0 ? "Bookmarks (" + bookmarkCount + ")" : "Bookmarks");
        undoButton.setEnabled(canUndo);
        undoButton.setText(canUndo ? "Undo (" + undoCount + ")" : "Undo");
    }

    private static int dp(Context context, int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, context.getResources().getDisplayMetrics()
        );
    }
}
