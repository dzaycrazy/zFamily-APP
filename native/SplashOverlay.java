package org.dzaycrazy.zfamily;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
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
 * Màn hình mở app (theo video mẫu): nền tối → logo (ô bo góc gradient trắng→xám→đen) hiện dần + nở nhẹ
 * → phồng lên một nhịp rồi sóng gradient tràn kín màn hình → chữ z thu nhỏ, trượt sang trái
 * → "Family" hiện từng ký tự ngay cạnh chữ z → giữ (chờ trang web tải xong)
 * → cả mảng gradient (mép dưới võng + dải sáng viền mép) trượt XUỐNG, chữ kéo vệt mờ theo, lộ trang web.
 * Từ lúc lộ trang trở đi là phần của web/server (màn login, v.v.).
 *
 * Mượt: chữ + logo + sóng tràn là MỘT view vẽ bằng Canvas theo đồng hồ (thời gian → trạng thái).
 * Mảng gradient lúc thoát là path tĩnh, chỉ dịch translationY (GPU). Không đo/dàn lại layout trong lúc chạy.
 * Chỉ dùng API Android cơ bản. Mọi lỗi đều bị nuốt ở MainActivity: splash hỏng thì app vẫn mở bình thường.
 */
final class SplashOverlay {
    // ---- chỉnh ở đây ----
    private static final String Z_CHAR = "z";
    private static final String REST = "Family";
    private static final float SPEED = 1f;          // nhân toàn bộ nhịp vào: 1.25 = nhanh hơn 25%, 0.8 = chậm hơn
    private static final long MAX_MS = 9000;        // tối đa: mạng chậm cũng không kẹt mãi ở splash
    private static final long POLL_MS = 150;
    // nhịp vào (ms theo nhịp chuẩn, tính từ khung đầu tiên)
    private static final float LOGO_IN_START = 150, LOGO_IN_MS = 600;   // logo hiện dần + nở nhẹ
    private static final float PULSE_START = 1350, PULSE_MS = 200;      // logo phồng nhẹ ngay trước khi tràn
    private static final float FLOOD_START = 1550, FLOOD_MS = 700;      // sóng gradient tràn kín màn
    private static final float Z_MOVE_START = 3000, Z_MOVE_MS = 700;    // chữ z thu nhỏ + trượt sang trái
    private static final float REST_START = 3650, REST_STAGGER = 70, REST_LETTER_MS = 520; // "Family" hiện từng ký tự
    private static final float HOLD_END = 5300;     // sớm nhất được phép lộ trang (nhịp chuẩn)
    // nhịp ra
    private static final long EXIT_MS = 520;        // mảng gradient trượt xuống
    private static final float GHOST_LAG = 0.07f;   // độ giãn của vệt mờ sau chữ lúc trượt
    // hình
    private static final float CURVE_DEPTH = 0.055f; // độ võng mép trên của mảng lúc thoát (tỉ lệ chiều cao màn)
    private static final float BAND_THICK = 0.03f;   // bề dày dải sáng viền mép
    private static final float BOW = 0.07f;          // độ phồng mép sóng lúc đang tràn
    private static final float TILE_FRAC = 0.26f;    // cạnh logo / bề ngang màn
    private static final float TILE_RADIUS = 0.22f;  // bo góc logo / cạnh
    private static final float PULSE_SCALE = 0.07f;
    private static final float CENTER_Y = 0.47f;
    private static final float WORD_W_FRAC = 0.42f;  // bề ngang "zFamily" / bề ngang màn
    private static final float Z_RATIO = 1.8f;       // logo to hơn "Family" (logo mèo + Z có nhiều chi tiết nên cần đủ lớn)
    private static final float GAP_EM = 0.03f, TRACK_EM = 0.03f;
    // màu chủ đạo theo logo (kim loại): trắng bạc → xám → đen than, chéo từ góc trái-trên xuống phải-dưới
    private static final int[] GRAD_COLORS = {0xFFE4E4E9, 0xFF55555D, 0xFF121215};
    private static final float[] GRAD_POS = {0f, 0.5f, 1f};
    // màu trung tính (cùng bảng màu giao diện app): đen nền #0f0f12 (MainActivity truyền vào) / xám / trắng
    private static final int WHITE = 0xFFFFFFFF;      // chữ Family
    private static final int BAND_COLOR = 0xFFECECF1; // dải sáng viền mép = xám sáng của app
    private static final float Z_LOGO_H = 0.78f;      // chiều cao logo / "cỡ chữ z" (logo mèo + Z, gần vuông, ảnh màu: res/drawable-nodpi/splash_z.png)
    // ---------------------

    private static final float IDLE_AT = REST_START + REST_STAGGER * (REST.length() - 1) + REST_LETTER_MS + 60;

    private final Activity act;
    private final int bg;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private PanelView panel;
    private StageView stage;
    private ValueAnimator exit;
    private WebView web;
    private Bitmap logo;               // logo của app (ảnh màu, nền trong suốt); null → vẽ chữ z bằng font
    private boolean done = false, checking = false;

    SplashOverlay(Activity act, int bgColor) {
        this.act = act;
        this.bg = bgColor;
    }

    /** Logo mèo + Z của app. Không có file / lỗi giải mã → trả null, splash tự vẽ chữ z bằng font như cũ. */
    private Bitmap loadLogo() {
        try {
            int id = act.getResources().getIdentifier("splash_z", "drawable", act.getPackageName());
            if (id == 0) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            Bitmap b = BitmapFactory.decodeResource(act.getResources(), id, o);
            if (b != null) b.setHasMipMap(true);   // thu nhỏ mượt, không răng cưa
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    void show(ViewGroup parent, WebView wv) {
        web = wv;

        root = new FrameLayout(act);
        root.setBackgroundColor(bg);   // phủ kín ngay từ khung đầu; bỏ đi lúc bắt đầu thoát
        root.setClickable(true);       // nuốt thao tác chạm khi đang splash

        // mảng gradient (dùng lúc thoát) nằm dưới, ẩn cho tới khi sóng tràn kín màn
        panel = new PanelView(act);
        panel.setVisibility(View.INVISIBLE);
        root.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP));

        logo = loadLogo();
        stage = new StageView(act, logo);
        root.addView(stage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        parent.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // sóng tràn xong → mảng gradient (cùng một hình) thế chỗ
        handler.postDelayed(showPanel, (long) ((FLOOD_START + FLOOD_MS) / SPEED) + 80);
        // lịch tắt: sau minMs bắt đầu dò trang web đã sẵn sàng chưa; quá maxMs thì tắt luôn
        long minMs = (long) (HOLD_END / SPEED);
        handler.postDelayed(poll, minMs);
        handler.postDelayed(new Runnable() {
            @Override public void run() { dismiss(); }
        }, Math.max(MAX_MS, minMs + 1500));
    }

    private final Runnable showPanel = new Runnable() {
        @Override public void run() {
            if (panel != null) panel.setVisibility(View.VISIBLE);
            if (stage != null) stage.setPanelOn();
        }
    };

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

    /** Tắt splash: mảng gradient trượt xuống (chữ kéo vệt mờ theo) → lộ trang → gỡ khỏi cây view. */
    void dismiss() {
        if (done || root == null) return;
        done = true;
        handler.removeCallbacksAndMessages(null);
        startExit();
    }

    private void startExit() {
        if (root == null || panel == null || stage == null) return;
        final PanelView pv = panel;
        final StageView sv = stage;
        pv.setVisibility(View.VISIBLE);
        sv.setPanelOn();                              // ngừng vẽ hình sóng: mảng gradient đã đè đúng chỗ đó
        pv.markMoving();
        root.setBackgroundColor(Color.TRANSPARENT);   // từ đây chỉ còn mảng gradient che trang
        final float extra = pv.getExtra();
        final float total = pv.getHeight();           // quãng trượt: đủ để cả mép võng + dải sáng ra khỏi đáy màn hình

        exit = ValueAnimator.ofFloat(0f, 1f);
        exit.setDuration(EXIT_MS);
        exit.setInterpolator(new PathInterpolator(0.65f, 0f, 0.25f, 1f)); // chậm rồi lao xuống
        exit.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                float v = (Float) a.getAnimatedValue();   // đã qua interpolator
                pv.setTranslationY(-extra + total * v);
                sv.setExit(v, total);                     // chữ + vệt mờ đi cùng nhịp với mảng gradient
            }
        });
        exit.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) { detach(); }
        });
        exit.start();
    }

    /** Gọi khi Activity bị huỷ. */
    void destroy() {
        done = true;
        handler.removeCallbacksAndMessages(null);
        detach();
    }

    private void detach() {
        if (exit != null) {
            ValueAnimator r = exit;
            exit = null;
            r.removeAllListeners();
            r.removeAllUpdateListeners();
            r.cancel();
        }
        logo = null;     // thả ảnh logo (không giữ bitmap sau khi splash xong)
        if (stage != null) {
            stage.stop();
            stage = null;
        }
        if (root != null) {
            ViewGroup p = (ViewGroup) root.getParent();
            if (p != null) p.removeView(root);
            root = null;
            panel = null;
        }
    }

    /** Gán gradient trắng→xám→đen vào đúng hình chữ nhật (l,t,w,h) — dùng chung cho sóng tràn và mảng thoát để khớp màu từng điểm ảnh. */
    private static void fitGradient(Paint p, LinearGradient g, Matrix m, float l, float t, float w, float h) {
        m.setScale(w, h);
        m.postTranslate(l, t);
        g.setLocalMatrix(m);
        p.setShader(g);   // gán lại sau setLocalMatrix thì Paint mới nhận ma trận mới
    }

    /**
     * Sân khấu: logo → sóng tràn → chữ z + "Family" → (lúc thoát) chữ trượt xuống kèm vệt mờ.
     * Trạng thái là hàm của thời gian → không có animator lẻ tẻ nào phải đồng bộ với nhau.
     */
    private static final class StageView extends View {
        private final Paint tile = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint zP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint restP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint logoP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final RectF dst = new RectF();
        private final Bitmap logoBmp;
        private final float logoAspect;   // rộng / cao của logo Z
        private final Path shape = new Path();
        private final Matrix gm = new Matrix();
        private final LinearGradient grad = new LinearGradient(0f, 0f, 1f, 1f, GRAD_COLORS, GRAD_POS, Shader.TileMode.CLAMP);
        private final PathInterpolator easeOut = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
        private final PathInterpolator easeInOut = new PathInterpolator(0.65f, 0f, 0.35f, 1f);
        private final PathInterpolator easeFlood = new PathInterpolator(0.7f, 0f, 0.3f, 1f);
        private final float dp;
        private long t0 = -1;
        private boolean stopped = false, panelOn = false;
        private float exitV = -1f, exitTotal = 0f;   // exitV < 0: chưa thoát

        // bố cục (tính lại chỉ khi kích thước đổi)
        private int cw = -1, ch = -1;
        private float cx, cy, side, tileR, zBig, zSmall, zEndX, zEndBase, restBase, restSize, clipTop, clipBottom;
        private float[] restX;

        StageView(Context c, Bitmap logo) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            logoBmp = logo;
            logoAspect = logo != null && logo.getHeight() > 0 ? (float) logo.getWidth() / logo.getHeight() : 1f;
            tile.setShader(grad);
            zP.setColor(WHITE);
            zP.setTextAlign(Paint.Align.CENTER);
            // Font nhúng trong APK (assets/fonts/zf_family.ttf): máy đổi font hệ thống (MIUI/HyperOS…) thì "sans-serif-*" ra chữ khác hẳn.
            // Không có file / lỗi nạp → quay về font hệ thống như cũ.
            Typeface brand = null;
            try { brand = Typeface.createFromAsset(c.getAssets(), "fonts/zf_family.ttf"); } catch (Throwable ignored) {}
            zP.setTypeface(brand != null ? Typeface.create(brand, Typeface.BOLD) : Typeface.create("sans-serif-black", Typeface.NORMAL));
            restP.setColor(WHITE);
            restP.setTypeface(brand != null ? brand : Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }

        void setPanelOn() {
            panelOn = true;
            invalidate();
        }

        void setExit(float v, float total) {
            exitV = v;
            exitTotal = total;
            invalidate();
        }

        void stop() {
            stopped = true;
        }

        private void layoutStage(int w, int h) {
            cw = w;
            ch = h;
            cx = w / 2f;
            cy = h * CENTER_Y;
            side = Math.max(72f * dp, Math.min(120f * dp, w * TILE_FRAC));
            tileR = side * TILE_RADIUS;
            zBig = side * 0.98f;   // chữ z trong ô logo

            // đo ở cỡ chuẩn 100 để suy ra cỡ thật cho vừa bề ngang mục tiêu
            int n = REST.length();
            zP.setTextSize(100f * Z_RATIO);
            restP.setTextSize(100f);
            float zw100 = logoBmp != null ? 100f * Z_RATIO * Z_LOGO_H * logoAspect : zP.measureText(Z_CHAR);
            float gapEm = logoBmp != null ? 0.16f : GAP_EM;   // logo cần khe rộng hơn chữ z
            float total100 = zw100 + gapEm * 100f + restP.measureText(REST) + TRACK_EM * 100f * (n - 1);
            float target = Math.max(130f * dp, Math.min(260f * dp, w * WORD_W_FRAC));
            float k = target / total100;
            restSize = 100f * k;
            zSmall = 100f * Z_RATIO * k;
            zP.setTextSize(zSmall);
            restP.setTextSize(restSize);

            float zw = logoBmp != null ? zSmall * Z_LOGO_H * logoAspect : zP.measureText(Z_CHAR);
            float gap = gapEm * restSize, track = TRACK_EM * restSize;
            float x0 = cx - target / 2f;
            zEndX = x0 + zw / 2f;
            float rx = x0 + zw + gap;
            restX = new float[n];
            for (int i = 0; i < n; i++) restX[i] = rx + restP.measureText(REST, 0, i) + track * i;

            restBase = cy + 0.355f * restSize;   // tâm chiều cao chữ hoa nằm đúng tâm khối
            zEndBase = logoBmp != null ? cy + 0.265f * zSmall : restBase;   // logo: tâm logo trùng tâm dòng chữ
            Paint.FontMetrics fm = restP.getFontMetrics();
            clipTop = restBase + fm.ascent;
            clipBottom = restBase + fm.descent;
        }

        /** Ô logo → hình tràn kín màn: rộng ra trước, cao ra sau, mép trên/dưới phồng cong rồi thẳng lại. */
        private void drawShape(Canvas c, float a, float scale, float fp) {
            float half = side * scale / 2f;
            float l0 = cx - half, r0 = cx + half, tp0 = cy - half, b0 = cy + half;
            float ovX = 0.06f * cw, ovY = 0.14f * ch;   // tràn quá mép màn một chút cho chắc
            float fw = easeOut.getInterpolation(clamp01(fp * 1.7f));
            float l = lerp(l0, -ovX, fw), r = lerp(r0, cw + ovX, fw);
            float t = lerp(tp0, -ovY, fp), b = lerp(b0, ch + ovY, fp);
            float rad = tileR * (1f - fp);
            float bow = BOW * ch * (float) Math.sin(Math.PI * fp);

            shape.reset();
            shape.moveTo(l + rad, t);
            shape.quadTo(cx, t - 2f * bow, r - rad, t);
            shape.quadTo(r, t, r, t + rad);
            shape.lineTo(r, b - rad);
            shape.quadTo(r, b, r - rad, b);
            shape.quadTo(cx, b + 2f * bow, l + rad, b);
            shape.quadTo(l, b, l, b - rad);
            shape.lineTo(l, t + rad);
            shape.quadTo(l, t, l + rad, t);
            shape.close();

            float gl = lerp(l0, 0f, fp), gt = lerp(tp0, 0f, fp), gr = lerp(r0, cw, fp), gb = lerp(b0, ch, fp);
            fitGradient(tile, grad, gm, gl, gt, gr - gl, gb - gt);
            tile.setAlpha(Math.round(255 * a));
            c.drawPath(shape, tile);
        }

        /** Vẽ logo: ảnh logo app (tâm đặt đúng chỗ tâm chữ z) hoặc chữ z bằng font nếu thiếu logo. */
        private void drawZ(Canvas c, float x, float base, float size, float alpha) {
            if (logoBmp != null) {
                float h = size * Z_LOGO_H, w = h * logoAspect;
                float mid = base - 0.265f * size;   // cùng tâm dọc với chữ z cùng cỡ
                dst.set(x - w / 2f, mid - h / 2f, x + w / 2f, mid + h / 2f);
                logoP.setAlpha(Math.round(255 * alpha));
                c.drawBitmap(logoBmp, null, dst, logoP);
            } else {
                zP.setTextSize(size);
                zP.setAlpha(Math.round(255 * alpha));
                c.drawText(Z_CHAR, x, base, zP);
            }
        }

        /** Chữ z + "Family" (z là cỡ/vị trí đang nội suy). dy: độ dịch dọc (lúc thoát); am: độ đậm (vệt mờ). */
        private void drawWord(Canvas c, float t, float dy, float am, float za, float zSize, float zx, float zb) {
            drawZ(c, zx, zb + dy, zSize, za * am);

            restP.setTextSize(restSize);
            float rise = 0.7f * restSize;
            int n = REST.length();
            for (int i = 0; i < n; i++) {
                float p = clamp01((t - (REST_START + i * REST_STAGGER)) / REST_LETTER_MS);
                if (p <= 0f) continue;
                float e = easeOut.getInterpolation(p);
                float al = Math.min(1f, e * 2.2f) * am;
                if (al <= 0f) continue;
                restP.setAlpha(Math.round(255 * al));
                boolean mask = p < 1f;   // trồi lên từ khe cắt, chỉ cắt lúc đang vào
                if (mask) {
                    c.save();
                    c.clipRect(0f, clipTop + dy, (float) cw, clipBottom + dy);
                }
                c.drawText(REST, i, i + 1, restX[i], restBase + (1f - e) * rise + dy, restP);
                if (mask) c.restore();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            if (stopped) return;
            if (cw != getWidth() || ch != getHeight()) layoutStage(getWidth(), getHeight());
            long now = SystemClock.uptimeMillis();
            if (t0 < 0) t0 = now;
            float t = (now - t0) * SPEED;
            boolean exiting = exitV >= 0f;

            // logo hiện dần + nở nhẹ, phồng một nhịp rồi tràn kín màn
            float a = easeOut.getInterpolation(clamp01((t - LOGO_IN_START) / LOGO_IN_MS));
            float scale = (0.88f + 0.12f * a)
                    * (1f + PULSE_SCALE * easeOut.getInterpolation(clamp01((t - PULSE_START) / PULSE_MS)));
            float fp = easeFlood.getInterpolation(clamp01((t - FLOOD_START) / FLOOD_MS));
            if (a > 0f && !panelOn) drawShape(c, a, scale, fp);

            // chữ z: nằm giữa ô logo → thu nhỏ, trượt sang trái thành chữ cái đầu của "zFamily"
            float baseSize = zBig * scale;
            float startBase = cy + 0.265f * baseSize;   // tâm chiều cao chữ thường z trùng tâm ô logo
            float mp = easeInOut.getInterpolation(clamp01((t - Z_MOVE_START) / Z_MOVE_MS));
            float zSize = lerp(baseSize, zSmall, mp);
            float zx = lerp(cx, zEndX, mp);
            float zb = lerp(startBase, zEndBase, mp);

            if (!exiting) {
                if (a > 0f) drawWord(c, t, 0f, 1f, a, zSize, zx, zb);
            } else {
                // thoát: chữ trượt xuống cùng mảng gradient, kéo 2 vệt mờ phía sau (mép trên, trễ hơn)
                float disp = exitV * exitTotal;
                for (int k = 2; k >= 0; k--) {
                    float am = k == 0 ? 1f : (k == 1 ? 0.45f : 0.2f);
                    drawWord(c, t, disp * (1f - GHOST_LAG * k), am, 1f, zSize, zx, zb);
                }
            }

            // tới khi mọi thứ đã vào xong thì nghỉ vẽ (đứng yên); lúc thoát animator tự gọi invalidate
            if (!exiting && t < IDLE_AT) postInvalidateOnAnimation();
        }
    }

    /**
     * Mảng gradient lúc thoát: thân chữ nhật + mép trên võng xuống (giữa thấp hơn hai bên) + dải sáng viền mép.
     * View cao hơn màn hình một đoạn "extra" để phần mép võng nằm ngay trên đỉnh màn lúc đầu (ngoài tầm nhìn);
     * khi trượt xuống (translationY) thì mép đi vào tầm nhìn rồi ra khỏi đáy.
     */
    private static final class PanelView extends View {
        private final Paint main = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mainPath = new Path();
        private final Path bandPath = new Path();
        private final LinearGradient grad = new LinearGradient(0f, 0f, 1f, 1f, GRAD_COLORS, GRAD_POS, Shader.TileMode.CLAMP);
        private final Matrix gm = new Matrix();
        private int baseH, depth, bandH, extra;
        private boolean moving = false;

        PanelView(Context c) {
            super(c);
            main.setShader(grad);
            band.setColor(BAND_COLOR);
        }

        int getExtra() {
            return extra;
        }

        void markMoving() {
            moving = true;
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int h = MeasureSpec.getSize(hSpec);
            baseH = h;
            depth = Math.round(h * CURVE_DEPTH);
            bandH = Math.round(h * BAND_THICK);
            extra = depth + bandH + 2;
            setMeasuredDimension(w, h + extra);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            float d = depth, b = bandH;
            bandPath.reset();
            bandPath.moveTo(0, 0);
            bandPath.quadTo(w / 2f, 2f * d, w, 0);            // dải sáng: mép võng cao hơn mép chính đúng bề dày dải
            bandPath.lineTo(w, h);
            bandPath.lineTo(0, h);
            bandPath.close();
            mainPath.reset();
            mainPath.moveTo(0, b);
            mainPath.quadTo(w / 2f, b + 2f * d, w, b);        // giữa thấp hơn hai bên
            mainPath.lineTo(w, h);
            mainPath.lineTo(0, h);
            mainPath.close();
            fitGradient(main, grad, gm, 0f, extra, w, baseH);        // gradient phủ đúng phần nằm trong màn hình
            if (!moving) setTranslationY(-extra);              // mép võng nằm ngoài đỉnh màn hình lúc đầu
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(bandPath, band);
            canvas.drawPath(mainPath, main);
        }
    }
}
