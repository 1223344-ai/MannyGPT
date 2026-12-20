package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val modeName: String,
    val behaviorName: String = "ADAPTIVE",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val sessionId: String,
    val role: String, // "user" or "model"
    val text: String,
    val imagePath: String? = null,
    val mediaPath: String? = null,
    val mediaMimeType: String? = null,
    val mediaAspectRatio: String? = null,
    val attachmentName: String? = null,
    val isPendingSync: Boolean = false,
    val sourceLabel: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cognitive_profile")
data class CognitiveProfileEntity(
    @PrimaryKey val id: String = DEFAULT_PROFILE_ID,
    val thinkingStyle: String = "",
    val preferredDepth: String = "",
    val preferredTone: String = "",
    val reasoningPattern: String = "",
    val autoLearnEnabled: Boolean = true,
    val analyzedTurnCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val hasLearnedInsights: Boolean
        get() = thinkingStyle.isNotBlank() ||
            preferredDepth.isNotBlank() ||
            preferredTone.isNotBlank() ||
            reasoningPattern.isNotBlank()

    companion object {
        const val DEFAULT_PROFILE_ID = "default"
    }
}

@Entity(tableName = "memory_notes")
data class MemoryNoteEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val category: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_answers")
data class SavedAnswerEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val sourceSessionId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "telegram_rules")
data class TelegramContactRuleEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val chatId: Long? = null,
    val username: String = "",
    val displayName: String = "",
    val instruction: String = "",
    val enabled: Boolean = true,
    val lastIncoming: String = "",
    val lastReply: String = "",
    val lastReplyAt: Long? = null,
    val replyCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "telegram_logs")
data class TelegramReplyLogEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val chatId: Long,
    val senderLabel: String,
    val incomingText: String,
    val outgoingReply: String,
    val createdAt: Long = System.currentTimeMillis()
)
