package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.ProfileForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileFormTest {
    @Test
    fun withinLimitsIsValid() {
        assertNull(ProfileForm.check("a".repeat(32), "b".repeat(40), "c".repeat(650)))
        assertNull(ProfileForm.check("", "", ""))
    }

    @Test
    fun overLimitReportsTheFirstProblem() {
        assertEquals("Tên hiển thị tối đa 32 ký tự", ProfileForm.check("a".repeat(33), "b".repeat(41), ""))
        assertEquals("Đại từ tối đa 40 ký tự", ProfileForm.check("", "b".repeat(41), "c".repeat(651)))
        assertEquals("Tiểu sử tối đa 650 ký tự", ProfileForm.check("", "", "c".repeat(651)))
    }

    @Test
    fun surroundingSpacesDoNotCount() {
        assertNull(ProfileForm.check("  " + "a".repeat(32) + "  ", "", ""))
    }

    @Test
    fun lengthCountsUnicodeCodePointsNotUtf16Units() {
        val emoji = "\uD83D\uDE00" // một ký tự, hai đơn vị UTF-16
        assertEquals(1, ProfileForm.length(emoji))
        assertEquals(32, ProfileForm.length(emoji.repeat(32)))
        assertNull(ProfileForm.check(emoji.repeat(32), "", ""))
        assertTrue(ProfileForm.check(emoji.repeat(33), "", "") != null)
    }

    @Test
    fun hexColorNormalisesAndRejects() {
        assertEquals("#1A2B3C", ProfileForm.hexColor("1a2b3c"))
        assertEquals("#1A2B3C", ProfileForm.hexColor(" #1a2B3c "))
        assertNull(ProfileForm.hexColor("#abc"))      // server chỉ nhận đúng 6 chữ số
        assertNull(ProfileForm.hexColor("#12345g"))
        assertNull(ProfileForm.hexColor("#1234567"))
        assertNull(ProfileForm.hexColor(""))
    }
}
