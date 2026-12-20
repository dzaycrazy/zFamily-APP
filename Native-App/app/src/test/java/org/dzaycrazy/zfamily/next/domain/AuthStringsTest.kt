package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.AuthError
import org.dzaycrazy.zfamily.next.domain.model.AuthLang
import org.dzaycrazy.zfamily.next.domain.model.AuthStrings
import org.dzaycrazy.zfamily.next.domain.model.FormErr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthStringsTest {
    @Test
    fun serverCountryDecidesLanguageAndUnknownCountryFallsBackToDevice() {
        assertEquals(AuthLang.Vi, AuthLang.fromServer("VN", "vi"))
        assertEquals(AuthLang.Ja, AuthLang.fromServer("JP", "ja"))
        assertEquals(AuthLang.En, AuthLang.fromServer("US", "en"))
        assertEquals(AuthLang.En, AuthLang.fromServer("DE", "de")) // nước chưa có bản dịch → English như trang web
        assertEquals(AuthLang.En, AuthLang.fromServer("DE", ""))
        assertNull(AuthLang.fromServer("", "en")) // server không biết nước → null, app dùng ngôn ngữ máy
        assertNull(AuthLang.fromServer(null, null))
    }

    @Test
    fun languageCodesAreParsedLeniently() {
        assertEquals(AuthLang.Vi, AuthLang.fromCode("vi"))
        assertEquals(AuthLang.Vi, AuthLang.fromCode("VI-vn"))
        assertEquals(AuthLang.Ja, AuthLang.fromCode("ja_JP"))
        assertNull(AuthLang.fromCode("zh-CN"))
        assertNull(AuthLang.fromCode(""))
        assertNull(AuthLang.fromCode(null))
        assertEquals(AuthLang.En, AuthLang.fromDevice("fr"))
        assertEquals(AuthLang.Vi, AuthLang.fromDevice("vi"))
    }

    @Test
    fun everyLanguageFillsEveryString() {
        for (lang in AuthLang.entries) {
            val s = AuthStrings.of(lang)
            for (f in AuthStrings::class.java.declaredFields) {
                if (f.type != String::class.java) continue
                f.isAccessible = true
                val v = f.get(s) as String
                assertTrue("${lang.code}.${f.name} trống", v.isNotBlank())
            }
        }
    }

    @Test
    fun languagesAreActuallyTranslated() {
        val vi = AuthStrings.of(AuthLang.Vi)
        val en = AuthStrings.of(AuthLang.En)
        val ja = AuthStrings.of(AuthLang.Ja)
        assertEquals("Chào mừng trở lại!", vi.welcomeTitle)
        assertEquals("Welcome back!", en.welcomeTitle)
        assertNotEquals(en.welcomeTitle, ja.welcomeTitle)
        assertNotEquals(vi.loginBtn, en.loginBtn)
        assertNotEquals(vi.forgot, en.forgot)
        assertTrue(vi.errPwShort.contains("8") && en.errPwShort.contains("8") && ja.errPwShort.contains("8"))
    }

    @Test
    fun formErrorsMapToTheirOwnText() {
        val vi = AuthStrings.of(AuthLang.Vi)
        assertEquals("Mật khẩu nhập lại không khớp", vi.formError(FormErr.Confirm))
        assertTrue(vi.formError(FormErr.Username).startsWith("Tên người dùng"))
        assertEquals(FormErr.entries.size, FormErr.entries.map { vi.formError(it) }.toSet().size) // mỗi lỗi một câu riêng
    }

    @Test
    fun serverCodesAreTranslatedAndUnknownCodesKeepServerText() {
        val vi = AuthStrings.of(AuthLang.Vi)
        val en = AuthStrings.of(AuthLang.En)
        assertEquals("Wrong account or password", en.failure("badCredentials", "Tài khoản hoặc mật khẩu không đúng"))
        assertEquals("Tài khoản hoặc mật khẩu không đúng", vi.failure("badCredentials", "x"))
        assertEquals("Email này đã được đăng ký", vi.failure("emailTaken", "x"))
        assertEquals(en.errPwShort, en.failure("pwTooShort", "Mật khẩu cần tối thiểu 8 ký tự"))
        assertEquals("Lỗi 500", en.failure(null, "Lỗi 500"))
        assertEquals("Lỗi lạ", vi.failure("maiMoi", "Lỗi lạ"))
    }

    @Test
    fun captchaFailuresGetAnHonestMessageInEveryLanguage() {
        for (lang in AuthLang.entries) {
            val s = AuthStrings.of(lang)
            assertEquals(s.captcha, s.failure("captchaRequired", "Vui lòng tick ô xác minh"))
            assertEquals(s.captcha, s.failure("captchaFailed", "x"))
        }
    }

    @Test
    fun errorKindsMapToText() {
        val en = AuthStrings.of(AuthLang.En)
        assertEquals(en.networkError, en.error(AuthError.Network))
        assertEquals(en.needPasskey, en.error(AuthError.NeedPasskey))
        assertEquals(en.rateLimited, en.error(AuthError.Server("rateLimited", "Thử quá nhiều lần")))
    }
}
