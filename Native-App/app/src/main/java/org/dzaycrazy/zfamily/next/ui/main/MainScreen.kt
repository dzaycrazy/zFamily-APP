package org.dzaycrazy.zfamily.next.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.domain.model.UnreadText
import org.dzaycrazy.zfamily.next.ui.home.HomeScreen
import org.dzaycrazy.zfamily.next.ui.list.ListScreen
import org.dzaycrazy.zfamily.next.ui.list.ListViewModel
import org.dzaycrazy.zfamily.next.ui.search.SearchScreen
import org.dzaycrazy.zfamily.next.ui.settings.ProfileScreen

private val TABS = listOf("Trang chủ", "Tin nhắn", "Tìm kiếm", "Hồ sơ")
private const val TAB_HOME = 0
private const val TAB_CHATS = 1
private const val TAB_SEARCH = 2

/**
 * Khung chính của app: nội dung một tab và thanh tab ở đáy, theo thứ tự tab của web (Trang chủ, Tin nhắn, Tìm kiếm, Hồ sơ).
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
        bottomBar = { BottomTabs(tab, unread) { tab = it } },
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
                else -> ProfileScreen(
                    onEdit = onEditProfile, onSettings = onSettings, onDevices = onDevices, onLogout = onLogout,
                    onScanQr = onScanQr, onBirthday = onBirthday, onCrop = onCrop, onZoom = onZoom,
                )
            }
        }
    }
}

@Composable
private fun BottomTabs(selected: Int, unread: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth()) {
            TABS.forEachIndexed { i, label ->
                val on = i == selected
                Column(
                    Modifier.weight(1f).selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().height(2.dp).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface))
                    Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (i == TAB_CHATS && unread > 0) {
                            Text(UnreadText.of(unread), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
