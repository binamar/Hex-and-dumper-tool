package com.binlab.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

public final class RomTileCanvasView extends View {

    public interface OnTileTapListener {
        void onTileTapped(int tileIndex);
    }

    public interface OnPixelPaintListener {
        void onPixelPainted(int pixelX, int pixelY);
    }

    private final Paint fillPaint = new Paint();
    private final Paint gridPaint = new Paint();

    private byte[] tileData = new byte[0];
    private RomTileCodec.Format format = RomTileCodec.Format.BPP4_GBA;
    private int[] palette = RomTileCodec.PAL_HEAT16;
    private int tilesWide = 16;
    private int tilesHigh = 12;
    private int pixelScale = 3;

    private int[] singleTilePixels = null;
    private boolean singlePixelMode = false;

    private OnTileTapListener tileTapListener;
    private OnPixelPaintListener pixelPaintListener;

    public RomTileCanvasView(Context context) {
        super(context);
        fillPaint.setStyle(Paint.Style.FILL);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setColor(0x5530363D);
        gridPaint.setStrokeWidth(1f);
    }

    public void setSheetData(byte[] data, RomTileCodec.Format format, int[] palette,
                             int tilesWide, int tilesHigh, int pixelScale) {
        this.singlePixelMode = false;
        this.tileData = (data != null) ? data : new byte[0];
        this.format = format;
        this.palette = palette;
        this.tilesWide = Math.max(1, tilesWide);
        this.tilesHigh = Math.max(1, tilesHigh);
        this.pixelScale = Math.max(1, pixelScale);
        requestLayout();
        invalidate();
    }

    public void setSingleTileEditor(int[] pixels64, RomTileCodec.Format format, int[] palette, int pixelScale) {
        this.singlePixelMode = true;
        this.singleTilePixels = pixels64;
        this.format = format;
        this.palette = palette;
        this.pixelScale = Math.max(8, pixelScale);
        requestLayout();
        invalidate();
    }

    public void setOnTileTapListener(OnTileTapListener listener) { this.tileTapListener = listener; }
    public void setOnPixelPaintListener(OnPixelPaintListener listener) { this.pixelPaintListener = listener; }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = singlePixelMode ? (8 * pixelScale) : (tilesWide * 8 * pixelScale);
        int h = singlePixelMode ? (8 * pixelScale) : (tilesHigh * 8 * pixelScale);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(0xFF0D1117);
        if (singlePixelMode) {
            if (singleTilePixels == null || singleTilePixels.length < 64) return;
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    fillPaint.setColor(RomTileCodec.resolveColor(format, singleTilePixels[y * 8 + x], palette));
                    float l = x * pixelScale, t = y * pixelScale;
                    canvas.drawRect(l, t, l + pixelScale, t + pixelScale, fillPaint);
                    canvas.drawRect(l, t, l + pixelScale, t + pixelScale, gridPaint);
                }
            }
            return;
        }

        int bpt = format.bytesPerTile;
        int totalTiles = tileData.length / bpt;
        int maxTiles = Math.min(totalTiles, tilesWide * tilesHigh);
        for (int idx = 0; idx < maxTiles; idx++) {
            int[] px = RomTileCodec.decodeTile(tileData, idx * bpt, format);
            int tx = (idx % tilesWide) * 8 * pixelScale;
            int ty = (idx / tilesWide) * 8 * pixelScale;
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    fillPaint.setColor(RomTileCodec.resolveColor(format, px[y * 8 + x], palette));
                    float l = tx + x * pixelScale;
                    float t = ty + y * pixelScale;
                    canvas.drawRect(l, t, l + pixelScale, t + pixelScale, fillPaint);
                }
            }
        }
        for (int gx = 0; gx <= tilesWide; gx++) {
            float x = gx * 8 * pixelScale;
            canvas.drawLine(x, 0, x, tilesHigh * 8 * pixelScale, gridPaint);
        }
        for (int gy = 0; gy <= tilesHigh; gy++) {
            float y = gy * 8 * pixelScale;
            canvas.drawLine(0, y, tilesWide * 8 * pixelScale, y, gridPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getAction();
        if (singlePixelMode && pixelPaintListener != null) {
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                int px = (int) (event.getX() / pixelScale);
                int py = (int) (event.getY() / pixelScale);
                if (px >= 0 && px < 8 && py >= 0 && py < 8) pixelPaintListener.onPixelPainted(px, py);
                return true;
            }
        } else if (!singlePixelMode && tileTapListener != null && action == MotionEvent.ACTION_UP) {
            int tx = (int) (event.getX() / (8f * pixelScale));
            int ty = (int) (event.getY() / (8f * pixelScale));
            if (tx >= 0 && tx < tilesWide && ty >= 0 && ty < tilesHigh) {
                int tileIdx = ty * tilesWide + tx;
                if (tileIdx * format.bytesPerTile + format.bytesPerTile <= tileData.length) {
                    tileTapListener.onTileTapped(tileIdx);
                }
            }
            return true;
        }
        return super.onTouchEvent(event);
    }
}
