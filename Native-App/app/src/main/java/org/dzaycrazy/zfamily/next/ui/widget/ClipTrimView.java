package org.dzaycrazy.zfamily.next.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * Khung chọn đoạn nhạc cho "Đặt tin của bạn" (web: `status.js` stTrim): sóng nhạc và một khung [ ] kéo được.
 * Kéo thân khung để dời, kéo hai tay nắm hai đầu để đổi độ dài, giữa [minSec] và [maxSec].
 * Viết bằng Java vì là View tự vẽ xử lý cảm ứng liên tục; Compose nhúng qua AndroidView (xem ClipTrim.kt).
 */
public class ClipTrimView extends View {
    public interface Listener {
        void onClip(float startSec, float lenSec);
    }

    private static final int NONE = 0, MOVE = 1, LEFT = 2, RIGHT = 3;

    private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float density;
    private final float barW;
    private final float gap;
    private final float grab;

    private float[] amps = new float[0];
    private float total = 180f;
    private float minLen = 5f;
    private float maxLen = 30f;
    private float start = 0f;
    private float len = 15f;
    private int drag = NONE;
    private float downX;
    private float downStart;
    private float downLen;
    private Listener listener;

    public ClipTrimView(Context c) { this(c, null); }

    public ClipTrimView(Context c, AttributeSet a) {
        super(c, a);
        density = c.getResources().getDisplayMetrics().density;
        barW = 3f * density;
        gap = 2f * density;
        grab = 24f * density;
        dim.setColor(0xFF3A3A3F);
        lit.setColor(0xFFECECEE);
        handle.setColor(0xFFD0D0D4);
        edge.setColor(0xFFD0D0D4);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(2f * density);
    }

    public void setListener(Listener l) { listener = l; }

    public void setColors(int dimColor, int litColor, int handleColor) {
        dim.setColor(dimColor);
        lit.setColor(litColor);
        handle.setColor(handleColor);
        edge.setColor(handleColor);
        invalidate();
    }

    /** Độ dài cả bài và giới hạn độ dài đoạn (giây). [seed] chọn hình sóng giả khi chưa có dữ liệu sóng thật. */
    public void setTrack(float totalSec, float minSec, float maxSec, long seed) {
        total = Math.max(1f, totalSec);
        minLen = Math.min(minSec, total);
        maxLen = Math.max(minLen, Math.min(maxSec, total));
        amps = WaveformView.pseudo(96, seed);
        applyClip(start, len);
        invalidate();
    }

    public void setClip(float startSec, float lenSec) {
        if (drag != NONE) return;
        applyClip(startSec, lenSec);
        invalidate();
    }

    public float getStartSec() { return start; }

    public float getLenSec() { return len; }

    private void applyClip(float s, float l) {
        len = Math.max(minLen, Math.min(maxLen, l));
        start = Math.max(0f, Math.min(total - len, s));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float x0 = w * start / total;
        float x1 = w * (start + len) / total;
        float step = barW + gap;
        int n = Math.max(1, (int) ((w + gap) / step));
        float cy = h / 2f;
        for (int i = 0; i < n; i++) {
            float amp = amps.length == 0 ? 0.3f : amps[Math.min(amps.length - 1, (int) ((long) i * amps.length / n))];
            float half = Math.max(barW / 2f, amp * (h - 8f * density) / 2f);
            float left = i * step;
            float mid = left + barW / 2f;
            rect.set(left, cy - half, left + barW, cy + half);
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, mid >= x0 && mid <= x1 ? lit : dim);
        }
        float inset = edge.getStrokeWidth() / 2f;
        canvas.drawLine(x0, inset, x1, inset, edge);
        canvas.drawLine(x0, h - inset, x1, h - inset, edge);
        float hw = 6f * density;
        rect.set(x0 - hw / 2f, 0, x0 + hw / 2f, h);
        canvas.drawRoundRect(rect, hw / 2f, hw / 2f, handle);
        rect.set(x1 - hw / 2f, 0, x1 + hw / 2f, h);
        canvas.drawRoundRect(rect, hw / 2f, hw / 2f, handle);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int w = getWidth();
        if (w <= 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float x0 = w * start / total;
                float x1 = w * (start + len) / total;
                float x = e.getX();
                if (Math.abs(x - x0) <= grab / 2f) drag = LEFT;
                else if (Math.abs(x - x1) <= grab / 2f) drag = RIGHT;
                else if (x > x0 && x < x1) drag = MOVE;
                else return false;
                downX = x;
                downStart = start;
                downLen = len;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (drag == NONE) return false;
                float d = (e.getX() - downX) / w * total;
                if (drag == MOVE) {
                    start = Math.max(0f, Math.min(total - downLen, downStart + d));
                    len = downLen;
                } else if (drag == LEFT) {
                    float end = downStart + downLen;
                    float s = Math.max(Math.max(0f, end - maxLen), Math.min(end - minLen, downStart + d));
                    start = s;
                    len = end - s;
                } else {
                    len = Math.max(minLen, Math.min(Math.min(maxLen, total - downStart), downLen + d));
                    start = downStart;
                }
                invalidate();
                if (listener != null) listener.onClip(start, len);
                return true;
            }
            case MotionEvent.ACTION_UP:
                performClick();
                drag = NONE;
                return true;
            case MotionEvent.ACTION_CANCEL:
                drag = NONE;
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(getSuggestedMinimumWidth(), wSpec), resolveSize(Math.round(56f * density), hSpec));
    }
}
