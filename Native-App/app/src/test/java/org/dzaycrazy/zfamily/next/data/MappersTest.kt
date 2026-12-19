package org.dzaycrazy.zfamily.next.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.dzaycrazy.zfamily.next.data.remote.parseConv
import org.dzaycrazy.zfamily.next.data.remote.parseDevice
import org.dzaycrazy.zfamily.next.data.remote.parseIce
import org.dzaycrazy.zfamily.next.data.remote.parseIncoming
import org.dzaycrazy.zfamily.next.data.remote.parseMsg
import org.dzaycrazy.zfamily.next.data.remote.parseProfile
import org.dzaycrazy.zfamily.next.data.remote.parsePeople
import org.dzaycrazy.zfamily.next.data.remote.parseUserProfile
import org.dzaycrazy.zfamily.next.data.remote.parseSignal
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.label
import org.dzaycrazy.zfamily.next.domain.model.CallSignal
import org.dzaycrazy.zfamily.next.domain.model.Relation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject
private fun arr(s: String) = Json.parseToJsonElement(s).jsonArray

class MappersTest {
    @Test
    fun conversationFromServerShape() {
        val c = parseConv(obj("""{"id":"dm:a:b","type":"dm","name":"bob","lastMessage":{"text":"","hasImage":true},"lastActivity":123,"unreadCount":2,"pinnedAt":0}"""))!!
        assertEquals("dm:a:b", c.id)
        assertEquals("Ảnh", c.lastText)
        assertEquals(2, c.unread)
        assertTrue(!c.pinned && !c.readOnly && c.callable)
        assertTrue(parseConv(obj("""{"type":"official","id":"zf:a"}"""))!!.readOnly)
        assertTrue(!parseConv(obj("""{"type":"group","id":"g1"}"""))!!.callable)
        assertNull(parseConv(obj("""{"type":"dm"}""")))
    }

    @Test
    fun messageFromServerShape() {
        val m = parseMsg(obj("""{"id":"m1","conversationId":"c","from":"bob","text":"chào","time":5,"deleted":false}"""))!!
        assertEquals("chào", m.text)
        assertNull(m.attachment)
        assertEquals("Ảnh", parseMsg(obj("""{"id":"m2","imageId":"x","text":""}"""))!!.attachment)
        assertEquals("Video", parseMsg(obj("""{"id":"m3","atts":[{"k":"video","id":"v"}]}"""))!!.attachment)
        assertEquals("Tệp", parseMsg(obj("""{"id":"m4","file":{"id":"f"}}"""))!!.attachment)
        assertTrue(parseMsg(obj("""{"id":"m5","deleted":true}"""))!!.deleted)
    }

    @Test
    fun attachmentShapes() {
        val one = parseMsg(obj("""{"id":"a","imageId":"i1","imageMime":"image/gif"}"""))!!.atts
        assertEquals(listOf(Attachment(AttKind.Image, "i1", mime = "image/gif")), one)
        assertTrue(one[0].isGif)
        val f = parseMsg(obj("""{"id":"b","file":{"id":"f1","name":"a.pdf","size":2048,"mime":"application/pdf"}}"""))!!.atts
        assertEquals(Attachment(AttKind.File, "f1", "a.pdf", 2048, "application/pdf"), f[0])
        val mix = parseMsg(obj("""{"id":"c","imageId":"IGNORED","atts":[{"k":"img","id":"i2","mime":"image/jpeg"},{"k":"video","id":"v1","name":"c.mp4","size":9,"mime":"video/mp4","duration":42},{"k":"lạ","id":"x"},{"k":"file"}]}"""))!!.atts
        assertEquals(listOf("i2", "v1"), mix.map { it.id })        // atts thắng imageId; món lạ/thiếu id bị bỏ
        assertEquals(42, mix[1].durationSec)
        assertEquals("2 tệp đính kèm", mix.label())
        val v = parseMsg(obj("""{"id":"d","voice":{"id":"s1","duration":7}}"""))!!
        assertEquals(Attachment(AttKind.Voice, "s1", durationSec = 7), v.atts[0])
        assertEquals("Thoại", v.attachment)
        assertTrue(parseMsg(obj("""{"id":"e","deleted":true,"imageId":"i"}"""))!!.atts.isEmpty())
    }

    @Test
    fun conversationMembers() {
        assertEquals(listOf("a", "b"), parseConv(obj("""{"id":"x","members":["a","b"]}"""))!!.members)
        assertEquals(listOf("a", "b"), parseConv(obj("""{"id":"x","members":[{"user":"a"},{"user":"b"},{}]}"""))!!.members)
        assertTrue(parseConv(obj("""{"id":"x"}"""))!!.members.isEmpty())
    }

    @Test
    fun iceServersAcceptStringOrArrayUrls() {
        val c = parseIce(obj("""{"ok":true,"iceServers":[{"urls":["stun:a:1","stun:b:2"]},{"urls":"turn:t:3","username":"u","credential":"p"},{"urls":[]}],"pingEveryMs":20000}"""))
        assertEquals(2, c.servers.size)
        assertEquals(listOf("stun:a:1", "stun:b:2"), c.servers[0].urls)
        assertEquals("u", c.servers[1].username)
        assertEquals(20000L, c.pingEveryMs)
        assertEquals(15000L, parseIce(obj("""{"iceServers":[]}""")).pingEveryMs)
    }

    @Test
    fun callSignalsFollowWebClientShape() {
        val offer = parseSignal(obj("""{"type":"offer","payload":{"type":"offer","sdp":"v=0"}}"""))
        assertEquals(CallSignal.Description("offer", "v=0"), offer)
        val cand = parseSignal(obj("""{"type":"candidate","payload":{"candidate":"candidate:1 1 udp","sdpMid":"0","sdpMLineIndex":0}}"""))
        assertEquals(CallSignal.Candidate("candidate:1 1 udp", "0", 0), cand)
        assertNull(parseSignal(obj("""{"type":"candidate","payload":{"candidate":""}}""")))   // dấu hiệu hết ứng viên
        assertNull(parseSignal(obj("""{"type":"lạ","payload":{}}""")))
        assertNull(parseSignal(null))
    }

    @Test
    fun incomingCall() {
        val c = parseIncoming(obj("""{"type":"call_incoming","call":{"id":"k1","conversationId":"dm:a:b","type":"video","from":"bob"}}"""))!!
        assertEquals(CallKind.Video, c.kind)
        assertEquals("bob", c.from)
        assertNull(parseIncoming(obj("""{"type":"call_incoming"}""")))
    }
    @Test
    fun deviceFromSessionsShape() {
        val d = parseDevice(
            obj("""{"id":"0123456789abcdef","current":true,"app":true,"remember":false,"ip":"1.2.3.4","geo":{"city":"Hà Nội","state":"Hà Nội","cc":"VN"},"seen":1000000,"dev":{"model":"Pixel 8","os":"Android 15","run":"zFamily app"}}"""),
            now = 1_300_000,
        )!!
        assertEquals("Pixel 8", d.model)
        assertEquals("Hà Nội", d.place)
        assertEquals(300_000L, d.idleMs)
        assertTrue(d.current && d.app)
    }

    @Test
    fun deviceWithoutSeenOrGeoStillParses() {
        val d = parseDevice(obj("""{"id":"abc","dev":{}}"""), now = 5)!!
        assertEquals(-1L, d.idleMs)
        assertEquals("", d.place)
        assertTrue(!d.current && !d.app)
        assertNull(parseDevice(obj("""{"current":true}"""), now = 5))
        assertEquals(0L, parseDevice(obj("""{"id":"a","seen":9000}"""), now = 5000)!!.idleMs)
    }

    @Test
    fun profileFromMeShape() {
        val p = parseProfile(obj("""{"ok":true,"user":"zay","email":"a@b.c","avatar":"/api/account/media/avatar/zay?v=1","banner":"","bannerColor":"#112233","bio":"xin chào","displayName":"Zay","pronouns":"he/him"}"""))!!
        assertEquals("zay", p.user)
        assertEquals("Zay", p.displayName)
        assertEquals("#112233", p.bannerColor)
        assertEquals("", p.banner)
        assertNull(parseProfile(obj("""{"ok":true}""")))
        assertEquals("", parseProfile(obj("""{"user":"a"}"""))!!.bio)
    }

    @Test
    fun userProfileFromProfileEndpointShape() {
        val p = parseUserProfile(obj("""{"user":"lan","displayName":"Lan","avatar":"/a?v=2","banner":"","bannerColor":"#010203","bio":"hi","pronouns":"she/her","createdAt":1773532800000,"friendCount":7,"isMe":false,"relation":"pending_in","blockedByMe":true,"blockedMe":false,"status":{"id":"s1","text":"đang học","music":null}}"""))!!
        assertEquals("lan", p.user)
        assertEquals(7, p.friendCount)
        assertEquals(1773532800000L, p.createdAt)
        assertEquals(Relation.PendingIn, p.relation)
        assertTrue(p.blockedByMe)
        assertEquals("đang học", p.statusText)
        assertNull(parseUserProfile(obj("""{"displayName":"x"}""")))
        val bare = parseUserProfile(obj("""{"user":"a","status":null}"""))!!
        assertEquals("", bare.statusText)
        assertEquals(Relation.None, bare.relation)
    }

    @Test
    fun peopleFromSearchSuggestionsAndLists() {
        val search = parsePeople(arr("""[{"user":"a","avatar":"/x","status":"pending_incoming"},{"user":"b","avatar":"","status":"friends"},{"avatar":"/orphan"}]"""))
        assertEquals(listOf("a", "b"), search.map { it.user })
        assertEquals(Relation.PendingIn, search[0].relation)
        assertEquals(Relation.Friends, search[1].relation)
        val sug = parsePeople(arr("""[{"user":"c","displayName":"Cát","mutual":4}]"""))
        assertEquals("Cát", sug[0].displayName)
        assertEquals(4, sug[0].mutual)
        assertEquals(Relation.None, sug[0].relation)
        val friends = parsePeople(arr("""[{"user":"d","avatar":"/d","since":1}]"""), Relation.Friends)
        assertEquals(Relation.Friends, friends[0].relation)
    }
}
