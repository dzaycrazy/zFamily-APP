package org.dzaycrazy.zfamily.next.ui.feed

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.ui.icons.ZfIcons
import org.dzaycrazy.zfamily.next.ui.kit.ZfEmpty
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfMediaBox
import org.dzaycrazy.zfamily.next.ui.kit.ZfSegmented
import org.dzaycrazy.zfamily.next.ui.sample.Sample
import org.dzaycrazy.zfamily.next.ui.sample.SamplePost
import org.dzaycrazy.zfamily.next.ui.sample.SampleStory

/** Bộ lọc Feed, cùng thứ tự với web (`feed-markup.html`). */
val FEED_SCOPES = listOf("Tất cả", "Bạn bè", "Của tôi", "Đã lưu")

/**
 * Bảng tin dạng các mục của LazyColumn: tiêu đề, ô viết bài, dải story, bộ lọc, bài chia theo ngày.
 * Dùng chung cho tab Trang chủ (web đặt Feed trong Trang chủ).
 */
fun LazyListScope.feedSection(
    posts: List<SamplePost>,
    scope: Int,
    onScope: (Int) -> Unit,
    onCompose: (photo: Boolean) -> Unit = {},
    onStory: (SampleStory) -> Unit = {},
    onEdit: (SamplePost) -> Unit = {},
) {
    item(key = "fd-compose") { ComposeBar(onCompose) }
    item(key = "fd-stories") { StoryStrip(Sample.stories, onStory) }
    item(key = "fd-chips") { ZfSegmented(FEED_SCOPES, scope, onScope) }

    val shown = posts.filter {
        when (scope) {
            1 -> it.audience == "Bạn bè"
            2 -> it.author == Sample.me.name
            3 -> it.saved
            else -> true
        }
    }
    if (shown.isEmpty()) {
        item(key = "fd-empty") { ZfEmpty(if (scope == 3) "Chưa lưu bài nào" else "Chưa có bài viết") }
        return
    }
    var lastDay = ""
    for ((i, p) in shown.withIndex()) {
        if (p.day != lastDay) {
            lastDay = p.day
            item(key = "fd-day-$i") {
                Text(p.day, Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item(key = "fd-post-$i") { PostCard(p, onEdit = { onEdit(p) }) }
    }
    item(key = "fd-more") { ZfEmpty("Đã hết bài") }
}

/** Ô "Viết gì đó cho mọi người…" dạng viên thuốc đen, nút "Ảnh" trắng bên phải (ảnh tham chiếu v51.140). */
@Composable
fun ComposeBar(onCompose: (photo: Boolean) -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.primary,
    ) {
        Row(Modifier.padding(start = 20.dp, top = 6.dp, end = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Viết gì đó cho mọi người…", Modifier.weight(1f).clickable { onCompose(false) }.padding(vertical = 14.dp),
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f), maxLines = 1,
            )
            Surface(onClick = { onCompose(true) }, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.onPrimary) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ZfIcons.Image, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Ảnh", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Dải story: thẻ dọc nhỏ. Chưa xem có viền sáng, đã xem viền mờ; thẻ đầu là "Tin của bạn". */
@Composable
fun StoryStrip(stories: List<SampleStory>, onOpen: (SampleStory) -> Unit) {
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Box(Modifier.width(8.dp)) }
        items(stories) { s ->
            val edge = MaterialTheme.colorScheme.primary
            Box(
                Modifier.width(92.dp).height(140.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(BorderStroke(if (s.seen || s.mine) 1.dp else 2.dp, if (s.seen || s.mine) Color.Transparent else edge), RoundedCornerShape(10.dp))
                    .clickable { onOpen(s) },
            ) {
                Column(Modifier.padding(8.dp).fillMaxWidth().height(124.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    ZfLetter(s.name, 32.dp)
                    Text(
                        if (s.mine && s.items.isEmpty()) "Tạo tin" else s.name, maxLines = 2,
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        item { Box(Modifier.width(8.dp)) }
    }
}

/**
 * Thẻ bài viết. Thích (giữ để chọn cảm xúc), Lưu, ẩn, xoá đổi tại chỗ; Bình luận, Chia sẻ, danh sách cảm xúc và menu "Thêm"
 * mở các tờ ở `FeedSheets.kt`. Tất cả chỉ là trạng thái cục bộ, chưa gửi server.
 */
@Composable
fun PostCard(p: SamplePost, modifier: Modifier = Modifier, onEdit: () -> Unit = {}) {
    var reaction by remember(p) { mutableIntStateOf(if (p.liked) 0 else -1) }
    var saved by remember(p) { mutableStateOf(p.saved) }
    var gone by remember(p) { mutableStateOf("") }
    var undoable by remember(p) { mutableStateOf(false) }
    var note by remember(p) { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var comments by remember { mutableStateOf(false) }
    var reactions by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<PostAction?>(null) }
    val clipboard = LocalClipboardManager.current
    val liked = reaction >= 0
    val likes = p.reactions + (if (liked && !p.liked) 1 else 0) - (if (!liked && p.liked) 1 else 0)
    val mine = p.author == Sample.me.name
    LaunchedEffect(note) { if (note.isNotEmpty()) { delay(2200); note = "" } }

    if (gone.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(gone, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (undoable) TextButton({ gone = "" }) { Text("Hoàn tác") }
        }
        return
    }

    Surface(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
    ) {
        Column {
            Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                ZfLetter(p.author, 40.dp, Modifier.padding(end = 10.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.author, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("${p.time} · ${p.audience}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton({ menu = true }) { Text("Thêm") }
            }
            if (p.text.isNotEmpty()) Text(p.text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge)
            if (p.media.isNotEmpty()) ZfMediaBox(p.media, Modifier.fillMaxWidth().height(220.dp))
            if (likes + p.comments + p.shares > 0) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (likes > 0) Counter("$likes cảm xúc", Modifier.clickable { reactions = true })
                    if (p.comments > 0) Counter("${p.comments} bình luận", Modifier.clickable { comments = true })
                    if (p.shares > 0) Counter("${p.shares} chia sẻ")
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Box(Modifier.weight(1f)) {
                    ActionText(
                        if (liked) Sample.reactionNames[reaction] else "Thích", liked, Modifier.fillMaxWidth().pointerInput(liked) {
                            detectTapGestures(onTap = { reaction = if (liked) -1 else 0 }, onLongPress = { picker = true })
                        },
                    )
                    if (picker) ReactionPopup(onPick = { reaction = it; picker = false }, onDismiss = { picker = false })
                }
                ActionText("Bình luận", false, Modifier.weight(1f).clickable { comments = true })
                ActionText("Chia sẻ", false, Modifier.weight(1f).clickable { share = true })
                ActionText(if (saved) "Đã lưu" else "Lưu", saved, Modifier.weight(1f).clickable { saved = !saved })
            }
            if (note.isNotEmpty()) Text(note, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (menu) {
        PostMenuSheet(mine, saved, p.text.isNotEmpty(), onDismiss = { menu = false }) { a ->
            menu = false
            when (a) {
                PostAction.Save -> { saved = !saved; note = if (saved) "Đã lưu bài viết" else "Đã bỏ lưu" }
                PostAction.Copy -> { clipboard.setText(AnnotatedString(p.text)); note = "Đã sao chép" }
                PostAction.Edit -> onEdit()
                PostAction.Hide -> { gone = "Đã ẩn bài viết"; undoable = true }
                PostAction.Report, PostAction.Delete -> confirm = a
            }
        }
    }
    if (comments) CommentsSheet(p.author, onDismiss = { comments = false })
    if (reactions) ReactionsSheet(onDismiss = { reactions = false })
    if (share) ShareSheet(p.author, onDismiss = { share = false }, onDone = { share = false; note = it })
    confirm?.let { a ->
        val del = a == PostAction.Delete
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(if (del) "Xoá bài viết này? Cảm xúc và bình luận của nó cũng sẽ bị xoá." else "Báo cáo bài viết này cho quản trị viên?") },
            confirmButton = {
                TextButton({
                    confirm = null
                    if (del) { gone = "Đã xoá bài viết"; undoable = false } else note = "Đã gửi báo cáo, cảm ơn bạn"
                }) { Text(if (del) "Xoá" else "Báo cáo", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ confirm = null }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun Counter(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Nút chữ của hàng thao tác; bên gọi gắn thao tác bấm/giữ qua [modifier]. */
@Composable
private fun ActionText(label: String, on: Boolean, modifier: Modifier) {
    Box(modifier.padding(vertical = 12.dp), Alignment.Center) {
        Text(
            label, maxLines = 1, style = MaterialTheme.typography.labelLarge,
            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
