package com.aicane.app.domain.validation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailValidatorTest {

    @Test
    fun `일반적인 이메일은 통과한다`() {
        assertTrue(EmailValidator.isValid("guardian@example.com"))
        assertTrue(EmailValidator.isValid("a.b+tag@mail.co.kr"))
        assertTrue(EmailValidator.isValid("user_01@sub-domain.example.org"))
    }

    @Test
    fun `RFC 특수문자 로컬 파트와 punycode TLD를 허용한다`() {
        assertTrue(EmailValidator.isValid("o'brien@example.com"))
        assertTrue(EmailValidator.isValid("a!#\$%&*/=?^`{|}~b@example.com"))
        assertTrue(EmailValidator.isValid("user@example.xn--3e0b707e"))
    }

    @Test
    fun `형식이 틀린 이메일은 거부한다`() {
        assertFalse(EmailValidator.isValid(""))
        assertFalse(EmailValidator.isValid("guardian"))
        assertFalse(EmailValidator.isValid("guardian@"))
        assertFalse(EmailValidator.isValid("@example.com"))
        assertFalse(EmailValidator.isValid("guardian@example"))
        assertFalse(EmailValidator.isValid("guardian@@example.com"))
        assertFalse(EmailValidator.isValid("guardian @example.com"))
        assertFalse(EmailValidator.isValid("guardian@example..com"))
        assertFalse(EmailValidator.isValid(".guardian@example.com"))
        assertFalse(EmailValidator.isValid("guard..ian@example.com"))
        assertFalse(EmailValidator.isValid("guardian@example.c"))
    }
}
