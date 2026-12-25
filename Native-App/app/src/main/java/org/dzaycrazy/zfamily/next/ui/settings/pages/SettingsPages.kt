package org.dzaycrazy.zfamily.next.ui.settings.pages

import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dzaycrazy.zfamily.next.ui.kit.ZfActionRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfCard
import org.dzaycrazy.zfamily.next.ui.kit.ZfChips
import org.dzaycrazy.zfamily.next.ui.kit.ZfChoiceRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfEmpty
import org.dzaycrazy.zfamily.next.ui.kit.ZfHint
import org.dzaycrazy.zfamily.next.ui.kit.ZfInfoRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfNavRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfSection
import org.dzaycrazy.zfamily.next.ui.kit.ZfSwitchRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfTopBar

/*
 * Các trang con của Cài đặt (UI tĩnh, v51.120). Nhãn và thứ tự lấy từ `account-markup-settings.html` và
 * `Languages/vietnam.json`. Trạng thái chỉ sống trong màn hình; chưa đọc/ghi cài đặt thật.
 */

@Composable
fun SettingsPageScreen(key: String, onBack: () -> Unit) {
    val title = SETTINGS_GROUPS.flatMap { it.second }.firstOrNull { it.key == key }?.title ?: "Cài đặt"
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ZfTopBar(title, onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            when (key) {
                "appearance" -> AppearancePage()
                "font" -> FontPage()
                "textsize" -> TextSizePage()
                "language" -> LanguagePage()
                "account" -> AccountPage()
                "security" -> SecurityPage()
                "messages" -> MessagesPage()
                "calls" -> CallsPage()
                "notify" -> NotifyPage()
                "privacy" -> PrivacyPage()
                "nsfw" -> NsfwPage()
                "blocked" -> BlockedPage()
                "data" -> DataPage()
                "backup" -> BackupPage()
                "code" -> CodePage()
                "about" -> AboutPage()
                "support" -> SupportPage()
                else -> ZfEmpty("Trang này chưa có")
            }
        }
    }
}

/** Danh sách chọn một: [initial] là chỉ số mục đang chọn lúc mở trang. */
@Composable
private fun ChoiceList(labels: List<String>, initial: Int, hint: (Int) -> String = { "" }) {
    var cur by rememberSaveable { mutableStateOf(initial) }
    labels.forEachIndexed { i, label -> ZfChoiceRow(label, cur == i, hint(i)) { cur = i } }
}

@Composable
private fun AppearancePage() {
    ZfSection("Chế độ")
    ChoiceList(listOf("Chế độ tối", "Chế độ sáng", "Theo máy"), 0, hint = { if (it == 0) "Giao diện tối, dịu mắt khi dùng ban đêm." else "" })
}

@Composable
private fun FontPage() {
    val fonts = listOf("Mặc định hệ thống", "Space Grotesk", "Be Vietnam Pro", "Inter", "Nunito", "Lora", "JetBrains Mono")
    var cur by rememberSaveable { mutableStateOf(0) }
    ZfCard { Text("Xin chào zFamily 0123", style = MaterialTheme.typography.titleLarge) }
    fonts.forEachIndexed { i, f -> ZfChoiceRow(f, cur == i) { cur = i } }
}

@Composable
private fun TextSizePage() {
    var pct by rememberSaveable { mutableStateOf(100f) }
    ZfCard { Text("Xin chào zFamily 0123", fontSize = (16f * pct / 100f).sp) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("A", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(pct, { pct = Math.round(it / 5f) * 5f }, Modifier.weight(1f).padding(horizontal = 8.dp), valueRange = 85f..135f, steps = 9)
        Text("A", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    ZfInfoRow("Cỡ hiện tại", "${pct.toInt()}%" + if (pct == 100f) " (mặc định)" else "")
    ZfActionRow("Đặt lại cỡ chữ", "Đặt lại") { pct = 100f }
}

@Composable
private fun LanguagePage() {
    ChoiceList(listOf("Tiếng Việt", "English", "日本語"), 0)
}

@Composable
private fun AccountPage() {
    var form by rememberSaveable { mutableStateOf("") } // "", "user", "email", "pass"
    ZfCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ZfLetter("Minh An", 52.dp, Modifier.padding(end = 12.dp))
            Column {
                Text("Minh An", style = MaterialTheme.typography.titleMedium)
                Text("@minh.an", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    ZfInfoRow("Tên đăng nhập", "minh.an")
    ZfActionRow("Đổi tên đăng nhập", "Đổi tên", "Đổi xong phải đợi 7 ngày mới đổi tiếp được.") { form = "user" }
    if (form == "user") InlineForm("Tên đăng nhập mới", "Đổi tên", needPassword = true) { form = "" }
    ZfInfoRow("Gmail", "mi***@gmail.com")
    ZfActionRow("Đổi Gmail", "Đổi") { form = "email" }
    if (form == "email") InlineForm("Gmail mới", "Lưu", needPassword = true) { form = "" }
    ZfActionRow("Mật khẩu", "Đổi mật khẩu") { form = "pass" }
    if (form == "pass") InlineForm("Mật khẩu mới", "Lưu", needPassword = true, secret = true) { form = "" }
}

@Composable
private fun InlineForm(label: String, ok: String, needPassword: Boolean, secret: Boolean = false, onClose: () -> Unit) {
    var a by rememberSaveable { mutableStateOf("") }
    ZfCard {
        OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) }, shape = RoundedCornerShape(10.dp), visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None, colors = zfFieldColors())
        if (needPassword) {
            var pw by remember { mutableStateOf("") }
            OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text("Mật khẩu hiện tại để xác nhận") }, shape = RoundedCornerShape(10.dp), visualTransformation = PasswordVisualTransformation(), colors = zfFieldColors())
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClose) { Text("Huỷ") }
            ZfButton(ok, onClose)
        }
    }
}

@Composable
private fun SecurityPage() {
    var must by rememberSaveable { mutableStateOf(false) }
    ZfSection("Đăng nhập nhanh")
    ZfInfoRow("Vân tay / Face ID", "Chưa bật")
    ZfHint("Đăng nhập nhanh và xác minh thao tác nhạy cảm bằng vân tay hoặc Face ID.")
    ZfActionRow("Thêm vân tay", "Quét vân tay")
    ZfSwitchRow("Bắt buộc vân tay khi đăng nhập bằng mật khẩu", must, { must = it }, "Dù nhập đúng mật khẩu vẫn phải quét vân tay mới vào được.")
    ZfSection("Xác thực hai bước")
    ZfInfoRow("Mã xác thực (2FA)", "Tắt")
    ZfActionRow("Bật xác thực hai bước", "Bật", "Quét mã QR bằng ứng dụng xác thực, rồi nhập mã 6 số.")
}

@Composable
private fun MessagesPage() {
    var enter by rememberSaveable { mutableStateOf(true) }
    var dbl by rememberSaveable { mutableStateOf(0) }
    ZfSection("Soạn tin")
    ZfSwitchRow("Nhấn Enter để gửi", enter, { enter = it }, "Tắt thì Enter xuống dòng, bấm nút Gửi để gửi.")
    ZfSection("Biểu tượng khi chạm đúp")
    ZfChips(listOf("Tim", "Thích", "Cười", "Ngạc nhiên", "Buồn", "Giận"), dbl, { dbl = it })
}

@Composable
private fun CallsPage() {
    var vol by rememberSaveable { mutableStateOf(1) }
    var ns by rememberSaveable { mutableStateOf(true) }
    var echo by rememberSaveable { mutableStateOf(true) }
    var agc by rememberSaveable { mutableStateOf(true) }
    ZfSection("Âm thanh")
    ZfNavRow("Nhạc chuông cuộc gọi đến", "Mặc định")
    ZfNavRow("Âm chờ khi bạn đang gọi", "Mặc định")
    ZfSection("Âm lượng người kia")
    ZfChips(listOf("100%", "160%", "220%", "300%"), vol, { vol = it })
    ZfActionRow("Nghe thử", "Nghe thử")
    ZfSection("Chất lượng micro")
    ZfSwitchRow("Khử ồn", ns, { ns = it }, "Giảm tiếng ồn xung quanh khi bạn nói.")
    ZfSwitchRow("Khử vọng", echo, { echo = it }, "Chặn tiếng loa vọng ngược vào micro.")
    ZfSwitchRow("Tự cân bằng âm lượng mic", agc, { agc = it }, "Tự giữ giọng nói ở mức âm lượng đều.")
    ZfHint("Áp dụng từ cuộc gọi kế tiếp.")
}

private val NT_GROUPS = listOf(
    "Trò chuyện" to listOf("Tin nhắn mới" to false, "Nhắc tên (@)" to true, "Chia sẻ vị trí" to true, "Cảm xúc vào tin nhắn" to false, "Cuộc gọi nhỡ" to false),
    "Bạn bè" to listOf("Kết bạn" to true),
    "Bảng tin" to listOf("Cảm xúc vào bài viết" to true, "Bình luận và trả lời" to true, "Chia sẻ bài viết" to true, "Bài mới của bạn bè" to true),
    "Story" to listOf("Tim vào Story" to true),
    "Hệ thống" to listOf("Nhiệm vụ huy hiệu" to true),
)

@Composable
private fun NotifyPage() {
    var sys by rememberSaveable { mutableStateOf(true) }
    var sound by rememberSaveable { mutableStateOf(true) }
    var body by rememberSaveable { mutableStateOf(true) }
    ZfSection("Cách báo")
    ZfSwitchRow("Thông báo trên máy", sys, { sys = it }, "Hiện thông báo ngay cả khi app đang ở nền.")
    ZfSwitchRow("Âm báo tin nhắn", sound, { sound = it }, "Phát âm thanh khi có tin nhắn mới.")
    ZfSwitchRow("Hiện nội dung tin nhắn", body, { body = it }, "Hiện nội dung tin nhắn trong thông báo.")
    ZfNavRow("Chọn âm báo tin nhắn", "Mặc định")
    ZfActionRow("Gửi thử thông báo", "Gửi thử")
    ZfSection("Loại thông báo")
    ZfHint("Im lặng: chỉ vào chuông và số đỏ, không kêu.")
    for ((group, rows) in NT_GROUPS) {
        Text(group, Modifier.padding(start = 16.dp, top = 12.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for ((label, hasQuiet) in rows) NotifyLevelRow(label, hasQuiet)
    }
}

@Composable
private fun NotifyLevelRow(label: String, hasQuiet: Boolean) {
    val levels = if (hasQuiet) listOf("Báo", "Im lặng", "Tắt") else listOf("Báo", "Tắt")
    var cur by rememberSaveable(label) { mutableStateOf(0) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.padding(top = 2.dp)) {
            levels.forEachIndexed { i, l ->
                TextButton({ cur = i }) {
                    Text(l, color = if (i == cur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun PrivacyPage() {
    var online by rememberSaveable { mutableStateOf(true) }
    var seen by rememberSaveable { mutableStateOf(true) }
    var typing by rememberSaveable { mutableStateOf(true) }
    var dm by rememberSaveable { mutableStateOf(0) }
    var call by rememberSaveable { mutableStateOf(0) }
    ZfSection("Trạng thái")
    ZfSwitchRow("Hiện trạng thái truy cập", online, { online = it }, "Bạn bè thấy khi bạn đang trực tuyến.")
    ZfSwitchRow("Hiện trạng thái “Đã xem”", seen, { seen = it }, "Người gửi biết bạn đã đọc tin nhắn.")
    ZfSwitchRow("Hiện trạng thái đang soạn tin", typing, { typing = it }, "Người kia thấy khi bạn đang soạn tin.")
    ZfSection("Nhắn tin")
    ZfHint("Chọn ai được gửi tin nhắn mới cho bạn.")
    ZfChips(listOf("Mọi người", "Chỉ bạn bè"), dm, { dm = it })
    ZfSection("Cuộc gọi")
    ZfHint("Cho phép gọi điện")
    ZfChips(listOf("Mọi người", "Chỉ bạn bè"), call, { call = it })
}

@Composable
private fun NsfwPage() {
    ZfHint("Mỗi loại có công tắc riêng. Tắt (mặc định): nội dung loại đó bị máy phát hiện là không phù hợp dưới 18 tuổi sẽ bị chặn xem. Bật: xem được bình thường.")
    val rows = listOf("Ảnh" to "Ảnh trong tin nhắn và bài viết.", "GIF" to "Ảnh động GIF gửi trong tin nhắn.", "Sticker" to "Nhãn dán gửi trong tin nhắn.", "Video" to "Video trong tin nhắn và bài viết.", "Live Photo" to "Ảnh Live Photo gửi trong tin nhắn.")
    for ((label, hint) in rows) {
        var on by rememberSaveable(label) { mutableStateOf(false) }
        ZfSwitchRow(label, on, { on = it }, hint)
    }
}

@Composable
private fun BlockedPage() {
    val blocked = remember { mutableStateListOf("Đức Nguyễn") }
    if (blocked.isEmpty()) ZfEmpty("Bạn chưa chặn ai.")
    for (n in blocked.toList()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ZfLetter(n, 40.dp, Modifier.padding(end = 12.dp))
            Text(n, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            TextButton({ blocked.remove(n) }) { Text("Bỏ chặn") }
        }
    }
    ZfHint("Muốn chặn thêm: mở hồ sơ người đó rồi chọn Chặn.")
}

@Composable
private fun DataPage() {
    ZfSection("Dữ liệu trên máy")
    ZfInfoRow("Dữ liệu tạm", "42 MB")
    ZfInfoRow("Cài đặt đã lưu", "18 KB")
    ZfInfoRow("Khác", "3,1 MB")
    ZfActionRow("Xóa dữ liệu tạm", "Xóa", "Không đăng xuất, không mất cài đặt.")
    ZfActionRow("Đặt lại cài đặt trên máy này", "Đặt lại", danger = true)
}

@Composable
private fun BackupPage() {
    var fmt by rememberSaveable { mutableStateOf(0) }
    ZfHint("1.248 tin nhắn văn bản. Tải về máy dưới dạng .txt hoặc .json.")
    ZfNavRow("Đoạn chat", "Tất cả")
    ZfSection("Định dạng")
    ZfChips(listOf("Văn bản (.txt)", "JSON (.json)"), fmt, { fmt = it })
    ZfButton("Tải về", modifier = Modifier.padding(16.dp).fillMaxWidth())
}

@Composable
private fun CodePage() {
    var who by rememberSaveable { mutableStateOf(0) }
    ZfCard {
        Text("Viết và chạy code ngay trên máy chủ", style = MaterialTheme.typography.titleMedium)
        Text("Trình soạn thảo kiểu VS Code: tô màu, gợi ý hàm, báo lỗi theo dòng kèm cách sửa; chạy được nhiều ngôn ngữ và cài package.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ZfButton("Mở Code zTeam", modifier = Modifier.padding(top = 10.dp).fillMaxWidth())
    }
    ZfSection("Ai được dùng")
    ZfChips(listOf("Chỉ chủ máy chủ", "Thành viên"), who, { who = it })
    ZfHint("Chỉ chủ máy chủ đổi được. Thành viên chỉ chạy code khi máy chủ có môi trường cách ly (bwrap).")
}

@Composable
private fun AboutPage() {
    ZfInfoRow("Phiên bản", "0.0.2")
    ZfInfoRow("Tài khoản", "@minh.an")
    ZfInfoRow("Kết nối", "Ổn định")
    ZfInfoRow("Micro và camera", "Đã cấp quyền")
    ZfInfoRow("Hệ điều hành", "Android")
    ZfNavRow("Phiên và thiết bị")
}

@Composable
private fun SupportPage() {
    ZfActionRow("Kiểm tra cuộc gọi và micro", "Kiểm tra")
    ZfActionRow("Sao chép thông tin gỡ lỗi", "Sao chép")
    ZfActionRow("Hộp thư zFamily", "Mở")
}
