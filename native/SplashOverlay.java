package org.dzaycrazy.zfamily;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.widget.FrameLayout;

/**
 * Màn hình mở app: nền đen → tên app hiện từng ký tự (trồi lên từ một "khe" cắt) → đường kẻ mảnh vẽ từ giữa ra
 * → dòng phụ hiện dần → giữ (đường kẻ thở nhẹ = đang tải) → chữ trôi lên + mờ đi, đường kẻ co về giữa
 * → mảng đen mép cong trượt lên, lộ trang web. Từ lúc lộ trang trở đi là phần của web/server.
 *
 * Bố cục: tên app / đường kẻ / dòng phụ có CÙNG bề ngang (dòng phụ tự giãn chữ cho khớp), cả khối căn giữa, cao hơn
 * tâm màn hình một chút (45%) cho cân mắt. Không glow, không gradient, không chấm nhảy.
 *
 * Mượt: toàn bộ chữ + đường kẻ là MỘT view vẽ bằng Canvas theo đồng hồ (thời gian → trạng thái), mỗi khung chỉ vẽ vài
 * ký tự và 1 hình chữ nhật; mảng đen chỉ dịch translationY (GPU). Không đo/dàn lại layout trong lúc chạy.
 * Chỉ dùng API Android cơ bản. Mọi lỗi đều bị nuốt ở MainActivity: splash hỏng thì app vẫn mở bình thường.
 */
final class SplashOverlay {
    // ---- chỉnh ở đây ----
    private static final String WORDMARK = "zFamily";
    private static final String TAGLINE = "Nơi cả nhà chúng ta gặp nhau";
    private static final long MIN_MS = 2600;       // tối thiểu trước khi được phép lộ trang
    private static final long MAX_MS = 9000;       // tối đa: mạng chậm cũng không kẹt mãi ở splash
    private static final long POLL_MS = 150;
    // nhịp vào (ms, tính từ khung đầu tiên)
    private static final float NAME_START = 300, NAME_STAGGER = 55, NAME_LETTER_MS = 700;
    private static final float LINE_START = 750, LINE_MS = 800;
    private static final float TAG_START = 1050, TAG_MS = 700;
    private static final float INTRO_END = 1750;   // sau mốc này đường kẻ bắt đầu "thở"
    private static final float BREATH_MS = 1800;
    // nhịp ra
    private static final long EXIT_MS = 320;       // chữ trôi lên + mờ, đường kẻ co lại
    private static final long REVEAL_MS = 850;     // mảng đen trượt lên
    private static final float CURVE_DEPTH = 0.22f; // độ võng của mép cong (tỉ lệ chiều cao màn hình)
    // kích thước theo dp (không đổi theo cỡ chữ hệ thống — đây là logo, không phải văn bản)
    private static final float NAME_DP = 30, TAG_DP = 11.5f, NAME_TRACK_EM = 0.10f;
    private static final float GAP_NAME_LINE_DP = 16, GAP_LINE_TAG_DP = 14, CENTER_Y = 0.45f;
    private static final int NAME_COLOR = 0xFFF2F2F2;
    private static final int TAG_COLOR = 0xFF7B7A7A;
    private static final float LINE_ALPHA = 0.28f;
    // ---------------------

    private final Activity act;
    private final int bg;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private PanelView panel;
    private LockupView lockup;
    private ObjectAnimator reveal;
    private WebView web;
    private boolean done = false, checking = false;

    SplashOverlay(Activity act, int bgColor) {
        this.act = act;
        this.bg = bgColor;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    void show(ViewGroup parent, WebView wv) {
        web = wv;

        root = new FrameLayout(act);
        root.setBackgroundColor(bg);   // phủ kín ngay từ khung đầu; bỏ đi lúc bắt đầu lộ trang
        root.setClickable(true);       // nuốt thao tác chạm khi đang splash

        panel = new PanelView(act, bg);
        root.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP));

        lockup = new LockupView(act);
        root.addView(lockup, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        parent.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // lịch tắt: sau MIN_MS bắt đầu dò trang web đã sẵn sàng chưa; quá MAX_MS thì tắt luôn
        handler.postDelayed(poll, MIN_MS);
        handler.postDelayed(new Runnable() {
            @Override public void run() { dismiss(); }
        }, MAX_MS);
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (done) return;
            probe();
            handler.postDelayed(this, POLL_MS);
        }
    };

    /** Trang coi là sẵn sàng khi: có URL thật (không phải about:blank), tải 100%, document đã xong và <body> có nội dung. */
    private void probe() {
        if (checking || web == null) return;
        String u = web.getUrl();
        if (u == null || u.startsWith("about:") || web.getProgress() < 100) return;
        checking = true;
        web.evaluateJavascript("(function(){var b=document.body;return document.readyState+'|'+(b?b.childElementCount:0);})()", new ValueCallback<String>() {
            @Override public void onReceiveValue(String v) {
                checking = false;
                if (done || v == null) return;
                boolean ready = (v.contains("complete") || v.contains("interactive")) && !v.contains("|0");
                if (ready) dismiss();
            }
        });
    }

    /** Tắt splash: chữ trôi lên + mờ, đường kẻ co lại → mảng đen mép cong trượt lên lộ trang → gỡ khỏi cây view. */
    void dismiss() {
        if (done || root == null) return;
        done = true;
        handler.removeCallbacksAndMessages(null);
        if (lockup != null) lockup.startExit();
        handler.postDelayed(new Runnable() {
            @Override public void run() { startReveal(); }
        }, EXIT_MS - 20);   // gối đầu 20ms cho liền mạch
    }

    private void startReveal() {
        if (root == null || panel == null) return;
        root.setBackgroundColor(Color.TRANSPARENT);   // từ đây chỉ còn mảng đen cong che trang
        float dist = panel.getHeight();               // trượt đủ xa để cả mép cong ra khỏi đỉnh màn hình
        reveal = ObjectAnimator.ofFloat(panel, View.TRANSLATION_Y, 0f, -dist);
        reveal.setDuration(REVEAL_MS);
        reveal.setInterpolator(new PathInterpolator(0.7f, 0f, 0.2f, 1f)); // bứt nhanh, hạ cánh êm
        reveal.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) { detach(); }
        });
        reveal.start();
    }

    /** Gọi khi Activity bị huỷ. */
    void destroy() {
        done = true;
        handler.removeCallbacksAndMessages(null);
        detach();
    }

    private void detach() {
        if (reveal != null) {
            ObjectAnimator r = reveal;
            reveal = null;
            r.removeAllListeners();
            r.cancel();
        }
        if (lockup != null) {
            lockup.stop();
            lockup = null;
        }
        if (root != null) {
            ViewGroup p = (ViewGroup) root.getParent();
            if (p != null) p.removeView(root);
            root = null;
            panel = null;
        }
    }

    /**
     * Khối chữ: tên app (từng ký tự trồi lên từ khe cắt) / đường kẻ mảnh / dòng phụ.
     * Trạng thái là hàm của thời gian → không có animator lẻ tẻ nào phải đồng bộ với nhau.
     */
    private static final class LockupView extends View {
        private final Paint word = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tag = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint();
        private final PathInterpolator easeOut = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
        private final PathInterpolator easeInOut = new PathInterpolator(0.65f, 0f, 0.35f, 1f);
        private final PathInterpolator easeIn = new PathInterpolator(0.4f, 0f, 1f, 1f);
        private final float dp;
        private long t0 = -1;          // khung vẽ đầu tiên
        private long exitAt = -1;
        private boolean stopped = false;

        // bố cục (tính lại chỉ khi kích thước đổi)
        private int cw = -1, ch = -1;
        private float[] letterX;
        private float cx, wordW, baseY, lineY, lineT, tagX, tagY, clipTop, clipBottom;

        LockupView(Context c) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            word.setColor(NAME_COLOR);
            word.setTextSize(NAME_DP * dp);
            word.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            tag.setColor(TAG_COLOR);
            tag.setTextSize(TAG_DP * dp);
            tag.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            line.setColor(Color.WHITE);
            line.setStyle(Paint.Style.FILL);
        }

        void startExit() {
            exitAt = SystemClock.uptimeMillis();
            postInvalidateOnAnimation();
        }

        void stop() {
            stopped = true;
        }

        private void layoutLockup(int w, int h) {
            cw = w;
            ch = h;
            cx = w / 2f;
            int n = WORDMARK.length();
            float size = word.getTextSize();
            float track = NAME_TRACK_EM * size;

            // vị trí từng ký tự: bề rộng tiền tố (giữ kerning) + giãn chữ; cả từ căn giữa theo bề rộng nhìn thấy
            wordW = word.measureText(WORDMARK) + track * (n - 1);
            float x0 = cx - wordW / 2f;
            letterX = new float[n];
            for (int i = 0; i < n; i++) {
                letterX[i] = x0 + word.measureText(WORDMARK, 0, i) + track * i;
            }

            // dòng phụ giãn chữ cho khớp đúng bề ngang tên app (kẹp trong khoảng dễ đọc)
            float tsize = tag.getTextSize();
            tag.setLetterSpacing(0f);
            int m = TAGLINE.length();
            float sp = (wordW - tag.measureText(TAGLINE)) / (m - 1);
            sp = Math.max(0.02f * tsize, Math.min(0.14f * tsize, sp));
            tag.setLetterSpacing(sp / tsize);
            float tw = tag.measureText(TAGLINE) - sp;   // bỏ khoảng giãn thừa sau ký tự cuối
            tagX = cx - tw / 2f;

            // dọc: khối [chiều cao chữ hoa / khe / đường kẻ / khe / dòng phụ] căn giữa tại CENTER_Y
            lineT = Math.max(1f, Math.round(0.75f * dp));
            float capH = 0.73f * size;
            float tagCap = 0.72f * tsize;
            float blockH = capH + GAP_NAME_LINE_DP * dp + lineT + GAP_LINE_TAG_DP * dp + tagCap;
            float top = h * CENTER_Y - blockH / 2f;
            baseY = top + capH;
            lineY = baseY + GAP_NAME_LINE_DP * dp;
            tagY = lineY + lineT + GAP_LINE_TAG_DP * dp + tagCap;

            Paint.FontMetrics fm = word.getFontMetrics();
            clipTop = baseY + fm.ascent;
            clipBottom = baseY + fm.descent;
        }

        @Override
        protected void onDraw(Canvas c) {
            if (stopped) return;
            if (cw != getWidth() || ch != getHeight()) layoutLockup(getWidth(), getHeight());
            long now = SystemClock.uptimeMillis();
            if (t0 < 0) t0 = now;
            float t = now - t0;

            float xo = exitAt < 0 ? 0f : Math.min(1f, (now - exitAt) / (float) EXIT_MS);
            float fade = 1f - easeIn.getInterpolation(xo);
            float drift = -6f * dp * easeIn.getInterpolation(xo);

            // tên app: từng ký tự trồi lên từ khe cắt (chỉ cắt trong lúc đang vào)
            int n = WORDMARK.length();
            float rise = 0.9f * word.getTextSize();
            for (int i = 0; i < n; i++) {
                float p = clamp01((t - (NAME_START + i * NAME_STAGGER)) / NAME_LETTER_MS);
                if (p <= 0f) continue;
                float e = easeOut.getInterpolation(p);
                float a = Math.min(1f, e * 2.2f) * fade;
                if (a <= 0f) continue;
                word.setAlpha(Math.round(255 * a));
                boolean mask = p < 1f;
                if (mask) {
                    c.save();
                    c.clipRect(0f, clipTop, (float) cw, clipBottom);
                }
                c.drawText(WORDMARK, i, i + 1, letterX[i], baseY + (1f - e) * rise + drift, word);
                if (mask) c.restore();
            }

            // đường kẻ: vẽ từ giữa ra, sau đó "thở" nhẹ; lúc ra thì co về giữa
            float lp = easeInOut.getInterpolation(clamp01((t - LINE_START) / LINE_MS));
            float scale = lp * (1f - easeInOut.getInterpolation(xo));
            if (scale > 0f) {
                float breath = 1f;
                if (t > INTRO_END) {
                    breath = 0.75f + 0.25f * (float) Math.cos(2.0 * Math.PI * (t - INTRO_END) / BREATH_MS);
                }
                line.setAlpha(Math.round(255 * LINE_ALPHA * breath));
                float half = wordW / 2f * scale;
                c.drawRect(cx - half, lineY, cx + half, lineY + lineT, line);
            }

            // dòng phụ: hiện dần, nhích lên 4dp
            float tp = clamp01((t - TAG_START) / TAG_MS);
            if (tp > 0f) {
                float te = easeOut.getInterpolation(tp);
                float a = te * fade;
                if (a > 0f) {
                    tag.setAlpha(Math.round(255 * a));
                    c.drawText(TAGLINE, tagX, tagY + (1f - te) * 4f * dp + drift, tag);
                }
            }

            if (xo < 1f) postInvalidateOnAnimation();   // chạy theo vsync tới khi chữ ra hết
        }
    }

    /**
     * Mảng đen: phần thân chữ nhật + mép dưới cong võng (thấp nhất lệch trái ~38%, bên phải cao hơn).
     * View cao hơn màn hình một đoạn "độ võng" để mép cong nằm ngay dưới đáy màn hình lúc đầu;
     * khi trượt lên (translationY) thì mép cong đi vào tầm nhìn rồi ra khỏi đỉnh.
     */
    private static final class PanelView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private int baseH, depth;

        PanelView(Context c, int color) {
            super(c);
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int h = MeasureSpec.getSize(hSpec);
            baseH = h;
            depth = Math.round(h * CURVE_DEPTH);
            setMeasuredDimension(w, h + depth);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            float bh = baseH, d = depth;
            path.reset();
            path.moveTo(0, 0);
            path.lineTo(w, 0);
            path.lineTo(w, bh);                                   // bên phải: cao nhất của mép cong (ngay đáy màn hình)
            path.cubicTo(0.66f * w, bh + 1.30f * d,               // võng xuống
                    0.18f * w, bh + 1.05f * d,
                    0, bh + 0.5f * d);                            // bên trái: lửng chừng
            path.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(path, paint);
        }
    }
}
