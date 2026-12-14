package com.atlogbook.app.util

import java.security.MessageDigest

object PasswordUtils {
    const val DEFAULT_ADMIN_USERNAME = "admin"
    const val DEFAULT_ADMIN_PASSWORD = "admin123"
    const val DEFAULT_ADMIN_FULL_NAME = "Administrator AT"

    fun sha256(plainText: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(plainText.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

