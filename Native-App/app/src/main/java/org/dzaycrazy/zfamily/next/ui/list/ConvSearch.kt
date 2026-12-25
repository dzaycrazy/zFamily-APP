package org.dzaycrazy.zfamily.next.ui.list

import org.dzaycrazy.zfamily.next.domain.model.Conv
import java.text.Normalizer

/** Lọc đoạn chat theo tên, không phân biệt hoa thường và dấu (gõ "nhom" tìm được "Nhóm"). Thuần, để test trên JVM. */
object ConvSearch {
    private val MARKS = Regex("\\p{Mn}+")

    fun filter(convs: List<Conv>, query: String): List<Conv> {
        val q = fold(query.trim())
        return if (q.isEmpty()) convs else convs.filter { q in fold(it.name) }
    }

    // NFD không tách được "đ" nên đổi riêng
    private fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase().replace('đ', 'd')
}
