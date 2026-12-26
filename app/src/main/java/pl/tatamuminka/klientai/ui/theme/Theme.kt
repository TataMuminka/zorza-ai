package pl.tatamuminka.klientai.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import pl.tatamuminka.klientai.settings.AppSettings
import pl.tatamuminka.klientai.settings.ThemeModePref

@Composable
fun KlientAiTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        ThemeModePref.SYSTEM -> isSystemInDarkTheme()
        ThemeModePref.LIGHT -> false
        ThemeModePref.DARK -> true
    }
    val context = LocalContext.current
    val scheme = remember(settings.materialYou, settings.palette, dark, settings.amoled) {
        val dynamic = settings.materialYou && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        if (dynamic) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            schemeFromPalette(paletteByKey(settings.palette), dark, settings.amoled)
        }
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

fun schemeFromPalette(palette: Palette, dark: Boolean, amoled: Boolean): ColorScheme {
    val tone = if (dark) palette.dark else palette.light
    val background = if (dark && amoled) Color.Black else tone.neutral
    val onBackground = tone.ink
    val base = if (dark) darkColorScheme() else lightColorScheme()

    fun mix(fraction: Float): Color = lerp(background, onBackground, fraction.coerceIn(0f, 1f))

    val primary = tone.primary
    val secondary = tone.accent
    val tertiary = tone.info
    val containerStrength = if (dark) 0.28f else 0.16f
    val onContainerShift = if (dark) 0.55f else 0.55f

    fun containerOn(color: Color): Color =
        if (dark) lerp(color, Color.White, onContainerShift) else lerp(color, Color.Black, onContainerShift)

    return base.copy(
        primary = primary,
        onPrimary = contentColorFor(primary),
        primaryContainer = lerp(background, primary, containerStrength),
        onPrimaryContainer = containerOn(primary),
        secondary = secondary,
        onSecondary = contentColorFor(secondary),
        secondaryContainer = lerp(background, secondary, containerStrength),
        onSecondaryContainer = containerOn(secondary),
        tertiary = tertiary,
        onTertiary = contentColorFor(tertiary),
        tertiaryContainer = lerp(background, tertiary, containerStrength),
        onTertiaryContainer = containerOn(tertiary),
        background = background,
        onBackground = onBackground,
        surface = background,
        onSurface = onBackground,
        surfaceVariant = mix(if (dark) 0.14f else 0.09f),
        onSurfaceVariant = mix(0.72f),
        surfaceTint = primary,
        surfaceContainerLowest = if (dark && amoled) Color.Black else mix(if (dark) 0.03f else 0.02f),
        surfaceContainerLow = mix(if (dark) 0.06f else 0.04f),
        surfaceContainer = mix(if (dark) 0.09f else 0.06f),
        surfaceContainerHigh = mix(if (dark) 0.12f else 0.08f),
        surfaceContainerHighest = mix(if (dark) 0.16f else 0.11f),
        outline = mix(0.45f),
        outlineVariant = mix(0.20f),
        inverseSurface = onBackground,
        inverseOnSurface = background,
        inversePrimary = lerp(primary, background, 0.35f),
        scrim = Color.Black,
    )
}

private fun contentColorFor(color: Color): Color =
    if (color.luminance() > 0.5f) Color(0xFF141218) else Color.White
