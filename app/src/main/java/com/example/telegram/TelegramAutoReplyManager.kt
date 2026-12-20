package com.example.telegram

import android.app.Application
import android.util.Log
import com.example.R
import com.example.ai.MannyAiRepository
import com.example.data.local.ChatRepository
import com.example.data.local.TelegramContactRuleEntity
import com.example.data.local.TelegramReplyLogEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "TelegramAutoReplyMgr"
private const val POLL_TIMEOUT_SECONDS = 20
private const val POLL_RETRY_DELAY_MS = 4_000L
private const val MAX_MEMORY_TURNS_PER_CHAT = 6

data class TelegramDiscoveredContact(
    val chatId: Long,
    val username: String,
    val displayName: String,
    val lastMessage: String,
    val seenAt: Long = System.currentTimeMillis()
)

data class TelegramUiState(
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val isAutoReplyEnabled: Boolean = false,
    val isCheckingNow: Boolean = false,
    val botUsername: String = "",
    val botDisplayName: String = "",
    val maskedToken: String = "",
    val defaultInstruction: String = "",
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val recentContacts: List<TelegramDiscoveredContact> = emptyList(),
    val rules: List<TelegramContactRuleEntity> = emptyList(),
    val logs: List<TelegramReplyLogEntity> = emptyList()
)

fun normalizeTelegramUsername(raw: String): String =
    raw.trim().removePrefix("@").lowercase()

fun matchTelegramRule(
    rules: List<TelegramContactRuleEntity>,
    chatId: Long,
    username: String
): TelegramContactRuleEntity? {
    val cleanUser = normalizeTelegramUsername(username)
    return rules.firstOrNull { rule ->
        val idMatch = rule.chatId != null && rule.chatId == chatId
        val userMatch = cleanUser.isNotEmpty() &&
            rule.username.isNotBlank() &&
            normalizeTelegramUsername(rule.username) == cleanUser
        idMatch || userMatch
    }
}

class TelegramAutoReplyManager(
    private val app: Application,
    private val chatRepository: ChatRepository,
    private val aiRepository: MannyAiRepository,
    private val scope: CoroutineScope,
    private val tokenStore: TelegramTokenStore = TelegramTokenStore(app),
    private val botClient: TelegramBotClient = TelegramBotClient()
) {
    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<TelegramUiState> = _uiState.asStateFlow()

    private val perChatMemory = mutableMapOf<Long, MutableList<Pair<String, String>>>()
    private var pollingJob: Job? = null
    private var isProcessingBatch = false

    private fun buildInitialState(): TelegramUiState {
        val token = tokenStore.getToken()
        val connected = !token.isNullOrBlank() && tokenStore.botUsername.isNotBlank()
        return TelegramUiState(
            isConnected = connected,
            isAutoReplyEnabled = connected && tokenStore.autoReplyEnabled,
            botUsername = tokenStore.botUsername,
            botDisplayName = tokenStore.botDisplayName,
            maskedToken = maskTelegramToken(token),
            defaultInstruction = tokenStore.defaultInstruction
        )
    }

    init {
        scope.launch {
            chatRepository.observeTelegramRules().collect { rules ->
                _uiState.update { it.copy(rules = rules) }
            }
        }
        scope.launch {
            chatRepository.observeTelegramLogs().collect { logs ->
                _uiState.update { it.copy(logs = logs) }
            }
        }
        if (_uiState.value.isConnected && _uiState.value.isAutoReplyEnabled) {
            startPolling()
        }
    }

    fun connect(rawToken: String) {
        val trimmed = rawToken.trim()
        if (!isValidTelegramToken(trimmed)) {
            _uiState.update {
                it.copy(errorMessage = app.getString(R.string.telegram_err_invalid_token), statusMessage = null)
            }
            return
        }
        scope.launch {
            _uiState.update { it.copy(isConnecting = true, errorMessage = null, statusMessage = null) }
            val result = botClient.verifyBot(trimmed)
            result.onSuccess { botInfo ->
                val saved = tokenStore.saveConnection(trimmed, botInfo.username, botInfo.firstName)
                if (!saved) {
                    _uiState.update {
                        it.copy(
                            isConnecting = false,
                            errorMessage = app.getString(R.string.telegram_err_network)
                        )
                    }
                    return@onSuccess
                }
                tokenStore.autoReplyEnabled = true
                _uiState.update {
                    it.copy(
                        isConnected = true,
                        isConnecting = false,
                        isAutoReplyEnabled = true,
                        botUsername = botInfo.username,
                        botDisplayName = botInfo.firstName,
                        maskedToken = maskTelegramToken(trimmed),
                        statusMessage = app.getString(R.string.telegram_status_connected, botInfo.username),
                        errorMessage = null
                    )
                }
                startPolling()
            }.onFailure { err ->
                val msg = when (err) {
                    is TelegramApiException.InvalidToken -> app.getString(R.string.telegram_err_invalid_token)
                    is TelegramApiException.Unauthorized -> app.getString(R.string.telegram_err_auth)
                    else -> app.getString(R.string.telegram_err_network)
                }
                _uiState.update {
                    it.copy(isConnecting = false, errorMessage = msg, statusMessage = null)
                }
            }
        }
    }

    fun disconnect() {
        stopPolling()
        tokenStore.clearConnection()
        perChatMemory.clear()
        _uiState.update {
            it.copy(
                isConnected = false,
                isConnecting = false,
                isAutoReplyEnabled = false,
                isCheckingNow = false,
                botUsername = "",
                botDisplayName = "",
                maskedToken = "",
                statusMessage = null,
                errorMessage = null,
                recentContacts = emptyList()
            )
        }
    }

    fun setAutoReplyEnabled(enabled: Boolean) {
        if (!_uiState.value.isConnected) return
        tokenStore.autoReplyEnabled = enabled
        _uiState.update { it.copy(isAutoReplyEnabled = enabled, errorMessage = null) }
        if (enabled) startPolling() else stopPolling()
    }

    fun updateDefaultInstruction(instruction: String) {
        val clean = instruction.trim()
        tokenStore.defaultInstruction = clean
        _uiState.update { it.copy(defaultInstruction = clean) }
    }

    fun saveRule(
        existingId: String?,
        targetInput: String,
        displayName: String,
        instruction: String,
        knownChatId: Long? = null,
        enabled: Boolean = true
    ): String? {
        val cleanTarget = targetInput.trim()
        val parsedChatId = knownChatId ?: cleanTarget.toLongOrNull()
        val cleanUsername = if (cleanTarget.toLongOrNull() == null) normalizeTelegramUsername(cleanTarget) else ""
        if (parsedChatId == null && cleanUsername.isEmpty()) {
            return app.getString(R.string.telegram_err_rule_target)
        }
        val cleanInstruction = instruction.trim()
        if (cleanInstruction.isEmpty()) {
            return app.getString(R.string.telegram_err_rule_instruction)
        }
        scope.launch {
            val current = existingId?.let { id -> _uiState.value.rules.firstOrNull { it.id == id } }
            val entity = TelegramContactRuleEntity(
                id = existingId ?: java.util.UUID.randomUUID().toString(),
                chatId = parsedChatId ?: current?.chatId,
                username = cleanUsername.ifEmpty { current?.username.orEmpty() },
                displayName = displayName.trim().ifEmpty { current?.displayName.orEmpty() },
                instruction = cleanInstruction,
                enabled = enabled,
                lastIncoming = current?.lastIncoming.orEmpty(),
                lastReply = current?.lastReply.orEmpty(),
                lastReplyAt = current?.lastReplyAt,
                replyCount = current?.replyCount ?: 0,
                createdAt = current?.createdAt ?: System.currentTimeMillis()
            )
            chatRepository.upsertTelegramRule(entity)
        }
        return null
    }

    fun toggleRuleEnabled(rule: TelegramContactRuleEntity) {
        scope.launch {
            chatRepository.upsertTelegramRule(rule.copy(enabled = !rule.enabled))
        }
    }

    fun deleteRule(ruleId: String) {
        scope.launch {
            chatRepository.deleteTelegramRule(ruleId)
        }
    }

    fun clearLogs() {
        scope.launch {
            chatRepository.clearTelegramLogs()
        }
    }

    fun checkNow() {
        if (!_uiState.value.isConnected || _uiState.value.isCheckingNow) return
        scope.launch {
            _uiState.update { it.copy(isCheckingNow = true, errorMessage = null) }
            val repliedCount = pollOnce(timeoutSeconds = 0)
            if (repliedCount >= 0) {
                _uiState.update {
                    it.copy(
                        isCheckingNow = false,
                        statusMessage = if (repliedCount > 0) {
                            app.getString(R.string.telegram_status_replied, repliedCount)
                        } else {
                            app.getString(R.string.telegram_status_checked)
                        }
                    )
                }
            } else {
                _uiState.update { it.copy(isCheckingNow = false) }
            }
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun release() {
        stopPolling()
    }

    private fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            while (isActive && tokenStore.autoReplyEnabled) {
                val replied = pollOnce(timeoutSeconds = POLL_TIMEOUT_SECONDS)
                if (replied < 0) {
                    delay(POLL_RETRY_DELAY_MS)
                } else {
                    delay(350L)
                }
            }
        }
    }

    private fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    private suspend fun pollOnce(timeoutSeconds: Int): Int {
        if (isProcessingBatch) return 0
        val token = tokenStore.getToken() ?: return -1
        isProcessingBatch = true
        return try {
            val offset = tokenStore.lastUpdateId.let { if (it > 0L) it + 1L else 0L }
            val result = botClient.getUpdates(
                rawToken = token,
                offset = offset,
                timeoutSeconds = timeoutSeconds
            )
            val messages = result.getOrElse { err ->
                when (err) {
                    is TelegramApiException.Unauthorized -> {
                        tokenStore.autoReplyEnabled = false
                        _uiState.update {
                            it.copy(
                                isAutoReplyEnabled = false,
                                errorMessage = app.getString(R.string.telegram_err_auth)
                            )
                        }
                        stopPolling()
                    }
                    is TelegramApiException.RateLimited -> {
                        delay((err.retryAfterSeconds.coerceIn(2, 30)) * 1000L)
                    }
                    else -> {
                        if (timeoutSeconds == 0) {
                            _uiState.update {
                                it.copy(errorMessage = app.getString(R.string.telegram_err_network))
                            }
                        }
                    }
                }
                return -1
            }

            if (messages.isEmpty()) return 0

            val rules = chatRepository.getTelegramRulesOnce()
            var repliedCount = 0
            var maxUpdateId = tokenStore.lastUpdateId

            for (incoming in messages) {
                if (incoming.updateId > maxUpdateId) {
                    maxUpdateId = incoming.updateId
                }
                recordDiscoveredContact(incoming)

                val matched = matchTelegramRule(rules, incoming.chatId, incoming.username)
                if (matched == null || !matched.enabled) continue

                val senderLabel = buildSenderLabel(incoming)
                val history = perChatMemory.getOrPut(incoming.chatId) { mutableListOf() }

                val replyText = try {
                    aiRepository.generateTelegramReply(
                        senderLabel = senderLabel,
                        customInstruction = matched.instruction,
                        fallbackInstruction = tokenStore.defaultInstruction,
                        recentTurns = history.toList(),
                        incomingText = incoming.text
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "AI reply failed for Telegram message", e)
                    ""
                }

                if (replyText.isBlank()) continue

                val sendResult = botClient.sendMessage(token, incoming.chatId, replyText)
                if (sendResult.isSuccess) {
                    repliedCount++
                    history.add("user" to incoming.text)
                    history.add("model" to replyText)
                    while (history.size > MAX_MEMORY_TURNS_PER_CHAT) {
                        history.removeAt(0)
                    }

                    val now = System.currentTimeMillis()
                    chatRepository.upsertTelegramRule(
                        matched.copy(
                            chatId = incoming.chatId,
                            username = matched.username.ifBlank { normalizeTelegramUsername(incoming.username) },
                            displayName = matched.displayName.ifBlank { incoming.displayName },
                            lastIncoming = incoming.text.take(180),
                            lastReply = replyText.take(220),
                            lastReplyAt = now,
                            replyCount = matched.replyCount + 1
                        )
                    )
                    chatRepository.insertTelegramLog(
                        TelegramReplyLogEntity(
                            chatId = incoming.chatId,
                            senderLabel = senderLabel,
                            incomingText = incoming.text.take(500),
                            outgoingReply = replyText.take(800),
                            createdAt = now
                        )
                    )
                    _uiState.update {
                        it.copy(statusMessage = app.getString(R.string.telegram_status_replied, repliedCount))
                    }
                }
            }

            if (maxUpdateId > tokenStore.lastUpdateId) {
                tokenStore.lastUpdateId = maxUpdateId
            }
            repliedCount
        } finally {
            isProcessingBatch = false
        }
    }

    private fun recordDiscoveredContact(msg: TelegramIncomingMessage) {
        val contact = TelegramDiscoveredContact(
            chatId = msg.chatId,
            username = msg.username,
            displayName = msg.displayName,
            lastMessage = msg.text.take(140)
        )
        _uiState.update { state ->
            val updated = (listOf(contact) + state.recentContacts.filterNot { it.chatId == msg.chatId })
                .take(12)
            state.copy(recentContacts = updated)
        }
    }

    private fun buildSenderLabel(msg: TelegramIncomingMessage): String = when {
        msg.displayName.isNotBlank() && msg.username.isNotBlank() -> "${msg.displayName} (@${msg.username})"
        msg.username.isNotBlank() -> "@${msg.username}"
        msg.displayName.isNotBlank() -> msg.displayName
        else -> "ID ${msg.chatId}"
    }
}
