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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SearchResultsDialog {

    public interface Listener {
        void onJumpToMatch(SearchMatchItem item);
        void onNewSearch();
    }

    private SearchResultsDialog() {
    }

    public static void show(
            final Context context,
            final SearchAllEngine.Result result,
            final SearchFilterCriteria criteria,
            final Listener listener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 8));

        TextView header = new TextView(context);
        header.setTypeface(Typeface.MONOSPACE);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        header.setText(String.format(Locale.US, "Query: %s • Raw matches: %,d", result.query, result.items.size()));
        root.addView(header, matchWrap());

        if (result.truncated) {
            TextView cap = new TextView(context);
            cap.setBackgroundColor(0xFF4B2B14);
            cap.setTextColor(0xFFFFB86C);
            cap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            cap.setPadding(dp(context, 8), dp(context, 5), dp(context, 8), dp(context, 5));
            cap.setText("Capped at 2,000 matches. Narrow query or filter results.");
            LinearLayout.LayoutParams cLp = matchWrap();
            cLp.topMargin = dp(context, 4);
            root.addView(cap, cLp);
        }

        final TextView countView = new TextView(context);
        countView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        countView.setTextColor(0xFF8B949E);

        final TextView emptyView = new TextView(context);
        emptyView.setText("No matches match the active filters.");
        emptyView.setTextColor(0xFF8B949E);
        emptyView.setPadding(0, dp(context, 12), 0, dp(context, 12));

        final MatchAdapter adapter = new MatchAdapter(context, result.items, criteria, countView, emptyView);
        SearchFilterBar filterBar = new SearchFilterBar(context, criteria, adapter::applyFilter);
        root.addView(filterBar.root, matchWrap());
        root.addView(countView, matchWrap());
        root.addView(emptyView, matchWrap());

        ListView listView = new ListView(context);
        listView.setFastScrollEnabled(true);
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 300)));

        Button newSearchBtn = new Button(context);
        newSearchBtn.setText("New Search");
        newSearchBtn.setAllCaps(false);
        newSearchBtn.setTextColor(0xFFFFFFFF);
        newSearchBtn.setBackgroundColor(0xFF30363D);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.topMargin = dp(context, 6);
        root.addView(newSearchBtn, nLp);

        final AlertDialog dlg = new AlertDialog.Builder(context)
                .setTitle("Search Results")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();

        listView.setOnItemClickListener((parent, view, pos, id) -> {
            SearchMatchItem item = adapter.getFilteredItem(pos);
            if (item != null) {
                dlg.dismiss();
                listener.onJumpToMatch(item);
            }
        });
        newSearchBtn.setOnClickListener(v -> {
            dlg.dismiss();
            listener.onNewSearch();
        });
        adapter.applyFilter();
        dlg.show();
    }

    private static final class MatchAdapter extends BaseAdapter {
        private final Context context;
        private final List<SearchMatchItem> all;
        private final List<SearchMatchItem> filtered = new ArrayList<>();
        private final SearchFilterCriteria criteria;
        private final TextView countView;
        private final TextView emptyView;

        MatchAdapter(
                Context context,
                List<SearchMatchItem> all,
                SearchFilterCriteria criteria,
                TextView countView,
                TextView emptyView
        ) {
            this.context = context;
            this.all = all;
            this.criteria = criteria;
            this.countView = countView;
            this.emptyView = emptyView;
        }

        void applyFilter() {
            filtered.clear();
            for (SearchMatchItem item : all) {
                if (criteria.matches(item.offset, item.spanLength, item.isNumber, item.isText, item.searchableText())) {
                    filtered.add(item);
                }
            }
            countView.setText(String.format(Locale.US, "Shown: %,d / %,d", filtered.size(), all.size()));
            emptyView.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
            notifyDataSetChanged();
        }

        SearchMatchItem getFilteredItem(int pos) {
            return (pos >= 0 && pos < filtered.size()) ? filtered.get(pos) : null;
        }

        @Override public int getCount() { return filtered.size(); }
        @Override public Object getItem(int pos) { return filtered.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            TextView tv = (convertView instanceof TextView) ? (TextView) convertView : new TextView(context);
            if (convertView == null) {
                tv.setTypeface(Typeface.MONOSPACE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                tv.setTextColor(0xFFE6EDF3);
                tv.setPadding(dp(context, 6), dp(context, 7), dp(context, 6), dp(context, 7));
            }
            SearchMatchItem m = filtered.get(pos);
            String kind = m.isNumber && !m.isText ? "NUM" : "TEXT";
            tv.setText(String.format(Locale.US, "0x%08X [%s, len %d]\n%s  (%s)",
                    m.offset, kind, m.spanLength, m.textPreview, m.hexPreview));
            return tv;
        }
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
