package org.dzaycrazy.zfamily.next.ui.list

import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.junit.Assert.assertEquals
import org.junit.Test

class ConvSearchTest {
    private val convs = listOf("Nhóm Gia Đình", "Đạt", "lan").mapIndexed { i, n ->
        Conv("c$i", "dm", n, "", 0L, 0, false)
    }

    private fun names(q: String) = ConvSearch.filter(convs, q).map { it.name }

    @Test fun blankKeepsAll() = assertEquals(3, names("  ").size)

    @Test fun ignoresCaseAndVietnameseMarks() {
        assertEquals(listOf("Nhóm Gia Đình"), names("gia dinh"))
        assertEquals(listOf("Đạt"), names("dat"))
        assertEquals(listOf("lan"), names("LAN"))
    }

    @Test fun noMatchIsEmpty() = assertEquals(emptyList<String>(), names("khoa"))
}
