package com.binlab.app;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.TextView;

public final class HexAdapter extends BaseAdapter {

    public static final int BYTES_PER_ROW = 16;

    private final PagedFileReader reader;
    private final PatchSession patchSession;
    private final int rowCount;
    private final int offsetDigits;
    private final int rowWidthPx;
    private final int padHorizontalPx;
    private final int padVerticalPx;
    private final float charWidthPx;
    private final byte[] rowScratch = new byte[BYTES_PER_ROW];
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean notifyScheduled = false;
    private long highlightedRow = -1L;
    private long searchHighlightStart = -1L;
    private int searchHighlightLen = 0;
    private CharTable activeTable;

    public HexAdapter(Context context, PagedFileReader reader, PatchSession patchSession, int rowWidthPx) {
        this.reader = reader;
        this.patchSession = patchSession;
        this.rowWidthPx = rowWidthPx;
        long size = reader.getFileSize();
        long rows = (size + BYTES_PER_ROW - 1L) / BYTES_PER_ROW;
        this.rowCount = (int) Math.min(rows, Integer.MAX_VALUE);
        this.offsetDigits = HexLineFormatter.computeOffsetHexDigits(size);
        this.padHorizontalPx = dp(context, 10);
        this.padVerticalPx = dp(context, 3);

        Paint paint = new Paint();
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 12f, context.getResources().getDisplayMetrics()
        ));
        this.charWidthPx = paint.measureText("0");
    }

    public void setHighlightedRow(long row) {
        this.highlightedRow = row;
        notifyDataSetChanged();
    }

    public void setSearchHighlight(long startOffset, int length) {
        this.searchHighlightStart = startOffset;
        this.searchHighlightLen = length;
        notifyDataSetChanged();
    }

    public void setCharTable(CharTable table) {
        this.activeTable = table;
        notifyDataSetChanged();
    }

    public int resolveByteIndexFromTouchX(float touchX) {
        float textX = touchX - padHorizontalPx;
        if (textX < 0 || charWidthPx <= 0f) {
            return -1;
        }
        int charIndex = (int) (textX / charWidthPx);
        return HexLineFormatter.getByteIndexAtChar(charIndex, offsetDigits);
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
            return tv;
        }

        int available = Math.max(0, Math.min(BYTES_PER_ROW, page.length - pageOffset));
        int dirtyMask = 0;
        int matchMask = 0;
        long matchEnd = searchHighlightStart + searchHighlightLen;

        for (int i = 0; i < available; i++) {
            long byteOffset = lineOffset + i;
            Byte edited = patchSession.getEditedByte(byteOffset);
            if (edited != null) {
                rowScratch[i] = edited;
                dirtyMask |= (1 << i);
            } else {
                rowScratch[i] = page[pageOffset + i];
            }
            if (searchHighlightLen > 0 && byteOffset >= searchHighlightStart && byteOffset < matchEnd) {
                matchMask |= (1 << i);
            }
        }

        String line = HexLineFormatter.formatLine(lineOffset, rowScratch, 0, available, offsetDigits, activeTable);
        tv.setTextColor(0xFFE6EDF3);

        if (dirtyMask == 0 && matchMask == 0) {
            tv.setText(line);
        } else {
            SpannableStringBuilder ssb = new SpannableStringBuilder(line);
            for (int i = 0; i < available; i++) {
                int hexPos = HexLineFormatter.hexCharStart(i, offsetDigits);
                int ascPos = HexLineFormatter.asciiCharIndex(i, offsetDigits);
                if ((dirtyMask & (1 << i)) != 0) {
                    ssb.setSpan(new ForegroundColorSpan(0xFFFFB86C), hexPos, hexPos + 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    ssb.setSpan(new ForegroundColorSpan(0xFFFFB86C), ascPos, ascPos + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if ((matchMask & (1 << i)) != 0) {
                    ssb.setSpan(new BackgroundColorSpan(0xFF238636), hexPos, hexPos + 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    ssb.setSpan(new BackgroundColorSpan(0xFF238636), ascPos, ascPos + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            tv.setText(ssb);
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
