package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.widget.TextView;

public final class RomChecksumDialog {

    public interface Listener {
        void onApplyToSession(RomChecksumFixer.ChecksumReport report);
        void onSaveFixedCopy(RomChecksumFixer.ChecksumReport report);
    }

    private RomChecksumDialog() {}

    public static void show(Context context, RomChecksumFixer.ChecksumReport report, Listener listener) {
        TextView tv = new TextView(context);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTextColor(0xFFE6EDF3);
        int pad = dp(context, 16);
        tv.setPadding(pad, dp(context, 10), pad, dp(context, 10));
        tv.setText(report.details);

        AlertDialog.Builder b = new AlertDialog.Builder(context)
                .setTitle("Header Checksum Fixer")
                .setView(tv)
                .setNegativeButton("Close", null);
        if (report.supported) {
            b.setNeutralButton("Patch Session", (d, w) -> listener.onApplyToSession(report));
            b.setPositiveButton("Save Fixed Copy...", (d, w) -> listener.onSaveFixedCopy(report));
        }
        b.show();
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
