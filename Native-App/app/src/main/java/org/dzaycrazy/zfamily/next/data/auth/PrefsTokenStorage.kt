package org.dzaycrazy.zfamily.next.data.auth

import android.content.SharedPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** Token mã hoá bằng [KeystoreVault], lưu trong SharedPreferences riêng của app. Ghi bằng commit() để xong mới trả về. */
class PrefsTokenStorage(private val prefs: SharedPreferences, private val vault: KeystoreVault) : TokenStorage {
    override fun load(): Tokens? {
        val enc = prefs.getString(KEY, null) ?: return null
        val plain = vault.decrypt(enc) ?: return null
        return runCatching { fromJson(Json.parseToJsonElement(String(plain, Charsets.UTF_8)).jsonObject) }.getOrNull()
    }

    override fun save(t: Tokens) {
        val json = buildJsonObject {
            put("a", t.access); put("ae", t.accessExp); put("r", t.refresh); put("re", t.refreshExp); put("m", t.remember)
        }.toString()
        if (!prefs.edit().putString(KEY, vault.encrypt(json.toByteArray(Charsets.UTF_8))).commit()) {
            throw java.io.IOException("Không ghi được token")
        }
    }

    override fun clear() { prefs.edit().remove(KEY).commit() }

    private fun fromJson(o: JsonObject) = Tokens(
        access = o.getValue("a").jsonPrimitive.content, accessExp = o.getValue("ae").jsonPrimitive.long,
        refresh = o.getValue("r").jsonPrimitive.content, refreshExp = o.getValue("re").jsonPrimitive.long,
        remember = o.getValue("m").jsonPrimitive.boolean,
    )

    private companion object { const val KEY = "tokens" }
}
