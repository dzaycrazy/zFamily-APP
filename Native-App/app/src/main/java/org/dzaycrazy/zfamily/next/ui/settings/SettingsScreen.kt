package org.dzaycrazy.zfamily.next.ui.settings

import androidx.compose.ui.graphics.Color
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.notify.Actions

@Composable
fun SettingsScreen(onBack: () -> Unit, onDevices: () -> Unit, onLogout: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    val keep by vm.keepAlive.collectAsStateWithLifecycle()
    val maxH by vm.maxHeight.collectAsStateWithLifecycle()
    val hd by vm.hdOnMetered.collectAsStateWithLifecycle()
    val st by vm.status.collectAsStateWithLifecycle()

    // Quay lại từ cài đặt hệ thống thì đọc lại trạng thái
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.refresh() }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refresh() }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onBack) { Text("Quay lại") }
            Text("Cài đặt", style = MaterialTheme.typography.titleMedium)
        }
        HorizontalDivider(color = Color.Transparent)

        Section("Nhận tin khi ở nền")
        SwitchRow("Giữ kết nối nền", keep, vm::setKeepAlive)
        ActionRow("Thông báo", if (st.notifications) "Bật" else "Tắt", "Mở") {
            if (Build.VERSION.SDK_INT >= 33 && !st.notifications) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
            else ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
        }
        ActionRow("Âm thanh và rung tin nhắn", "", "Mở") { openChannel(ctx, Actions.CH_MESSAGES) }
        ActionRow("Tối ưu pin", if (st.batteryExempt) "Đã miễn" else "Đang giới hạn", if (st.batteryExempt) "" else "Miễn") {
            ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
        }
        if (st.needsFullScreenSetting) {
            ActionRow("Cuộc gọi toàn màn hình", if (st.fullScreenCalls) "Bật" else "Tắt", if (st.fullScreenCalls) "" else "Mở") {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + ctx.packageName)))
            }
        }

        Section("Cuộc gọi video")
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Độ phân giải tối đa", style = MaterialTheme.typography.bodyLarge)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((h, label) in listOf(720 to "720p", 1080 to "1080p", 1440 to "2K", 2160 to "4K")) {
                    FilterChip(selected = maxH == h, onClick = { vm.setMaxHeight(h) }, label = { Text(label) })
                }
            }
        }
        SwitchRow("HD khi dùng dữ liệu di động", hd, vm::setHdOnMetered)

        Section("Tài khoản")
        ActionRow("Thiết bị đăng nhập", "", "Mở", onDevices)
        ActionRow("Đăng xuất", "", "Đăng xuất", onLogout)
    }
}

private fun openChannel(ctx: Context, id: String) {
    ctx.startActivity(
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, id),
    )
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp))
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onChange)
    }
}

@Composable
private fun ActionRow(label: String, value: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value.isNotEmpty()) Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 4.dp))
        if (action.isNotEmpty()) TextButton(onClick) { Text(action) }
    }
}
