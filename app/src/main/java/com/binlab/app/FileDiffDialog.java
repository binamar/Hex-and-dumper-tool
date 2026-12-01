package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

public final class FileDiffDialog {

    public interface Listener {
        void onJumpToRange(DiffRange range);
        void onSaveAsPatchList();
        void onPickNewDiff();
    }

    private FileDiffDialog() {
    }

    public static void show(
            final Context context,
            final FileDiffResult result,
            final Listener listener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 14);
        root.setPadding(pad, dp(context, 10), pad, dp(context, 8));

        TextView summary = new TextView(context);
        summary.setTypeface(Typeface.MONOSPACE);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        summary.setTextColor(0xFFE6EDF3);
        StringBuilder sb = new StringBuilder();
        sb.append("Orig: ").append(result.origName)
                .append(" (").append(HexLineFormatter.formatSize(result.origSize)).append(")\n");
        sb.append("New : ").append(result.patchedName)
                .append(" (").append(HexLineFormatter.formatSize(result.patchedSize)).append(")\n");
        sb.append(String.format(
                Locale.US,
                "Compared: %s • Ranges: %d • Diff bytes: %s",
                HexLineFormatter.formatSize(result.bytesCompared),
                result.ranges.size(),
                HexLineFormatter.formatSize(result.totalChangedBytes)
        ));
        if (result.origSize >= 0 && result.patchedSize >= 0 && result.origSize != result.patchedSize) {
            sb.append("\nNote: File sizes differ; only overlapping bytes were compared.");
        }
        summary.setText(sb.toString());
        root.addView(summary, matchWrap());

        if (result.truncated) {
            TextView truncBanner = new TextView(context);
            truncBanner.setBackgroundColor(0xFF4B2B14);
            truncBanner.setTextColor(0xFFFFB86C);
            truncBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            truncBanner.setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6));
            truncBanner.setText(String.format(
                    Locale.US,
                    "TRUNCATED: Results capped at %d changed ranges (stopped at 0x%X).",
                    FileDiffEngine.MAX_RANGES, result.bytesCompared
            ));
            LinearLayout.LayoutParams tLp = matchWrap();
            tLp.topMargin = dp(context, 6);
            root.addView(truncBanner, tLp);
        }

        LinearLayout btnRow = new LinearLayout(context);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(context, 8), 0, dp(context, 6));
        Button saveJsonBtn = makeBarButton(context, "Save diff as patch list", 0xFF1F6FEB);
        saveJsonBtn.setEnabled(!result.ranges.isEmpty());
        Button newDiffBtn = makeBarButton(context, "New Diff", 0xFF30363D);
        btnRow.addView(saveJsonBtn);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        nLp.leftMargin = dp(context, 8);
        btnRow.addView(newDiffBtn, nLp);
        root.addView(btnRow, matchWrap());

        TextView emptyView = new TextView(context);
        emptyView.setText("Files are identical within the compared byte range.");
        emptyView.setTextColor(0xFF7EE787);
        emptyView.setPadding(0, dp(context, 16), 0, dp(context, 16));
        emptyView.setVisibility(result.ranges.isEmpty() ? View.VISIBLE : View.GONE);
        root.addView(emptyView, matchWrap());

        ListView listView = new ListView(context);
        listView.setFastScrollEnabled(true);
        listView.setVisibility(result.ranges.isEmpty() ? View.GONE : View.VISIBLE);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 320)
        ));

        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("File Diff Results")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();

        listView.setAdapter(new DiffRangeAdapter(context, result.ranges));
        listView.setOnItemClickListener((parent, view, pos, id) -> {
            dialog.dismiss();
            listener.onJumpToRange(result.ranges.get(pos));
        });
        saveJsonBtn.setOnClickListener(v -> listener.onSaveAsPatchList());
        newDiffBtn.setOnClickListener(v -> {
            dialog.dismiss();
            listener.onPickNewDiff();
        });

        dialog.show();
    }

    private static final class DiffRangeAdapter extends BaseAdapter {
        private final Context context;
        private final List<DiffRange> ranges;

        DiffRangeAdapter(Context context, List<DiffRange> ranges) {
            this.context = context;
            this.ranges = ranges;
        }

        @Override public int getCount() { return ranges.size(); }
        @Override public Object getItem(int pos) { return ranges.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            TextView tv;
            if (convertView instanceof TextView) {
                tv = (TextView) convertView;
            } else {
                tv = new TextView(context);
                tv.setTypeface(Typeface.MONOSPACE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                tv.setTextColor(0xFFE6EDF3);
                tv.setPadding(dp(context, 6), dp(context, 8), dp(context, 6), dp(context, 8));
            }
            DiffRange r = ranges.get(pos);
            StringBuilder row = new StringBuilder();
            row.append(String.format(Locale.US, "0x%08X  •  %d %s",
                    r.offset, r.length, r.length == 1 ? "byte" : "bytes"));
            row.append("\nOld: ").append(PatchRecord.formatSpacedHex(r.oldPreview, 8));
            row.append("\nNew: ").append(PatchRecord.formatSpacedHex(r.newPreview, 8));
            tv.setText(row.toString());
            return tv;
        }
    }

    private static Button makeBarButton(Context c, String label, int bg) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6));
        return b;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()
        );
    }
}
