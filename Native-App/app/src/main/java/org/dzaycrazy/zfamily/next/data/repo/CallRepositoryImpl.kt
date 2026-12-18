package org.dzaycrazy.zfamily.next.data.repo

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.dzaycrazy.zfamily.next.data.remote.ZfRemote
import org.dzaycrazy.zfamily.next.domain.model.CallEvent
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.CallSignal
import org.dzaycrazy.zfamily.next.domain.model.IceConfig
import org.dzaycrazy.zfamily.next.domain.repo.CallRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CallRepositoryImpl @Inject constructor(private val remote: ZfRemote) : CallRepository {
    // Tín hiệu không được rơi: đệm lớn. Người nghe chưa có thì mất (SharedFlow không phát lại), nên CallManager sống suốt đời app.
    private val bus = MutableSharedFlow<CallEvent>(extraBufferCapacity = 256, onBufferOverflow = BufferOverflow.SUSPEND)
    override val events: SharedFlow<CallEvent> = bus.asSharedFlow()

    suspend fun dispatch(e: CallEvent) = bus.emit(e)

    override suspend fun ice(): IceConfig = remote.callIce()
    override suspend fun start(cid: String, kind: CallKind) = remote.callStart(cid, kind)
    override suspend fun accept(callId: String) = remote.callAccept(callId)
    override suspend fun decline(callId: String, busy: Boolean) = remote.callDecline(callId, busy)
    override suspend fun end(callId: String) = remote.callEnd(callId)
    override suspend fun ping(callId: String) = remote.callPing(callId)
    override suspend fun signal(callId: String, signal: CallSignal) = remote.callSignal(callId, signal)
}
