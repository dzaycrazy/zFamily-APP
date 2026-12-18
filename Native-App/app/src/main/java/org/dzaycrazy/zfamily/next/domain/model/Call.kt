package org.dzaycrazy.zfamily.next.domain.model

enum class CallKind { Voice, Video;
    val wire get() = if (this == Video) "video" else "voice"
}

data class IceServer(val urls: List<String>, val username: String?, val credential: String?)

data class IceConfig(val servers: List<IceServer>, val pingEveryMs: Long)

/** Cuộc gọi đến, lấy từ SSE `call_incoming`. */
data class IncomingCall(val id: String, val conversationId: String, val kind: CallKind, val from: String)

/** Tín hiệu SDP/ICE đi qua server (`POST /api/call/signal`, nhận lại bằng SSE `call_signal`). */
sealed interface CallSignal {
    data class Description(val type: String, val sdp: String) : CallSignal   // type = "offer" | "answer"
    data class Candidate(val candidate: String, val sdpMid: String?, val sdpMLineIndex: Int) : CallSignal
}

/** Sự kiện cuộc gọi do SyncManager phát ra từ SSE. */
sealed interface CallEvent {
    data class Incoming(val call: IncomingCall) : CallEvent
    data class Accepted(val callId: String) : CallEvent
    data class Signal(val callId: String, val signal: CallSignal) : CallEvent
    data class Ended(val callId: String, val reason: String?) : CallEvent
    /** Máy khác của chính mình đã nghe: tắt chuông ở máy này. */
    data class Taken(val callId: String?) : CallEvent
    data class PeerSuspended(val callId: String?) : CallEvent
    data class PeerResumed(val callId: String?) : CallEvent
}
