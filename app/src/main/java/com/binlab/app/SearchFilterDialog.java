package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

public final class SearchFilterDialog {

    private SearchFilterDialog() {
    }

    public static void show(
            final Context context,
            final SearchFilterCriteria criteria,
            final Runnable onApplied
    ) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 10), dp(context, 18), dp(context, 6));
        scroll.addView(box);

        box.addView(label(context, "Type"), matchWrap());
        RadioGroup typeGroup = new RadioGroup(context);
        typeGroup.setOrientation(RadioGroup.HORIZONTAL);
        final RadioButton rbAll = radio(context, "All");
        final RadioButton rbNum = radio(context, "Number");
        final RadioButton rbText = radio(context, "Text");
        typeGroup.addView(rbAll);
        typeGroup.addView(rbNum);
        typeGroup.addView(rbText);
        if (criteria.type == SearchFilterCriteria.TypeFilter.NUMBER) rbNum.setChecked(true);
        else if (criteria.type == SearchFilterCriteria.TypeFilter.TEXT) rbText.setChecked(true);
        else rbAll.setChecked(true);
        box.addView(typeGroup, matchWrap());

        box.addView(label(context, "Offset range (hex, optional)"), matchWrap());
        LinearLayout offRow = new LinearLayout(context);
        offRow.setOrientation(LinearLayout.HORIZONTAL);
        final EditText minOffInput = new EditText(context);
        minOffInput.setHint("Min 0x0");
        minOffInput.setSingleLine(true);
        minOffInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (criteria.minOffset != null) {
            minOffInput.setText(String.format(Locale.US, "0x%X", criteria.minOffset));
        }
        final EditText maxOffInput = new EditText(context);
        maxOffInput.setHint("Max 0xFFFF");
        maxOffInput.setSingleLine(true);
        maxOffInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (criteria.maxOffset != null) {
            maxOffInput.setText(String.format(Locale.US, "0x%X", criteria.maxOffset));
        }
        offRow.addView(minOffInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        offRow.addView(maxOffInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(offRow, matchWrap());

        box.addView(label(context, "Minimum length (optional)"), matchWrap());
        final EditText minLenInput = new EditText(context);
        minLenInput.setHint("e.g. 6");
        minLenInput.setSingleLine(true);
        minLenInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (criteria.minLength > 0) minLenInput.setText(String.valueOf(criteria.minLength));
        box.addView(minLenInput, matchWrap());

        box.addView(label(context, "Must contain words (comma separated)"), matchWrap());
        final EditText includeInput = new EditText(context);
        includeInput.setHint("e.g. coin, gold");
        includeInput.setSingleLine(true);
        includeInput.setText(SearchFilterCriteria.joinWords(criteria.mustContain));
        box.addView(includeInput, matchWrap());

        box.addView(label(context, "Must NOT contain words (comma separated)"), matchWrap());
        final EditText excludeInput = new EditText(context);
        excludeInput.setHint("e.g. debug, test");
        excludeInput.setSingleLine(true);
        excludeInput.setText(SearchFilterCriteria.joinWords(criteria.mustNotContain));
        box.addView(excludeInput, matchWrap());

        new AlertDialog.Builder(context)
                .setTitle("Search Filters")
                .setView(scroll)
                .setPositiveButton("Apply", (d, w) -> {
                    try {
                        Long parsedMin = SearchFilterCriteria.parseOptionalHexOffset(minOffInput.getText().toString());
                        Long parsedMax = SearchFilterCriteria.parseOptionalHexOffset(maxOffInput.getText().toString());
                        int parsedLen = SearchFilterCriteria.parseOptionalMinLength(minLenInput.getText().toString());
                        if (parsedMin != null && parsedMax != null && parsedMin > parsedMax) {
                            ErrorScreen.show(context, "Invalid Filter", "Min offset cannot be greater than Max offset.");
                            return;
                        }
                        criteria.type = rbNum.isChecked() ? SearchFilterCriteria.TypeFilter.NUMBER
                                : (rbText.isChecked() ? SearchFilterCriteria.TypeFilter.TEXT : SearchFilterCriteria.TypeFilter.ALL);
                        criteria.minOffset = parsedMin;
                        criteria.maxOffset = parsedMax;
                        criteria.minLength = parsedLen;
                        criteria.setMustContainWords(includeInput.getText().toString());
                        criteria.setMustNotContainWords(excludeInput.getText().toString());
                        if (onApplied != null) onApplied.run();
                    } catch (NumberFormatException e) {
                        ErrorScreen.show(context, "Invalid Filter Value",
                                "Check hex offsets (e.g. 0x1000) and minimum length number.");
                    }
                })
                .setNeutralButton("Clear All", (d, w) -> {
                    criteria.clear();
                    if (onApplied != null) onApplied.run();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static TextView label(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTextColor(0xFF8B949E);
        tv.setPadding(0, dp(c, 8), 0, dp(c, 2));
        return tv;
    }

    private static RadioButton radio(Context c, String text) {
        RadioButton rb = new RadioButton(c);
        rb.setText(text);
        rb.setPadding(0, 0, dp(c, 12), 0);
        return rb;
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
