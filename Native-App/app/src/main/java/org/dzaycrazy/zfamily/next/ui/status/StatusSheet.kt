package org.dzaycrazy.zfamily.next.ui.status

import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfChips
import org.dzaycrazy.zfamily.next.ui.kit.ZfDivider
import org.dzaycrazy.zfamily.next.ui.kit.ZfHint
import org.dzaycrazy.zfamily.next.ui.kit.ZfSection
import org.dzaycrazy.zfamily.next.ui.kit.ZfSegmented
import org.dzaycrazy.zfamily.next.ui.sample.Sample
import org.dzaycrazy.zfamily.next.ui.sample.SampleSong
import org.dzaycrazy.zfamily.next.ui.widget.ClipTrim

/** Quyền xem và thời hạn của tin, chữ và thứ tự theo `status.js` (STATUS_AUDIENCES, STATUS_DURATIONS). */
internal val STATUS_AUDIENCES = listOf(
    Triple("Mọi người", "Mọi người đều thấy", "Công khai"),
    Triple("Bạn bè", "Chỉ bạn bè của bạn thấy", "Chỉ bạn bè"),
    Triple("Chỉ mình tôi", "Chỉ bạn thấy", "Chỉ mình tôi"),
)
internal val STATUS_DURATIONS = listOf("1 giờ" to 1, "7 giờ" to 7, "12 giờ" to 12, "24 giờ" to 24, "3 ngày" to 72)

private const val MAX_TEXT = 140
private const val TRACK_SEC = 215f

/** Nội dung một tin đã đặt. [emoji] rỗng = không dùng emoji; [clipStart]/[clipLen] tính bằng giây. */
data class StatusDraft(
    val text: String,
    val emoji: String = "",
    val audience: Int = 0,
    val hours: Int = 24,
    val song: SampleSong? = null,
    val clipStart: Float = 0f,
    val clipLen: Float = 15f,
)

/**
 * Tờ "Đặt tin của bạn" (UI tĩnh, theo `status-markup.html` + `status.js`): emoji tuỳ chọn + chữ tối đa 140 ký tự,
 * thêm nhạc (tìm bài, chọn đoạn bằng khung kéo), ai xem được, tự huỷ sau. Chưa gọi server, bài hát là dữ liệu mẫu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusSheet(initial: StatusDraft?, onDismiss: () -> Unit, onPost: (StatusDraft) -> Unit, onDelete: () -> Unit) {
    var text by remember { mutableStateOf(initial?.text.orEmpty()) }
    var emoji by remember { mutableStateOf(initial?.emoji.orEmpty()) }
    var emojiOpen by remember { mutableStateOf(false) }
    var audience by remember { mutableIntStateOf(initial?.audience ?: 0) }
    var hours by remember { mutableIntStateOf(initial?.hours ?: 24) }
    var song by remember { mutableStateOf(initial?.song) }
    var clipStart by remember { mutableFloatStateOf(initial?.clipStart ?: 0f) }
    var clipLen by remember { mutableFloatStateOf(initial?.clipLen ?: 15f) }
    var picking by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val canPost = text.isNotBlank() || song != null

    ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.heightIn(max = 680.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
            Text("Đặt tin của bạn", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)

            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ emojiOpen = !emojiOpen }) { Text(emoji.ifEmpty { "Emoji" }, fontSize = if (emoji.isEmpty()) 14.sp else 22.sp) }
                OutlinedTextField(
                    value = text, onValueChange = { if (it.length <= MAX_TEXT) text = it },
                    modifier = Modifier.weight(1f), placeholder = { Text("Bạn đang nghĩ gì?") }, maxLines = 3, colors = zfFieldColors(),
                )
            }
            Text(
                "${text.length}/$MAX_TEXT", Modifier.fillMaxWidth().padding(end = 16.dp, top = 2.dp),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
            if (emojiOpen) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                    Sample.statusEmojis.forEach { e ->
                        TextButton({ emoji = if (emoji == e) "" else e; emojiOpen = false }) { Text(e, fontSize = 24.sp) }
                    }
                    TextButton({ emoji = ""; emojiOpen = false }) { Text("Không dùng emoji") }
                }
            }

            ZfDivider()
            val s = song
            if (s == null) {
                Row(Modifier.fillMaxWidth().clickable { picking = !picking }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Thêm nhạc", style = MaterialTheme.typography.bodyLarge)
                        Text("Chọn bài bạn thích nhất", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 20.sp)
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.bodyLarge)
                        Text(s.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton({ song = null; picking = false }) { Text("Bỏ nhạc") }
                }
                Text("Chọn đoạn nhạc", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ClipTrim(
                    TRACK_SEC, clipStart, clipLen, onChange = { st, ln -> clipStart = st; clipLen = ln },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("Bắt đầu ${mmss(clipStart)}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Độ dài đoạn ${mmss(clipLen)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (picking && s == null) {
                OutlinedTextField(
                    value = query, onValueChange = { if (it.length <= 300) query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), singleLine = true,
                    placeholder = { Text("Tìm bài hát, nghệ sĩ hoặc dán link") }, colors = zfFieldColors(),
                )
                val q = query.trim().lowercase()
                val found = Sample.songs.filter { q.isEmpty() || it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) }
                if (found.isEmpty()) ZfHint("Không tìm thấy bài nào")
                found.forEach { sg ->
                    Row(Modifier.fillMaxWidth().clickable { song = sg; picking = false; clipStart = 0f; clipLen = 15f }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(sg.title, style = MaterialTheme.typography.bodyLarge)
                            Text(sg.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(sg.length, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            ZfSection("Ai xem được")
            ZfSegmented(STATUS_AUDIENCES.map { it.first }, audience, { audience = it })
            ZfHint(STATUS_AUDIENCES[audience].second)
            ZfSection("Tự huỷ sau")
            ZfChips(STATUS_DURATIONS.map { it.first }, STATUS_DURATIONS.indexOfFirst { it.second == hours }, { hours = STATUS_DURATIONS[it].second })
            ZfHint(expireText(hours))

            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (initial != null) TextButton({ confirmDelete = true }) { Text("Xoá ghi chú", color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.weight(1f))
                ZfButton("Huỷ", onDismiss, filled = false)
                ZfButton("Đăng", { onPost(StatusDraft(text.trim(), emoji, audience, hours, song, clipStart, clipLen)) }, enabled = canPost)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text("Xoá ghi chú này?") },
            confirmButton = { TextButton({ confirmDelete = false; onDelete() }) { Text("Xoá", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Huỷ") } },
        )
    }
}

/** Giờ tự huỷ tính từ bây giờ, chữ theo `status.expireAt`, `status.today`, `status.tomorrow`. */
internal fun expireText(hours: Int): String {
    val at = LocalDateTime.now().plusHours(hours.toLong())
    val day = when (ChronoUnit.DAYS.between(LocalDate.now(), at.toLocalDate()).toInt()) {
        0 -> "hôm nay"
        1 -> "ngày mai"
        else -> "%02d/%02d".format(at.dayOfMonth, at.monthValue)
    }
    return "Tự huỷ lúc %02d:%02d %s".format(at.hour, at.minute, day)
}

internal fun mmss(sec: Float): String {
    val t = sec.toInt().coerceAtLeast(0)
    return "%d:%02d".format(t / 60, t % 60)
}
