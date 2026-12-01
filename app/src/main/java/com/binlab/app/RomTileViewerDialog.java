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
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;
import java.util.NavigableMap;

public final class RomTileViewerDialog {

    public interface Host {
        void onJumpToOffset(long offset);
        void onApplyTileBytes(long offset, byte[] tileBytes, Runnable onApplied);
    }

    private static final int TILES_HIGH = 12;

    private RomTileViewerDialog() {}

    public static void show(
            final Context context,
            final PagedFileReader reader,
            final PatchSession patchSession,
            final long initialOffset,
            final Host host
    ) {
        final long[] baseOffset = new long[]{Math.max(0L, Math.min(initialOffset, Math.max(0L, reader.getFileSize() - 8)))};
        final RomTileCodec.Format[] formatRef = new RomTileCodec.Format[]{RomTileCodec.Format.BPP4_GBA};
        final int[] widthTilesRef = new int[]{16};
        final int[] scaleRef = new int[]{4};
        final int[] palIdxRef = new int[]{2}; // Heat16 default

        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8));
        scroll.addView(root);

        final TextView status = new TextView(context);
        status.setTypeface(Typeface.MONOSPACE);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        status.setTextColor(0xFF58A6FF);
        root.addView(status, matchWrap());

        LinearLayout navRow = new LinearLayout(context);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText offInput = new EditText(context);
        offInput.setTypeface(Typeface.MONOSPACE);
        offInput.setSingleLine(true);
        offInput.setText(String.format(Locale.US, "%X", baseOffset[0]));
        Button goBtn = makeBtn(context, "Go", 0xFF1F6FEB);
        Button prevPageBtn = makeBtn(context, "-Page", 0xFF30363D);
        Button nextPageBtn = makeBtn(context, "+Page", 0xFF30363D);
        Button minusRow = makeBtn(context, "-1B", 0xFF30363D);
        Button plusRow = makeBtn(context, "+1B", 0xFF30363D);
        navRow.addView(offInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        addMargin(context, navRow, goBtn); addMargin(context, navRow, prevPageBtn);
        addMargin(context, navRow, nextPageBtn); addMargin(context, navRow, minusRow); addMargin(context, navRow, plusRow);
        root.addView(navRow, matchWrap());

        HorizontalScrollView optScroll = new HorizontalScrollView(context);
        LinearLayout optRow = new LinearLayout(context);
        optRow.setOrientation(LinearLayout.HORIZONTAL);
        optRow.setPadding(0, dp(context, 4), 0, dp(context, 6));
        final Button fmtBtn = makeBtn(context, formatRef[0].label, 0xFF21262D);
        final Button widthBtn = makeBtn(context, "W:16", 0xFF21262D);
        final Button zoomBtn = makeBtn(context, "Zoom:4x", 0xFF21262D);
        final Button palBtn = makeBtn(context, "Pal:Heat16", 0xFF21262D);
        optRow.addView(fmtBtn);
        addMargin(context, optRow, widthBtn);
        addMargin(context, optRow, zoomBtn);
        addMargin(context, optRow, palBtn);
        optScroll.addView(optRow);
        root.addView(optScroll, matchWrap());

        final RomTileCanvasView canvasView = new RomTileCanvasView(context);
        HorizontalScrollView canvasHScroll = new HorizontalScrollView(context);
        canvasHScroll.addView(canvasView);
        root.addView(canvasHScroll, matchWrap());

        TextView tip = new TextView(context);
        tip.setText("Tap any 8x8 tile above to inspect & edit its pixels.");
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tip.setTextColor(0xFF8B949E);
        tip.setPadding(0, dp(context, 6), 0, 0);
        root.addView(tip, matchWrap());

        final byte[][] lastBuf = new byte[1][];
        final Runnable reload = () -> {
            RomTileCodec.Format fmt = formatRef[0];
            int wantBytes = widthTilesRef[0] * TILES_HIGH * fmt.bytesPerTile;
            long avail = Math.max(0L, reader.getFileSize() - baseOffset[0]);
            int fetch = (int) Math.min(wantBytes, avail);
            if (fetch < fmt.bytesPerTile) {
                status.setText("Not enough bytes remaining at 0x" + Long.toHexString(baseOffset[0]).toUpperCase(Locale.US));
                canvasView.setSheetData(new byte[0], fmt, pickPal(palIdxRef[0]), widthTilesRef[0], TILES_HIGH, scaleRef[0]);
                return;
            }
            offInput.setText(String.format(Locale.US, "%X", baseOffset[0]));
            status.setText(String.format(Locale.US, "Offset: 0x%08X • %s • %d tiles (%d B)",
                    baseOffset[0], fmt.label, fetch / fmt.bytesPerTile, fetch));
            reader.readRangeAsync(baseOffset[0], fetch, new PagedFileReader.RangeCallback() {
                @Override public void onRangeRead(byte[] data) {
                    NavigableMap<Long, Byte> edits = patchSession.snapshotEdits();
                    PatchSession.applyToBuffer(edits, baseOffset[0], data, data.length);
                    lastBuf[0] = data;
                    canvasView.setSheetData(data, fmt, pickPal(palIdxRef[0]), widthTilesRef[0], TILES_HIGH, scaleRef[0]);
                }
                @Override public void onError(String message) {
                    ErrorScreen.show(context, "Tile Read Error", message);
                }
            });
        };

        goBtn.setOnClickListener(v -> {
            String raw = offInput.getText().toString().trim();
            if (raw.startsWith("0x") || raw.startsWith("0X")) raw = raw.substring(2);
            try {
                long off = Long.parseLong(raw, 16);
                baseOffset[0] = Math.max(0L, Math.min(off, Math.max(0L, reader.getFileSize() - 1)));
                reload.run();
            } catch (NumberFormatException e) { ErrorScreen.show(context, "Invalid Offset", "Enter a hex offset."); }
        });
        prevPageBtn.setOnClickListener(v -> {
            int step = widthTilesRef[0] * TILES_HIGH * formatRef[0].bytesPerTile;
            baseOffset[0] = Math.max(0L, baseOffset[0] - step); reload.run();
        });
        nextPageBtn.setOnClickListener(v -> {
            int step = widthTilesRef[0] * TILES_HIGH * formatRef[0].bytesPerTile;
            baseOffset[0] = Math.min(Math.max(0L, reader.getFileSize() - formatRef[0].bytesPerTile), baseOffset[0] + step); reload.run();
        });
        minusRow.setOnClickListener(v -> { baseOffset[0] = Math.max(0L, baseOffset[0] - 1); reload.run(); });
        plusRow.setOnClickListener(v -> { baseOffset[0] = Math.min(Math.max(0L, reader.getFileSize() - 1), baseOffset[0] + 1); reload.run(); });

        fmtBtn.setOnClickListener(v -> {
            RomTileCodec.Format[] vals = RomTileCodec.Format.values();
            formatRef[0] = vals[(formatRef[0].ordinal() + 1) % vals.length];
            fmtBtn.setText(formatRef[0].label); reload.run();
        });
        widthBtn.setOnClickListener(v -> {
            widthTilesRef[0] = (widthTilesRef[0] == 16) ? 8 : 16;
            widthBtn.setText("W:" + widthTilesRef[0]); reload.run();
        });
        zoomBtn.setOnClickListener(v -> {
            scaleRef[0] = (scaleRef[0] == 4) ? 6 : (scaleRef[0] == 6 ? 2 : 4);
            zoomBtn.setText("Zoom:" + scaleRef[0] + "x"); reload.run();
        });
        palBtn.setOnClickListener(v -> {
            palIdxRef[0] = (palIdxRef[0] + 1) % 3;
            palBtn.setText(palName(palIdxRef[0])); reload.run();
        });

        canvasView.setOnTileTapListener(tileIdx -> {
            byte[] buf = lastBuf[0];
            RomTileCodec.Format fmt = formatRef[0];
            if (buf == null || tileIdx * fmt.bytesPerTile + fmt.bytesPerTile > buf.length) return;
            long tileOff = baseOffset[0] + (long) tileIdx * fmt.bytesPerTile;
            int[] px = RomTileCodec.decodeTile(buf, tileIdx * fmt.bytesPerTile, fmt);
            showTilePixelEditor(context, tileOff, px, fmt, pickPal(palIdxRef[0]), host, reload);
        });

        new AlertDialog.Builder(context).setTitle("ROM Tile Viewer").setView(scroll)
                .setNegativeButton("Close", null).show();
        reload.run();
    }

    private static void showTilePixelEditor(
            Context context, long tileOffset, int[] pixels, RomTileCodec.Format fmt,
            int[] palette, Host host, Runnable reloadSheet
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8));

        final int[] activeColorIdx = new int[]{Math.min(1, fmt.colorCount - 1)};
        final TextView info = new TextView(context);
        info.setTypeface(Typeface.MONOSPACE);
        info.setText(String.format(Locale.US, "Tile @ 0x%08X (%s) • Pen Color #%d", tileOffset, fmt.label, activeColorIdx[0]));
        root.addView(info, matchWrap());

        HorizontalScrollView palScroll = new HorizontalScrollView(context);
        LinearLayout palRow = new LinearLayout(context);
        palRow.setOrientation(LinearLayout.HORIZONTAL);
        palRow.setPadding(0, dp(context, 6), 0, dp(context, 8));
        int swatchMax = Math.min(16, fmt.colorCount);
        for (int ci = 0; ci < swatchMax; ci++) {
            final int idx = (fmt == RomTileCodec.Format.BPP8_GBA) ? (ci * 17) : ci;
            Button sw = makeBtn(context, Integer.toHexString(ci).toUpperCase(Locale.US),
                    RomTileCodec.resolveColor(fmt, idx, palette));
            sw.setTextColor((ci < 4) ? 0xFF8B949E : 0xFF000000);
            sw.setOnClickListener(v -> {
                activeColorIdx[0] = idx;
                info.setText(String.format(Locale.US, "Tile @ 0x%08X (%s) • Pen Color #%d", tileOffset, fmt.label, idx));
            });
            addMargin(context, palRow, sw);
        }
        palScroll.addView(palRow);
        root.addView(palScroll, matchWrap());

        int pxScale = dp(context, 28);
        final RomTileCanvasView editorView = new RomTileCanvasView(context);
        editorView.setSingleTileEditor(pixels, fmt, palette, pxScale);
        editorView.setOnPixelPaintListener((x, y) -> {
            pixels[y * 8 + x] = activeColorIdx[0];
            editorView.invalidate();
        });
        LinearLayout center = new LinearLayout(context);
        center.setGravity(Gravity.CENTER_HORIZONTAL);
        center.addView(editorView);
        root.addView(center, matchWrap());

        new AlertDialog.Builder(context).setTitle("Edit Tile 8x8 Pixels").setView(root)
                .setPositiveButton("Save Tile Patch", (d, w) -> {
                    byte[] encoded = RomTileCodec.encodeTile(pixels, fmt);
                    host.onApplyTileBytes(tileOffset, encoded, reloadSheet);
                })
                .setNeutralButton("Jump Hex", (d, w) -> host.onJumpToOffset(tileOffset))
                .setNegativeButton("Cancel", null).show();
    }

    private static int[] pickPal(int i) {
        return (i == 0) ? RomTileCodec.PAL_DMG_GREEN : (i == 1 ? RomTileCodec.PAL_GRAYSCALE : RomTileCodec.PAL_HEAT16);
    }
    private static String palName(int i) { return (i == 0) ? "Pal:DMG" : (i == 1 ? "Pal:Gray" : "Pal:Heat16"); }
    private static Button makeBtn(Context c, String label, int bg) {
        Button b = new Button(c); b.setText(label); b.setAllCaps(false); b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg); b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(c, 9), dp(c, 6), dp(c, 9), dp(c, 6));
        return b;
    }
    private static void addMargin(Context c, LinearLayout p, android.view.View v) {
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
