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

import java.util.Locale;

public final class PatchImportSummaryDialog {

    private PatchImportSummaryDialog() {
    }

    public static void show(final Context context, final PatchImportResult result) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 16);
        root.setPadding(pad, dp(context, 12), pad, dp(context, 12));
        scroll.addView(root);

        int applied = result.verifiedPatches.size();
        int skipped = result.skippedReasons.size();

        final StringBuilder report = new StringBuilder();
        report.append(String.format(Locale.US, "Applied: %d  |  Skipped: %d\n", applied, skipped));
        if (!result.sourceFileName.isEmpty() || result.sourceFileSize >= 0) {
            report.append("Patch source: ")
                    .append(result.sourceFileName.isEmpty() ? "(unnamed)" : result.sourceFileName);
            if (result.sourceFileSize >= 0) {
                report.append(" (").append(HexLineFormatter.formatSize(result.sourceFileSize)).append(")");
            }
            report.append("\n");
        }
        if (result.sourceFileSize >= 0 && result.sourceFileSize != result.targetFileSize) {
            report.append(String.format(
                    Locale.US,
                    "Note: Target size (%s) differs from source size (%s).\n",
                    HexLineFormatter.formatSize(result.targetFileSize),
                    HexLineFormatter.formatSize(result.sourceFileSize)
            ));
        }

        if (skipped > 0) {
            report.append("\nSkipped patches:\n");
            int limit = Math.min(skipped, 200);
            for (int i = 0; i < limit; i++) {
                report.append("• ").append(result.skippedReasons.get(i)).append("\n");
            }
            if (skipped > limit) {
                report.append("... and ").append(skipped - limit).append(" more skipped.\n");
            }
        } else if (applied > 0) {
            report.append("\nAll patches matched old bytes and were applied to pending changes.");
        }

        TextView body = new TextView(context);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        body.setTextColor(0xFFE6EDF3);
        body.setTextIsSelectable(true);
        body.setText(report.toString());
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        new AlertDialog.Builder(context)
                .setTitle("JSON Patch Import Summary")
                .setView(scroll)
                .setPositiveButton("OK", null)
                .setNeutralButton("Copy Report", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("BinLab Import Report", report.toString()));
                        Toast.makeText(context, "Report copied", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()
        );
    }
}
