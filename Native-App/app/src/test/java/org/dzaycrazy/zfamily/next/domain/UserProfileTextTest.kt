package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.ProfileText
import org.dzaycrazy.zfamily.next.domain.model.Relation
import org.dzaycrazy.zfamily.next.domain.model.UserProfile
import org.dzaycrazy.zfamily.next.domain.model.UserProfileText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

class UserProfileTextTest {
    private val utc = ZoneId.of("UTC")
    private val vn = ZoneId.of("Asia/Ho_Chi_Minh")

    private fun p(friends: Int = 0, createdAt: Long = 0) = UserProfile(
        "zay", "", "", "", "", "", "", createdAt, friends, false, Relation.None, false, false, "",
    )

    @Test
    fun joinedFollowsTheGivenZone() {
        val t = 1772321400000L // 2026-02-28 23:30 UTC = 01/03 06:30 giờ Việt Nam
        assertEquals("Tham gia 2/2026", UserProfileText.joined(t, utc))
        assertEquals("Tham gia 3/2026", UserProfileText.joined(t, vn))
    }

    @Test
    fun joinedIsEmptyWithoutDate() {
        assertEquals("", UserProfileText.joined(0, utc))
        assertEquals("", UserProfileText.joined(-5, utc))
    }

    @Test
    fun statsJoinsAvailableParts() {
        assertEquals("12 bạn · Tham gia 3/2026", UserProfileText.stats(p(12, 1773532800000L), utc))
        assertEquals("Tham gia 3/2026", UserProfileText.stats(p(0, 1773532800000L), utc))
        assertEquals("12 bạn", UserProfileText.stats(p(12, 0), utc))
        assertEquals("", UserProfileText.stats(p(0, 0), utc))
    }

    @Test
    fun relationParsesServerValues() {
        assertEquals(Relation.Friends, Relation.of("friends"))
        assertEquals(Relation.PendingOut, Relation.of("pending_out"))
        assertEquals(Relation.PendingIn, Relation.of("pending_in"))
        assertEquals(Relation.None, Relation.of("none"))
        assertEquals(Relation.None, Relation.of(null))
        assertEquals(Relation.None, Relation.of("lạ"))
    }

    @Test
    fun nameAndHandleFallBackToUser() {
        assertEquals("zay", ProfileText.nameOf("  ", "zay"))
        assertEquals("Zay", ProfileText.nameOf(" Zay ", "zay"))
        assertEquals("@zay · he/him", ProfileText.handleOf("zay", " he/him "))
        assertEquals("@zay", ProfileText.handleOf("zay", ""))
    }
}
