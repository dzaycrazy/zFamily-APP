package org.dzaycrazy.zfamily.next.ui.media

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.formatSize
import java.io.File

/** Hành động khi chạm vào một đính kèm; AppNav/ChatScreen quyết định mở trình xem hay tải tệp. */
class MediaActions(
    val openImages: (ids: List<String>, index: Int) -> Unit,
    val openVideo: (id: String) -> Unit,
    val openFile: (Attachment) -> Unit,
    val toggleVoice: (Attachment) -> Unit,
    val playingVoice: String?,
    val downloading: Set<String>,
)

private val Tile = RoundedCornerShape(10.dp)
private const val MAX_IMG_W = 260
private const val MAX_IMG_H = 340

/** Vẽ toàn bộ đính kèm của một tin: ảnh (1 tấm to, nhiều tấm lưới 2 cột), video, tệp, thoại. */
@Composable
fun AttachmentsView(atts: List<Attachment>, fg: Color, actions: MediaActions, modifier: Modifier = Modifier) {
    val images = atts.filter { it.kind == AttKind.Image }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (images.size) {
            0 -> Unit
            1 -> SingleImage(images[0]) { actions.openImages(listOf(images[0].id), 0) }
            else -> ImageGrid(images) { actions.openImages(images.map { it.id }, it) }
        }
        atts.forEach { a ->
            when (a.kind) {
                AttKind.Video -> VideoTile(a) { actions.openVideo(a.id) }
                AttKind.File -> FileCard(a, fg, a.id in actions.downloading) { actions.openFile(a) }
                AttKind.Voice -> VoiceRow(a, fg, actions.playingVoice == a.id) { actions.toggleVoice(a) }
                AttKind.Image -> Unit
            }
        }
    }
}

@Composable
private fun SingleImage(a: Attachment, onClick: () -> Unit) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    // GIF dùng bản gốc để còn chuyển động; ảnh thường dùng bản thu nhỏ để nhanh
    val url = if (a.isGif) env.urls.image(a.id) else env.urls.imageThumb(a.id, 720)
    SubcomposeAsyncImage(
        model = ImageRequest.Builder(ctx).data(url).build(),
        contentDescription = null,
        imageLoader = env.imageLoader,
        contentScale = ContentScale.Fit,
        modifier = Modifier.clip(Tile).sizeIn(maxWidth = MAX_IMG_W.dp, maxHeight = MAX_IMG_H.dp).clickable(onClick = onClick),
        loading = { Box(Modifier.size(180.dp).background(MaterialTheme.colorScheme.surface)) },
        error = { Box(Modifier.size(180.dp, 90.dp).background(MaterialTheme.colorScheme.surface), Alignment.Center) { Text("Không tải được ảnh", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
    )
}

@Composable
private fun ImageGrid(images: List<Attachment>, onOpen: (Int) -> Unit) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    val cell = 128.dp
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        images.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                pair.forEachIndexed { col, a ->
                    AsyncImage(
                        model = ImageRequest.Builder(ctx).data(if (a.isGif) env.urls.image(a.id) else env.urls.imageThumb(a.id, 360)).build(),
                        contentDescription = null,
                        imageLoader = env.imageLoader,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(cell).clip(Tile).background(MaterialTheme.colorScheme.surface).clickable { onOpen(row * 2 + col) },
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoTile(a: Attachment, onClick: () -> Unit) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    Box(Modifier.width(240.dp).aspectRatio(16f / 9f).clip(Tile).background(Color.Black).clickable(onClick = onClick), Alignment.Center) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(env.urls.videoPoster(a.id, 480)).build(),
            contentDescription = null, imageLoader = env.imageLoader, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
        )
        PlayBadge(Modifier.size(44.dp))
        if (a.durationSec > 0) Text(
            clock(a.durationSec), color = Color.White, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

/** Vòng tròn mờ + tam giác phát, vẽ bằng Canvas (không cần bộ icon). */
@Composable
fun PlayBadge(modifier: Modifier) {
    Canvas(modifier) {
        drawCircle(Color(0xB3000000))
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.40f, h * 0.30f); lineTo(w * 0.72f, h * 0.50f); lineTo(w * 0.40f, h * 0.70f); close()
        }
        drawPath(p, Color.White)
    }
}

@Composable
private fun FileCard(a: Attachment, fg: Color, busy: Boolean, onClick: () -> Unit) {
    Row(Modifier.clip(Tile).clickable(enabled = !busy, onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(fg.copy(alpha = 0.15f)), Alignment.Center) {
            Text(extOf(a.name), color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        Column(Modifier.padding(start = 10.dp).sizeIn(maxWidth = 200.dp)) {
            Text(a.name.ifEmpty { "Tệp" }, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(if (busy) "Đang tải" else formatSize(a.size), color = fg.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun VoiceRow(a: Attachment, fg: Color, playing: Boolean, onClick: () -> Unit) {
    Row(Modifier.clip(Tile).clickable(onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(36.dp)) {
            drawCircle(fg.copy(alpha = 0.18f))
            val w = size.width; val h = size.height
            if (playing) {
                drawRect(fg, Offset(w * 0.34f, h * 0.30f), androidx.compose.ui.geometry.Size(w * 0.11f, h * 0.40f))
                drawRect(fg, Offset(w * 0.55f, h * 0.30f), androidx.compose.ui.geometry.Size(w * 0.11f, h * 0.40f))
            } else {
                val p = Path().apply { moveTo(w * 0.38f, h * 0.28f); lineTo(w * 0.72f, h * 0.50f); lineTo(w * 0.38f, h * 0.72f); close() }
                drawPath(p, fg)
            }
        }
        Text(if (a.durationSec > 0) clock(a.durationSec) else "Thoại", color = fg, modifier = Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Tệp đang chờ gửi: ảnh/video hiện hình trên máy, thoại và tệp hiện tên; [progress] null = chưa đo được. */
@Composable
fun LocalMediaView(media: List<LocalMedia>, progress: Float?, fg: Color) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val visual = media.filter { it.kind == AttKind.Image || it.kind == AttKind.Video }
        visual.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                pair.forEach { m ->
                    Box(Modifier.size(if (visual.size == 1) 180.dp else 128.dp).clip(Tile).background(MaterialTheme.colorScheme.surface), Alignment.Center) {
                        AsyncImage(
                            model = ImageRequest.Builder(ctx).data(File(m.path)).size(360).build(),
                            contentDescription = null, imageLoader = env.imageLoader, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
                        )
                        if (m.kind == AttKind.Video) PlayBadge(Modifier.size(36.dp))
                    }
                }
            }
        }
        media.filter { it.kind == AttKind.File || it.kind == AttKind.Voice }.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(fg.copy(alpha = 0.15f)), Alignment.Center) {
                    Text(if (m.kind == AttKind.Voice) "THOẠI" else extOf(m.name), color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                Column(Modifier.padding(start = 10.dp).sizeIn(maxWidth = 200.dp)) {
                    Text(if (m.kind == AttKind.Voice) "Tin thoại " + clock(m.durationSec) else m.name, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(formatSize(m.size), color = fg.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.width(200.dp))
    }
}

fun extOf(name: String): String =
    name.substringAfterLast('.', "").take(4).uppercase().ifEmpty { "TỆP" }

fun clock(totalSec: Int): String {
    val h = totalSec / 3600; val m = totalSec % 3600 / 60; val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
