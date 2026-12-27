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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.tatamuminka.zorza.R
import pl.tatamuminka.zorza.data.ChatExport
import pl.tatamuminka.zorza.data.ChatRepository
import pl.tatamuminka.zorza.data.ConversationEntity
import pl.tatamuminka.zorza.data.DiagLog
import pl.tatamuminka.zorza.data.HistoryCompaction
import pl.tatamuminka.zorza.data.MessageEntity
import pl.tatamuminka.zorza.data.ThinkParser
import pl.tatamuminka.zorza.engine.ChatTurn
import pl.tatamuminka.zorza.engine.EngineController
import pl.tatamuminka.zorza.engine.GenerationParams
import pl.tatamuminka.zorza.engine.ModelStatus
import pl.tatamuminka.zorza.settings.AppSettings

private const val STREAM_FLUSH_NANOS = 50_000_000L
private const val DB_SAVE_NANOS = 700_000_000L

enum class AssistantPhase { Thinking, Answering, Done }

sealed interface UiMessage {
    val id: Long

    class User(override val id: Long, val text: String, var dbMessageId: Long? = null) : UiMessage

    class Assistant(override val id: Long) : UiMessage {
        var phase by mutableStateOf(AssistantPhase.Thinking)
        var thinkSecs by mutableFloatStateOf(0f)
        var text by mutableStateOf("")
        var thinkText by mutableStateOf("")
        var error by mutableStateOf<String?>(null)
        var truncated by mutableStateOf(false)
        var dbMessageId: Long? = null
    }
}

internal fun MessageEntity.toUiMessage(id: Long): UiMessage =
    if (role == "user") {
        UiMessage.User(id, text, this@toUiMessage.id)
    } else {
        UiMessage.Assistant(id).apply {
            phase = AssistantPhase.Done
            this.text = this@toUiMessage.text
            thinkSecs = this@toUiMessage.thinkSecs ?: 0f
            thinkText = this@toUiMessage.thinkText.orEmpty()
            truncated = this@toUiMessage.truncated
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

    /** Per-conversation model override (null = use the default model from settings). */
    var conversationModelPath by mutableStateOf<String?>(null)

    private var replyJob: Job? = null
    private var compressJob: Job? = null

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

    private fun effectiveSystemPrompt(systemPrompt: String): String {
        if (historySummary.isBlank()) return systemPrompt.trim()
        val header = appContext.getString(R.string.summary_header)
        return listOf(systemPrompt.trim(), "$header\n${historySummary.trim()}")
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
    }

    private fun buildTurns(systemPrompt: String, excludeAssistantId: Long? = null): List<ChatTurn> = buildList {
        val fullSystem = effectiveSystemPrompt(systemPrompt)
        if (fullSystem.isNotBlank()) add(ChatTurn("system", fullSystem))
        messages.forEach { message ->
            when (message) {
                is UiMessage.User -> {
                    val dbId = message.dbMessageId ?: Long.MAX_VALUE
                    if (dbId > historySummaryUpTo) add(ChatTurn("user", message.text))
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
        if (toCompress.size < 2) return
        val nCtx = controller.engine.contextSize()
        if (nCtx <= 0) return
        val estimated = HistoryCompaction.estimateTokens(all)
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

    private suspend fun resolveSystemPrompt(convId: Long?, wasTemporary: Boolean): String =
        if (wasTemporary) {
            settings.defaultSystemPrompt.trim()
        } else {
            val own = convId?.let { chatRepository.getConversation(it)?.systemPrompt }.orEmpty().trim()
            own.ifBlank { settings.defaultSystemPrompt.trim() }
        }

    private suspend fun persistAssistant(conversationId: Long, rowId: Long?, assistant: UiMessage.Assistant) {
        val think = assistant.thinkSecs.takeIf { it > 0f }
        val thinkText = assistant.thinkText.takeIf { it.isNotEmpty() }
        if (rowId != null) {
            chatRepository.updateMessage(rowId, assistant.text, think, assistant.truncated, thinkText)
        } else if (assistant.text.isNotEmpty() || thinkText != null) {
            chatRepository.addMessage(conversationId, "assistant", assistant.text, think, assistant.truncated, thinkText)
        }
        chatRepository.touch(conversationId)
    }

    fun cancelGeneration() {
        controller.engine.stop()
        replyJob?.cancel()
        replyJob = null
        streaming = false
    }

    fun loadConversation(conversation: ConversationEntity) {
        cancelGeneration()
        compressJob?.cancel()
        compressJob = null
        scope.launch {
            val loaded = chatRepository.messages(conversation.id)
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
        if (trimmed.isEmpty() || streaming) return
        // Read live engine state (not a composition-time value) so a long-lived
        // callback never acts on a stale status.
        if (controller.status.value !is ModelStatus.Ready) {
            onOpenSettings()
            return
        }
        val follow = isAtBottomProvider()
        input = ""
        streaming = true
        val userMessage = UiMessage.User(nextId++, trimmed)
        messages.add(userMessage)
        val assistant = UiMessage.Assistant(nextId++)
        messages.add(assistant)

        val wasTemporary = temporary
        val existingConversationId = currentConversation?.id

        replyJob = scope.launch {
            if (follow) followRequests.tryEmit(Unit)
            var convId = existingConversationId
            if (!wasTemporary && convId == null) {
                convId = chatRepository.createConversation(
                    title = ChatExport.autoTitle(trimmed).ifBlank { defaultTitle },
                    modelPath = conversationModelPath,
                )
                currentConversation = chatRepository.getConversation(convId)
            }
            var assistantRowId: Long? = null
            if (!wasTemporary && convId != null) {
                userMessage.dbMessageId = chatRepository.addMessage(convId, "user", trimmed)
                // Insert the assistant row up front so a partial answer survives
                // an app kill in the middle of streaming.
                assistantRowId = chatRepository.addMessage(convId, "assistant", "", null, false, null)
                assistant.dbMessageId = assistantRowId
            }
            val systemPrompt = resolveSystemPrompt(convId, wasTemporary)
            val prompt = controller.engine.buildPrompt(buildTurns(systemPrompt))
            runReply(assistant, wasTemporary, convId, assistantRowId, prompt, rawPrefix = "")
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
        replyJob = scope.launch {
            old.dbMessageId?.let { rowId ->
                if (!wasTemporary) runCatching { chatRepository.deleteMessage(rowId) }
            }
            messages.removeAt(index)
            val assistant = UiMessage.Assistant(nextId++)
            messages.add(assistant)
            var rowId: Long? = null
            if (!wasTemporary && convId != null) {
                rowId = chatRepository.addMessage(convId, "assistant", "", null, false, null)
                assistant.dbMessageId = rowId
            }
            val systemPrompt = resolveSystemPrompt(convId, wasTemporary)
            val prompt = controller.engine.buildPrompt(buildTurns(systemPrompt))
            streaming = true
            runReply(assistant, wasTemporary, convId, rowId, prompt, rawPrefix = "")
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
        replyJob = scope.launch {
            while (messages.size > index + 1) messages.removeAt(messages.size - 1)
            messages[index] = UiMessage.User(userId, trimmed, message.dbMessageId)
            val userRowId = message.dbMessageId
            if (!wasTemporary && convId != null && userRowId != null) {
                chatRepository.setMessageText(userRowId, trimmed)
                chatRepository.deleteMessagesAfter(convId, userRowId)
            }
            val assistant = UiMessage.Assistant(nextId++)
            messages.add(assistant)
            var rowId: Long? = null
            if (!wasTemporary && convId != null) {
                rowId = chatRepository.addMessage(convId, "assistant", "", null, false, null)
                assistant.dbMessageId = rowId
            }
            val systemPrompt = resolveSystemPrompt(convId, wasTemporary)
            val prompt = controller.engine.buildPrompt(buildTurns(systemPrompt))
            streaming = true
            runReply(assistant, wasTemporary, convId, rowId, prompt, rawPrefix = "")
        }
    }

    /** Continues an answer that was cut off by the token limit. */
    fun continueAnswer(assistantId: Long) {
        if (streaming) return
        val assistant = messages.firstOrNull { it.id == assistantId } as? UiMessage.Assistant ?: return
        if (assistant.phase != AssistantPhase.Done) return
        val wasTemporary = temporary
        val convId = if (wasTemporary) null else currentConversation?.id
        replyJob = scope.launch {
            val systemPrompt = resolveSystemPrompt(convId, wasTemporary)
            val turns = buildTurns(systemPrompt, excludeAssistantId = assistant.id)
            val prefix = assistant.text
            val prompt = controller.engine.buildPrompt(turns) + prefix
            assistant.phase = AssistantPhase.Answering
            assistant.truncated = false
            streaming = true
            runReply(assistant, wasTemporary, convId, assistant.dbMessageId, prompt, rawPrefix = prefix)
        }
    }

    private suspend fun runReply(
        assistant: UiMessage.Assistant,
        wasTemporary: Boolean,
        convId: Long?,
        rowId: Long?,
        prompt: String,
        rawPrefix: String,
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
                    )
                }
            }
            if (follow) followRequests.tryEmit(Unit)
        }

        // A background history compression may be using the engine right now.
        compressJob?.join()
        DiagLog.add("generation start: promptChars=${prompt.length}, maxTokens=${settingsSnapshot.maxTokens}, gpuActive=${controller.gpuActive}")
        var compressAfter: Long? = null
        try {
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
            assistant.truncated = controller.engine.finishReason() == 1
            assistant.phase = AssistantPhase.Done
            DiagLog.add("generation done: finishReason=${controller.engine.finishReason()}, answerChars=${assistant.text.length}, thinkChars=${assistant.thinkText.length}")
            contextUse = refreshContextUsage()
            if (!wasTemporary && convId != null) {
                withContext(NonCancellable) { persistAssistant(convId, rowId, assistant) }
                compressAfter = convId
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
            streaming = false
        }
        compressAfter?.let { maybeAutoCompress(it) }
    }

    fun stop() {
        controller.engine.stop()
        replyJob?.cancel()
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
