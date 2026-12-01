package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;
import java.util.Map;

public final class ScriptRowEditorDialog {

    public interface Listener {
        void onSaveRow(ScriptStringEntry entry, String newTranslation, ScriptStringEntry.Status status, byte[] encodedPadded);
        void onJumpToOffset(ScriptStringEntry entry);
        void onFindPointersAndMove(ScriptStringEntry entry, String currentText);
    }

    private ScriptRowEditorDialog() {}

    public static void show(
            final Context context,
            final ScriptStringEntry entry,
            final TranslationProject project,
            final CharTable activeTable,
            final Listener listener
    ) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 8));
        scroll.addView(root);

        TextView origHeader = new TextView(context);
        origHeader.setTypeface(Typeface.MONOSPACE);
        origHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        origHeader.setTextColor(0xFF8B949E);
        origHeader.setText(String.format(Locale.US, "Offset: 0x%08X • Allowed: %d bytes (incl. 0x%02X term)",
                entry.offset, entry.maxTotalBytes, project.terminatorByte & 0xFF));
        root.addView(origHeader, matchWrap());

        TextView origView = new TextView(context);
        origView.setTypeface(Typeface.MONOSPACE);
        origView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        origView.setBackgroundColor(0xFF161B22);
        origView.setTextColor(0xFFE6EDF3);
        origView.setPadding(dp(context, 8), dp(context, 6), dp(context, 8), dp(context, 6));
        origView.setText(TagProtectedHelper.formatDisplay(entry.originalText, project.tags, project.glossary));
        LinearLayout.LayoutParams oLp = matchWrap();
        oLp.topMargin = dp(context, 6);
        root.addView(origView, oLp);

        RadioGroup statusGroup = new RadioGroup(context);
        statusGroup.setOrientation(LinearLayout.HORIZONTAL);
        final RadioButton rbUntrans = radio(context, "Untrans");
        final RadioButton rbReview = radio(context, "Review");
        final RadioButton rbDone = radio(context, "Done");
        statusGroup.addView(rbUntrans); statusGroup.addView(rbReview); statusGroup.addView(rbDone);
        if (entry.status == ScriptStringEntry.Status.DONE) rbDone.setChecked(true);
        else if (entry.status == ScriptStringEntry.Status.NEEDS_REVIEW) rbReview.setChecked(true);
        else rbUntrans.setChecked(true);
        root.addView(statusGroup, matchWrap());

        final EditText transInput = new EditText(context);
        transInput.setHint("Type translation (tags protected against accidental delete)");
        transInput.setTextColor(0xFFE6EDF3);
        final TextView byteMeter = new TextView(context);
        byteMeter.setTypeface(Typeface.MONOSPACE);
        byteMeter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);

        final ScriptCodec.EncodeResult[] latestEncode = new ScriptCodec.EncodeResult[1];
        final AlertDialog dlg = new AlertDialog.Builder(context)
                .setTitle("Edit Translation Row")
                .setView(scroll)
                .setPositiveButton("Save Row", null)
                .setNeutralButton("Jump Hex", (d, w) -> listener.onJumpToOffset(entry))
                .setNegativeButton("Cancel", null)
                .create();

        Runnable updateMeter = () -> {
            String cur = transInput.getText().toString();
            ScriptCodec.EncodeResult er = ScriptCodec.encode(
                    cur, activeTable, project.tags, project.terminatorByte, entry.maxTotalBytes);
            latestEncode[0] = er;
            Button saveBtn = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            if (cur.isEmpty()) {
                byteMeter.setText("Bytes: 0 / " + entry.maxTotalBytes + " (empty)");
                byteMeter.setTextColor(0xFF8B949E);
                if (saveBtn != null) saveBtn.setEnabled(true);
            } else if (!er.ok) {
                byteMeter.setText(er.error);
                byteMeter.setTextColor(0xFFF85149);
                if (saveBtn != null) saveBtn.setEnabled(false);
            } else {
                byteMeter.setText(String.format(Locale.US, "Bytes: %d / %d (incl. term, %d pad)",
                        er.requiredBytes, entry.maxTotalBytes, entry.maxTotalBytes - er.requiredBytes));
                byteMeter.setTextColor(0xFF56D364);
                if (saveBtn != null) saveBtn.setEnabled(true);
            }
        };

        final TagProtectedHelper.Guard guard = TagProtectedHelper.attach(transInput, project.tags, updateMeter);

        HorizontalScrollView tagScroll = new HorizontalScrollView(context);
        LinearLayout tagBar = new LinearLayout(context);
        tagBar.setOrientation(LinearLayout.HORIZONTAL);
        tagBar.setGravity(Gravity.CENTER_VERTICAL);
        tagBar.setPadding(0, dp(context, 4), 0, dp(context, 4));
        Button delTagBtn = makeBtn(context, "Del Tag", 0xFFB62324);
        delTagBtn.setOnClickListener(v -> {
            if (!guard.deleteTagNearCursor()) ErrorScreen.show(context, "No Tag", "No protected control tag at cursor.");
        });
        Button ptrMoveBtn = makeBtn(context, "Ptrs/Move", 0xFF1F6FEB);
        ptrMoveBtn.setOnClickListener(v -> {
            String cur = transInput.getText().toString();
            dlg.dismiss();
            listener.onFindPointersAndMove(entry, cur);
        });
        tagBar.addView(delTagBtn);
        addMargin(context, tagBar, ptrMoveBtn);
        for (final ScriptTag t : project.tags) {
            Button tb = makeBtn(context, "+" + t.token(), t.color);
            tb.setOnClickListener(v -> guard.insertAtCursor(t.token()));
            addMargin(context, tagBar, tb);
        }
        tagScroll.addView(tagBar);
        root.addView(tagScroll, matchWrap());

        addGlossarySuggestions(context, root, entry.originalText, project.glossary, guard);
        root.addView(transInput, matchWrap());
        root.addView(byteMeter, matchWrap());

        dlg.setOnShowListener(di -> {
            guard.setTextSafely(entry.translation.isEmpty() ? entry.originalText : entry.translation);
            updateMeter.run();
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String txt = transInput.getText().toString();
                ScriptStringEntry.Status st = rbDone.isChecked() ? ScriptStringEntry.Status.DONE
                        : (rbReview.isChecked() ? ScriptStringEntry.Status.NEEDS_REVIEW : ScriptStringEntry.Status.UNTRANSLATED);
                if (txt.isEmpty()) {
                    dlg.dismiss();
                    listener.onSaveRow(entry, "", st, null);
                    return;
                }
                ScriptCodec.EncodeResult er = latestEncode[0];
                if (er == null || !er.ok) {
                    ErrorScreen.show(context, "Translation Blocked", er != null ? er.error : "Cannot encode translation.");
                    return;
                }
                dlg.dismiss();
                listener.onSaveRow(entry, txt, st, er.paddedBytes);
            });
        });
        dlg.show();
    }

    private static void addGlossarySuggestions(
            Context c, LinearLayout root, String orig, Map<String, String> glossary, TagProtectedHelper.Guard guard
    ) {
        if (glossary.isEmpty()) return;
        String lower = orig.toLowerCase(Locale.US);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        boolean any = false;
        for (Map.Entry<String, String> e : glossary.entrySet()) {
            if (lower.contains(e.getKey().toLowerCase(Locale.US))) {
                any = true;
                Button b = makeBtn(c, e.getKey() + " -> " + e.getValue(), 0xFF238636);
                final String insert = e.getValue();
                b.setOnClickListener(v -> guard.insertAtCursor(insert));
                addMargin(c, row, b);
            }
        }
        if (any) {
            HorizontalScrollView hs = new HorizontalScrollView(c);
            hs.setPadding(0, dp(c, 2), 0, dp(c, 4));
            hs.addView(row);
            root.addView(hs, matchWrap());
        }
    }

    private static RadioButton radio(Context c, String label) {
        RadioButton rb = new RadioButton(c); rb.setText(label); rb.setPadding(0, 0, dp(c, 8), 0); return rb;
    }

    private static Button makeBtn(Context c, String label, int bg) {
        Button b = new Button(c); b.setText(label); b.setAllCaps(false); b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg); b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(c, 8), dp(c, 5), dp(c, 8), dp(c, 5));
        return b;
    }

    private static void addMargin(Context c, LinearLayout p, android.view.View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(c, 6);
        p.addView(v, lp);
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
