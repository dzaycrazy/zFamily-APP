package org.dzaycrazy.zfamily.next.ui.feed

import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfChoiceRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfDivider
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfNotice
import org.dzaycrazy.zfamily.next.ui.kit.ZfTopBar
import org.dzaycrazy.zfamily.next.ui.sample.Sample

/** Đối tượng xem bài viết, chữ theo web (`feed.aud.*`). */
internal val POST_AUDIENCES = listOf(
    "Công khai" to "Mọi người trong hệ thống đều xem được",
    "Bạn bè" to "Chỉ bạn bè của bạn",
    "Chỉ mình tôi" to "Chỉ bạn xem được",
)

private const val MAX_IMAGES = 10
private const val MAX_TEXT = 5000
private const val ONE_VIDEO = "Mỗi bài chỉ đăng được 1 video (không kèm ảnh khác)"

private data class PickedMedia(val uri: Uri, val video: Boolean)

/**
 * Soạn bài viết mới (UI tĩnh), theo `feed.js` fdOpenCompose: tối đa 5000 ký tự, tối đa 10 ảnh hoặc 1 video (không trộn),
 * đối tượng xem, hỏi lại khi bỏ bài đang soạn. Ảnh/video chọn bằng trình chọn hệ thống và chỉ xem trước; Đăng chưa gửi gì lên server.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposePostScreen(onBack: () -> Unit, openPicker: Boolean = false, editIndex: Int = -1) {
    val ctx = LocalContext.current
    val editing = editIndex in Sample.posts.indices
    var text by rememberSaveable { mutableStateOf(if (editing) Sample.posts[editIndex].text else "") }
    var audience by rememberSaveable { mutableIntStateOf(if (editing) POST_AUDIENCES.indexOfFirst { it.first == Sample.posts[editIndex].audience }.coerceAtLeast(0) else 1) }
    val media = remember { mutableStateListOf<PickedMedia>() }
    var audienceSheet by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var posted by remember { mutableStateOf(false) }
    val dirty = text.isNotBlank() || media.isNotEmpty()
    val changed = if (editing) text != Sample.posts[editIndex].text || audience != POST_AUDIENCES.indexOfFirst { it.first == Sample.posts[editIndex].audience } else dirty

    fun addAll(uris: List<Uri>) {
        for (u in uris) {
            val video = ctx.contentResolver.getType(u)?.startsWith("video/") == true
            if (video && media.isNotEmpty() || !video && media.any { it.video }) { notice = ONE_VIDEO; return }
            if (media.size >= MAX_IMAGES) { notice = "Tối đa $MAX_IMAGES ảnh mỗi bài"; return }
            media.add(PickedMedia(u, video))
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_IMAGES)) { addAll(it) }
    fun choose() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))

    LaunchedEffect(Unit) { if (openPicker) choose() }
    LaunchedEffect(notice) { if (notice.isNotEmpty()) { delay(2200); notice = "" } }
    LaunchedEffect(posted) { if (posted) { delay(900); onBack() } }
    BackHandler(enabled = changed && !posted) { confirmDiscard = true }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            ZfTopBar(
                if (editing) "Chỉnh sửa bài viết" else "Tạo bài viết",
                onBack = { if (changed && !posted) confirmDiscard = true else onBack() },
                action = if (editing) "Lưu" else "Đăng", actionEnabled = changed && dirty && !posted,
                onAction = { posted = true; notice = if (editing) "Đã lưu thay đổi" else "Đã đăng bài viết" },
            )
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ZfLetter(Sample.me.name, 44.dp, Modifier.padding(end = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Sample.me.name, style = MaterialTheme.typography.titleMedium)
                        Text(POST_AUDIENCES[audience].first, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton({ audienceSheet = true }) { Text("Đổi") }
                }
                OutlinedTextField(
                    value = text, onValueChange = { if (it.length <= MAX_TEXT) text = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 160.dp),
                    placeholder = { Text("Viết gì đó cho mọi người…") }, colors = zfFieldColors(),
                )
                if (text.length >= MAX_TEXT - 500) {
                    Text(
                        "${text.length}/$MAX_TEXT", Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (text.length >= MAX_TEXT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (media.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
                        media.forEachIndexed { i, m ->
                            Box(Modifier.padding(end = 8.dp).size(104.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                AsyncImage(model = m.uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                if (m.video) {
                                    Text("Video", Modifier.align(Alignment.BottomStart).padding(6.dp), style = MaterialTheme.typography.labelMedium)
                                }
                                TextButton({ media.removeAt(i) }, Modifier.align(Alignment.TopEnd)) { Text("Bỏ") }
                            }
                        }
                    }
                }
            }
            ZfDivider()
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ZfButton("Ảnh / video", { choose() }, filled = false)
                if (media.isNotEmpty()) {
                    Text(
                        if (media.first().video) "1 video" else "${media.size}/$MAX_IMAGES ảnh",
                        Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        ZfNotice(notice, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 56.dp))
    }

    if (audienceSheet) {
        ModalBottomSheet(onDismissRequest = { audienceSheet = false }, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
                Text("Ai có thể xem bài viết này?", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
                POST_AUDIENCES.forEachIndexed { i, (name, sub) ->
                    ZfChoiceRow(name, selected = i == audience, hint = sub) { audience = i; audienceSheet = false }
                }
            }
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            text = { Text("Bỏ bài viết này? Nội dung bạn đã nhập sẽ mất.") },
            confirmButton = { TextButton({ confirmDiscard = false; onBack() }) { Text("Bỏ", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text("Huỷ") } },
        )
    }
}
