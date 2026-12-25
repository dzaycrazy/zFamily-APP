package org.dzaycrazy.zfamily.next.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.ui.home.HomeScreen
import org.dzaycrazy.zfamily.next.ui.icons.ZfIcons
import org.dzaycrazy.zfamily.next.ui.list.ListScreen
import org.dzaycrazy.zfamily.next.ui.list.ListViewModel
import org.dzaycrazy.zfamily.next.ui.search.SearchScreen
import org.dzaycrazy.zfamily.next.ui.settings.ProfileScreen
import org.dzaycrazy.zfamily.next.ui.settings.pages.SettingsHubScreen
import org.dzaycrazy.zfamily.next.ui.theme.ZfRed

private class TabDef(val label: String, val off: ImageVector, val on: ImageVector)

/** Cùng 5 tab và cùng bộ icon với thanh dưới của web: Trang chủ, Chat, Tìm kiếm, Hồ sơ, Cài đặt (icon đặc khi đang chọn). */
private val TABS = listOf(
    TabDef("Trang chủ", ZfIcons.Home, ZfIcons.HomeFilled),
    TabDef("Tin nhắn", ZfIcons.Chat, ZfIcons.ChatFilled),
    TabDef("Tìm kiếm", ZfIcons.Search, ZfIcons.SearchFilled),
    TabDef("Hồ sơ", ZfIcons.User, ZfIcons.UserFilled),
    TabDef("Cài đặt", ZfIcons.Settings, ZfIcons.SettingsFilled),
)
private const val TAB_HOME = 0
private const val TAB_CHATS = 1
private const val TAB_SEARCH = 2
private const val TAB_PROFILE = 3

/**
 * Khung chính của app: nội dung một tab và thanh tab ở đáy, theo thứ tự tab của web (Trang chủ, Tin nhắn, Tìm kiếm, Hồ sơ, Cài đặt).
 * Từ v51.120 Trang chủ và Tìm kiếm là UI tĩnh chạy dữ liệu mẫu (chưa nối server), nên app vẫn mở vào Tin nhắn.
 * Tab đang chọn lưu qua lần xoay màn hình và khi vào chat rồi quay lại.
 */
@Composable
fun MainScreen(
    onOpenChat: (String) -> Unit,
    onEditProfile: () -> Unit,
    onFindPeople: () -> Unit,
    onNewGroup: () -> Unit,
    onSettings: () -> Unit,
    onSettingsOpen: (String) -> Unit,
    onDevices: () -> Unit,
    onLogout: () -> Unit,
    onNotifications: () -> Unit,
    onFriends: () -> Unit,
    onStoryNew: () -> Unit,
    onStoryOpen: (Int) -> Unit,
    onCompose: (photo: Boolean) -> Unit,
    onEditPost: (Int) -> Unit,
    onScanQr: () -> Unit,
    onBirthday: () -> Unit,
    onCrop: (kind: String) -> Unit,
    onZoom: (kind: String, src: String, name: String) -> Unit,
    list: ListViewModel = hiltViewModel(),
) {
    var tab by rememberSaveable { mutableStateOf(TAB_CHATS) }
    val convs by list.convs.collectAsStateWithLifecycle()
    val unread = convs.sumOf { it.unread }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0), // các màn con tự chừa thanh trạng thái; thanh tab tự chừa thanh điều hướng
        bottomBar = { BottomTabs(tab, unread > 0) { tab = it } },
        containerColor = MaterialTheme.colorScheme.background,
    ) { inner ->
        Box(Modifier.padding(inner).fillMaxSize()) {
            when (tab) {
                TAB_HOME -> HomeScreen(
                    onNotifications = onNotifications, onOpenChats = { tab = TAB_CHATS },
                    onFriends = onFriends, onStoryNew = onStoryNew, onStoryOpen = onStoryOpen,
                    onCompose = onCompose, onEditPost = onEditPost,
                )
                TAB_CHATS -> ListScreen(onOpen = onOpenChat, onFindPeople = onFindPeople, onNewGroup = onNewGroup, vm = list)
                TAB_SEARCH -> SearchScreen()
                TAB_PROFILE -> ProfileScreen(
                    onEdit = onEditProfile, onSettings = onSettings, onDevices = onDevices, onLogout = onLogout,
                    onScanQr = onScanQr, onBirthday = onBirthday, onCrop = onCrop, onZoom = onZoom,
                )
                else -> SettingsHubScreen(onOpen = onSettingsOpen)
            }
        }
    }
}

/** Thanh tab chỉ có icon (như web): icon đặc + màu chữ chính khi chọn, icon nét + màu phụ khi không. Chấm đỏ ở tab Tin nhắn khi còn tin chưa đọc. */
@Composable
private fun BottomTabs(selected: Int, unread: Boolean, onSelect: (Int) -> Unit) {
    // Thanh trắng bo tròn hai góc trên, nổi lên khỏi nền xám như ảnh tham chiếu
    Column(
        Modifier.fillMaxWidth().shadow(8.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(MaterialTheme.colorScheme.surface).navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            TABS.forEachIndexed { i, t ->
                val on = i == selected
                Box(
                    Modifier.weight(1f).height(56.dp).selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) }),
                    Alignment.Center,
                ) {
                    Icon(
                        if (on) t.on else t.off, t.label, Modifier.size(24.dp),
                        tint = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (i == TAB_CHATS && unread) {
                        Box(
                            Modifier.align(Alignment.Center).offset(x = 14.dp, y = (-11).dp).size(10.dp).clip(CircleShape).background(ZfRed)
                                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                        )
                    }
                }
            }
        }
    }
}
