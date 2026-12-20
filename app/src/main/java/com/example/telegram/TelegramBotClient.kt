package com.example.telegram

import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "TelegramBotClient"
private const val TELEGRAM_API_HOST = "api.telegram.org"
private const val TELEGRAM_MAX_MESSAGE_LENGTH = 4000

data class TelegramBotInfo(
    val id: Long,
    val username: String,
    val firstName: String
)

data class TelegramIncomingMessage(
    val updateId: Long,
    val chatId: Long,
    val senderId: Long,
    val username: String,
    val displayName: String,
    val text: String,
    val dateUnixSeconds: Long
)

sealed class TelegramApiException(message: String) : Exception(message) {
    class InvalidToken : TelegramApiException("INVALID_TOKEN")
    class Unauthorized : TelegramApiException("UNAUTHORIZED")
    class RateLimited(val retryAfterSeconds: Int) : TelegramApiException("RATE_LIMITED")
    class NetworkFailure : TelegramApiException("NETWORK_FAILURE")
}

class TelegramBotClient {

    suspend fun verifyBot(rawToken: String): Result<TelegramBotInfo> = withContext(Dispatchers.IO) {
        val token = rawToken.trim()
        if (!isValidTelegramToken(token)) {
            return@withContext Result.failure(TelegramApiException.InvalidToken())
        }
        try {
            val response = executeRequest(
                token = token,
                method = "getMe",
                httpMethod = "GET",
                jsonBody = null,
                readTimeoutMs = 15_000
            )
            val result = response.getJSONObject("result")
            Result.success(
                TelegramBotInfo(
                    id = result.optLong("id"),
                    username = result.optString("username").trim(),
                    firstName = result.optString("first_name").trim()
                )
            )
        } catch (e: TelegramApiException) {
            Result.failure(e)
        } catch (e: Exception) {
            Log.w(TAG, "verifyBot failed: ${e.javaClass.simpleName}")
            Result.failure(TelegramApiException.NetworkFailure())
        }
    }

    suspend fun getUpdates(
        rawToken: String,
        offset: Long,
        timeoutSeconds: Int = 20
    ): Result<List<TelegramIncomingMessage>> = withContext(Dispatchers.IO) {
        val token = rawToken.trim()
        if (!isValidTelegramToken(token)) {
            return@withContext Result.failure(TelegramApiException.InvalidToken())
        }
        try {
            val payload = JSONObject().apply {
                if (offset > 0L) put("offset", offset)
                put("timeout", timeoutSeconds.coerceIn(0, 30))
                put("limit", 25)
                put("allowed_updates", JSONArray().put("message"))
            }
            val response = executeRequest(
                token = token,
                method = "getUpdates",
                httpMethod = "POST",
                jsonBody = payload.toString(),
                readTimeoutMs = (timeoutSeconds + 12) * 1000
            )
            val items = response.optJSONArray("result") ?: JSONArray()
            val messages = mutableListOf<TelegramIncomingMessage>()
            for (i in 0 until items.length()) {
                val update = items.optJSONObject(i) ?: continue
                val updateId = update.optLong("update_id")
                val message = update.optJSONObject("message") ?: continue
                val from = message.optJSONObject("from")
                if (from?.optBoolean("is_bot") == true) continue

                val chat = message.optJSONObject("chat") ?: continue
                val chatType = chat.optString("type")
                if (chatType != "private") continue

                val text = message.optString("text").ifBlank { message.optString("caption") }.trim()
                if (text.isEmpty()) continue

                val firstName = from?.optString("first_name").orEmpty().trim()
                val lastName = from?.optString("last_name").orEmpty().trim()
                val displayName = listOf(firstName, lastName).filter { it.isNotEmpty() }.joinToString(" ")
                    .ifBlank { chat.optString("first_name").trim() }
                val username = from?.optString("username").orEmpty().trim()
                    .ifBlank { chat.optString("username").trim() }

                messages.add(
                    TelegramIncomingMessage(
                        updateId = updateId,
                        chatId = chat.optLong("id"),
                        senderId = from?.optLong("id") ?: chat.optLong("id"),
                        username = username.removePrefix("@"),
                        displayName = displayName,
                        text = text,
                        dateUnixSeconds = message.optLong("date")
                    )
                )
            }
            Result.success(messages)
        } catch (e: TelegramApiException) {
            Result.failure(e)
        } catch (e: Exception) {
            Log.w(TAG, "getUpdates failed: ${e.javaClass.simpleName}")
            Result.failure(TelegramApiException.NetworkFailure())
        }
    }

    suspend fun sendMessage(
        rawToken: String,
        chatId: Long,
        text: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim()
        if (!isValidTelegramToken(token)) {
            return@withContext Result.failure(TelegramApiException.InvalidToken())
        }
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return@withContext Result.success(Unit)
        try {
            val chunks = splitForTelegram(cleanText)
            for (chunk in chunks) {
                val payload = JSONObject().apply {
                    put("chat_id", chatId)
                    put("text", chunk)
                }
                executeRequest(
                    token = token,
                    method = "sendMessage",
                    httpMethod = "POST",
                    jsonBody = payload.toString(),
                    readTimeoutMs = 15_000
                )
            }
            Result.success(Unit)
        } catch (e: TelegramApiException) {
            Result.failure(e)
        } catch (e: Exception) {
            Log.w(TAG, "sendMessage failed: ${e.javaClass.simpleName}")
            Result.failure(TelegramApiException.NetworkFailure())
        }
    }

    private fun splitForTelegram(text: String): List<String> {
        if (text.length <= TELEGRAM_MAX_MESSAGE_LENGTH) return listOf(text)
        val result = mutableListOf<String>()
        var remaining = text
        while (remaining.length > TELEGRAM_MAX_MESSAGE_LENGTH) {
            val slice = remaining.take(TELEGRAM_MAX_MESSAGE_LENGTH)
            val splitAt = slice.lastIndexOf('\n').takeIf { it > TELEGRAM_MAX_MESSAGE_LENGTH / 2 }
                ?: slice.lastIndexOf(' ').takeIf { it > TELEGRAM_MAX_MESSAGE_LENGTH / 2 }
                ?: TELEGRAM_MAX_MESSAGE_LENGTH
            result.add(remaining.substring(0, splitAt).trim())
            remaining = remaining.substring(splitAt).trim()
        }
        if (remaining.isNotEmpty()) result.add(remaining)
        return result
    }

    private fun executeRequest(
        token: String,
        method: String,
        httpMethod: String,
        jsonBody: String?,
        readTimeoutMs: Int
    ): JSONObject {
        val url = URL("https", TELEGRAM_API_HOST, "/bot$token/$method")
        if (url.protocol != "https" || url.host != TELEGRAM_API_HOST) {
            throw TelegramApiException.NetworkFailure()
        }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = httpMethod
            connectTimeout = 12_000
            readTimeout = readTimeoutMs
            useCaches = false
            setRequestProperty("Accept", "application/json")
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
        }
        return try {
            if (jsonBody != null) {
                conn.outputStream.use { out ->
                    out.write(jsonBody.toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code == 401 || code == 404) {
                throw TelegramApiException.Unauthorized()
            }
            if (code == 429) {
                val retryAfter = runCatching {
                    JSONObject(body).optJSONObject("parameters")?.optInt("retry_after", 5) ?: 5
                }.getOrDefault(5)
                throw TelegramApiException.RateLimited(retryAfter)
            }
            if (code !in 200..299) {
                Log.w(TAG, "Telegram API $method returned HTTP $code")
                throw TelegramApiException.NetworkFailure()
            }

            val json = JSONObject(body)
            if (!json.optBoolean("ok", false)) {
                val errorCode = json.optInt("error_code", 0)
                if (errorCode == 401 || errorCode == 404) {
                    throw TelegramApiException.Unauthorized()
                }
                throw TelegramApiException.NetworkFailure()
            }
            json
        } catch (e: IOException) {
            throw TelegramApiException.NetworkFailure()
        } finally {
            conn.disconnect()
        }
    }
}
