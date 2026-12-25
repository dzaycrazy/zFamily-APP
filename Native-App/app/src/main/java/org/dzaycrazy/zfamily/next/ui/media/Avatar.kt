package org.dzaycrazy.zfamily.next.ui.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

/**
 * Avatar của [user] (tên đăng nhập), mặc định tròn; [shape] đổi hình (danh sách chat dùng ô vuông bo góc như web). Chưa có ảnh, đang tải hoặc lỗi thì hiện chữ cái đầu của [label].
 * Server trả sẵn bản thu nhỏ cho avatar nên không cần xin cỡ riêng.
 * [strong] = chữ đậm màu chữ chính (danh sách và khung chat theo ảnh v1.0.0.44); [fill] đổi nền của ô chữ.
 */
@Composable
fun Avatar(user: String?, label: String, size: Dp, modifier: Modifier = Modifier, shape: Shape = CircleShape, fill: Color = Color.Unspecified, strong: Boolean = false) {
    val env = LocalMediaEnv.current
    val map by env.avatarStore.avatars.collectAsStateWithLifecycle()
    AvatarUrl(user?.let { map[it] }.orEmpty(), label, size, modifier, shape, fill, strong)
}

/** Như [Avatar] nhưng theo đường dẫn ảnh đã biết ([url] rỗng = chưa có ảnh, hiện chữ cái đầu). */
@Composable
fun AvatarUrl(url: String, label: String, size: Dp, modifier: Modifier = Modifier, shape: Shape = CircleShape, fill: Color = Color.Unspecified, strong: Boolean = false) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    Box(modifier.size(size).clip(shape).background(fill.takeOrElse { MaterialTheme.colorScheme.surfaceVariant }), Alignment.Center) {
        val initial: @Composable () -> Unit = {
            Box(Modifier.size(size), Alignment.Center) {
                Text(
                    initialOf(label), fontSize = (size.value * 0.42f).sp,
                    color = if (strong) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (strong) FontWeight.Bold else null,
                )
            }
        }
        if (url.isEmpty()) initial() else SubcomposeAsyncImage(
            model = ImageRequest.Builder(ctx).data(env.urls.resolve(url)).build(),
            contentDescription = null,
            imageLoader = env.imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size),
            loading = { initial() },
            error = { initial() },
        )
    }
}

internal fun initialOf(label: String): String =
    label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
