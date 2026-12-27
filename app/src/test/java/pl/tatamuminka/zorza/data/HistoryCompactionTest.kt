package pl.tatamuminka.zorza.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryCompactionTest {

    private fun msg(id: Long, text: String = "x") =
        MessageEntity(id = id, conversationId = 1, role = "user", text = text)

    @Test
    fun keepsLastMessagesOutOfCompression() {
        val list = (1L..10L).map { msg(it) }
        val toCompress = HistoryCompaction.messagesToCompress(list, summaryUpToId = 0)
        assertEquals((1L..6L).toList(), toCompress.map { it.id })
    }

    @Test
    fun skipsMessagesAlreadyCoveredBySummary() {
        val list = (1L..10L).map { msg(it) }
        val toCompress = HistoryCompaction.messagesToCompress(list, summaryUpToId = 4)
        assertEquals((5L..6L).toList(), toCompress.map { it.id })
    }

    @Test
    fun shortConversationIsNotCompressed() {
        val list = (1L..4L).map { msg(it) }
        assertTrue(HistoryCompaction.messagesToCompress(list, 0).isEmpty())
    }

    @Test
    fun estimatesTokensFromCharacters() {
        val list = listOf(msg(1, "abcd".repeat(100)))
        assertEquals(100, HistoryCompaction.estimateTokens(list))
    }
}
