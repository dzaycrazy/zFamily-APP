package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.Profile
import org.dzaycrazy.zfamily.next.domain.model.ProfileText
import org.dzaycrazy.zfamily.next.domain.model.UnreadText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileTextTest {
    private fun p(user: String = "zay", name: String = "", pronouns: String = "") =
        Profile(user, name, "", "", "", "", pronouns, "")

    @Test fun nameFallsBackToUser() {
        assertEquals("Zay Crazy", ProfileText.name(p(name = " Zay Crazy ")))
        assertEquals("zay", ProfileText.name(p(name = "  ")))
    }

    @Test fun handleAddsPronounsOnlyWhenPresent() {
        assertEquals("@zay", ProfileText.handle(p()))
        assertEquals("@zay · he/him", ProfileText.handle(p(pronouns = " he/him ")))
    }

    @Test fun bannerColorParsesHex() {
        assertEquals(0xFF112233.toInt(), ProfileText.bannerColor("#112233"))
        assertEquals(0xFF112233.toInt(), ProfileText.bannerColor("112233"))
        assertEquals(0xFFAABBCC.toInt(), ProfileText.bannerColor(" #abc "))
        assertEquals(0xFF000000.toInt(), ProfileText.bannerColor("#000"))
    }

    @Test fun bannerColorRejectsBadInput() {
        assertNull(ProfileText.bannerColor(""))
        assertNull(ProfileText.bannerColor("#12"))
        assertNull(ProfileText.bannerColor("#1234567"))
        assertNull(ProfileText.bannerColor("#12345g"))
        assertNull(ProfileText.bannerColor("red"))
        assertNull(ProfileText.bannerColor("#-12345"))
    }

    @Test fun unreadBadgeCapsAt99() {
        assertEquals("1", UnreadText.of(1))
        assertEquals("99", UnreadText.of(99))
        assertEquals("99+", UnreadText.of(100))
    }
}
