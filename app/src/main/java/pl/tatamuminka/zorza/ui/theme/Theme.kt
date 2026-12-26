package pl.tatamuminka.zorza.ui.theme

import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import pl.tatamuminka.zorza.settings.AppSettings
import pl.tatamuminka.zorza.settings.ThemeModePref

@Composable
fun ZorzaTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        ThemeModePref.SYSTEM -> isSystemInDarkTheme()
        ThemeModePref.LIGHT -> false
        ThemeModePref.DARK -> true
    }
    val context = LocalContext.current
    // Wallpaper colours may change while the app is in the background.
    val lifecycleOwner = LocalLifecycleOwner.current
    var wallpaperTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) wallpaperTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val scheme = remember(settings.materialYou, settings.palette, dark, settings.amoled, wallpaperTick) {
        val dynamic = settings.materialYou && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        if (dynamic) {
            // Prefer colours read directly from the wallpaper so Material You also
            // works on ROMs whose system_accent* resources stay static.
            schemeFromWallpaper(context, dark, settings.amoled)
                ?: if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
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
    return schemeFromTone(tone, dark, amoled)
}

/**
 * Material You: builds the colour scheme from colours of the current wallpaper
 * (WallpaperManager), so it follows the wallpaper even when the ROM keeps the
 * system dynamic colour resources static.
 */
@RequiresApi(Build.VERSION_CODES.S)
fun schemeFromWallpaper(context: Context, dark: Boolean, amoled: Boolean): ColorScheme? {
    val manager = WallpaperManager.getInstance(context)
    val colors = runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
        ?: runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_LOCK) }.getOrNull()
        ?: return null
    val seedPrimary = colors.primaryColor?.toArgb()?.let { Color(it) } ?: Color(0xFF6750A4)
    val seedSecondary = colors.secondaryColor?.toArgb()?.let { Color(it) } ?: seedPrimary
    val seedTertiary = colors.tertiaryColor?.toArgb()?.let { Color(it) } ?: seedPrimary

    val hue = hueOf(seedPrimary)
    val neutral = if (dark) Color.hsv(hue, 0.22f, 0.08f) else Color.hsv(hue, 0.10f, 0.98f)
    val ink = if (dark) Color.hsv(hue, 0.08f, 0.92f) else Color.hsv(hue, 0.15f, 0.13f)
    val primary = toneFromSeed(seedPrimary, dark)
    val secondary = toneFromSeed(seedSecondary, dark)
    val tertiary = toneFromSeed(seedTertiary, dark)
    return schemeFromTone(
        PaletteTone(neutral = neutral, ink = ink, primary = primary, accent = secondary, info = tertiary),
        dark,
        amoled,
    )
}

/** Keeps the wallpaper hue/saturation but maps the colour to a readable tone. */
private fun toneFromSeed(seed: Color, dark: Boolean): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
    val hue = hsv[0]
    val saturation = hsv[1].coerceIn(0.05f, 1f)
    return if (dark) {
        Color.hsv(hue, (saturation * 0.70f).coerceIn(0.10f, 0.60f), 0.93f)
    } else {
        Color.hsv(hue, (saturation * 0.90f).coerceIn(0.15f, 0.80f), 0.55f)
    }
}

private fun hueOf(color: Color): Float {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    return hsv[0]
}

private fun schemeFromTone(tone: PaletteTone, dark: Boolean, amoled: Boolean): ColorScheme {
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
