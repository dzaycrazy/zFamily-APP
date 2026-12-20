package org.dzaycrazy.zfamily.next.ui.notify

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.dzaycrazy.zfamily.next.ui.kit.ZfChips
import org.dzaycrazy.zfamily.next.ui.kit.ZfDivider
import org.dzaycrazy.zfamily.next.ui.kit.ZfEmpty
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfTopBar
import org.dzaycrazy.zfamily.next.ui.sample.Sample
import org.dzaycrazy.zfamily.next.ui.sample.SampleNotice

private val SECTIONS = listOf("Hôm nay", "Hôm qua", "Trước đó")

/**
 * Trung tâm thông báo (UI tĩnh, `notify-center.js`): tab Tất cả / Chưa đọc, Đánh dấu tất cả đã đọc, Xoá tất cả (hỏi lại),
 * nhóm theo ngày, mỗi dòng có chấm chưa đọc và nút xoá. Bấm dòng thì đánh dấu đã đọc rồi gọi [onOpen].
 * Biểu tượng loại thông báo trên avatar của web (tim, bình luận...) và emoji cảm xúc chưa đưa sang: cảm xúc ghi bằng tên (Tim, Buồn...).
 */
@Composable
fun NotifyCenterScreen(onBack: () -> Unit, onSettings: () -> Unit = {}, onOpen: (SampleNotice) -> Unit = {}) {
    val items = remember { mutableStateListOf<SampleNotice>().apply { addAll(Sample.notices) } }
    var tab by rememberSaveable { mutableStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val unread = items.count { !it.read }
    val shown = (if (tab == 1) items.filter { !it.read } else items.toList()).sortedBy { it.day }

    fun markRead(id: Int) {
        val i = items.indexOfFirst { it.id == id }
        if (i >= 0 && !items[i].read) items[i] = items[i].copy(read = true)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        ZfTopBar("Thông báo", onBack = onBack, action = "Cài đặt", onAction = onSettings)
        ZfChips(listOf("Tất cả", if (unread > 0) "Chưa đọc ($unread)" else "Chưa đọc"), tab, { tab = it })
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            TextButton({ for (n in items.toList()) markRead(n.id) }, enabled = unread > 0) { Text("Đánh dấu tất cả đã đọc") }
            Box(Modifier.weight(1f))
            TextButton({ confirmClear = true }, enabled = items.isNotEmpty()) { Text("Xoá tất cả") }
        }
        ZfDivider()
        if (shown.isEmpty()) {
            ZfEmpty(if (tab == 1) "Bạn đã đọc hết thông báo." else "Chưa có thông báo nào.")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                var last = -1
                for (n in shown) {
                    if (n.day != last) {
                        last = n.day
                        val day = n.day
                        item(key = "sec-$day") {
                            Text(
                                SECTIONS[day.coerceIn(0, 2)], Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item(key = "n-${n.id}") {
                        NoticeRow(n, onClick = { markRead(n.id); onOpen(n) }, onRemove = { items.removeAll { it.id == n.id } })
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            text = { Text("Xoá tất cả thông báo?") },
            confirmButton = { TextButton({ items.clear(); confirmClear = false }) { Text("Xoá", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ confirmClear = false }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun NoticeRow(n: SampleNotice, onClick: () -> Unit, onRemove: () -> Unit) {
    val quest = n.type == "quest"
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .background(if (n.read) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        ZfLetter(if (quest) n.label else n.actors.firstOrNull().orEmpty(), 44.dp, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (quest) buildAnnotatedString { withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(action(n)) } }
                else buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(who(n)) }
                    append(" ")
                    append(action(n))
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            if (n.text.isNotEmpty() && !quest) {
                Text(n.text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(n.ago, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 6.dp, end = 4.dp).size(8.dp).clip(CircleShape).background(if (n.read) Color.Transparent else MaterialTheme.colorScheme.primary))
            XButton(onRemove)
        }
    }
}

@Composable
private fun XButton(onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(36.dp).clickable(onClick = onClick).semantics { contentDescription = "Xoá thông báo này" }) {
        val a = size.width * 0.34f
        val b = size.width * 0.66f
        drawLine(color, Offset(a, a), Offset(b, b), strokeWidth = 2.5f, cap = StrokeCap.Round)
        drawLine(color, Offset(a, b), Offset(b, a), strokeWidth = 2.5f, cap = StrokeCap.Round)
    }
}

/** Tên người (gộp): 1 người, "A và B", "A và N người khác"; thông báo nhiệm vụ do hệ thống gửi nên không có người. */
private fun who(n: SampleNotice): String = when {
    n.type == "quest" -> "Nhiệm vụ"
    n.actors.size <= 1 -> n.actors.firstOrNull().orEmpty()
    n.actors.size == 2 -> "${n.actors[0]} và ${n.actors[1]}"
    else -> "${n.actors[0]} và ${n.actors.size - 1} người khác"
}

/** Câu hành động theo `settings.notif.*` và `notif.*` của `vietnam.json`. */
private fun action(n: SampleNotice): String = when (n.type) {
    "quest" -> "Hoàn thành nhiệm vụ Vai trò ${n.label}"
    "fdReact" -> "đã thả ${n.label} vào bài viết của bạn"
    "fdComment" -> if (n.sub == "reply") "đã trả lời bình luận của bạn" else "đã bình luận bài viết của bạn"
    "fdShare" -> "đã chia sẻ bài viết của bạn"
    "fdPost" -> "đã đăng bài viết mới"
    "stReact" -> "đã thả ${n.label} vào tin của bạn"
    "friend" -> if (n.sub == "accept") "đã chấp nhận lời mời kết bạn của bạn" else "đã gửi cho bạn lời mời kết bạn"
    "chatLoc" -> if (n.where.isNotEmpty()) "đã bắt đầu chia sẻ vị trí trực tiếp trong ${n.where}" else "đã bắt đầu chia sẻ vị trí trực tiếp"
    "mention" -> if (n.where.isNotEmpty()) "đã nhắc đến bạn trong ${n.where}" else "đã nhắc đến bạn"
    else -> ""
}
