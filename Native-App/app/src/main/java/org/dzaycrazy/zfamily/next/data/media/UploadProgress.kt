package org.dzaycrazy.zfamily.next.data.media

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Tiến độ upload của các tin đang gửi (clientId → 0..1). Chỉ giữ trong RAM: mở lại app thì hỏi server khối nào đã có là biết. */
@Singleton
class UploadProgress @Inject constructor() {
    private val state = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = state.asStateFlow()

    fun set(clientId: String, fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        state.update { if (it[clientId] == f) it else it + (clientId to f) }
    }
    fun clear(clientId: String) { state.update { if (clientId in it) it - clientId else it } }
}
