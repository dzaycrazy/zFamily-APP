package org.dzaycrazy.zfamily.next.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Cài đặt và định danh cục bộ (DataStore). Token đăng nhập nằm riêng ở data/auth (mã hoá bằng Keystore, OkHttp cần đọc đồng bộ). */
@Singleton
class SessionStore @Inject constructor(private val ds: DataStore<Preferences>) {
    private val me = stringPreferencesKey("me")
    private val install = stringPreferencesKey("install_id")
    private val callMaxHeight = intPreferencesKey("call_max_height")
    private val hdOnMetered = booleanPreferencesKey("call_hd_on_metered")
    private val keepAliveKey = booleanPreferencesKey("keep_alive")
    private val askedNotif = booleanPreferencesKey("asked_notifications")
    private val pushToken = stringPreferencesKey("push_token")
    private val pushUser = stringPreferencesKey("push_user")
    private val pushAt = longPreferencesKey("push_at")
    private val authLangKey = stringPreferencesKey("auth_lang")

    suspend fun me(): String? = ds.data.first()[me]
    suspend fun setMe(v: String?) { ds.edit { if (v == null) it.remove(me) else it[me] = v } }

    /** Mã cài đặt, gửi lên làm `?tab=` để server đếm tab. Sinh một lần, giữ khi đăng xuất. */
    suspend fun installId(): String {
        ds.data.first()[install]?.let { return it }
        val id = UUID.randomUUID().toString().replace("-", "").take(16)
        ds.edit { it[install] = id }
        return ds.data.first()[install] ?: id
    }

    /** Trần độ phân giải gọi video (chiều cao px); 2160 = không giới hạn thêm. */
    val callMaxHeightFlow: Flow<Int> = ds.data.map { it[callMaxHeight] ?: 2160 }
    val hdOnMeteredFlow: Flow<Boolean> = ds.data.map { it[hdOnMetered] ?: false }
    suspend fun setCallMaxHeight(h: Int) { ds.edit { it[callMaxHeight] = h } }
    suspend fun setHdOnMetered(v: Boolean) { ds.edit { it[hdOnMetered] = v } }

    /** Giữ kết nối nền (dịch vụ foreground) để nhận tin và cuộc gọi khi app ở nền. Mặc định bật. */
    val keepAliveFlow: Flow<Boolean> = ds.data.map { it[keepAliveKey] ?: true }
    suspend fun keepAlive(): Boolean = keepAliveFlow.first()
    suspend fun setKeepAlive(v: Boolean) { ds.edit { it[keepAliveKey] = v } }

    /** Đã hỏi quyền thông báo một lần chưa (hỏi lại thì vào Cài đặt). */
    suspend fun askedNotifications(): Boolean = ds.data.first()[askedNotif] ?: false
    suspend fun setAskedNotifications() { ds.edit { it[askedNotif] = true } }

    /** Token FCM đã báo cho server, cho tài khoản nào, lúc nào. Chỉ để khỏi gửi lại mỗi lần mở app. */
    data class PushReg(val user: String, val token: String, val at: Long)
    suspend fun pushReg(): PushReg? {
        val p = ds.data.first()
        val t = p[pushToken] ?: return null
        val u = p[pushUser] ?: return null
        return PushReg(u, t, p[pushAt] ?: 0L)
    }
    suspend fun setPushReg(r: PushReg) { ds.edit { it[pushToken] = r.token; it[pushUser] = r.user; it[pushAt] = r.at } }
    suspend fun clearPushReg() { ds.edit { it.remove(pushToken); it.remove(pushUser); it.remove(pushAt) } }

    /** Ngôn ngữ màn đăng nhập lần trước (mã "vi"/"en"/"ja"), để lần mở sau hiện đúng ngay không đợi server. Giữ khi đăng xuất. */
    suspend fun authLang(): String? = ds.data.first()[authLangKey]
    suspend fun setAuthLang(v: String) { ds.edit { it[authLangKey] = v } }

    /** Đăng xuất: xoá tài khoản, giữ mã cài đặt và cài đặt gọi. */
    suspend fun clearAccount() { ds.edit { it.remove(me) } }
}
