package pl.tatamuminka.zorza.data

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

/**
 * Minimal, dependency-free PDF text extractor for text-based PDFs.
 *
 * Supports content streams (raw or FlateDecode) with literal `(...)` and hex
 * `<...>` strings shown by Tj / TJ / ' / " operators. It does not decode
 * ToUnicode CMaps of subset fonts, so PDFs using non-Latin custom encodings
 * may lose or garble characters (limitation documented in the UI).
 */
object PdfTextExtractor {
    private const val MAX_STREAM_BYTES = 2 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 8 * 1024 * 1024
    private const val MAX_STREAMS = 200

    fun extract(bytes: ByteArray): String {
        val out = StringBuilder()
        val raw = String(bytes, StandardCharsets.ISO_8859_1)
        var index = 0
        var streams = 0
        var consumed = 0
        while (streams < MAX_STREAMS && consumed < MAX_TOTAL_BYTES) {
            val streamPos = raw.indexOf("stream", index)
            if (streamPos < 0) break
            val dictStart = raw.lastIndexOf("<<", streamPos).coerceAtLeast(0)
            val dict = raw.substring(dictStart, streamPos)
            val isImage = dict.contains("/Subtype /Image") || dict.contains("/DCTDecode")
            val isFlate = dict.contains("/FlateDecode")
            var dataStart = streamPos + "stream".length
            if (raw.startsWith("\r\n", dataStart)) dataStart += 2
            else if (raw.startsWith("\n", dataStart) || raw.startsWith("\r", dataStart)) dataStart += 1
            val endPos = raw.indexOf("endstream", dataStart)
            if (endPos < 0) break
            index = endPos + "endstream".length
            if (isImage) {
                streams++
                continue
            }
            val streamBytes = bytes.copyOfRange(dataStart.coerceAtMost(bytes.size), endPos.coerceAtMost(bytes.size))
            val content = if (isFlate) inflate(streamBytes) ?: continue else streamBytes
            consumed += content.size
            val text = extractContentText(String(content, StandardCharsets.ISO_8859_1))
            if (text.isNotBlank()) {
                if (out.isNotEmpty()) out.append('\n')
                out.append(text)
            }
            streams++
        }
        return out.toString().trim()
    }

    private fun inflate(data: ByteArray): ByteArray? {
        val inflater = Inflater()
        return try {
            inflater.setInput(data)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (!inflater.finished()) {
                val read = inflater.inflate(buffer)
                if (read == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                    continue
                }
                total += read
                if (total > MAX_STREAM_BYTES) break
                out.write(buffer, 0, read)
            }
            if (out.size() == 0) null else out.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            inflater.end()
        }
    }

    /** Parses a page content stream and returns visible text. */
    internal fun extractContentText(content: String): String {
        val result = StringBuilder()
        val operands = ArrayList<String>()
        var i = 0
        val n = content.length
        var inArray = false
        var pendingArray: StringBuilder? = null

        fun emitLineBreak() {
            if (result.isNotEmpty() && result.last() != '\n') result.append('\n')
        }

        fun collect() {
            val text = operands.joinToString("")
            if (text.isNotEmpty()) {
                if (result.isNotEmpty() && result.last() != '\n' && result.last() != ' ') result.append(' ')
                result.append(text)
            }
        }

        while (i < n) {
            val c = content[i]
            when {
                c == '(' -> {
                    val parsed = readLiteral(content, i)
                    if (pendingArray != null) pendingArray.append(parsed.first) else operands.add(parsed.first)
                    i = parsed.second
                }
                c == '<' && !content.startsWith("<<", i) -> {
                    val end = content.indexOf('>', i + 1)
                    if (end < 0) { i = n; continue }
                    val value = decodeHex(content.substring(i + 1, end))
                    if (pendingArray != null) pendingArray.append(value) else operands.add(value)
                    i = end + 1
                }
                c == '[' -> {
                    inArray = true
                    pendingArray = StringBuilder()
                    i++
                }
                c == ']' -> {
                    inArray = false
                    pendingArray?.let { operands.add(it.toString()) }
                    pendingArray = null
                    i++
                }
                c.isWhitespace() -> i++
                c == '%' -> {
                    val end = content.indexOf('\n', i)
                    i = if (end < 0) n else end + 1
                }
                c.isLetter() || c == '\'' || c == '"' -> {
                    val start = i
                    while (i < n && !content[i].isWhitespace() && content[i] !in "()<>[]{}/%") i++
                    val op = content.substring(start, i)
                    when (op) {
                        "Tj", "TJ" -> {
                            collect()
                            operands.clear()
                        }
                        "'", "\"" -> {
                            emitLineBreak()
                            collect()
                            operands.clear()
                        }
                        "Td", "TD", "T*", "ET" -> {
                            emitLineBreak()
                            operands.clear()
                        }
                        "Tf", "Tm", "Tw", "Tc", "Tz", "TL", "Tr", "Ts" -> operands.clear()
                        else -> Unit
                    }
                }
                else -> i++
            }
        }
        // normalize whitespace
        return result.toString()
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), " ")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex(" ?\\n ?"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun readLiteral(content: String, start: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = start + 1
        var depth = 1
        val n = content.length
        while (i < n && depth > 0) {
            val c = content[i]
            when {
                c == '\\' && i + 1 < n -> {
                    val next = content[i + 1]
                    when (next) {
                        'n' -> { sb.append('\n'); i += 2 }
                        'r' -> { sb.append('\r'); i += 2 }
                        't' -> { sb.append('\t'); i += 2 }
                        'b' -> { sb.append('\b'); i += 2 }
                        'f' -> { sb.append('\u000C'); i += 2 }
                        '(', ')', '\\' -> { sb.append(next); i += 2 }
                        '\r', '\n' -> { i += 2 } // line continuation
                        in '0'..'7' -> {
                            var value = 0
                            var k = 0
                            var j = i + 1
                            while (j < n && k < 3 && content[j] in '0'..'7') {
                                value = value * 8 + (content[j] - '0')
                                j++
                                k++
                            }
                            sb.append((value and 0xFF).toChar())
                            i = j
                        }
                        else -> { sb.append(next); i += 2 }
                    }
                }
                c == '(' -> { depth++; sb.append(c); i++ }
                c == ')' -> { depth--; if (depth > 0) sb.append(c); i++ }
                else -> { sb.append(c); i++ }
            }
        }
        return sb.toString() to i
    }

    private fun decodeHex(hex: String): String {
        val clean = hex.filter { !it.isWhitespace() }
        val bytes = ByteArray(clean.length / 2)
        for (index in bytes.indices) {
            val hi = Character.digit(clean[index * 2], 16)
            val lo = Character.digit(clean[index * 2 + 1], 16)
            bytes[index] = (((hi.takeIf { it >= 0 } ?: 0) shl 4) or (lo.takeIf { it >= 0 } ?: 0)).toByte()
        }
        // UTF-16BE with BOM
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        }
        return String(bytes, StandardCharsets.ISO_8859_1)
    }
}
