package org.dzaycrazy.zfamily.next.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.media.LocalMediaEnv

private const val MAX_SCALE = 5f

/**
 * Xem ảnh đại diện / ảnh bìa to (web: `#puZoom`): bấm đúp hoặc chụm để phóng, kéo để dời, "Về cỡ gốc" khi đang phóng.
 * [src] là đường dẫn ảnh của server; rỗng (hồ sơ chưa có ảnh) thì hiện chữ cái đầu như avatar nhỏ.
 */
@Composable
fun ProfileZoomScreen(kind: String, src: String, name: String, onClose: () -> Unit) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val title = if (kind == "banner") "Ảnh bìa" else "Ảnh đại diện"

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, MAX_SCALE)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                    })
                }
                .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
            contentAlignment = Alignment.Center,
        ) {
            if (src.isNotEmpty()) {
                AsyncImage(
                    model = ImageRequest.Builder(ctx).data(env.urls.resolve(src)).build(), contentDescription = title,
                    imageLoader = env.imageLoader, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                )
            } else ZfLetter(name, 160.dp)
        }
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).padding(start = 12.dp), color = Color.White, style = MaterialTheme.typography.titleMedium)
                if (scale > 1f) TextButton({ scale = 1f; offset = Offset.Zero }) { Text("Về cỡ gốc", color = Color.White) }
                TextButton(onClose) { Text("Đóng", color = Color.White) }
            }
        }
        Text(
            "Bấm đúp hoặc chụm để phóng to", Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp),
            color = Color(0xFFB0B0B6), style = MaterialTheme.typography.bodySmall,
        )
    }
}
