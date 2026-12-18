package org.dzaycrazy.zfamily.next.ui.call

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.call.CallManager
import org.dzaycrazy.zfamily.next.call.CallUi
import org.dzaycrazy.zfamily.next.call.VideoHandles
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import javax.inject.Inject

/** Gắn UI với [CallManager]. Phạm vi Activity: sống qua xoay màn hình; cuộc gọi thật nằm ở CallManager nên không mất. */
@HiltViewModel
class CallViewModel @Inject constructor(private val mgr: CallManager) : ViewModel() {
    val ui: StateFlow<CallUi> = mgr.ui
    val video: StateFlow<VideoHandles> = mgr.video

    fun start(cid: String, kind: CallKind, peer: String) { viewModelScope.launch { mgr.startCall(cid, kind, peer) } }
    fun accept() { viewModelScope.launch { mgr.accept() } }
    fun decline() { viewModelScope.launch { mgr.decline() } }
    fun hangUp() { viewModelScope.launch { mgr.hangUp() } }
    fun setMic(muted: Boolean) = mgr.setMic(muted)
    fun setCamera(on: Boolean) = mgr.setCamera(on)
    fun setSpeaker(on: Boolean) = mgr.setSpeaker(on)
    fun switchCamera() = mgr.switchCamera()
}
