package pl.tatamuminka.zorza.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatExportTest {

    @Test
    fun autoTitleCollapsesWhitespace() {
        assertEquals("Hello world", ChatExport.autoTitle("Hello   world"))
        assertEquals("First line", ChatExport.autoTitle("\n  First line\nsecond line"))
    }

    @Test
    fun autoTitleTruncatesWithEllipsis() {
        val long = "a".repeat(100)
        val title = ChatExport.autoTitle(long, maxLength = 48)
        assertTrue(title.length <= 48)
        assertTrue(title.endsWith("…"))
    }

    @Test
    fun autoTitleEmptyInput() {
        assertEquals("", ChatExport.autoTitle("   \n  "))
    }

    @Test
    fun exportImportRoundTrip() {
        val conversation = ConversationEntity(id = 7, title = "Test chat", systemPrompt = "Be brief")
        val messages = listOf(
            MessageEntity(id = 1, conversationId = 7, role = "user", text = "Hi"),
            MessageEntity(
                id = 2,
                conversationId = 7,
                role = "assistant",
                text = "Hello!",
                thinkSecs = 1.5f,
                truncated = true,
                thinkText = "thinking steps",
                sources = "[{\"title\":\"Example\",\"url\":\"https://example.com\",\"snippet\":\"snip\"}]",
            ),
        )
        val json = ChatExport.encode(conversation, messages)
        val decoded = ChatExport.decode(json)!!
        assertEquals("Test chat", decoded.title)
        assertEquals("Be brief", decoded.systemPrompt)
        assertEquals(2, decoded.messages.size)
        assertEquals("assistant", decoded.messages[1].role)
        assertEquals(1.5f, decoded.messages[1].thinkSecs)
        assertTrue(decoded.messages[1].truncated)
        assertEquals("thinking steps", decoded.messages[1].thinkText)
        val sources = decoded.messages[1].sources
        assertEquals(1, sources?.size)
        assertEquals("https://example.com", sources?.get(0)?.url)
    }

    @Test
    fun decodeInvalidReturnsNull() {
        assertNull(ChatExport.decode("not json"))
        assertNull(ChatExport.decode("{}"))
    }

    @Test
    fun decodeRejectsUnknownFormatVersionAndOversizedTitle() {
        assertNull(ChatExport.decode("""{"formatVersion":2,"title":"x","messages":[]}"""))
        val longTitle = "a".repeat(ChatExport.MAX_TITLE_CHARS + 1)
        assertNull(ChatExport.decode("""{"title":"$longTitle","messages":[]}"""))
    }

    @Test
    fun markdownContainsTitleAndMessages() {
        val md = ChatExport.toMarkdown(
            "Tytuł",
            listOf(
                MessageEntity(id = 1, conversationId = 1, role = "user", text = "Pytanie"),
                MessageEntity(id = 2, conversationId = 1, role = "assistant", text = "Odpowiedź"),
            ),
        )
        assertTrue(md.contains("# Tytuł"))
        assertTrue(md.contains("Pytanie"))
        assertTrue(md.contains("Odpowiedź"))
    }
}
