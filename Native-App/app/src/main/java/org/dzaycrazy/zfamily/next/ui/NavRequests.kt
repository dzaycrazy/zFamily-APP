package org.dzaycrazy.zfamily.next.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.data.prefs.SessionStore
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Yêu cầu điều hướng từ bên ngoài giao diện (bấm thông báo, nút Trả lời cuộc gọi). Activity đặt, AppNav lấy ra. */
sealed interface NavRequest {
    data class OpenChat(val cid: String) : NavRequest
    data object AnswerCall : NavRequest

    /** Nút gọi 1-1 của web (cầu `ZFNative`): cuộc gọi chạy bằng lõi native, không bằng WebRTC của WebView. */
    data class StartCall(val cid: String, val kind: CallKind, val peer: String) : NavRequest
}

@Singleton
class NavRequests @Inject constructor() {
    private val _pending = MutableStateFlow<NavRequest?>(null)
    val pending: StateFlow<NavRequest?> = _pending.asStateFlow()
    fun post(r: NavRequest) { _pending.value = r }
    fun consume(r: NavRequest) { _pending.compareAndSet(r, null) }
}

@HiltViewModel
class NavViewModel @Inject constructor(
    val requests: NavRequests,
    private val store: SessionStore,
) : ViewModel() {
    suspend fun askedNotifications() = store.askedNotifications()
    fun markAskedNotifications() { viewModelScope.launch { store.setAskedNotifications() } }
}
