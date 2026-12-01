package com.binlab.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

public final class SearchFilterBar {

    public final LinearLayout root;
    private final LinearLayout chipsRow;
    private final Context context;
    private final SearchFilterCriteria criteria;
    private final Runnable onChanged;

    public SearchFilterBar(Context context, SearchFilterCriteria criteria, Runnable onChanged) {
        this.context = context;
        this.criteria = criteria;
        this.onChanged = onChanged;

        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(0, dp(context, 4), 0, dp(context, 4));

        Button filterBtn = new Button(context);
        filterBtn.setText("+ Filter");
        filterBtn.setAllCaps(false);
        filterBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        filterBtn.setTextColor(0xFFFFFFFF);
        filterBtn.setBackgroundColor(0xFF1F6FEB);
        filterBtn.setMinHeight(0);
        filterBtn.setMinimumHeight(0);
        filterBtn.setMinWidth(0);
        filterBtn.setMinimumWidth(0);
        filterBtn.setPadding(dp(context, 9), dp(context, 5), dp(context, 9), dp(context, 5));
        filterBtn.setOnClickListener(v -> SearchFilterDialog.show(context, criteria, () -> {
            refreshChips();
            if (onChanged != null) onChanged.run();
        }));
        root.addView(filterBtn);

        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sLp.leftMargin = dp(context, 6);
        chipsRow = new LinearLayout(context);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(chipsRow);
        root.addView(scroll, sLp);

        refreshChips();
    }

    public void refreshChips() {
        chipsRow.removeAllViews();
        List<SearchFilterCriteria.Chip> chips = criteria.buildActiveChips();
        if (chips.isEmpty()) {
            TextView hint = new TextView(context);
            hint.setText("No active filters");
            hint.setTextColor(0xFF8B949E);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            chipsRow.addView(hint);
            return;
        }
        for (int i = 0; i < chips.size(); i++) {
            final SearchFilterCriteria.Chip chip = chips.get(i);
            Button chipBtn = new Button(context);
            chipBtn.setText(chip.label + "  ×");
            chipBtn.setAllCaps(false);
            chipBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            chipBtn.setTextColor(0xFFE6EDF3);
            chipBtn.setMinHeight(0);
            chipBtn.setMinimumHeight(0);
            chipBtn.setMinWidth(0);
            chipBtn.setMinimumWidth(0);
            chipBtn.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(context, 12));
            bg.setColor(chip.isExclude ? 0xFF4C1F24 : 0xFF1C3847);
            bg.setStroke(dp(context, 1), chip.isExclude ? 0xFFDA3633 : 0xFF388BFD);
            chipBtn.setBackground(bg);

            chipBtn.setOnClickListener(v -> {
                chip.remove();
                refreshChips();
                if (onChanged != null) onChanged.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(context, 6);
            chipsRow.addView(chipBtn, lp);
        }
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
