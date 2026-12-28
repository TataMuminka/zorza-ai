package pl.tatamuminka.zorza.ui.home

import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.tatamuminka.zorza.R
import pl.tatamuminka.zorza.data.Attachment
import pl.tatamuminka.zorza.data.Attachments
import pl.tatamuminka.zorza.data.ChatExport
import pl.tatamuminka.zorza.data.ChatRepository
import pl.tatamuminka.zorza.data.ConversationEntity
import pl.tatamuminka.zorza.data.InstalledModel
import pl.tatamuminka.zorza.data.ModelManagerHolder
import pl.tatamuminka.zorza.data.SearchProvider
import pl.tatamuminka.zorza.data.WebSource
import pl.tatamuminka.zorza.engine.ModelStatus
import pl.tatamuminka.zorza.settings.AppSettings
import pl.tatamuminka.zorza.ui.anim.rememberMotionActive
import pl.tatamuminka.zorza.ui.anim.rememberMotionTime
import pl.tatamuminka.zorza.ui.anim.variantSpec
import pl.tatamuminka.zorza.ui.markdown.MarkdownContent
import java.io.File
import java.util.Locale
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    session: ChatSession,
    settings: AppSettings,
    modelStatus: ModelStatus,
    onOpenSettings: () -> Unit,
    onToggleWebSearch: () -> Unit = {},
    onWebSearchEnabledChange: (Boolean) -> Unit = {},
    onWebSearchProviderChange: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val spec = variantSpec(settings.variant)
    val motionActive = rememberMotionActive(settings.reduceMotion)
    val time = rememberMotionTime(settings.speed, spec.speedBase, motionActive)

    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val conversations by session.chatRepository.conversations(searchQuery)
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val temporary = session.temporary
    val activeConversation = if (temporary) {
        null
    } else {
        conversations.firstOrNull { it.id == session.currentConversation?.id } ?: session.currentConversation
    }

    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val modelManager = remember { ModelManagerHolder.get(context) }
    val installedModels by modelManager.installed.collectAsStateWithLifecycle()
    var showModelPicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { modelManager.refresh() }

    val defaultTitle = stringResource(R.string.new_chat)
    val temporaryTitle = stringResource(R.string.temp_chat_title)
    val modelReady = modelStatus is ModelStatus.Ready

    var renameTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var promptTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var editTarget by remember { mutableStateOf<UiMessage.User?>(null) }
    var exportTargetId by remember { mutableStateOf<Long?>(null) }
    var showWebMenu by remember { mutableStateOf(false) }

    SideEffect {
        session.settings = settings
        session.onOpenSettings = onOpenSettings
        session.isAtBottomProvider = { listState.isAtBottom() }
    }

    LaunchedEffect(Unit) {
        session.followRequests.collect {
            // Two frames: the first one lays out the new text, the second catches
            // growth that happened while our own scroll animation was running.
            withFrameNanos { }
            listState.followBottom(session.messages.lastIndex)
            withFrameNanos { }
            listState.followBottom(session.messages.lastIndex)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val id = exportTargetId
        exportTargetId = null
        if (uri != null && id != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    val json = session.chatRepository.exportJson(id) ?: return@withContext false
                    writeTextToUri(context, uri, json)
                }
                if (!ok) {
                    Toast.makeText(context, R.string.export_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val attachLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { Attachments.import(context, uri) }.getOrNull()
                }
                when (result) {
                    is Attachments.ImportResult.Ok -> {
                        if (session.pendingAttachments.size >= Attachments.MAX_ATTACHMENTS) {
                            Toast.makeText(context, R.string.attachment_limit, Toast.LENGTH_SHORT).show()
                        } else {
                            session.pendingAttachments.add(result.attachment)
                        }
                    }
                    is Attachments.ImportResult.Error -> {
                        val message = when (result.code) {
                            "too_large" -> R.string.attachment_too_large
                            "no_text" -> R.string.attachment_no_text
                            else -> R.string.attachment_unsupported
                        }
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                    null -> Toast.makeText(context, R.string.attachment_unsupported, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun loadConversation(conversation: ConversationEntity) {
        session.loadConversation(conversation)
        scope.launch { drawerState.close() }
    }

    fun startNewChat(temporaryChat: Boolean) {
        session.startNewChat(temporaryChat)
        scope.launch { drawerState.close() }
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
                currentConversationId = if (temporary) null else session.currentConversation?.id,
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
                    scope.launch { session.chatRepository.setPinned(conversation.id, !conversation.pinned) }
                },
                onShare = { conversation ->
                    scope.launch {
                        val msgs = session.chatRepository.messages(conversation.id)
                        shareText(context, ChatExport.toMarkdown(conversation.title, msgs))
                    }
                },
                onExport = { conversation ->
                    exportTargetId = conversation.id
                    exportLauncher.launch("zorza-${conversation.id}.json")
                },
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
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onNewChat = { startNewChat(false) },
                    onOpenSettings = onOpenSettings,
                )
                ContextBar(
                    fraction = session.contextUse,
                    usedTokens = session.contextTokens,
                    limitTokens = if (session.contextLimit > 0) session.contextLimit else settings.contextSize,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (session.messages.isEmpty()) {
                        EmptyState(settings = settings, time = time, onSuggestion = { session.send(it) })
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(items = session.messages, key = { it.id }) { message ->
                                when (message) {
                                    is UiMessage.User -> UserBubble(
                                        text = message.text,
                                        attachments = message.attachments,
                                        reduceMotion = settings.reduceMotion,
                                        showEdit = !session.streaming &&
                                            message.id == session.messages.lastOrNull { it is UiMessage.User }?.id,
                                        onEdit = { editTarget = message },
                                    )
                                    is UiMessage.Assistant -> AssistantBlock(
                                        msg = message,
                                        settings = settings,
                                        time = time,
                                        showActions = !session.streaming &&
                                            message.id == session.messages.lastOrNull()?.id,
                                        onRegenerate = { session.regenerate(message.id) },
                                        onContinue = { session.continueAnswer(message.id) },
                                    )
                                }
                            }
                        }
                    }
                }
                if (!modelReady) {
                    ModelHint(status = modelStatus, onClick = onOpenSettings)
                } else {
                    ModelChipRow(modelStatus = modelStatus, onClick = { showModelPicker = true })
                }
                val webAvailable = context.resources.getBoolean(R.bool.network_enabled) && settings.webSearchEnabled
                val webActive = webAvailable && settings.webSearchDefaultOn
                Composer(
                    input = session.input,
                    onInput = { session.input = it },
                    streaming = session.streaming,
                    sendEnabled = modelReady,
                    onSend = { session.send(session.input) },
                    onStop = session::stop,
                    settings = settings,
                    time = time,
                    webAvailable = webAvailable,
                    webActive = webActive,
                    onWebMenu = { showWebMenu = true },
                    pendingAttachments = session.pendingAttachments,
                    onAttach = {
                        attachLauncher.launch(arrayOf("text/*", "application/pdf", "application/json", "application/xml", "image/*", "*/*"))
                    },
                    onRemoveAttachment = { attachment -> session.pendingAttachments.remove(attachment) },
                )
            }
        }
    }

    if (showWebMenu) {
        ModalBottomSheet(onDismissRequest = { showWebMenu = false }) {
            WebToolSheet(
                settings = settings,
                onEnabledChange = onWebSearchEnabledChange,
                onAlwaysOnChange = { onToggleWebSearch() },
                onProviderChange = onWebSearchProviderChange,
                onOpenSettings = {
                    showWebMenu = false
                    onOpenSettings()
                },
            )
        }
    }

    renameTarget?.let { target ->
        RenameConversationDialog(
            conversation = target,
            onDismiss = { renameTarget = null },
            onConfirm = { newTitle ->
                scope.launch {
                    session.chatRepository.rename(target.id, newTitle)
                    if (session.currentConversation?.id == target.id) {
                        session.currentConversation = session.chatRepository.getConversation(target.id)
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
                    session.chatRepository.setSystemPrompt(target.id, newPrompt)
                    if (session.currentConversation?.id == target.id) {
                        session.currentConversation = session.chatRepository.getConversation(target.id)
                    }
                }
            },
        )
    }
    if (showModelPicker) {
        ModelPickerDialog(
            installed = installedModels,
            defaultModelName = settings.modelPath?.let { File(it).name },
            selectedPath = session.conversationModelPath,
            onSelect = { path ->
                session.conversationModelPath = path
                session.currentConversation?.let { conv ->
                    scope.launch {
                        session.chatRepository.setConversationModel(conv.id, path)
                        session.currentConversation = session.chatRepository.getConversation(conv.id)
                    }
                }
                showModelPicker = false
            },
            onDismiss = { showModelPicker = false },
            onOpenModelManager = {
                showModelPicker = false
                onOpenSettings()
            },
        )
    }
    editTarget?.let { target ->
        EditMessageDialog(
            initialText = target.text,
            onDismiss = { editTarget = null },
            onConfirm = { newText -> session.editUserMessage(target.id, newText) },
        )
    }
    deleteTarget?.let { target ->
        DeleteConversationDialog(
            conversation = target,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                scope.launch {
                    session.chatRepository.delete(target.id)
                    session.onConversationDeleted(target.id)
                }
            },
        )
    }
}

@Composable
private fun ChatTopBar(
    title: String,
    onOpenDrawer: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onOpenDrawer) {
            Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.menu), tint = scheme.onSurface)
        }
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onNewChat) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.new_chat_action), tint = scheme.onSurface)
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings_title), tint = scheme.onSurface)
        }
    }
}

@Composable
private fun ContextBar(
    fraction: Float,
    usedTokens: Int,
    limitTokens: Int,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 600),
        label = "contextBar",
    )
    val remaining = (limitTokens - usedTokens).coerceAtLeast(0)
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.context_used_label, usedTokens),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.context_left_label, remaining),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(scheme.onSurface.copy(alpha = 0.10f)),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animated)
                    .background(scheme.primary),
            )
        }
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
        if (settings.showWelcome) {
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
private fun UserBubble(
    text: String,
    attachments: List<Attachment>,
    reduceMotion: Boolean,
    showEdit: Boolean,
    onEdit: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().enterFromBottom(reduceMotion),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (showEdit) {
            TextButton(onClick = onEdit) {
                Text(stringResource(R.string.action_edit), style = MaterialTheme.typography.labelSmall)
            }
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 24.dp).weight(1f, fill = false),
        ) {
            attachments.forEach { attachment ->
                Text(
                    text = when (attachment.kind) {
                                    "pdf" -> "PDF · "
                                    "image" -> "IMG · "
                                    else -> ""
                                } + attachment.name,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (text.isNotEmpty()) {
                Text(
                    text = text,
                    modifier = Modifier
                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 6.dp, bottomStart = 18.dp))
                        .background(scheme.primary)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    color = scheme.onPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
private fun EditMessageDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_edit)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 6,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text); onDismiss() }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun AssistantBlock(
    msg: UiMessage.Assistant,
    settings: AppSettings,
    time: State<Float>,
    showActions: Boolean,
    onRegenerate: () -> Unit,
    onContinue: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var thinkExpanded by remember(msg.id) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().enterFromBottom(settings.reduceMotion),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniOrb(
                settings = settings,
                time = time,
                size = 30.dp,
                speaking = msg.phase == AssistantPhase.Answering,
                animated = msg.phase != AssistantPhase.Done,
                animateAppear = msg.phase != AssistantPhase.Done,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.assistant_header),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                if (msg.phase != AssistantPhase.Thinking && (msg.thinkSecs > 0f || msg.thinkText.isNotEmpty())) {
                    val timeText = stringResource(
                        R.string.thinking_done,
                        String.format(Locale.getDefault(), "%.1f", msg.thinkSecs),
                    )
                    if (msg.thinkText.isNotEmpty()) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { thinkExpanded = !thinkExpanded }
                                .padding(end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(timeText, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer { rotationZ = if (thinkExpanded) 180f else 0f },
                            )
                        }
                    } else {
                        Text(timeText, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (thinkExpanded && msg.thinkText.isNotEmpty()) {
            Text(
                text = msg.thinkText,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.surfaceContainer.copy(alpha = 0.6f))
                    .padding(10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        if (msg.text.isNotEmpty()) {
            MarkdownContent(
                text = msg.text,
                modifier = Modifier.fillMaxWidth(),
                sources = msg.sources,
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
        if (msg.loopStopped) {
            Text(
                text = stringResource(R.string.loop_stopped),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        if (msg.sources.isNotEmpty()) {
            SourceList(msg.sources)
        }
        if (msg.phase == AssistantPhase.Answering) {
            Caret(settings.reduceMotion)
        }
        if (showActions && msg.phase == AssistantPhase.Done) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onRegenerate) { Text(stringResource(R.string.action_regenerate)) }
                if (msg.truncated) {
                    TextButton(onClick = onContinue) { Text(stringResource(R.string.action_continue)) }
                }
            }
        }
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
private fun ModelChipRow(modelStatus: ModelStatus, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val text = when (modelStatus) {
        is ModelStatus.Ready -> File(modelStatus.path).name.removeSuffix(".gguf")
        else -> stringResource(R.string.model_chip_none)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(scheme.surfaceContainer.copy(alpha = 0.72f))
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = "$text ▾",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ModelPickerDialog(
    installed: List<InstalledModel>,
    defaultModelName: String?,
    selectedPath: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
    onOpenModelManager: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_model_for_chat)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ModelPickerRow(
                    title = stringResource(R.string.default_model_option),
                    subtitle = defaultModelName ?: stringResource(R.string.model_none),
                    selected = selectedPath == null,
                    onClick = { onSelect(null) },
                )
                installed.forEach { model ->
                    ModelPickerRow(
                        title = model.name,
                        subtitle = listOfNotNull(model.meta?.quantization, formatModelSize(model.sizeBytes))
                            .joinToString(" · "),
                        selected = selectedPath == model.path,
                        onClick = { onSelect(model.path) },
                    )
                }
                if (installed.isEmpty()) {
                    TextButton(onClick = onOpenModelManager) {
                        Text(stringResource(R.string.no_models_installed_hint))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun ModelPickerRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = scheme.primary)
        }
    }
}

private fun formatModelSize(bytes: Long): String {
    val mb = 1024.0 * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.getDefault(), "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.getDefault(), "%.0f MB", bytes / mb)
        else -> "$bytes B"
    }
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
private fun SourceList(sources: List<WebSource>) {
    val scheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.sources_header),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
        sources.forEachIndexed { index, source ->
            val host = runCatching { Uri.parse(source.url).host }.getOrNull().orEmpty()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.surfaceContainer.copy(alpha = 0.6f))
                    .clickable { runCatching { uriHandler.openUri(source.url) } }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("[${index + 1}]", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = source.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (host.isNotBlank()) {
                        Text(
                            text = host,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Composer(
    input: String,
    onInput: (String) -> Unit,
    streaming: Boolean,
    sendEnabled: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    settings: AppSettings,
    time: State<Float>,
    webAvailable: Boolean,
    webActive: Boolean,
    onWebMenu: () -> Unit,
    pendingAttachments: List<Attachment>,
    onAttach: () -> Unit,
    onRemoveAttachment: (Attachment) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    val sendLabel = stringResource(if (streaming) R.string.stop else R.string.send)
    val webDescription = stringResource(if (webActive) R.string.web_toggle_on else R.string.web_toggle_off)

    Box(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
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
                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
        ) {
            if (pendingAttachments.isNotEmpty()) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pendingAttachments.forEach { attachment ->
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(scheme.surfaceContainerHigh)
                                .clickable { onRemoveAttachment(attachment) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = when (attachment.kind) {
                        "pdf" -> "PDF · "
                        "image" -> "IMG · "
                        else -> ""
                    } + attachment.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 180.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(R.string.attachment_remove),
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
            BasicTextField(
                value = input,
                onValueChange = onInput,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                maxLines = 5,
                cursorBrush = SolidColor(scheme.primary),
                decorationBox = { innerTextField ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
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
            Spacer(Modifier.height(2.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (webAvailable) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (webActive) scheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                            .clickable(onClick = onWebMenu)
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .semantics {
                                contentDescription = webDescription
                                role = Role.Button
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = if (webActive) scheme.primary else scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.web_chip_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (webActive) scheme.primary else scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                IconButton(onClick = onAttach, enabled = !streaming, modifier = Modifier.size(38.dp)) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = stringResource(R.string.attach),
                        tint = scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebToolSheet(
    settings: AppSettings,
    onEnabledChange: (Boolean) -> Unit,
    onAlwaysOnChange: (Boolean) -> Unit,
    onProviderChange: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.tools_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, contentDescription = null, tint = scheme.primary)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    text = stringResource(R.string.web_search_enabled),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.web_search_enabled_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Switch(checked = settings.webSearchEnabled, onCheckedChange = onEnabledChange)
        }
        if (settings.webSearchEnabled) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 36.dp)) {
                    Text(
                        text = stringResource(R.string.web_default_on),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.web_default_on_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Switch(checked = settings.webSearchDefaultOn, onCheckedChange = onAlwaysOnChange)
            }
            Text(
                text = stringResource(R.string.web_provider),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp),
            )
            SearchProvider.entries.forEach { provider ->
                val selected = settings.webSearchProvider == provider.key
                val missingKey = provider.needsApiKey && when (provider) {
                    SearchProvider.TAVILY -> settings.tavilyApiKey.isBlank()
                    SearchProvider.BRAVE -> settings.braveApiKey.isBlank()
                    SearchProvider.EXA -> settings.exaApiKey.isBlank()
                    else -> false
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onProviderChange(provider.key) }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(providerLabelFor(provider)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (missingKey) {
                        Text(
                            text = stringResource(R.string.web_sheet_no_key),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.error,
                            modifier = Modifier.padding(end = 10.dp),
                        )
                    }
                    if (selected) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = scheme.primary)
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(vertical = 12.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Default.Settings, contentDescription = null, tint = scheme.onSurfaceVariant)
                Text(
                    text = stringResource(R.string.web_settings_button),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
            }
        }
    }
}

private fun providerLabelFor(provider: SearchProvider): Int = when (provider) {
    SearchProvider.DUCKDUCKGO -> R.string.provider_duckduckgo
    SearchProvider.SEARXNG -> R.string.provider_searxng
    SearchProvider.TAVILY -> R.string.provider_tavily
    SearchProvider.BRAVE -> R.string.provider_brave
    SearchProvider.EXA -> R.string.provider_exa
}

/** True when the list is scrolled to (or within [thresholdPx] of) the bottom. */
private fun LazyListState.isAtBottom(thresholdPx: Float = 480f): Boolean {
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

private fun writeTextToUri(context: Context, uri: Uri, text: String): Boolean =
    runCatching {
        context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
    }.getOrDefault(false)

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, null))
}
