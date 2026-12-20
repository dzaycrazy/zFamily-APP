package org.dzaycrazy.zfamily.next.ui.brand

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dzaycrazy.zfamily.next.R

private const val INTRO_MS = 1_000
private const val SWEEP_MS = 1_500
private const val SWEEP_GAP_MS = 700

/** [t] chạy 0..1; trả 0..1 của đoạn [from, from+len] có làm mượt. */
private fun stage(t: Float, from: Float, len: Float): Float = FastOutSlowInEasing.transform(((t - from) / len).coerceIn(0f, 1f))

/**
 * Màn lúc mới mở app (chưa biết đã đăng nhập hay chưa): hai mảnh của chữ Z trượt vào từ hai góc đối diện rồi khớp lại,
 * tên và câu khẩu hiệu hiện dần, sau đó một vệt sáng quét qua chữ Z theo chu kỳ cho tới khi màn này đóng.
 * Hai mảnh là `logo_z_light` và `logo_z_silver` (cùng khung 100x100, sinh từ `tools/build-logo-icons.py`).
 * Người dùng tắt hoạt ảnh hệ thống (scale 0) thì hiện thẳng trạng thái cuối, không chuyển động.
 */
@Composable
fun SplashScreen() {
    val ctx = LocalContext.current
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val intro = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { if (!still) intro.animateTo(1f, tween(INTRO_MS, easing = LinearEasing)) }
    val sweep: State<Float> = if (still) {
        remember { mutableFloatStateOf(-1f) }
    } else {
        rememberInfiniteTransition(label = "splash-sweep").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(SWEEP_MS + SWEEP_GAP_MS, easing = LinearEasing), RepeatMode.Restart),
            label = "splash-sweep-x",
        )
    }

    Box(Modifier.fillMaxSize()) {
        ZfBackdrop(sparkles = true)
        Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            Box(
                Modifier.size(132.dp)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // Vệt sáng chỉ vẽ lên chỗ đã có chữ Z (SrcAtop), và chỉ sau khi hai mảnh đã khớp; chạy trong SWEEP_MS đầu của mỗi chu kỳ, phần còn lại là nghỉ.
                        val run = sweep.value * (SWEEP_MS + SWEEP_GAP_MS) / SWEEP_MS
                        if (intro.value >= 1f && run <= 1f) {
                            val band = size.width * 0.4f
                            val x = -band + FastOutSlowInEasing.transform(run) * (size.width + 2 * band)
                            drawRect(
                                Brush.linearGradient(
                                    listOf(Color.Transparent, Color(0x73FFFFFF), Color.Transparent),
                                    start = Offset(x - band, 0f), end = Offset(x + band, band * 0.6f),
                                ),
                                blendMode = BlendMode.SrcAtop,
                            )
                        }
                    },
            ) {
                Image(
                    painterResource(R.drawable.logo_z_light), contentDescription = "zFamily",
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val p = stage(intro.value, 0f, 0.7f)
                        translationX = -(1f - p) * 30.dp.toPx(); translationY = -(1f - p) * 30.dp.toPx(); alpha = p
                    },
                )
                Image(
                    painterResource(R.drawable.logo_z_silver), contentDescription = null,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val p = stage(intro.value, 0.15f, 0.7f)
                        translationX = (1f - p) * 30.dp.toPx(); translationY = (1f - p) * 30.dp.toPx(); alpha = p
                    },
                )
            }
            Column(Modifier.graphicsLayer { alpha = stage(intro.value, 0.55f, 0.45f) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(28.dp))
                ZfWordmark(44.sp)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(36.dp).height(1.dp).background(Color(0x33FFFFFF)))
                    Text("Together Stronger", Modifier.padding(horizontal = 12.dp), color = Color(0xFFC9CACE), fontSize = 15.sp, letterSpacing = 2.sp)
                    Box(Modifier.width(36.dp).height(1.dp).background(Color(0x33FFFFFF)))
                }
            }
        }
    }
}
