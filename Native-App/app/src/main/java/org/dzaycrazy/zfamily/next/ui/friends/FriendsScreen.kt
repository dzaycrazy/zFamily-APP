package org.dzaycrazy.zfamily.next.ui.friends

import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfEmpty
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfSection
import org.dzaycrazy.zfamily.next.ui.kit.ZfTopBar
import org.dzaycrazy.zfamily.next.ui.sample.Sample
import org.dzaycrazy.zfamily.next.ui.sample.SamplePerson

/**
 * Bạn bè (UI tĩnh, `friends-markup.html` + `friends.js`): ô tìm username; chưa gõ thì Lời mời đã nhận / Lời mời đã gửi / Bạn bè (n);
 * đang gõ thì Kết quả, mỗi hàng một nút theo quan hệ (Nhắn tin / Đang chờ / Đồng ý / Kết bạn). Đổi quan hệ chỉ ở danh sách mẫu tại chỗ.
 * Khác [org.dzaycrazy.zfamily.next.ui.people.FindPeopleScreen] (đã nối server): màn này là bản đầy đủ của panel Bạn bè trên web.
 */
@Composable
fun FriendsScreen(onBack: () -> Unit, onMessage: (String) -> Unit = {}) {
    var query by rememberSaveable { mutableStateOf("") }
    val incoming = remember { mutableStateListOf<SamplePerson>().apply { addAll(Sample.requests) } }
    val outgoing = remember { mutableStateListOf<SamplePerson>().apply { addAll(Sample.outgoing) } }
    val friends = remember { mutableStateListOf<SamplePerson>().apply { addAll(Sample.people) } }

    fun accept(p: SamplePerson) { incoming.remove(p); friends.add(p.copy(note = "")) }
    val q = query.trim().lowercase()
    val pool = friends.toList() + incoming.toList() + outgoing.toList() + Sample.strangers
    val results = if (q.isEmpty()) emptyList() else pool.filter { it.user.lowercase().contains(q) || it.name.lowercase().contains(q) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        ZfTopBar("Bạn bè", onBack = onBack)
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Tìm username để kết bạn...") }, colors = zfFieldColors(),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            if (q.isNotEmpty()) {
                item(key = "res-h") { ZfSection("Kết quả") }
                if (results.isEmpty()) item(key = "res-empty") { ZfEmpty("Không tìm thấy") }
                items(results, key = { "res-" + it.user }) { p ->
                    Person(p) {
                        when {
                            p in friends -> ZfButton("Nhắn tin", { onMessage(p.user) })
                            p in outgoing -> FilledTonalButton({}, enabled = false) { Text("Đang chờ") }
                            p in incoming -> ZfButton("Đồng ý", { accept(p) })
                            else -> ZfButton("Kết bạn", { outgoing.add(p) })
                        }
                    }
                }
            } else {
                if (incoming.isNotEmpty()) {
                    item(key = "in-h") { ZfSection("Lời mời đã nhận") }
                    items(incoming.toList(), key = { "in-" + it.user }) { p ->
                        Person(p) {
                            TextButton({ incoming.remove(p) }) { Text("Từ chối") }
                            ZfButton("Đồng ý", { accept(p) })
                        }
                    }
                }
                if (outgoing.isNotEmpty()) {
                    item(key = "out-h") { ZfSection("Lời mời đã gửi") }
                    items(outgoing.toList(), key = { "out-" + it.user }) { p -> Person(p) { FilledTonalButton({}, enabled = false) { Text("Đang chờ") } } }
                }
                item(key = "fr-h") { ZfSection("Bạn bè (${friends.size})") }
                if (friends.isEmpty()) item(key = "fr-empty") { ZfEmpty("Chưa có bạn bè nào") }
                items(friends.toList(), key = { "fr-" + it.user }) { p -> Person(p) { ZfButton("Nhắn tin", { onMessage(p.user) }) } }
            }
        }
    }
}

@Composable
private fun Person(p: SamplePerson, actions: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ZfLetter(p.name, 44.dp, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text(
                if (p.note.isNotEmpty()) "@${p.user} · ${p.note}" else "@${p.user}",
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        actions()
    }
}
