package org.dzaycrazy.zfamily.next.call

import android.content.Context
import android.media.AudioManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.dzaycrazy.zfamily.next.data.prefs.SessionStore
import org.dzaycrazy.zfamily.next.di.ApplicationScope
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.domain.model.CallEvent
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.CallSignal
import org.dzaycrazy.zfamily.next.domain.model.IncomingCall
import org.dzaycrazy.zfamily.next.domain.repo.CallRepository
import org.dzaycrazy.zfamily.next.notify.CallAlert
import org.dzaycrazy.zfamily.next.notify.CallForegroundService
import org.dzaycrazy.zfamily.next.notify.MissedLedger
import org.dzaycrazy.zfamily.next.notify.RecentKeys
import org.webrtc.EglBase
import org.webrtc.VideoTrack
import uniffi.zf_uniffi.CallPlan
import uniffi.zf_uniffi.CallPolicy
import uniffi.zf_uniffi.CallReason
import uniffi.zf_uniffi.CallSample
import uniffi.zf_uniffi.QualityController
import uniffi.zf_uniffi.audioBitrateKbps
import javax.inject.Inject
import javax.inject.Singleton

enum class CallPhase { Idle, Incoming, Outgoing, Connecting, Active, Ended }

data class CallUi(
    val phase: CallPhase = CallPhase.Idle,
    val callId: String? = null,
    val conversationId: String? = null,
    val kind: CallKind = CallKind.Voice,
    val peer: String = "",
    val startedAt: Long? = null,
    val micMuted: Boolean = false,
    val cameraOn: Boolean = true,
    val speakerOn: Boolean = false,
    val reconnecting: Boolean = false,
    /** Chất lượng đang gửi, ví dụ "1080p30 · 4000 kbps"; null khi chưa có. */
    val quality: String? = null,
    val rttMs: Int = 0,
    /** Lý do chất lượng đổi lần gần nhất, để người dùng hiểu vì sao hình mờ đi. */
    val qualityNote: String? = null,
    val message: String? = null,
)

data class VideoHandles(val egl: EglBase.Context? = null, val local: VideoTrack? = null, val remote: VideoTrack? = null)

/**
 * Máy trạng thái cuộc gọi 1-1, sống suốt đời app để nhận `call_incoming` mọi lúc app còn chạy.
 * Giao thức theo web client (src/Server/Call/public/call.js), chi tiết trong Docs/API.md mục cuộc gọi:
 *   người gọi: ice → start → (chờ call_accepted) → tạo offer → signal;  người nghe: accept → nhận offer → trả answer.
 * Cuộc gọi đến tới từ HAI đường: SSE (app đang sống) và FCM (app đã tắt, xem data/push/PushHandler). Cả hai đổ vào cùng một bus nên:
 *  - cùng một cuộc gọi đến hai lần thì lần sau bị bỏ (không đổ chuông đôi, không từ chối nhầm vì "đang bận");
 *  - cuộc gọi đã kết thúc rồi mà tin đẩy đến muộn (FCM không đảm bảo thứ tự) thì không đổ chuông lại;
 *  - chuông tự tắt sau [RING_MS] nếu không có gì báo kết thúc (tin đẩy "kết thúc" có thể lạc khi máy mất mạng).
 */
@Singleton
class CallManager @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val repo: CallRepository,
    private val caps: DeviceCaps,
    private val store: SessionStore,
    private val alert: CallAlert,
    private val missed: MissedLedger,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _ui = MutableStateFlow(CallUi())
    val ui: StateFlow<CallUi> = _ui.asStateFlow()
    private val _video = MutableStateFlow(VideoHandles())
    val video: StateFlow<VideoHandles> = _video.asStateFlow()

    private val lock = Mutex()
    private var engine: CallEngine? = null
    private var controller: QualityController? = null
    private var caller = false
    private var pingJob: Job? = null
    private var dropJob: Job? = null
    private var ringJob: Job? = null
    private val finished = RecentKeys(ttlMs = 10 * 60_000L)
    private var mediaJobs: Job? = null
    private var savedAudioMode = AudioManager.MODE_NORMAL
    private var savedSpeaker = false
    private val audio get() = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** UNDISPATCHED: đăng ký nghe bus ngay trong onCreate của Application, trước khi FCM kịp đẩy sự kiện vào (bus không phát lại cho người nghe đến sau). */
    fun start() { scope.launch(start = CoroutineStart.UNDISPATCHED) { repo.events.collect { runCatching { handle(it) } } } }

    // ---- hành động từ UI (UI đã xin quyền CAMERA/RECORD_AUDIO trước khi gọi) ----

    suspend fun startCall(cid: String, kind: CallKind, peer: String) = lock.withLock {
        if (_ui.value.phase != CallPhase.Idle && _ui.value.phase != CallPhase.Ended) return@withLock
        caller = true
        _ui.value = CallUi(phase = CallPhase.Outgoing, conversationId = cid, kind = kind, peer = peer, speakerOn = kind == CallKind.Video)
        try {
            prepare(kind)
            val id = repo.start(cid, kind)
            _ui.update { it.copy(callId = id) }
        } catch (e: Exception) {
            finish(describe(e))
        }
    }

    suspend fun accept() = lock.withLock {
        val s = _ui.value
        val id = s.callId ?: return@withLock
        if (s.phase != CallPhase.Incoming) return@withLock
        caller = false
        ringJob?.cancel()
        alert.stop()
        _ui.update { it.copy(phase = CallPhase.Connecting, speakerOn = it.kind == CallKind.Video) }
        try {
            prepare(s.kind)
            repo.accept(id)
        } catch (e: Exception) {
            runCatching { repo.decline(id) }
            finish(describe(e))
        }
    }

    suspend fun decline() {
        val id = _ui.value.callId ?: return
        runCatching { repo.decline(id) }
        finish(null, silent = true)
    }

    /** Cúp máy ở mọi giai đoạn (huỷ khi đang đổ chuông, kết thúc khi đang nói). */
    suspend fun hangUp() {
        val id = _ui.value.callId
        if (id != null) runCatching { repo.end(id) }
        finish(null)
    }

    fun dismissEnded() { if (_ui.value.phase == CallPhase.Ended) _ui.value = CallUi() }

    fun setMic(muted: Boolean) { engine?.setMicMuted(muted); _ui.update { it.copy(micMuted = muted) } }
    fun setCamera(on: Boolean) { engine?.setCameraOn(on); _ui.update { it.copy(cameraOn = on) } }
    fun setSpeaker(on: Boolean) { runCatching { audio.isSpeakerphoneOn = on }; _ui.update { it.copy(speakerOn = on) } }
    fun switchCamera() { engine?.switchCamera { } }

    // ---- sự kiện từ server ----

    private suspend fun handle(e: CallEvent) = lock.withLock {
        val cur = _ui.value
        // tin "kết thúc / đã có máy khác nghe" có thể đến TRƯỚC tin "cuộc gọi đến" (FCM không đảm bảo thứ tự): nhớ để khỏi đổ chuông cuộc gọi đã chết
        when (e) { is CallEvent.Ended -> finished.mark(e.callId); is CallEvent.Taken -> e.callId?.let { finished.mark(it) }; else -> Unit }
        when (e) {
            is CallEvent.Incoming -> when {
                e.call.id == cur.callId || finished.has(e.call.id) -> Unit // đã có hoặc đã kết thúc (cùng cuộc gọi đến từ SSE lẫn FCM)
                cur.phase == CallPhase.Idle || cur.phase == CallPhase.Ended -> onIncoming(e.call)
                else -> runCatching { repo.decline(e.call.id, busy = true) }
            }
            is CallEvent.Accepted -> if (caller && e.callId == cur.callId) {
                _ui.update { it.copy(phase = CallPhase.Connecting) }
                val offer = engine?.createOffer() ?: return@withLock
                repo.signal(e.callId, offer)
            }
            is CallEvent.Signal -> if (e.callId == cur.callId) {
                when (val s = e.signal) {
                    is CallSignal.Candidate -> engine?.addRemoteCandidate(s)
                    is CallSignal.Description ->
                        if (s.type == "offer") repo.signal(e.callId, engine?.acceptOffer(s) ?: return@withLock)
                        else engine?.applyAnswer(s)
                }
            }
            is CallEvent.Ended -> if (e.callId == cur.callId) {
                if (cur.phase == CallPhase.Incoming && e.reason != "declined" && missed.first(cur.conversationId.orEmpty())) alert.missed(cur.peer, cur.kind == CallKind.Video)
                finish(endedText(e.reason, wasRinging = cur.phase == CallPhase.Outgoing))
            }
            is CallEvent.Taken -> if (cur.phase == CallPhase.Incoming && (e.callId == null || e.callId == cur.callId)) finish(null, silent = true)
            is CallEvent.PeerSuspended -> if (cur.phase == CallPhase.Active) _ui.update { it.copy(reconnecting = true) }
            is CallEvent.PeerResumed -> _ui.update { it.copy(reconnecting = false) }
        }
        Unit
    }

    private fun onIncoming(c: IncomingCall) {
        _ui.value = CallUi(phase = CallPhase.Incoming, callId = c.id, conversationId = c.conversationId, kind = c.kind, peer = c.from)
        alert.start(c.id, c.from, c.kind == CallKind.Video)
        ringJob?.cancel()
        ringJob = scope.launch {
            delay(RING_MS)
            lock.withLock {
                val s = _ui.value
                if (s.phase == CallPhase.Incoming && s.callId == c.id) { finished.mark(c.id); finish(null, silent = true) }
            }
        }
    }

    // ---- dựng engine ----

    private suspend fun prepare(kind: CallKind) {
        // Dịch vụ foreground trước khi mở micro/camera, để thoát app giữa cuộc gọi không mất tiếng
        CallForegroundService.start(ctx, _ui.value.peer, kind == CallKind.Video)
        val ice = repo.ice()
        val front = true
        val maxH = store.callMaxHeightFlow.first()
        val hd = store.hdOnMeteredFlow.first()
        val ctl = if (kind == CallKind.Video) QualityController(caps.snapshot(front), CallPolicy(hd, maxH.toUInt())) else null
        controller = ctl
        val eng = CallEngine(
            ctx, kind, ice, front, scope,
            onCandidate = { c -> scope.launch { runCatching { _ui.value.callId?.let { repo.signal(it, c) } } } },
            onLink = { s -> scope.launch { onLink(s) } },
        )
        engine = eng
        savedAudioMode = audio.mode
        savedSpeaker = audio.isSpeakerphoneOn
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        setSpeaker(_ui.value.speakerOn)
        eng.startMedia(ctl?.current())
        _video.value = VideoHandles(eng.egl.eglBaseContext, eng.localVideo.value, null)
        mediaJobs?.cancel()
        mediaJobs = scope.launch { eng.remoteVideo.collect { r -> _video.update { it.copy(remote = r) } } }
    }

    private suspend fun onLink(s: LinkState) = lock.withLock {
        val eng = engine ?: return@withLock
        when (s) {
            LinkState.Connected -> {
                dropJob?.cancel()
                _ui.update { it.copy(phase = CallPhase.Active, startedAt = it.startedAt ?: System.currentTimeMillis(), reconnecting = false) }
                startPing()
                startQuality(eng)
            }
            LinkState.Disconnected -> {
                _ui.update { it.copy(reconnecting = true) }
                dropJob?.cancel()
                dropJob = scope.launch { delay(10_000); hangUp() } // ICE thường tự lành trong vài giây; quá 10 giây thì cúp
            }
            LinkState.Failed -> finish("Mất kết nối")
            else -> Unit
        }
    }

    private fun startPing() {
        if (pingJob?.isActive == true) return
        val id = _ui.value.callId ?: return
        pingJob = scope.launch {
            val every = runCatching { repo.ice().pingEveryMs }.getOrDefault(15_000L).coerceIn(5_000L, 30_000L)
            while (isActive) { runCatching { repo.ping(id) }; delay(every) }
        }
    }

    private fun startQuality(eng: CallEngine) {
        var tick = 0
        eng.startStats(1000) { ls ->
            _ui.update { it.copy(rttMs = ls.rttMs, quality = describe(ls)) }
            if (++tick % 5 == 0) controller?.setCaps(caps.snapshot(true))
            controller?.onSample(System.currentTimeMillis(), CallSample(ls.rttMs.toUInt(), ls.lossPermille.toUInt(), ls.availOutKbps.toUInt(), ls.cpuLimited))?.let { plan ->
                eng.applyPlan(plan)
                _ui.update { it.copy(qualityNote = note(plan)) }
            }
            // âm thanh luôn được ưu tiên: hạ bitrate Opus khi đường truyền xấu
            if (tick % 3 == 0) eng.setAudioBitrate(audioBitrateKbps(ls.availOutKbps.toUInt(), ls.lossPermille.toUInt(), caps.metered()).toInt())
        }
    }

    private fun describe(ls: LinkStats) =
        if (ls.sentHeight > 0) "${ls.sentHeight}p${ls.sentFps} · ${ls.availOutKbps} kbps" else null

    private fun note(p: CallPlan) = when (p.reason) {
        CallReason.BAD_NETWORK, CallReason.NETWORK_COLLAPSED -> "Mạng yếu, đã giảm xuống ${p.height}p"
        CallReason.CPU_LIMITED -> "Máy quá tải, đã giảm xuống ${p.height}p"
        CallReason.DEVICE_CEILING -> "Giới hạn của máy: ${p.height}p"
        CallReason.RECOVERED -> "Mạng tốt hơn, tăng lên ${p.height}p"
        CallReason.START -> null
    }

    // ---- kết thúc ----

    /** Dọn mọi thứ rồi chuyển sang Ended (hiện lý do vài giây) hoặc về Idle nếu [message] null và [silent]. */
    private fun finish(message: String?, silent: Boolean = false) {
        ringJob?.cancel(); ringJob = null
        _ui.value.callId?.let { finished.mark(it) }
        alert.stop()
        CallForegroundService.stop(ctx)
        pingJob?.cancel(); dropJob?.cancel(); mediaJobs?.cancel()
        pingJob = null; dropJob = null; mediaJobs = null
        controller = null
        runCatching { engine?.close() }
        engine = null
        _video.value = VideoHandles()
        runCatching { audio.mode = savedAudioMode; audio.isSpeakerphoneOn = savedSpeaker }
        if (silent || _ui.value.phase == CallPhase.Idle) { _ui.value = CallUi(); return }
        val prev = _ui.value
        _ui.value = prev.copy(phase = CallPhase.Ended, message = message ?: "Cuộc gọi kết thúc", reconnecting = false)
        scope.launch { delay(2500); dismissEnded() }
    }

    private fun endedText(reason: String?, wasRinging: Boolean) = when (reason) {
        "declined" -> "Đã từ chối"
        "busy" -> "Người kia đang bận"
        "no_answer" -> "Không trả lời"
        "cancelled" -> if (wasRinging) "Đã huỷ" else "Cuộc gọi kết thúc"
        else -> "Cuộc gọi kết thúc"
    }

    private companion object { const val RING_MS = 60_000L }

    private fun describe(e: Throwable) = when (e) {
        is HttpError -> when (e.code) { 403 -> "Không gọi được người này"; 409 -> "Đang có cuộc gọi khác"; else -> e.message }
        is NetworkError -> "Không có mạng"
        is SecurityException -> "Thiếu quyền micro hoặc camera"
        else -> "Không bắt đầu được cuộc gọi"
    }
}
