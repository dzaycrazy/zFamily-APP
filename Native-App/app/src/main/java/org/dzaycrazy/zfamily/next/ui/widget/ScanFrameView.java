package org.dzaycrazy.zfamily.next.ui.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Lớp phủ khung quét mã QR (web: `.zqs-frame` trong `zf-qr-scan.js`): nền tối, ô vuông bo góc để lộ camera,
 * bốn góc trắng và một vạch quét chạy lên xuống. Chỉ vẽ, không đọc camera; xem trước camera gắn ở giai đoạn logic.
 */
public class ScanFrameView extends View {
    private static final float FRAME_RATIO = 0.68f;
    private static final float MAX_FRAME_DP = 300f;

    private final Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path maskPath = new Path();
    private final Path cornerPath = new Path();
    private final RectF frame = new RectF();
    private final RectF arc = new RectF();
    private final float density;
    private ValueAnimator sweep;
    private float t;

    public ScanFrameView(Context c) { this(c, null); }

    public ScanFrameView(Context c, AttributeSet a) {
        super(c, a);
        density = c.getResources().getDisplayMetrics().density;
        mask.setColor(0x8C000000);
        corner.setColor(0xFFFFFFFF);
        corner.setStyle(Paint.Style.STROKE);
        corner.setStrokeWidth(4f * density);
        corner.setStrokeCap(Paint.Cap.ROUND);
        line.setColor(0xCCFFFFFF);
        line.setStrokeWidth(2f * density);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Khung quét theo toạ độ của View này; Compose/Activity dùng để đặt chữ ngay dưới khung. */
    public RectF getFrame() { return new RectF(frame); }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float side = Math.min(Math.min(w, h) * FRAME_RATIO, MAX_FRAME_DP * density);
        float cx = w / 2f;
        float cy = h * 0.42f;
        frame.set(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f);
        float r = 22f * density;
        maskPath.reset();
        maskPath.setFillType(Path.FillType.EVEN_ODD);
        maskPath.addRect(0, 0, w, h, Path.Direction.CW);
        maskPath.addRoundRect(frame, r, r, Path.Direction.CW);
        buildCorners(r, 34f * density);
    }

    private void buildCorners(float r, float armLen) {
        float l = frame.left, tp = frame.top, rt = frame.right, b = frame.bottom;
        cornerPath.reset();
        cornerPath.moveTo(l, tp + armLen);
        cornerPath.lineTo(l, tp + r);
        arc.set(l, tp, l + 2 * r, tp + 2 * r);
        cornerPath.arcTo(arc, 180f, 90f);
        cornerPath.lineTo(l + armLen, tp);

        cornerPath.moveTo(rt - armLen, tp);
        cornerPath.lineTo(rt - r, tp);
        arc.set(rt - 2 * r, tp, rt, tp + 2 * r);
        cornerPath.arcTo(arc, 270f, 90f);
        cornerPath.lineTo(rt, tp + armLen);

        cornerPath.moveTo(rt, b - armLen);
        cornerPath.lineTo(rt, b - r);
        arc.set(rt - 2 * r, b - 2 * r, rt, b);
        cornerPath.arcTo(arc, 0f, 90f);
        cornerPath.lineTo(rt - armLen, b);

        cornerPath.moveTo(l + armLen, b);
        cornerPath.lineTo(l + r, b);
        arc.set(l, b - 2 * r, l + 2 * r, b);
        cornerPath.arcTo(arc, 90f, 90f);
        cornerPath.lineTo(l, b - armLen);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (frame.isEmpty()) return;
        canvas.drawPath(maskPath, mask);
        canvas.drawPath(cornerPath, corner);
        float y = frame.top + frame.height() * (0.08f + 0.84f * t);
        canvas.drawLine(frame.left + frame.width() * 0.08f, y, frame.right - frame.width() * 0.08f, y, line);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        sweep = ValueAnimator.ofFloat(0f, 1f);
        sweep.setDuration(2200L);
        sweep.setInterpolator(new LinearInterpolator());
        sweep.setRepeatCount(ValueAnimator.INFINITE);
        sweep.setRepeatMode(ValueAnimator.REVERSE);
        sweep.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
        sweep.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (sweep != null) {
            sweep.cancel();
            sweep = null;
        }
        super.onDetachedFromWindow();
    }
}
