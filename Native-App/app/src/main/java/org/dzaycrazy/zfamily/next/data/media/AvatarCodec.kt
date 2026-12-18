package org.dzaycrazy.zfamily.next.data.media

private const val FS = '\u001F'
private const val RS = '\u001E'

fun encodeAvatars(m: Map<String, String>): String =
    m.entries.filter { it.value.isNotEmpty() }.joinToString(RS.toString()) { it.key.replace(FS, ' ').replace(RS, ' ') + FS + it.value.replace(FS, ' ').replace(RS, ' ') }

fun decodeAvatars(s: String?): Map<String, String> {
    if (s.isNullOrEmpty()) return emptyMap()
    val out = HashMap<String, String>()
    s.split(RS).forEach { r -> val i = r.indexOf(FS); if (i > 0 && i < r.length - 1) out[r.substring(0, i)] = r.substring(i + 1) }
    return out
}
