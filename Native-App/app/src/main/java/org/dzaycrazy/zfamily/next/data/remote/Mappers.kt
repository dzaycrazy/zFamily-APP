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
import org.dzaycrazy.zfamily.next.domain.model.Device
import org.dzaycrazy.zfamily.next.domain.model.DeviceText
import org.dzaycrazy.zfamily.next.domain.model.Person
import org.dzaycrazy.zfamily.next.domain.model.Profile
import org.dzaycrazy.zfamily.next.domain.model.Relation
import org.dzaycrazy.zfamily.next.domain.model.UserProfile
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.MsgExtra

fun parseConv(o: JsonObject): Conv? {
    val id = o.str("id") ?: return null
    val last = o.obj("lastMessage")
    return Conv(
        id = id,
        kind = o.str("type") ?: "dm",
        name = o.str("name") ?: id,
        lastText = last?.let(::previewText).orEmpty(),
        lastActivity = o.lng("lastActivity"),
        unread = o.lng("unreadCount").toInt(),
        pinned = o.lng("pinnedAt") != 0L,
        members = o.arr("members").orEmpty().mapNotNull { m -> (m as? JsonPrimitive)?.contentOrNull ?: (m as? JsonObject)?.str("user") },
        lastFrom = last?.str("from").orEmpty(),
        lastExtra = last?.let(::previewExtra),
        avatarUrl = o.str("avatarUrl").orEmpty(),
    )
}

/** v1.0.0.92: chữ xem trước khi tin cuối là chữ hoặc đính kèm, thứ tự như `convPreviewHtml` của web. */
private fun previewText(l: JsonObject): String = when {
    l.bool("deleted") -> "Tin nhắn đã bị gỡ"
    l.bool("expired") -> "Ảnh đã được xem và biến mất"
    l.lng("attCount") > 1 -> "${l.lng("attCount")} đính kèm"
    l.bool("hasVideo") && !l.bool("hasImage") -> "Video"
    l.bool("hasImage") -> "Hình ảnh"
    l.bool("hasFile") -> "Tệp tin"
    l.bool("hasVoice") -> "Tin nhắn thoại"
    else -> l.str("text").orEmpty()
}

/** Danh sách đoạn chat chỉ có bản tóm tắt của tin cuối: cờ `card`/`contact`/`sticker`, `location` là kiểu chia sẻ. */
private fun previewExtra(l: JsonObject): MsgExtra? {
    l.obj("officialTitle")?.let { return MsgExtra.Official(false, it.str("vi").orEmpty()) }
    l.obj("system")?.let { return parseSystem(it) }
    l.obj("call")?.let { return parseCallLog(it) }
    l.str("location")?.let { return MsgExtra.Location(0.0, 0.0, it == "live") }
    if (l.bool("card")) return MsgExtra.Card("", "")
    if (l.bool("contact")) return MsgExtra.Contact("")
    if (l.bool("sticker")) return MsgExtra.Sticker("", "")
    l.obj("groupCall")?.let { return parseGroupCall(it) }
    return null
}

/** Trường riêng của một tin đầy đủ; tin thường trả null. */
fun parseExtra(o: JsonObject): MsgExtra? {
    o.obj("official")?.let { return MsgExtra.Official(it.str("kind") == "update", it.obj("title")?.str("vi").orEmpty()) }
    o.obj("system")?.let { return parseSystem(it) }
    o.obj("call")?.let { return parseCallLog(it) }
    o.obj("groupCall")?.let { return parseGroupCall(it) }
    o.obj("sticker")?.let { s -> s.str("id")?.let { return MsgExtra.Sticker(s.str("pack").orEmpty(), it) } }
    o.obj("card")?.let { return MsgExtra.Card(it.str("title").orEmpty(), it.str("text").orEmpty()) }
    o.obj("contact")?.str("user")?.let { return MsgExtra.Contact(it) }
    o.obj("location")?.let { l ->
        val lat = l.dbl("lat")
        val lon = l.dbl("lon")
        if (lat != null && lon != null) return MsgExtra.Location(lat, lon, l.str("kind") == "live", l.str("status") == "ended", l.lng("expiresAt"))
    }
    return null
}

private fun parseSystem(s: JsonObject) = MsgExtra.SystemEvent(
    kind = s.str("kind").orEmpty(),
    name = s.str("name") ?: s.str("nickname").orEmpty(),
    targets = s.arr("targets")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: listOfNotNull(s.str("target")),
    seconds = s.lng("seconds"),
    auto = s.bool("auto"),
)

private fun parseCallLog(c: JsonObject) = MsgExtra.CallLog(c.str("type") == "video", c.str("status").orEmpty(), c.lng("duration").toInt())

private fun parseGroupCall(g: JsonObject) = MsgExtra.GroupCall(g.str("type") == "video", g.str("status") == "ended")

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
    val deleted = o.bool("deleted")
    return Msg(
        id = id,
        conversationId = o.str("conversationId").orEmpty(),
        from = o.str("from").orEmpty(),
        text = o.str("text").orEmpty(),
        time = o.lng("time"),
        deleted = deleted,
        atts = if (deleted) emptyList() else parseAtts(o),
        extra = if (deleted) null else parseExtra(o),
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

/** Một phần tử của `devices` trong `GET /api/account/sessions`. [now] = giờ server lúc trả lời. */
fun parseDevice(o: JsonObject, now: Long): Device? {
    val id = o.str("id")?.takeIf { it.isNotEmpty() } ?: return null
    val dev = o.obj("dev")
    val geo = o.obj("geo")
    val seen = o.lng("seen")
    return Device(
        id = id,
        current = o.bool("current"),
        app = o.bool("app"),
        model = dev?.str("model").orEmpty(),
        os = dev?.str("os").orEmpty(),
        run = dev?.str("run").orEmpty(),
        ip = o.str("ip").orEmpty(),
        place = DeviceText.place(geo?.str("city").orEmpty(), geo?.str("state").orEmpty(), geo?.str("cc").orEmpty()),
        idleMs = if (seen > 0 && now > 0) (now - seen).coerceAtLeast(0) else -1,
    )
}

/** `GET /api/account/me`. Thiếu `user` thì coi như không đọc được. */
fun parseProfile(o: JsonObject): Profile? {
    val user = o.str("user")?.takeIf { it.isNotEmpty() } ?: return null
    return Profile(
        user = user,
        displayName = o.str("displayName").orEmpty(),
        avatar = o.str("avatar").orEmpty(),
        banner = o.str("banner").orEmpty(),
        bannerColor = o.str("bannerColor").orEmpty(),
        bio = o.str("bio").orEmpty(),
        pronouns = o.str("pronouns").orEmpty(),
        email = o.str("email").orEmpty(),
    )
}

/** `profile` trong `GET /api/profile/<user>`. Thiếu `user` thì coi như không đọc được. */
fun parseUserProfile(o: JsonObject): UserProfile? {
    val user = o.str("user")?.takeIf { it.isNotEmpty() } ?: return null
    return UserProfile(
        user = user,
        displayName = o.str("displayName").orEmpty(),
        avatar = o.str("avatar").orEmpty(),
        banner = o.str("banner").orEmpty(),
        bannerColor = o.str("bannerColor").orEmpty(),
        bio = o.str("bio").orEmpty(),
        pronouns = o.str("pronouns").orEmpty(),
        createdAt = o.lng("createdAt"),
        friendCount = o.lng("friendCount").toInt(),
        isMe = o.bool("isMe"),
        relation = Relation.of(o.str("relation")),
        blockedByMe = o.bool("blockedByMe"),
        blockedMe = o.bool("blockedMe"),
        statusText = o.obj("status")?.str("text").orEmpty(),
    )
}

/**
 * Một người ở bốn nơi có hình dạng gần giống nhau: tìm (`status`), gợi ý (`mutual`, `displayName`), bạn bè và lời mời (chỉ `user`, `avatar`).
 * [relation] truyền vào khi nơi đó mặc định biết quan hệ (bạn bè = Friends, lời mời đến = PendingIn...).
 */
fun parsePerson(o: JsonObject, relation: Relation? = null): Person? {
    val user = o.str("user") ?: return null
    return Person(
        user = user,
        avatar = o.str("avatar").orEmpty(),
        displayName = o.str("displayName").orEmpty(),
        relation = relation ?: Relation.of(o.str("status")),
        mutual = o.lng("mutual").toInt(),
    )
}

fun parsePeople(a: JsonArray?, relation: Relation? = null): List<Person> =
    a.orEmpty().mapNotNull { (it as? JsonObject)?.let { o -> parsePerson(o, relation) } }
