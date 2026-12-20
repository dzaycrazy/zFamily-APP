package org.dzaycrazy.zfamily.next.ui.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * Bộ cắt ảnh đại diện / ảnh bìa (web: `openCropper` trong `account.js`): ảnh nằm dưới một khung cố định, chụm hai ngón để thu phóng
 * (100% đến 400%), kéo để dời, phần ngoài khung tối đi. Ảnh đại diện khung vuông có vòng tròn, ảnh bìa khung 3:1.
 * Viết bằng Java vì là View tự vẽ xử lý cử chỉ; Compose nhúng qua AndroidView (xem CropScreen.kt).
 */
public class CropView extends View {
    public interface Listener {
        /** Mức thu phóng hiện tại, 1 = vừa khít khung, tối đa [#MAX_ZOOM]. */
        void onZoom(float zoom);
    }

    public static final float MAX_ZOOM = 4f;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path dimPath = new Path();
    private final RectF frame = new RectF();
    private final Matrix matrix = new Matrix();
    private final ScaleGestureDetector scaler;
    private final float margin;

    private Bitmap bitmap;
    private float aspect = 1f;
    private boolean circle = true;
    private float minScale = 1f;
    private float scale = 1f;
    private float tx;
    private float ty;
    private float lastX;
    private float lastY;
    private Listener listener;

    public CropView(Context c) { this(c, null); }

    public CropView(Context c, AttributeSet a) {
        super(c, a);
        float d = c.getResources().getDisplayMetrics().density;
        margin = 24f * d;
        dim.setColor(0xB3000000);
        ring.setColor(0xFFFFFFFF);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2f * d);
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector det) {
                zoomAround(det.getFocusX(), det.getFocusY(), scale * det.getScaleFactor());
                return true;
            }
        });
    }

    public void setListener(Listener l) { listener = l; }

    /** [ratio] = rộng / cao của khung (1 cho ảnh đại diện, 3 cho ảnh bìa); [round] vẽ khung tròn. */
    public void setShape(float ratio, boolean round) {
        aspect = ratio > 0f ? ratio : 1f;
        circle = round;
        layoutFrame();
        invalidate();
    }

    public void setBitmap(Bitmap b) {
        bitmap = b;
        layoutFrame();
        invalidate();
    }

    public float getZoom() { return minScale > 0f ? scale / minScale : 1f; }

    /** Đặt mức thu phóng 1..[#MAX_ZOOM] quanh tâm khung. */
    public void setZoom(float zoom) {
        if (bitmap == null) return;
        float z = Math.max(1f, Math.min(MAX_ZOOM, zoom));
        zoomAround(frame.centerX(), frame.centerY(), minScale * z);
    }

    /** Về cỡ vừa khít, ảnh ở giữa khung. */
    public void reset() {
        layoutFrame();
        invalidate();
    }

    /**
     * Cắt đúng vùng trong khung từ ảnh gốc, rộng tối đa [maxWidth] (không phóng to quá cỡ nguồn). Trả về null nếu chưa có ảnh.
     * Ảnh đại diện nên gọi với 2160, ảnh bìa với 3840 như giới hạn của server.
     */
    public Bitmap crop(int maxWidth) {
        if (bitmap == null || frame.isEmpty()) return null;
        int bw = bitmap.getWidth();
        int bh = bitmap.getHeight();
        int sx = clamp(Math.round((frame.left - tx) / scale), 0, bw - 1);
        int sy = clamp(Math.round((frame.top - ty) / scale), 0, bh - 1);
        int sw = Math.max(1, Math.min(Math.round(frame.width() / scale), bw - sx));
        int sh = Math.max(1, Math.min(Math.round(frame.height() / scale), bh - sy));
        Bitmap region = Bitmap.createBitmap(bitmap, sx, sy, sw, sh);
        int ow = Math.max(1, Math.min(maxWidth, sw));
        int oh = Math.max(1, Math.round(ow / aspect));
        return ow == sw && oh == sh ? region : Bitmap.createScaledBitmap(region, ow, oh, true);
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private void layoutFrame() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float fw = w - 2f * margin;
        float fh = fw / aspect;
        if (fh > h - 2f * margin) {
            fh = h - 2f * margin;
            fw = fh * aspect;
        }
        frame.set((w - fw) / 2f, (h - fh) / 2f, (w + fw) / 2f, (h + fh) / 2f);
        dimPath.reset();
        dimPath.setFillType(Path.FillType.EVEN_ODD);
        dimPath.addRect(0, 0, w, h, Path.Direction.CW);
        if (circle) dimPath.addOval(frame, Path.Direction.CW);
        else dimPath.addRect(frame, Path.Direction.CW);
        if (bitmap == null) return;
        minScale = Math.max(frame.width() / bitmap.getWidth(), frame.height() / bitmap.getHeight());
        scale = minScale;
        tx = frame.centerX() - bitmap.getWidth() * scale / 2f;
        ty = frame.centerY() - bitmap.getHeight() * scale / 2f;
        notifyZoom();
    }

    private void zoomAround(float fx, float fy, float target) {
        if (bitmap == null) return;
        float next = Math.max(minScale, Math.min(minScale * MAX_ZOOM, target));
        float k = next / scale;
        tx = fx - (fx - tx) * k;
        ty = fy - (fy - ty) * k;
        scale = next;
        constrain();
        notifyZoom();
        invalidate();
    }

    /** Giữ ảnh luôn phủ kín khung, không để lộ nền. */
    private void constrain() {
        float iw = bitmap.getWidth() * scale;
        float ih = bitmap.getHeight() * scale;
        tx = Math.min(frame.left, Math.max(frame.right - iw, tx));
        ty = Math.min(frame.top, Math.max(frame.bottom - ih, ty));
    }

    private void notifyZoom() {
        if (listener != null) listener.onZoom(getZoom());
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutFrame();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bitmap != null) {
            matrix.setScale(scale, scale);
            matrix.postTranslate(tx, ty);
            canvas.drawBitmap(bitmap, matrix, bitmapPaint);
        }
        canvas.drawPath(dimPath, dim);
        if (circle) canvas.drawOval(frame, ring);
        else canvas.drawRect(frame, ring);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (bitmap == null) return false;
        scaler.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = e.getX();
                lastY = e.getY();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!scaler.isInProgress() && e.getPointerCount() == 1) {
                    tx += e.getX() - lastX;
                    ty += e.getY() - lastY;
                    constrain();
                    invalidate();
                }
                lastX = e.getX();
                lastY = e.getY();
                return true;
            case MotionEvent.ACTION_POINTER_UP: {
                int keep = e.getActionIndex() == 0 ? 1 : 0;
                lastX = e.getX(keep);
                lastY = e.getY(keep);
                return true;
            }
            case MotionEvent.ACTION_UP:
                performClick();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
