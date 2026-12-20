package org.dzaycrazy.zfamily.next.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.dzaycrazy.zfamily.next.ui.feed.feedSection
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfCard
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.sample.Sample
import org.dzaycrazy.zfamily.next.ui.sample.SampleConv
import org.dzaycrazy.zfamily.next.ui.sample.SamplePerson

/**
 * Tab Trang chủ (UI tĩnh). Thứ tự như web (`tab-home.html`): lời chào + chuông, cuộc gọi nhóm đang mở,
 * lời mời kết bạn, đang hoạt động, tin nhắn gần đây, rồi Bảng tin. Mục chưa có dữ liệu thì ẩn, không dựng trạng thái trống.
 */
@Composable
fun HomeScreen(
    onNotifications: () -> Unit = {},
    onOpenChats: () -> Unit = {},
    onOpenChat: (String) -> Unit = {},
    onFriends: () -> Unit = {},
    onStoryNew: () -> Unit = {},
    onStoryOpen: (Int) -> Unit = {},
    onCompose: (photo: Boolean) -> Unit = {},
    onEditPost: (Int) -> Unit = {},
) {
    var scope by rememberSaveable { mutableStateOf(0) }
    val requests = remember { mutableStateListOf<SamplePerson>().apply { addAll(Sample.requests) } }
    val notifCount = Sample.notices.count { !it.read }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        item(key = "hello") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Xin chào, ${Sample.me.name}", style = MaterialTheme.typography.titleLarge)
                    Text("Có ${Sample.convs.sumOf { it.unread }} tin chưa đọc", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onNotifications) { Text(if (notifCount > 0) "Thông báo ($notifCount)" else "Thông báo") }
            }
        }
        if (Sample.calls.isNotEmpty()) {
            item(key = "calls-h") { Heading("Cuộc gọi nhóm đang diễn ra") }
            items(Sample.calls, key = { "call-" + it.title }) { c ->
                ZfCard {
                    Text(c.title, style = MaterialTheme.typography.titleMedium)
                    Text("${c.members} người đang gọi · ${c.host} bắt đầu", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ZfButton("Tham gia", modifier = Modifier.padding(top = 10.dp).fillMaxWidth())
                }
            }
        }
        if (requests.isNotEmpty()) {
            item(key = "reqs-h") {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Lời mời kết bạn", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onFriends) { Text("Bạn bè") }
                }
            }
            items(requests.toList(), key = { "req-" + it.user }) { p ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ZfLetter(p.name, 44.dp, Modifier.padding(end = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(p.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton({ requests.remove(p) }) { Text("Từ chối") }
                    ZfButton("Chấp nhận", { requests.remove(p) })
                }
            }
        }
        item(key = "online-h") { Heading("Đang hoạt động") }
        item(key = "online") { OnlineStrip(Sample.people.filter { it.online }, onOpenChat) }
        item(key = "recent-h") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tin nhắn", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onOpenChats) { Text("Xem tất cả") }
            }
        }
        items(Sample.convs.take(3), key = { "rc-" + it.name }) { c -> RecentRow(c) { onOpenChat(c.name) } }
        feedSection(
            Sample.posts, scope, onScope = { scope = it }, onCompose = onCompose,
            onEdit = { onEditPost(Sample.posts.indexOf(it)) },
            onStory = { s -> if (s.mine && s.items.isEmpty()) onStoryNew() else onStoryOpen(Sample.stories.indexOf(s)) },
        )
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun OnlineStrip(people: List<SamplePerson>, onOpen: (String) -> Unit) {
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Column(Modifier.width(2.dp)) {} }
        items(people, key = { it.user }) { p ->
            Column(Modifier.width(64.dp).clickable { onOpen(p.user) }, horizontalAlignment = Alignment.CenterHorizontally) {
                ZfLetter(p.name, 52.dp)
                Text(p.name.substringAfterLast(' '), Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun RecentRow(c: SampleConv, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        ZfLetter(c.name, 44.dp, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = if (c.unread > 0) FontWeight.SemiBold else FontWeight.Normal)
            Text(c.last, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(c.time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (c.unread > 0) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp)) {
                    Text(c.unread.toString(), Modifier.padding(horizontal = 8.dp, vertical = 1.dp), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
