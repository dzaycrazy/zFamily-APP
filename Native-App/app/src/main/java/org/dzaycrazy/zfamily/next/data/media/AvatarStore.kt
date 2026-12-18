package org.dzaycrazy.zfamily.next.data.media

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.di.ApplicationScope
import javax.inject.Inject
import javax.inject.Singleton

/** Đường dẫn avatar của người dùng khác (từ /api/chat/conversations). Giữ qua lần mở app sau để không hiện chữ cái rồi mới nhảy sang ảnh. */
@Singleton
class AvatarStore @Inject constructor(
    private val store: DataStore<Preferences>,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val key = stringPreferencesKey("avatars")
    private val state = MutableStateFlow<Map<String, String>>(emptyMap())
    val avatars: StateFlow<Map<String, String>> = state.asStateFlow()

    init { scope.launch { runCatching { if (state.value.isEmpty()) state.value = decodeAvatars(store.data.first()[key]) } } }

    fun update(m: Map<String, String>) {
        if (m == state.value) return
        state.value = m
        scope.launch { runCatching { store.edit { it[key] = encodeAvatars(m) } } }
    }

    fun clear() { state.value = emptyMap(); scope.launch { runCatching { store.edit { it.remove(key) } } } }
}
