package org.dzaycrazy.zfamily.next.data

import org.dzaycrazy.zfamily.next.data.media.MediaUrls
import org.dzaycrazy.zfamily.next.data.media.decodeAvatars
import org.dzaycrazy.zfamily.next.data.media.encodeAvatars
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.classifyMime
import org.dzaycrazy.zfamily.next.domain.model.formatSize
import org.dzaycrazy.zfamily.next.domain.model.safeFileName
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaHelpersTest {
    private val u = MediaUrls("https://x.test/")

    @Test fun urls() {
        assertEquals("https://x.test/api/chat/image-thumb/ab12?w=720&fmt=webp", u.imageThumb("ab12", 720))
        assertEquals("https://x.test/api/chat/image-thumb/ab12?orig=1", u.image("ab12"))
        assertEquals("https://x.test/api/chat/video/v1", u.video("v1"))
        assertEquals("https://x.test/api/chat/video-poster/v1?w=480", u.videoPoster("v1", 480))
        assertEquals("https://x.test/api/chat/voice/s1", u.voice("s1"))
        assertEquals("https://x.test/api/chat/file/f%2F1", u.file("f/1")) // id lạ không phá đường dẫn
    }

    @Test fun resolve() {
        assertEquals("https://x.test/api/account/media/avatar/zay?v=3", u.resolve("/api/account/media/avatar/zay?v=3"))
        assertEquals("https://cdn.test/a.png", u.resolve("https://cdn.test/a.png"))
        assertEquals("https://x.test/a.png", u.resolve("a.png"))
    }

    @Test fun classify() {
        assertEquals(AttKind.Image, classifyMime("image/jpeg"))
        assertEquals(AttKind.Image, classifyMime("IMAGE/HEIC"))
        assertEquals(AttKind.Image, classifyMime("image/png; charset=x"))
        assertEquals(AttKind.File, classifyMime("image/vnd.weird"))     // server không nhận → gửi như tệp
        assertEquals(AttKind.Video, classifyMime("video/mp4"))
        assertEquals(AttKind.File, classifyMime("video/x-unknown"))
        assertEquals(AttKind.File, classifyMime("application/pdf"))
        assertEquals(AttKind.File, classifyMime(""))
    }

    @Test fun fileNames() {
        assertEquals("bao cao.pdf", safeFileName("bao cao.pdf"))
        assertEquals("passwd", safeFileName("../../etc/passwd"))
        assertEquals("tep", safeFileName("???"))
        assertEquals("a.txt", safeFileName("C:\\x\\a.txt"))
        assertEquals("hidden", safeFileName(".hidden"))
        assertEquals(80, safeFileName("a".repeat(200)).length)
    }

    @Test fun sizes() {
        assertEquals("900 B", formatSize(900))
        assertEquals("2 KB", formatSize(2048))
        assertEquals("1.5 MB", formatSize(1572864))
        assertEquals("1.00 GB", formatSize(1073741824))
    }

    @Test fun avatarsRoundTrip() {
        val m = mapOf("zay" to "/api/account/media/avatar/zay?v=1", "an" to "https://c/x.png", "none" to "")
        assertEquals(mapOf("zay" to "/api/account/media/avatar/zay?v=1", "an" to "https://c/x.png"), decodeAvatars(encodeAvatars(m)))
        assertEquals(emptyMap<String, String>(), decodeAvatars(null))
        assertEquals(emptyMap<String, String>(), decodeAvatars("rác không có dấu ngăn"))
    }
}
