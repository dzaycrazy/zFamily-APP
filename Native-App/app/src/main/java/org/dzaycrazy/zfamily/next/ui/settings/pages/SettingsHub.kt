package org.dzaycrazy.zfamily.next.ui.settings.pages

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.dzaycrazy.zfamily.next.ui.kit.ZfNavRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfSection
import org.dzaycrazy.zfamily.next.ui.kit.ZfTopBar

/** Một mục ở trang chủ Cài đặt. [key] là tên trang con; "app" là màn cài đặt riêng của app (nền, video). */
data class SettingsEntry(val key: String, val title: String, val value: String = "")

/** Nhóm mục theo thứ tự trên web (`account-markup-settings.html`), bỏ phần chỉ có ở trình duyệt. */
val SETTINGS_GROUPS: List<Pair<String, List<SettingsEntry>>> = listOf(
    "Giao diện" to listOf(
        SettingsEntry("appearance", "Giao diện", "Tối"),
        SettingsEntry("font", "Kiểu chữ", "Mặc định"),
        SettingsEntry("textsize", "Cỡ chữ", "100%"),
        SettingsEntry("language", "Ngôn ngữ", "Tiếng Việt"),
    ),
    "Tài khoản" to listOf(
        SettingsEntry("account", "Tài khoản"),
        SettingsEntry("security", "Bảo mật"),
        SettingsEntry("devices", "Phiên và thiết bị"),
    ),
    "Trò chuyện" to listOf(
        SettingsEntry("messages", "Tin nhắn"),
        SettingsEntry("calls", "Cuộc gọi"),
        SettingsEntry("notify", "Thông báo"),
        SettingsEntry("app", "Ứng dụng"),
    ),
    "Riêng tư" to listOf(
        SettingsEntry("privacy", "Quyền riêng tư"),
        SettingsEntry("nsfw", "Tùy chọn NSFW"),
        SettingsEntry("blocked", "Danh sách chặn"),
    ),
    "Dữ liệu" to listOf(
        SettingsEntry("data", "Dữ liệu trên máy"),
        SettingsEntry("backup", "Sao lưu tin nhắn văn bản"),
        SettingsEntry("code", "Code zTeam"),
    ),
    "Khác" to listOf(
        SettingsEntry("about", "Thông tin về zFamily"),
        SettingsEntry("support", "Liên hệ hỗ trợ"),
    ),
)

/** Trang chủ Cài đặt: danh sách nhóm, bấm một mục để mở trang con. */
@Composable
fun SettingsHubScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ZfTopBar("Cài đặt", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            for ((group, entries) in SETTINGS_GROUPS) {
                ZfSection(group)
                for (e in entries) ZfNavRow(e.title, e.value) { onOpen(e.key) }
            }
        }
    }
}
