package pl.tatamuminka.zorza

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.tatamuminka.zorza.markdown.Markdown
import pl.tatamuminka.zorza.markdown.MdBlock
import pl.tatamuminka.zorza.markdown.MdInline

class MarkdownTest {

    @Test
    fun parsesPlainParagraph() {
        val blocks = Markdown.parse("Hello world")
        assertEquals(1, blocks.size)
        val p = blocks[0] as MdBlock.Paragraph
        assertEquals(listOf(MdInline.Text("Hello world")), p.inlines)
    }

    @Test
    fun parsesFencedCodeBlockWithLanguage() {
        val blocks = Markdown.parse("Intro\n\n```python\nprint(1)\nprint(2)\n```\n\nOutro")
        assertEquals(3, blocks.size)
        val code = blocks[1] as MdBlock.CodeBlock
        assertEquals("python", code.language)
        assertEquals("print(1)\nprint(2)", code.code)
    }

    @Test
    fun toleratesUnclosedCodeFence() {
        val blocks = Markdown.parse("```kotlin\nval a = 1")
        assertEquals(1, blocks.size)
        val code = blocks[0] as MdBlock.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("val a = 1", code.code)
    }

    @Test
    fun parsesBulletListWithIndentLevel() {
        val blocks = Markdown.parse("- one\n  - nested\n- two")
        assertEquals(1, blocks.size)
        val list = blocks[0] as MdBlock.ListBlock
        assertEquals(false, list.ordered)
        assertEquals(3, list.items.size)
        assertEquals(0, list.items[0].indent)
        assertEquals(1, list.items[1].indent)
        assertEquals(0, list.items[2].indent)
    }

    @Test
    fun parsesNumberedList() {
        val blocks = Markdown.parse("1. first\n2. second")
        val list = blocks[0] as MdBlock.ListBlock
        assertTrue(list.ordered)
        assertEquals(2, list.items.size)
    }

    @Test
    fun parsesHeadingAndQuoteAndDivider() {
        val blocks = Markdown.parse("## Title\n\n> quoted text\n\n---")
        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is MdBlock.Heading)
        assertEquals(2, (blocks[0] as MdBlock.Heading).level)
        assertTrue(blocks[1] is MdBlock.Quote)
        assertEquals(MdBlock.Divider, blocks[2])
    }

    @Test
    fun parsesInlineStyles() {
        val inlines = Markdown.parseInline("a **bold** *it* `code` ~~gone~~ end")
        assertTrue(inlines.any { it is MdInline.Bold })
        assertTrue(inlines.any { it is MdInline.Italic })
        assertTrue(inlines.any { it is MdInline.Code && it.text == "code" })
        assertTrue(inlines.any { it is MdInline.Strike })
    }

    @Test
    fun parsesLink() {
        val inlines = Markdown.parseInline("see [site](https://example.com) now")
        val link = inlines.filterIsInstance<MdInline.Link>().single()
        assertEquals("https://example.com", link.url)
        assertEquals(listOf(MdInline.Text("site")), link.children)
    }

    @Test
    fun underscoreInsideWordStaysText() {
        val inlines = Markdown.parseInline("snake_case_name")
        assertEquals(listOf(MdInline.Text("snake_case_name")), inlines)
    }

    @Test
    fun unclosedMarkersAreLiteral() {
        val brackets = "[".repeat(5000)
        val inlines = Markdown.parseInline(brackets)
        assertEquals(listOf(MdInline.Text(brackets)), inlines)
        val stars = "*".repeat(2001)
        assertTrue(Markdown.parseInline(stars).isNotEmpty())
    }
}
