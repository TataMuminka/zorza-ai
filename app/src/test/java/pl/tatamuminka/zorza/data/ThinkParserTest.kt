package pl.tatamuminka.zorza.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ThinkParserTest {

    @Test
    fun plainAnswerWithoutTags() {
        val split = ThinkParser.split("Hello world")
        assertEquals("", split.think)
        assertEquals("Hello world", split.answer)
    }

    @Test
    fun completeThinkBlock() {
        val split = ThinkParser.split("<think>reasoning here</think>The answer")
        assertEquals("reasoning here", split.think)
        assertEquals("The answer", split.answer)
    }

    @Test
    fun unclosedThinkBlockHidesAnswer() {
        val split = ThinkParser.split("<think>still thinking...")
        assertEquals("still thinking...", split.think)
        assertEquals("", split.answer)
    }

    @Test
    fun partialOpeningTagIsNotShown() {
        val split = ThinkParser.split("Hello <thi")
        assertEquals("", split.think)
        assertEquals("Hello ", split.answer)
    }
}
