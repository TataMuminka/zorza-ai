package pl.tatamuminka.zorza.ui.settings

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.tatamuminka.zorza.R
import pl.tatamuminka.zorza.data.SearchProvider
import pl.tatamuminka.zorza.data.WebSearchClient
import pl.tatamuminka.zorza.settings.ChatRole
import pl.tatamuminka.zorza.settings.MemoryEntry
import pl.tatamuminka.zorza.settings.MemoryStore
import pl.tatamuminka.zorza.settings.RoleCatalog
import pl.tatamuminka.zorza.ui.roleDisplayName
import pl.tatamuminka.zorza.settings.AnimationVariant
import pl.tatamuminka.zorza.settings.AppSettings
import pl.tatamuminka.zorza.settings.ThemeModePref
import pl.tatamuminka.zorza.ui.theme.Palette
import pl.tatamuminka.zorza.ui.theme.Palettes
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onModelPath: (String?) -> Unit,
    onMmprojPath: (String?) -> Unit,
    onContextSize: (Int) -> Unit,
    onMaxTokens: (Int) -> Unit,
    onThemeMode: (ThemeModePref) -> Unit,
    onMaterialYou: (Boolean) -> Unit,
    onPalette: (String) -> Unit,
    onAmoled: (Boolean) -> Unit,
    onVariant: (AnimationVariant) -> Unit,
    onSpeed: (Float) -> Unit,
    onIntensity: (Float) -> Unit,
    onSoftness: (Float) -> Unit,
    onReduceMotion: (Boolean) -> Unit,
    onDefaultSystemPrompt: (String) -> Unit,
    onActiveRoleId: (String) -> Unit,
    onAddRole: (ChatRole) -> Unit,
    onDeleteRole: (String) -> Unit,
    onUpdateRole: (ChatRole) -> Unit,
    onBuiltinRolePrompt: (String, String) -> Unit,
    onResetRolePrompt: (String) -> Unit,
    onMemoryEnabled: (Boolean) -> Unit,
    onMemoryAuto: (Boolean) -> Unit,
    onMemoriesChange: (List<MemoryEntry>) -> Unit,
    onOpenModelManager: () -> Unit,
    onShowWelcome: (Boolean) -> Unit,
    onImportJson: (String) -> Unit,
    onTemperature: (Float) -> Unit,
    onTopP: (Float) -> Unit,
    onTopK: (Int) -> Unit,
    onMinP: (Float) -> Unit,
    onRepeatPenalty: (Float) -> Unit,
    onSeed: (Int) -> Unit,
    onGpuOffload: (Boolean) -> Unit,
    onShareLogs: () -> Unit,
    onThreads: (Int) -> Unit,
    onKvQuantized: (Boolean) -> Unit,
    onAutoCompress: (Boolean) -> Unit,
    onWebSearchEnabled: (Boolean) -> Unit,
    onWebSearchProvider: (String) -> Unit,
    onSearxngUrl: (String) -> Unit,
    onWebSearchMaxResults: (Int) -> Unit,
    onWebFetchPages: (Boolean) -> Unit,
    onTavilyApiKey: (String) -> Unit,
    onBraveApiKey: (String) -> Unit,
    onExaApiKey: (String) -> Unit,
    onLoopGuard: (Boolean) -> Unit,
    onWebSearchDefaultOn: (Boolean) -> Unit,
) {
    BackHandler(onBack = onBack)
    val networkEnabled = LocalContext.current.resources.getBoolean(R.bool.network_enabled)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CollapsibleSection(
                title = stringResource(R.string.section_appearance),
                initiallyExpanded = true,
            ) {
                AppearanceContent(
                    settings = settings,
                    onThemeMode = onThemeMode,
                    onMaterialYou = onMaterialYou,
                    onPalette = onPalette,
                    onAmoled = onAmoled,
                    onShowWelcome = onShowWelcome,
                )
            }
            CollapsibleSection(title = stringResource(R.string.section_animations)) {
                AnimationContent(
                    settings = settings,
                    onVariant = onVariant,
                    onSpeed = onSpeed,
                    onIntensity = onIntensity,
                    onSoftness = onSoftness,
                    onReduceMotion = onReduceMotion,
                )
            }
            CollapsibleSection(title = stringResource(R.string.section_chat)) {
                ChatSettingsContent(
                    settings = settings,
                    onDefaultSystemPrompt = onDefaultSystemPrompt,
                    onActiveRoleId = onActiveRoleId,
                    onAddRole = onAddRole,
                    onDeleteRole = onDeleteRole,
                    onUpdateRole = onUpdateRole,
                    onBuiltinRolePrompt = onBuiltinRolePrompt,
                    onResetRolePrompt = onResetRolePrompt,
                )
            }
            CollapsibleSection(title = stringResource(R.string.section_memory)) {
                MemoryContent(
                    settings = settings,
                    onMemoryEnabled = onMemoryEnabled,
                    onMemoryAuto = onMemoryAuto,
                    onMemoriesChange = onMemoriesChange,
                )
            }
            CollapsibleSection(title = stringResource(R.string.section_model)) {
                ModelContent(
                    modelPath = settings.modelPath,
                    mmprojPath = settings.mmprojPath,
                    onModelPath = onModelPath,
                    onMmprojPath = onMmprojPath,
                    onOpenModelManager = onOpenModelManager,
                )
            }
            CollapsibleSection(title = stringResource(R.string.section_generation)) {
                GenerationContent(
                    settings = settings,
                    onContextSize = onContextSize,
                    onMaxTokens = onMaxTokens,
                    onTemperature = onTemperature,
                    onTopP = onTopP,
                    onTopK = onTopK,
                    onMinP = onMinP,
                    onRepeatPenalty = onRepeatPenalty,
                    onSeed = onSeed,
                    onGpuOffload = onGpuOffload,
                    onThreads = onThreads,
                    onKvQuantized = onKvQuantized,
                    onAutoCompress = onAutoCompress,
                    onLoopGuard = onLoopGuard,
                )
            }
            if (networkEnabled) {
                CollapsibleSection(title = stringResource(R.string.section_web)) {
                    WebSearchContent(
                        settings = settings,
                        onWebSearchEnabled = onWebSearchEnabled,
                        onWebSearchDefaultOn = onWebSearchDefaultOn,
                        onWebSearchProvider = onWebSearchProvider,
                        onSearxngUrl = onSearxngUrl,
                        onWebSearchMaxResults = onWebSearchMaxResults,
                        onWebFetchPages = onWebFetchPages,
                        onTavilyApiKey = onTavilyApiKey,
                        onBraveApiKey = onBraveApiKey,
                        onExaApiKey = onExaApiKey,
                    )
                }
            }
            CollapsibleSection(title = stringResource(R.string.section_language)) {
                Text(
                    text = stringResource(R.string.language_auto),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            CollapsibleSection(title = stringResource(R.string.section_data)) {
                DataContent(onImportJson = onImportJson)
            }
            CollapsibleSection(title = stringResource(R.string.section_about)) {
                AboutContent(onShareLogs = onShareLogs)
            }
        }
    }
}

/** Card with a tappable header that expands/collapses its content. */
@Composable
private fun CollapsibleSection(
    title: String,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "sectionChevron",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surfaceContainer.copy(alpha = 0.72f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.6f), shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceContent(
    settings: AppSettings,
    onThemeMode: (ThemeModePref) -> Unit,
    onMaterialYou: (Boolean) -> Unit,
    onPalette: (String) -> Unit,
    onAmoled: (Boolean) -> Unit,
    onShowWelcome: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val darkTheme = scheme.background.luminance() < 0.5f
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val materialYouActive = settings.materialYou && dynamicSupported

    Text(
        text = stringResource(R.string.theme_mode),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    val modes = listOf(
        ThemeModePref.DARK to R.string.theme_dark,
        ThemeModePref.LIGHT to R.string.theme_light,
        ThemeModePref.SYSTEM to R.string.theme_system,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        modes.forEachIndexed { index, (mode, label) ->
            SegmentedButton(
                selected = settings.themeMode == mode,
                onClick = { onThemeMode(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                icon = {},
                label = {
                    Text(
                        text = stringResource(label),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Star, contentDescription = null, tint = scheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.material_you), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(
                    if (dynamicSupported) R.string.material_you_sub else R.string.material_you_unsupported,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = materialYouActive,
            enabled = dynamicSupported,
            onCheckedChange = onMaterialYou,
        )
    }
    if (materialYouActive) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColorDot(scheme.primary)
            Spacer(Modifier.width(5.dp))
            ColorDot(scheme.secondary)
            Spacer(Modifier.width(5.dp))
            ColorDot(scheme.tertiary)
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.material_you_active),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    } else {
        Text(
            text = stringResource(R.string.palette_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Palettes.forEach { palette ->
            PaletteRow(
                palette = palette,
                selected = settings.palette == palette.key,
                darkTheme = darkTheme,
                onClick = { onPalette(palette.key) },
            )
        }
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.amoled), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(R.string.amoled_sub),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(checked = settings.amoled, onCheckedChange = onAmoled)
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.show_welcome), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(R.string.show_welcome_sub),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(checked = settings.showWelcome, onCheckedChange = onShowWelcome)
    }
}

@Composable
private fun PaletteRow(palette: Palette, selected: Boolean, darkTheme: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tone = if (darkTheme) palette.dark else palette.light
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) scheme.primary.copy(alpha = 0.10f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) scheme.primary.copy(alpha = 0.45f) else scheme.outlineVariant.copy(alpha = 0.6f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColorDot(tone.primary)
        Spacer(Modifier.width(5.dp))
        ColorDot(tone.accent)
        Spacer(Modifier.width(5.dp))
        ColorDot(tone.info)
        Spacer(Modifier.width(12.dp))
        Text(
            text = palette.name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurface,
        )
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = scheme.primary)
        }
    }
}

@Composable
private fun ColorDot(color: Color, size: Dp = 16.dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnimationContent(
    settings: AppSettings,
    onVariant: (AnimationVariant) -> Unit,
    onSpeed: (Float) -> Unit,
    onIntensity: (Float) -> Unit,
    onSoftness: (Float) -> Unit,
    onReduceMotion: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = stringResource(R.string.anim_variant),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    val variants = listOf(
        AnimationVariant.SUBTLE to R.string.variant_subtle,
        AnimationVariant.FULL to R.string.variant_full,
        AnimationVariant.VIVID to R.string.variant_vivid,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        variants.forEachIndexed { index, (variant, label) ->
            SegmentedButton(
                selected = settings.variant == variant,
                onClick = { onVariant(variant) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = variants.size),
                icon = {},
                label = {
                    Text(
                        text = stringResource(label),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
    SliderRow(
        label = stringResource(R.string.anim_speed),
        valueLabel = String.format(Locale.getDefault(), "%.1f×", settings.speed),
        value = settings.speed,
        range = 0.2f..2.5f,
        onChange = onSpeed,
    )
    SliderRow(
        label = stringResource(R.string.anim_intensity),
        valueLabel = "${(settings.intensity * 100f).roundToInt()}%",
        value = settings.intensity,
        range = 0.3f..1.5f,
        onChange = onIntensity,
    )
    SliderRow(
        label = stringResource(R.string.anim_softness),
        valueLabel = "${settings.softness.roundToInt()} px",
        value = settings.softness,
        range = 40f..140f,
        onChange = onSoftness,
    )
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.anim_reduce), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(R.string.anim_reduce_sub),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(checked = settings.reduceMotion, onCheckedChange = onReduceMotion)
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
        )
    }
}

@Composable
private fun ModelContent(
    modelPath: String?,
    mmprojPath: String?,
    onModelPath: (String?) -> Unit,
    onMmprojPath: (String?) -> Unit,
    onOpenModelManager: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    fun importAndApply(uri: Uri?, apply: (String) -> Unit) {
        if (uri == null) return
        busy = true
        scope.launch {
            val imported = withContext(Dispatchers.IO) { importGguf(context, uri) }
            busy = false
            if (imported != null) {
                apply(imported)
            } else {
                Toast.makeText(context, R.string.model_import_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        importAndApply(uri) { onModelPath(it) }
    }
    val mmprojPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        importAndApply(uri) { onMmprojPath(it) }
    }
    val scheme = MaterialTheme.colorScheme
    Text(
        text = stringResource(R.string.model_current),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        text = modelPath?.let { File(it).name } ?: stringResource(R.string.model_none),
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy) {
            Text(stringResource(R.string.model_pick))
        }
        if (modelPath != null) {
            TextButton(onClick = { onModelPath(null) }, enabled = !busy) {
                Text(stringResource(R.string.model_clear))
            }
        }
    }
    OutlinedButton(onClick = onOpenModelManager, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.model_manager))
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    Text(
        text = stringResource(R.string.mmproj_label),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        text = mmprojPath?.let { File(it).name } ?: stringResource(R.string.mmproj_none),
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { mmprojPicker.launch(arrayOf("*/*")) }, enabled = !busy) {
            Text(stringResource(R.string.mmproj_pick))
        }
        if (mmprojPath != null) {
            TextButton(onClick = { onMmprojPath(null) }, enabled = !busy) {
                Text(stringResource(R.string.mmproj_clear))
            }
        }
    }
    Text(
        text = stringResource(R.string.mmproj_hint),
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
    )
    if (busy) {
        Text(
            text = stringResource(R.string.model_copying),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.primary,
        )
    }
}

/** Copies a GGUF file picked via SAF into files/models with a sanitized name. */
private fun importGguf(context: Context, uri: Uri): String? = runCatching {
    // Sanitize the display name: a malicious DocumentsProvider could return
    // "../zorza.db" to escape the models directory.
    val rawName = queryDisplayName(context, uri)?.let { File(it).name }.orEmpty()
    val safeName = rawName.takeIf {
        it.isNotBlank() && it != "." && it != ".." && it.endsWith(".gguf", ignoreCase = true)
    } ?: "model.gguf"
    val dir = File(context.filesDir, "models").apply { mkdirs() }
    val target = File(dir, safeName)
    if (target.canonicalPath != File(dir.canonicalFile, safeName).path) {
        error("Invalid file name")
    }
    val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot open the selected file")
    val tmp = File(dir, safeName + ".import.part")
    stream.use { input -> tmp.outputStream().use { output -> input.copyTo(output) } }
    if (target.exists()) target.delete()
    if (!tmp.renameTo(target)) {
        tmp.delete()
        error("Cannot save the imported file")
    }
    target.absolutePath
}.getOrNull()

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenerationContent(
    settings: AppSettings,
    onContextSize: (Int) -> Unit,
    onMaxTokens: (Int) -> Unit,
    onTemperature: (Float) -> Unit,
    onTopP: (Float) -> Unit,
    onTopK: (Int) -> Unit,
    onMinP: (Float) -> Unit,
    onRepeatPenalty: (Float) -> Unit,
    onSeed: (Int) -> Unit,
    onGpuOffload: (Boolean) -> Unit,
    onThreads: (Int) -> Unit,
    onKvQuantized: (Boolean) -> Unit,
    onAutoCompress: (Boolean) -> Unit,
    onLoopGuard: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var localContext by remember(settings.contextSize) { mutableStateOf(settings.contextSize.toFloat()) }
    var localMaxTokens by remember(settings.maxTokens) { mutableStateOf(settings.maxTokens.toFloat()) }
    Text(
        text = stringResource(R.string.context_size),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        text = stringResource(R.string.tokens_count, localContext.roundToInt()),
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.primary,
    )
    Slider(
        value = localContext,
        onValueChange = { raw ->
            localContext = (((raw / 1024f).roundToInt() * 1024).coerceIn(1024, 16384)).toFloat()
        },
        onValueChangeFinished = { onContextSize(localContext.roundToInt()) },
        valueRange = 1024f..16384f,
    )
    Text(
        text = stringResource(R.string.context_size_note),
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
    )
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    Text(
        text = stringResource(R.string.max_tokens),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        text = stringResource(R.string.tokens_count, localMaxTokens.roundToInt()),
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.primary,
    )
    Slider(
        value = localMaxTokens,
        onValueChange = { raw ->
            localMaxTokens = (((raw / 128f).roundToInt() * 128).coerceIn(128, 4096)).toFloat()
        },
        onValueChangeFinished = { onMaxTokens(localMaxTokens.roundToInt()) },
        valueRange = 128f..4096f,
    )
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    Text(
        text = stringResource(R.string.sampling_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AssistChip(
            onClick = {
                onTemperature(0.8f); onTopP(0.95f); onTopK(40); onMinP(0.05f); onRepeatPenalty(1.1f)
            },
            label = { Text(stringResource(R.string.preset_balanced)) },
        )
        AssistChip(
            onClick = {
                onTemperature(0.3f); onTopP(0.9f); onTopK(20); onMinP(0.08f); onRepeatPenalty(1.1f)
            },
            label = { Text(stringResource(R.string.preset_precise)) },
        )
        AssistChip(
            onClick = {
                onTemperature(1.15f); onTopP(0.98f); onTopK(60); onMinP(0.02f); onRepeatPenalty(1.05f)
            },
            label = { Text(stringResource(R.string.preset_creative)) },
        )
    }
    ParamSlider(
        label = stringResource(R.string.param_temperature),
        value = settings.temperature,
        range = 0f..2f,
        display = { String.format(Locale.getDefault(), "%.2f", it) },
        onChange = onTemperature,
    )
    ParamSlider(
        label = stringResource(R.string.param_top_p),
        value = settings.topP,
        range = 0.5f..1f,
        display = { String.format(Locale.getDefault(), "%.2f", it) },
        onChange = onTopP,
    )
    ParamSlider(
        label = stringResource(R.string.param_top_k),
        value = settings.topK.toFloat(),
        range = 0f..100f,
        display = { it.roundToInt().toString() },
        onChange = { onTopK(it.roundToInt()) },
    )
    ParamSlider(
        label = stringResource(R.string.param_min_p),
        value = settings.minP,
        range = 0f..0.3f,
        display = { String.format(Locale.getDefault(), "%.2f", it) },
        onChange = onMinP,
    )
    ParamSlider(
        label = stringResource(R.string.param_repeat),
        value = settings.repeatPenalty,
        range = 1f..1.5f,
        display = { String.format(Locale.getDefault(), "%.2f", it) },
        onChange = onRepeatPenalty,
    )
    SeedRow(seed = settings.seed, onSeed = onSeed)
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    val autoThreads = remember { runCatching { pl.tatamuminka.zorza.engine.LlamaEngine.defaultThreads() }.getOrDefault(4) }
    val autoThreadsLabel = stringResource(R.string.threads_auto) + " ($autoThreads)"
    ParamSlider(
        label = stringResource(R.string.param_threads),
        value = settings.threads.toFloat(),
        range = 0f..8f,
        display = { value ->
            val v = value.roundToInt()
            if (v == 0) autoThreadsLabel else v.toString()
        },
        onChange = { onThreads(it.roundToInt()) },
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.kv_quantized_title), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(R.string.kv_quantized_sub),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(checked = settings.quantizedKv, onCheckedChange = onKvQuantized)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.auto_compress_title), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(R.string.auto_compress_sub),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(checked = settings.autoCompress, onCheckedChange = onAutoCompress)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.loop_guard_title), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(R.string.loop_guard_sub),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(checked = settings.loopGuard, onCheckedChange = onLoopGuard)
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    val gpuBlocked = remember { runCatching { pl.tatamuminka.zorza.engine.LlamaEngine.isGpuBlocked() }.getOrDefault(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.gpu_offload_title), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(if (gpuBlocked) R.string.gpu_offload_blocked else R.string.gpu_offload_sub),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = settings.gpuOffload && !gpuBlocked,
            enabled = !gpuBlocked,
            onCheckedChange = onGpuOffload,
        )
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    BackendDiagnostics()
}

@Composable
private fun SeedRow(seed: Int, onSeed: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var text by remember(seed) { mutableStateOf(if (seed < 0) "" else seed.toString()) }
    LaunchedEffect(text) {
        delay(400)
        val parsed = text.trim().toIntOrNull()
        val value = if (text.isBlank()) -1 else (parsed ?: return@LaunchedEffect)
        if (value != seed) onSeed(value)
    }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = stringResource(R.string.seed_label),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
            )
            Text(
                text = if (text.isBlank()) stringResource(R.string.seed_random) else text,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = text,
            onValueChange = { raw -> text = raw.filter { it.isDigit() }.take(10) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.seed_random)) },
            singleLine = true,
        )
    }
}

@Composable
private fun BackendDiagnostics() {
    val scheme = MaterialTheme.colorScheme
    val info = remember { runCatching { pl.tatamuminka.zorza.engine.LlamaEngine.systemInfo() }.getOrDefault("") }
    val gpu = remember { runCatching { pl.tatamuminka.zorza.engine.LlamaEngine.supportsGpuOffload() }.getOrDefault(false) }
    val gpuNames = remember { runCatching { pl.tatamuminka.zorza.engine.LlamaEngine.gpuDeviceNames() }.getOrDefault("") }
    val gpuBlocked = remember { runCatching { pl.tatamuminka.zorza.engine.LlamaEngine.isGpuBlocked() }.getOrDefault(false) }
    Text(
        text = stringResource(R.string.diagnostics_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        text = stringResource(
            when {
                !gpu -> R.string.diagnostics_gpu_unsupported
                gpuBlocked -> R.string.diagnostics_gpu_blocked
                else -> R.string.diagnostics_gpu_supported
            },
        ),
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
    )
    if (gpuNames.isNotBlank()) {
        Text(
            text = gpuNames,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
        )
    }
    if (info.isNotBlank()) {
        Text(
            text = info,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: (Float) -> String,
    onChange: (Float) -> Unit,
) {
    var local by remember(value) { mutableStateOf(value) }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = display(local),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = local.coerceIn(range.start, range.endInclusive),
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = range,
        )
    }
}

@Composable
private fun AboutContent(onShareLogs: () -> Unit) {
    val context = LocalContext.current
    val version = remember { appVersion(context) }
    val scheme = MaterialTheme.colorScheme
    Text(
        text = stringResource(R.string.about_local),
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.version_label),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurface,
        )
        Text(
            text = stringResource(R.string.version_format, version.first, version.second),
            modifier = Modifier.padding(start = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
    }
    OutlinedButton(onClick = onShareLogs, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.share_logs))
    }
    var licensesText by remember { mutableStateOf<String?>(null) }
    var showLicenses by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = {
            licensesText = runCatching {
                val notices = context.assets.open("THIRD_PARTY_NOTICES.txt")
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                val gpl = context.assets.open("GPL-3.0.txt")
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                notices + "\n\n" + gpl
            }.getOrDefault("")
            showLicenses = true
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.licenses_button))
    }
    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text(stringResource(R.string.licenses_title)) },
            text = {
                Text(
                    text = licensesText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.verticalScroll(rememberScrollState()).heightIn(max = 420.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) { Text(stringResource(R.string.ok)) }
            },
        )
    }
}

@Suppress("DEPRECATION")
private fun appVersion(context: Context): Pair<String, Long> = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
    (info.versionName ?: "?") to code
}.getOrDefault("?" to 0L)

private fun queryDisplayName(context: Context, uri: Uri): String? {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0) return cursor.getString(index)
        }
    }
    return null
}


@Composable
private fun ChatSettingsContent(
    settings: AppSettings,
    onDefaultSystemPrompt: (String) -> Unit,
    onActiveRoleId: (String) -> Unit,
    onAddRole: (ChatRole) -> Unit,
    onDeleteRole: (String) -> Unit,
    onUpdateRole: (ChatRole) -> Unit,
    onBuiltinRolePrompt: (String, String) -> Unit,
    onResetRolePrompt: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var local by remember(settings.defaultSystemPrompt) { mutableStateOf(settings.defaultSystemPrompt) }
    LaunchedEffect(local) {
        delay(500)
        if (local != settings.defaultSystemPrompt) onDefaultSystemPrompt(local)
    }
    Text(
        text = stringResource(R.string.default_system_prompt),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    OutlinedTextField(
        value = local,
        onValueChange = { local = it },
        modifier = Modifier.fillMaxWidth(),
        minLines = 3,
        maxLines = 6,
    )
    Text(
        text = stringResource(R.string.default_system_prompt_hint),
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
    )
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
    Text(
        text = stringResource(R.string.roles_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        text = stringResource(R.string.roles_sub),
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
    )
    var showAddRole by remember { mutableStateOf(false) }
    var editRole by remember { mutableStateOf<ChatRole?>(null) }
    RoleCatalog.resolved(settings).forEach { role ->
        val active = role.id == settings.activeRoleId
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { onActiveRoleId(role.id) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = roleDisplayName(role),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (active) scheme.primary else scheme.onSurface,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
                Text(
                    text = role.prompt.replace(Regex("\\s+"), " ").take(120),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { editRole = role }) {
                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.role_edit), tint = scheme.onSurfaceVariant)
            }
            if (active) {
                Icon(Icons.Default.Check, contentDescription = stringResource(R.string.role_active), tint = scheme.primary)
            }
            if (!role.builtin) {
                IconButton(onClick = { onDeleteRole(role.id) }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.role_delete), tint = scheme.onSurfaceVariant)
                }
            }
        }
    }
    OutlinedButton(onClick = { showAddRole = true }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.role_add))
    }
    if (showAddRole) {
        RoleEditDialog(
            role = ChatRole(id = "", name = "", prompt = "", builtin = false),
            defaultPrompt = null,
            nameEditable = true,
            onDismiss = { showAddRole = false },
            onConfirm = { name, prompt ->
                onAddRole(
                    ChatRole(
                        id = UUID.randomUUID().toString(),
                        name = name.trim().take(RoleCatalog.MAX_NAME_CHARS),
                        prompt = prompt.trim().take(RoleCatalog.MAX_PROMPT_CHARS),
                        builtin = false,
                    ),
                )
                showAddRole = false
            },
            onReset = null,
        )
    }
    editRole?.let { role ->
        RoleEditDialog(
            role = role,
            defaultPrompt = if (role.builtin) RoleCatalog.builtinDefaultPrompt(role.id) else null,
            nameEditable = !role.builtin,
            onDismiss = { editRole = null },
            onConfirm = { name, prompt ->
                if (role.builtin) {
                    onBuiltinRolePrompt(role.id, prompt.trim())
                } else {
                    onUpdateRole(
                        role.copy(
                            name = name.trim().take(RoleCatalog.MAX_NAME_CHARS),
                            prompt = prompt.trim().take(RoleCatalog.MAX_PROMPT_CHARS),
                        ),
                    )
                }
                editRole = null
            },
            onReset = if (role.builtin) {
                {
                    onResetRolePrompt(role.id)
                    editRole = null
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun RoleEditDialog(
    role: ChatRole,
    defaultPrompt: String?,
    nameEditable: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
    onReset: (() -> Unit)?,
) {
    var name by remember(role.id) { mutableStateOf(role.name) }
    var prompt by remember(role.id) { mutableStateOf(role.prompt) }
    val isNew = role.id.isBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isNew) R.string.role_add else R.string.role_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (nameEditable) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= RoleCatalog.MAX_NAME_CHARS) name = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.role_name_label)) },
                    )
                }
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { if (it.length <= RoleCatalog.MAX_PROMPT_CHARS) prompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 6,
                    maxLines = 12,
                    label = { Text(stringResource(R.string.role_prompt_label)) },
                )
                if (onReset != null && defaultPrompt != null && role.prompt != defaultPrompt) {
                    TextButton(onClick = onReset) {
                        Text(stringResource(R.string.role_reset_default))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = prompt.isNotBlank() && (!nameEditable || name.isNotBlank()),
                onClick = { onConfirm(name, prompt) },
            ) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WebSearchContent(
    settings: AppSettings,
    onWebSearchEnabled: (Boolean) -> Unit,
    onWebSearchDefaultOn: (Boolean) -> Unit,
    onWebSearchProvider: (String) -> Unit,
    onSearxngUrl: (String) -> Unit,
    onWebSearchMaxResults: (Int) -> Unit,
    onWebFetchPages: (Boolean) -> Unit,
    onTavilyApiKey: (String) -> Unit,
    onBraveApiKey: (String) -> Unit,
    onExaApiKey: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val provider = SearchProvider.fromKey(settings.webSearchProvider)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.web_search_enabled),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
            )
            Text(
                text = stringResource(R.string.web_search_enabled_sub),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(checked = settings.webSearchEnabled, onCheckedChange = onWebSearchEnabled)
    }
    if (settings.webSearchEnabled) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.web_default_on),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.web_default_on_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Switch(checked = settings.webSearchDefaultOn, onCheckedChange = onWebSearchDefaultOn)
        }
        Text(
            text = stringResource(R.string.web_provider),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SearchProvider.entries.forEach { entry ->
                val selected = settings.webSearchProvider == entry.key
                AssistChip(
                    onClick = { onWebSearchProvider(entry.key) },
                    label = { Text(stringResource(providerLabel(entry))) },
                    leadingIcon = if (selected) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else {
                        null
                    },
                )
            }
        }
        var urlLocal by remember(settings.searxngUrl) { mutableStateOf(settings.searxngUrl) }
        var keyLocal by remember(provider, settings.tavilyApiKey, settings.braveApiKey, settings.exaApiKey) {
            mutableStateOf(
                when (provider) {
                    SearchProvider.TAVILY -> settings.tavilyApiKey
                    SearchProvider.BRAVE -> settings.braveApiKey
                    SearchProvider.EXA -> settings.exaApiKey
                    else -> ""
                },
            )
        }
        LaunchedEffect(urlLocal) {
            delay(600)
            if (urlLocal != settings.searxngUrl) onSearxngUrl(urlLocal)
        }
        LaunchedEffect(provider, keyLocal) {
            delay(600)
            if (!provider.needsApiKey) return@LaunchedEffect
            val current = when (provider) {
                SearchProvider.TAVILY -> settings.tavilyApiKey
                SearchProvider.BRAVE -> settings.braveApiKey
                SearchProvider.EXA -> settings.exaApiKey
                else -> ""
            }
            if (keyLocal != current) {
                when (provider) {
                    SearchProvider.TAVILY -> onTavilyApiKey(keyLocal)
                    SearchProvider.BRAVE -> onBraveApiKey(keyLocal)
                    SearchProvider.EXA -> onExaApiKey(keyLocal)
                    else -> Unit
                }
            }
        }
        when (provider) {
            SearchProvider.SEARXNG -> {
                OutlinedTextField(
                    value = urlLocal,
                    onValueChange = { urlLocal = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.searxng_url)) },
                )
                Text(
                    text = stringResource(R.string.searxng_url_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            SearchProvider.TAVILY, SearchProvider.BRAVE, SearchProvider.EXA -> {
                OutlinedTextField(
                    value = keyLocal,
                    onValueChange = { keyLocal = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.web_api_key)) },
                    visualTransformation = PasswordVisualTransformation(),
                )
                Text(
                    text = stringResource(R.string.web_api_key_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            else -> Unit
        }
        var testing by remember { mutableStateOf(false) }
        var testResult by remember { mutableStateOf<String?>(null) }
        var testOk by remember { mutableStateOf<Boolean?>(null) }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                enabled = !testing,
                onClick = {
                    if (provider == SearchProvider.SEARXNG) onSearxngUrl(urlLocal)
                    if (provider.needsApiKey) {
                        when (provider) {
                            SearchProvider.TAVILY -> onTavilyApiKey(keyLocal)
                            SearchProvider.BRAVE -> onBraveApiKey(keyLocal)
                            SearchProvider.EXA -> onExaApiKey(keyLocal)
                            else -> Unit
                        }
                    }
                    testing = true
                    testResult = null
                    testOk = null
                    scope.launch {
                        val outcome = withContext(Dispatchers.IO) {
                            runCatching {
                                val client = WebSearchClient()
                                val found = client.search(
                                    query = "OpenAI",
                                    provider = provider,
                                    searxngUrl = urlLocal,
                                    maxResults = 1,
                                    tavilyKey = if (provider == SearchProvider.TAVILY) keyLocal else "",
                                    braveKey = if (provider == SearchProvider.BRAVE) keyLocal else "",
                                    exaKey = if (provider == SearchProvider.EXA) keyLocal else "",
                                )
                                found.size
                            }
                        }
                        testing = false
                        testOk = outcome.isSuccess
                        testResult = outcome.fold(
                            onSuccess = { count ->
                                if (count > 0) context.getString(R.string.web_test_ok, count)
                                else context.getString(R.string.web_test_empty)
                            },
                            onFailure = { error ->
                                context.getString(R.string.web_test_fail, (error.message ?: "?").take(160))
                            },
                        )
                    }
                },
            ) {
                Text(stringResource(if (testing) R.string.web_testing else R.string.web_test_button))
            }
            testResult?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = when (testOk) {
                        true -> scheme.primary
                        false -> scheme.error
                        null -> scheme.onSurfaceVariant
                    },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.web_fetch_pages),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.web_fetch_pages_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Switch(checked = settings.webFetchPages, onCheckedChange = onWebFetchPages)
        }
        var localMax by remember(settings.webSearchMaxResults) {
            mutableStateOf(settings.webSearchMaxResults.toFloat())
        }
        Text(
            text = stringResource(R.string.web_max_results, localMax.roundToInt()),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Slider(
            value = localMax.coerceIn(1f, 8f),
            onValueChange = { localMax = it },
            onValueChangeFinished = { onWebSearchMaxResults(localMax.roundToInt()) },
            valueRange = 1f..8f,
            steps = 6,
        )
        Text(
            text = stringResource(R.string.web_search_note),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

private fun providerLabel(provider: SearchProvider): Int = when (provider) {
    SearchProvider.DUCKDUCKGO -> R.string.provider_duckduckgo
    SearchProvider.SEARXNG -> R.string.provider_searxng
    SearchProvider.TAVILY -> R.string.provider_tavily
    SearchProvider.BRAVE -> R.string.provider_brave
    SearchProvider.EXA -> R.string.provider_exa
}

@Composable
private fun MemoryContent(
    settings: AppSettings,
    onMemoryEnabled: (Boolean) -> Unit,
    onMemoryAuto: (Boolean) -> Unit,
    onMemoriesChange: (List<MemoryEntry>) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.memory_enabled),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
            )
            Text(
                text = stringResource(R.string.memory_enabled_sub),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(checked = settings.memoryEnabled, onCheckedChange = onMemoryEnabled)
    }
    if (settings.memoryEnabled) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.memory_auto),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.memory_auto_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Switch(checked = settings.memoryAuto, onCheckedChange = onMemoryAuto)
        }
        Text(
            text = stringResource(R.string.memory_note),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        var showAdd by remember { mutableStateOf(false) }
        var editTarget by remember { mutableStateOf<MemoryEntry?>(null) }
        var showClear by remember { mutableStateOf(false) }
        val dateFormat = remember { java.text.SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
        if (settings.memories.isEmpty()) {
            Text(
                text = stringResource(R.string.memory_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        settings.memories.forEach { entry ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = entry.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface,
                    )
                    val stamp = entry.updatedAt.takeIf { it > 0 } ?: entry.createdAt
                    if (stamp > 0) {
                        Text(
                            text = dateFormat.format(java.util.Date(stamp)),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = { editTarget = entry }) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.memory_edit), tint = scheme.onSurfaceVariant)
                }
                IconButton(onClick = { onMemoriesChange(settings.memories.filterNot { it.id == entry.id }) }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.memory_delete), tint = scheme.onSurfaceVariant)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showAdd = true }) {
                Text(stringResource(R.string.memory_add))
            }
            if (settings.memories.isNotEmpty()) {
                TextButton(onClick = { showClear = true }) {
                    Text(stringResource(R.string.memory_clear_all), color = scheme.error)
                }
            }
        }
        val target = editTarget
        if (showAdd || target != null) {
            MemoryEditDialog(
                initial = target?.text.orEmpty(),
                onDismiss = {
                    showAdd = false
                    editTarget = null
                },
                onConfirm = { text ->
                    val trimmed = text.trim().take(MemoryStore.MAX_TEXT_CHARS)
                    val now = System.currentTimeMillis()
                    if (target != null) {
                        onMemoriesChange(
                            settings.memories.map {
                                if (it.id == target.id) it.copy(text = trimmed, updatedAt = now) else it
                            },
                        )
                    } else {
                        onMemoriesChange(
                            settings.memories + MemoryEntry(UUID.randomUUID().toString(), trimmed, now, now),
                        )
                    }
                },
            )
        }
        if (showClear) {
            AlertDialog(
                onDismissRequest = { showClear = false },
                title = { Text(stringResource(R.string.memory_clear_all)) },
                text = { Text(stringResource(R.string.memory_clear_confirm)) },
                confirmButton = {
                    TextButton(onClick = {
                        showClear = false
                        onMemoriesChange(emptyList())
                    }) { Text(stringResource(R.string.ok)) }
                },
                dismissButton = {
                    TextButton(onClick = { showClear = false }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
    }
}

@Composable
private fun MemoryEditDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.isBlank()) R.string.memory_add else R.string.memory_edit)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= MemoryStore.MAX_TEXT_CHARS) text = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 6,
                label = { Text(stringResource(R.string.memory_text_label)) },
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text); onDismiss() }) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

private const val MAX_IMPORT_BYTES = 20 * 1024 * 1024

@Composable
private fun DataContent(onImportJson: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val chunk = ByteArray(64 * 1024)
                            var total = 0
                            while (true) {
                                val read = input.read(chunk)
                                if (read < 0) break
                                total += read
                                if (total > MAX_IMPORT_BYTES) error("File too large")
                                out.write(chunk, 0, read)
                            }
                            out.toString("UTF-8")
                        }
                    }.getOrNull()
                }
                if (!text.isNullOrBlank()) {
                    onImportJson(text)
                } else {
                    Toast.makeText(context, R.string.import_json_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    Text(
        text = stringResource(R.string.import_json_note),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedButton(
        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.import_json))
    }
}
