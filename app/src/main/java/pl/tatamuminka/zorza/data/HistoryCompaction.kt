package pl.tatamuminka.zorza.data

/** Pure helpers selecting which old messages should be folded into the summary. */
object HistoryCompaction {
    const val KEEP_LAST_MESSAGES = 4

    fun messagesToCompress(
        messages: List<MessageEntity>,
        summaryUpToId: Long,
        keepLast: Int = KEEP_LAST_MESSAGES,
    ): List<MessageEntity> {
        if (messages.size <= keepLast) return emptyList()
        val keepIds = messages.takeLast(keepLast).map { it.id }.toSet()
        return messages.filter { it.id > summaryUpToId && it.id !in keepIds }
    }

    /** Rough token estimate: about 4 characters per token for Polish/English text. */
    fun estimateTokens(messages: List<MessageEntity>): Int =
        (messages.sumOf { it.text.length } + 3) / 4
}
