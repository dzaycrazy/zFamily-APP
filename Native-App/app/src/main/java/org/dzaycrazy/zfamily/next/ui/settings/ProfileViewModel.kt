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
import org.dzaycrazy.zfamily.next.domain.model.Profile
import org.dzaycrazy.zfamily.next.domain.usecase.LoadProfileUseCase
import javax.inject.Inject

data class ProfileUi(val loading: Boolean = true, val profile: Profile? = null, val error: String? = null)

@HiltViewModel
class ProfileViewModel @Inject constructor(private val loadProfile: LoadProfileUseCase) : ViewModel() {
    private val _ui = MutableStateFlow(ProfileUi())
    val ui: StateFlow<ProfileUi> = _ui.asStateFlow()
    private var job: Job? = null

    init { load() }

    /** Tải lại hồ sơ. Đang tải thì bỏ qua. Lỗi thì giữ hồ sơ cũ (nếu có) và báo lỗi. */
    fun load() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            try {
                val p = loadProfile()
                _ui.update { ProfileUi(loading = false, profile = p) }
            } catch (e: HttpError) {
                _ui.update { it.copy(loading = false, error = e.message) }
            } catch (e: NetworkError) {
                _ui.update { it.copy(loading = false, error = "Không kết nối được máy chủ") }
            }
        }
    }
}
