package org.dzaycrazy.zfamily.next.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.EnumMap;
import java.util.Map;

/**
 * Vẽ mã QR của hồ sơ (màn "Mã QR", web: `zf-qr.js`). Mã hoá bằng ZXing, mức sửa lỗi Q như web; mỗi hàng các ô đen liền nhau
 * gộp thành một hình chữ nhật. Nền sáng do bên chứa vẽ: mã đen trên nền trắng mới quét được.
 */
public class QrView extends View {
    private final Paint dark = new Paint();
    private final Path modulesPath = new Path();
    private BitMatrix matrix;
    private String content = "";

    public QrView(Context c) { this(c, null); }

    public QrView(Context c, AttributeSet a) {
        super(c, a);
        dark.setColor(0xFF111111);
        dark.setAntiAlias(false);
    }

    /** Nội dung cần mã hoá. Rỗng hoặc quá dài để mã hoá thì không vẽ gì; [hasCode] báo kết quả. */
    public void setContent(String text) {
        String next = text == null ? "" : text;
        if (next.equals(content)) return;
        content = next;
        matrix = encode(next);
        rebuild();
        invalidate();
    }

    public boolean hasCode() { return matrix != null; }

    private static BitMatrix encode(String text) {
        if (text.isEmpty()) return null;
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.Q);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.MARGIN, 0);
        try {
            return new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
        } catch (WriterException e) {
            return null;
        }
    }

    private void rebuild() {
        modulesPath.reset();
        int w = getWidth();
        int h = getHeight();
        if (matrix == null || w <= 0 || h <= 0) return;
        int n = matrix.getWidth();
        float cell = Math.min(w, h) / (float) n;
        float ox = (w - cell * n) / 2f;
        float oy = (h - cell * n) / 2f;
        for (int y = 0; y < n; y++) {
            int x = 0;
            while (x < n) {
                if (!matrix.get(x, y)) { x++; continue; }
                int run = 1;
                while (x + run < n && matrix.get(x + run, y)) run++;
                modulesPath.addRect(ox + x * cell, oy + y * cell, ox + (x + run) * cell, oy + (y + 1) * cell, Path.Direction.CW);
                x += run;
            }
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuild();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (matrix != null) canvas.drawPath(modulesPath, dark);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float d = getResources().getDisplayMetrics().density;
        int def = Math.round(240f * d);
        int size = Math.min(resolveSize(def, wSpec), resolveSize(def, hSpec));
        setMeasuredDimension(size, size);
    }
}
