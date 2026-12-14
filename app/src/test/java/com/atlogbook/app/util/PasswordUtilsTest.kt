package com.atlogbook.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PasswordUtilsTest {

    @Test
    fun `sha256 produces expected 64-char lowercase hex`() {
        val hash = PasswordUtils.sha256("admin123")
        assertEquals(64, hash.length)
        assertEquals("240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9", hash)
    }

    @Test
    fun `different passwords produce different hashes`() {
        assertNotEquals(PasswordUtils.sha256("pass1"), PasswordUtils.sha256("pass2"))
    }
}

