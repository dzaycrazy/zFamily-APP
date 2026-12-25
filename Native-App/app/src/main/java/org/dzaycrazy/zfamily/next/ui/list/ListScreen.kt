package org.dzaycrazy.zfamily.next.ui.list

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.domain.model.ChatText
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.Presence
import org.dzaycrazy.zfamily.next.domain.model.UnreadText
import org.dzaycrazy.zfamily.next.ui.icons.ZfIcons
import org.dzaycrazy.zfamily.next.ui.kit.ZfBadge
import org.dzaycrazy.zfamily.next.ui.kit.ZfIconButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfSheetRow
import org.dzaycrazy.zfamily.next.ui.kit.zfFadeClickable
import org.dzaycrazy.zfamily.next.ui.media.Avatar
import org.dzaycrazy.zfamily.next.ui.media.AvatarUrl
import org.dzaycrazy.zfamily.next.ui.skeleton.ListSkeleton
import org.dzaycrazy.zfamily.next.ui.theme.ZfTheme

// Tên người gửi của hai đoạn đặc biệt, dùng để lấy avatar (server: AI_SENDER, OFFICIAL_SENDER)
private const val AI_USER = "AI"
private const val OFFICIAL_USER = "zFamily"
private val AvatarShape = RoundedCornerShape(10.dp)
private val GroupFill = Color(0xFF333333)

/**
 * v1.0.0.92: tab Tin nhắn theo ảnh v1.0.0.44: tên app ở giữa, tìm và "+" bên phải; mỗi dòng có avatar ô vuông bo góc, huy hiệu đỏ
 * chưa đọc, chấm trạng thái ở đoạn riêng, tên, tin cuối và giờ. Không kẻ đường giữa các dòng.
 */
@Composable
fun ListScreen(onOpen: (String) -> Unit, onFindPeople: () -> Unit, onNewGroup: () -> Unit, vm: ListViewModel = hiltViewModel()) {
    val convs by vm.convs.collectAsStateWithLifecycle()
    val connected by vm.connected.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val presence by vm.presence.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(convs, query) { ConvSearch.filter(convs, query) }
    fun closeSearch() {
        searching = false
        query = ""
    }
    BackHandler(searching) { closeSearch() }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        if (searching) SearchBar(query, { query = it }, ::closeSearch)
        else Header(connected, { searching = true }, onFindPeople, onNewGroup)
        if (loading && convs.isEmpty()) ListSkeleton(rows = 9, modifier = Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { c -> ConvRow(c, me, presence) { onOpen(c.id) } }
        }
    }
}

@Composable
private fun Header(connected: Boolean, onSearch: () -> Unit, onFindPeople: () -> Unit, onNewGroup: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().height(56.dp)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("zFamily", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (!connected) Text("Đang kết nối lại", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.align(Alignment.CenterEnd).padding(end = 7.dp)) {
            ZfIconButton(ZfIcons.SearchLine, "Tìm đoạn chat", onSearch, box = 44.dp)
            Box {
                ZfIconButton(ZfIcons.Plus, "Thêm", { menu = true }, box = 44.dp)
                DropdownMenu(menu, { menu = false }) {
                    ZfSheetRow("Nhắn riêng cho bạn bè") { menu = false; onFindPeople() }
                    ZfSheetRow("Tạo nhóm mới") { menu = false; onNewGroup() }
                }
            }
        }
    }
}

@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 14.dp, end = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            query,
            onQuery,
            Modifier.weight(1f).focusRequester(focus),
            textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
            singleLine = true,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { field ->
                Box(Modifier.clip(AvatarShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 9.dp)) {
                    if (query.isEmpty()) Text("Tìm kiếm", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    field()
                }
            },
        )
        ZfIconButton(ZfIcons.Close, "Đóng tìm kiếm", onClose, box = 44.dp)
    }
}

@Composable
private fun ConvRow(c: Conv, me: String, presence: Map<String, Presence>, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(68.dp).zfFadeClickable(onClick = onClick).padding(start = 14.dp, end = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConvAvatar(c, me, presence)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.name, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Đoạn chưa có tin thì không hiện giờ (giờ lúc đó là lúc tạo đoạn)
                if (c.lastFrom.isNotEmpty()) {
                    Text(
                        ConvTime.of(c.lastActivity, System.currentTimeMillis()), Modifier.padding(start = 8.dp),
                        fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                ChatText.preview(c, me), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ConvAvatar(c: Conv, me: String, presence: Map<String, Presence>) {
    val others = c.members.filter { it != me }
    Box(Modifier.size(46.dp)) {
        when {
            c.kind == "group" && c.avatarUrl.isNotEmpty() -> AvatarUrl(c.avatarUrl, c.name, 46.dp, shape = AvatarShape, strong = true)
            c.kind == "group" && others.size >= 2 -> GroupAvatar(others[0], others[1])
            c.kind == "ai" -> Avatar(AI_USER, c.name, 46.dp, shape = AvatarShape, strong = true)
            c.kind == "official" -> Avatar(OFFICIAL_USER, c.name, 46.dp, shape = AvatarShape, strong = true)
            else -> Avatar(others.firstOrNull(), c.name, 46.dp, shape = AvatarShape, strong = true)
        }
        val peer = if (c.kind == "dm") others.firstOrNull() else null
        if (peer != null) StatusDot(presence[peer]?.status, Modifier.align(Alignment.BottomEnd).offset(x = 7.dp, y = 7.dp))
        if (c.unread > 0) ZfBadge(UnreadText.of(c.unread), Modifier.align(Alignment.TopEnd).offset(x = 9.dp, y = (-9).dp))
    }
}

/** Nhóm chưa có ảnh riêng: xếp chéo hai thành viên, ô trước có viền cùng màu nền (như web). */
@Composable
private fun GroupAvatar(first: String, second: String) {
    val ring = MaterialTheme.colorScheme.surface
    val shape = RoundedCornerShape(11.dp)
    // Theme tối để chữ cái màu sáng trên ô tối
    ZfTheme(dark = true) {
        Box(Modifier.size(46.dp)) {
            Avatar(first, first, 31.dp, Modifier.align(Alignment.TopStart), shape, GroupFill, strong = true)
            Box(Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp).clip(RoundedCornerShape(13.dp)).background(ring).padding(2.dp)) {
                Avatar(second, second, 31.dp, shape = shape, fill = GroupFill, strong = true)
            }
        }
    }
}

@Composable
private fun StatusDot(status: String?, modifier: Modifier) {
    val (icon, label) = when (status) {
        "online" -> ZfIcons.StatusOnline to "Trực tuyến"
        "busy" -> ZfIcons.StatusBusy to "Bận"
        "dnd" -> ZfIcons.StatusDnd to "Không làm phiền"
        else -> ZfIcons.StatusOffline to "Ngoại tuyến"
    }
    Box(modifier.size(19.dp).clip(CircleShape).background(Color.Black), Alignment.Center) {
        Image(icon, label, Modifier.size(14.dp))
    }
}
