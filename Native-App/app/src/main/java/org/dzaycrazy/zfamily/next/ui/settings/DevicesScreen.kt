package org.dzaycrazy.zfamily.next.ui.settings

import org.dzaycrazy.zfamily.next.ui.skeleton.ListSkeleton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import org.dzaycrazy.zfamily.next.domain.model.Device
import org.dzaycrazy.zfamily.next.domain.model.DeviceText

/** Các thiết bị đang đăng nhập vào tài khoản; đăng xuất được từng thiết bị khác (không gồm thiết bị này, dùng Đăng xuất ở Cài đặt). */
@Composable
fun DevicesScreen(onBack: () -> Unit, vm: DevicesViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<Device?>(null) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onBack) { Text("Quay lại") }
            Text("Thiết bị đăng nhập", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton({ vm.load() }, enabled = !ui.loading) { Text("Tải lại") }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ui.error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        when {
            ui.loading && ui.devices.isEmpty() -> ListSkeleton(rows = 4)
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(ui.devices, key = { it.id }) { d ->
                    DeviceRow(d, busy = d.id in ui.busy, onLogout = { confirm = d })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }

    confirm?.let { d ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Đăng xuất " + DeviceText.title(d) + "?") },
            confirmButton = { TextButton({ vm.logout(d.id); confirm = null }) { Text("Đăng xuất") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun DeviceRow(d: Device, busy: Boolean, onLogout: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(DeviceText.title(d), style = MaterialTheme.typography.bodyLarge)
            Line(DeviceText.detail(d))
            Line(DeviceText.where(d))
            Line(DeviceText.lastSeen(d))
        }
        if (!d.current) TextButton(onLogout, enabled = !busy) { Text("Đăng xuất") }
    }
}

@Composable
private fun Line(text: String) {
    if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
