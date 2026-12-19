package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.FriendAction
import org.dzaycrazy.zfamily.next.domain.model.GroupForm
import org.dzaycrazy.zfamily.next.domain.model.PeopleText
import org.dzaycrazy.zfamily.next.domain.model.Person
import org.dzaycrazy.zfamily.next.domain.model.Relation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeopleTextTest {
    private fun p(user: String, name: String = "", mutual: Int = 0) = Person(user, "", name, Relation.None, mutual)

    @Test
    fun nameFallsBackToUserAndSubShowsMutual() {
        assertEquals("lan", PeopleText.name(p("lan")))
        assertEquals("Lan Anh", PeopleText.name(p("lan", " Lan Anh ")))
        assertEquals("@lan", PeopleText.sub(p("lan")))
        assertEquals("@lan · 3 bạn chung", PeopleText.sub(p("lan", mutual = 3)))
    }

    @Test
    fun filterMatchesUserOrDisplayNameIgnoringCase() {
        val l = listOf(p("lan", "Lan Anh"), p("minh"), p("zay", "Bảo Minh"))
        assertEquals(listOf("minh", "zay"), PeopleText.filter(l, "  MINH ").map { it.user })
        assertEquals(listOf("lan"), PeopleText.filter(l, "anh").map { it.user })
        assertEquals(3, PeopleText.filter(l, "").size)
        assertEquals(0, PeopleText.filter(l, "xyz").size)
    }

    @Test
    fun sortedByDisplayNameThenUser() {
        val l = listOf(p("b", "Zed"), p("c", "an"), p("a", "An"), p("d"))
        assertEquals(listOf("a", "c", "d", "b"), PeopleText.sorted(l).map { it.user })
    }

    @Test
    fun relationAfterAction() {
        assertEquals(Relation.PendingOut, PeopleText.after(FriendAction.Request))
        assertEquals(Relation.Friends, PeopleText.after(FriendAction.Accept))
        assertEquals(Relation.None, PeopleText.after(FriendAction.Cancel))
        assertEquals(Relation.None, PeopleText.after(FriendAction.Reject))
        assertEquals(Relation.None, PeopleText.after(FriendAction.Unfriend))
        assertNull(PeopleText.after(FriendAction.Block))
    }

    @Test
    fun searchStatusNamesFromServerAreUnderstood() {
        assertEquals(Relation.PendingOut, Relation.of("pending_outgoing"))
        assertEquals(Relation.PendingIn, Relation.of("pending_incoming"))
    }

    @Test
    fun groupFormChecksNameThenMembers() {
        assertEquals("Nhập tên nhóm", GroupForm.check("   ", 3))
        assertEquals("Tên nhóm tối đa 60 ký tự", GroupForm.check("a".repeat(61), 3))
        assertEquals("Chọn ít nhất 1 người", GroupForm.check("Nhóm", 0))
        assertNull(GroupForm.check(" Nhóm ", 1))
        assertNull(GroupForm.check("a".repeat(60), 1))
    }
}
