package pl.tatamuminka.klientai.ui.home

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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.tatamuminka.klientai.R
import pl.tatamuminka.klientai.settings.AppSettings
import pl.tatamuminka.klientai.ui.anim.rememberMotionActive
import pl.tatamuminka.klientai.ui.anim.rememberMotionTime
import pl.tatamuminka.klientai.ui.anim.variantSpec
import java.util.Locale
import kotlin.math.sin

sealed interface Segment {
    val text: String
    val length: Int get() = text.length

    data class Para(override val text: String) : Segment
    data class Bullet(override val text: String) : Segment
    data class Code(override val text: String) : Segment
}

enum class AssistantPhase { Thinking, Answering, Done }

sealed interface UiMessage {
    val id: Long

    data class User(override val id: Long, val text: String) : UiMessage

    class Assistant(override val id: Long, val segments: List<Segment>) : UiMessage {
        var phase by mutableStateOf(AssistantPhase.Thinking)
        var thinkSecs by mutableFloatStateOf(0f)
        var revealed by mutableIntStateOf(0)
        val total: Int = segments.sumOf { it.length }
    }
}

@Composable
fun HomeScreen(settings: AppSettings, onOpenSettings: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val spec = variantSpec(settings.variant)
    val motionActive = rememberMotionActive(settings.reduceMotion)
    val time = rememberMotionTime(settings.speed, spec.speedBase, motionActive)

    val messages = remember { mutableStateListOf<UiMessage>() }
    var nextId by remember { mutableLongStateOf(1L) }
    var streaming by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var contextUse by remember { mutableFloatStateOf(0.02f) }
    var replyJob by remember { mutableStateOf<Job?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val paragraphs = stringArrayResource(R.array.demo_paragraphs)
    val bullets = stringArrayResource(R.array.demo_bullets)
    val code = stringResource(R.string.demo_code)

    fun buildSegments(): List<Segment> = buildList {
        paragraphs.forEach { add(Segment.Para(it)) }
        bullets.forEach { add(Segment.Bullet(it)) }
        add(Segment.Code(code))
    }

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || streaming) return
        input = ""
        focusManager.clearFocus()
        messages.add(UiMessage.User(nextId++, trimmed))
        val assistant = UiMessage.Assistant(nextId++, buildSegments())
        messages.add(assistant)
        streaming = true
        contextUse = 0.06f
        replyJob = scope.launch {
            listState.scrollToItem(messages.lastIndex)
            delay(1400)
            assistant.thinkSecs = 1.4f
            assistant.phase = AssistantPhase.Answering
            contextUse = 0.11f
            var revealedChars = 0f
            var last = System.nanoTime()
            while (revealedChars < assistant.total) {
                delay(33)
                val now = System.nanoTime()
                revealedChars += CHARS_PER_SECOND * (now - last) / 1_000_000_000f
                last = now
                assistant.revealed = minOf(assistant.total, revealedChars.toInt())
                listState.scrollToItem(messages.lastIndex)
            }
            assistant.phase = AssistantPhase.Done
            contextUse = 0.14f
            streaming = false
        }
    }

    fun stop() {
        replyJob?.cancel()
        replyJob = null
        streaming = false
        val last = messages.lastOrNull()
        if (last is UiMessage.Assistant) last.phase = AssistantPhase.Done
    }

    fun newChat() {
        replyJob?.cancel()
        replyJob = null
        streaming = false
        messages.clear()
        input = ""
        contextUse = 0.02f
    }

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
                hasMessages = messages.isNotEmpty(),
                onOpenSettings = onOpenSettings,
                onNewChat = ::newChat,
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
            Composer(
                input = input,
                onInput = { input = it },
                streaming = streaming,
                onSend = { send(input) },
                onStop = ::stop,
                settings = settings,
                time = time,
            )
        }
    }
}

private const val CHARS_PER_SECOND = 150f

@Composable
private fun ChatTopBar(hasMessages: Boolean, onOpenSettings: () -> Unit, onNewChat: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.open_settings), tint = scheme.onSurface)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(if (hasMessages) R.string.chat_title_demo else R.string.new_chat),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.model_subtitle),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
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
        if (msg.phase != AssistantPhase.Thinking) {
            AnswerBlock(msg, settings.reduceMotion)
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
private fun AnswerBlock(msg: UiMessage.Assistant, reduceMotion: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    var budget = msg.revealed
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (segment in msg.segments) {
            if (budget <= 0) break
            val visible = if (budget >= segment.length) segment.text else segment.text.take(budget)
            when (segment) {
                is Segment.Para -> Text(visible, style = typography.bodyLarge, color = scheme.onSurface)
                is Segment.Bullet -> Row(Modifier.fillMaxWidth()) {
                    Text("•", modifier = Modifier.width(14.dp), style = typography.bodyLarge, color = scheme.onSurfaceVariant)
                    Text(visible, style = typography.bodyLarge, color = scheme.onSurface)
                }
                is Segment.Code -> Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(scheme.surfaceContainerHigh.copy(alpha = 0.85f))
                        .border(1.dp, scheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    Text(
                        text = visible,
                        style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = scheme.onSurface,
                    )
                }
            }
            budget -= segment.length
        }
        if (msg.phase == AssistantPhase.Answering) {
            Caret(reduceMotion)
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
private fun Composer(
    input: String,
    onInput: (String) -> Unit,
    streaming: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    settings: AppSettings,
    time: State<Float>,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    val sendLabel = stringResource(if (streaming) R.string.stop else R.string.send)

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
                    text = stringResource(R.string.model_chip) + " ▾",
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
            Box(
                Modifier
                    .size(38.dp)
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
