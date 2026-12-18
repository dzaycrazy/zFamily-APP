package org.dzaycrazy.zfamily.next.data

import org.dzaycrazy.zfamily.next.data.local.decodeAtts
import org.dzaycrazy.zfamily.next.data.local.decodeMedia
import org.dzaycrazy.zfamily.next.data.local.encodeAtts
import org.dzaycrazy.zfamily.next.data.local.encodeMedia
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.label
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecsTest {
    @Test
    fun attachmentsRoundTrip() {
        val l = listOf(
            Attachment(AttKind.Image, "i1", mime = "image/gif"),
            Attachment(AttKind.Video, "v1", "clip 1.mp4", 12_345_678_901L, "video/mp4", 42),
            Attachment(AttKind.File, "f1", "báo cáo, bản \"cuối\".pdf", 10, "application/pdf"),
            Attachment(AttKind.Voice, "s1", durationSec = 7),
        )
        assertEquals(l, decodeAtts(encodeAtts(l)))
        assertNull(encodeAtts(emptyList()))
        assertTrue(decodeAtts(null).isEmpty())
        assertTrue(decodeAtts("").isEmpty())
    }

    @Test
    fun controlCharactersInNamesCannotBreakTheFormat() {
        val l = listOf(Attachment(AttKind.File, "f1", "a\u001Fb\u001Ec.txt"), Attachment(AttKind.Image, "i2"))
        val back = decodeAtts(encodeAtts(l))
        assertEquals(2, back.size)
        assertEquals("a b c.txt", back[0].name)
        assertEquals("i2", back[1].id)
    }

    @Test
    fun brokenRecordsAreDroppedNotThrown() {
        assertEquals(listOf("ok"), decodeAtts("zzz\u001Eimg\u001Fok\u001E\u001Evideo\u001F").map { it.id })
    }

    @Test
    fun pendingMediaRoundTripKeepsUploadKeyAndServerId() {
        val m = listOf(
            LocalMedia(AttKind.Image, "/data/o/a1/0_x.jpg", "x.jpg", "image/jpeg", 1000, 0, "k".repeat(32)),
            LocalMedia(AttKind.Video, "/data/o/a1/1_y.mp4", "y.mp4", "video/mp4", 5_000_000_000L, 31, "j".repeat(32), "srv123"),
        )
        assertEquals(m, decodeMedia(encodeMedia(m)))
        assertNull(encodeMedia(emptyList()))
        assertTrue(decodeMedia("img\u001F\u001Fn\u001Fm\u001F1\u001F0\u001Fk").isEmpty()) // thiếu path
    }

    @Test
    fun labels() {
        assertNull(emptyList<Attachment>().label())
        assertEquals("Ảnh", listOf(Attachment(AttKind.Image, "a")).label())
        assertEquals("Video", listOf(Attachment(AttKind.Video, "a")).label())
        assertEquals("Thoại", listOf(Attachment(AttKind.Voice, "a")).label())
        assertEquals("Tệp", listOf(Attachment(AttKind.File, "a")).label())
        assertEquals("3 ảnh", List(3) { Attachment(AttKind.Image, "a$it") }.label())
        assertEquals("2 tệp đính kèm", listOf(Attachment(AttKind.Image, "a"), Attachment(AttKind.File, "b")).label())
    }

    @Test
    fun gifDetection() {
        assertTrue(Attachment(AttKind.Image, "a", mime = "image/GIF; charset=x").isGif)
        assertTrue(!Attachment(AttKind.Video, "a", mime = "image/gif").isGif)
        assertTrue(!Attachment(AttKind.Image, "a", mime = "image/webp").isGif)
    }
}
