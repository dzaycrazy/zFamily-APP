package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.FormErr
import org.dzaycrazy.zfamily.next.domain.model.RegisterForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RegisterFormTest {
    @Test
    fun usernameFollowsServerRule() {
        assertNull(RegisterForm.username("abc"))
        assertNull(RegisterForm.username("a_b.c9"))
        assertNull(RegisterForm.username("a".repeat(20)))
        assertNull(RegisterForm.username("  zay  ")) // server cắt khoảng trắng đầu/cuối
        assertEquals(FormErr.Username, RegisterForm.username("ab"))
        assertEquals(FormErr.Username, RegisterForm.username("a".repeat(21)))
        assertEquals(FormErr.Username, RegisterForm.username("có dấu"))
        assertEquals(FormErr.Username, RegisterForm.username("a b c"))
        assertEquals(FormErr.Username, RegisterForm.username("bad-name"))
    }

    @Test
    fun emailFollowsServerRule() {
        assertNull(RegisterForm.email("a@b.vn"))
        assertNull(RegisterForm.email(" first.last+tag@mail.example.com "))
        assertEquals(FormErr.Email, RegisterForm.email("a@b"))
        assertEquals(FormErr.Email, RegisterForm.email("a@@b.vn"))
        assertEquals(FormErr.Email, RegisterForm.email("a..b@x.vn"))
        assertEquals(FormErr.Email, RegisterForm.email(".a@x.vn"))
        assertEquals(FormErr.Email, RegisterForm.email(""))
        assertEquals(FormErr.Email, RegisterForm.email("a".repeat(250) + "@b.vn"))
    }

    @Test
    fun passwordReportsFirstUnmetRuleInServerOrder() {
        assertEquals(FormErr.PwShort, RegisterForm.password("Ab1!"))
        assertEquals(FormErr.PwUpper, RegisterForm.password("passw0rd!"))
        assertEquals(FormErr.PwDigit, RegisterForm.password("Password!"))
        assertEquals(FormErr.PwSpecial, RegisterForm.password("Passw0rdx"))
        assertNull(RegisterForm.password("Passw0rd!x"))
    }

    @Test
    fun passwordRulesAreUnicodeAware() {
        assertNull(RegisterForm.password("Đặng1234!")) // chữ hoa Unicode là chữ in hoa
        assertEquals(FormErr.PwSpecial, RegisterForm.password("Mật khẩu 1234")) // dấu cách không phải ký tự đặc biệt
        assertNull(RegisterForm.password("Matkhau1_"))
    }

    @Test
    fun confirmAndWholeFormCheck() {
        assertNull(RegisterForm.confirm("x", "x"))
        assertEquals(FormErr.Confirm, RegisterForm.confirm("x", "y"))
        assertNull(RegisterForm.check("zayzay", "z@x.vn", "Passw0rd!x", "Passw0rd!x"))
        assertEquals(FormErr.Confirm, RegisterForm.check("zayzay", "z@x.vn", "Passw0rd!x", "khac"))
        assertEquals(FormErr.Username, RegisterForm.check("a", "z@x.vn", "Passw0rd!x", "Passw0rd!x"))
    }
}
