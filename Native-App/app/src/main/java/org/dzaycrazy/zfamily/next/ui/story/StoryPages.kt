package org.dzaycrazy.zfamily.next.ui.story

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfChoiceRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfDivider
import org.dzaycrazy.zfamily.next.ui.kit.ZfEmpty
import org.dzaycrazy.zfamily.next.ui.kit.ZfHint
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfMediaBox
import org.dzaycrazy.zfamily.next.ui.kit.ZfNavRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfNotice
import org.dzaycrazy.zfamily.next.ui.kit.ZfSwitchRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfTopBar
import org.dzaycrazy.zfamily.next.ui.sample.Sample

/** "Số người xem (N)" của story mình (`storyViewersPage`): hình thu nhỏ, nút Thêm tin, danh sách người xem; cảm xúc hiện dưới tên. */
@Composable
fun StoryViewersScreen(onBack: () -> Unit, onAddMore: () -> Unit) {
    val viewers = Sample.viewers
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        ZfTopBar("Số người xem (${viewers.size})", onBack = onBack)
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ZfMediaBox("Ảnh", Modifier.width(72.dp).height(128.dp).clip(RoundedCornerShape(10.dp)))
            Box(Modifier.weight(1f).padding(start = 16.dp), Alignment.CenterEnd) { ZfButton("Thêm tin", onAddMore, filled = false) }
        }
        ZfDivider()
        if (viewers.isEmpty()) {
            ZfEmpty("Chưa có ai xem")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(viewers, key = { it.name }) { v ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ZfLetter(v.name, 44.dp, Modifier.padding(end = 12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(v.name, style = MaterialTheme.typography.titleMedium)
                            if (v.reaction.isNotEmpty()) Text(v.reaction, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(v.time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private val WHO = listOf(
    Triple("Công khai", "Mọi người dùng đã đăng nhập", 0),
    Triple("Chỉ bạn bè", "Bạn bè của bạn", 1),
    Triple("Tùy chỉnh", "Chọn người có thể xem tin của bạn", 2),
)

/**
 * Cài đặt tin (`storySettingsPage`): Ai có thể xem tin của bạn (3 hàng chọn, Tùy chỉnh bung danh sách bạn bè), ghi chú 24 giờ,
 * Tin bạn đã tắt, công tắc dấu chấm tin mới. "Lưu" chỉ bật khi có thay đổi hợp lệ; chưa ghi gì lên server.
 */
@Composable
fun StorySettingsScreen(onBack: () -> Unit, onMuted: () -> Unit) {
    var mode by rememberSaveable { mutableStateOf(1) }
    var dot by rememberSaveable { mutableStateOf(true) }
    var savedMode by rememberSaveable { mutableStateOf(1) }
    var savedDot by rememberSaveable { mutableStateOf(true) }
    val picked = remember { mutableStateListOf<String>() }
    var savedPicked by remember { mutableStateOf(emptySet<String>()) }
    var notice by remember { mutableStateOf("") }

    val changed = mode != savedMode || dot != savedDot || (mode == 2 && picked.toSet() != savedPicked)
    val valid = mode != 2 || picked.isNotEmpty()
    LaunchedEffect(notice) { if (notice.isNotEmpty()) { delay(2000); notice = "" } }

    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            ZfTopBar(
                "Cài đặt tin", onBack = onBack, action = "Lưu", actionEnabled = changed && valid,
                onAction = { savedMode = mode; savedDot = dot; savedPicked = picked.toSet(); notice = "Đã lưu cài đặt tin" },
            )
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text("Ai có thể xem tin của bạn?", Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
                WHO.forEach { (label, hint, id) -> ZfChoiceRow(label, selected = mode == id, hint = hint, onClick = { mode = id }) }
                if (mode == 2) FriendPicker(picked) { u -> if (u in picked) picked.remove(u) else picked.add(u) }
                ZfHint("Tin của bạn sẽ hiển thị trong 24 giờ.", Modifier.padding(top = 6.dp))
                ZfDivider()
                ZfNavRow("Tin bạn đã tắt", onClick = onMuted)
                ZfDivider()
                ZfSwitchRow("Dấu chấm thông báo tin mới", dot, { dot = it }, hint = "Hiển thị dấu chấm thông báo trên tab Story khi bạn bè chia sẻ tin mới.")
            }
        }
        ZfNotice(notice, Modifier.align(Alignment.BottomCenter))
    }
}

/** "Tin bạn đã tắt" (`storyMutedPage`): người mình đã "Tắt tin của X", nút Bật lại. Bật lại chỉ bỏ khỏi danh sách mẫu tại chỗ. */
@Composable
fun StoryMutedScreen(onBack: () -> Unit) {
    val muted = remember { mutableStateListOf(*Sample.mutedStories.toTypedArray()) }
    var notice by remember { mutableStateOf("") }
    LaunchedEffect(notice) { if (notice.isNotEmpty()) { delay(2000); notice = "" } }
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            ZfTopBar("Tin bạn đã tắt", onBack = onBack)
            if (muted.isEmpty()) {
                ZfEmpty("Bạn chưa tắt tin của ai")
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(muted.toList(), key = { it.user }) { p ->
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ZfLetter(p.name, 44.dp, Modifier.padding(end = 12.dp))
                            Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            TextButton({ muted.remove(p); notice = "Đã bật lại tin của ${p.name}" }) { Text("Bật lại") }
                        }
                    }
                }
            }
        }
        ZfNotice(notice, Modifier.align(Alignment.BottomCenter))
    }
}
