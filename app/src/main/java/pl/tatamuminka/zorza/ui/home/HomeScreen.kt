package pl.tatamuminka.zorza.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.tatamuminka.zorza.R
import pl.tatamuminka.zorza.data.ChatExport
import pl.tatamuminka.zorza.data.ChatRepository
import pl.tatamuminka.zorza.data.ConversationEntity
import pl.tatamuminka.zorza.data.MessageEntity
import pl.tatamuminka.zorza.engine.ChatTurn
import pl.tatamuminka.zorza.engine.EngineController
import pl.tatamuminka.zorza.engine.GenerationParams
import pl.tatamuminka.zorza.engine.ModelStatus
import pl.tatamuminka.zorza.settings.AppSettings
import pl.tatamuminka.zorza.ui.anim.rememberMotionActive
import pl.tatamuminka.zorza.ui.anim.rememberMotionTime
import pl.tatamuminka.zorza.ui.anim.variantSpec
import pl.tatamuminka.zorza.ui.markdown.MarkdownContent
import java.io.File
import java.util.Locale
import kotlin.math.sin

private const val STREAM_FLUSH_NANOS = 50_000_000L
private const val DB_SAVE_NANOS = 700_000_000L

enum class AssistantPhase { Thinking, Answering, Done }

sealed interface UiMessage {
    val id: Long

    data class User(override val id: Long, val text: String) : UiMessage

    class Assistant(override val id: Long) : UiMessage {
        var phase by mutableStateOf(AssistantPhase.Thinking)
        var thinkSecs by mutableFloatStateOf(0f)
        var text by mutableStateOf("")
        var error by mutableStateOf<String?>(null)
        var truncated by mutableStateOf(false)
    }
}

private fun MessageEntity.toUiMessage(id: Long): UiMessage =
    if (role == "user") {
        UiMessage.User(id, text)
    } else {
        UiMessage.Assistant(id).apply {
            phase = AssistantPhase.Done
            this.text = this@toUiMessage.text
            thinkSecs = this@toUiMessage.thinkSecs ?: 0f
            truncated = this@toUiMessage.truncated
        }
    }

@Composable
fun HomeScreen(
    settings: AppSettings,
    modelStatus: ModelStatus,
    controller: EngineController,
    chatRepository: ChatRepository,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val spec = variantSpec(settings.variant)
    val motionActive = rememberMotionActive(settings.reduceMotion)
    val time = rememberMotionTime(settings.speed, spec.speedBase, motionActive)

    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val conversations by chatRepository.conversations(searchQuery)
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var currentConversation by remember { mutableStateOf<ConversationEntity?>(null) }
    var temporary by remember { mutableStateOf(false) }
    val activeConversation = if (temporary) {
        null
    } else {
        conversations.firstOrNull { it.id == currentConversation?.id } ?: currentConversation
    }

    val messages = remember { mutableStateListOf<UiMessage>() }
    var nextId by remember { mutableLongStateOf(1L) }
    var streaming by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var contextUse by remember { mutableFloatStateOf(0.02f) }
    var replyJob by remember { mutableStateOf<Job?>(null) }
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current

    val defaultTitle = stringResource(R.string.new_chat)
    val temporaryTitle = stringResource(R.string.temp_chat_title)
    val modelReady = modelStatus is ModelStatus.Ready

    var renameTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var promptTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var exportTargetId by remember { mutableStateOf<Long?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val id = exportTargetId
        exportTargetId = null
        if (uri != null && id != null) {
            scope.launch {
                val json = chatRepository.exportJson(id) ?: return@launch
                writeTextToUri(context, uri, json)
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = readTextFromUri(context, uri) ?: return@launch
                chatRepository.importJson(text)
            }
        }
    }

    fun contextFraction(): Float {
        val nCtx = controller.engine.contextSize()
        return if (nCtx > 0) (controller.engine.tokensUsed().toFloat() / nCtx).coerceIn(0f, 1f) else 0.02f
    }

    fun buildTurns(systemPrompt: String): List<ChatTurn> = buildList {
        if (systemPrompt.isNotBlank()) add(ChatTurn("system", systemPrompt.trim()))
        messages.forEach { message ->
            when (message) {
                is UiMessage.User -> add(ChatTurn("user", message.text))
                is UiMessage.Assistant -> if (message.text.isNotEmpty()) add(ChatTurn("assistant", message.text))
            }
        }
    }

    suspend fun persistAssistant(conversationId: Long, rowId: Long?, assistant: UiMessage.Assistant) {
        val think = assistant.thinkSecs.takeIf { it > 0f }
        if (rowId != null) {
            chatRepository.updateMessage(rowId, assistant.text, think, assistant.truncated)
        } else if (assistant.text.isNotEmpty()) {
            chatRepository.addMessage(conversationId, "assistant", assistant.text, think, assistant.truncated)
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
        scope.launch {
            val loaded = chatRepository.messages(conversation.id)
            messages.clear()
            nextId = 1L
            loaded.forEach { entity -> messages.add(entity.toUiMessage(nextId++)) }
            currentConversation = conversation
            temporary = false
            input = ""
            contextUse = 0.02f
            drawerState.close()
        }
    }

    fun startNewChat(temporaryChat: Boolean) {
        cancelGeneration()
        messages.clear()
        nextId = 1L
        input = ""
        contextUse = 0.02f
        temporary = temporaryChat
        currentConversation = null
        scope.launch { drawerState.close() }
    }

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || streaming) return
        // Read live engine state (not the composition-time `modelReady`) so a
        // long-lived callback never acts on a stale status.
        if (controller.status.value !is ModelStatus.Ready) {
            onOpenSettings()
            return
        }
        input = ""
        focusManager.clearFocus()
        streaming = true
        messages.add(UiMessage.User(nextId++, trimmed))
        val assistant = UiMessage.Assistant(nextId++)
        messages.add(assistant)

        val wasTemporary = temporary
        val existingConversationId = currentConversation?.id

        replyJob = scope.launch {
            listState.followBottom(messages.lastIndex)
            var convId = existingConversationId
            if (!wasTemporary && convId == null) {
                convId = chatRepository.createConversation(
                    title = ChatExport.autoTitle(trimmed).ifBlank { defaultTitle },
                )
                currentConversation = chatRepository.getConversation(convId)
            }
            var assistantRowId: Long? = null
            if (!wasTemporary && convId != null) {
                chatRepository.addMessage(convId, "user", trimmed)
                // Insert the assistant row up front so a partial answer survives
                // an app kill in the middle of streaming.
                assistantRowId = chatRepository.addMessage(convId, "assistant", "", null, false)
            }

            val systemPrompt = if (wasTemporary) {
                settings.defaultSystemPrompt.trim()
            } else {
                val ownPrompt = convId?.let { chatRepository.getConversation(it)?.systemPrompt }.orEmpty().trim()
                ownPrompt.ifBlank { settings.defaultSystemPrompt.trim() }
            }
            val prompt = controller.engine.buildPrompt(buildTurns(systemPrompt))

            val started = System.nanoTime()
            var firstPiece = true
            var lastFlush = System.nanoTime()
            var lastDbSave = System.nanoTime()
            val pending = StringBuilder()
            suspend fun flushAndFollow(follow: Boolean) {
                if (pending.isNotEmpty()) {
                    assistant.text += pending.toString()
                    pending.clear()
                    lastFlush = System.nanoTime()
                }
                val now = System.nanoTime()
                if (!wasTemporary && convId != null && assistantRowId != null &&
                    now - lastDbSave > DB_SAVE_NANOS && assistant.text.isNotEmpty()
                ) {
                    lastDbSave = now
                    runCatching {
                        chatRepository.updateMessage(
                            assistantRowId,
                            assistant.text,
                            assistant.thinkSecs.takeIf { it > 0f },
                            truncated = false,
                        )
                    }
                }
                if (follow) {
                    withFrameNanos { } // let the new text be laid out first
                    listState.followBottom(messages.lastIndex)
                }
            }
            try {
                controller.engine.generate(
                    prompt,
                    GenerationParams(maxTokens = settings.maxTokens),
                ).collect { piece ->
                    if (firstPiece) {
                        assistant.thinkSecs = (System.nanoTime() - started) / 1_000_000_000f
                        assistant.phase = AssistantPhase.Answering
                        contextUse = contextFraction()
                        firstPiece = false
                    }
                    val follow = listState.isAtBottom()
                    pending.append(piece)
                    // UI refresh at most ~20 times per second: parsing markdown and
                    // relayout on every single token is too heavy for a phone.
                    val now = System.nanoTime()
                    if (now - lastFlush >= STREAM_FLUSH_NANOS || piece.contains('\n')) {
                        flushAndFollow(follow)
                    }
                }
                flushAndFollow(listState.isAtBottom())
                if (assistant.phase == AssistantPhase.Thinking) {
                    assistant.thinkSecs = (System.nanoTime() - started) / 1_000_000_000f
                }
                assistant.truncated = controller.engine.finishReason() == 1
                assistant.phase = AssistantPhase.Done
                contextUse = contextFraction()
                if (!wasTemporary && convId != null) {
                    withContext(NonCancellable) { persistAssistant(convId, assistantRowId, assistant) }
                }
            } catch (cancelled: CancellationException) {
                assistant.phase = AssistantPhase.Done
                if (!wasTemporary && convId != null) {
                    withContext(NonCancellable) { persistAssistant(convId, assistantRowId, assistant) }
                }
                throw cancelled
            } catch (error: Throwable) {
                assistant.phase = AssistantPhase.Done
                assistant.error = error.message ?: "Error"
            } finally {
                streaming = false
            }
        }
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

    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }

    val titleText = when {
        temporary -> temporaryTitle
        activeConversation != null -> activeConversation.title.ifBlank { defaultTitle }
        else -> defaultTitle
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatDrawerContent(
                conversations = conversations,
                currentConversationId = if (temporary) null else currentConversation?.id,
                searchQuery = searchQuery,
                onSearchQuery = { searchQuery = it },
                onOpenConversation = ::loadConversation,
                onNewChat = { startNewChat(false) },
                onNewTemporaryChat = { startNewChat(true) },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                },
                onRename = { renameTarget = it },
                onEditPrompt = { promptTarget = it },
                onTogglePin = { conversation ->
                    scope.launch { chatRepository.setPinned(conversation.id, !conversation.pinned) }
                },
                onShare = { conversation ->
                    scope.launch {
                        val msgs = chatRepository.messages(conversation.id)
                        shareText(context, ChatExport.toMarkdown(conversation.title, msgs))
                    }
                },
                onExport = { conversation ->
                    exportTargetId = conversation.id
                    exportLauncher.launch("zorza-${conversation.id}.json")
                },
                onImport = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                onDelete = { deleteTarget = it },
            )
        },
    ) {
        Box(Modifier.fillMaxSize().background(scheme.background)) {
            AuroraBackground(
                settings = settings,
                time = time,
                scroll = {
                    listState.firstVisibleItemIndex * 600f + listState.firstVisibleItemScrollOffset
                },
                modifier = Modifier.matchParentSize(),
            )
            Column(Modifier.fillMaxSize()) {
                ChatTopBar(
                    title = titleText,
                    modelStatus = modelStatus,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onNewChat = { startNewChat(false) },
                )
                ContextBar(fraction = contextUse, modifier = Modifier.padding(horizontal = 16.dp))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (messages.isEmpty()) {
                        EmptyState(settings = settings, time = time, onSuggestion = ::send)
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(items = messages, key = { it.id }) { message ->
                                when (message) {
                                    is UiMessage.User -> UserBubble(message.text, settings.reduceMotion)
                                    is UiMessage.Assistant -> AssistantBlock(message, settings)
                                }
                            }
                        }
                    }
                }
                if (!modelReady) {
                    ModelHint(status = modelStatus, onClick = onOpenSettings)
                }
                Composer(
                    input = input,
                    onInput = { input = it },
                    streaming = streaming,
                    sendEnabled = modelReady,
                    modelStatus = modelStatus,
                    onSend = { send(input) },
                    onStop = ::stop,
                    settings = settings,
                    time = time,
                )
            }
        }
    }

    renameTarget?.let { target ->
        RenameConversationDialog(
            conversation = target,
            onDismiss = { renameTarget = null },
            onConfirm = { newTitle ->
                scope.launch {
                    chatRepository.rename(target.id, newTitle)
                    if (currentConversation?.id == target.id) {
                        currentConversation = chatRepository.getConversation(target.id)
                    }
                }
            },
        )
    }
    promptTarget?.let { target ->
        SystemPromptDialog(
            conversation = target,
            onDismiss = { promptTarget = null },
            onConfirm = { newPrompt ->
                scope.launch {
                    chatRepository.setSystemPrompt(target.id, newPrompt)
                    if (currentConversation?.id == target.id) {
                        currentConversation = chatRepository.getConversation(target.id)
                    }
                }
            },
        )
    }
    deleteTarget?.let { target ->
        DeleteConversationDialog(
            conversation = target,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                scope.launch {
                    chatRepository.delete(target.id)
                    if (currentConversation?.id == target.id) {
                        cancelGeneration()
                        messages.clear()
                        currentConversation = null
                        temporary = false
                        nextId = 1L
                    }
                }
            },
        )
    }
}

@Composable
private fun ChatTopBar(
    title: String,
    modelStatus: ModelStatus,
    onOpenDrawer: () -> Unit,
    onNewChat: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val subtitle = when (modelStatus) {
        ModelStatus.None -> stringResource(R.string.model_none)
        is ModelStatus.Loading -> stringResource(R.string.model_loading)
        is ModelStatus.Ready -> File(modelStatus.path).name
        is ModelStatus.Error -> stringResource(R.string.model_error)
    }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onOpenDrawer) {
            Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.menu), tint = scheme.onSurface)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onNewChat) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.new_chat_action), tint = scheme.onSurface)
        }
    }
}

@Composable
private fun ContextBar(fraction: Float, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 600),
        label = "contextBar",
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(animated)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyState(settings: AppSettings, time: State<Float>, onSuggestion: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val suggestions = listOf(
        stringResource(R.string.suggestion_1),
        stringResource(R.string.suggestion_2),
        stringResource(R.string.suggestion_3),
        stringResource(R.string.suggestion_4),
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Orb(settings = settings, time = time)
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.greeting_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.greeting_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            suggestions.forEachIndexed { index, text ->
                SuggestionChip(
                    index = index,
                    text = text,
                    reduceMotion = settings.reduceMotion,
                    onClick = { onSuggestion(text) },
                )
            }
        }
    }
}

@Composable
private fun SuggestionChip(index: Int, text: String, reduceMotion: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var visible by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            visible = true
        } else {
            delay(index * 80L + 60L)
            visible = true
        }
    }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 380f), label = "chipAlpha")
    val offset by animateFloatAsState(if (visible) 0f else 24f, spring(dampingRatio = 0.7f, stiffness = 380f), label = "chipOffset")
    val scale by animateFloatAsState(if (visible) 1f else 0.94f, spring(dampingRatio = 0.7f, stiffness = 380f), label = "chipScale")
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .graphicsLayer {
                this.alpha = alpha
                translationY = offset
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(scheme.surfaceContainer.copy(alpha = 0.72f))
            .border(1.dp, scheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
    }
}

@Composable
private fun Modifier.enterFromBottom(reduceMotion: Boolean): Modifier {
    var shown by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            shown = true
        } else {
            delay(24)
            shown = true
        }
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 380f), label = "msgAlpha")
    val offset by animateFloatAsState(if (shown) 0f else 18f, spring(dampingRatio = 0.7f, stiffness = 380f), label = "msgOffset")
    return this.graphicsLayer {
        this.alpha = alpha
        translationY = offset
        scaleX = 0.985f + 0.015f * alpha
        scaleY = 0.985f + 0.015f * alpha
    }
}

@Composable
private fun UserBubble(text: String, reduceMotion: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().enterFromBottom(reduceMotion),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(
            text = text,
            modifier = Modifier
                .padding(start = 40.dp)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 6.dp, bottomStart = 18.dp))
                .background(scheme.primary)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            color = scheme.onPrimary,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun AssistantBlock(msg: UiMessage.Assistant, settings: AppSettings) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().enterFromBottom(settings.reduceMotion),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(scheme.secondary))
            Text(
                text = stringResource(R.string.assistant_header),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        when (msg.phase) {
            AssistantPhase.Thinking -> ThinkingIndicator(settings.reduceMotion)
            AssistantPhase.Answering, AssistantPhase.Done -> ThinkingCollapsed(msg.thinkSecs)
        }
        if (msg.text.isNotEmpty()) {
            MarkdownContent(
                text = msg.text,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        msg.error?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.error,
            )
        }
        if (msg.truncated) {
            Text(
                text = stringResource(R.string.answer_limit_reached),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        if (msg.phase == AssistantPhase.Answering) {
            Caret(settings.reduceMotion)
        }
    }
}

@Composable
private fun ThinkingIndicator(reduceMotion: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val alpha = if (reduceMotion) {
        0.10f
    } else {
        val transition = rememberInfiniteTransition(label = "thinking")
        val breathe by transition.animateFloat(
            initialValue = 0.08f,
            targetValue = 0.22f,
            animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse),
            label = "breathe",
        )
        breathe
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.primary.copy(alpha = alpha))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!reduceMotion) {
            val spin by rememberInfiniteTransition(label = "spin").animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                label = "spinAngle",
            )
            Canvas(Modifier.size(12.dp)) {
                drawArc(
                    color = scheme.primary,
                    startAngle = spin,
                    sweepAngle = 280f,
                    useCenter = false,
                    style = Stroke(width = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = stringResource(R.string.thinking_now),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurface,
        )
    }
}

@Composable
private fun ThinkingCollapsed(seconds: Float) {
    val scheme = MaterialTheme.colorScheme
    val formatted = String.format(Locale.getDefault(), "%.1f", seconds)
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.primary.copy(alpha = 0.10f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = stringResource(R.string.thinking_done, formatted),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurface,
        )
    }
}

@Composable
private fun Caret(reduceMotion: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val blink = if (reduceMotion) {
        1f
    } else {
        val transition = rememberInfiniteTransition(label = "caret")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse),
            label = "caretAlpha",
        )
        value
    }
    Box(
        Modifier
            .padding(start = 1.dp, top = 1.dp)
            .width(7.dp)
            .height(15.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(scheme.primary.copy(alpha = 0.35f + 0.65f * blink)),
    )
}

@Composable
private fun ModelHint(status: ModelStatus, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val text = when (status) {
        ModelStatus.None -> stringResource(R.string.model_none_hint)
        is ModelStatus.Loading -> stringResource(R.string.model_loading)
        is ModelStatus.Error -> status.message
        is ModelStatus.Ready -> return
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.primary.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurface,
        )
    }
}

@Composable
private fun Composer(
    input: String,
    onInput: (String) -> Unit,
    streaming: Boolean,
    sendEnabled: Boolean,
    modelStatus: ModelStatus,
    onSend: () -> Unit,
    onStop: () -> Unit,
    settings: AppSettings,
    time: State<Float>,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    val sendLabel = stringResource(if (streaming) R.string.stop else R.string.send)
    val modelChipText = when (modelStatus) {
        is ModelStatus.Ready -> File(modelStatus.path).name.removeSuffix(".gguf").take(18)
        else -> stringResource(R.string.model_chip_none)
    }

    Box(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(scheme.surfaceContainer.copy(alpha = 0.86f))
                .drawBehind {
                    val t = time.value
                    val breath = 0.10f + 0.05f * (0.5f + 0.5f * sin(t * 6.2831855f / 5.2f))
                    drawRoundRect(
                        color = scheme.primary.copy(alpha = breath),
                        style = Stroke(width = 1.dp.toPx()),
                        cornerRadius = CornerRadius(28.dp.toPx()),
                    )
                }
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(scheme.primary.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = modelChipText,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurface,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = input,
                onValueChange = onInput,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                maxLines = 4,
                cursorBrush = SolidColor(scheme.primary),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (input.isEmpty()) {
                            Text(
                                text = stringResource(R.string.input_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            IconButton(onClick = { }, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.attach),
                    tint = scheme.onSurfaceVariant,
                )
            }
            val corner by animateDpAsState(
                targetValue = if (streaming) 10.dp else 19.dp,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                label = "sendCorner",
            )
            val sendAlpha = if (streaming || sendEnabled) 1f else 0.4f
            Box(
                Modifier
                    .size(38.dp)
                    .alpha(sendAlpha)
                    .clip(RoundedCornerShape(corner))
                    .background(scheme.primary)
                    .clickable(onClick = if (streaming) onStop else onSend)
                    .semantics {
                        contentDescription = sendLabel
                        role = Role.Button
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (streaming) {
                    Box(Modifier.size(11.dp).clip(RoundedCornerShape(2.dp)).background(scheme.onPrimary))
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** True when the list is scrolled to (or within [thresholdPx] of) the bottom. */
private fun LazyListState.isAtBottom(thresholdPx: Float = 64f): Boolean {
    val info = layoutInfo
    if (info.totalItemsCount == 0) return true
    val last = info.visibleItemsInfo.lastOrNull() ?: return true
    return last.index == info.totalItemsCount - 1 &&
        last.offset + last.size <= info.viewportEndOffset + thresholdPx
}

/**
 * Smoothly follows the growing end of the last item: scrolls only by the
 * delta that is currently below the viewport, with a short animation, instead
 * of snapping (which made streaming look jumpy). Snaps instantly only when
 * the item is not on screen yet.
 */
private suspend fun LazyListState.followBottom(lastIndex: Int) {
    if (lastIndex < 0) return
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull { it.index == lastIndex }
    if (last == null) {
        scrollToItem(lastIndex)
        withFrameNanos { }
        val info2 = layoutInfo
        val last2 = info2.visibleItemsInfo.lastOrNull { it.index == lastIndex } ?: return
        val viewport = info2.viewportEndOffset - info2.viewportStartOffset
        val overflow = last2.size - viewport
        if (overflow > 0) scrollToItem(lastIndex, overflow)
        return
    }
    val delta = last.offset + last.size - info.viewportEndOffset
    if (delta > 0) {
        animateScrollBy(delta.toFloat(), animationSpec = tween(durationMillis = 110, easing = LinearEasing))
    }
}

private fun writeTextToUri(context: Context, uri: Uri, text: String) {
    runCatching {
        context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }
}

private fun readTextFromUri(context: Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
    }.getOrNull()

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, null))
}
