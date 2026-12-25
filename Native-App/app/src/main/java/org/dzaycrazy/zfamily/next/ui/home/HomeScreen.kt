package org.dzaycrazy.zfamily.next.ui.home

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.sp
import org.dzaycrazy.zfamily.next.ui.feed.feedSection
import org.dzaycrazy.zfamily.next.ui.icons.ZfIcons
import org.dzaycrazy.zfamily.next.ui.kit.ZfBadge
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfCard
import org.dzaycrazy.zfamily.next.ui.kit.ZfGroupAvatar
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfPill
import org.dzaycrazy.zfamily.next.ui.kit.ZfSquare
import org.dzaycrazy.zfamily.next.ui.sample.Sample
import org.dzaycrazy.zfamily.next.ui.sample.SampleConv
import org.dzaycrazy.zfamily.next.ui.sample.SamplePerson
import java.time.LocalTime

/**
 * Tab Trang chủ (UI tĩnh), theo ảnh tham chiếu v51.140 và thứ tự của web (`tab-home.html`): lời chào + chuông, cuộc gọi nhóm đang mở,
 * lời mời kết bạn, đang hoạt động, tin nhắn gần đây (một khối xám bo tròn), rồi Bảng tin. Mục chưa có dữ liệu thì ẩn.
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
    val online = Sample.people.filter { it.online }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "hello") {
            Hello(
                Greeting.title(LocalTime.now().hour, Sample.me.name),
                Greeting.summary(Sample.convs.sumOf { it.unread }, online.size),
                notifCount, onNotifications,
            )
        }
        if (Sample.calls.isNotEmpty()) {
            item(key = "calls-h") { SectionLabel("Cuộc gọi nhóm đang diễn ra") }
            items(Sample.calls, key = { "call-" + it.title }) { c ->
                ZfCard {
                    Text(c.title, style = MaterialTheme.typography.titleMedium)
                    Text("${c.members} người đang gọi · ${c.host} bắt đầu", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ZfButton("Tham gia", modifier = Modifier.padding(top = 10.dp).fillMaxWidth())
                }
            }
        }
        if (requests.isNotEmpty()) {
            item(key = "reqs-h") { SectionLabel("Lời mời kết bạn", "Bạn bè", onFriends) }
            items(requests.toList(), key = { "req-" + it.user }) { p -> RequestCard(p, onAccept = { requests.remove(p) }, onDecline = { requests.remove(p) }) }
        }
        if (online.isNotEmpty()) {
            item(key = "online-h") { SectionLabel("Đang hoạt động") }
            item(key = "online") { OnlineStrip(online, onOpenChat) }
        }
        item(key = "recent-h") { SectionLabel("Tin nhắn", "Xem tất cả", onOpenChats) }
        item(key = "recent") { RecentCard(Sample.convs.take(3), onOpenChat) }
        feedSection(
            Sample.posts, scope, onScope = { scope = it }, onCompose = onCompose,
            onEdit = { onEditPost(Sample.posts.indexOf(it)) },
            onStory = { s -> if (s.mine && s.items.isEmpty()) onStoryNew() else onStoryOpen(Sample.stories.indexOf(s)) },
        )
    }
}

/** Lời chào lớn bên trái, nút chuông đen bo góc bên phải kèm huy hiệu số thông báo chưa đọc. */
@Composable
private fun Hello(title: String, summary: String, notifCount: Int, onNotifications: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
            Text(summary, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.padding(start = 12.dp).size(48.dp)) {
            Surface(onNotifications, Modifier.fillMaxSize(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primary) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(ZfIcons.Bell, "Thông báo", Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
            if (notifCount > 0) ZfBadge(if (notifCount > 99) "99+" else notifCount.toString(), Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp))
        }
    }
}

/** Nhãn nhỏ phía trên một khối; [action] (nếu có) là chữ bấm được ở bên phải. */
@Composable
private fun SectionLabel(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) TextButton(onAction) { Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Lời mời kết bạn: khung viền bo 24dp, avatar vuông, hai nút viên thuốc bên dưới. */
@Composable
private fun RequestCard(p: SamplePerson, onAccept: () -> Unit, onDecline: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ZfSquare(p.name, 44.dp, Modifier.padding(end = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(p.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ZfPill("Chấp nhận", true, onAccept)
                ZfPill("Từ chối", false, onDecline)
            }
        }
    }
}

@Composable
private fun OnlineStrip(people: List<SamplePerson>, onOpen: (String) -> Unit) {
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Box(Modifier.width(6.dp)) }
        items(people, key = { it.user }) { p ->
            Column(Modifier.width(64.dp).clickable { onOpen(p.user) }, horizontalAlignment = Alignment.CenterHorizontally) {
                ZfLetter(p.name, 52.dp)
                Text(p.name.substringAfterLast(' '), Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Tin nhắn gần đây: một khối xám bo 28dp, mỗi dòng avatar vuông (nhóm = hai ô chồng), tên đậm, tin cuối (đậm nếu chưa đọc), giờ + huy hiệu. */
@Composable
private fun RecentCard(convs: List<SampleConv>, onOpen: (String) -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(vertical = 6.dp)) {
            convs.forEachIndexed { i, c ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 76.dp, end = 16.dp), color = Color.Transparent)
                Row(Modifier.fillMaxWidth().clickable { onOpen(c.name) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(end = 12.dp)) {
                        if (c.name.startsWith("Nhóm")) ZfGroupAvatar(c.name.removePrefix("Nhóm").ifBlank { "B" }, c.name, 48.dp)
                        else ZfSquare(c.name, 48.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            c.last, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (c.unread > 0) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (c.unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(c.time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (c.unread > 0) ZfBadge(c.unread.toString(), Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}
