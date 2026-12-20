package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC")
    fun observeSessions(): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): ChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ChatSessionEntity)

    @Query("UPDATE chat_sessions SET title = :title, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun updateSessionTitle(sessionId: String, title: String, updatedAt: Long)

    @Query("UPDATE chat_sessions SET modeName = :modeName, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun updateSessionMode(sessionId: String, modeName: String, updatedAt: Long)

    @Query("UPDATE chat_sessions SET behaviorName = :behaviorName, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun updateSessionBehavior(sessionId: String, behaviorName: String, updatedAt: Long)

    @Query("UPDATE chat_sessions SET updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun touchSession(sessionId: String, updatedAt: Long)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    suspend fun getMessagesOnce(sessionId: String): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE isPendingSync = 1 ORDER BY createdAt ASC")
    suspend fun getPendingSyncMessages(): List<ChatMessageEntity>

    @Query("UPDATE chat_messages SET isPendingSync = 0 WHERE id = :messageId")
    suspend fun markMessageSynced(messageId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_messages WHERE id = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId AND createdAt >= :fromTimestamp")
    suspend fun deleteMessagesFrom(sessionId: String, fromTimestamp: Long)

    // Cognitive Profile & Thinking Memory
    @Query("SELECT * FROM cognitive_profile WHERE id = 'default' LIMIT 1")
    fun observeCognitiveProfile(): Flow<CognitiveProfileEntity?>

    @Query("SELECT * FROM cognitive_profile WHERE id = 'default' LIMIT 1")
    suspend fun getCognitiveProfileOnce(): CognitiveProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCognitiveProfile(profile: CognitiveProfileEntity)

    @Query("DELETE FROM cognitive_profile")
    suspend fun clearCognitiveProfile()

    @Query("SELECT * FROM memory_notes ORDER BY createdAt DESC")
    fun observeMemoryNotes(): Flow<List<MemoryNoteEntity>>

    @Query("SELECT * FROM memory_notes ORDER BY createdAt DESC")
    suspend fun getMemoryNotesOnce(): List<MemoryNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemoryNote(note: MemoryNoteEntity)

    @Query("DELETE FROM memory_notes WHERE id = :noteId")
    suspend fun deleteMemoryNote(noteId: String)

    @Query("DELETE FROM memory_notes")
    suspend fun clearMemoryNotes()

    // Offline Knowledge Vault (Saved Answers)
    @Query("SELECT * FROM saved_answers ORDER BY createdAt DESC")
    fun observeSavedAnswers(): Flow<List<SavedAnswerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedAnswer(answer: SavedAnswerEntity)

    @Query("DELETE FROM saved_answers WHERE id = :answerId")
    suspend fun deleteSavedAnswer(answerId: String)

    @Query("SELECT * FROM chat_messages WHERE role = 'model' AND text LIKE '%' || :query || '%' ORDER BY createdAt DESC LIMIT 12")
    suspend fun searchModelMessages(query: String): List<ChatMessageEntity>

    // Telegram Auto-Reply Rules & Logs
    @Query("SELECT * FROM telegram_rules ORDER BY createdAt DESC")
    fun observeTelegramRules(): Flow<List<TelegramContactRuleEntity>>

    @Query("SELECT * FROM telegram_rules ORDER BY createdAt DESC")
    suspend fun getTelegramRulesOnce(): List<TelegramContactRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTelegramRule(rule: TelegramContactRuleEntity)

    @Query("DELETE FROM telegram_rules WHERE id = :ruleId")
    suspend fun deleteTelegramRule(ruleId: String)

    @Query("SELECT * FROM telegram_logs ORDER BY createdAt DESC LIMIT 40")
    fun observeTelegramLogs(): Flow<List<TelegramReplyLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTelegramLog(log: TelegramReplyLogEntity)

    @Query("DELETE FROM telegram_logs")
    suspend fun clearTelegramLogs()
}
