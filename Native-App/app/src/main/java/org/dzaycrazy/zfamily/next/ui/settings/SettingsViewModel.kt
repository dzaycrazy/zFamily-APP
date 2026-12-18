package org.dzaycrazy.zfamily.next.ui.settings

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.data.prefs.SessionStore
import javax.inject.Inject

/** Tình trạng quyền/hệ thống ảnh hưởng tới việc nhận tin khi app ở nền. Đọc lại mỗi lần màn hình hiện (người dùng vừa đổi trong cài đặt hệ thống). */
data class SystemStatus(
    val notifications: Boolean = true,
    val batteryExempt: Boolean = true,
    val fullScreenCalls: Boolean = true,
    val needsFullScreenSetting: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val store: SessionStore,
) : ViewModel() {
    val keepAlive: StateFlow<Boolean> = store.keepAliveFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val maxHeight: StateFlow<Int> = store.callMaxHeightFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 2160)
    val hdOnMetered: StateFlow<Boolean> = store.hdOnMeteredFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _status = MutableStateFlow(SystemStatus())
    val status: StateFlow<SystemStatus> = _status.asStateFlow()

    fun refresh() {
        val notifOk = (Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val fsNeeded = Build.VERSION.SDK_INT >= 34
        _status.value = SystemStatus(
            notifications = notifOk,
            batteryExempt = pm.isIgnoringBatteryOptimizations(ctx.packageName),
            fullScreenCalls = !fsNeeded || nm.canUseFullScreenIntent(),
            needsFullScreenSetting = fsNeeded,
        )
    }

    fun setKeepAlive(v: Boolean) { viewModelScope.launch { store.setKeepAlive(v) } }
    fun setMaxHeight(h: Int) { viewModelScope.launch { store.setCallMaxHeight(h) } }
    fun setHdOnMetered(v: Boolean) { viewModelScope.launch { store.setHdOnMetered(v) } }
}
