package org.dzaycrazy.zfamily.next.ui.settings.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dzaycrazy.zfamily.next.ui.icons.ZfIcons
import org.dzaycrazy.zfamily.next.ui.sample.Sample
import org.dzaycrazy.zfamily.next.ui.theme.ZfThemeMode

/** Một mục ở trang chủ Cài đặt. [key] là tên trang con ("qr" mở quét QR, "app" là màn riêng của app); [sub] là dòng phụ dưới tên. */
data class SettingsEntry(val key: String, val title: String, val sub: String = "")

/**
 * Nhóm mục theo thứ tự trên web (`account-markup-settings.html`, bỏ phần chỉ có ở trình duyệt). Dòng phụ ở đây là dữ liệu mẫu tĩnh;
 * trên web chúng là tóm tắt tính từ cài đặt thật (`stSum-*`).
 */
val SETTINGS_GROUPS: List<Pair<String, List<SettingsEntry>>> = listOf(
    "Tài khoản và bảo mật" to listOf(
        SettingsEntry("qr", "Quét Mã QR"),
        SettingsEntry("security", "Bảo mật", "Vân tay / Face ID · Chưa bật"),
        SettingsEntry("privacy", "Quyền riêng tư", "Nhắn tin: Mọi người · Gọi: Mọi người"),
        SettingsEntry("nsfw", "Tùy chọn NSFW", "Đang chặn 5/5 loại"),
        SettingsEntry("blocked", "Danh sách chặn"),
    ),
    "Tin nhắn và cuộc gọi" to listOf(
        SettingsEntry("notify", "Thông báo"),
        SettingsEntry("messages", "Tin nhắn"),
        SettingsEntry("calls", "Cuộc gọi"),
    ),
    "Dữ liệu" to listOf(
        SettingsEntry("data", "Dữ liệu trên máy"),
        SettingsEntry("backup", "Sao lưu tin nhắn văn bản"),
    ),
    "Công cụ" to listOf(SettingsEntry("code", "Code zTeam")),
    "Hiển thị" to listOf(
        SettingsEntry("appearance", "Giao diện"),
        SettingsEntry("app", "Ứng dụng"),
    ),
    "Chữ và ngôn ngữ" to listOf(
        SettingsEntry("font", "Kiểu chữ", "Mặc định"),
        SettingsEntry("textsize", "Cỡ chữ", "100%"),
        SettingsEntry("language", "Ngôn ngữ", "Tiếng Việt"),
    ),
    "Thông tin" to listOf(
        SettingsEntry("about", "Thông tin về zFamily"),
        SettingsEntry("devices", "Phiên và thiết bị"),
        SettingsEntry("support", "Liên hệ hỗ trợ"),
    ),
)

private fun iconOf(key: String): ImageVector = when (key) {
    "qr" -> ZfIcons.QrCode
    "security" -> ZfIcons.ShieldCheck
    "privacy" -> ZfIcons.Lock
    "nsfw" -> ZfIcons.EyeOff
    "blocked" -> ZfIcons.Slash
    "notify" -> ZfIcons.Bell
    "messages" -> ZfIcons.Chat
    "calls" -> ZfIcons.Phone
    "data" -> ZfIcons.HardDrive
    "backup" -> ZfIcons.Archive
    "code" -> ZfIcons.Code
    "appearance" -> ZfIcons.Palette
    "app", "devices" -> ZfIcons.Smartphone
    "font" -> ZfIcons.Type
    "textsize" -> ZfIcons.TextSize
    "language" -> ZfIcons.Languages
    "about" -> ZfIcons.Info
    "support" -> ZfIcons.Mail
    else -> ZfIcons.Settings
}

private val Ink = Color(0xFF0B0B0B)

/**
 * Trang chủ Cài đặt dạng ô (ảnh tham chiếu v51.140): tiêu đề lớn, thẻ chế độ sáng/tối, thẻ tài khoản đen, rồi từng nhóm đánh số
 * với lưới hai cột; mục lẻ cuối nhóm trải hết chiều ngang. Thẻ chế độ sáng/tối ở web có ảnh Trái Đất và Mặt Trời, ở app là khối phẳng.
 */
@Composable
fun SettingsHubScreen(onOpen: (String) -> Unit, onBack: (() -> Unit)? = null) {
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        item(key = "title") {
            Column(Modifier.padding(top = 12.dp, bottom = 16.dp)) {
                if (onBack != null) TextButton(onBack, Modifier.padding(start = 0.dp)) { Text("Quay lại") }
                Text("Cài đặt", Modifier.padding(start = 4.dp), fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text("Giao diện, chữ, ngôn ngữ, tài khoản và bảo mật.", Modifier.padding(start = 4.dp, top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item(key = "mode") { ModeCard() }
        item(key = "me") { AccountCard { onOpen("account") } }
        SETTINGS_GROUPS.forEachIndexed { gi, (title, entries) ->
            item(key = "label-$gi") { GroupLabel((gi + 1).toString().padStart(2, '0'), title) }
            entries.chunked(2).forEachIndexed { ri, row ->
                item(key = "row-$gi-$ri") {
                    if (row.size == 2) {
                        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (e in row) Tile(e, Modifier.weight(1f)) { onOpen(e.key) }
                        }
                    } else {
                        WideTile(row[0], Modifier.padding(bottom = 12.dp)) { onOpen(row[0].key) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeCard() {
    val dark = ZfThemeMode.dark
    Surface(
        onClick = { ZfThemeMode.dark = !dark }, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), shape = RoundedCornerShape(28.dp), color = Color(0xFF15161A),
    ) {
        Column(Modifier.fillMaxWidth().height(132.dp).padding(22.dp), verticalArrangement = Arrangement.Bottom) {
            Text(if (dark) "Chế độ tối" else "Chế độ sáng", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(if (dark) "Chạm để chuyển sang sáng" else "Chạm để chuyển sang tối", Modifier.padding(top = 2.dp), color = Color(0xFFB4B7BF), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun AccountCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp), shape = RoundedCornerShape(28.dp), color = Ink,
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White), Alignment.Center) {
                Text(Sample.me.name.first().uppercaseChar().toString(), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(Sample.me.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(50), color = Color(0x26FFFFFF)) {
                        Text("OWNER", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), color = Color(0xFFD8D8DC), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text("Tài khoản", Modifier.padding(start = 8.dp), color = Color(0xFFB4B7BF), style = MaterialTheme.typography.bodySmall)
                }
            }
            Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White), Alignment.Center) {
                Icon(ZfIcons.ArrowRight, "Mở", Modifier.size(20.dp), tint = Ink)
            }
        }
    }
}

@Composable
private fun GroupLabel(number: String, title: String) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(number, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Text(title, Modifier.padding(start = 10.dp, end = 12.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        HorizontalDivider(Modifier.weight(1f), color = Color.Transparent)
    }
}

@Composable
private fun ArrowButton(icon: ImageVector = ZfIcons.ArrowUpRight) {
    Surface(Modifier.size(32.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(15.dp)) }
    }
}

/** Ô vuông của lưới: icon + nút mũi tên ở trên, tên đậm và dòng phụ ở dưới. */
@Composable
private fun Tile(e: SettingsEntry, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.fillMaxWidth().height(128.dp).padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Icon(iconOf(e.key), null, Modifier.size(24.dp))
                ArrowButton()
            }
            Column {
                Text(e.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (e.sub.isNotEmpty()) Text(e.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Mục lẻ cuối nhóm: một hàng ngang icon, tên, mũi tên. */
@Composable
private fun WideTile(e: SettingsEntry, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(iconOf(e.key), null, Modifier.size(24.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(e.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (e.sub.isNotEmpty()) Text(e.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            ArrowButton(ZfIcons.ArrowRight)
        }
    }
}
