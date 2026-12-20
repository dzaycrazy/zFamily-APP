package org.dzaycrazy.zfamily.next.ui.widget

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** Cầu nối Compose → [ClipTrimView] (Java). Mọi số đo bằng giây; [onChange] gọi khi người dùng kéo khung. */
@Composable
fun ClipTrim(
    totalSec: Float, startSec: Float, lenSec: Float, onChange: (start: Float, len: Float) -> Unit,
    modifier: Modifier = Modifier, minSec: Float = 5f, maxSec: Float = 30f, seed: Long = 11L,
) {
    val dim = MaterialTheme.colorScheme.outlineVariant.toArgb()
    val lit = MaterialTheme.colorScheme.onSurface.toArgb()
    val edge = MaterialTheme.colorScheme.primary.toArgb()
    val latest by rememberUpdatedState(onChange)
    AndroidView(
        modifier = modifier.fillMaxWidth().height(56.dp),
        factory = { ctx -> ClipTrimView(ctx).apply { setListener { s, l -> latest(s, l) } } },
        update = { v ->
            v.setColors(dim, lit, edge)
            v.setTrack(totalSec, minSec, maxSec, seed)
            v.setClip(startSec, lenSec)
        },
    )
}
