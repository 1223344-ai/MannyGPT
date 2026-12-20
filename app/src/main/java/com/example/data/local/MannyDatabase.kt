package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        CognitiveProfileEntity::class,
        MemoryNoteEntity::class,
        SavedAnswerEntity::class,
        TelegramContactRuleEntity::class,
        TelegramReplyLogEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class MannyDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        @Volatile
        private var INSTANCE: MannyDatabase? = null

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN mediaPath TEXT")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN mediaMimeType TEXT")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN mediaAspectRatio TEXT")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS telegram_rules (
                        id TEXT NOT NULL PRIMARY KEY,
                        chatId INTEGER,
                        username TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        instruction TEXT NOT NULL,
                        enabled INTEGER NOT NULL,
                        lastIncoming TEXT NOT NULL,
                        lastReply TEXT NOT NULL,
                        lastReplyAt INTEGER,
                        replyCount INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS telegram_logs (
                        id TEXT NOT NULL PRIMARY KEY,
                        chatId INTEGER NOT NULL,
                        senderLabel TEXT NOT NULL,
                        incomingText TEXT NOT NULL,
                        outgoingReply TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): MannyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MannyDatabase::class.java,
                    "manny_gpt_db"
                )
                    .addMigrations(MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
