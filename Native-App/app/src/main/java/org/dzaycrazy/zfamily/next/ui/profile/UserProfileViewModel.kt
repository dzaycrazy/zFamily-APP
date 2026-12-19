package org.dzaycrazy.zfamily.next.ui.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.model.FriendAction
import org.dzaycrazy.zfamily.next.domain.model.UserProfile
import org.dzaycrazy.zfamily.next.domain.usecase.FriendActionUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.LoadUserProfileUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.OpenDmUseCase
import org.dzaycrazy.zfamily.next.ui.settings.userMessageOf
import javax.inject.Inject

data class UserUi(
    val loading: Boolean = true,
    val profile: UserProfile? = null,
    /** Lỗi tải hồ sơ (chưa có gì để hiện). */
    val error: String? = null,
    /** Lỗi của việc vừa bấm (kết bạn, chặn, nhắn tin...). */
    val actionError: String? = null,
    val busy: Boolean = false,
)

@HiltViewModel
class UserProfileViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val loadUser: LoadUserProfileUseCase,
    private val friend: FriendActionUseCase,
    private val openDm: OpenDmUseCase,
) : ViewModel() {
    val user: String = saved.get<String>("user").orEmpty()

    private val _ui = MutableStateFlow(UserUi())
    val ui: StateFlow<UserUi> = _ui.asStateFlow()

    private val _chat = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** Id đoạn chat riêng vừa mở, để màn hình chuyển sang. */
    val chat: SharedFlow<String> = _chat.asSharedFlow()

    private var job: Job? = null

    init { load() }

    fun load() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            try {
                val p = loadUser(user)
                _ui.update { it.copy(loading = false, profile = p) }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }

    fun act(action: FriendAction) {
        if (_ui.value.busy) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, actionError = null) }
            var err: String? = null
            try {
                friend(action, user)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { err = userMessageOf(e) ?: "Có lỗi không xác định" }
            // Tải lại dù thành công hay không: quan hệ thật nằm trên server (có thể đã đổi từ nơi khác)
            val fresh = try { loadUser(user) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            _ui.update { it.copy(busy = false, actionError = err, profile = fresh ?: it.profile) }
        }
    }

    fun message() {
        if (_ui.value.busy) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, actionError = null) }
            try {
                val cid = openDm(user)
                _ui.update { it.copy(busy = false) }
                _chat.tryEmit(cid)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(busy = false, actionError = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }
}
