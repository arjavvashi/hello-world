package com.eyeredness.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * Shows the photo under a fixed oval in the middle of the view.
 * Drag to move the photo, pinch to zoom, so the oval sits on the white of the eye.
 */
public class EyeSelectView extends View {

    public interface OnChangeListener { void onImageMoved(); }

    private Bitmap bitmap;
    private Bitmap mask;
    private int maskLeft, maskTop;
    private final Matrix matrix = new Matrix();
    private float scale = 1f, tx = 0f, ty = 0f;
    private float minScale = 1f;

    /** Oval size as a fraction of the view width / height. */
    private float ovalW = 0.45f, ovalH = 0.22f;

    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint ovalPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadePaint = new Paint();
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shadePath = new Path();
    private final ScaleGestureDetector scaler;
    private float lastX, lastY;
    private int activePointer = -1;
    private OnChangeListener listener;

    public EyeSelectView(Context ctx) {
        super(ctx);
        setBackgroundColor(0xFF101418);
        ovalPaint.setStyle(Paint.Style.STROKE);
        ovalPaint.setColor(Color.YELLOW);
        ovalPaint.setStrokeWidth(4f * getResources().getDisplayMetrics().density);
        shadePaint.setColor(0x66000000);
        textPaint.setColor(0xFFCCCCCC);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(16f * getResources().getDisplayMetrics().scaledDensity);

        scaler = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float ns = Math.max(minScale * 0.5f, Math.min(scale * d.getScaleFactor(), minScale * 30f));
                float k = ns / scale;
                tx = d.getFocusX() - (d.getFocusX() - tx) * k;
                ty = d.getFocusY() - (d.getFocusY() - ty) * k;
                scale = ns;
                moved();
                return true;
            }
        });
    }

    public void setOnChangeListener(OnChangeListener l) { listener = l; }

    public boolean hasImage() { return bitmap != null; }

    public Bitmap getBitmap() { return bitmap; }

    public void setBitmap(Bitmap b) {
        bitmap = b;
        mask = null;
        fit();
        invalidate();
    }

    public void setOvalSize(float wFrac, float hFrac) {
        ovalW = wFrac;
        ovalH = hFrac;
        invalidate();
    }

    public void setMask(Bitmap m, int left, int top) {
        mask = m;
        maskLeft = left;
        maskTop = top;
        invalidate();
    }

    /** Oval in image pixel coordinates: {cx, cy, rx, ry}. */
    public float[] ovalInImage() {
        float vcx = getWidth() / 2f, vcy = getHeight() / 2f;
        float rx = getWidth() * ovalW / 2f, ry = getHeight() * ovalH / 2f;
        return new float[]{(vcx - tx) / scale, (vcy - ty) / scale, rx / scale, ry / scale};
    }

    private void fit() {
        if (bitmap == null || getWidth() == 0) return;
        minScale = Math.min((float) getWidth() / bitmap.getWidth(), (float) getHeight() / bitmap.getHeight());
        scale = minScale;
        tx = (getWidth() - bitmap.getWidth() * scale) / 2f;
        ty = (getHeight() - bitmap.getHeight() * scale) / 2f;
    }

    private void moved() {
        if (mask != null) mask = null;
        invalidate();
        if (listener != null) listener.onImageMoved();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        fit();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (bitmap == null) {
            c.drawText("Take or choose a close-up photo of the eye", w / 2f, h / 2f, textPaint);
            return;
        }
        matrix.reset();
        matrix.postScale(scale, scale);
        matrix.postTranslate(tx, ty);
        c.drawBitmap(bitmap, matrix, bmpPaint);
        if (mask != null) {
            c.save();
            c.concat(matrix);
            c.drawBitmap(mask, maskLeft, maskTop, null);
            c.restore();
        }
        float rx = w * ovalW / 2f, ry = h * ovalH / 2f;
        RectF oval = new RectF(w / 2f - rx, h / 2f - ry, w / 2f + rx, h / 2f + ry);
        shadePath.reset();
        shadePath.setFillType(Path.FillType.EVEN_ODD);
        shadePath.addRect(0, 0, w, h, Path.Direction.CW);
        shadePath.addOval(oval, Path.Direction.CW);
        c.drawPath(shadePath, shadePaint);
        c.drawOval(oval, ovalPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (bitmap == null) return true;
        scaler.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                activePointer = e.getPointerId(0);
                lastX = e.getX();
                lastY = e.getY();
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                int up = e.getActionIndex();
                if (e.getPointerId(up) == activePointer) {
                    int ni = up == 0 ? 1 : 0;
                    activePointer = e.getPointerId(ni);
                    lastX = e.getX(ni);
                    lastY = e.getY(ni);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                int i = e.findPointerIndex(activePointer);
                if (i < 0) break;
                float x = e.getX(i), y = e.getY(i);
                if (!scaler.isInProgress()) {
                    tx += x - lastX;
                    ty += y - lastY;
                    moved();
                }
                lastX = x;
                lastY = y;
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                activePointer = -1;
                break;
        }
        return true;
    }
}
