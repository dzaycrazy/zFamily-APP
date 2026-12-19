package org.dzaycrazy.zfamily.next.ui.skeleton

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Độ đậm hiện tại của mọi khối skeleton trong cùng một [SkeletonHost]; đọc trong graphicsLayer nên chỉ vẽ lại, không dựng lại giao diện. */
private val LocalSkeletonAlpha = compositionLocalOf<State<Float>?> { null }

private const val ALPHA_LOW = 0.45f
private const val ALPHA_HIGH = 1f
private const val ALPHA_STILL = 0.8f
private const val PULSE_MS = 900

/** Bọc một cụm skeleton để tất cả khối đập cùng nhịp. Người dùng tắt hoạt ảnh hệ thống (scale 0) thì đứng yên. */
@Composable
fun SkeletonHost(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val alpha: State<Float> = if (still) {
        remember { mutableFloatStateOf(ALPHA_STILL) }
    } else {
        rememberInfiniteTransition(label = "skeleton").animateFloat(
            initialValue = ALPHA_LOW, targetValue = ALPHA_HIGH,
            animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "skeleton-alpha",
        )
    }
    CompositionLocalProvider(LocalSkeletonAlpha provides alpha, content = content)
}

/** Một khối chờ. Màu phẳng, chỉ đổi độ đậm (không có dải sáng chạy ngang). */
@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(6.dp), color: Color = MaterialTheme.colorScheme.outlineVariant) {
    val a = LocalSkeletonAlpha.current
    Box(modifier.graphicsLayer { alpha = a?.value ?: ALPHA_STILL }.clip(shape).background(color))
}

@Composable
fun SkeletonLine(width: Dp, height: Dp = 12.dp, modifier: Modifier = Modifier) = SkeletonBlock(modifier.width(width).height(height))

@Composable
fun SkeletonCircle(size: Dp, modifier: Modifier = Modifier) = SkeletonBlock(modifier.size(size), CircleShape)

/** Một hàng danh sách: avatar tròn, hai dòng chữ, tuỳ chọn một nút ở cuối. */
@Composable
fun ListRowSkeleton(trailing: Boolean = false, avatar: Dp = 44.dp) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SkeletonCircle(avatar)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SkeletonLine(150.dp, 14.dp)
            SkeletonLine(96.dp, 10.dp)
        }
        if (trailing) SkeletonBlock(Modifier.width(72.dp).height(34.dp), RoundedCornerShape(17.dp))
    }
}

/** Danh sách chờ. Độ rộng dòng chữ đổi nhẹ theo hàng để không giống hàng loạt. */
@Composable
fun ListSkeleton(rows: Int = 8, trailing: Boolean = false, modifier: Modifier = Modifier) {
    SkeletonHost {
        Column(modifier.fillMaxWidth()) { repeat(rows) { ListRowSkeleton(trailing) } }
    }
}

/** Đầu hồ sơ chờ: ảnh bìa, avatar nhô xuống, tên, @user và vài dòng tiểu sử. */
@Composable
fun ProfileSkeleton(withFields: Boolean = false) {
    SkeletonHost {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth()) {
                SkeletonBlock(Modifier.fillMaxWidth().height(120.dp), RoundedCornerShape(0.dp))
                SkeletonCircle(78.dp, Modifier.align(Alignment.BottomStart).offset(y = 36.dp).padding(start = 16.dp))
            }
            Spacer(Modifier.height(52.dp))
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SkeletonLine(180.dp, 20.dp)
                SkeletonLine(110.dp, 12.dp)
                Spacer(Modifier.height(4.dp))
                SkeletonBlock(Modifier.fillMaxWidth().height(12.dp))
                SkeletonBlock(Modifier.fillMaxWidth(0.7f).height(12.dp))
                if (withFields) {
                    Spacer(Modifier.height(16.dp))
                    repeat(3) { SkeletonBlock(Modifier.fillMaxWidth().height(56.dp), RoundedCornerShape(4.dp)) }
                } else {
                    Spacer(Modifier.height(12.dp))
                    SkeletonBlock(Modifier.fillMaxWidth().height(40.dp), RoundedCornerShape(20.dp))
                }
            }
        }
    }
}

/** Ảnh đang mở toàn màn hình: nền tối đập nhẹ. */
@Composable
fun ViewerSkeleton() {
    SkeletonHost { SkeletonBlock(Modifier.fillMaxSize(), RoundedCornerShape(0.dp), Color(0xFF2A2A2D)) }
}
