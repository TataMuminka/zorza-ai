package pl.tatamuminka.zorza.data

data class ThinkSplit(val think: String, val answer: String)

/**
 * Splits streamed model output into the reasoning part (inside think tags)
 * and the final answer. Tolerates tags split across chunks and unclosed tags
 * while the model is still reasoning.
 */
object ThinkParser {

    private const val OPEN_TAG = "<think>"
    private const val CLOSE_TAG = "</think>"

    fun split(raw: String): ThinkSplit {
        val open = raw.indexOf(OPEN_TAG)
        if (open < 0) {
            var answer = raw
            for (len in minOf(OPEN_TAG.length - 1, raw.length) downTo 1) {
                if (raw.endsWith(OPEN_TAG.substring(0, len))) {
                    answer = raw.dropLast(len)
                    break
                }
            }
            return ThinkSplit(think = "", answer = answer)
        }
        val close = raw.indexOf(CLOSE_TAG, open + OPEN_TAG.length)
        if (close < 0) {
            val think = raw.substring(open + OPEN_TAG.length)
            val before = raw.substring(0, open).trim()
            return ThinkSplit(think = think, answer = before)
        }
        val think = raw.substring(open + OPEN_TAG.length, close).trim()
        val answer = (raw.substring(0, open) + raw.substring(close + CLOSE_TAG.length)).trimStart()
        return ThinkSplit(think = think, answer = answer)
    }
}
