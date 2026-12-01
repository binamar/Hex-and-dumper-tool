package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class StringsDialog {

    public interface MinLenListener {
        void onMinLenSelected(int minLength);
    }

    public interface Listener {
        void onJumpRequested(ExtractedString item);
        void onBookmarkRequested(ExtractedString item);
        void onRescanRequested();
        void onExportTxtRequested();
    }

    private StringsDialog() {
    }

    public static void promptMinLength(Context context, int currentMin, final MinLenListener listener) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 4));

        TextView msg = new TextView(context);
        msg.setText("Extract printable ASCII and UTF-16LE strings.\nSelect minimum string length:");
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        box.addView(msg, matchWrap());

        RadioGroup group = new RadioGroup(context);
        group.setOrientation(RadioGroup.HORIZONTAL);
        group.setPadding(0, dp(context, 8), 0, 0);
        final RadioButton r4 = makeRadio(context, "4 chars");
        final RadioButton r6 = makeRadio(context, "6 chars");
        final RadioButton r8 = makeRadio(context, "8 chars");
        group.addView(r4);
        group.addView(r6);
        group.addView(r8);
        if (currentMin == 8) r8.setChecked(true);
        else if (currentMin == 6) r6.setChecked(true);
        else r4.setChecked(true);
        box.addView(group, matchWrap());

        new AlertDialog.Builder(context)
                .setTitle("Strings Extractor")
                .setView(box)
                .setPositiveButton("Scan", (d, w) -> listener.onMinLenSelected(
                        r8.isChecked() ? 8 : (r6.isChecked() ? 6 : 4)
                ))
                .setNegativeButton("Cancel", null)
                .show();
    }

    public static void show(
            final Context context,
            final StringsScanResult result,
            final Listener listener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 8));

        TextView header = new TextView(context);
        header.setTypeface(Typeface.MONOSPACE);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        header.setText(String.format(
                Locale.US,
                "Found %,d strings (min %d • ASCII + UTF-16LE)",
                result.totalCount, result.minLength
        ));
        root.addView(header, matchWrap());

        if (result.totalCount > result.previewItems.size()) {
            TextView capNote = new TextView(context);
            capNote.setBackgroundColor(0xFF4B2B14);
            capNote.setTextColor(0xFFFFB86C);
            capNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            capNote.setPadding(dp(context, 8), dp(context, 5), dp(context, 8), dp(context, 5));
            capNote.setText(String.format(
                    Locale.US,
                    "Showing first %,d in list to save RAM. Export .txt saves all %,d.",
                    result.previewItems.size(), result.totalCount
            ));
            LinearLayout.LayoutParams cLp = matchWrap();
            cLp.topMargin = dp(context, 4);
            root.addView(capNote, cLp);
        }

        LinearLayout actionRow = new LinearLayout(context);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setPadding(0, dp(context, 6), 0, dp(context, 4));
        Button exportBtn = makeBtn(context, "Export .txt", 0xFF1F6FEB);
        exportBtn.setEnabled(result.totalCount > 0);
        Button rescanBtn = makeBtn(context, "Rescan (4/6/8)", 0xFF30363D);
        actionRow.addView(exportBtn);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.leftMargin = dp(context, 8);
        actionRow.addView(rescanBtn, rLp);
        root.addView(actionRow, matchWrap());

        EditText searchInput = new EditText(context);
        searchInput.setHint("Search extracted strings...");
        searchInput.setSingleLine(true);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        root.addView(searchInput, matchWrap());

        final SearchFilterCriteria filterCriteria = new SearchFilterCriteria();
        final TextView countView = new TextView(context);
        countView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        countView.setTextColor(0xFF8B949E);

        final ListView listView = new ListView(context);
        listView.setFastScrollEnabled(true);

        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("Extracted Strings")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();

        final StringsAdapter adapter = new StringsAdapter(context, result.previewItems, filterCriteria, countView,
                new StringsAdapter.RowAction() {
                    @Override public void onJump(ExtractedString item) {
                        dialog.dismiss();
                        listener.onJumpRequested(item);
                    }
                    @Override public void onBookmark(ExtractedString item) {
                        listener.onBookmarkRequested(item);
                    }
                });
        SearchFilterBar filterBar = new SearchFilterBar(context, filterCriteria, adapter::refilter);
        root.addView(filterBar.root, matchWrap());
        root.addView(countView, matchWrap());
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 285)));
        listView.setAdapter(adapter);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { adapter.filter(s.toString()); }
        });
        exportBtn.setOnClickListener(v -> listener.onExportTxtRequested());
        rescanBtn.setOnClickListener(v -> {
            dialog.dismiss();
            listener.onRescanRequested();
        });
        dialog.show();
    }

    private static final class StringsAdapter extends BaseAdapter {
        interface RowAction {
            void onJump(ExtractedString item);
            void onBookmark(ExtractedString item);
        }

        private final Context context;
        private final List<ExtractedString> all;
        private final List<ExtractedString> filtered = new ArrayList<>();
        private final SearchFilterCriteria criteria;
        private final TextView countView;
        private final RowAction action;
        private String currentQuery = "";

        StringsAdapter(Context context, List<ExtractedString> all, SearchFilterCriteria criteria,
                       TextView countView, RowAction action) {
            this.context = context;
            this.all = all;
            this.criteria = criteria;
            this.countView = countView;
            this.action = action;
            filter("");
        }

        void refilter() {
            filter(currentQuery);
        }

        void filter(String query) {
            currentQuery = (query == null) ? "" : query;
            String needle = currentQuery.trim().toLowerCase(Locale.US);
            filtered.clear();
            for (ExtractedString item : all) {
                boolean matchesQuery = needle.isEmpty() || item.text.toLowerCase(Locale.US).contains(needle);
                boolean isNum = SearchFilterCriteria.isNumericToken(item.text);
                if (matchesQuery && criteria.matches(item.offset, item.text.length(), isNum, !isNum, item.text)) {
                    filtered.add(item);
                }
            }
            countView.setText(String.format(Locale.US, "Shown: %,d / %,d", filtered.size(), all.size()));
            notifyDataSetChanged();
        }

        @Override public int getCount() { return filtered.size(); }
        @Override public Object getItem(int pos) { return filtered.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            LinearLayout row;
            TextView tv;
            Button bmBtn;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                tv = (TextView) row.getChildAt(0);
                bmBtn = (Button) row.getChildAt(1);
            } else {
                row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(context, 4), dp(context, 6), dp(context, 4), dp(context, 6));
                tv = new TextView(context);
                tv.setTypeface(Typeface.MONOSPACE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                tv.setTextColor(0xFFE6EDF3);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                bmBtn = makeBtn(context, "Mark", 0xFF30363D);
                bmBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                row.addView(bmBtn);
            }
            final ExtractedString item = filtered.get(pos);
            String preview = item.text.length() > 140 ? item.text.substring(0, 140) + "..." : item.text;
            tv.setText(String.format(Locale.US, "0x%08X [%s]\n%s", item.offset, item.encoding, preview));
            tv.setOnClickListener(v -> action.onJump(item));
            bmBtn.setOnClickListener(v -> action.onBookmark(item));
            return row;
        }
    }

    private static RadioButton makeRadio(Context c, String label) {
        RadioButton rb = new RadioButton(c);
        rb.setText(label);
        rb.setPadding(0, 0, dp(c, 12), 0);
        return rb;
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
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6));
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
