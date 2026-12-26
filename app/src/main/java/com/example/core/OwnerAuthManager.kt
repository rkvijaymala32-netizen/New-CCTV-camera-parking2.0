package com.example.core

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Offline-safe secure Owner authentication using salted PBKDF2-HMAC-SHA256
 * with constant-time verification and weak-passcode rejection.
 * Zero hardcoded default PINs or plaintext secret storage.
 */
object OwnerAuthManager {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    const val MIN_LENGTH = 6
    const val MAX_FAILED_ATTEMPTS = 5
    const val BASE_LOCKOUT_MS = 30_000L

    private val weakPasscodes = setOf(
        "123456", "654321", "000000", "111111", "123123", "112233",
        "12345678", "87654321", "password", "qwerty", "admin123", "letmein",
        "parkwatch", "1234", "0000"
    )

    data class PasswordHash(val hashBase64: String, val saltBase64: String)

    fun validateNewPasscode(passcode: String, confirmation: String): String? {
        val trimmed = passcode.trim()
        if (trimmed.length < MIN_LENGTH) {
            return "Owner passphrase must be at least $MIN_LENGTH characters."
        }
        if (trimmed.lowercase() in weakPasscodes) {
            return "This passphrase is too common. Choose a stronger unique secret."
        }
        if (trimmed.toSet().size <= 1) {
            return "Avoid repeating a single character."
        }
        if (trimmed != confirmation.trim()) {
            return "Passphrase confirmation does not match."
        }
        return null
    }

    fun hashPasscode(passcode: String): PasswordHash {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val derived = deriveKey(passcode.trim(), salt)
        return PasswordHash(
            hashBase64 = Base64.encodeToString(derived, Base64.NO_WRAP),
            saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        )
    }

    fun verifyPasscode(attempt: String, storedHashBase64: String, storedSaltBase64: String): Boolean {
        if (storedHashBase64.isBlank() || storedSaltBase64.isBlank()) return false
        return runCatching {
            val salt = Base64.decode(storedSaltBase64, Base64.NO_WRAP)
            val expected = Base64.decode(storedHashBase64, Base64.NO_WRAP)
            val actual = deriveKey(attempt.trim(), salt)
            MessageDigest.isEqual(expected, actual)
        }.getOrDefault(false)
    }

    fun computeLockoutMs(failedAttempts: Int): Long {
        if (failedAttempts < MAX_FAILED_ATTEMPTS) return 0L
        val multiplier = (failedAttempts - MAX_FAILED_ATTEMPTS + 1).coerceIn(1, 10)
        return BASE_LOCKOUT_MS * multiplier
    }

    private fun deriveKey(passcode: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passcode.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
    }
}
