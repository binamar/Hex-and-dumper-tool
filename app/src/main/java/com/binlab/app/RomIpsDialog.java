package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

public final class RomIpsDialog {

    public interface Listener {
        void onExportIps();
        void onImportIps();
        void onApplyIpsToNewFile(IpsPatchEngine.IpsSummary summary);
        void onApplyIpsToSession(IpsPatchEngine.IpsSummary summary);
    }

    private RomIpsDialog() {}

    public static void showMenu(Context context, int pendingChanges, Listener listener) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 10));

        TextView note = new TextView(context);
        note.setText("Standard IPS format (.ips, up to 16 MB offsets; BPS not supported). Pending session edits: " + pendingChanges);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        note.setTextColor(0xFF8B949E);
        root.addView(note, matchWrap());

        Button exportBtn = makeBtn(context, "Export Working Edits as .ips", 0xFF238636);
        exportBtn.setEnabled(pendingChanges > 0);
        Button importBtn = makeBtn(context, "Import & Apply .ips File...", 0xFF1F6FEB);
        LinearLayout.LayoutParams lp1 = matchWrap(); lp1.topMargin = dp(context, 10);
        LinearLayout.LayoutParams lp2 = matchWrap(); lp2.topMargin = dp(context, 8);
        root.addView(exportBtn, lp1);
        root.addView(importBtn, lp2);

        final AlertDialog dlg = new AlertDialog.Builder(context).setTitle("IPS Patch Tool").setView(root)
                .setNegativeButton("Close", null).create();
        exportBtn.setOnClickListener(v -> { dlg.dismiss(); listener.onExportIps(); });
        importBtn.setOnClickListener(v -> { dlg.dismiss(); listener.onImportIps(); });
        dlg.show();
    }

    public static void showApplyPreview(
            Context context, IpsPatchEngine.IpsSummary summary, long currentFileSize, Listener listener
    ) {
        TextView tv = new TextView(context);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10));
        boolean expands = summary.maxEndOffset > currentFileSize;
        tv.setText(String.format(Locale.US,
                "Records: %d (RLE: %d)\nTotal Bytes Patched: %,d\nMax End Offset: 0x%X\nOutput Size: %s%s",
                summary.records.size(), summary.rleCount, summary.totalPatchedBytes, summary.maxEndOffset,
                HexLineFormatter.formatSize(Math.max(currentFileSize, summary.maxEndOffset)),
                expands ? "\n\n(Expands ROM beyond current file size — use Save NEW File)" : ""));

        AlertDialog.Builder b = new AlertDialog.Builder(context)
                .setTitle("IPS Patch Preview")
                .setView(tv)
                .setPositiveButton("Save Patched NEW File...", (d, w) -> listener.onApplyIpsToNewFile(summary))
                .setNegativeButton("Cancel", null);
        if (!expands && summary.totalPatchedBytes <= 8L * 1024L * 1024L) {
            b.setNeutralButton("Load into Session", (d, w) -> listener.onApplyIpsToSession(summary));
        }
        b.show();
    }

    private static Button makeBtn(Context c, String label, int bg) {
        Button b = new Button(c); b.setText(label); b.setAllCaps(false); b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg); b.setPadding(dp(c, 12), dp(c, 9), dp(c, 12), dp(c, 9));
        return b;
    }
    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
