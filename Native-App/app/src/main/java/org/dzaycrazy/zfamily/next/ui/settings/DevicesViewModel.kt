package org.dzaycrazy.zfamily.next.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.domain.model.Device
import org.dzaycrazy.zfamily.next.domain.usecase.ListDevicesUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.LogoutDeviceUseCase
import javax.inject.Inject

data class DevicesUi(
    val loading: Boolean = true,
    val devices: List<Device> = emptyList(),
    val error: String? = null,
    /** Id các thiết bị đang chờ server đăng xuất. */
    val busy: Set<String> = emptySet(),
)

@HiltViewModel
class DevicesViewModel @Inject constructor(
    private val list: ListDevicesUseCase,
    private val logoutDevice: LogoutDeviceUseCase,
) : ViewModel() {
    private val _ui = MutableStateFlow(DevicesUi())
    val ui: StateFlow<DevicesUi> = _ui.asStateFlow()
    private var loadJob: Job? = null

    init { load() }

    /** Tải lại danh sách. Đang tải thì bỏ qua lần gọi thêm. */
    fun load() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            try {
                val l = list()
                _ui.update { it.copy(loading = false, devices = l) }
            } catch (e: HttpError) {
                _ui.update { it.copy(loading = false, error = e.message) }
            } catch (e: NetworkError) {
                _ui.update { it.copy(loading = false, error = "Không kết nối được máy chủ") }
            }
        }
    }

    fun logout(id: String) {
        if (id in _ui.value.busy) return
        _ui.update { it.copy(busy = it.busy + id, error = null) }
        viewModelScope.launch {
            try {
                logoutDevice(id)
                _ui.update { s -> s.copy(devices = s.devices.filter { it.id != id }) }
            } catch (e: HttpError) {
                _ui.update { it.copy(error = e.message) }
            } catch (e: NetworkError) {
                _ui.update { it.copy(error = "Không kết nối được máy chủ") }
            } finally {
                _ui.update { it.copy(busy = it.busy - id) }
            }
            load() // lấy lại danh sách thật từ server
        }
    }
}
