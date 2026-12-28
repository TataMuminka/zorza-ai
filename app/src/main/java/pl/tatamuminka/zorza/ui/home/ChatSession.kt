package pl.tatamuminka.zorza.ui.home

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.tatamuminka.zorza.R
import pl.tatamuminka.zorza.data.Attachment
import pl.tatamuminka.zorza.data.Attachments
import pl.tatamuminka.zorza.data.ChatExport
import pl.tatamuminka.zorza.data.ChatRepository
import pl.tatamuminka.zorza.data.ConversationEntity
import pl.tatamuminka.zorza.data.DiagLog
import pl.tatamuminka.zorza.data.HistoryCompaction
import pl.tatamuminka.zorza.data.LoopGuard
import pl.tatamuminka.zorza.data.MessageEntity
import pl.tatamuminka.zorza.data.SearchProvider
import pl.tatamuminka.zorza.data.ThinkParser
import pl.tatamuminka.zorza.data.WebSearchClient
import pl.tatamuminka.zorza.data.WebSource
import pl.tatamuminka.zorza.data.WebSources
import pl.tatamuminka.zorza.engine.ChatTurn
import pl.tatamuminka.zorza.engine.EngineController
import pl.tatamuminka.zorza.engine.GenerationParams
import pl.tatamuminka.zorza.engine.ModelStatus
import pl.tatamuminka.zorza.settings.AppSettings
import pl.tatamuminka.zorza.settings.MemoryEntry
import pl.tatamuminka.zorza.settings.MemoryStore
import pl.tatamuminka.zorza.settings.RoleCatalog

private const val STREAM_FLUSH_NANOS = 50_000_000L
private const val DB_SAVE_NANOS = 700_000_000L

enum class AssistantPhase { Thinking, Answering, Done }

sealed interface UiMessage {
    val id: Long

    class User(
        override val id: Long,
        val text: String,
        var dbMessageId: Long? = null,
        val attachments: List<Attachment> = emptyList(),
    ) : UiMessage

    class Assistant(override val id: Long) : UiMessage {
        var phase by mutableStateOf(AssistantPhase.Thinking)
        var thinkSecs by mutableFloatStateOf(0f)
        var text by mutableStateOf("")
        var thinkText by mutableStateOf("")
        var error by mutableStateOf<String?>(null)
        var truncated by mutableStateOf(false)
        var sources: List<WebSource> by mutableStateOf(emptyList())
        var loopStopped by mutableStateOf(false)
        var dbMessageId: Long? = null
    }
}

internal fun MessageEntity.toUiMessage(id: Long): UiMessage =
    if (role == "user") {
        UiMessage.User(id, text, this@toUiMessage.id, Attachments.decode(this@toUiMessage.attachments))
    } else {
        UiMessage.Assistant(id).apply {
            phase = AssistantPhase.Done
            this.text = this@toUiMessage.text
            thinkSecs = this@toUiMessage.thinkSecs ?: 0f
            thinkText = this@toUiMessage.thinkText.orEmpty()
            truncated = this@toUiMessage.truncated
            sources = WebSources.decode(this@toUiMessage.sources)
            dbMessageId = this@toUiMessage.id
        }
    }

/**
 * Holds the active chat (messages, streaming job, conversation) outside the
 * screen composition, so navigating to Settings or rotating the device does
 * not cancel an answer that is being generated.
 */
class ChatSession(
    private val appContext: Context,
    val controller: EngineController,
    val chatRepository: ChatRepository,
    private val scope: CoroutineScope,
) {
    val messages = mutableStateListOf<UiMessage>()
    var nextId by mutableLongStateOf(1L)
    var streaming by mutableStateOf(false)
    var input by mutableStateOf("")
    var contextUse by mutableFloatStateOf(0.02f)
    var contextTokens by mutableIntStateOf(0)
    var contextLimit by mutableIntStateOf(0)
    var currentConversation by mutableStateOf<ConversationEntity?>(null)
    var temporary by mutableStateOf(false)

    /** Files waiting to be sent with the next user message. */
    val pendingAttachments = mutableStateListOf<Attachment>()

    /** Per-conversation model override (null = use the default model from settings). */
    var conversationModelPath by mutableStateOf<String?>(null)

    private var replyJob: Job? = null
    private var compressJob: Job? = null
    private var memoryJob: Job? = null

    /** Persistes memory changes proposed by the automatic memory pass. */
    var onMemoriesUpdate: ((List<MemoryEntry>) -> Unit)? = null
    private var loadJob: Job? = null
    private var loadSeq: Long = 0L

    /** Compressed summary of the older part of the current conversation. */
    var historySummary: String = ""
    var historySummaryUpTo: Long = 0L

    /** Emitted when the UI should follow the growing answer to the bottom. */
    val followRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 16)

    /** Updated by the UI on every composition. */
    var settings: AppSettings = AppSettings()
    var onOpenSettings: () -> Unit = {}
    var isAtBottomProvider: () -> Boolean = { true }

    private val defaultTitle: String get() = appContext.getString(R.string.new_chat)

    fun refreshContextUsage(): Float {
        val nCtx = controller.engine.contextSize()
        val used = controller.engine.tokensUsed()
        contextLimit = nCtx
        contextTokens = used
        return if (nCtx > 0) (used.toFloat() / nCtx).coerceIn(0f, 1f) else 0.02f
    }

    private fun effectiveSystemPrompt(systemPrompt: String, webSources: List<WebSource> = emptyList()): String {
        val base = if (historySummary.isBlank()) {
            systemPrompt.trim()
        } else {
            val header = appContext.getString(R.string.summary_header)
            listOf(systemPrompt.trim(), "$header\n${historySummary.trim()}")
                .filter { it.isNotBlank() }
                .joinToString("\n\n")
        }
        val memoryBlock = if (settings.memoryEnabled) MemoryStore.formatPromptBlock(settings.memories) else ""
        if (webSources.isEmpty()) return listOf(base, memoryBlock).filter { it.isNotBlank() }.joinToString("\n\n")
        val dateLabel = java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(java.util.Date())
        val web = WebSources.formatContext(webSources, dateLabel)
        return listOf(base, memoryBlock, web).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    private suspend fun searchWeb(query: String): List<WebSource> {
        val s = settings
        if (!s.webSearchEnabled || !s.webSearchDefaultOn) return emptyList()
        if (query.isBlank()) return emptyList()
        if (!appContext.resources.getBoolean(R.bool.network_enabled)) return emptyList()
        val provider = SearchProvider.fromKey(s.webSearchProvider)
        if (provider == SearchProvider.SEARXNG && WebSearchClient.normalizeSearxngBase(s.searxngUrl) == null) {
            DiagLog.add("web search skipped: invalid SearXNG URL")
            return emptyList()
        }
        val apiKey = when (provider) {
            SearchProvider.TAVILY -> s.tavilyApiKey
            SearchProvider.BRAVE -> s.braveApiKey
            SearchProvider.EXA -> s.exaApiKey
            else -> ""
        }
        if (provider.needsApiKey && apiKey.isBlank()) {
            DiagLog.add("web search skipped: missing API key for ${provider.key}")
            return emptyList()
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val client = WebSearchClient()
                val found = client.search(
                    query = query.take(300),
                    provider = provider,
                    searxngUrl = s.searxngUrl,
                    maxResults = s.webSearchMaxResults,
                    tavilyKey = s.tavilyApiKey,
                    braveKey = s.braveApiKey,
                    exaKey = s.exaApiKey,
                )
                if (s.webFetchPages && found.isNotEmpty()) {
                    client.enrichWithPages(found, maxPages = 2, maxChars = WebSources.MAX_CONTENT_CHARS)
                } else {
                    found
                }
            }.onFailure { DiagLog.add("web search error: ${it.message}") }
                .getOrDefault(emptyList())
        }
        DiagLog.add("web search: provider=${provider.key}, results=${result.size}, withPages=${result.count { it.content.isNotBlank() }}")
        return result
    }

    /** User turn text with media markers and attachment block for the prompt. */
    private fun buildUserContent(message: UiMessage.User): String {
        val images = message.attachments.filter { it.kind == "image" && !it.path.isNullOrBlank() }
        if (images.isEmpty()) return Attachments.combineUserContent(message.text, message.attachments)
        val builder = StringBuilder()
        images.forEach {
            builder.append("<__media__>\n")
        }
        builder.append("Załączone obrazy: ").append(images.joinToString(", ") { it.name }).append("\n\n")
        builder.append(Attachments.combineUserContent(message.text, message.attachments.filter { it.kind != "image" }))
        return builder.toString()
    }

    /** Image file paths in the same order as the media markers of [buildTurns]. */
    private fun collectImagePaths(): List<String> {
        val paths = ArrayList<String>()
        messages.forEach { message ->
            if (message is UiMessage.User) {
                val dbId = message.dbMessageId ?: Long.MAX_VALUE
                if (dbId > historySummaryUpTo) {
                    message.attachments.forEach { attachment ->
                        if (attachment.kind == "image" && !attachment.path.isNullOrBlank()) paths.add(attachment.path)
                    }
                }
            }
        }
        return paths
    }

    private fun buildTurns(
        systemPrompt: String,
        excludeAssistantId: Long? = null,
        webSources: List<WebSource> = emptyList(),
    ): List<ChatTurn> = buildList {
        val fullSystem = effectiveSystemPrompt(systemPrompt, webSources)
        if (fullSystem.isNotBlank()) add(ChatTurn("system", fullSystem))
        messages.forEach { message ->
            when (message) {
                is UiMessage.User -> {
                    val dbId = message.dbMessageId ?: Long.MAX_VALUE
                    if (dbId > historySummaryUpTo) {
                        add(ChatTurn("user", buildUserContent(message)))
                    }
                }
                is UiMessage.Assistant -> {
                    val dbId = message.dbMessageId ?: Long.MAX_VALUE
                    if (dbId > historySummaryUpTo && message.id != excludeAssistantId && message.text.isNotEmpty()) {
                        add(ChatTurn("assistant", message.text))
                    }
                }
            }
        }
    }

    private fun maybeAutoCompress(convId: Long) {
        if (!settings.autoCompress) return
        if (compressJob?.isActive == true) return
        compressJob = scope.launch {
            runCatching { compressHistory(convId) }
                .onFailure { DiagLog.add("compression error: ${it.message}") }
        }
    }

    /**
     * Folds the oldest messages of the conversation into a local summary once
     * the history takes a large part of the context window. The summary is
     * stored in the conversation and prepended to the system prompt; the last
     * few messages always stay verbatim.
     */
    private suspend fun compressHistory(convId: Long) {
        val conversation = chatRepository.getConversation(convId) ?: return
        val all = chatRepository.messages(convId)
        val toCompress = HistoryCompaction.messagesToCompress(all, conversation.summaryUpToId)
        // Need at least two exchanges before folding anything into the summary.
        if (toCompress.size < 4) return
        val nCtx = controller.engine.contextSize()
        if (nCtx <= 0) return
        // Only the part not yet covered by the summary counts toward the threshold;
        // otherwise every turn would re-trigger compression.
        val active = all.filter { it.id > conversation.summaryUpToId }
        val estimated = HistoryCompaction.estimateTokens(active)
        if (estimated < (nCtx * 0.45f).toInt()) return

        val transcript = toCompress.joinToString("\n") { message ->
            val speaker = if (message.role == "user") "Użytkownik" else "Asystent"
            "$speaker: " + message.text.take(4000)
        }
        val content = buildString {
            if (conversation.summary.isNotBlank()) {
                append(appContext.getString(R.string.compress_prev_label)).append('\n')
                append(conversation.summary.trim()).append("\n\n")
            }
            append(appContext.getString(R.string.compress_instruction)).append("\n\n")
            append(transcript)
        }
        val prompt = controller.engine.buildPrompt(listOf(ChatTurn("user", content)))
        DiagLog.add("history compression start: messages=${toCompress.size}, estTokens=$estimated, nCtx=$nCtx")
        val out = StringBuilder()
        controller.engine.generate(
            prompt,
            GenerationParams(maxTokens = 350, temperature = 0.3f, topP = 0.9f, topK = 40, minP = 0.05f, repeatPenalty = 1.05f),
        ).collect { out.append(it) }
        val summary = out.toString().trim()
        if (summary.isBlank()) return
        val upTo = toCompress.maxOf { it.id }
        chatRepository.setSummary(convId, summary, upTo)
        if (currentConversation?.id == convId) {
            historySummary = summary
            historySummaryUpTo = upTo
            currentConversation = chatRepository.getConversation(convId)
        }
        DiagLog.add("history compression done: upTo=$upTo, summaryChars=${summary.length}")
    }

    private suspend fun resolveSystemPrompt(convId: Long?, wasTemporary: Boolean): String {
        if (!wasTemporary) {
            val own = convId?.let { chatRepository.getConversation(it)?.systemPrompt }.orEmpty().trim()
            if (own.isNotBlank()) return own
        }
        return RoleCatalog.activePrompt(settings)
    }

    private suspend fun persistAssistant(conversationId: Long, rowId: Long?, assistant: UiMessage.Assistant) {
        val think = assistant.thinkSecs.takeIf { it > 0f }
        val thinkText = assistant.thinkText.takeIf { it.isNotEmpty() }
        val sources = WebSources.encode(assistant.sources)
        if (rowId != null) {
            chatRepository.updateMessage(rowId, assistant.text, think, assistant.truncated, thinkText, sources)
        } else if (assistant.text.isNotEmpty() || thinkText != null) {
            chatRepository.addMessage(conversationId, "assistant", assistant.text, think, assistant.truncated, thinkText, sources)
        }
        chatRepository.touch(conversationId)
    }

    fun cancelGeneration() {
        controller.engine.stop()
        val job = replyJob
        replyJob = null
        job?.cancel()
        streaming = false
    }

    /**
     * Called by [EngineController] before the native model is unloaded or
     * replaced: stops and joins in-flight native work so the session pointer is
     * never freed while still in use.
     */
    suspend fun prepareForEngineChange() {
        compressJob?.cancel()
        compressJob?.let { withTimeoutOrNull(3000) { it.join() } }
        compressJob = null
        controller.engine.stop()
        val job = replyJob
        if (job != null) {
            val self = currentCoroutineContext()[Job]
            if (job !== self) {
                job.cancel()
                withTimeoutOrNull(3000) { job.join() }
                if (replyJob === job) {
                    replyJob = null
                    streaming = false
                }
            }
        }
    }

    fun loadConversation(conversation: ConversationEntity) {
        cancelGeneration()
        compressJob?.cancel()
        compressJob = null
        loadJob?.cancel()
        val seq = ++loadSeq
        loadJob = scope.launch {
            val loaded = chatRepository.messages(conversation.id)
            if (seq != loadSeq) return@launch
            messages.clear()
            nextId = 1L
            loaded.forEach { entity -> messages.add(entity.toUiMessage(nextId++)) }
            currentConversation = conversation
            temporary = false
            conversationModelPath = conversation.modelPath
            historySummary = conversation.summary
            historySummaryUpTo = conversation.summaryUpToId
            input = ""
            contextUse = 0.02f
            contextTokens = 0
            contextLimit = controller.engine.contextSize()
            followRequests.tryEmit(Unit)
        }
    }

    fun startNewChat(temporaryChat: Boolean) {
        cancelGeneration()
        loadSeq++
        loadJob?.cancel()
        loadJob = null
        compressJob?.cancel()
        compressJob = null
        historySummary = ""
        historySummaryUpTo = 0L
        messages.clear()
        nextId = 1L
        input = ""
        contextUse = 0.02f
        contextTokens = 0
        contextLimit = controller.engine.contextSize()
        temporary = temporaryChat
        currentConversation = null
        conversationModelPath = null
    }

    fun send(text: String) {
        val trimmed = text.trim()
        val attachments = pendingAttachments.toList()
        if ((trimmed.isEmpty() && attachments.isEmpty()) || streaming) return
        // Read live engine state (not a composition-time value) so a long-lived
        // callback never acts on a stale status.
        if (controller.status.value !is ModelStatus.Ready) {
            onOpenSettings()
            return
        }
        val follow = isAtBottomProvider()
        input = ""
        pendingAttachments.clear()
        streaming = true
        val userMessage = UiMessage.User(nextId++, trimmed, attachments = attachments)
        messages.add(userMessage)
        val assistant = UiMessage.Assistant(nextId++)
        messages.add(assistant)

        val wasTemporary = temporary
        val existingConversationId = currentConversation?.id

        replyJob = scope.launch {
            try {
                if (follow) followRequests.tryEmit(Unit)
                var convId = existingConversationId
                if (!wasTemporary && convId == null) {
                    val fallbackTitle = attachments.firstOrNull()?.name.orEmpty()
                    convId = chatRepository.createConversation(
                        title = ChatExport.autoTitle(trimmed).ifBlank { ChatExport.autoTitle(fallbackTitle) }.ifBlank { defaultTitle }.take(200),
                        modelPath = conversationModelPath,
                    )
                    currentConversation = chatRepository.getConversation(convId)
                }
                var assistantRowId: Long? = null
                if (!wasTemporary && convId != null) {
                    userMessage.dbMessageId = chatRepository.addMessage(
                        convId,
                        "user",
                        trimmed,
                        attachments = Attachments.encode(attachments),
                    )
                    // Insert the assistant row up front so a partial answer survives
                    // an app kill in the middle of streaming.
                    assistantRowId = chatRepository.addMessage(convId, "assistant", "", null, false, null)
                    assistant.dbMessageId = assistantRowId
                }
                val systemPrompt = resolveSystemPrompt(convId, wasTemporary)
                val sources = searchWeb(trimmed)
                assistant.sources = sources
                val prompt = controller.engine.buildPrompt(buildTurns(systemPrompt, webSources = sources))
                runReply(assistant, wasTemporary, convId, assistantRowId, prompt, rawPrefix = "", imagePaths = collectImagePaths())
            } catch (cancelled: CancellationException) {
                streaming = false
                throw cancelled
            } catch (error: Throwable) {
                streaming = false
                assistant.phase = AssistantPhase.Done
                assistant.error = error.message ?: "Error"
                DiagLog.add("send error: ${error.message}")
            }
        }
    }

    /** Regenerates the last assistant answer (same prompt, new generation). */
    fun regenerate(assistantId: Long) {
        if (streaming) return
        val index = messages.indexOfFirst { it.id == assistantId }
        if (index < 0 || index != messages.lastIndex) return
        val old = messages[index] as? UiMessage.Assistant ?: return
        val wasTemporary = temporary
        val convId = if (wasTemporary) null else currentConversation?.id
        streaming = true
        replyJob = scope.launch {
            var assistant: UiMessage.Assistant? = null
            try {
                old.dbMessageId?.let { rowId ->
                    if (!wasTemporary) runCatching { chatRepository.deleteMessage(rowId) }
                }
                messages.removeAt(index)
                val fresh = UiMessage.Assistant(nextId++)
                assistant = fresh
                messages.add(fresh)
                var rowId: Long? = null
                if (!wasTemporary && convId != null) {
                    rowId = chatRepository.addMessage(convId, "assistant", "", null, false, null)
                    fresh.dbMessageId = rowId
                }
                val systemPrompt = resolveSystemPrompt(convId, wasTemporary)
                val query = (messages.lastOrNull { it is UiMessage.User } as? UiMessage.User)?.text.orEmpty()
                val sources = searchWeb(query)
                fresh.sources = sources
                val prompt = controller.engine.buildPrompt(buildTurns(systemPrompt, webSources = sources))
                runReply(fresh, wasTemporary, convId, rowId, prompt, rawPrefix = "", imagePaths = collectImagePaths())
            } catch (cancelled: CancellationException) {
                streaming = false
                throw cancelled
            } catch (error: Throwable) {
                streaming = false
                DiagLog.add("regenerate error: ${error.message}")
                assistant?.apply { phase = AssistantPhase.Done; this.error = error.message ?: "Error" }
            }
        }
    }

    /** Edits a user message and regenerates everything after it. */
    fun editUserMessage(userId: Long, newText: String) {
        val trimmed = newText.trim()
        if (trimmed.isEmpty() || streaming) return
        val index = messages.indexOfFirst { it.id == userId }
        if (index < 0) return
        val message = messages[index] as? UiMessage.User ?: return
        val wasTemporary = temporary
        val convId = if (wasTemporary) null else currentConversation?.id
        streaming = true
        replyJob = scope.launch {
            var assistant: UiMessage.Assistant? = null
            try {
                while (messages.size > index + 1) messages.removeAt(messages.size - 1)
                messages[index] = UiMessage.User(userId, trimmed, message.dbMessageId, message.attachments)
                val userRowId = message.dbMessageId
                if (!wasTemporary && convId != null && userRowId != null) {
                    chatRepository.setMessageText(userRowId, trimmed)
                    chatRepository.deleteMessagesAfter(convId, userRowId)
                }
                val fresh = UiMessage.Assistant(nextId++)
                assistant = fresh
                messages.add(fresh)
                var rowId: Long? = null
                if (!wasTemporary && convId != null) {
                    rowId = chatRepository.addMessage(convId, "assistant", "", null, false, null)
                    fresh.dbMessageId = rowId
                }
                val systemPrompt = resolveSystemPrompt(convId, wasTemporary)
                val sources = searchWeb(trimmed)
                fresh.sources = sources
                val prompt = controller.engine.buildPrompt(buildTurns(systemPrompt, webSources = sources))
                runReply(fresh, wasTemporary, convId, rowId, prompt, rawPrefix = "", imagePaths = collectImagePaths())
            } catch (cancelled: CancellationException) {
                streaming = false
                throw cancelled
            } catch (error: Throwable) {
                streaming = false
                DiagLog.add("edit error: ${error.message}")
                assistant?.apply { phase = AssistantPhase.Done; this.error = error.message ?: "Error" }
            }
        }
    }

    /** Continues an answer that was cut off by the token limit. */
    fun continueAnswer(assistantId: Long) {
        if (streaming) return
        val assistant = messages.firstOrNull { it.id == assistantId } as? UiMessage.Assistant ?: return
        if (assistant.phase != AssistantPhase.Done) return
        val wasTemporary = temporary
        val convId = if (wasTemporary) null else currentConversation?.id
        streaming = true
        replyJob = scope.launch {
            try {
                val systemPrompt = resolveSystemPrompt(convId, wasTemporary)
                val turns = buildTurns(systemPrompt, excludeAssistantId = assistant.id, webSources = assistant.sources)
                val prefix = assistant.text
                val prompt = controller.engine.buildPrompt(turns) + prefix
                assistant.phase = AssistantPhase.Answering
                assistant.truncated = false
                runReply(assistant, wasTemporary, convId, assistant.dbMessageId, prompt, rawPrefix = prefix, imagePaths = collectImagePaths())
            } catch (cancelled: CancellationException) {
                streaming = false
                throw cancelled
            } catch (error: Throwable) {
                streaming = false
                assistant.phase = AssistantPhase.Done
                assistant.error = error.message ?: "Error"
                DiagLog.add("continue error: ${error.message}")
            }
        }
    }

    private suspend fun runReply(
        assistant: UiMessage.Assistant,
        wasTemporary: Boolean,
        convId: Long?,
        rowId: Long?,
        prompt: String,
        rawPrefix: String,
        imagePaths: List<String> = emptyList(),
    ) {
        val settingsSnapshot = settings
        val raw = StringBuilder(rawPrefix)
        val started = System.nanoTime()
        var firstPiece = true
        var lastFlush = System.nanoTime()
        var lastDbSave = System.nanoTime()
        val pending = StringBuilder()

        suspend fun flushAndFollow(follow: Boolean) {
            if (pending.isNotEmpty()) {
                raw.append(pending)
                pending.setLength(0)
                val split = ThinkParser.split(raw.toString())
                assistant.thinkText = split.think
                assistant.text = split.answer
                lastFlush = System.nanoTime()
            }
            val now = System.nanoTime()
            if (!wasTemporary && convId != null && rowId != null &&
                now - lastDbSave > DB_SAVE_NANOS &&
                (assistant.text.isNotEmpty() || assistant.thinkText.isNotEmpty())
            ) {
                lastDbSave = now
                runCatching {
                    chatRepository.updateMessage(
                        rowId,
                        assistant.text,
                        assistant.thinkSecs.takeIf { it > 0f },
                        truncated = false,
                        thinkText = assistant.thinkText.takeIf { it.isNotEmpty() },
                        sources = WebSources.encode(assistant.sources),
                    )
                }
            }
            if (follow) followRequests.tryEmit(Unit)
        }

        // A background history compression may be using the engine right now.
        compressJob?.join()
        DiagLog.add("generation start: promptChars=${prompt.length}, maxTokens=${settingsSnapshot.maxTokens}, gpuActive=${controller.gpuActive}")
        var compressAfter: Long? = null
        // Bring the newly started answer into view before it grows.
        followRequests.tryEmit(Unit)
        try {
            if (imagePaths.isNotEmpty() && !controller.engine.hasProjector) {
                throw IllegalStateException(appContext.getString(R.string.vision_not_available))
            }
            controller.engine.generate(
                prompt,
                GenerationParams(
                    maxTokens = settingsSnapshot.maxTokens,
                    temperature = settingsSnapshot.temperature,
                    topK = settingsSnapshot.topK,
                    topP = settingsSnapshot.topP,
                    minP = settingsSnapshot.minP,
                    repeatPenalty = settingsSnapshot.repeatPenalty,
                    seed = settingsSnapshot.seed,
                ),
                imagePaths = imagePaths,
            ).collect { piece ->
                if (firstPiece) {
                    assistant.thinkSecs = (System.nanoTime() - started) / 1_000_000_000f
                    DiagLog.add(
                        "first token after " + String.format(
                            java.util.Locale.US, "%.2f", assistant.thinkSecs.toDouble()
                        ) + " s"
                    )
                    assistant.phase = AssistantPhase.Answering
                    contextUse = refreshContextUsage()
                    firstPiece = false
                }
                val follow = isAtBottomProvider()
                pending.append(piece)
                if (settingsSnapshot.loopGuard) {
                    val tail = LoopGuard.combineTail(raw, pending)
                    if (LoopGuard.checkTail(tail)) {
                        DiagLog.add("loop guard: repetition detected, stopping generation")
                        throw LoopGuard.RepetitionLoopException()
                    }
                }
                // UI refresh at most ~20 times per second: parsing markdown and
                // relayout on every single token is too heavy for a phone.
                val now = System.nanoTime()
                if (now - lastFlush >= STREAM_FLUSH_NANOS || piece.contains('\n')) {
                    flushAndFollow(follow)
                }
            }
            flushAndFollow(isAtBottomProvider())
            if (assistant.phase == AssistantPhase.Thinking) {
                assistant.thinkSecs = (System.nanoTime() - started) / 1_000_000_000f
            }
            val finish = controller.engine.finishReason()
            assistant.truncated = finish == 1
            assistant.phase = AssistantPhase.Done
            DiagLog.add("generation done: finishReason=$finish, answerChars=${assistant.text.length}, thinkChars=${assistant.thinkText.length}")
            if (finish == 2) {
                // Native decode failure (not a user stop: stop cancels the coroutine).
                if (controller.gpuActive) {
                    controller.fallbackToCpu(scope)
                    assistant.error = appContext.getString(R.string.gpu_fallback_error)
                } else {
                    assistant.error = appContext.getString(R.string.generation_failed)
                }
            }
            contextUse = refreshContextUsage()
            if (!wasTemporary && convId != null) {
                withContext(NonCancellable) { persistAssistant(convId, rowId, assistant) }
                compressAfter = convId
                if (assistant.error == null) {
                    val lastUserText = (messages.lastOrNull { it is UiMessage.User } as? UiMessage.User)?.text.orEmpty()
                    maybeAutoMemory(lastUserText, assistant.text)
                }
            }
        } catch (loop: LoopGuard.RepetitionLoopException) {
            flushAndFollow(true)
            assistant.loopStopped = true
            assistant.phase = AssistantPhase.Done
            DiagLog.add("generation stopped by loop guard: answerChars=${assistant.text.length}")
            contextUse = refreshContextUsage()
            if (!wasTemporary && convId != null) {
                withContext(NonCancellable) { persistAssistant(convId, rowId, assistant) }
            }
        } catch (cancelled: CancellationException) {
            assistant.phase = AssistantPhase.Done
            if (!wasTemporary && convId != null) {
                withContext(NonCancellable) { persistAssistant(convId, rowId, assistant) }
            }
            throw cancelled
        } catch (error: Throwable) {
            assistant.phase = AssistantPhase.Done
            DiagLog.add("generation error: ${error.javaClass.simpleName}: ${error.message}")
            if (controller.gpuActive) {
                controller.fallbackToCpu(scope)
                assistant.error = appContext.getString(R.string.gpu_fallback_error)
            } else {
                assistant.error = error.message ?: "Error"
            }
        } finally {
            val self = currentCoroutineContext()[Job]
            if (replyJob === self || replyJob == null) streaming = false
            if (replyJob === self) replyJob = null
        }
        compressAfter?.let { maybeAutoCompress(it) }
    }

    private fun maybeAutoMemory(userText: String, assistantText: String) {
        val s = settings
        if (!s.memoryEnabled || !s.memoryAuto) return
        if (memoryJob?.isActive == true) return
        if (userText.isBlank() || assistantText.isBlank()) return
        memoryJob = scope.launch {
            runCatching { extractMemories(userText, assistantText) }
                .onFailure { DiagLog.add("memory error: ${it.message}") }
        }
    }

    /** Background pass: asks the model for memory operations and applies them. */
    private suspend fun extractMemories(userText: String, assistantText: String) {
        val current = settings.memories
        val existing = if (current.isEmpty()) "(none)" else current.joinToString("\n") { "${it.id} | ${it.text}" }
        val system = MemoryStore.MANAGEMENT_PROMPT + "\n\nExisting memories (id | text):\n" + existing
        val user = "Conversation excerpt:\nUser: ${userText.take(1500)}\nAssistant: ${assistantText.take(1500)}\n\nReturn only the JSON array."
        val prompt = controller.engine.buildPrompt(listOf(ChatTurn("system", system), ChatTurn("user", user)))
        val out = StringBuilder()
        controller.engine.generate(
            prompt,
            GenerationParams(maxTokens = 300, temperature = 0.1f, topK = 20, topP = 0.9f, minP = 0.05f, repeatPenalty = 1.05f),
        ).collect { out.append(it) }
        val ops = MemoryStore.parseOps(out.toString())
        if (ops.isEmpty()) return
        val updated = MemoryStore.applyOps(current, ops)
        if (updated != current) {
            onMemoriesUpdate?.invoke(updated)
            DiagLog.add("memory updated: entries=${updated.size}, ops=${ops.size}")
        }
    }

    fun stop() {
        controller.engine.stop()
        val job = replyJob
        replyJob = null
        job?.cancel()
        streaming = false
        val last = messages.lastOrNull()
        if (last is UiMessage.Assistant && last.phase != AssistantPhase.Done) {
            last.phase = AssistantPhase.Done
        }
    }

    fun onConversationDeleted(conversationId: Long) {
        if (currentConversation?.id == conversationId) {
            cancelGeneration()
            messages.clear()
            currentConversation = null
            temporary = false
            conversationModelPath = null
            historySummary = ""
            historySummaryUpTo = 0L
            nextId = 1L
        }
    }
}

/** Process-wide chat session: survives navigation and configuration changes. */
object ChatSessionHolder {
    @Volatile
    private var instance: ChatSession? = null

    fun get(context: Context, controller: EngineController, chatRepository: ChatRepository): ChatSession =
        instance ?: synchronized(this) {
            instance ?: ChatSession(
                appContext = context.applicationContext,
                controller = controller,
                chatRepository = chatRepository,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            ).also { instance = it }
        }
}
