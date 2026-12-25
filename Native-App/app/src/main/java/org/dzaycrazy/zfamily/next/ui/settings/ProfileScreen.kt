package org.dzaycrazy.zfamily.next.ui.settings

import androidx.compose.ui.graphics.Color
import org.dzaycrazy.zfamily.next.ui.kit.zfFadeClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.domain.model.ProfileText
import org.dzaycrazy.zfamily.next.ui.profile.ProfileUiExtras

/** Tab Hồ sơ: ảnh bìa, avatar, tên, tiểu sử của chính mình và lối vào Cài đặt, Thiết bị đăng nhập, Đăng xuất. */
@Composable
fun ProfileScreen(
    onEdit: () -> Unit,
    onSettings: () -> Unit,
    onDevices: () -> Unit,
    onLogout: () -> Unit,
    onScanQr: () -> Unit = {},
    onBirthday: () -> Unit = {},
    onCrop: (kind: String) -> Unit = {},
    onZoom: (kind: String, src: String, name: String) -> Unit = { _, _, _ -> },
    vm: ProfileViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var confirmLogout by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        val p = ui.profile
        if (p != null) {
            val name = ProfileText.name(p)
            ProfileHeader(
                p.banner, p.bannerColor, p.avatar, name, ProfileText.handle(p), p.bio,
                onBannerClick = if (p.banner.isNotEmpty()) ({ onZoom("banner", p.banner, name) }) else null,
                onAvatarClick = { onZoom("avatar", p.avatar, name) },
            )
        }
        ui.error?.let {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                TextButton({ vm.load() }, enabled = !ui.loading) { Text("Tải lại") }
            }
        }
        if (p == null && ui.error == null) Text("Đang tải", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(Modifier.padding(top = 8.dp), color = Color.Transparent)
        if (p != null) {
            ProfileUiExtras(
                user = p.user, name = ProfileText.name(p), hasBanner = p.banner.isNotEmpty(),
                onScanQr = onScanQr, onBirthday = onBirthday, onCrop = onCrop,
                onZoomBanner = { onZoom("banner", p.banner, ProfileText.name(p)) },
            )
        }
        NavRow("Sửa hồ sơ", onEdit)
        NavRow("Cài đặt", onSettings)
        NavRow("Thiết bị đăng nhập", onDevices)
        NavRow("Đăng xuất") { confirmLogout = true }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Đăng xuất?") },
            confirmButton = { TextButton({ confirmLogout = false; onLogout() }) { Text("Đăng xuất") } },
            dismissButton = { TextButton({ confirmLogout = false }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun NavRow(label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().zfFadeClickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
