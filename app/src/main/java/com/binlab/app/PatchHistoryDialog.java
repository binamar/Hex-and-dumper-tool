package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class PatchHistoryDialog {

    public interface Listener {
        void onJumpRequested(PatchRecord record);
        void onRevertSingleRequested(PatchRecord record, Runnable onListUpdated);
        void onRevertAllRequested(Runnable onListUpdated);
        void onExportJsonRequested();
        void onImportJsonRequested();
    }

    private PatchHistoryDialog() {
    }

    public static void show(
            final Context context,
            final String fileName,
            final List<PatchRecord> records,
            final Listener listener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 14);
        root.setPadding(pad, dp(context, 10), pad, dp(context, 8));

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        final TextView headerView = new TextView(context);
        headerView.setTypeface(Typeface.MONOSPACE);
        headerView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        topRow.addView(headerView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Button revertAllBtn = new Button(context);
        revertAllBtn.setText("Revert All");
        revertAllBtn.setAllCaps(false);
        revertAllBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        revertAllBtn.setTextColor(0xFFFFFFFF);
        revertAllBtn.setBackgroundColor(0xFFB62324);
        revertAllBtn.setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6));
        topRow.addView(revertAllBtn);
        root.addView(topRow, matchWrap());

        LinearLayout jsonRow = new LinearLayout(context);
        jsonRow.setOrientation(LinearLayout.HORIZONTAL);
        jsonRow.setPadding(0, dp(context, 6), 0, dp(context, 4));
        final Button exportJsonBtn = makeBarButton(context, "Export JSON", 0xFF1F6FEB);
        final Button importJsonBtn = makeBarButton(context, "Import JSON", 0xFF238636);
        jsonRow.addView(exportJsonBtn);
        LinearLayout.LayoutParams impLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        impLp.leftMargin = dp(context, 8);
        jsonRow.addView(importJsonBtn, impLp);
        root.addView(jsonRow, matchWrap());

        final TextView emptyView = new TextView(context);
        emptyView.setText("No patches recorded for this file yet.");
        emptyView.setTextColor(0xFF8B949E);
        emptyView.setPadding(0, dp(context, 16), 0, dp(context, 16));
        root.addView(emptyView, matchWrap());

        final ListView listView = new ListView(context);
        listView.setFastScrollEnabled(true);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 320)
        ));

        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("Patch History")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();

        final HistoryAdapter[] adapterHolder = new HistoryAdapter[1];
        final Runnable refreshUi = () -> {
            int count = records.size();
            headerView.setText(String.format(
                    Locale.US, "%s\nRecorded patches: %d", fileName, count
            ));
            boolean hasItems = count > 0;
            revertAllBtn.setEnabled(hasItems);
            exportJsonBtn.setEnabled(hasItems);
            emptyView.setVisibility(hasItems ? View.GONE : View.VISIBLE);
            listView.setVisibility(hasItems ? View.VISIBLE : View.GONE);
            if (adapterHolder[0] != null) {
                adapterHolder[0].syncFrom(records);
            }
        };

        exportJsonBtn.setOnClickListener(v -> { dialog.dismiss(); listener.onExportJsonRequested(); });
        importJsonBtn.setOnClickListener(v -> { dialog.dismiss(); listener.onImportJsonRequested(); });

        adapterHolder[0] = new HistoryAdapter(context, records, new HistoryAdapter.ItemAction() {
            @Override
            public void onTap(PatchRecord record) {
                dialog.dismiss();
                listener.onJumpRequested(record);
            }

            @Override
            public void onRevert(PatchRecord record) {
                listener.onRevertSingleRequested(record, refreshUi);
            }
        });
        listView.setAdapter(adapterHolder[0]);
        refreshUi.run();

        revertAllBtn.setOnClickListener(v -> new AlertDialog.Builder(context)
                .setTitle("Revert All Patches")
                .setMessage("Revert all " + records.size() + " recorded patches in reverse order?")
                .setPositiveButton("Revert All", (d, w) -> listener.onRevertAllRequested(refreshUi))
                .setNegativeButton("Cancel", null)
                .show());

        dialog.show();
    }

    private static final class HistoryAdapter extends BaseAdapter {
        interface ItemAction {
            void onTap(PatchRecord record);
            void onRevert(PatchRecord record);
        }

        private final Context context;
        private final List<PatchRecord> displayList = new ArrayList<>();
        private final ItemAction action;
        private final SimpleDateFormat timeFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);

        HistoryAdapter(Context context, List<PatchRecord> source, ItemAction action) {
            this.context = context;
            this.action = action;
            syncFrom(source);
        }

        void syncFrom(List<PatchRecord> source) {
            displayList.clear();
            for (int i = source.size() - 1; i >= 0; i--) {
                displayList.add(source.get(i));
            }
            notifyDataSetChanged();
        }

        @Override public int getCount() { return displayList.size(); }
        @Override public Object getItem(int position) { return displayList.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row;
            TextView info;
            Button revBtn;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                info = (TextView) row.getChildAt(0);
                revBtn = (Button) row.getChildAt(1);
            } else {
                row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(context, 4), dp(context, 8), dp(context, 4), dp(context, 8));

                info = new TextView(context);
                info.setTypeface(Typeface.MONOSPACE);
                info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                info.setTextColor(0xFFE6EDF3);
                row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                revBtn = new Button(context);
                revBtn.setText("Revert");
                revBtn.setAllCaps(false);
                revBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                revBtn.setTextColor(0xFFFFFFFF);
                revBtn.setBackgroundColor(0xFF30363D);
                revBtn.setMinHeight(0);
                revBtn.setMinimumHeight(0);
                revBtn.setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5));
                row.addView(revBtn);
            }

            final PatchRecord rec = displayList.get(position);
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.US, "0x%08X (%d B) • %s",
                    rec.offset, rec.newBytes.length, timeFormat.format(new Date(rec.timestampMs))));
            if (!rec.note.isEmpty()) {
                sb.append("\nNote: ").append(rec.note);
            }
            sb.append("\nOld: ").append(PatchRecord.formatSpacedHex(rec.oldBytes, 10));
            sb.append("\nNew: ").append(PatchRecord.formatSpacedHex(rec.newBytes, 10));
            info.setText(sb.toString());

            info.setOnClickListener(v -> action.onTap(rec));
            revBtn.setOnClickListener(v -> action.onRevert(rec));
            return row;
        }
    }

    private static Button makeBarButton(Context c, String label, int bgColor) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bgColor);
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
