package org.dzaycrazy.zfamily.next.ui.story

import org.dzaycrazy.zfamily.next.ui.kit.ZfSendButton
import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.ui.kit.ZfChips
import org.dzaycrazy.zfamily.next.ui.kit.ZfDivider
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfMediaBox
import org.dzaycrazy.zfamily.next.ui.kit.ZfNotice
import org.dzaycrazy.zfamily.next.ui.sample.SampleStory
import org.dzaycrazy.zfamily.next.ui.widget.StoryProgress

private const val IMAGE_MS = 5000f
private const val VIDEO_MS = 8000f
private val REACTIONS = listOf("Tim", "Cười", "Ngạc nhiên", "Buồn", "Giận", "Thích")

/**
 * Trình xem story toàn màn hình (UI tĩnh, dữ liệu mẫu). Theo `story-markup.html`: thanh tiến trình, đầu (avatar, tên, thời gian, Thêm, Đóng),
 * chạm trái = story trước, chạm phải = tiếp, giữ ngón tay = tạm dừng. Story của mình: Hoạt động + Thêm tin; của người khác: ô gửi tin nhắn + cảm xúc.
 * Media là ô màu có nhãn Ảnh/Video, chưa tải gì từ server. Xoá/báo cáo/tắt tin chỉ hiện thông báo, không đổi dữ liệu.
 */
@Composable
fun StoryViewerScreen(
    groups: List<SampleStory>,
    start: Int,
    onClose: () -> Unit,
    onViewers: () -> Unit,
    onAddMore: () -> Unit,
    onAudience: () -> Unit,
) {
    var group by rememberSaveable { mutableStateOf(start.coerceIn(0, groups.lastIndex.coerceAtLeast(0))) }
    var index by rememberSaveable { mutableStateOf(0) }
    var restart by remember { mutableStateOf(0) }
    var held by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var progress by remember(group, index, restart) { mutableFloatStateOf(0f) }

    val g = groups[group]
    val item = g.items[index.coerceIn(0, g.items.lastIndex)]
    val isVideo = item.kind == "Video"
    val paused = held || typing || sheet || confirmDelete

    fun next() {
        if (index < g.items.lastIndex) index++
        else if (group < groups.lastIndex) { group++; index = 0 }
        else onClose()
    }
    fun prev() {
        if (index > 0) index--
        else if (group > 0) { group--; index = 0 }
        else restart++
    }

    LaunchedEffect(group, index, restart, paused) {
        if (paused) return@LaunchedEffect
        val total = if (isVideo) VIDEO_MS else IMAGE_MS
        var last = withFrameNanos { it }
        while (progress < 1f) {
            val now = withFrameNanos { it }
            progress = (progress + (now - last) / (total * 1_000_000f)).coerceAtMost(1f)
            last = now
        }
        next()
    }
    LaunchedEffect(notice) {
        if (notice.isNotEmpty()) { delay(2000); notice = "" }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier.fillMaxSize().pointerInput(group, index) {
                detectTapGestures(
                    onPress = { held = true; tryAwaitRelease(); held = false },
                    onTap = { p -> if (p.x < size.width * 0.3f) prev() else next() },
                )
            },
        ) { ZfMediaBox(item.kind, Modifier.fillMaxSize()) }

        Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
            StoryProgress(g.items.size, index, progress, Modifier.padding(horizontal = 8.dp))
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ZfLetter(if (g.mine) "Bạn" else g.name, 36.dp, Modifier.padding(end = 10.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (g.mine) "Bạn" else g.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.time, color = Color(0xFFC8C8CC), style = MaterialTheme.typography.bodySmall)
                }
                if (isVideo) TextButton({ muted = !muted }) { Text(if (muted) "Bật tiếng" else "Tắt tiếng", color = Color.White) }
                TextButton({ sheet = true }) { Text("Thêm", color = Color.White) }
                TextButton(onClose) { Text("Đóng", color = Color.White) }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()) {
            if (item.caption.isNotEmpty()) {
                Text(item.caption, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Color.White, style = MaterialTheme.typography.bodyLarge)
            }
            if (g.mine) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                    TextButton(onViewers, Modifier.weight(1f)) { Text("Hoạt động", color = Color.White) }
                    TextButton(onAddMore, Modifier.weight(1f)) { Text("Thêm tin", color = Color.White) }
                }
            } else {
                ReplyBar(
                    key = "$group-$index",
                    onFocus = { typing = it },
                    onSent = { notice = "Đã gửi tin nhắn" },
                )
            }
            if (notice.isNotEmpty()) ZfNotice(notice, Modifier.align(Alignment.CenterHorizontally))
        }
    }

    if (sheet) {
        StoryMoreSheet(
            mine = g.mine, name = g.name, onDismiss = { sheet = false },
            onAudience = { sheet = false; onAudience() },
            onSave = { sheet = false; notice = "Đã lưu vào máy" },
            onDelete = { sheet = false; confirmDelete = true },
            onReport = { sheet = false; notice = "Đã gửi báo cáo, cảm ơn bạn" },
            onMute = { sheet = false; notice = "Đã tắt tin của ${g.name}"; next() },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text("Xoá story này? Không thể hoàn tác.") },
            confirmButton = { TextButton({ confirmDelete = false; next() }) { Text("Xóa", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Huỷ") } },
        )
    }
}

/** Ô "Gửi tin nhắn" + hàng cảm xúc của story người khác. [key] đổi theo story để ô nhập và cảm xúc đã chọn được đặt lại. */
@Composable
private fun ReplyBar(key: String, onFocus: (Boolean) -> Unit, onSent: () -> Unit) {
    var text by remember(key) { mutableStateOf("") }
    var picked by remember(key) { mutableStateOf(-1) }
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                modifier = Modifier.weight(1f).onFocusChanged { onFocus(it.isFocused) },
                placeholder = { Text("Gửi tin nhắn") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { text = ""; onSent() } }), colors = zfFieldColors(),
            )
            if (text.isNotBlank()) ZfSendButton({ text = ""; onSent() })
        }
        ZfChips(REACTIONS, picked, onSelect = { picked = it; onSent() })
    }
}

/** Menu "Thêm" của story. Của mình: Lưu / Ai được xem / Xóa. Của người khác: Có gì đó không ổn / Tắt tin của X. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryMoreSheet(
    mine: Boolean,
    name: String,
    onDismiss: () -> Unit,
    onAudience: () -> Unit = {},
    onSave: () -> Unit = {},
    onDelete: () -> Unit = {},
    onReport: () -> Unit = {},
    onMute: () -> Unit = {},
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            if (mine) {
                SheetRow("Lưu", onSave)
                ZfDivider()
                SheetRow("Ai được xem", onAudience)
                ZfDivider()
                SheetRow("Xóa", onDelete, danger = true)
            } else {
                SheetRow("Có gì đó không ổn", onReport)
                ZfDivider()
                SheetRow("Tắt tin của $name", onMute)
            }
        }
    }
}

@Composable
private fun SheetRow(label: String, onClick: () -> Unit, danger: Boolean = false) {
    Text(
        label,
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}
