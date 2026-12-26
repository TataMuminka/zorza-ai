package pl.tatamuminka.klientai.ui.settings

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pl.tatamuminka.klientai.R
import pl.tatamuminka.klientai.settings.AnimationVariant
import pl.tatamuminka.klientai.settings.AppSettings
import pl.tatamuminka.klientai.settings.ThemeModePref
import pl.tatamuminka.klientai.ui.theme.Palette
import pl.tatamuminka.klientai.ui.theme.Palettes
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onThemeMode: (ThemeModePref) -> Unit,
    onMaterialYou: (Boolean) -> Unit,
    onPalette: (String) -> Unit,
    onAmoled: (Boolean) -> Unit,
    onVariant: (AnimationVariant) -> Unit,
    onSpeed: (Float) -> Unit,
    onIntensity: (Float) -> Unit,
    onSoftness: (Float) -> Unit,
    onReduceMotion: (Boolean) -> Unit,
) {
    BackHandler(onBack = onBack)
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
            SectionTitle(stringResource(R.string.section_appearance))
            AppearanceCard(
                settings = settings,
                onThemeMode = onThemeMode,
                onMaterialYou = onMaterialYou,
                onPalette = onPalette,
                onAmoled = onAmoled,
            )

            SectionTitle(stringResource(R.string.section_animations))
            AnimationCard(
                settings = settings,
                onVariant = onVariant,
                onSpeed = onSpeed,
                onIntensity = onIntensity,
                onSoftness = onSoftness,
                onReduceMotion = onReduceMotion,
            )

            SectionTitle(stringResource(R.string.section_language))
            SettingsCard {
                Text(
                    text = stringResource(R.string.language_auto),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            SectionTitle(stringResource(R.string.section_about))
            SettingsCard {
                Text(
                    text = stringResource(R.string.about_local),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 10.dp),
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surfaceContainer.copy(alpha = 0.72f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.6f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceCard(
    settings: AppSettings,
    onThemeMode: (ThemeModePref) -> Unit,
    onMaterialYou: (Boolean) -> Unit,
    onPalette: (String) -> Unit,
    onAmoled: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val darkTheme = scheme.background.luminance() < 0.5f
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val materialYouActive = settings.materialYou && dynamicSupported

    SettingsCard {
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
private fun AnimationCard(
    settings: AppSettings,
    onVariant: (AnimationVariant) -> Unit,
    onSpeed: (Float) -> Unit,
    onIntensity: (Float) -> Unit,
    onSoftness: (Float) -> Unit,
    onReduceMotion: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    SettingsCard {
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
