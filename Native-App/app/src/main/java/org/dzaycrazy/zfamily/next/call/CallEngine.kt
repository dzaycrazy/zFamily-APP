package org.dzaycrazy.zfamily.next.call

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.CallSignal
import org.dzaycrazy.zfamily.next.domain.model.IceConfig
import org.webrtc.AudioTrack
import org.webrtc.Camera2Capturer
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RTCStatsReport
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import uniffi.zf_uniffi.CallPlan
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

enum class LinkState { New, Connecting, Connected, Disconnected, Failed }

/**
 * Một cuộc gọi 1-1 = một [CallEngine]. Bọc `org.webrtc` (stream-webrtc-android) để phần còn lại của app không đụng tới WebRTC.
 *  - Tín hiệu: engine chỉ tạo/nhận SDP và ICE; việc chuyển qua server là của CallManager.
 *  - Thích ứng chất lượng: [applyPlan] nhận kế hoạch từ lõi Rust (độ phân giải, fps, bitrate) và áp vào camera + RtpSender.
 *  - Vòng đo `getStats` mỗi giây chạy ở [startStats], kết quả đưa ra [stats].
 * Chưa chạy thử trên máy: các tên API lấy theo org.webrtc (M125+) và có thể lệch một chút so với bản đóng gói thật.
 */
class CallEngine(
    private val ctx: Context,
    private val kind: CallKind,
    private val ice: IceConfig,
    private val frontCamera: Boolean,
    private val scope: CoroutineScope,
    private val onCandidate: (CallSignal.Candidate) -> Unit,
    private val onLink: (LinkState) -> Unit,
) {
    companion object {
        @Volatile private var initialized = false
        private fun ensureInit(ctx: Context) {
            if (!initialized) {
                synchronized(this) {
                    if (!initialized) {
                        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(ctx.applicationContext).createInitializationOptions())
                        initialized = true
                    }
                }
            }
        }
    }

    val egl: EglBase = EglBase.create()
    private val _remote = MutableStateFlow<VideoTrack?>(null)
    private val _local = MutableStateFlow<VideoTrack?>(null)
    private val _stats = MutableStateFlow(LinkStats())
    val remoteVideo: StateFlow<VideoTrack?> = _remote.asStateFlow()
    val localVideo: StateFlow<VideoTrack?> = _local.asStateFlow()
    val stats: StateFlow<LinkStats> = _stats.asStateFlow()

    private val adm: JavaAudioDeviceModule
    private var factory: PeerConnectionFactory
    private var pc: PeerConnection
    private var audioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var capturer: CameraVideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private var videoSender: RtpSender? = null
    private var audioSender: RtpSender? = null
    private var statsJob: Job? = null
    private var front = frontCamera
    private var captureW = 0
    private var captureH = 0
    private var captureFps = 0

    private val pendingCandidates = ArrayList<IceCandidate>()
    private var remoteSet = false
    @Volatile private var closed = false

    private val observer = object : PeerConnection.Observer {
        override fun onIceCandidate(c: IceCandidate) { if (!closed) onCandidate(CallSignal.Candidate(c.sdp, c.sdpMid, c.sdpMLineIndex)) }
        override fun onConnectionChange(s: PeerConnection.PeerConnectionState) {
            onLink(
                when (s) {
                    PeerConnection.PeerConnectionState.NEW -> LinkState.New
                    PeerConnection.PeerConnectionState.CONNECTING -> LinkState.Connecting
                    PeerConnection.PeerConnectionState.CONNECTED -> LinkState.Connected
                    PeerConnection.PeerConnectionState.DISCONNECTED -> LinkState.Disconnected
                    PeerConnection.PeerConnectionState.FAILED -> LinkState.Failed
                    PeerConnection.PeerConnectionState.CLOSED -> LinkState.Failed
                },
            )
        }
        override fun onTrack(t: RtpTransceiver) { (t.receiver.track() as? VideoTrack)?.let { _remote.value = it } }
        override fun onSignalingChange(s: PeerConnection.SignalingState) {}
        override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {}
        override fun onIceConnectionReceivingChange(b: Boolean) {}
        override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
        override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
        override fun onAddStream(s: MediaStream) {}
        override fun onRemoveStream(s: MediaStream) {}
        override fun onDataChannel(d: DataChannel) {}
        override fun onRenegotiationNeeded() {}
        override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {}
    }

    init {
        ensureInit(ctx)
        adm = JavaAudioDeviceModule.builder(ctx.applicationContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()

        val servers = ice.servers.map { s ->
            PeerConnection.IceServer.builder(s.urls).apply {
                s.username?.let { setUsername(it) }
                s.credential?.let { setPassword(it) }
            }.createIceServer()
        }
        val cfg = PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        pc = factory.createPeerConnection(cfg, observer) ?: error("Không tạo được PeerConnection")
    }

    /** Mở mic (và camera nếu gọi video). Cần quyền RECORD_AUDIO/CAMERA đã cấp trước. Ném lỗi nếu camera không mở được. */
    fun startMedia(initial: CallPlan?) {
        val streamIds = listOf("zf")
        audioTrack = factory.createAudioTrack("a0", factory.createAudioSource(MediaConstraints()))
        audioSender = pc.addTrack(audioTrack, streamIds)

        if (kind == CallKind.Video) {
            val enumerator = Camera2Enumerator(ctx)
            val name = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) == front }
                ?: enumerator.deviceNames.firstOrNull() ?: error("Máy không có camera")
            helper = SurfaceTextureHelper.create("zf-capture", egl.eglBaseContext)
            videoSource = factory.createVideoSource(false)
            capturer = Camera2Capturer(ctx, name, null).also { it.initialize(helper, ctx, videoSource!!.capturerObserver) }
            videoTrack = factory.createVideoTrack("v0", videoSource)
            videoSender = pc.addTrack(videoTrack, streamIds)
            _local.value = videoTrack
            val p = initial
            val (w, h, fps) = if (p != null) Triple(p.width.toInt(), p.height.toInt(), p.fps.toInt()) else Triple(1280, 720, 30)
            startCapture(w, h, fps)
            if (p != null) setSenderLimits(p, h)
        }
    }

    // ---- SDP / ICE ----

    suspend fun createOffer(): CallSignal.Description {
        val offer = sdp { o -> pc.createOffer(o, MediaConstraints()) }
        setLocal(offer)
        return CallSignal.Description("offer", offer.description)
    }

    suspend fun acceptOffer(offer: CallSignal.Description): CallSignal.Description {
        setRemote(SessionDescription(SessionDescription.Type.OFFER, offer.sdp))
        val answer = sdp { o -> pc.createAnswer(o, MediaConstraints()) }
        setLocal(answer)
        return CallSignal.Description("answer", answer.description)
    }

    suspend fun applyAnswer(answer: CallSignal.Description) = setRemote(SessionDescription(SessionDescription.Type.ANSWER, answer.sdp))

    fun addRemoteCandidate(c: CallSignal.Candidate) {
        val ic = IceCandidate(c.sdpMid, c.sdpMLineIndex, c.candidate)
        // Ứng viên tới trước khi có mô tả từ xa thì xếp hàng (giống web client)
        val now = synchronized(pendingCandidates) { if (!remoteSet) { pendingCandidates.add(ic); false } else true }
        if (now) pc.addIceCandidate(ic)
    }

    private suspend fun setLocal(d: SessionDescription) = suspendCancellableCoroutine<Unit> { k ->
        pc.setLocalDescription(object : SimpleSdp() {
            override fun onSetSuccess() = k.resume(Unit)
            override fun onSetFailure(e: String?) = k.resumeWithException(IllegalStateException("setLocal: $e"))
        }, d)
    }

    private suspend fun setRemote(d: SessionDescription) {
        suspendCancellableCoroutine<Unit> { k ->
            pc.setRemoteDescription(object : SimpleSdp() {
                override fun onSetSuccess() = k.resume(Unit)
                override fun onSetFailure(e: String?) = k.resumeWithException(IllegalStateException("setRemote: $e"))
            }, d)
        }
        val flush = synchronized(pendingCandidates) { remoteSet = true; pendingCandidates.toList().also { pendingCandidates.clear() } }
        flush.forEach { pc.addIceCandidate(it) }
    }

    private suspend fun sdp(create: (SdpObserver) -> Unit): SessionDescription = suspendCancellableCoroutine { k ->
        create(object : SimpleSdp() {
            override fun onCreateSuccess(d: SessionDescription) = k.resume(d)
            override fun onCreateFailure(e: String?) = k.resumeWithException(IllegalStateException("create: $e"))
        })
    }

    private abstract class SimpleSdp : SdpObserver {
        override fun onCreateSuccess(d: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(e: String?) {}
        override fun onSetFailure(e: String?) {}
    }

    // ---- điều khiển ----

    fun setMicMuted(m: Boolean) { audioTrack?.setEnabled(!m) }
    fun setCameraOn(on: Boolean) { videoTrack?.setEnabled(on) }

    fun switchCamera(done: (Boolean) -> Unit) {
        val c = capturer ?: return done(false)
        c.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFront: Boolean) { front = isFront; done(isFront) }
            override fun onCameraSwitchError(e: String?) { done(front) }
        })
    }

    // ---- thích ứng chất lượng ----

    private fun startCapture(w: Int, h: Int, fps: Int) {
        val c = capturer ?: return
        val (cw, ch, cf) = pickFormat(w, h, fps)
        if (captureW == 0) c.startCapture(cw, ch, cf) else if (cw != captureW || ch != captureH || cf != captureFps) c.changeCaptureFormat(cw, ch, cf)
        captureW = cw; captureH = ch; captureFps = cf
    }

    /** Định dạng camera gần nhất với (w, h, fps) mong muốn; ưu tiên không thấp hơn chiều cao yêu cầu. */
    private fun pickFormat(w: Int, h: Int, fps: Int): Triple<Int, Int, Int> {
        val enumerator = Camera2Enumerator(ctx)
        val name = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) == front } ?: return Triple(w, h, fps)
        val formats = enumerator.getSupportedFormats(name).orEmpty()
        if (formats.isEmpty()) return Triple(w, h, fps)
        val best = formats.minByOrNull { f ->
            val under = if (f.height < h) 1_000_000 else 0 // thấp hơn mong muốn bị phạt nặng
            under + kotlin.math.abs(f.height - h) * 10 + kotlin.math.abs(f.width - w)
        }!!
        val maxFps = best.framerate.max / 1000
        return Triple(best.width, best.height, minOf(fps, maxFps).coerceAtLeast(1))
    }

    /** Áp kế hoạch từ lõi Rust: đổi khung camera, rồi đặt trần bitrate/fps và hệ số thu nhỏ trên bộ mã hoá. */
    fun applyPlan(p: CallPlan) {
        if (kind != CallKind.Video || closed) return
        startCapture(p.width.toInt(), p.height.toInt(), p.fps.toInt())
        setSenderLimits(p, p.height.toInt())
    }

    private fun setSenderLimits(p: CallPlan, targetH: Int) {
        val s = videoSender ?: return
        val params = s.parameters
        val scale = if (captureH > 0 && targetH > 0) maxOf(1.0, captureH.toDouble() / targetH) else 1.0
        for (e in params.encodings) {
            e.maxBitrateBps = p.maxBitrateKbps.toInt() * 1000
            e.maxFramerate = p.fps.toInt()
            e.scaleResolutionDownBy = scale
        }
        s.setParameters(params)
    }

    fun setAudioBitrate(kbps: Int) {
        val s = audioSender ?: return
        val params = s.parameters
        for (e in params.encodings) e.maxBitrateBps = kbps * 1000
        s.setParameters(params)
    }

    // ---- đo đạc ----

    /** Gọi [onSample] mỗi [everyMs] ms với số liệu mới. */
    fun startStats(everyMs: Long, onSample: (LinkStats) -> Unit) {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive && !closed) {
                delay(everyMs)
                val ls = collectStats()
                _stats.value = ls
                onSample(ls)
            }
        }
    }

    private suspend fun collectStats(): LinkStats {
        val done = CompletableDeferred<LinkStats>()
        pc.getStats { report: RTCStatsReport ->
            val flat = report.statsMap.values.map { st -> st.members.toMutableMap<String, Any?>().also { it["type"] = st.type } }
            done.complete(StatsParser.parse(flat))
        }
        return done.await()
    }

    fun close() {
        if (closed) return
        closed = true
        statsJob?.cancel()
        runCatching { capturer?.stopCapture() }
        capturer?.dispose()
        videoTrack?.dispose()
        videoSource?.dispose()
        helper?.dispose()
        audioTrack?.dispose()
        runCatching { pc.close() }
        pc.dispose()
        factory.dispose()
        adm.release() // phải sau khi factory đã huỷ
        egl.release()
        _remote.value = null
        _local.value = null
    }
}
