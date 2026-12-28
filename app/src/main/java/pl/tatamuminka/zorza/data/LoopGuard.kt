package pl.tatamuminka.zorza.data

/**
 * Detects degenerate repetition loops in streamed model output (a local model
 * repeating the same word, line or paragraph). Purely syntactic: it inspects
 * the tail of the generated text, so it cannot rely on token ids.
 */
object LoopGuard {

    /** Thrown inside the generation collector to stop a looping answer. */
    class RepetitionLoopException : Exception("Repetition loop detected")

    private const val TAIL_CHARS = 1600

    /** True when the end of [text] looks like a stuck repetition loop. */
    fun checkTail(text: String): Boolean {
        if (text.trimEnd().length < 40) return false
        // Keep trailing whitespace: repeated blocks often end with a space or newline.
        val window = if (text.length > TAIL_CHARS) text.substring(text.length - TAIL_CHARS) else text

        // 1) Flood of a single character (e.g. "aaaaaaaa…" or "=====").
        val lastChar = window.last()
        if (!lastChar.isWhitespace() && window.takeLastWhile { it == lastChar }.length >= 40) return true

        // 2) Short block repeated many times: "nie nie nie …" or "very very …".
        for (p in 2..5) {
            if (window.length < p * 8) break
            if (repeats(window, p, 8)) {
                val block = window.substring(window.length - p)
                if (block.count { it.isLetterOrDigit() } >= 2) return true
            }
        }

        // 3) Sentence/phrase repeated 4 times: 6..150 chars.
        for (p in 6..150) {
            if (window.length < p * 4) break
            if (repeats(window, p, 4)) {
                val block = window.substring(window.length - p)
                if (block.count { it.isLetterOrDigit() } >= 3) return true
            }
        }

        // 4) Whole paragraph repeated 3 times: 151..400 chars.
        for (p in 151..400) {
            if (window.length < p * 3) break
            if (repeats(window, p, 3)) {
                val block = window.substring(window.length - p)
                if (block.count { it.isLetterOrDigit() } >= 20) return true
            }
        }

        // 5) The same line repeated 5 times in a row.
        val lines = window.lines().filter { it.isNotBlank() }
        if (lines.size >= 5) {
            val candidate = lines.last().trim()
            if (candidate.length >= 3 && lines.takeLast(5).all { it.trim() == candidate }) return true
        }
        return false
    }

    /** True when the last [times] blocks of length [period] at the end are identical. */
    private fun repeats(window: String, period: Int, times: Int): Boolean {
        val end = window.length
        if (end < period * times) return false
        val start = end - period * times
        return window.regionMatches(start, window, start + period, period * (times - 1))
    }

    /** Convenience helper used by the streaming loop. */
    fun combineTail(raw: CharSequence, pending: CharSequence): String {
        val rawSuffix = if (raw.length > TAIL_CHARS) raw.substring(raw.length - TAIL_CHARS) else raw.toString()
        return rawSuffix + pending
    }
}
