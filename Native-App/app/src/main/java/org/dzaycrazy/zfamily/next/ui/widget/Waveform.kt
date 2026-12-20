package org.dzaycrazy.zfamily.next.ui.widget

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.material3.MaterialTheme

/** Cầu nối Compose → [WaveformView] (Java). [progress] 0..1; [seed] chọn hình sóng giả khi chưa có dữ liệu thật. */
@Composable
fun Waveform(progress: Float, modifier: Modifier = Modifier, seed: Long = 7L, amplitudes: FloatArray? = null) {
    val on = MaterialTheme.colorScheme.onSurface.toArgb()
    val off = MaterialTheme.colorScheme.outlineVariant.toArgb()
    AndroidView(
        modifier = modifier.fillMaxWidth().height(32.dp),
        factory = { ctx -> WaveformView(ctx) },
        update = { v ->
            v.setColors(on, off)
            v.setAmplitudes(amplitudes ?: WaveformView.pseudo(64, seed))
            v.setProgress(progress)
        },
    )
}
