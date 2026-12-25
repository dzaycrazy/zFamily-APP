package org.dzaycrazy.zfamily.next.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dzaycrazy.zfamily.next.ui.icons.ZfIcons
import org.dzaycrazy.zfamily.next.ui.kit.ZfIconButton
import org.dzaycrazy.zfamily.next.ui.kit.zfFadeClickable

private val HeaderFill = Color(0xFF111111)

/**
 * v1.0.0.92: đầu đoạn chat theo ảnh v1.0.0.44, tên và trạng thái nằm giữa màn, nút bên phải.
 * Hành động null thì không vẽ nút: nhóm chưa gọi được, đoạn chính thức và AI không có hồ sơ để mở.
 */
@Composable
internal fun ChatHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onProfile: (() -> Unit)?,
    onVoiceCall: (() -> Unit)?,
    onVideoCall: (() -> Unit)?,
) {
    Column(Modifier.fillMaxWidth().background(HeaderFill).statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(60.dp)) {
            ZfIconButton(ZfIcons.ChevronLeft, "Quay lại", onBack, Modifier.align(Alignment.CenterStart).padding(start = 6.dp), iconSize = 28.dp)
            // Chừa hai bên bằng nhau để tên luôn nằm đúng giữa màn
            val side = if (onVoiceCall != null) 122.dp else 56.dp
            Column(
                Modifier.align(Alignment.Center).padding(horizontal = side)
                    .then(if (onProfile != null) Modifier.zfFadeClickable(onClick = onProfile) else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(title, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotEmpty()) {
                    Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)) {
                if (onVoiceCall != null) ZfIconButton(ZfIcons.Phone, "Gọi thoại", onVoiceCall, box = 42.dp, iconSize = 22.dp)
                if (onVideoCall != null) ZfIconButton(ZfIcons.Video, "Gọi video", onVideoCall, box = 42.dp, iconSize = 25.dp)
                if (onProfile != null) ZfIconButton(ZfIcons.Ellipsis, "Xem hồ sơ", onProfile, box = 42.dp)
            }
        }
    }
}
