package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MetadataViewerDialog {

    public interface ExportListener {
        void onExportRequested(MetadataDumper.DumpSummary summary);
    }

    public interface JumpListener {
        void onJumpToMetadataOffset(long offset);
    }

    private MetadataViewerDialog() {
    }

    public static void show(
            final Context context,
            final MetadataDumper.DumpSummary summary,
            final ExportListener exportListener,
            final JumpListener jumpListener
    ) {
        final MetadataSearchTask searchTask = new MetadataSearchTask();
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 14);
        root.setPadding(pad, dp(context, 10), pad, dp(context, 8));

        TextView headerView = new TextView(context);
        headerView.setTypeface(Typeface.MONOSPACE);
        headerView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        headerView.setText(String.format(
                Locale.US,
                "v%d | Types: %,d | Methods: %,d | Fields: %,d\nSaved: %s\nTap any method/class/field to jump in hex editor.",
                summary.version, summary.typeCount, summary.methodCount, summary.fieldCount,
                summary.dumpFile.getName()
        ));
        root.addView(headerView, matchWrap());

        LinearLayout searchRow = new LinearLayout(context);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setPadding(0, dp(context, 6), 0, dp(context, 4));

        final EditText searchInput = new EditText(context);
        searchInput.setHint("Search class, method, or field name...");
        searchInput.setSingleLine(true);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button clearBtn = new Button(context);
        clearBtn.setText("Clear");
        clearBtn.setAllCaps(false);
        searchRow.addView(clearBtn);
        root.addView(searchRow, matchWrap());

        final TextView statusView = new TextView(context);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        statusView.setTextColor(0xFF8B949E);
        statusView.setPadding(0, 0, 0, dp(context, 4));
        root.addView(statusView, matchWrap());

        final DumpLineAdapter adapter = new DumpLineAdapter(context);
        ListView listView = new ListView(context);
        listView.setDivider(null);
        listView.setFastScrollEnabled(true);
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 360)
        ));

        final Runnable runFilter = () -> {
            statusView.setText("Filtering...");
            searchTask.filterAsync(summary.dumpFile, searchInput.getText().toString(),
                    new MetadataSearchTask.Callback() {
                        @Override
                        public void onResult(List<String> lines, int totalMatched, boolean truncated) {
                            adapter.setLines(lines);
                            String msg = String.format(Locale.US, "Matches: %,d lines", totalMatched);
                            if (truncated) {
                                msg += " (showing first " + lines.size() + ")";
                            }
                            statusView.setText(msg);
                        }

                        @Override
                        public void onError(String message) {
                            statusView.setText(message);
                        }
                    });
        };

        clearBtn.setOnClickListener(v -> searchInput.setText(""));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                runFilter.run();
            }
        });

        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("Metadata Dump")
                .setView(root)
                .setPositiveButton("Save .txt", (d, w) -> exportListener.onExportRequested(summary))
                .setNegativeButton("Close", null)
                .create();
        listView.setOnItemClickListener((parent, view, position, id) -> {
            String line = (String) adapter.getItem(position);
            Long offset = parseMetaOffset(line);
            if (offset != null && jumpListener != null) {
                dialog.dismiss();
                jumpListener.onJumpToMetadataOffset(offset);
            }
        });
        dialog.setOnDismissListener(d -> searchTask.shutdown());
        dialog.show();
        runFilter.run();
    }

    private static Long parseMetaOffset(String line) {
        if (line == null) return null;
        int idx = line.lastIndexOf("// meta:0x");
        if (idx < 0) return null;
        String hex = line.substring(idx + 10).trim();
        try {
            return Long.parseLong(hex, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static final class DumpLineAdapter extends BaseAdapter {
        private final Context context;
        private List<String> lines = new ArrayList<>();

        DumpLineAdapter(Context context) {
            this.context = context;
        }

        void setLines(List<String> newLines) {
            this.lines = newLines;
            notifyDataSetChanged();
        }

        @Override public int getCount() { return lines.size(); }
        @Override public Object getItem(int position) { return lines.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView tv = (convertView instanceof TextView) ? (TextView) convertView : new TextView(context);
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            tv.setPadding(dp(context, 4), dp(context, 2), dp(context, 4), dp(context, 2));
            String line = lines.get(position);
            tv.setText(line);
            if (line.startsWith("class ")) {
                tv.setTextColor(0xFF58A6FF);
            } else if (line.startsWith("  method ")) {
                tv.setTextColor(0xFF7EE787);
            } else if (line.startsWith("  field ")) {
                tv.setTextColor(0xFFFFB86C);
            } else {
                tv.setTextColor(0xFFE6EDF3);
            }
            return tv;
        }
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
