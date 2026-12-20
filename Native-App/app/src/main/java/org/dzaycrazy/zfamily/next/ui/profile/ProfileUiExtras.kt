package org.dzaycrazy.zfamily.next.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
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
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.ui.kit.ZfCard
import org.dzaycrazy.zfamily.next.ui.kit.ZfNavRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfNotice
import org.dzaycrazy.zfamily.next.ui.kit.ZfSection
import org.dzaycrazy.zfamily.next.ui.status.STATUS_AUDIENCES
import org.dzaycrazy.zfamily.next.ui.status.STATUS_DURATIONS
import org.dzaycrazy.zfamily.next.ui.status.StatusDraft
import org.dzaycrazy.zfamily.next.ui.status.StatusSheet
import org.dzaycrazy.zfamily.next.ui.status.StatusViewersSheet

/**
 * Phần UI tĩnh thêm vào tab Hồ sơ của mình (đợt UI-2b): tin "Bạn đang nghĩ gì?", trạng thái hoạt động, ảnh đại diện/bìa, ngày sinh,
 * mã QR, quét QR, chia sẻ hồ sơ. Các tờ dưới tự quản trạng thái ở đây; màn đầy đủ (quét, cắt ảnh, ngày sinh) mở qua callback.
 * Mọi nút chỉ đổi trạng thái tại chỗ, chưa gọi server.
 */
@Composable
fun ProfileUiExtras(
    user: String,
    name: String,
    hasBanner: Boolean,
    onScanQr: () -> Unit,
    onBirthday: () -> Unit,
    onCrop: (kind: String) -> Unit,
    onZoomBanner: () -> Unit,
) {
    var note by remember { mutableStateOf<StatusDraft?>(null) }
    var statusSheet by remember { mutableStateOf(false) }
    var viewers by remember { mutableStateOf(false) }
    var presence by remember { mutableIntStateOf(0) }
    var presenceSheet by remember { mutableStateOf(false) }
    var bannerMenu by remember { mutableStateOf(false) }
    var qr by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    LaunchedEffect(notice) { if (notice.isNotEmpty()) { delay(2200); notice = "" } }

    Column(Modifier.fillMaxWidth()) {
        ZfSection("Tin của bạn")
        val n = note
        if (n == null) {
            ZfNavRow("Bạn đang nghĩ gì?") { statusSheet = true }
        } else {
            ZfCard {
                Text((n.emoji + " " + n.text).trim(), style = MaterialTheme.typography.bodyLarge)
                n.song?.let { Text("${it.title} · ${it.artist}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val aud = STATUS_AUDIENCES[n.audience].third
                val left = STATUS_DURATIONS.firstOrNull { it.second == n.hours }?.first.orEmpty()
                Text("$aud · Còn $left", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ statusSheet = true }) { Text("Sửa") }
                    TextButton({ viewers = true }) { Text("Người đã xem") }
                }
            }
        }
        ZfSection("Hồ sơ")
        ZfNavRow("Trạng thái hoạt động", PRESENCE_OPTIONS[presence].first) { presenceSheet = true }
        ZfNavRow("Đổi ảnh đại diện") { onCrop("avatar") }
        ZfNavRow("Banner") { bannerMenu = true }
        ZfNavRow("Ngày sinh", onClick = onBirthday)
        ZfSection("Mã QR")
        ZfNavRow("Mã QR của tôi") { qr = true }
        ZfNavRow("Quét Mã QR", onClick = onScanQr)
        ZfNavRow("Chia sẻ hồ sơ") { share = true }
        ZfNotice(notice, Modifier.align(Alignment.CenterHorizontally))
    }

    if (statusSheet) {
        StatusSheet(
            initial = note, onDismiss = { statusSheet = false },
            onPost = { note = it; statusSheet = false; notice = "Đã đăng tin" },
            onDelete = { note = null; statusSheet = false; notice = "Đã xoá ghi chú" },
        )
    }
    if (viewers) StatusViewersSheet(onDismiss = { viewers = false })
    if (presenceSheet) PresenceSheet(presence, onDismiss = { presenceSheet = false }, onPick = { presence = it; presenceSheet = false })
    if (bannerMenu) {
        BannerMenuSheet(
            hasBanner, onDismiss = { bannerMenu = false },
            onChange = { bannerMenu = false; onCrop("banner") },
            onView = { bannerMenu = false; onZoomBanner() },
            onRemove = { bannerMenu = false; notice = "Đã xoá banner" },
        )
    }
    if (qr) QrSheet(user, name, onDismiss = { qr = false }, onNotice = { notice = it })
    if (share) ShareProfileSheet(user, onDismiss = { share = false }, onNotice = { notice = it })
}
