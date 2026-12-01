package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

public final class SearchPromptDialog {

    public enum Mode { HEX, TEXT, NUMBER }

    public interface Listener {
        void onSearchRequested(
                String query, Mode mode, boolean ignoreCase, int bits, boolean bigEndian, boolean findAll
        );
    }

    private SearchPromptDialog() {
    }

    public static void show(
            Context context,
            String lastQuery,
            Mode lastMode,
            boolean lastIgnoreCase,
            int lastBits,
            boolean lastBigEndian,
            final Listener listener
    ) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 10), dp(context, 18), dp(context, 4));

        RadioGroup modeGroup = new RadioGroup(context);
        modeGroup.setOrientation(RadioGroup.HORIZONTAL);
        final RadioButton hexRadio = radio(context, "Hex");
        final RadioButton textRadio = radio(context, "Text");
        final RadioButton numRadio = radio(context, "Number");
        modeGroup.addView(hexRadio);
        modeGroup.addView(textRadio);
        modeGroup.addView(numRadio);
        if (lastMode == Mode.TEXT) textRadio.setChecked(true);
        else if (lastMode == Mode.NUMBER) numRadio.setChecked(true);
        else hexRadio.setChecked(true);
        box.addView(modeGroup, matchWrap());

        final EditText input = new EditText(context);
        input.setTypeface(Typeface.MONOSPACE);
        input.setText(lastQuery != null ? lastQuery : "");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);
        box.addView(input, matchWrap());

        final CheckBox ignoreCaseBox = new CheckBox(context);
        ignoreCaseBox.setText("Ignore ASCII case (Text mode)");
        ignoreCaseBox.setChecked(lastIgnoreCase);
        box.addView(ignoreCaseBox, matchWrap());

        final LinearLayout numPanel = new LinearLayout(context);
        numPanel.setOrientation(LinearLayout.VERTICAL);

        RadioGroup bitsGroup = new RadioGroup(context);
        bitsGroup.setOrientation(RadioGroup.HORIZONTAL);
        final RadioButton b16 = radio(context, "16-bit");
        final RadioButton b32 = radio(context, "32-bit");
        final RadioButton b64 = radio(context, "64-bit");
        bitsGroup.addView(b16);
        bitsGroup.addView(b32);
        bitsGroup.addView(b64);
        if (lastBits == 16) b16.setChecked(true);
        else if (lastBits == 64) b64.setChecked(true);
        else b32.setChecked(true);
        numPanel.addView(bitsGroup, matchWrap());

        RadioGroup endianGroup = new RadioGroup(context);
        endianGroup.setOrientation(RadioGroup.HORIZONTAL);
        final RadioButton leBtn = radio(context, "Little Endian");
        final RadioButton beBtn = radio(context, "Big Endian");
        endianGroup.addView(leBtn);
        endianGroup.addView(beBtn);
        if (lastBigEndian) beBtn.setChecked(true);
        else leBtn.setChecked(true);
        numPanel.addView(endianGroup, matchWrap());

        final TextView preview = new TextView(context);
        preview.setTypeface(Typeface.MONOSPACE);
        preview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        preview.setTextColor(0xFF58A6FF);
        preview.setPadding(0, dp(context, 4), 0, dp(context, 4));
        numPanel.addView(preview, matchWrap());
        box.addView(numPanel, matchWrap());

        Runnable syncUi = () -> {
            Mode cur = hexRadio.isChecked() ? Mode.HEX : (textRadio.isChecked() ? Mode.TEXT : Mode.NUMBER);
            ignoreCaseBox.setVisibility(cur == Mode.TEXT ? View.VISIBLE : View.GONE);
            numPanel.setVisibility(cur == Mode.NUMBER ? View.VISIBLE : View.GONE);
            if (cur == Mode.HEX) {
                input.setHint("Hex or wildcards: 4D ?? 5A");
            } else if (cur == Mode.TEXT) {
                input.setHint("Text (UTF-8): UnityFS");
            } else {
                input.setHint("Integer or 0x hex (e.g. 1000 or 0x3E8)");
                int bits = b16.isChecked() ? 16 : (b64.isChecked() ? 64 : 32);
                preview.setText(SearchPattern.previewNumberBytes(input.getText().toString(), bits, beBtn.isChecked()));
            }
        };

        modeGroup.setOnCheckedChangeListener((g, id) -> syncUi.run());
        bitsGroup.setOnCheckedChangeListener((g, id) -> syncUi.run());
        endianGroup.setOnCheckedChangeListener((g, id) -> syncUi.run());
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { syncUi.run(); }
        });
        syncUi.run();

        new AlertDialog.Builder(context)
                .setTitle("Search File")
                .setView(box)
                .setPositiveButton("Find Next", (d, w) -> dispatch(input, hexRadio, textRadio, ignoreCaseBox, b16, b64, beBtn, false, listener))
                .setNeutralButton("Find All (Filter)", (d, w) -> dispatch(input, hexRadio, textRadio, ignoreCaseBox, b16, b64, beBtn, true, listener))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void dispatch(
            EditText input, RadioButton hexR, RadioButton textR, CheckBox ignoreCase,
            RadioButton b16, RadioButton b64, RadioButton be, boolean findAll, Listener listener
    ) {
        Mode mode = hexR.isChecked() ? Mode.HEX : (textR.isChecked() ? Mode.TEXT : Mode.NUMBER);
        int bits = b16.isChecked() ? 16 : (b64.isChecked() ? 64 : 32);
        listener.onSearchRequested(input.getText().toString(), mode, ignoreCase.isChecked(), bits, be.isChecked(), findAll);
    }

    private static RadioButton radio(Context c, String label) {
        RadioButton rb = new RadioButton(c);
        rb.setText(label);
        rb.setPadding(0, 0, dp(c, 10), 0);
        return rb;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
