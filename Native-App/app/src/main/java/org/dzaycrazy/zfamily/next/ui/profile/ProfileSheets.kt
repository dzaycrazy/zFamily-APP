package org.dzaycrazy.zfamily.next.ui.profile

import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.dzaycrazy.zfamily.next.BuildConfig
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfChoiceRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfDivider
import org.dzaycrazy.zfamily.next.ui.kit.ZfEmpty
import org.dzaycrazy.zfamily.next.ui.kit.ZfHint
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfSheetRow
import org.dzaycrazy.zfamily.next.ui.sample.Sample
import org.dzaycrazy.zfamily.next.ui.widget.QrView

/*
 * Các tờ dưới của hồ sơ (UI tĩnh, dữ liệu mẫu), theo `profile-popup.html`, `zf-qr.js` và `account-markup-profile.html`.
 * Không gọi server: Gửi, Báo cáo, Chọn trạng thái chỉ đổi trạng thái tại chỗ; sao chép liên kết thì chép thật vào bộ nhớ tạm.
 */

/** Liên kết hồ sơ như web (`<gốc>/user/<id>/`), cũng là nội dung của mã QR. */
internal fun profileLink(user: String): String = BuildConfig.SERVER_URL.trimEnd('/') + "/user/" + Uri.encode(user) + "/"

private val SHEET_COLOR @Composable get() = MaterialTheme.colorScheme.surfaceVariant

/** Menu "…" của hồ sơ người khác. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileMoreSheet(onDismiss: () -> Unit, onCopyName: () -> Unit, onShare: () -> Unit, onQr: () -> Unit, onReport: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = SHEET_COLOR) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            ZfSheetRow("Sao chép tên người dùng", onClick = onCopyName)
            ZfSheetRow("Chia sẻ hồ sơ", onClick = onShare)
            ZfSheetRow("Mã QR", onClick = onQr)
            ZfDivider()
            ZfSheetRow("Báo cáo hồ sơ", danger = true, onClick = onReport)
        }
    }
}

private val REPORT_REASONS = listOf("Spam / quảng cáo", "Quấy rối, đe doạ", "Giả mạo người khác", "Nội dung không phù hợp", "Lý do khác")

/** "Báo cáo hồ sơ": chọn một lý do, ghi chú tối đa 300 ký tự. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportSheet(onDismiss: () -> Unit, onSend: () -> Unit) {
    var reason by remember { mutableIntStateOf(-1) }
    var note by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = SHEET_COLOR, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.heightIn(max = 640.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
            Text("Báo cáo hồ sơ", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            ZfHint("Chọn lý do — owner sẽ xem xét. Người bị báo cáo không biết ai đã báo.")
            REPORT_REASONS.forEachIndexed { i, label -> ZfChoiceRow(label, selected = i == reason) { reason = i } }
            OutlinedTextField(
                value = note, onValueChange = { if (it.length <= 300) note = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), minLines = 2,
                placeholder = { Text("Ghi chú thêm (không bắt buộc)") }, colors = zfFieldColors(),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ZfButton("Huỷ", onDismiss, filled = false, modifier = Modifier.weight(1f))
                ZfButton("Gửi báo cáo", onSend, enabled = reason >= 0, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** "Chia sẻ hồ sơ": tìm bạn bè rồi Gửi (link hồ sơ vào đoạn chat), sao chép liên kết, chia sẻ qua ứng dụng khác. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareProfileSheet(user: String, onDismiss: () -> Unit, onNotice: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val sent = remember { mutableStateListOf<String>() }
    val clipboard = LocalClipboardManager.current
    val q = query.trim().lowercase()
    val shown = Sample.people.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.user.lowercase().contains(q) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = SHEET_COLOR, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.heightIn(max = 640.dp).navigationBarsPadding().imePadding()) {
            Text("Chia sẻ hồ sơ", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = query, onValueChange = { if (it.length <= 40) query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, placeholder = { Text("Tìm bạn bè") }, colors = zfFieldColors(),
            )
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (Sample.people.isEmpty()) ZfEmpty("Chưa có bạn bè để gửi.")
                else if (shown.isEmpty()) ZfEmpty("Không tìm thấy ai.")
                shown.forEach { p ->
                    val done = p.user in sent
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ZfLetter(p.name, 40.dp, Modifier.padding(end = 12.dp))
                        Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        TextButton({ if (!done) sent.add(p.user) }, enabled = !done) { Text(if (done) "Đã gửi" else "Gửi") }
                    }
                }
            }
            ZfDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ZfButton("Sao chép liên kết", { clipboard.setText(AnnotatedString(profileLink(user))); onNotice("Đã sao chép") }, filled = false, modifier = Modifier.weight(1f))
                ZfButton("Chia sẻ qua…", { onNotice("Chia sẻ qua ứng dụng khác") }, filled = false, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Màn "Mã QR" của hồ sơ: thẻ trắng (mã đen cần nền sáng mới quét được) có tên, @id và mã. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrSheet(user: String, name: String, onDismiss: () -> Unit, onNotice: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val link = profileLink(user)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = SHEET_COLOR) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = RoundedCornerShape(20.dp), color = Color.White) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ZfLetter(name, 48.dp, Modifier.padding(end = 12.dp))
                        Column {
                            Text(name, style = MaterialTheme.typography.titleMedium, color = Color(0xFF111111), maxLines = 1)
                            Text("@$user", style = MaterialTheme.typography.bodySmall, color = Color(0xFF767676), maxLines = 1)
                        }
                    }
                    AndroidView(
                        modifier = Modifier.padding(top = 16.dp).size(232.dp),
                        factory = { ctx -> QrView(ctx) },
                        update = { it.setContent(link) },
                    )
                }
            }
            ZfButton("Sao chép liên kết", { clipboard.setText(AnnotatedString(link)); onNotice("Đã sao chép") }, filled = false, modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp))
        }
    }
}

/** Mục chọn trạng thái hoạt động và dòng phụ, chữ theo `presence.*`. */
internal val PRESENCE_OPTIONS = listOf(
    "Tự động" to "Tự đổi theo việc bạn có đang mở app hay không",
    "Trực tuyến" to "Luôn hiện đang hoạt động",
    "Bận" to "Hiện đang vắng mặt",
    "Không làm phiền" to "Không muốn bị làm phiền",
    "Ngoại tuyến" to "Ẩn mình, hiện như đã thoát",
)

/** Tờ "Mọi người thấy bạn": chọn một trong 5 trạng thái. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresenceSheet(selected: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = SHEET_COLOR) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text("Mọi người thấy bạn", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            PRESENCE_OPTIONS.forEachIndexed { i, (label, hint) -> ZfChoiceRow(label, selected = i == selected, hint = hint) { onPick(i) } }
        }
    }
}

/** Menu ảnh bìa: đổi, xoá, xem. "Xoá banner" chỉ hiện khi đang có ảnh bìa. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BannerMenuSheet(hasBanner: Boolean, onDismiss: () -> Unit, onChange: () -> Unit, onView: () -> Unit, onRemove: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = SHEET_COLOR) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text("Banner hồ sơ", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            ZfSheetRow("Đổi banner", onClick = onChange)
            if (hasBanner) {
                ZfSheetRow("Xem ảnh bìa", onClick = onView)
                ZfDivider()
                ZfSheetRow("Xoá banner", danger = true, onClick = onRemove)
            }
        }
    }
}
