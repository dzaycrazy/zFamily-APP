package org.dzaycrazy.zfamily.next.ui.widget

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** Cầu nối Compose → [StoryProgressView] (Java). [active] là story đang chạy, [fraction] 0..1 là tiến độ của nó. */
@Composable
fun StoryProgress(count: Int, active: Int, fraction: Float, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { ctx -> StoryProgressView(ctx) },
        update = { v -> v.setProgress(count, active, fraction) },
    )
}
