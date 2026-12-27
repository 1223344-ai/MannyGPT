package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ai.BehaviorStyle
import com.example.ai.InlineAttachmentData
import com.example.ai.MannyAiRepository
import com.example.ai.OfflineRoutingMode
import com.example.ai.OnDeviceAiAvailability
import com.example.ai.OnDeviceDownloadEvent
import com.example.ai.UserFacingAiError
import com.example.ai.WisdomMode
import com.example.ai.classifyAiError
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatRepository
import com.example.data.local.ChatSessionEntity
import com.example.data.local.CognitiveProfileEntity
import com.example.data.local.MannyDatabase
import com.example.data.local.MemoryNoteEntity
import com.example.data.local.SavedAnswerEntity
import com.example.data.local.TelegramContactRuleEntity
import com.example.telegram.TelegramAutoReplyManager
import com.example.telegram.TelegramUiState
import com.example.util.AttachedVideoData
import com.example.util.NetworkMonitor
import com.example.util.copyAndInspectVideo
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "MannyChatViewModel"
private const val MAX_IMAGE_DIMENSION = 1280
private const val MAX_FILE_BYTES = 15 * 1024 * 1024 // 15 MB (< 20 MB Firebase AI limit)
private const val PREFS_UI = "manny_ui_prefs"
private const val KEY_DARK_THEME = "dark_theme"
private const val KEY_BEHAVIOR = "behavior_style"
private const val KEY_OFFLINE_ROUTING = "offline_routing"

data class MannyUiState(
    val sessions: List<ChatSessionEntity> = emptyList(),
    val currentSessionId: String? = null,
    val messages: List<ChatMessageEntity> = emptyList(),
    val wisdomMode: WisdomMode = WisdomMode.FAST,
    val behaviorStyle: BehaviorStyle = BehaviorStyle.ADAPTIVE,
    val offlineRoutingMode: OfflineRoutingMode = OfflineRoutingMode.AUTO_HYBRID,
    val isOnline: Boolean = true,
    val onDeviceStatus: OnDeviceAiAvailability = OnDeviceAiAvailability.UNAVAILABLE,
    val onDeviceDownloadProgress: Int? = null,
    val cognitiveProfile: CognitiveProfileEntity = CognitiveProfileEntity(),
    val memoryNotes: List<MemoryNoteEntity> = emptyList(),
    val savedAnswers: List<SavedAnswerEntity> = emptyList(),
    val offlineMatches: List<ChatMessageEntity> = emptyList(),
    val isDarkTheme: Boolean = true,
    val isLoading: Boolean = false,
    val streamingText: String = "",
    val attachedImageBitmap: Bitmap? = null,
    val attachedImagePath: String? = null,
    val attachedFile: InlineAttachmentData? = null,
    val attachedVideo: AttachedVideoData? = null,
    val errorMessage: String? = null,
    val infoBanner: String? = null,
    val lastFailedPrompt: String? = null
) {
    val isGenerating: Boolean get() = isLoading || streamingText.isNotEmpty()
    val hasAttachment: Boolean
        get() = attachedImageBitmap != null || attachedFile != null || attachedVideo != null
}

@OptIn(ExperimentalCoroutinesApi::class)
class MannyChatViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs by lazy {
        application.getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE)
    }

    private val networkMonitor by lazy { NetworkMonitor(application) }

    private val chatRepository: ChatRepository by lazy {
        val db = MannyDatabase.getInstance(application)
        ChatRepository(db.chatDao())
    }

    private val aiRepository: MannyAiRepository by lazy {
        MannyAiRepository()
    }

    private val telegramManager: TelegramAutoReplyManager by lazy {
        TelegramAutoReplyManager(
            app = application,
            chatRepository = chatRepository,
            aiRepository = aiRepository,
            scope = viewModelScope
        )
    }

    val telegramState: StateFlow<TelegramUiState>
        get() = telegramManager.uiState

    private val _uiState = MutableStateFlow(
        MannyUiState(
            isDarkTheme = prefs.getBoolean(KEY_DARK_THEME, true),
            behaviorStyle = BehaviorStyle.fromName(prefs.getString(KEY_BEHAVIOR, BehaviorStyle.ADAPTIVE.name)),
            offlineRoutingMode = runCatching {
                OfflineRoutingMode.valueOf(
                    prefs.getString(KEY_OFFLINE_ROUTING, OfflineRoutingMode.AUTO_HYBRID.name)
                        ?: OfflineRoutingMode.AUTO_HYBRID.name
                )
            }.getOrDefault(OfflineRoutingMode.AUTO_HYBRID)
        )
    )
    val uiState: StateFlow<MannyUiState> = _uiState.asStateFlow()

    private val activeSessionIdFlow = MutableStateFlow<String?>(null)
    private var generationJob: Job? = null
    private var analysisJob: Job? = null
    private var lastFailedUserMessageId: String? = null
    private var lastFailedBitmap: Bitmap? = null
    private var lastFailedImagePath: String? = null
    private var lastFailedFile: InlineAttachmentData? = null
    private var lastFailedVideo: AttachedVideoData? = null
    private var isFlushingQueue = false

    init {
        viewModelScope.launch {
            chatRepository.observeSessions().collect { sessions ->
                _uiState.update { it.copy(sessions = sessions) }
            }
        }
        viewModelScope.launch {
            activeSessionIdFlow
                .flatMapLatest { sessionId ->
                    if (sessionId == null) flowOf(emptyList())
                    else chatRepository.observeMessages(sessionId)
                }
                .collect { messages ->
                    _uiState.update { it.copy(messages = messages) }
                }
        }
        viewModelScope.launch {
            chatRepository.observeCognitiveProfile().collect { profile ->
                _uiState.update { it.copy(cognitiveProfile = profile ?: CognitiveProfileEntity()) }
            }
        }
        viewModelScope.launch {
            chatRepository.observeMemoryNotes().collect { notes ->
                _uiState.update { it.copy(memoryNotes = notes) }
            }
        }
        viewModelScope.launch {
            chatRepository.observeSavedAnswers().collect { saved ->
                _uiState.update { it.copy(savedAnswers = saved) }
            }
        }
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
                if (online) {
                    _uiState.update { it.copy(offlineMatches = emptyList(), infoBanner = null) }
                    flushPendingOfflineMessages()
                }
            }
        }
        refreshOnDeviceStatus()
        // Touch lazy manager so active Telegram auto-reply polling resumes if previously enabled.
        telegramManager
    }

    override fun onCleared() {
        super.onCleared()
        telegramManager.release()
        networkMonitor.release()
    }

    fun connectTelegram(token: String) = telegramManager.connect(token)
    fun disconnectTelegram() = telegramManager.disconnect()
    fun setTelegramAutoReplyEnabled(enabled: Boolean) = telegramManager.setAutoReplyEnabled(enabled)
    fun updateTelegramDefaultInstruction(text: String) = telegramManager.updateDefaultInstruction(text)
    fun saveTelegramRule(
        existingId: String?,
        targetInput: String,
        displayName: String,
        instruction: String,
        knownChatId: Long? = null,
        enabled: Boolean = true
    ): String? = telegramManager.saveRule(
        existingId = existingId,
        targetInput = targetInput,
        displayName = displayName,
        instruction = instruction,
        knownChatId = knownChatId,
        enabled = enabled
    )
    fun toggleTelegramRuleEnabled(rule: TelegramContactRuleEntity) = telegramManager.toggleRuleEnabled(rule)
    fun deleteTelegramRule(ruleId: String) = telegramManager.deleteRule(ruleId)
    fun clearTelegramLogs() = telegramManager.clearLogs()
    fun checkTelegramNow() = telegramManager.checkNow()
    fun clearTelegramBanner() = telegramManager.clearBanner()

    fun refreshOnDeviceStatus() {
        viewModelScope.launch {
            val status = aiRepository.checkOnDeviceAvailability()
            _uiState.update { it.copy(onDeviceStatus = status) }
        }
    }

    fun downloadOnDeviceModel() {
        val status = _uiState.value.onDeviceStatus
        if (status != OnDeviceAiAvailability.DOWNLOADABLE) return
        viewModelScope.launch {
            _uiState.update { it.copy(onDeviceStatus = OnDeviceAiAvailability.DOWNLOADING, onDeviceDownloadProgress = 0) }
            aiRepository.downloadOnDeviceModel().collect { event ->
                when (event) {
                    is OnDeviceDownloadEvent.Progress -> {
                        val percent = event.totalBytes?.takeIf { it > 0 }?.let { total ->
                            ((event.downloadedBytes * 100L) / total).toInt().coerceIn(0, 99)
                        }
                        _uiState.update { it.copy(onDeviceDownloadProgress = percent ?: 50) }
                    }
                    OnDeviceDownloadEvent.Completed -> {
                        _uiState.update {
                            it.copy(
                                onDeviceStatus = OnDeviceAiAvailability.AVAILABLE,
                                onDeviceDownloadProgress = null
                            )
                        }
                    }
                    is OnDeviceDownloadEvent.Failed -> {
                        val app = getApplication<Application>()
                        _uiState.update {
                            it.copy(
                                onDeviceStatus = OnDeviceAiAvailability.DOWNLOADABLE,
                                onDeviceDownloadProgress = null,
                                errorMessage = app.getString(R.string.on_device_download_failed)
                            )
                        }
                    }
                }
            }
        }
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        prefs.edit().putBoolean(KEY_DARK_THEME, next).apply()
        _uiState.update { it.copy(isDarkTheme = next) }
    }

    fun setBehaviorStyle(style: BehaviorStyle) {
        prefs.edit().putString(KEY_BEHAVIOR, style.name).apply()
        _uiState.update { it.copy(behaviorStyle = style) }
        val sessionId = _uiState.value.currentSessionId ?: return
        viewModelScope.launch {
            chatRepository.updateSessionBehavior(sessionId, style.name)
        }
    }

    fun setOfflineRoutingMode(mode: OfflineRoutingMode) {
        prefs.edit().putString(KEY_OFFLINE_ROUTING, mode.name).apply()
        _uiState.update { it.copy(offlineRoutingMode = mode) }
    }

    fun toggleAutoLearnThinking() {
        viewModelScope.launch {
            val current = chatRepository.getCognitiveProfileOnce()
            chatRepository.saveCognitiveProfile(
                current.copy(autoLearnEnabled = !current.autoLearnEnabled)
            )
        }
    }

    fun addCustomMemoryNote(content: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            chatRepository.addMemoryNote(
                category = app.getString(R.string.memory_category_custom),
                content = content
            )
        }
    }

    fun deleteMemoryNote(noteId: String) {
        viewModelScope.launch {
            chatRepository.deleteMemoryNote(noteId)
        }
    }

    fun resetCognitiveMemory() {
        viewModelScope.launch {
            chatRepository.resetCognitiveMemory()
        }
    }

    fun saveAnswerOffline(text: String) {
        val sessionId = _uiState.value.currentSessionId
        val title = buildChatTitle(text.lineSequence().firstOrNull { it.isNotBlank() } ?: text)
        viewModelScope.launch {
            chatRepository.saveAnswerOffline(title = title, content = text, sessionId = sessionId)
        }
    }

    fun deleteSavedAnswer(answerId: String) {
        viewModelScope.launch {
            chatRepository.deleteSavedAnswer(answerId)
        }
    }

    fun startNewChat() {
        stopGeneration()
        lastFailedUserMessageId = null
        lastFailedBitmap = null
        lastFailedImagePath = null
        lastFailedFile = null
        lastFailedVideo = null
        activeSessionIdFlow.value = null
        _uiState.update {
            it.copy(
                currentSessionId = null,
                messages = emptyList(),
                isLoading = false,
                streamingText = "",
                attachedImageBitmap = null,
                attachedImagePath = null,
                attachedFile = null,
                attachedVideo = null,
                offlineMatches = emptyList(),
                errorMessage = null,
                infoBanner = null,
                lastFailedPrompt = null
            )
        }
    }

    fun selectSession(sessionId: String) {
        if (sessionId == _uiState.value.currentSessionId) return
        stopGeneration()
        lastFailedUserMessageId = null
        lastFailedBitmap = null
        lastFailedImagePath = null
        lastFailedFile = null
        lastFailedVideo = null
        activeSessionIdFlow.value = sessionId
        _uiState.update {
            it.copy(
                currentSessionId = sessionId,
                isLoading = false,
                streamingText = "",
                offlineMatches = emptyList(),
                errorMessage = null,
                infoBanner = null,
                lastFailedPrompt = null
            )
        }
        viewModelScope.launch {
            val session = chatRepository.getSession(sessionId)
            if (session != null) {
                _uiState.update {
                    it.copy(
                        wisdomMode = WisdomMode.fromName(session.modeName),
                        behaviorStyle = BehaviorStyle.fromName(session.behaviorName)
                    )
                }
            }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            if (_uiState.value.currentSessionId == sessionId) {
                startNewChat()
            }
            chatRepository.deleteSession(sessionId)
        }
    }

    fun setWisdomMode(mode: WisdomMode) {
        _uiState.update { it.copy(wisdomMode = mode) }
        val sessionId = _uiState.value.currentSessionId ?: return
        viewModelScope.launch {
            chatRepository.updateSessionMode(sessionId, mode.name)
        }
    }

    fun attachImageUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                decodeAndPersistImage(uri)
            }
            if (result != null) {
                val (bitmap, path) = result
                _uiState.update {
                    it.copy(
                        attachedImageBitmap = bitmap,
                        attachedImagePath = path,
                        attachedFile = null,
                        attachedVideo = null,
                        errorMessage = null
                    )
                }
            }
        }
    }

    fun attachCameraBitmap(bitmap: Bitmap) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                persistBitmap(bitmap)
            }
            if (result != null) {
                val (scaledBitmap, path) = result
                _uiState.update {
                    it.copy(
                        attachedImageBitmap = scaledBitmap,
                        attachedImagePath = path,
                        attachedFile = null,
                        attachedVideo = null,
                        errorMessage = null
                    )
                }
            }
        }
    }

    fun attachDocumentUri(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                readDocument(uri)
            }
            result.onSuccess { data ->
                _uiState.update {
                    it.copy(
                        attachedFile = data,
                        attachedImageBitmap = null,
                        attachedImagePath = null,
                        attachedVideo = null,
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                val message = when (err.message) {
                    "TOO_LARGE" -> app.getString(R.string.file_too_large)
                    else -> app.getString(R.string.file_read_error)
                }
                _uiState.update { it.copy(errorMessage = message) }
            }
        }
    }

    fun attachVideoUri(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                copyAndInspectVideo(app, uri)
            }
            result.onSuccess { video ->
                _uiState.update {
                    it.copy(
                        attachedVideo = video,
                        attachedImageBitmap = null,
                        attachedImagePath = null,
                        attachedFile = null,
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                val message = when (err.message) {
                    "TOO_LARGE" -> app.getString(R.string.video_too_large)
                    else -> app.getString(R.string.video_read_error)
                }
                _uiState.update { it.copy(errorMessage = message) }
            }
        }
    }

    fun clearAttachment() {
        _uiState.update {
            it.copy(
                attachedImageBitmap = null,
                attachedImagePath = null,
                attachedFile = null,
                attachedVideo = null
            )
        }
    }

    fun sendMessage(rawText: String) {
        val trimmed = rawText.trim()
        val stateSnapshot = _uiState.value
        val attachedBitmap = stateSnapshot.attachedImageBitmap
        val attachedPath = stateSnapshot.attachedImagePath
        val attachedFile = stateSnapshot.attachedFile
        val attachedVideo = stateSnapshot.attachedVideo
        if (trimmed.isEmpty() && attachedBitmap == null && attachedFile == null && attachedVideo == null) return
        if (stateSnapshot.isGenerating) return

        val app = getApplication<Application>()
        val promptText = trimmed.ifEmpty {
            if (attachedVideo != null) app.getString(R.string.video_question_fallback)
            else app.getString(R.string.image_question_fallback)
        }
        val mode = stateSnapshot.wisdomMode
        val behavior = stateSnapshot.behaviorStyle
        val isOnline = stateSnapshot.isOnline
        val onDeviceAvailable = stateSnapshot.onDeviceStatus == OnDeviceAiAvailability.AVAILABLE

        if (!isOnline && !(onDeviceAvailable && attachedFile == null && attachedVideo == null)) {
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        attachedImageBitmap = null,
                        attachedImagePath = null,
                        attachedFile = null,
                        attachedVideo = null,
                        errorMessage = null
                    )
                }
                var sessionId = _uiState.value.currentSessionId
                if (sessionId == null) {
                    val session = chatRepository.createSession(
                        title = buildChatTitle(promptText),
                        modeName = mode.name,
                        behaviorName = behavior.name
                    )
                    sessionId = session.id
                    activeSessionIdFlow.value = sessionId
                    _uiState.update { it.copy(currentSessionId = sessionId) }
                }
                chatRepository.addMessage(
                    sessionId = sessionId,
                    role = "user",
                    text = promptText,
                    imagePath = attachedPath,
                    mediaPath = attachedVideo?.path,
                    mediaMimeType = attachedVideo?.mimeType,
                    attachmentName = attachedFile?.displayName ?: attachedVideo?.displayName,
                    isPendingSync = true
                )
                val keyword = promptText.split(Regex("\\s+")).firstOrNull { it.length >= 4 } ?: promptText
                val localMatches = withContext(Dispatchers.IO) {
                    if (keyword.isNotBlank()) chatRepository.searchModelMessages(keyword) else emptyList()
                }
                _uiState.update {
                    it.copy(
                        offlineMatches = localMatches,
                        infoBanner = app.getString(R.string.offline_queued_banner)
                    )
                }
            }
            return
        }

        generationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    streamingText = "",
                    attachedImageBitmap = null,
                    attachedImagePath = null,
                    attachedFile = null,
                    attachedVideo = null,
                    offlineMatches = emptyList(),
                    errorMessage = null,
                    infoBanner = null,
                    lastFailedPrompt = null
                )
            }

            var insertedUserMessageId: String? = null
            try {
                lastFailedUserMessageId?.let { failedId ->
                    chatRepository.deleteMessageById(failedId)
                    lastFailedUserMessageId = null
                }

                var sessionId = _uiState.value.currentSessionId
                val priorHistory: List<ChatMessageEntity>

                if (sessionId == null) {
                    val title = buildChatTitle(promptText)
                    val session = chatRepository.createSession(
                        title = title,
                        modeName = mode.name,
                        behaviorName = behavior.name
                    )
                    sessionId = session.id
                    activeSessionIdFlow.value = sessionId
                    _uiState.update { it.copy(currentSessionId = sessionId) }
                    priorHistory = emptyList()
                } else {
                    priorHistory = chatRepository.getMessagesOnce(sessionId)
                    if (priorHistory.isEmpty()) {
                        chatRepository.updateSessionTitle(sessionId, buildChatTitle(promptText))
                    }
                }

                val savedUserMsg = chatRepository.addMessage(
                    sessionId = sessionId,
                    role = "user",
                    text = promptText,
                    imagePath = attachedPath,
                    mediaPath = attachedVideo?.path,
                    mediaMimeType = attachedVideo?.mimeType,
                    attachmentName = attachedFile?.displayName ?: attachedVideo?.displayName
                )
                insertedUserMessageId = savedUserMsg.id

                val inlinePayload = attachedFile ?: attachedVideo?.let { video ->
                    withContext(Dispatchers.IO) {
                        val file = File(video.path)
                        if (file.exists() && file.length() <= 18L * 1024L * 1024L) {
                            InlineAttachmentData(
                                bytes = file.readBytes(),
                                mimeType = video.mimeType,
                                displayName = video.displayName
                            )
                        } else null
                    }
                }

                val profile = stateSnapshot.cognitiveProfile
                val notes = stateSnapshot.memoryNotes
                var lastChunkEmitMs = 0L

                val result = aiRepository.streamReply(
                    historyMessages = priorHistory,
                    userText = promptText,
                    attachedBitmap = attachedBitmap,
                    attachedFile = inlinePayload,
                    mode = mode,
                    behavior = behavior,
                    cognitiveProfile = profile,
                    memoryNotes = notes,
                    preferOnDevice = stateSnapshot.offlineRoutingMode == OfflineRoutingMode.PREFER_ON_DEVICE,
                    isOnline = isOnline,
                    onChunk = { accumulated ->
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (lastChunkEmitMs == 0L || now - lastChunkEmitMs >= 36L) {
                            lastChunkEmitMs = now
                            _uiState.update { state ->
                                if (state.isLoading || state.streamingText != accumulated) {
                                    state.copy(isLoading = false, streamingText = accumulated)
                                } else {
                                    state
                                }
                            }
                        }
                    }
                )

                if (result.text.isNotBlank()) {
                    chatRepository.addMessage(
                        sessionId = sessionId,
                        role = "model",
                        text = result.text.trim(),
                        sourceLabel = if (result.usedOnDevice) app.getString(R.string.source_on_device) else null
                    )
                    lastFailedUserMessageId = null
                    _uiState.update {
                        it.copy(isLoading = false, streamingText = "")
                    }

                    if (isOnline && !result.usedOnDevice && profile.autoLearnEnabled) {
                        triggerBackgroundCognitiveLearning(sessionId)
                    }
                } else {
                    lastFailedUserMessageId = insertedUserMessageId
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            streamingText = "",
                            errorMessage = app.getString(R.string.error_empty_response),
                            lastFailedPrompt = promptText
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "MannyGPT response timed out", e)
                lastFailedUserMessageId = insertedUserMessageId
                lastFailedBitmap = attachedBitmap
                lastFailedImagePath = attachedPath
                lastFailedFile = attachedFile
                lastFailedVideo = attachedVideo
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        streamingText = "",
                        errorMessage = app.getString(R.string.error_timeout),
                        lastFailedPrompt = promptText
                    )
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isLoading = false, streamingText = "") }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "MannyGPT inference failed", e)
                lastFailedUserMessageId = insertedUserMessageId
                lastFailedBitmap = attachedBitmap
                lastFailedImagePath = attachedPath
                lastFailedFile = attachedFile
                lastFailedVideo = attachedVideo
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        streamingText = "",
                        errorMessage = formatAiError(
                            e = e,
                            fallback = app.getString(R.string.error_generic)
                        ),
                        lastFailedPrompt = promptText
                    )
                }
            }
        }
    }

    private fun flushPendingOfflineMessages() {
        if (isFlushingQueue || _uiState.value.isGenerating) return
        viewModelScope.launch {
            isFlushingQueue = true
            try {
                val pendingList = chatRepository.getPendingSyncMessages()
                for (pending in pendingList) {
                    if (!_uiState.value.isOnline) break
                    val session = chatRepository.getSession(pending.sessionId)
                    val mode = WisdomMode.fromName(session?.modeName)
                    val behavior = BehaviorStyle.fromName(session?.behaviorName)
                    val priorHistory = chatRepository.getMessagesOnce(pending.sessionId)
                        .filter { it.id != pending.id && it.createdAt < pending.createdAt }
                    val bitmap = pending.imagePath?.let { path ->
                        withContext(Dispatchers.IO) {
                            File(path).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) }
                        }
                    }
                    val profile = chatRepository.getCognitiveProfileOnce()
                    val notes = chatRepository.getMemoryNotesOnce()

                    val result = aiRepository.streamReply(
                        historyMessages = priorHistory,
                        userText = pending.text,
                        attachedBitmap = bitmap,
                        attachedFile = null,
                        mode = mode,
                        behavior = behavior,
                        cognitiveProfile = profile,
                        memoryNotes = notes,
                        preferOnDevice = false,
                        isOnline = true,
                        onChunk = { accumulated ->
                            if (pending.sessionId == _uiState.value.currentSessionId) {
                                _uiState.update { it.copy(streamingText = accumulated) }
                            }
                        }
                    )
                    if (result.text.isNotBlank()) {
                        chatRepository.markMessageSynced(pending.id)
                        chatRepository.addMessage(
                            sessionId = pending.sessionId,
                            role = "model",
                            text = result.text.trim()
                        )
                        _uiState.update { it.copy(streamingText = "") }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Auto-flush of offline messages deferred: ${e.message}")
                _uiState.update { it.copy(streamingText = "") }
            } finally {
                isFlushingQueue = false
            }
        }
    }

    private fun triggerBackgroundCognitiveLearning(sessionId: String) {
        val app = getApplication<Application>()
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            try {
                val sessionMsgs = chatRepository.getMessagesOnce(sessionId)
                val userTexts = sessionMsgs.filter { it.role == "user" }.map { it.text }
                if (userTexts.isEmpty()) return@launch

                val currentProfile = chatRepository.getCognitiveProfileOnce()
                val nextCount = currentProfile.analyzedTurnCount + 1
                // Analyze on first message and then every 2 user turns to keep latency/quota minimal
                if (nextCount > 1 && nextCount % 2 != 0) {
                    chatRepository.saveCognitiveProfile(currentProfile.copy(analyzedTurnCount = nextCount))
                    return@launch
                }

                val existingNotes = chatRepository.getMemoryNotesOnce()
                val update = aiRepository.analyzeUserThinking(
                    recentUserMessages = userTexts,
                    currentProfile = currentProfile,
                    existingNotes = existingNotes
                )
                if (update != null) {
                    chatRepository.saveCognitiveProfile(
                        currentProfile.copy(
                            thinkingStyle = update.thinkingStyle.ifBlank { currentProfile.thinkingStyle },
                            preferredDepth = update.preferredDepth.ifBlank { currentProfile.preferredDepth },
                            preferredTone = update.preferredTone.ifBlank { currentProfile.preferredTone },
                            reasoningPattern = update.reasoningPattern.ifBlank { currentProfile.reasoningPattern },
                            analyzedTurnCount = nextCount
                        )
                    )
                    update.newInsight?.let { insight ->
                        chatRepository.addMemoryNote(
                            category = app.getString(R.string.memory_category_thinking),
                            content = insight
                        )
                    }
                } else {
                    chatRepository.saveCognitiveProfile(currentProfile.copy(analyzedTurnCount = nextCount))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cognitive profile update skipped: ${e.message}")
            }
        }
    }

    fun regenerateLastResponse() {
        val messages = _uiState.value.messages
        val sessionId = _uiState.value.currentSessionId ?: return
        if (_uiState.value.isGenerating || messages.isEmpty()) return

        val lastUserIndex = messages.indexOfLast { it.role == "user" }
        if (lastUserIndex == -1) return
        val lastUserMessage = messages[lastUserIndex]

        viewModelScope.launch {
            chatRepository.deleteMessagesFrom(sessionId, lastUserMessage.createdAt)
            lastFailedUserMessageId = null
            sendMessage(lastUserMessage.text)
        }
    }

    fun prepareEditMessage(message: ChatMessageEntity): String {
        val sessionId = _uiState.value.currentSessionId ?: return message.text
        if (_uiState.value.isGenerating) return message.text
        viewModelScope.launch {
            chatRepository.deleteMessagesFrom(sessionId, message.createdAt)
            lastFailedUserMessageId = null
        }
        return message.text
    }

    fun stopGeneration() {
        val partial = _uiState.value.streamingText.trim()
        val sessionId = _uiState.value.currentSessionId
        generationJob?.cancel()
        generationJob = null
        _uiState.update { it.copy(isLoading = false, streamingText = "") }
        if (partial.isNotEmpty() && sessionId != null) {
            lastFailedUserMessageId = null
            viewModelScope.launch {
                chatRepository.addMessage(
                    sessionId = sessionId,
                    role = "model",
                    text = partial
                )
            }
        }
    }

    fun retryLastPrompt() {
        val lastPrompt = _uiState.value.lastFailedPrompt ?: return
        val retryBitmap = lastFailedBitmap
        val retryImagePath = lastFailedImagePath
        val retryFile = lastFailedFile
        val retryVideo = lastFailedVideo
        lastFailedBitmap = null
        lastFailedImagePath = null
        lastFailedFile = null
        lastFailedVideo = null
        _uiState.update {
            it.copy(
                errorMessage = null,
                lastFailedPrompt = null,
                attachedImageBitmap = retryBitmap ?: it.attachedImageBitmap,
                attachedImagePath = retryImagePath ?: it.attachedImagePath,
                attachedFile = retryFile ?: it.attachedFile,
                attachedVideo = retryVideo ?: it.attachedVideo
            )
        }
        sendMessage(lastPrompt)
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun dismissInfoBanner() {
        _uiState.update { it.copy(infoBanner = null, offlineMatches = emptyList()) }
    }

    private fun formatAiError(
        e: Exception,
        fallback: String
    ): String {
        val app = getApplication<Application>()
        return when (classifyAiError(e)) {
            UserFacingAiError.APP_CHECK -> app.getString(R.string.error_app_check_403)
            UserFacingAiError.TIMEOUT -> app.getString(R.string.error_timeout)
            UserFacingAiError.NETWORK -> app.getString(R.string.error_network_unstable)
            UserFacingAiError.SERVER_BUSY -> app.getString(R.string.error_server_busy)
            UserFacingAiError.CONTENT_FILTERED -> app.getString(R.string.error_content_filtered)
            UserFacingAiError.INVALID_REQUEST -> app.getString(R.string.error_invalid_request)
            UserFacingAiError.GENERIC -> fallback
        }
    }

    private fun buildChatTitle(prompt: String): String {
        val singleLine = prompt.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        return if (singleLine.length <= 42) singleLine else singleLine.take(39) + "…"
    }

    private fun decodeAndPersistImage(uri: Uri): Pair<Bitmap, String>? {
        return try {
            val resolver = getApplication<Application>().contentResolver
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }

            var sampleSize = 1
            val maxDim = maxOf(boundsOptions.outWidth, boundsOptions.outHeight)
            while (maxDim / sampleSize > MAX_IMAGE_DIMENSION) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            persistBitmap(decoded)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode attached image", e)
            null
        }
    }

    private fun persistBitmap(bitmap: Bitmap): Pair<Bitmap, String>? {
        return try {
            val maxDim = maxOf(bitmap.width, bitmap.height)
            val scaled = if (maxDim > MAX_IMAGE_DIMENSION) {
                val scale = MAX_IMAGE_DIMENSION.toFloat() / maxDim.toFloat()
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }
            val dir = File(getApplication<Application>().filesDir, "attachments").apply { mkdirs() }
            val file = File(dir, "img_${UUID.randomUUID()}.jpg")
            FileOutputStream(file).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            scaled to file.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist bitmap", e)
            null
        }
    }

    private fun readDocument(uri: Uri): Result<InlineAttachmentData> {
        return try {
            val resolver = getApplication<Application>().contentResolver
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
            var displayName = "document"
            var reportedSize = -1L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        displayName = cursor.getString(idx) ?: displayName
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            }
            if (reportedSize > MAX_FILE_BYTES) {
                return Result.failure(IllegalStateException("TOO_LARGE"))
            }
            val input = resolver.openInputStream(uri)
                ?: return Result.failure(IllegalStateException("EMPTY"))
            val buffer = ByteArray(16 * 1024)
            val output = ByteArrayOutputStream()
            var totalRead = 0
            input.use { stream ->
                while (true) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    totalRead += read
                    if (totalRead > MAX_FILE_BYTES) {
                        return Result.failure(IllegalStateException("TOO_LARGE"))
                    }
                    output.write(buffer, 0, read)
                }
            }
            val bytes = output.toByteArray()
            if (bytes.isEmpty()) {
                return Result.failure(IllegalStateException("EMPTY"))
            }
            Result.success(InlineAttachmentData(bytes = bytes, mimeType = mimeType, displayName = displayName))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read document", e)
            Result.failure(e)
        }
    }
}
