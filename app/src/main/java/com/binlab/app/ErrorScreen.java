package com.binlab.app;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class ErrorScreen {

    private ErrorScreen() {
    }

    public static void show(Context context, String title, String message) {
        show(context, title, message, null);
    }

    public static void show(final Context context, final String title, final String message, final String hint) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0D1117);
        int pad = dp(context, 16);
        root.setPadding(pad, dp(context, 12), pad, dp(context, 12));
        scroll.addView(root);

        TextView badge = new TextView(context);
        badge.setText("ERROR DETAILS");
        badge.setTextColor(0xFFFF7B72);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        root.addView(badge, matchWrap());

        final String safeMsg = (message == null || message.trim().isEmpty())
                ? "An unexpected error occurred."
                : message.trim();

        TextView msgView = new TextView(context);
        msgView.setText(safeMsg);
        msgView.setTextColor(0xFFE6EDF3);
        msgView.setTypeface(Typeface.MONOSPACE);
        msgView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        msgView.setPadding(0, dp(context, 8), 0, dp(context, 8));
        msgView.setTextIsSelectable(true);
        root.addView(msgView, matchWrap());

        if (hint != null && !hint.trim().isEmpty()) {
            TextView hintView = new TextView(context);
            hintView.setText("Tip: " + hint.trim());
            hintView.setTextColor(0xFF8B949E);
            hintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            hintView.setPadding(0, dp(context, 4), 0, 0);
            root.addView(hintView, matchWrap());
        }

        new AlertDialog.Builder(context)
                .setTitle(title != null ? title : "Error")
                .setView(scroll)
                .setPositiveButton("Close", null)
                .setNeutralButton("Copy Details", (d, w) -> copyToClipboard(context, title + ": " + safeMsg))
                .show();
    }

    private static void copyToClipboard(Context context, String text) {
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("BinLab Error", text));
            Toast.makeText(context, "Error copied to clipboard", Toast.LENGTH_SHORT).show();
        }
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private static int dp(Context context, int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, context.getResources().getDisplayMetrics()
        );
    }
}
