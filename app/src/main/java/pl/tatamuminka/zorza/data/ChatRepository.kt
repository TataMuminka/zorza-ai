package pl.tatamuminka.zorza.data

import kotlinx.coroutines.flow.Flow

/** Persistence facade for conversations and messages. */
class ChatRepository(private val dao: ChatDao) {

    fun conversations(query: String): Flow<List<ConversationEntity>> =
        if (query.isBlank()) dao.observeConversations() else dao.observeSearch(query.trim())

    suspend fun getConversation(id: Long): ConversationEntity? = dao.getConversation(id)

    suspend fun createConversation(
        title: String,
        systemPrompt: String = "",
        modelPath: String? = null,
    ): Long {
        val now = System.currentTimeMillis()
        return dao.insertConversation(
            ConversationEntity(
                title = title,
                systemPrompt = systemPrompt,
                createdAt = now,
                updatedAt = now,
                modelPath = modelPath,
            ),
        )
    }

    suspend fun addMessage(
        conversationId: Long,
        role: String,
        text: String,
        thinkSecs: Float? = null,
        truncated: Boolean = false,
        thinkText: String? = null,
        sources: String? = null,
        attachments: String? = null,
    ): Long = dao.insertMessage(
        MessageEntity(
            conversationId = conversationId,
            role = role,
            text = text,
            createdAt = System.currentTimeMillis(),
            thinkSecs = thinkSecs,
            truncated = truncated,
            thinkText = thinkText,
            sources = sources,
            attachments = attachments,
        ),
    )

    suspend fun messages(conversationId: Long): List<MessageEntity> = dao.getMessages(conversationId)

    suspend fun updateMessage(
        messageId: Long,
        text: String,
        thinkSecs: Float?,
        truncated: Boolean = false,
        thinkText: String? = null,
        sources: String? = null,
    ) = dao.updateMessage(messageId, text, thinkSecs, truncated, thinkText, sources)

    suspend fun deleteMessage(messageId: Long) = dao.deleteMessage(messageId)

    suspend fun deleteMessagesAfter(conversationId: Long, messageId: Long) =
        dao.deleteMessagesAfter(conversationId, messageId)

    suspend fun setMessageText(messageId: Long, text: String) = dao.setMessageText(messageId, text)

    suspend fun rename(conversationId: Long, title: String) =
        dao.rename(conversationId, title.trim().ifBlank { "…" })

    suspend fun setPinned(conversationId: Long, pinned: Boolean) = dao.setPinned(conversationId, pinned)

    suspend fun setSystemPrompt(conversationId: Long, prompt: String) =
        dao.setSystemPrompt(conversationId, prompt.trim())

    suspend fun setConversationModel(conversationId: Long, path: String?) =
        dao.setModelPath(conversationId, path)

    suspend fun setSummary(conversationId: Long, summary: String, upToMessageId: Long) =
        dao.setSummary(conversationId, summary, upToMessageId)

    suspend fun touch(conversationId: Long) = dao.touch(conversationId, System.currentTimeMillis())

    suspend fun delete(conversationId: Long) {
        dao.deleteMessages(conversationId)
        dao.deleteConversation(conversationId)
    }

    suspend fun exportJson(conversationId: Long): String? {
        val conversation = dao.getConversation(conversationId) ?: return null
        return ChatExport.encode(conversation, dao.getMessages(conversationId))
    }

    /** Imports a conversation from JSON; returns the new conversation id. */
    suspend fun importJson(json: String): Long? {
        if (json.length > MAX_IMPORT_CHARS) return null
        val dto = ChatExport.decode(json) ?: return null
        val id = createConversation(
            title = dto.title.trim().ifBlank { "…" }.take(ChatExport.MAX_TITLE_CHARS),
            systemPrompt = dto.systemPrompt,
        )
        try {
            dto.messages.forEach { message ->
                val role = if (message.role == "user") "user" else "assistant"
                addMessage(
                    id,
                    role,
                    message.text,
                    message.thinkSecs,
                    message.truncated,
                    message.thinkText,
                    WebSources.encode(message.sources.orEmpty()),
                    Attachments.encode(message.attachments.orEmpty()),
                )
            }
        } catch (error: Throwable) {
            // Roll back a partially imported conversation.
            runCatching { delete(id) }
            throw error
        }
        return id
    }

    private companion object {
        /** Hard cap before JSON parsing (20 MB of UTF-16 chars). */
        const val MAX_IMPORT_CHARS = 10_000_000
    }
}
