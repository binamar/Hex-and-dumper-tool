package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class FileDiffSetupDialog {

    public interface Listener {
        void onPickOriginal();
        void onUseOpenOriginal();
        void onPickPatched();
        void onUseOpenPatched();
        void onCompare();
    }

    public static final class Handle {
        private final AlertDialog dialog;
        private final TextView origText;
        private final TextView patchedText;
        private final Button compareBtn;

        Handle(AlertDialog dialog, TextView origText, TextView patchedText, Button compareBtn) {
            this.dialog = dialog;
            this.origText = origText;
            this.patchedText = patchedText;
            this.compareBtn = compareBtn;
        }

        public void update(FileDiffEngine.StreamSource orig, FileDiffEngine.StreamSource patched) {
            if (!dialog.isShowing()) return;
            origText.setText(formatSource(orig, "Not selected"));
            origText.setTextColor(orig != null ? 0xFFE6EDF3 : 0xFF8B949E);
            patchedText.setText(formatSource(patched, "Not selected"));
            patchedText.setTextColor(patched != null ? 0xFFE6EDF3 : 0xFF8B949E);
            compareBtn.setEnabled(orig != null && patched != null);
        }

        public void dismiss() {
            if (dialog.isShowing()) dialog.dismiss();
        }
    }

    private FileDiffSetupDialog() {
    }

    public static Handle show(
            Context context,
            boolean hasOpenFile,
            FileDiffEngine.StreamSource orig,
            FileDiffEngine.StreamSource patched,
            final Listener listener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 16);
        root.setPadding(pad, dp(context, 12), pad, dp(context, 8));

        TextView origLabel = makeHeader(context, "1. Original File");
        TextView origValue = makeStatus(context);
        LinearLayout origRow = makePickerRow(context, "Pick Original", hasOpenFile,
                listener::onPickOriginal, listener::onUseOpenOriginal);
        root.addView(origLabel);
        root.addView(origValue);
        root.addView(origRow);

        TextView patchedLabel = makeHeader(context, "2. Patched File");
        patchedLabel.setPadding(0, dp(context, 12), 0, dp(context, 2));
        TextView patchedValue = makeStatus(context);
        LinearLayout patchedRow = makePickerRow(context, "Pick Patched", hasOpenFile,
                listener::onPickPatched, listener::onUseOpenPatched);
        root.addView(patchedLabel);
        root.addView(patchedValue);
        root.addView(patchedRow);

        final Button compareBtn = makeBtn(context, "Compare Files", 0xFF1F6FEB);
        LinearLayout.LayoutParams cmpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        cmpLp.topMargin = dp(context, 14);
        root.addView(compareBtn, cmpLp);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("File Diff (Paged Compare)")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();

        final Handle handle = new Handle(dialog, origValue, patchedValue, compareBtn);
        compareBtn.setOnClickListener(v -> {
            dialog.dismiss();
            listener.onCompare();
        });
        dialog.show();
        handle.update(orig, patched);
        return handle;
    }

    private static LinearLayout makePickerRow(
            Context c,
            String pickLabel,
            boolean hasOpen,
            Runnable onPick,
            Runnable onUseOpen
    ) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(c, 4), 0, 0);
        Button pickBtn = makeBtn(c, pickLabel, 0xFF30363D);
        pickBtn.setOnClickListener(v -> onPick.run());
        row.addView(pickBtn);
        if (hasOpen) {
            Button openBtn = makeBtn(c, "Use Open File", 0xFF238636);
            openBtn.setOnClickListener(v -> onUseOpen.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.leftMargin = dp(c, 8);
            row.addView(openBtn, lp);
        }
        return row;
    }

    private static String formatSource(FileDiffEngine.StreamSource src, String fallback) {
        if (src == null) return fallback;
        if (src.getKnownSize() >= 0) {
            return src.getName() + " (" + HexLineFormatter.formatSize(src.getKnownSize()) + ")";
        }
        return src.getName();
    }

    private static TextView makeHeader(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextColor(0xFF58A6FF);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        return tv;
    }

    private static TextView makeStatus(Context c) {
        TextView tv = new TextView(c);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setPadding(0, dp(c, 2), 0, dp(c, 2));
        return tv;
    }

    private static Button makeBtn(Context c, String label, int bg) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(c, 12), dp(c, 7), dp(c, 12), dp(c, 7));
        return b;
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()
        );
    }
}
