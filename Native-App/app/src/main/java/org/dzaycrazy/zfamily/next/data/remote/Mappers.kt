package org.dzaycrazy.zfamily.next.data.remote

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.CallSignal
import org.dzaycrazy.zfamily.next.domain.model.IceConfig
import org.dzaycrazy.zfamily.next.domain.model.IceServer
import org.dzaycrazy.zfamily.next.domain.model.IncomingCall
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.Msg

fun parseConv(o: JsonObject): Conv? {
    val id = o.str("id") ?: return null
    val last = o.obj("lastMessage")
    var text = last?.str("text").orEmpty()
    if (text.isEmpty() && last != null) {
        text = when {
            last.bool("hasImage") -> "Ảnh"
            last.bool("hasVideo") -> "Video"
            last.bool("hasVoice") -> "Thoại"
            last.bool("hasFile") -> "Tệp"
            else -> ""
        }
    }
    return Conv(
        id = id,
        kind = o.str("type") ?: "dm",
        name = o.str("name") ?: id,
        lastText = text,
        lastActivity = o.lng("lastActivity"),
        unread = o.lng("unreadCount").toInt(),
        pinned = o.lng("pinnedAt") != 0L,
        members = o.arr("members").orEmpty().mapNotNull { m -> (m as? JsonPrimitive)?.contentOrNull ?: (m as? JsonObject)?.str("user") },
    )
}

/** `atts` có thì chỉ vẽ theo `atts`; không thì dạng cũ: `imageId` (một ảnh), `file` (một tệp). Thoại luôn đứng riêng ở `voice`. */
fun parseAtts(o: JsonObject): List<Attachment> {
    val out = ArrayList<Attachment>()
    val atts = o.arr("atts")
    if (atts != null) {
        for (e in atts) {
            val a = e as? JsonObject ?: continue
            val kind = AttKind.of(a.str("k")) ?: continue
            if (kind == AttKind.Voice) continue
            val id = a.str("id") ?: continue
            out.add(Attachment(kind, id, a.str("name").orEmpty(), a.lng("size"), a.str("mime").orEmpty(), a.lng("duration").toInt()))
        }
    } else {
        o.str("imageId")?.takeIf { it.isNotEmpty() }?.let { out.add(Attachment(AttKind.Image, it, mime = o.str("imageMime").orEmpty())) }
        o.obj("file")?.let { f -> f.str("id")?.let { out.add(Attachment(AttKind.File, it, f.str("name").orEmpty(), f.lng("size"), f.str("mime").orEmpty())) } }
    }
    o.obj("voice")?.let { v -> v.str("id")?.let { out.add(Attachment(AttKind.Voice, it, mime = v.str("mime").orEmpty(), durationSec = v.lng("duration").toInt())) } }
    return out
}

fun parseMsg(o: JsonObject): Msg? {
    val id = o.str("id") ?: return null
    return Msg(
        id = id,
        conversationId = o.str("conversationId").orEmpty(),
        from = o.str("from").orEmpty(),
        text = o.str("text").orEmpty(),
        time = o.lng("time"),
        deleted = o.bool("deleted"),
        atts = if (o.bool("deleted")) emptyList() else parseAtts(o),
    )
}

fun parseIce(o: JsonObject): IceConfig {
    val servers = o.arr("iceServers").orEmpty().mapNotNull { e ->
        val s = e as? JsonObject ?: return@mapNotNull null
        val urls = when (val u = s["urls"]) {
            is JsonArray -> u.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonPrimitive -> listOfNotNull(u.contentOrNull)
            else -> emptyList()
        }
        if (urls.isEmpty()) null else IceServer(urls, s.str("username"), s.str("credential"))
    }
    return IceConfig(servers, o.lng("pingEveryMs").takeIf { it > 0 } ?: 15_000L)
}

fun parseIncoming(o: JsonObject): IncomingCall? {
    val c = o.obj("call") ?: return null
    val id = c.str("id") ?: return null
    val cid = c.str("conversationId") ?: return null
    return IncomingCall(id, cid, if (c.str("type") == "video") CallKind.Video else CallKind.Voice, c.str("from").orEmpty())
}

/** `signal` = `{type:"offer"|"answer", payload:{type,sdp}}` hoặc `{type:"candidate", payload:{candidate,sdpMid,sdpMLineIndex}}`. */
fun parseSignal(o: JsonObject?): CallSignal? {
    o ?: return null
    val p = o.obj("payload") ?: return null
    return when (o.str("type")) {
        "offer", "answer" -> {
            val sdp = p.str("sdp") ?: return null
            CallSignal.Description(o.str("type")!!, sdp)
        }
        "candidate" -> {
            val cand = p.str("candidate") ?: return null
            if (cand.isEmpty()) null else CallSignal.Candidate(cand, p.str("sdpMid"), p.lng("sdpMLineIndex").toInt())
        }
        else -> null
    }
}
