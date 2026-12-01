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
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

public final class RelativeSearchDialog {

    public interface WordListener {
        void onSearchWord(String word);
    }

    public interface ResultListener {
        void onJumpToMatch(RelativeMatch match);
        void onBuildTableFromMatch(RelativeMatch match);
        void onNewSearch();
    }

    private RelativeSearchDialog() {
    }

    public static void promptWord(Context context, String lastWord, final WordListener listener) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 4));

        TextView hint = new TextView(context);
        hint.setText("Find byte sequences matching relative character offsets (e.g. COIN).");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        box.addView(hint, matchWrap());

        final EditText input = new EditText(context);
        input.setHint("Word (2+ chars, e.g. COIN)");
        input.setSingleLine(true);
        if (lastWord != null) input.setText(lastWord);
        input.setSelection(input.getText().length());
        box.addView(input, matchWrap());

        new AlertDialog.Builder(context)
                .setTitle("Relative Search")
                .setView(box)
                .setPositiveButton("Search", (d, w) -> listener.onSearchWord(input.getText().toString()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    public static void showResults(
            final Context context,
            final RelativeSearchEngine.Result result,
            final ResultListener listener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 8));

        TextView header = new TextView(context);
        header.setTypeface(Typeface.MONOSPACE);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        header.setText(String.format(Locale.US, "Word: \"%s\" • Matches: %,d", result.word, result.matches.size()));
        root.addView(header, matchWrap());

        if (result.truncated) {
            TextView cap = new TextView(context);
            cap.setBackgroundColor(0xFF4B2B14);
            cap.setTextColor(0xFFFFB86C);
            cap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            cap.setPadding(dp(context, 8), dp(context, 5), dp(context, 8), dp(context, 5));
            cap.setText("Capped at 2,000 matches.");
            LinearLayout.LayoutParams lp = matchWrap();
            lp.topMargin = dp(context, 4);
            root.addView(cap, lp);
        }

        Button newBtn = makeBtn(context, "New Relative Search", 0xFF30363D);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.topMargin = dp(context, 6); nLp.bottomMargin = dp(context, 6);
        root.addView(newBtn, nLp);

        TextView empty = new TextView(context);
        empty.setText("No relative pattern matches found.");
        empty.setTextColor(0xFF8B949E);
        empty.setVisibility(result.matches.isEmpty() ? View.VISIBLE : View.GONE);
        root.addView(empty, matchWrap());

        ListView listView = new ListView(context);
        listView.setFastScrollEnabled(true);
        listView.setVisibility(result.matches.isEmpty() ? View.GONE : View.VISIBLE);
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 320)));

        final AlertDialog dlg = new AlertDialog.Builder(context)
                .setTitle("Relative Search Results")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();

        listView.setAdapter(new MatchAdapter(context, result.matches, new MatchAdapter.RowAction() {
            @Override public void onJump(RelativeMatch m) { dlg.dismiss(); listener.onJumpToMatch(m); }
            @Override public void onBuildTable(RelativeMatch m) { listener.onBuildTableFromMatch(m); }
        }));
        newBtn.setOnClickListener(v -> { dlg.dismiss(); listener.onNewSearch(); });
        dlg.show();
    }

    private static final class MatchAdapter extends BaseAdapter {
        interface RowAction {
            void onJump(RelativeMatch m);
            void onBuildTable(RelativeMatch m);
        }

        private final Context context;
        private final List<RelativeMatch> items;
        private final RowAction action;

        MatchAdapter(Context context, List<RelativeMatch> items, RowAction action) {
            this.context = context; this.items = items; this.action = action;
        }

        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int pos) { return items.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            LinearLayout row; TextView tv; Button buildBtn;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                tv = (TextView) row.getChildAt(0);
                buildBtn = (Button) row.getChildAt(1);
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
                buildBtn = makeBtn(context, "Build Table", 0xFF238636);
                row.addView(buildBtn);
            }
            final RelativeMatch m = items.get(pos);
            tv.setText(String.format(Locale.US, "0x%08X\n%s", m.offset, PatchRecord.formatSpacedHex(m.matchedBytes, 12)));
            tv.setOnClickListener(v -> action.onJump(m));
            buildBtn.setOnClickListener(v -> action.onBuildTable(m));
            return row;
        }
    }

    private static Button makeBtn(Context c, String label, int bg) {
        Button b = new Button(c);
        b.setText(label); b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); b.setTextColor(0xFFFFFFFF); b.setBackgroundColor(bg);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(c, 8), dp(c, 5), dp(c, 8), dp(c, 5));
        return b;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
