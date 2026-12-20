package org.dzaycrazy.zfamily.next.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import org.dzaycrazy.zfamily.next.domain.model.ProfileText
import org.dzaycrazy.zfamily.next.ui.media.AvatarUrl
import org.dzaycrazy.zfamily.next.ui.media.LocalMediaEnv

/**
 * Đầu hồ sơ dùng chung: ảnh bìa (hoặc màu bìa), avatar, tên, @user, tiểu sử, rồi [content] (số liệu, nút) bên dưới.
 * [onBannerClick] / [onAvatarClick] (nếu có) mở trình xem ảnh to, như bấm banner/avatar ở popup hồ sơ của web.
 */
@Composable
fun ProfileHeader(
    banner: String,
    bannerColor: String,
    avatar: String,
    name: String,
    handle: String,
    bio: String,
    onBannerClick: (() -> Unit)? = null,
    onAvatarClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    val tint = ProfileText.bannerColor(bannerColor)?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(120.dp).background(tint).then(if (onBannerClick != null) Modifier.clickable(onClick = onBannerClick) else Modifier)) {
            if (banner.isNotEmpty()) AsyncImage(
                model = ImageRequest.Builder(ctx).data(env.urls.resolve(banner)).build(),
                contentDescription = null,
                imageLoader = env.imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Avatar nhô xuống dưới ảnh bìa; viền cùng màu nền để tách khỏi ảnh bìa
        Box(
            Modifier.align(Alignment.BottomStart).offset(y = 36.dp).padding(start = 16.dp)
                .clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(3.dp)
                .then(if (onAvatarClick != null) Modifier.clickable(onClick = onAvatarClick) else Modifier),
        ) { AvatarUrl(avatar, name, 72.dp) }
    }
    Spacer(Modifier.height(44.dp))
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(name, style = MaterialTheme.typography.titleLarge)
        Text(handle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (bio.isNotBlank()) Text(bio.trim(), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge)
        content()
    }
}
