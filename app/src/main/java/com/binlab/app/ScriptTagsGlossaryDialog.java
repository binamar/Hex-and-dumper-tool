package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ScriptTagsGlossaryDialog {

    public interface ExtractParamsListener { void onExtract(int terminatorByte, int minLength); }

    private static final int[] TAG_COLORS = new int[]{0xFF1F6FEB, 0xFF8957E5, 0xFF238636, 0xFFBF8700, 0xFFDA3633};

    private ScriptTagsGlossaryDialog() {}

    public static void promptExtractParams(Context context, int curTerm, int curMin, final ExtractParamsListener listener) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 10), dp(context, 18), dp(context, 4));
        TextView hint = new TextView(context);
        hint.setText("Extract table-mapped strings ending with terminator byte:");
        box.addView(hint, matchWrap());
        final EditText termIn = new EditText(context);
        termIn.setHint("Terminator hex (default FF)");
        termIn.setText(String.format(Locale.US, "%02X", curTerm & 0xFF));
        termIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        termIn.setSingleLine(true);
        box.addView(termIn, matchWrap());
        final EditText minIn = new EditText(context);
        minIn.setHint("Minimum length (chars, e.g. 3)");
        minIn.setText(String.valueOf(Math.max(1, curMin)));
        minIn.setInputType(InputType.TYPE_CLASS_NUMBER);
        minIn.setSingleLine(true);
        box.addView(minIn, matchWrap());

        new AlertDialog.Builder(context).setTitle("Extract Script Strings").setView(box)
                .setPositiveButton("Extract", (d, w) -> {
                    byte[] tb = TblEntry.parseHexKey(termIn.getText().toString().trim());
                    try {
                        int minLen = Integer.parseInt(minIn.getText().toString().trim());
                        if (tb != null && tb.length == 1 && minLen >= 1 && minLen <= 64) {
                            listener.onExtract(tb[0] & 0xFF, minLen);
                            return;
                        }
                    } catch (NumberFormatException ignored) {}
                    ErrorScreen.show(context, "Invalid Parameters", "Enter 1 hex byte (00..FF) and min length 1..64.");
                }).setNegativeButton("Cancel", null).show();
    }

    public static void showTags(final Context context, final TranslationProject project, final Runnable onChanged) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 8));
        Button addBtn = makeBtn(context, "+ Add Control Tag", 0xFF238636);
        root.addView(addBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ListView lv = new ListView(context);
        root.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 280)));

        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return project.tags.size(); }
            @Override public Object getItem(int p) { return project.tags.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public android.view.View getView(int pos, android.view.View cv, ViewGroup parent) {
                LinearLayout row = makeListRow(context);
                TextView tv = (TextView) row.getChildAt(0);
                Button del = (Button) row.getChildAt(1);
                final ScriptTag t = project.tags.get(pos);
                tv.setText(String.format(Locale.US, "0x%s -> %s", t.hexKey, t.token()));
                tv.setTextColor(0xFFE6EDF3);
                del.setOnClickListener(v -> { project.tags.remove(pos); notifyDataSetChanged(); onChanged.run(); });
                return row;
            }
        };
        lv.setAdapter(adapter);
        addBtn.setOnClickListener(v -> promptAddTag(context, project, () -> { adapter.notifyDataSetChanged(); onChanged.run(); }));
        new AlertDialog.Builder(context).setTitle("Control-Code Tags").setView(root).setNegativeButton("Close", null).show();
    }

    private static void promptAddTag(Context context, TranslationProject project, Runnable onAdded) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 10), dp(context, 18), dp(context, 4));
        final EditText hexIn = new EditText(context); hexIn.setHint("Hex byte(s), e.g. FE or FD01"); hexIn.setSingleLine(true);
        final EditText nameIn = new EditText(context); nameIn.setHint("Tag name, e.g. LINE, WAIT, NAME"); nameIn.setSingleLine(true);
        box.addView(hexIn, matchWrap()); box.addView(nameIn, matchWrap());
        new AlertDialog.Builder(context).setTitle("Add Control Tag").setView(box)
                .setPositiveButton("Add", (d, w) -> {
                    try {
                        int color = TAG_COLORS[project.tags.size() % TAG_COLORS.length];
                        ScriptTag tag = new ScriptTag(nameIn.getText().toString(), hexIn.getText().toString(), color);
                        for (int i = 0; i < project.tags.size(); i++) {
                            if (project.tags.get(i).name.equalsIgnoreCase(tag.name)) {
                                project.tags.set(i, tag); onAdded.run(); return;
                            }
                        }
                        project.tags.add(tag); onAdded.run();
                    } catch (IllegalArgumentException e) {
                        ErrorScreen.show(context, "Invalid Tag", "Enter valid hex bytes (e.g. FE) and non-empty tag name.");
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    public static void showGlossary(final Context context, final TranslationProject project, final Runnable onChanged) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 8));
        Button addBtn = makeBtn(context, "+ Add Glossary Term", 0xFF238636);
        root.addView(addBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ListView lv = new ListView(context);
        root.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 280)));
        final List<String> keys = new ArrayList<>(project.glossary.keySet());
        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return keys.size(); }
            @Override public Object getItem(int p) { return keys.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public android.view.View getView(int pos, android.view.View cv, ViewGroup parent) {
                LinearLayout row = makeListRow(context);
                TextView tv = (TextView) row.getChildAt(0); Button del = (Button) row.getChildAt(1);
                String k = keys.get(pos);
                tv.setText(k + "  ->  " + project.glossary.get(k)); tv.setTextColor(0xFF56D364);
                del.setOnClickListener(v -> {
                    project.glossary.remove(k); keys.remove(pos); notifyDataSetChanged(); onChanged.run();
                });
                return row;
            }
        };
        lv.setAdapter(adapter);
        addBtn.setOnClickListener(v -> promptAddGlossary(context, project, () -> {
            keys.clear(); keys.addAll(project.glossary.keySet()); adapter.notifyDataSetChanged(); onChanged.run();
        }));
        new AlertDialog.Builder(context).setTitle("Translation Glossary").setView(root).setNegativeButton("Close", null).show();
    }

    private static void promptAddGlossary(Context context, TranslationProject project, Runnable onAdded) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 10), dp(context, 18), dp(context, 4));
        final EditText src = new EditText(context); src.setHint("Original term (e.g. ポーション)"); src.setSingleLine(true);
        final EditText dst = new EditText(context); dst.setHint("Translation (e.g. Potion)"); dst.setSingleLine(true);
        box.addView(src, matchWrap()); box.addView(dst, matchWrap());
        new AlertDialog.Builder(context).setTitle("Add Glossary Term").setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String k = src.getText().toString().trim(), v = dst.getText().toString().trim();
                    if (k.isEmpty() || v.isEmpty()) ErrorScreen.show(context, "Invalid Entry", "Both term and translation are required.");
                    else { project.glossary.put(k, v); onAdded.run(); }
                }).setNegativeButton("Cancel", null).show();
    }

    public static void showFindReplace(
            final Context context, final TranslationProject project, final CharTable activeTable, final Runnable onDone
    ) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 10), dp(context, 18), dp(context, 4));
        final EditText findIn = new EditText(context); findIn.setHint("Find in translations"); findIn.setSingleLine(true);
        final EditText repIn = new EditText(context); repIn.setHint("Replace with"); repIn.setSingleLine(true);
        final CheckBox cs = new CheckBox(context); cs.setText("Case sensitive");
        box.addView(findIn, matchWrap()); box.addView(repIn, matchWrap()); box.addView(cs, matchWrap());
        new AlertDialog.Builder(context).setTitle("Find & Replace Translations").setView(box)
                .setPositiveButton("Replace All", (d, w) -> {
                    TranslationProject.ReplaceReport r = project.findAndReplaceTranslations(
                            findIn.getText().toString(), repIn.getText().toString(), cs.isChecked(), activeTable);
                    onDone.run();
                    new AlertDialog.Builder(context).setTitle("Find & Replace Complete")
                            .setMessage(String.format(Locale.US, "Updated: %d\nSkipped (exceeded max bytes or invalid): %d",
                                    r.updatedCount, r.skippedTooLong))
                            .setPositiveButton("OK", null).show();
                }).setNegativeButton("Cancel", null).show();
    }

    public static void showCsvSummaryDialog(Context context, ScriptCsvTransfer.ImportSummary s, String extra) {
        StringBuilder sb = new StringBuilder();
        if (extra != null) sb.append(extra).append("\n\n");
        sb.append(String.format(Locale.US, "Applied: %d\nSkipped: %d\n", s.appliedRows, s.skippedRows));
        int lim = Math.min(20, s.reasons.size());
        for (int i = 0; i < lim; i++) sb.append("\n- ").append(s.reasons.get(i));
        if (s.reasons.size() > lim) sb.append("\n...and ").append(s.reasons.size() - lim).append(" more.");
        new AlertDialog.Builder(context).setTitle("CSV Re-Insert Summary").setMessage(sb.toString())
                .setPositiveButton("OK", null).show();
    }

    private static LinearLayout makeListRow(Context c) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 4), dp(c, 6), dp(c, 4), dp(c, 6));
        TextView tv = new TextView(c); tv.setTypeface(Typeface.MONOSPACE); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(makeBtn(c, "Del", 0xFFB62324));
        return row;
    }

    private static Button makeBtn(Context c, String label, int bg) {
        Button b = new Button(c); b.setText(label); b.setAllCaps(false); b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg); b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(c, 9), dp(c, 6), dp(c, 9), dp(c, 6));
        return b;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
