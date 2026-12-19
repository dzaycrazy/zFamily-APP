package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.AuthText
import org.dzaycrazy.zfamily.next.domain.model.RegisterForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegisterFormTest {
    @Test
    fun usernameFollowsServerRule() {
        assertNull(RegisterForm.username("abc"))
        assertNull(RegisterForm.username("a_b.c9"))
        assertNull(RegisterForm.username("a".repeat(20)))
        assertNull(RegisterForm.username("  zay  ")) // server cắt khoảng trắng đầu/cuối
        assertTrue(RegisterForm.username("ab") != null)
        assertTrue(RegisterForm.username("a".repeat(21)) != null)
        assertTrue(RegisterForm.username("có dấu") != null)
        assertTrue(RegisterForm.username("a b c") != null)
        assertTrue(RegisterForm.username("bad-name") != null)
    }

    @Test
    fun emailFollowsServerRule() {
        assertNull(RegisterForm.email("a@b.vn"))
        assertNull(RegisterForm.email(" first.last+tag@mail.example.com "))
        assertTrue(RegisterForm.email("a@b") != null)
        assertTrue(RegisterForm.email("a@@b.vn") != null)
        assertTrue(RegisterForm.email("a..b@x.vn") != null)
        assertTrue(RegisterForm.email(".a@x.vn") != null)
        assertTrue(RegisterForm.email("") != null)
        assertTrue(RegisterForm.email("a".repeat(250) + "@b.vn") != null)
    }

    @Test
    fun passwordReportsFirstUnmetRuleInServerOrder() {
        assertEquals("Mật khẩu tối thiểu 8 ký tự", RegisterForm.password("Ab1!"))
        assertEquals("Mật khẩu cần 1 chữ in hoa", RegisterForm.password("passw0rd!"))
        assertEquals("Mật khẩu cần 1 chữ số", RegisterForm.password("Password!"))
        assertEquals("Mật khẩu cần 1 ký tự đặc biệt", RegisterForm.password("Passw0rdx"))
        assertNull(RegisterForm.password("Passw0rd!x"))
    }

    @Test
    fun passwordRulesAreUnicodeAware() {
        assertNull(RegisterForm.password("Đặng1234!")) // chữ hoa Unicode là chữ in hoa
        assertEquals("Mật khẩu cần 1 ký tự đặc biệt", RegisterForm.password("Mật khẩu 1234")) // dấu cách không phải ký tự đặc biệt
        assertNull(RegisterForm.password("Matkhau1_"))
    }

    @Test
    fun confirmAndWholeFormCheck() {
        assertNull(RegisterForm.confirm("x", "x"))
        assertTrue(RegisterForm.confirm("x", "y") != null)
        assertNull(RegisterForm.check("zayzay", "z@x.vn", "Passw0rd!x", "Passw0rd!x"))
        assertTrue(RegisterForm.check("zayzay", "z@x.vn", "Passw0rd!x", "khac")!!.contains("không khớp"))
        assertTrue(RegisterForm.check("a", "z@x.vn", "Passw0rd!x", "Passw0rd!x")!!.startsWith("Tên người dùng"))
    }

    @Test
    fun captchaFailuresGetAnHonestMessage() {
        val m = "Máy chủ đang bật xác minh robot; app chưa hỗ trợ bước này"
        assertEquals(m, AuthText.failure("captchaRequired", "Vui lòng tick ô xác minh"))
        assertEquals(m, AuthText.failure("captchaFailed", "x"))
        assertEquals("Tài khoản hoặc mật khẩu không đúng", AuthText.failure("badCredentials", "Tài khoản hoặc mật khẩu không đúng"))
        assertEquals("Lỗi 500", AuthText.failure(null, "Lỗi 500"))
    }
}
