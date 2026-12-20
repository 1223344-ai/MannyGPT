package com.example

import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.WisdomMode
import com.example.ai.configureAppCheck
import com.example.data.local.ChatRepository
import com.example.data.local.MannyDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("MannyGPT", appName)
    }

    @Test
    fun `room database creates session and saves messages`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MannyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ChatRepository(db.chatDao())

        val session = repo.createSession("Привет", WisdomMode.FAST.name)
        repo.addMessage(session.id, "user", "привет")
        repo.addMessage(session.id, "model", "Здравствуй!")

        val messages = repo.observeMessages(session.id).first()
        assertEquals(2, messages.size)
        assertEquals("привет", messages[0].text)
        assertEquals("Здравствуй!", messages[1].text)
        db.close()
    }

    @Test
    fun `app check configures without throwing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", "test-token-123")
        configureAppCheck(context, intent)
        val prefs = context.getSharedPreferences(
            "com.google.firebase.appcheck.debug.store." +
                com.google.firebase.FirebaseApp.getInstance().persistenceKey,
            Context.MODE_PRIVATE
        )
        assertNotNull(prefs.getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null))
    }

    @Test
    fun `alternating history drops trailing and duplicate user turns`() {
        val repo = com.example.ai.MannyAiRepository()
        val messages = listOf(
            com.example.data.local.ChatMessageEntity(sessionId = "s1", role = "user", text = "привет"),
            com.example.data.local.ChatMessageEntity(sessionId = "s1", role = "model", text = "Здравствуй!"),
            com.example.data.local.ChatMessageEntity(sessionId = "s1", role = "user", text = "как дела"),
            com.example.data.local.ChatMessageEntity(sessionId = "s1", role = "user", text = "повтор")
        )
        val sanitized = repo.buildAlternatingHistory(messages)
        assertEquals(2, sanitized.size)
        assertEquals("user", sanitized[0].role)
        assertEquals("model", sanitized[1].role)
    }

    @Test
    fun `wisdom mode resolves smart and falls back cleanly`() {
        assertEquals(WisdomMode.FAST, WisdomMode.fromName(null))
        assertEquals(WisdomMode.FAST, WisdomMode.fromName("UNKNOWN"))
        assertEquals(WisdomMode.SMART, WisdomMode.fromName("SMART"))
        assertEquals(WisdomMode.DEEP, WisdomMode.fromName("DEEP"))
    }

    @Test
    fun `cognitive profile memory notes and offline queue persist cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MannyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ChatRepository(db.chatDao())

        repo.saveCognitiveProfile(
            com.example.data.local.CognitiveProfileEntity(
                thinkingStyle = "Системно-практическое",
                preferredDepth = "Кратко",
                preferredTone = "На ты",
                reasoningPattern = "От сути к шагам"
            )
        )
        repo.addMemoryNote("Мышление", "Любит живые аналогии")
        repo.addMemoryNote("Мышление", "любит живые аналогии") // deduped

        assertEquals(1, repo.getMemoryNotesOnce().size)
        assertEquals("Системно-практическое", repo.getCognitiveProfileOnce().thinkingStyle)

        val session = repo.createSession("Офлайн тест", WisdomMode.FAST.name, com.example.ai.BehaviorStyle.STRATEGIST.name)
        val pending = repo.addMessage(session.id, "user", "посчитай бюджет", isPendingSync = true)
        assertEquals(1, repo.getPendingSyncMessages().size)
        repo.markMessageSynced(pending.id)
        assertEquals(0, repo.getPendingSyncMessages().size)

        repo.saveAnswerOffline("Бюджет", "Шаг 1: запиши траты", session.id)
        assertEquals(1, repo.observeSavedAnswers().first().size)

        db.close()
    }

    @Test
    fun `personalized system instruction embeds behavior and cognitive profile`() {
        val aiRepo = com.example.ai.MannyAiRepository()
        val profile = com.example.data.local.CognitiveProfileEntity(
            thinkingStyle = "Образное",
            preferredDepth = "Коротко",
            preferredTone = "Живой",
            reasoningPattern = "Через примеры"
        )
        val notes = listOf(
            com.example.data.local.MemoryNoteEntity(category = "Правило", content = "Без шаблонных вступлений")
        )
        val prompt = aiRepo.buildPersonalizedSystemInstruction(
            behavior = com.example.ai.BehaviorStyle.CREATIVE,
            profile = profile,
            memoryNotes = notes
        )
        org.junit.Assert.assertTrue(prompt.contains("UNCONVENTIONAL CREATIVE"))
        org.junit.Assert.assertTrue(prompt.contains("Образное"))
        org.junit.Assert.assertTrue(prompt.contains("Без шаблонных вступлений"))
    }

    @Test
    fun `latex cleanup strips math dollar signs while keeping code and currency`() {
        assertEquals(
            "Переменные y,y и формула x² + 1/2 = 5",
            com.example.ui.components.cleanLatexToPlainText(
                "Переменные \$y,\$y\$ и формула \$x^2 + \\frac{1}{2} = 5\$"
            )
        )
        assertEquals(
            "Цена от \$10 до \$20, а переменная `\$PATH` не тронута",
            com.example.ui.components.cleanLatexToPlainText(
                "Цена от \$10 до \$20, а переменная `\$PATH` не тронута"
            )
        )
    }

    @Test
    fun `markdown parser builds structured tables and visual diagram steps`() {
        val sample = """
            ### Сравнение
            | Вариант | Скорость | Сложность |
            | --- | --- | --- |
            | Первый | Быстро | Низкая |
            | Второй | Средне | Средняя |

            ```diagram
            Идея -> Прототип -> Запуск
            ```
        """.trimIndent()

        val blocks = com.example.ui.components.parseMarkdownBlocks(sample)
        org.junit.Assert.assertTrue(blocks.any { it is com.example.ui.components.MarkdownBlock.Heading })
        val table = blocks.filterIsInstance<com.example.ui.components.MarkdownBlock.Table>().single()
        assertEquals(listOf("Вариант", "Скорость", "Сложность"), table.headers)
        assertEquals(2, table.rows.size)
        val diagram = blocks.filterIsInstance<com.example.ui.components.MarkdownBlock.Diagram>().single()
        assertEquals(listOf("Идея", "Прототип", "Запуск"), diagram.steps)
    }

    @Test
    fun `technical sdk exceptions classify into user-friendly error categories`() {
        assertEquals(
            com.example.ai.UserFacingAiError.NETWORK,
            com.example.ai.classifyAiError(RuntimeException("Something happened, but had EOF"))
        )
        assertEquals(
            com.example.ai.UserFacingAiError.NETWORK,
            com.example.ai.classifyAiError(
                RuntimeException("wrapper", java.io.EOFException("Unexpected end of ZLIB input stream"))
            )
        )
        assertEquals(
            com.example.ai.UserFacingAiError.TIMEOUT,
            com.example.ai.classifyAiError(java.net.SocketTimeoutException("Read timed out"))
        )
        assertEquals(
            com.example.ai.UserFacingAiError.SERVER_BUSY,
            com.example.ai.classifyAiError(RuntimeException("HTTP 503 Service Unavailable"))
        )
        assertEquals(
            com.example.ai.UserFacingAiError.APP_CHECK,
            com.example.ai.classifyAiError(RuntimeException("App Check token rejected (403)"))
        )
        assertEquals(
            com.example.ai.UserFacingAiError.CONTENT_FILTERED,
            com.example.ai.classifyAiError(RuntimeException("Candidate was blocked due to SAFETY"))
        )
        assertEquals(
            com.example.ai.UserFacingAiError.GENERIC,
            com.example.ai.classifyAiError(RuntimeException("Opaque internal SDK stack trace"))
        )
    }
}
