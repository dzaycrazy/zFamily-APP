package org.dzaycrazy.zfamily.next.ui.media

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import androidx.compose.material3.MaterialTheme

private const val MAX_ZOOM = 5f

/** Xem ảnh toàn màn hình: vuốt ngang đổi ảnh, hai ngón hoặc chạm đúp để phóng, khi đang phóng thì kéo để di chuyển. */
@Composable
fun ImageViewerScreen(ids: List<String>, start: Int, onBack: () -> Unit) {
    val env = LocalMediaEnv.current
    val pager = rememberPagerState(initialPage = start.coerceIn(0, (ids.size - 1).coerceAtLeast(0))) { ids.size }
    var zoomed by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { ids[it] }) { page ->
            ZoomableImage(env.urls.image(ids[page]), onZoom = { zoomed = it })
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onBack) { Text("Đóng", color = Color.White) }
            Box(Modifier.weight(1f))
            if (ids.size > 1) Text("${pager.currentPage + 1}/${ids.size}", color = Color.White, modifier = Modifier.padding(end = 12.dp))
        }
    }
}

@Composable
private fun ZoomableImage(url: String, onZoom: (Boolean) -> Unit) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    fun clamp(o: Offset, s: Float): Offset {
        val mx = box.width * (s - 1f) / 2f; val my = box.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    Box(
        Modifier.fillMaxSize().onSizeChanged { box = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    scale = if (scale > 1f) 1f else 2.5f
                    offset = Offset.Zero
                    onZoom(scale > 1f)
                })
            }
            .pointerInput(Unit) {
                // Chỉ chặn sự kiện khi đang phóng hoặc có hai ngón: ảnh vừa khung thì để Pager nhận cú vuốt ngang
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (ev.changes.size > 1 || scale > 1f) {
                            val z = ev.calculateZoom(); val p = ev.calculatePan()
                            scale = (scale * z).coerceIn(1f, MAX_ZOOM)
                            offset = if (scale > 1f) clamp(offset + p, scale) else Offset.Zero
                            onZoom(scale > 1f)
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(ctx).data(url).build(),
            contentDescription = null,
            imageLoader = env.imageLoader,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
            loading = { Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = Color.White) } },
            error = { Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Không tải được ảnh", color = Color.White) } },
        )
    }
}

/** Phát video toàn màn hình bằng ExoPlayer qua OkHttp của app (có token, hỗ trợ Range nên tua được). */
@OptIn(UnstableApi::class)
@Composable
fun VideoViewerScreen(id: String, onBack: () -> Unit) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val player = remember(id) {
        ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(env.http))).build().apply {
            setMediaItem(MediaItem.fromUri(env.urls.video(id)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player, owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) player.pause() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); player.release() }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { c -> PlayerView(c).apply { this.player = player; useController = true } }, modifier = Modifier.fillMaxSize())
        TextButton(onBack, Modifier.statusBarsPadding().padding(4.dp)) { Text("Đóng", color = Color.White) }
    }
}

/**
 * Phát tin nhắn thoại: một ExoPlayer dùng chung cho cả màn chat, một lúc chỉ phát một tin.
 * Người dùng chạm vào tin đang phát thì dừng; chạm tin khác thì chuyển sang tin đó.
 */
@OptIn(UnstableApi::class)
class VoiceController(ctx: android.content.Context, private val env: MediaEnv, private val onChange: (String?) -> Unit) {
    private val player = ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(env.http))).build()
    private var current: String? = null

    init {
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { if (state == androidx.media3.common.Player.STATE_ENDED) stop() }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { stop() }
        })
    }

    fun toggle(id: String) {
        if (current == id) { stop(); return }
        current = id
        player.setMediaItem(MediaItem.fromUri(env.urls.voice(id)))
        player.prepare()
        player.play()
        onChange(id)
    }

    fun stop() {
        player.stop(); player.clearMediaItems()
        current = null
        onChange(null)
    }

    fun release() { player.release() }
}
