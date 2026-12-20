package org.dzaycrazy.zfamily.next.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Hàng thanh tiến trình đầu trình xem story (web: `story-viewer-progress-row`): mỗi story một đoạn,
 * đoạn trước đoạn đang xem tô đầy, đoạn đang xem tô theo tiến độ, đoạn sau để trống.
 * Viết bằng Java vì vẽ lại mỗi khung hình khi story chạy; Compose nhúng qua AndroidView (xem StoryProgress.kt).
 */
public class StoryProgressView extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF seg = new RectF();
    private final float gapPx;
    private final float heightPx;
    private int count = 1;
    private int active = 0;
    private float fraction = 0f;

    public StoryProgressView(Context c) { this(c, null); }

    public StoryProgressView(Context c, AttributeSet a) {
        super(c, a);
        float d = c.getResources().getDisplayMetrics().density;
        gapPx = 3f * d;
        heightPx = 3f * d;
        track.setColor(0x59FFFFFF);
        fill.setColor(0xFFFFFFFF);
    }

    public void setColors(int trackColor, int fillColor) {
        track.setColor(trackColor);
        fill.setColor(fillColor);
        invalidate();
    }

    /** [count] đoạn, [active] là chỉ số đoạn đang chạy (0..count-1), [fraction] 0..1 là tiến độ của nó. */
    public void setProgress(int count, int active, float fraction) {
        this.count = Math.max(1, count);
        this.active = Math.max(0, Math.min(active, this.count - 1));
        this.fraction = Math.max(0f, Math.min(1f, fraction));
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(getSuggestedMinimumWidth(), w), (int) Math.ceil(heightPx));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float total = getWidth() - gapPx * (count - 1);
        float each = total / count;
        float r = heightPx / 2f;
        for (int i = 0; i < count; i++) {
            float left = i * (each + gapPx);
            seg.set(left, 0f, left + each, heightPx);
            canvas.drawRoundRect(seg, r, r, track);
            float done = i < active ? 1f : (i == active ? fraction : 0f);
            if (done > 0f) {
                seg.set(left, 0f, left + each * done, heightPx);
                canvas.drawRoundRect(seg, r, r, fill);
            }
        }
    }
}
