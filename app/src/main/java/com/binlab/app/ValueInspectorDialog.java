package com.binlab.app;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class ValueInspectorDialog {

    public interface OffsetNavListener {
        void onStepOffset(long newOffset, int selectedBytes);
    }

    public static final class Handle {
        private final Context context;
        private final long fileSize;
        private final CharTable activeTable;
        private final TextView reportView;
        private final Button[] lenButtons;
        private final Button prevBtn;
        private final Button nextBtn;
        private long offset;
        private byte[] buffer;
        private int selectedCount;
        private String currentText = "";

        Handle(Context context, long fileSize, CharTable activeTable,
               TextView reportView, Button[] lenButtons, Button prevBtn, Button nextBtn) {
            this.context = context;
            this.fileSize = fileSize;
            this.activeTable = activeTable;
            this.reportView = reportView;
            this.lenButtons = lenButtons;
            this.prevBtn = prevBtn;
            this.nextBtn = nextBtn;
        }

        public void updateData(long offset, byte[] data, int count) {
            this.offset = offset;
            this.buffer = data;
            int maxAvail = (data != null) ? Math.min(8, data.length) : 1;
            this.selectedCount = Math.max(1, Math.min(count, maxAvail));
            render();
        }

        void selectLength(int count) {
            if (buffer == null || count < 1 || count > buffer.length) return;
            selectedCount = count;
            render();
        }

        private void render() {
            for (int i = 0; i < 8; i++) {
                int len = i + 1;
                boolean avail = (buffer != null && len <= buffer.length);
                lenButtons[i].setEnabled(avail);
                lenButtons[i].setBackgroundColor(len == selectedCount ? 0xFF1F6FEB : (avail ? 0xFF30363D : 0xFF161B22));
            }
            prevBtn.setEnabled(offset > 0);
            nextBtn.setEnabled(offset + 1 < fileSize);
            ValueInspector.Report report = ValueInspector.inspect(buffer, selectedCount, activeTable);
            currentText = ValueInspector.formatFullText(offset, report);
            reportView.setText(currentText);
        }
    }

    private ValueInspectorDialog() {
    }

    public static Handle show(
            final Context context,
            final long fileSize,
            final long initialOffset,
            final byte[] initialData,
            final int initialBytes,
            final CharTable activeTable,
            final OffsetNavListener navListener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 8));

        LinearLayout navRow = new LinearLayout(context);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView lenLabel = new TextView(context);
        lenLabel.setText("Bytes (1-8):");
        lenLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        lenLabel.setTextColor(0xFF8B949E);
        navRow.addView(lenLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button prevBtn = makeBtn(context, "-1 B", 0xFF30363D);
        Button nextBtn = makeBtn(context, "+1 B", 0xFF30363D);
        navRow.addView(prevBtn);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.leftMargin = dp(context, 6);
        navRow.addView(nextBtn, nLp);
        root.addView(navRow, matchWrap());

        LinearLayout lenRow = new LinearLayout(context);
        lenRow.setOrientation(LinearLayout.HORIZONTAL);
        lenRow.setPadding(0, dp(context, 6), 0, dp(context, 8));
        Button[] lenButtons = new Button[8];
        for (int i = 0; i < 8; i++) {
            Button b = makeBtn(context, String.valueOf(i + 1), 0xFF30363D);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(context, 4);
            lenButtons[i] = b;
            lenRow.addView(b, lp);
        }
        root.addView(lenRow, matchWrap());

        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(0xFF0D1117);
        TextView reportView = new TextView(context);
        reportView.setTypeface(Typeface.MONOSPACE);
        reportView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        reportView.setTextColor(0xFFE6EDF3);
        reportView.setTextIsSelectable(true);
        reportView.setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8));
        scroll.addView(reportView);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 310)));

        final Handle handle = new Handle(context, fileSize, activeTable, reportView, lenButtons, prevBtn, nextBtn);
        handle.updateData(initialOffset, initialData, initialBytes);

        for (int i = 0; i < 8; i++) {
            final int count = i + 1;
            lenButtons[i].setOnClickListener(v -> handle.selectLength(count));
        }
        prevBtn.setOnClickListener(v -> {
            if (handle.offset > 0) navListener.onStepOffset(handle.offset - 1L, handle.selectedCount);
        });
        nextBtn.setOnClickListener(v -> {
            if (handle.offset + 1L < fileSize) navListener.onStepOffset(handle.offset + 1L, handle.selectedCount);
        });

        new AlertDialog.Builder(context)
                .setTitle("Value Inspector")
                .setView(root)
                .setNeutralButton("Copy", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("BinLab Inspector", handle.currentText));
                        Toast.makeText(context, "Inspector values copied.", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
        return handle;
    }

    private static Button makeBtn(Context c, String label, int bg) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(c, 8), dp(c, 6), dp(c, 8), dp(c, 6));
        return b;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
