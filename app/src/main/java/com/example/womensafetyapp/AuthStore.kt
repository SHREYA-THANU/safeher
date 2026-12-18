package com.example.womensafetyapp

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class UserProfile(
    val name: String,
    val phone: String
)

/**
 * Manages user sign-up, login, session persistence, and profile updates.
 * Passwords are stored exclusively as salted PBKDF2 hashes, never in plain text.
 */
object AuthStore {

    const val MIN_PASSWORD_LENGTH = 6

    private const val PREFS_NAME = "women_safety_auth"
    private const val KEY_NAME = "user_name"
    private const val KEY_PHONE = "user_phone"
    private const val KEY_SALT = "password_salt"
    private const val KEY_HASH = "password_hash"
    private const val KEY_LOGGED_IN = "is_logged_in"

    private const val PBKDF2_ITERATIONS = 10_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    fun hasRegisteredUser(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return !prefs.getString(KEY_PHONE, null).isNullOrEmpty() &&
            !prefs.getString(KEY_HASH, null).isNullOrEmpty() &&
            !prefs.getString(KEY_SALT, null).isNullOrEmpty()
    }

    fun isLoggedIn(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return hasRegisteredUser(context) && prefs.getBoolean(KEY_LOGGED_IN, false)
    }

    fun getProfile(context: Context): UserProfile? {
        if (!hasRegisteredUser(context)) return null
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val name = prefs.getString(KEY_NAME, "")?.trim().orEmpty()
        val phone = prefs.getString(KEY_PHONE, "")?.trim().orEmpty()
        if (phone.isEmpty()) return null
        return UserProfile(name = name, phone = phone)
    }

    /**
     * Registers a user with a salted password hash and marks them logged in.
     * Returns an error message on invalid input, or null on success.
     */
    fun signUp(context: Context, name: String, phone: String, password: String): String? {
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        if (cleanName.isEmpty()) return "Please enter your name."
        if (!isValidPhone(cleanPhone)) return "Please enter a valid phone number."
        if (password.length < MIN_PASSWORD_LENGTH) {
            return "Password must be at least $MIN_PASSWORD_LENGTH characters."
        }

        val salt = generateSalt()
        val hash = hashPassword(password, salt)

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NAME, cleanName)
            .putString(KEY_PHONE, cleanPhone)
            .putString(KEY_SALT, toHex(salt))
            .putString(KEY_HASH, toHex(hash))
            .putBoolean(KEY_LOGGED_IN, true)
            .apply()

        return null
    }

    /**
     * Verifies phone and password against the stored salted hash.
     * Returns an error message on failure, or null on success.
     */
    fun login(context: Context, phone: String, password: String): String? {
        if (!hasRegisteredUser(context)) {
            return "No account found. Please sign up first."
        }
        val cleanPhone = phone.trim()
        if (cleanPhone.isEmpty() || password.isEmpty()) {
            return "Please enter your phone number and password."
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedPhone = prefs.getString(KEY_PHONE, "").orEmpty()
        val storedSaltHex = prefs.getString(KEY_SALT, "").orEmpty()
        val storedHashHex = prefs.getString(KEY_HASH, "").orEmpty()

        if (normalizePhone(cleanPhone) != normalizePhone(storedPhone)) {
            return "Invalid phone number or password."
        }

        val salt = fromHex(storedSaltHex) ?: return "Account data is invalid. Please sign up again."
        val expectedHash = fromHex(storedHashHex) ?: return "Account data is invalid. Please sign up again."

        if (!verifyPassword(password, salt, expectedHash)) {
            return "Invalid phone number or password."
        }

        prefs.edit().putBoolean(KEY_LOGGED_IN, true).apply()
        return null
    }

    fun updateProfile(context: Context, name: String, phone: String): String? {
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        if (cleanName.isEmpty()) return "Please enter your name."
        if (!isValidPhone(cleanPhone)) return "Please enter a valid phone number."

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NAME, cleanName)
            .putString(KEY_PHONE, cleanPhone)
            .apply()

        return null
    }

    fun logout(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LOGGED_IN, false)
            .apply()
    }

    internal fun generateSalt(): ByteArray {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        return salt
    }

    internal fun hashPassword(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        return try {
            val factory = try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            } catch (_: Exception) {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            }
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    internal fun verifyPassword(password: String, salt: ByteArray, expectedHash: ByteArray): Boolean {
        val actualHash = hashPassword(password, salt)
        return MessageDigest.isEqual(actualHash, expectedHash)
    }

    private fun isValidPhone(phone: String): Boolean {
        val digits = phone.count { it.isDigit() }
        return digits >= 7
    }

    private fun normalizePhone(phone: String): String {
        return phone.filter { it.isDigit() || it == '+' }
    }

    internal fun toHex(bytes: ByteArray): String {
        return bytes.joinToString("") { "%02x".format(it) }
    }

    internal fun fromHex(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        return try {
            ByteArray(hex.length / 2) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        } catch (_: NumberFormatException) {
            null
        }
    }
}
