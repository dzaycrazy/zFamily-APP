package org.dzaycrazy.zfamily.next.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Sóng âm của tin nhắn thoại: các thanh đứng cách đều, phần đã phát tô đậm, phần chưa phát tô nhạt.
 * Viết bằng Java vì là View tự vẽ chạy mỗi khung hình khi phát; Compose nhúng qua AndroidView (xem Waveform.kt).
 * Server chưa lưu dữ liệu sóng (xem Readme.md), nên khi chưa có mảng biên độ thì Waveform.kt đưa vào chuỗi giả từ {@link #pseudo}.
 */
public class WaveformView extends View {
    private final Paint played = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rest = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private float[] amps = new float[0];
    private float progress = 0f;
    private float barWidthPx;
    private float gapPx;

    public WaveformView(Context c) { this(c, null); }

    public WaveformView(Context c, AttributeSet a) {
        super(c, a);
        float d = c.getResources().getDisplayMetrics().density;
        barWidthPx = 3f * d;
        gapPx = 2f * d;
        played.setColor(0xFFECECEE);
        rest.setColor(0xFF4A4A50);
    }

    /** Biên độ từng thanh, mỗi giá trị trong khoảng 0..1. Mảng rỗng = vẽ sóng giả từ [seed]. */
    public void setAmplitudes(float[] values) {
        amps = values == null ? new float[0] : values.clone();
        invalidate();
    }

    /** Tiến độ phát 0..1. */
    public void setProgress(float p) {
        float v = Math.max(0f, Math.min(1f, p));
        if (v != progress) { progress = v; invalidate(); }
    }

    public void setColors(int playedColor, int restColor) {
        played.setColor(playedColor);
        rest.setColor(restColor);
        invalidate();
    }

    /** Chuỗi biên độ giả, ổn định theo [seed] (cùng một tin luôn ra cùng một hình). */
    public static float[] pseudo(int count, long seed) {
        float[] out = new float[Math.max(count, 0)];
        long x = seed ^ 0x9E3779B97F4A7C15L;
        for (int i = 0; i < out.length; i++) {
            x ^= x << 13; x ^= x >>> 7; x ^= x << 17;
            float r = ((x >>> 11) & 0x1FFFFF) / (float) 0x1FFFFF;
            out[i] = 0.18f + 0.82f * r;
        }
        return out;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float step = barWidthPx + gapPx;
        int n = Math.max(1, (int) ((w + gapPx) / step));
        float[] a = amps.length == n ? amps : resample(amps.length == 0 ? pseudo(n, 7L) : amps, n);
        float cy = h / 2f;
        float playedX = w * progress;
        for (int i = 0; i < n; i++) {
            float half = Math.max(barWidthPx / 2f, a[i] * h / 2f);
            float left = i * step;
            bar.set(left, cy - half, left + barWidthPx, cy + half);
            canvas.drawRoundRect(bar, barWidthPx / 2f, barWidthPx / 2f, (left + barWidthPx / 2f) <= playedX ? played : rest);
        }
    }

    private static float[] resample(float[] src, int n) {
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            int j = Math.min(src.length - 1, (int) ((long) i * src.length / n));
            out[i] = src[j];
        }
        return out;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float d = getResources().getDisplayMetrics().density;
        int defH = Math.round(32f * d);
        setMeasuredDimension(resolveSize(getSuggestedMinimumWidth(), wSpec), resolveSize(defH, hSpec));
    }
}
