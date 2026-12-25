package org.dzaycrazy.zfamily.next.ui.feed

import org.dzaycrazy.zfamily.next.ui.kit.ZfSendButton
import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfChips
import org.dzaycrazy.zfamily.next.ui.kit.ZfDivider
import org.dzaycrazy.zfamily.next.ui.kit.ZfEmpty
import org.dzaycrazy.zfamily.next.ui.kit.ZfHint
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.sample.Sample
import org.dzaycrazy.zfamily.next.ui.sample.SampleComment

/*
 * Các tờ phụ của bài viết trong Feed (UI tĩnh, dữ liệu mẫu): chọn cảm xúc, danh sách cảm xúc, bình luận, chia sẻ, menu "Thêm".
 * Nguồn: `Feed/public/feed.js` (fdOpenReactions, fdOpenComments, fdOpenShare, fdOpenMenu). Chưa gọi server.
 */

/** Thanh chọn cảm xúc nổi lên khi giữ nút Thích. Web cho trượt ngón tay để chọn; ở đây bấm để chọn. */
@Composable
internal fun ReactionPopup(onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val up = with(LocalDensity.current) { 132.dp.roundToPx() }
    Popup(alignment = Alignment.TopStart, offset = IntOffset(0, -up), onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Surface(
            shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant,
            shadowElevation = 6.dp,
        ) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (k in 0..3) ReactionChip(k, onPick) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (k in 4..6) ReactionChip(k, onPick) }
            }
        }
    }
}

@Composable
private fun ReactionChip(kind: Int, onPick: (Int) -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface).clickable { onPick(kind) }
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) { Text(Sample.reactionNames[kind], style = MaterialTheme.typography.labelLarge, maxLines = 1) }
}

/** Danh sách người đã thả cảm xúc, có tab Tất cả và từng loại. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReactionsSheet(onDismiss: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val all = Sample.reactors
    val kinds = all.map { it.kind }.distinct().sorted()
    val labels = listOf("Tất cả ${all.size}") + kinds.map { k -> "${Sample.reactionNames[k]} ${all.count { it.kind == k }}" }
    val shown = if (tab == 0) all else all.filter { it.kind == kinds[tab - 1] }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text("Cảm xúc", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            if (all.isEmpty()) ZfEmpty("Chưa có ai thả cảm xúc") else {
                ZfChips(labels, tab, { tab = it })
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    shown.forEach { r ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ZfLetter(r.name, 40.dp, Modifier.padding(end = 12.dp))
                            Text(r.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text(Sample.reactionNames[r.kind], style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private val SORTS = listOf("Phù hợp nhất", "Mới nhất", "Cũ nhất")
private const val MAX_COMMENT = 1500

/** Bình luận của một bài: sắp xếp, trả lời, xoá bình luận của mình. Bình luận mới chỉ thêm vào danh sách tại chỗ. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommentsSheet(postAuthor: String, onDismiss: () -> Unit) {
    val list = remember { mutableStateListOf<SampleComment>().apply { addAll(Sample.comments) } }
    var sort by remember { mutableIntStateOf(0) }
    var replyTo by remember { mutableStateOf<SampleComment?>(null) }
    var input by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<SampleComment?>(null) }
    val ordered = when (sort) {
        0 -> list.sortedByDescending { it.likes }
        2 -> list.reversed()
        else -> list.toList()
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty()) return
        val mine = SampleComment(Sample.me.name, "Vừa xong", text)
        val parent = replyTo
        if (parent == null) list.add(0, mine) else {
            val at = list.indexOf(parent)
            if (at >= 0) list[at] = parent.copy(replies = parent.replies + mine)
        }
        input = ""
        replyTo = null
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).navigationBarsPadding().imePadding()) {
            Text("Bài viết của $postAuthor", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            ZfChips(SORTS, sort, { sort = it })
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (ordered.isEmpty()) ZfEmpty("Chưa có bình luận nào. Hãy là người đầu tiên!")
                ordered.forEach { c -> CommentRow(c, onReply = { replyTo = c }, onDelete = { deleting = c }) }
            }
            ZfDivider()
            replyTo?.let {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Đang trả lời ${it.author}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ replyTo = null }) { Text("Huỷ") }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input, onValueChange = { if (it.length <= MAX_COMMENT) input = it },
                    modifier = Modifier.weight(1f), placeholder = { Text("Viết bình luận...") }, maxLines = 4, colors = zfFieldColors(),
                )
                ZfSendButton({ send() }, enabled = input.isNotBlank())
            }
        }
    }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            text = { Text("Xoá bình luận này? Các câu trả lời của nó cũng sẽ bị xoá.") },
            confirmButton = { TextButton({ list.remove(c); deleting = null }) { Text("Xoá", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ deleting = null }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun CommentRow(c: SampleComment, onReply: () -> Unit, onDelete: () -> Unit, indent: Boolean = false) {
    var expanded by remember(c) { mutableStateOf(false) }
    val mine = c.author == Sample.me.name
    Column(Modifier.fillMaxWidth().padding(start = if (indent) 56.dp else 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            ZfLetter(c.author, if (indent) 28.dp else 36.dp, Modifier.padding(end = 10.dp))
            Column(Modifier.weight(1f)) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(c.author, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text(c.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row(Modifier.padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(c.ago, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (c.likes > 0) Text("${c.likes} thích", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onReply) { Text("Trả lời", style = MaterialTheme.typography.labelMedium) }
                    if (mine) TextButton(onDelete) { Text("Xoá", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        if (c.replies.isNotEmpty()) {
            if (expanded) {
                c.replies.forEach { r -> CommentRow(r, onReply = onReply, onDelete = onDelete, indent = true) }
            } else {
                TextButton({ expanded = true }, Modifier.padding(start = 40.dp)) { Text("Xem ${c.replies.size} câu trả lời", style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

/** Chia sẻ bài: lên bảng feed (kèm lời nhắn), gửi cho bạn bè bằng tin nhắn, sao chép liên kết. Mọi nút chỉ đổi trạng thái tại chỗ. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareSheet(postAuthor: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var note by remember { mutableStateOf("") }
    val sent = remember { mutableStateListOf<String>() }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.heightIn(max = 640.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
            Text("Chia sẻ", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            Text("Bảng feed", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = note, onValueChange = { if (it.length <= 5000) note = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), placeholder = { Text("Bạn nói gì đi...") }, minLines = 2, colors = zfFieldColors(),
            )
            Text("Bài viết của $postAuthor", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ZfButton("Chia sẻ ngay", { onDone("Đã chia sẻ lên bảng feed") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp))
            ZfDivider()
            Text("Gửi bằng tin nhắn", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Sample.people.forEach { p ->
                val done = p.user in sent
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ZfLetter(p.name, 40.dp, Modifier.padding(end = 12.dp))
                    Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    TextButton({ if (!done) sent.add(p.user) }, enabled = !done) { Text(if (done) "Đã gửi" else "Gửi") }
                }
            }
            ZfDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ZfButton("Sao chép", { onDone("Đã sao chép") }, filled = false, modifier = Modifier.weight(1f))
                ZfButton("Khác", { onDone("Chia sẻ qua ứng dụng khác") }, filled = false, modifier = Modifier.weight(1f))
            }
            ZfHint("Một số bài viết có thể không hiển thị ở đây do phần cài đặt quyền riêng tư.")
        }
    }
}

internal enum class PostAction { Save, Copy, Edit, Hide, Report, Delete }

/** Menu "Thêm" của bài viết. Của mình: Lưu, Sao chép, Chỉnh sửa, Xoá. Của người khác: Lưu, Sao chép, Không quan tâm, Báo cáo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostMenuSheet(mine: Boolean, saved: Boolean, hasText: Boolean, onDismiss: () -> Unit, onAction: (PostAction) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            MenuRow(if (saved) "Bỏ lưu bài viết" else "Lưu bài viết") { onAction(PostAction.Save) }
            if (hasText) MenuRow("Sao chép nội dung") { onAction(PostAction.Copy) }
            if (mine) {
                MenuRow("Chỉnh sửa bài viết") { onAction(PostAction.Edit) }
                ZfDivider()
                MenuRow("Xoá bài viết", danger = true) { onAction(PostAction.Delete) }
            } else {
                MenuRow("Không quan tâm", sub = "Ẩn bài viết này khỏi bảng tin của bạn") { onAction(PostAction.Hide) }
                ZfDivider()
                MenuRow("Báo cáo bài viết", danger = true) { onAction(PostAction.Report) }
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, sub: String = "", danger: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
