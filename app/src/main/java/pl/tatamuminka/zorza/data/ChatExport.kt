package pl.tatamuminka.zorza.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ExportedMessage(
    val role: String,
    val text: String,
    val thinkSecs: Float? = null,
    val truncated: Boolean = false,
    val thinkText: String? = null,
    val sources: List<WebSource>? = null,
    val attachments: List<Attachment>? = null,
)

@Serializable
data class ExportedConversation(
    val formatVersion: Int = 1,
    val title: String,
    val systemPrompt: String = "",
    val messages: List<ExportedMessage> = emptyList(),
)

/** JSON export/import and Markdown sharing of conversations. */
object ChatExport {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(conversation: ConversationEntity, messages: List<MessageEntity>): String {
        val dto = ExportedConversation(
            title = conversation.title,
            systemPrompt = conversation.systemPrompt,
            messages = messages.map {
                ExportedMessage(
                    role = it.role,
                    text = it.text,
                    thinkSecs = it.thinkSecs,
                    truncated = it.truncated,
                    thinkText = it.thinkText,
                    sources = WebSources.decode(it.sources).takeIf { list -> list.isNotEmpty() },
                    attachments = Attachments.decode(it.attachments).filter { a -> a.kind != "image" }.takeIf { list -> list.isNotEmpty() },
                )
            },
        )
        return json.encodeToString(ExportedConversation.serializer(), dto)
    }

    const val FORMAT_VERSION = 1
    const val MAX_MESSAGES = 5000
    const val MAX_TITLE_CHARS = 200
    const val MAX_MESSAGE_CHARS = 500_000

    fun decode(text: String): ExportedConversation? =
        runCatching { json.decodeFromString(ExportedConversation.serializer(), text) }
            .getOrNull()
            ?.takeIf { dto ->
                dto.formatVersion == FORMAT_VERSION &&
                    (dto.title.isNotBlank() || dto.messages.isNotEmpty()) &&
                    dto.title.length <= MAX_TITLE_CHARS &&
                    dto.messages.size <= MAX_MESSAGES &&
                    dto.messages.all { msg ->
                        msg.text.length <= MAX_MESSAGE_CHARS &&
                            (msg.thinkText?.length ?: 0) <= MAX_MESSAGE_CHARS &&
                            (msg.sources?.size ?: 0) <= 20 &&
                            msg.sources.orEmpty().all {
                                it.title.length <= 160 && it.url.length <= 2048 &&
                                    it.snippet.length <= 300 && it.content.length <= WebSources.MAX_CONTENT_CHARS
                            } &&
                            msg.attachments.orEmpty().size <= Attachments.MAX_ATTACHMENTS &&
                            msg.attachments.orEmpty().all {
                                it.name.length <= 200 && it.text.length <= Attachments.MAX_STORED_CHARS &&
                                    (it.kind == "text" || it.kind == "pdf")
                            }
                    }
            }

    fun toMarkdown(title: String, messages: List<MessageEntity>): String = buildString {
        append("# ").append(title.ifBlank { "Rozmowa" }).append("\n\n")
        messages.forEach { message ->
            if (message.role == "user") {
                append("**Użytkownik:**\n\n")
            } else {
                append("**Asystent:**\n\n")
            }
            append(message.text.trim()).append("\n\n")
        }
    }

    /**
     * Builds a short conversation title from the first line of the first user
     * message. Returns an empty string when there is nothing to derive.
     */
    fun autoTitle(text: String, maxLength: Int = 48): String {
        val firstLine = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        val collapsed = firstLine.replace(Regex("\\s+"), " ").trim()
        if (collapsed.isEmpty()) return ""
        return if (collapsed.length <= maxLength) collapsed else collapsed.take(maxLength - 1).trimEnd() + "…"
    }
}
