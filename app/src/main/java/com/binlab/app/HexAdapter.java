package com.binlab.app;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.TextView;

public final class HexAdapter extends BaseAdapter {

    public static final int BYTES_PER_ROW = 16;

    private final PagedFileReader reader;
    private final int rowCount;
    private final int offsetDigits;
    private final int rowWidthPx;
    private final int padHorizontalPx;
    private final int padVerticalPx;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean notifyScheduled = false;
    private long highlightedRow = -1L;

    public HexAdapter(Context context, PagedFileReader reader, int rowWidthPx) {
        this.reader = reader;
        this.rowWidthPx = rowWidthPx;
        long size = reader.getFileSize();
        long rows = (size + BYTES_PER_ROW - 1L) / BYTES_PER_ROW;
        this.rowCount = (int) Math.min(rows, Integer.MAX_VALUE);
        this.offsetDigits = HexLineFormatter.computeOffsetHexDigits(size);
        this.padHorizontalPx = dp(context, 10);
        this.padVerticalPx = dp(context, 3);
    }

    public void setHighlightedRow(long row) {
        this.highlightedRow = row;
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return rowCount;
    }

    @Override
    public Object getItem(int position) {
        return (long) position * BYTES_PER_ROW;
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        TextView tv;
        if (convertView instanceof TextView) {
            tv = (TextView) convertView;
        } else {
            tv = new TextView(parent.getContext());
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            tv.setSingleLine(true);
            tv.setPadding(padHorizontalPx, padVerticalPx, padHorizontalPx, padVerticalPx);
            tv.setLayoutParams(new AbsListView.LayoutParams(
                    rowWidthPx,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }

        if (position == highlightedRow) {
            tv.setBackgroundColor(0xFF1F3A5F);
        } else {
            tv.setBackgroundColor((position % 2 == 0) ? 0xFF0D1117 : 0xFF12171F);
        }

        long lineOffset = (long) position * BYTES_PER_ROW;
        long pageIndex = lineOffset / PagedFileReader.PAGE_SIZE;
        int pageOffset = (int) (lineOffset % PagedFileReader.PAGE_SIZE);
        byte[] page = reader.getCachedPage(pageIndex);

        if (page == null) {
            tv.setTextColor(0xFF8B949E);
            tv.setText(HexLineFormatter.formatOffset(lineOffset, offsetDigits) + "  loading...");
            reader.loadPageAsync(pageIndex, new Runnable() {
                @Override
                public void run() {
                    scheduleNotify();
                }
            });
        } else {
            int available = Math.max(0, Math.min(BYTES_PER_ROW, page.length - pageOffset));
            tv.setTextColor(0xFFE6EDF3);
            tv.setText(HexLineFormatter.formatLine(
                    lineOffset,
                    page,
                    pageOffset,
                    available,
                    offsetDigits
            ));
        }
        return tv;
    }

    private void scheduleNotify() {
        if (!notifyScheduled) {
            notifyScheduled = true;
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    notifyScheduled = false;
                    notifyDataSetChanged();
                }
            });
        }
    }

    private static int dp(Context context, int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.getResources().getDisplayMetrics()
        );
    }
}
