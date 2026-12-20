package com.example.telegram

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "TelegramTokenStore"
private const val PREFS_NAME = "manny_telegram_prefs"
private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
private const val KEY_ALIAS = "manny_telegram_token_key"
private const val TRANSFORMATION = "AES/GCM/NoPadding"

private const val KEY_ENCRYPTED_TOKEN = "encrypted_token"
private const val KEY_TOKEN_IV = "token_iv"
private const val KEY_BOT_USERNAME = "bot_username"
private const val KEY_BOT_DISPLAY_NAME = "bot_display_name"
private const val KEY_AUTO_REPLY_ENABLED = "auto_reply_enabled"
private const val KEY_DEFAULT_INSTRUCTION = "default_instruction"
private const val KEY_LAST_UPDATE_ID = "last_update_id"

private val TELEGRAM_TOKEN_REGEX = Regex("^\\d{5,15}:[A-Za-z0-9_-]{25,80}$")

fun isValidTelegramToken(token: String): Boolean =
    TELEGRAM_TOKEN_REGEX.matches(token.trim())

fun maskTelegramToken(token: String?): String {
    val clean = token?.trim().orEmpty()
    if (clean.length < 8) return ""
    return "••••••${clean.takeLast(4)}"
}

class TelegramTokenStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun saveConnection(token: String, botUsername: String, botDisplayName: String): Boolean {
        val cleanToken = token.trim()
        if (!isValidTelegramToken(cleanToken)) return false
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val encrypted = cipher.doFinal(cleanToken.toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            prefs.edit()
                .putString(KEY_ENCRYPTED_TOKEN, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(KEY_TOKEN_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .putString(KEY_BOT_USERNAME, botUsername.removePrefix("@"))
                .putString(KEY_BOT_DISPLAY_NAME, botDisplayName)
                .apply()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to securely save Telegram bot token", e)
            false
        }
    }

    fun getToken(): String? {
        val encB64 = prefs.getString(KEY_ENCRYPTED_TOKEN, null) ?: return null
        val ivB64 = prefs.getString(KEY_TOKEN_IV, null) ?: return null
        return try {
            val encrypted = Base64.decode(encB64, Base64.NO_WRAP)
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decrypt Telegram bot token", e)
            null
        }
    }

    fun clearConnection() {
        prefs.edit()
            .remove(KEY_ENCRYPTED_TOKEN)
            .remove(KEY_TOKEN_IV)
            .remove(KEY_BOT_USERNAME)
            .remove(KEY_BOT_DISPLAY_NAME)
            .putBoolean(KEY_AUTO_REPLY_ENABLED, false)
            .remove(KEY_LAST_UPDATE_ID)
            .apply()
    }

    var botUsername: String
        get() = prefs.getString(KEY_BOT_USERNAME, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_BOT_USERNAME, value.removePrefix("@")).apply()

    var botDisplayName: String
        get() = prefs.getString(KEY_BOT_DISPLAY_NAME, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_BOT_DISPLAY_NAME, value).apply()

    var autoReplyEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_REPLY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_REPLY_ENABLED, value).apply()

    var defaultInstruction: String
        get() = prefs.getString(KEY_DEFAULT_INSTRUCTION, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_DEFAULT_INSTRUCTION, value.trim()).apply()

    var lastUpdateId: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_ID, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_UPDATE_ID, value).apply()
}
