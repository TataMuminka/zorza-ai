package pl.tatamuminka.zorza.markdown

/** Block-level markdown elements. */
sealed interface MdBlock {
    data class Paragraph(val inlines: List<MdInline>) : MdBlock
    data class Heading(val level: Int, val inlines: List<MdInline>) : MdBlock
    data class CodeBlock(val language: String?, val code: String) : MdBlock
    data class ListBlock(val ordered: Boolean, val items: List<ListItem>) : MdBlock
    data class Quote(val inlines: List<MdInline>) : MdBlock
    data object Divider : MdBlock
}

data class ListItem(val indent: Int, val inlines: List<MdInline>)

/** Inline markdown elements. */
sealed interface MdInline {
    data class Text(val text: String) : MdInline
    data class Bold(val children: List<MdInline>) : MdInline
    data class Italic(val children: List<MdInline>) : MdInline
    data class Strike(val children: List<MdInline>) : MdInline
    data class Code(val text: String) : MdInline
    data class Link(val children: List<MdInline>, val url: String) : MdInline
}

/**
 * Small, dependency-free markdown parser tuned for model output: paragraphs,
 * headings, fenced code blocks, bullet/numbered lists, quotes and inline
 * emphasis/code/links. Unclosed code fences are tolerated (streaming).
 */
object Markdown {

    private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
    private val BULLET = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val NUMBERED = Regex("^(\\s*)\\d+[.)]\\s+(.*)$")
    private val DIVIDER = Regex("^([-*_]\\s*){3,}$")

    fun parse(source: String): List<MdBlock> {
        val lines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = ArrayList<MdBlock>()
        val paragraph = StringBuilder()
        var i = 0

        fun flushParagraph() {
            if (paragraph.isNotEmpty()) {
                blocks += MdBlock.Paragraph(parseInline(paragraph.toString().trim()))
                paragraph.clear()
            }
        }

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            // Fenced code block (tolerates a missing closing fence).
            if (trimmed.startsWith("```")) {
                flushParagraph()
                val language = trimmed.removePrefix("```").trim().takeIf { it.isNotEmpty() }
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    code.append(lines[i]).append('\n')
                    i++
                }
                if (i < lines.size) i++ // consume closing fence
                blocks += MdBlock.CodeBlock(language, code.toString().trimEnd('\n'))
                continue
            }

            if (line.isBlank()) {
                flushParagraph()
                i++
                continue
            }

            val heading = HEADING.matchEntire(trimmed)
            if (heading != null) {
                flushParagraph()
                blocks += MdBlock.Heading(
                    level = heading.groupValues[1].length,
                    inlines = parseInline(heading.groupValues[2].trim()),
                )
                i++
                continue
            }

            if (DIVIDER.matches(trimmed)) {
                flushParagraph()
                blocks += MdBlock.Divider
                i++
                continue
            }

            if (trimmed.startsWith(">")) {
                flushParagraph()
                val quoted = StringBuilder()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    val text = lines[i].trim().removePrefix(">").removePrefix(" ")
                    if (quoted.isNotEmpty()) quoted.append('\n')
                    quoted.append(text)
                    i++
                }
                blocks += MdBlock.Quote(parseInline(quoted.toString()))
                continue
            }

            val bullet = BULLET.matchEntire(line)
            if (bullet != null) {
                flushParagraph()
                val items = ArrayList<ListItem>()
                while (i < lines.size) {
                    val match = BULLET.matchEntire(lines[i]) ?: break
                    items += ListItem(indentLevel(match.groupValues[1]), parseInline(match.groupValues[2].trim()))
                    i++
                }
                blocks += MdBlock.ListBlock(ordered = false, items = items)
                continue
            }

            val numbered = NUMBERED.matchEntire(line)
            if (numbered != null) {
                flushParagraph()
                val items = ArrayList<ListItem>()
                while (i < lines.size) {
                    val match = NUMBERED.matchEntire(lines[i]) ?: break
                    items += ListItem(indentLevel(match.groupValues[1]), parseInline(match.groupValues[2].trim()))
                    i++
                }
                blocks += MdBlock.ListBlock(ordered = true, items = items)
                continue
            }

            if (paragraph.isNotEmpty()) paragraph.append('\n')
            paragraph.append(trimmed)
            i++
        }
        flushParagraph()
        return blocks
    }

    private fun indentLevel(spaces: String): Int = (spaces.length / 2).coerceIn(0, 6)

    fun parseInline(text: String): List<MdInline> {
        val out = ArrayList<MdInline>()
        val buffer = StringBuilder()
        var i = 0
        val n = text.length

        // Precomputed next-occurrence tables: link scanning stays linear even
        // for pathological input like "[[[[[..." streamed token by token.
        val nextBracketClose = IntArray(n + 1) { -1 }
        val nextParenClose = IntArray(n + 1) { -1 }
        var nb = -1
        var np = -1
        for (k in n - 1 downTo 0) {
            if (text[k] == ']') nb = k
            if (text[k] == ')') np = k
            nextBracketClose[k] = nb
            nextParenClose[k] = np
        }

        // Once a closing marker does not exist after some position it never
        // exists later either, so repeated scans can short-circuit.
        var noTicks1 = false
        var noTicks2 = false
        var noDoubleStar = false
        var noDoubleUnderscore = false
        var noStrike = false
        var noStar = false
        var noUnderscore = false

        fun flush() {
            if (buffer.isNotEmpty()) {
                out += MdInline.Text(buffer.toString())
                buffer.clear()
            }
        }

        while (i < n) {
            val c = text[i]
            when {
                c == '`' -> {
                    val ticks = if (text.startsWith("``", i)) 2 else 1
                    val marker = "`".repeat(ticks)
                    val end = when {
                        ticks == 1 && noTicks1 -> -1
                        ticks == 2 && noTicks2 -> -1
                        else -> {
                            val found = text.indexOf(marker, i + ticks)
                            if (found < 0) {
                                if (ticks == 1) noTicks1 = true else noTicks2 = true
                            }
                            found
                        }
                    }
                    if (end > i + ticks - 1 && end >= 0) {
                        flush()
                        out += MdInline.Code(text.substring(i + ticks, end))
                        i = end + ticks
                    } else {
                        buffer.append(c)
                        i++
                    }
                }

                text.startsWith("**", i) || text.startsWith("__", i) -> {
                    val marker = text.substring(i, i + 2)
                    val skipped = if (marker == "**") noDoubleStar else noDoubleUnderscore
                    val end = if (skipped) -1 else text.indexOf(marker, i + 2).also {
                        if (it < 0) { if (marker == "**") noDoubleStar = true else noDoubleUnderscore = true }
                    }
                    if (end > i + 1) {
                        flush()
                        out += MdInline.Bold(parseInline(text.substring(i + 2, end)))
                        i = end + 2
                    } else {
                        buffer.append(c)
                        i++
                    }
                }

                text.startsWith("~~", i) -> {
                    val end = if (noStrike) -1 else text.indexOf("~~", i + 2).also {
                        if (it < 0) noStrike = true
                    }
                    if (end > i + 1) {
                        flush()
                        out += MdInline.Strike(parseInline(text.substring(i + 2, end)))
                        i = end + 2
                    } else {
                        buffer.append(c)
                        i++
                    }
                }

                c == '*' || c == '_' -> {
                    val intraword = c == '_' && i > 0 && text[i - 1].isLetterOrDigit()
                    if (intraword) {
                        buffer.append(c)
                        i++
                        continue
                    }
                    val skipped = if (c == '*') noStar else noUnderscore
                    val end = if (skipped) -1 else findClosing(text, i + 1, c).also {
                        if (it < 0) { if (c == '*') noStar = true else noUnderscore = true }
                    }
                    if (end > i) {
                        flush()
                        out += MdInline.Italic(parseInline(text.substring(i + 1, end)))
                        i = end + 1
                    } else {
                        buffer.append(c)
                        i++
                    }
                }

                c == '[' -> {
                    val close = if (i + 1 <= n) nextBracketClose[i + 1] else -1
                    if (close > i && close + 1 < n && text[close + 1] == '(') {
                        val urlEnd = if (close + 2 <= n) nextParenClose[close + 2] else -1
                        if (urlEnd > close) {
                            flush()
                            val label = text.substring(i + 1, close)
                            val url = text.substring(close + 2, urlEnd)
                            out += MdInline.Link(parseInline(label), url)
                            i = urlEnd + 1
                            continue
                        }
                    }
                    buffer.append(c)
                    i++
                }

                else -> {
                    buffer.append(c)
                    i++
                }
            }
        }
        flush()
        return out
    }

    private fun findClosing(text: String, from: Int, marker: Char): Int {
        var j = from
        while (j < text.length) {
            if (text[j] == marker) {
                val doubled = (j + 1 < text.length && text[j + 1] == marker) ||
                    (j > 0 && text[j - 1] == marker)
                if (!doubled && j > from) return j
            }
            j++
        }
        return -1
    }
}
