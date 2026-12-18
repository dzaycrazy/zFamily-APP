package org.dzaycrazy.zfamily.next.ui.call

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/** Vẽ một VideoTrack bằng SurfaceViewRenderer (phần cứng, dùng chung EGL với bộ giải mã). */
@Composable
fun VideoRenderer(track: VideoTrack?, egl: EglBase.Context?, modifier: Modifier = Modifier, mirror: Boolean = false, overlay: Boolean = false) {
    if (egl == null) return
    var view by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { c ->
            SurfaceViewRenderer(c).apply {
                init(egl, null)
                setEnableHardwareScaler(true)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setMirror(mirror)
                setZOrderMediaOverlay(overlay)
                view = this
            }
        },
        onRelease = { it.release() },
    )
    DisposableEffect(track, view) {
        val v = view
        if (track != null && v != null) runCatching { track.addSink(v) }
        // track có thể đã bị huỷ cùng cuộc gọi trước khi khối này chạy: bỏ qua lỗi
        onDispose { if (track != null && v != null) runCatching { track.removeSink(v) } }
    }
}
