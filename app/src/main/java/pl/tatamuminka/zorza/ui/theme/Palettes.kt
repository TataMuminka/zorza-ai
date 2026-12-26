package pl.tatamuminka.zorza.ui.theme

import androidx.compose.ui.graphics.Color

/** A single appearance tone set, ported from the "Czas na Post" themes. */
data class PaletteTone(
    val neutral: Color,
    val ink: Color,
    val primary: Color,
    val accent: Color,
    val info: Color,
)

data class Palette(
    val key: String,
    val name: String,
    val light: PaletteTone,
    val dark: PaletteTone,
)

val Palettes: List<Palette> = listOf(
    // The palette from the original "living screen" prototype: Material 3
    // baseline purple with a warm pink tertiary (the "aurora" look).
    Palette(
        key = "zorza",
        name = "Zorza",
        light = PaletteTone(
            neutral = Color(0xFFFEF7FF),
            ink = Color(0xFF1D1B20),
            primary = Color(0xFF6750A4),
            accent = Color(0xFF625B71),
            info = Color(0xFF7D5260),
        ),
        dark = PaletteTone(
            neutral = Color(0xFF141218),
            ink = Color(0xFFE6E0E9),
            primary = Color(0xFFD0BCFF),
            accent = Color(0xFFCCC2DC),
            info = Color(0xFFEFB8C8),
        ),
    ),
    Palette(
        key = "carbonfox",
        name = "Carbonfox",
        light = PaletteTone(
            neutral = Color(0xFFF4F4F4),
            ink = Color(0xFF161616),
            primary = Color(0xFF0072C3),
            accent = Color(0xFFDA1E28),
            info = Color(0xFF0043CE),
        ),
        dark = PaletteTone(
            neutral = Color(0xFF393939),
            ink = Color(0xFFF2F4F8),
            primary = Color(0xFF33B1FF),
            accent = Color(0xFFFF8389),
            info = Color(0xFF78A9FF),
        ),
    ),
    Palette(
        key = "rosepine",
        name = "Rose Pine",
        light = PaletteTone(
            neutral = Color(0xFFFAF4ED),
            ink = Color(0xFF575279),
            primary = Color(0xFF31748F),
            accent = Color(0xFFD7827E),
            info = Color(0xFF56949F),
        ),
        dark = PaletteTone(
            neutral = Color(0xFF191724),
            ink = Color(0xFFE0DEF4),
            primary = Color(0xFF9CCFD8),
            accent = Color(0xFFEBBCBA),
            info = Color(0xFF9CCFD8),
        ),
    ),
    Palette(
        key = "lucent-orng",
        name = "Lucent Orng",
        light = PaletteTone(
            neutral = Color(0xFFFFF5F0),
            ink = Color(0xFF1A1A1A),
            primary = Color(0xFFEC5B2B),
            accent = Color(0xFFC94D24),
            info = Color(0xFF318795),
        ),
        dark = PaletteTone(
            neutral = Color(0xFF2A1A15),
            ink = Color(0xFFEEEEEE),
            primary = Color(0xFFEC5B2B),
            accent = Color(0xFFFFF7F1),
            info = Color(0xFF56B6C2),
        ),
    ),
    Palette(
        key = "ayu",
        name = "Ayu",
        light = PaletteTone(
            neutral = Color(0xFFFDFAF4),
            ink = Color(0xFF4F5964),
            primary = Color(0xFF4AA8C8),
            accent = Color(0xFFEF7D71),
            info = Color(0xFF2F9BCE),
        ),
        dark = PaletteTone(
            neutral = Color(0xFF0F1419),
            ink = Color(0xFFD6DAE0),
            primary = Color(0xFF3FB7E3),
            accent = Color(0xFFF2856F),
            info = Color(0xFF66C6F1),
        ),
    ),
    Palette(
        key = "material",
        name = "Material",
        light = PaletteTone(
            neutral = Color(0xFFFAFAFA),
            ink = Color(0xFF263238),
            primary = Color(0xFF6182B8),
            accent = Color(0xFF39ADB5),
            info = Color(0xFFF4511E),
        ),
        dark = PaletteTone(
            neutral = Color(0xFF263238),
            ink = Color(0xFFEEFFFF),
            primary = Color(0xFF82AAFF),
            accent = Color(0xFF89DDFF),
            info = Color(0xFFFFCB6B),
        ),
    ),
)

val DefaultPaletteKey: String = "zorza"

fun paletteByKey(key: String): Palette = Palettes.firstOrNull { it.key == key } ?: Palettes.first()
