package org.dzaycrazy.zfamily.next.ui.brand

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Nền chung của màn mở app và màn đăng nhập: đen, một vùng sáng mờ phía trên, một dải cong bạc chạy chéo và vài đường cong mảnh.
 * Chỉ vẽ bằng Canvas (không ảnh), nên nhẹ và đúng mọi kích cỡ màn hình. [sparkles] thêm hai ngôi sao bốn cánh (màn mở app).
 */
@Composable
fun ZfBackdrop(modifier: Modifier = Modifier, sparkles: Boolean = false) {
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(Color(0xFF050506))
        drawRect(
            Brush.radialGradient(
                listOf(Color(0xFF1D1E22), Color(0x00050506)),
                center = Offset(w * 0.25f, h * 0.30f), radius = w * 1.25f,
            ),
        )

        val top = Path().apply {
            moveTo(-w * 0.1f, h * 0.60f)
            cubicTo(w * 0.15f, h * 0.32f, w * 0.65f, h * 0.28f, w * 1.1f, h * 0.10f)
        }
        val band = Path().apply {
            moveTo(-w * 0.1f, h * 0.60f)
            cubicTo(w * 0.15f, h * 0.32f, w * 0.65f, h * 0.28f, w * 1.1f, h * 0.10f)
            lineTo(w * 1.1f, h * 0.19f)
            cubicTo(w * 0.7f, h * 0.36f, w * 0.2f, h * 0.42f, -w * 0.1f, h * 0.68f)
            close()
        }
        drawPath(band, Brush.verticalGradient(listOf(Color(0x1AFFFFFF), Color(0x05FFFFFF))))
        drawPath(top, Color(0x40FFFFFF), style = Stroke(1.2.dp.toPx()))

        val bowl = Path().apply {
            moveTo(-w * 0.1f, h * 0.90f)
            cubicTo(w * 0.3f, h * 0.80f, w * 0.7f, h * 0.78f, w * 1.1f, h * 0.94f)
            lineTo(w * 1.1f, h * 1.1f)
            lineTo(-w * 0.1f, h * 1.1f)
            close()
        }
        drawPath(bowl, Color(0x0DFFFFFF))
        drawPath(
            Path().apply {
                moveTo(-w * 0.1f, h * 0.90f)
                cubicTo(w * 0.3f, h * 0.80f, w * 0.7f, h * 0.78f, w * 1.1f, h * 0.94f)
            },
            Color(0x33FFFFFF), style = Stroke(1.dp.toPx()),
        )
        drawPath(
            Path().apply {
                moveTo(-w * 0.1f, h * 0.20f)
                cubicTo(w * 0.1f, h * 0.45f, w * 0.05f, h * 0.7f, w * 0.3f, h * 1.05f)
            },
            Color(0x14FFFFFF), style = Stroke(1.dp.toPx()),
        )

        if (sparkles) {
            sparkle(Offset(w * 0.84f, h * 0.31f), 7.dp.toPx())
            sparkle(Offset(w * 0.5f, h * 0.68f), 11.dp.toPx())
        }
    }
}

/** Ngôi sao bốn cánh: cánh cong về tâm, kèm quầng rất mờ. */
private fun DrawScope.sparkle(c: Offset, r: Float) {
    val p = Path().apply {
        moveTo(c.x, c.y - r)
        quadraticTo(c.x, c.y, c.x + r, c.y)
        quadraticTo(c.x, c.y, c.x, c.y + r)
        quadraticTo(c.x, c.y, c.x - r, c.y)
        quadraticTo(c.x, c.y, c.x, c.y - r)
        close()
    }
    drawCircle(Color(0x14FFFFFF), radius = r * 1.8f, center = c)
    drawPath(p, Color(0xFFF4F5F6))
}

/** Chữ "zFamily" nghiêng, tô bạc từ sáng sang xám. */
@Composable
fun ZfWordmark(size: TextUnit, modifier: Modifier = Modifier) {
    Text(
        "zFamily",
        modifier,
        style = TextStyle(
            brush = Brush.linearGradient(listOf(Color(0xFFF6F7F9), Color(0xFFA6AAB2))),
            fontSize = size,
            fontStyle = FontStyle.Italic,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
        ),
    )
}
