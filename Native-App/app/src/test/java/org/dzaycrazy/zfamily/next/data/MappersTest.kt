package org.dzaycrazy.zfamily.next.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.dzaycrazy.zfamily.next.data.remote.parseConv
import org.dzaycrazy.zfamily.next.data.remote.parseIce
import org.dzaycrazy.zfamily.next.data.remote.parseIncoming
import org.dzaycrazy.zfamily.next.data.remote.parseMsg
import org.dzaycrazy.zfamily.next.data.remote.parseSignal
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.label
import org.dzaycrazy.zfamily.next.domain.model.CallSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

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
}
