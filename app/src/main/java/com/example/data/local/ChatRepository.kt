package com.example.data.local

import kotlinx.coroutines.flow.Flow

class ChatRepository(private val chatDao: ChatDao) {
    fun observeSessions(): Flow<List<ChatSessionEntity>> = chatDao.observeSessions()

    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>> =
        chatDao.observeMessages(sessionId)

    suspend fun getMessagesOnce(sessionId: String): List<ChatMessageEntity> =
        chatDao.getMessagesOnce(sessionId)

    suspend fun getPendingSyncMessages(): List<ChatMessageEntity> =
        chatDao.getPendingSyncMessages()

    suspend fun markMessageSynced(messageId: String) =
        chatDao.markMessageSynced(messageId)

    suspend fun createSession(
        title: String,
        modeName: String,
        behaviorName: String = "ADAPTIVE"
    ): ChatSessionEntity {
        val now = System.currentTimeMillis()
        val session = ChatSessionEntity(
            title = title,
            modeName = modeName,
            behaviorName = behaviorName,
            createdAt = now,
            updatedAt = now
        )
        chatDao.upsertSession(session)
        return session
    }

    suspend fun getSession(sessionId: String): ChatSessionEntity? =
        chatDao.getSessionById(sessionId)

    suspend fun updateSessionTitle(sessionId: String, title: String) {
        chatDao.updateSessionTitle(sessionId, title, System.currentTimeMillis())
    }

    suspend fun updateSessionMode(sessionId: String, modeName: String) {
        chatDao.updateSessionMode(sessionId, modeName, System.currentTimeMillis())
    }

    suspend fun updateSessionBehavior(sessionId: String, behaviorName: String) {
        chatDao.updateSessionBehavior(sessionId, behaviorName, System.currentTimeMillis())
    }

    suspend fun addMessage(
        sessionId: String,
        role: String,
        text: String,
        imagePath: String? = null,
        mediaPath: String? = null,
        mediaMimeType: String? = null,
        mediaAspectRatio: String? = null,
        attachmentName: String? = null,
        isPendingSync: Boolean = false,
        sourceLabel: String? = null
    ): ChatMessageEntity {
        val now = System.currentTimeMillis()
        val entity = ChatMessageEntity(
            sessionId = sessionId,
            role = role,
            text = text,
            imagePath = imagePath,
            mediaPath = mediaPath,
            mediaMimeType = mediaMimeType,
            mediaAspectRatio = mediaAspectRatio,
            attachmentName = attachmentName,
            isPendingSync = isPendingSync,
            sourceLabel = sourceLabel,
            createdAt = now
        )
        chatDao.insertMessage(entity)
        chatDao.touchSession(sessionId, now)
        return entity
    }

    suspend fun deleteMessageById(messageId: String) {
        chatDao.deleteMessageById(messageId)
    }

    suspend fun deleteMessagesFrom(sessionId: String, fromTimestamp: Long) {
        chatDao.deleteMessagesFrom(sessionId, fromTimestamp)
    }

    suspend fun deleteSession(sessionId: String) {
        chatDao.deleteSession(sessionId)
    }

    // Cognitive Profile & Memory
    fun observeCognitiveProfile(): Flow<CognitiveProfileEntity?> =
        chatDao.observeCognitiveProfile()

    suspend fun getCognitiveProfileOnce(): CognitiveProfileEntity =
        chatDao.getCognitiveProfileOnce() ?: CognitiveProfileEntity()

    suspend fun saveCognitiveProfile(profile: CognitiveProfileEntity) {
        chatDao.upsertCognitiveProfile(profile.copy(updatedAt = System.currentTimeMillis()))
    }

    fun observeMemoryNotes(): Flow<List<MemoryNoteEntity>> =
        chatDao.observeMemoryNotes()

    suspend fun getMemoryNotesOnce(): List<MemoryNoteEntity> =
        chatDao.getMemoryNotesOnce()

    suspend fun addMemoryNote(category: String, content: String) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return
        val existing = chatDao.getMemoryNotesOnce()
        if (existing.any { it.content.equals(trimmed, ignoreCase = true) }) return
        chatDao.insertMemoryNote(
            MemoryNoteEntity(category = category, content = trimmed)
        )
    }

    suspend fun deleteMemoryNote(noteId: String) {
        chatDao.deleteMemoryNote(noteId)
    }

    suspend fun resetCognitiveMemory() {
        chatDao.clearCognitiveProfile()
        chatDao.clearMemoryNotes()
    }

    // Offline Knowledge Vault
    fun observeSavedAnswers(): Flow<List<SavedAnswerEntity>> =
        chatDao.observeSavedAnswers()

    suspend fun saveAnswerOffline(title: String, content: String, sessionId: String?) {
        chatDao.insertSavedAnswer(
            SavedAnswerEntity(
                title = title,
                content = content,
                sourceSessionId = sessionId
            )
        )
    }

    suspend fun deleteSavedAnswer(answerId: String) {
        chatDao.deleteSavedAnswer(answerId)
    }

    suspend fun searchModelMessages(query: String): List<ChatMessageEntity> =
        chatDao.searchModelMessages(query)

    // Telegram Auto-Reply Rules & Logs
    fun observeTelegramRules(): Flow<List<TelegramContactRuleEntity>> =
        chatDao.observeTelegramRules()

    suspend fun getTelegramRulesOnce(): List<TelegramContactRuleEntity> =
        chatDao.getTelegramRulesOnce()

    suspend fun upsertTelegramRule(rule: TelegramContactRuleEntity) {
        chatDao.upsertTelegramRule(rule)
    }

    suspend fun deleteTelegramRule(ruleId: String) {
        chatDao.deleteTelegramRule(ruleId)
    }

    fun observeTelegramLogs(): Flow<List<TelegramReplyLogEntity>> =
        chatDao.observeTelegramLogs()

    suspend fun insertTelegramLog(log: TelegramReplyLogEntity) {
        chatDao.insertTelegramLog(log)
    }

    suspend fun clearTelegramLogs() {
        chatDao.clearTelegramLogs()
    }
}
