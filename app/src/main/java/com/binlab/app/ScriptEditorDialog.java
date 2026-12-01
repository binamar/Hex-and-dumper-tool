package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ScriptEditorDialog {

    public interface Listener {
        void onExtractRequested();
        void onManageTags();
        void onManageGlossary();
        void onFindReplace();
        void onExportCsv();
        void onImportCsv();
        void onExportProject();
        void onImportProject();
        void onRowSelected(ScriptStringEntry entry);
        void onFindPointers(ScriptStringEntry entry, String currentText);
    }

    public interface Handle {
        void refresh();
        boolean isShowing();
    }

    private ScriptEditorDialog() {}

    public static Handle show(
            final Context context,
            final TranslationProject project,
            final boolean truncated,
            final Listener listener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8));

        final TextView progressView = new TextView(context);
        progressView.setTypeface(Typeface.MONOSPACE);
        progressView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        progressView.setTextColor(0xFF58A6FF);
        root.addView(progressView, matchWrap());

        if (truncated) {
            TextView cap = new TextView(context);
            cap.setBackgroundColor(0xFF4B2B14); cap.setTextColor(0xFFFFB86C);
            cap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            cap.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));
            cap.setText("Extraction capped at 4,000 strings.");
            root.addView(cap, matchWrap());
        }

        HorizontalScrollView actScroll = new HorizontalScrollView(context);
        LinearLayout actBar = new LinearLayout(context);
        actBar.setOrientation(LinearLayout.HORIZONTAL);
        actBar.setPadding(0, dp(context, 6), 0, dp(context, 4));
        Button extractBtn = makeBtn(context, "Extract", 0xFF238636);
        Button tagsBtn = makeBtn(context, "Tags", 0xFF30363D);
        Button glossaryBtn = makeBtn(context, "Glossary", 0xFF30363D);
        Button findRepBtn = makeBtn(context, "Find/Rep", 0xFF30363D);
        Button csvOutBtn = makeBtn(context, "CSV Out", 0xFF1F6FEB);
        Button csvInBtn = makeBtn(context, "CSV In", 0xFF1F6FEB);
        Button projOutBtn = makeBtn(context, "Proj Out", 0xFF30363D);
        Button projInBtn = makeBtn(context, "Proj In", 0xFF30363D);
        actBar.addView(extractBtn);
        addMargin(context, actBar, tagsBtn); addMargin(context, actBar, glossaryBtn);
        addMargin(context, actBar, findRepBtn); addMargin(context, actBar, csvOutBtn);
        addMargin(context, actBar, csvInBtn); addMargin(context, actBar, projOutBtn);
        addMargin(context, actBar, projInBtn);
        actScroll.addView(actBar);
        root.addView(actScroll, matchWrap());

        RadioGroup statusFilter = new RadioGroup(context);
        statusFilter.setOrientation(LinearLayout.HORIZONTAL);
        final RadioButton fAll = radio(context, "All");
        final RadioButton fUntrans = radio(context, "Untrans");
        final RadioButton fReview = radio(context, "Review");
        final RadioButton fDone = radio(context, "Done");
        statusFilter.addView(fAll); statusFilter.addView(fUntrans);
        statusFilter.addView(fReview); statusFilter.addView(fDone);
        fAll.setChecked(true);
        root.addView(statusFilter, matchWrap());

        final EditText searchIn = new EditText(context);
        searchIn.setHint("Filter original or translation...");
        searchIn.setSingleLine(true);
        searchIn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        root.addView(searchIn, matchWrap());

        final TextView emptyView = new TextView(context);
        emptyView.setText("No extracted script strings yet. Tap Extract to scan with the active table.");
        emptyView.setTextColor(0xFF8B949E);
        emptyView.setPadding(0, dp(context, 12), 0, dp(context, 12));
        root.addView(emptyView, matchWrap());

        ListView lv = new ListView(context);
        lv.setFastScrollEnabled(true);
        root.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 290)));

        final ScriptAdapter adapter = new ScriptAdapter(context, project, emptyView);
        lv.setAdapter(adapter);

        final AlertDialog dlg = new AlertDialog.Builder(context)
                .setTitle("Script Translation Editor")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();

        final Runnable refilter = () -> {
            ScriptStringEntry.Status st = fUntrans.isChecked() ? ScriptStringEntry.Status.UNTRANSLATED
                    : (fReview.isChecked() ? ScriptStringEntry.Status.NEEDS_REVIEW
                    : (fDone.isChecked() ? ScriptStringEntry.Status.DONE : null));
            progressView.setText(project.formatProgressSummary());
            adapter.apply(searchIn.getText().toString(), st);
        };

        statusFilter.setOnCheckedChangeListener((g, id) -> refilter.run());
        searchIn.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { refilter.run(); }
        });
        lv.setOnItemClickListener((p, v, pos, id) -> {
            ScriptStringEntry e = adapter.getFiltered(pos);
            if (e != null) listener.onRowSelected(e);
        });

        extractBtn.setOnClickListener(v -> listener.onExtractRequested());
        tagsBtn.setOnClickListener(v -> listener.onManageTags());
        glossaryBtn.setOnClickListener(v -> listener.onManageGlossary());
        findRepBtn.setOnClickListener(v -> listener.onFindReplace());
        csvOutBtn.setOnClickListener(v -> listener.onExportCsv());
        csvInBtn.setOnClickListener(v -> listener.onImportCsv());
        projOutBtn.setOnClickListener(v -> listener.onExportProject());
        projInBtn.setOnClickListener(v -> listener.onImportProject());

        dlg.show();
        refilter.run();
        return new Handle() {
            @Override public void refresh() { if (dlg.isShowing()) refilter.run(); }
            @Override public boolean isShowing() { return dlg.isShowing(); }
        };
    }

    private static final class ScriptAdapter extends BaseAdapter {
        private final Context context;
        private final TranslationProject project;
        private final TextView emptyView;
        private final List<ScriptStringEntry> filtered = new ArrayList<>();

        ScriptAdapter(Context c, TranslationProject project, TextView emptyView) {
            this.context = c; this.project = project; this.emptyView = emptyView;
        }

        void apply(String query, ScriptStringEntry.Status statusFilter) {
            String q = (query == null) ? "" : query.trim().toLowerCase(Locale.US);
            filtered.clear();
            for (ScriptStringEntry e : project.entries) {
                if (statusFilter != null && e.status != statusFilter) continue;
                if (!q.isEmpty() && !e.originalText.toLowerCase(Locale.US).contains(q)
                        && !e.translation.toLowerCase(Locale.US).contains(q)) continue;
                filtered.add(e);
            }
            emptyView.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
            notifyDataSetChanged();
        }

        ScriptStringEntry getFiltered(int p) { return (p >= 0 && p < filtered.size()) ? filtered.get(p) : null; }
        @Override public int getCount() { return filtered.size(); }
        @Override public Object getItem(int p) { return filtered.get(p); }
        @Override public long getItemId(int p) { return p; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            TextView tv = (convertView instanceof TextView) ? (TextView) convertView : new TextView(context);
            if (convertView == null) {
                tv.setTypeface(Typeface.MONOSPACE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                tv.setTextColor(0xFFE6EDF3);
                tv.setPadding(dp(context, 6), dp(context, 7), dp(context, 6), dp(context, 7));
            }
            ScriptStringEntry e = filtered.get(pos);
            SpannableStringBuilder ssb = new SpannableStringBuilder(String.format(
                    Locale.US, "0x%08X [%s] max %dB\nOrig: ", e.offset, e.status.label, e.maxTotalBytes));
            ssb.append(TagProtectedHelper.formatDisplay(e.originalText, project.tags, project.glossary));
            if (!e.translation.isEmpty()) {
                ssb.append("\nTran: ");
                ssb.append(TagProtectedHelper.formatDisplay(e.translation, project.tags, null));
            }
            tv.setText(ssb);
            return tv;
        }
    }

    private static RadioButton radio(Context c, String label) {
        RadioButton rb = new RadioButton(c); rb.setText(label); rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        rb.setPadding(0, 0, dp(c, 8), 0); return rb;
    }

    private static Button makeBtn(Context c, String label, int bg) {
        Button b = new Button(c); b.setText(label); b.setAllCaps(false); b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg); b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(c, 9), dp(c, 6), dp(c, 9), dp(c, 6));
        return b;
    }

    private static void addMargin(Context c, LinearLayout p, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(c, 6); p.addView(v, lp);
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
