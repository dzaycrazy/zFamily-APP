package org.dzaycrazy.zfamily.next.ui.profile

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.dzaycrazy.zfamily.next.ui.feed.PostCard
import org.dzaycrazy.zfamily.next.ui.kit.ZfMediaBox
import org.dzaycrazy.zfamily.next.ui.kit.ZfSegmented
import org.dzaycrazy.zfamily.next.ui.sample.Sample

/**
 * Ba tab dưới đầu hồ sơ (web: `pu-tabs`): Bài đăng, Story, Ảnh & video. UI tĩnh: bài đăng lấy từ dữ liệu mẫu và gán cho [author],
 * Story và Ảnh & video là lưới ô mẫu 3 cột. Chưa tải gì của người đó từ server.
 */
@Composable
fun ProfileTabsPane(author: String) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ZfSegmented(listOf("Bài đăng", "Story", "Ảnh & video"), tab, { tab = it })
    when (tab) {
        0 -> Sample.posts.take(2).forEach { PostCard(it.copy(author = author)) }
        1 -> MediaGrid(List(3) { "Story" })
        else -> MediaGrid(listOf("Ảnh", "Video", "Ảnh", "Ảnh", "Video", "Ảnh"))
    }
}

@Composable
private fun MediaGrid(labels: List<String>) {
    labels.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp)) {
            row.forEach { label -> Box(Modifier.weight(1f).padding(1.dp).aspectRatio(1f)) { ZfMediaBox(label, Modifier.fillMaxSize()) } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
