package pl.tatamuminka.zorza

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.tatamuminka.zorza.settings.AnimationVariant
import pl.tatamuminka.zorza.settings.AppSettings
import pl.tatamuminka.zorza.settings.ThemeModePref
import pl.tatamuminka.zorza.ui.anim.VariantSpecs
import pl.tatamuminka.zorza.ui.theme.DefaultPaletteKey
import pl.tatamuminka.zorza.ui.theme.Palettes
import pl.tatamuminka.zorza.ui.theme.paletteByKey

class SettingsModelTest {

    @Test
    fun palettesHaveUniqueKeys() {
        val keys = Palettes.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun palettesCoverAllThemesFromDesign() {
        assertEquals(
            listOf("zorza", "carbonfox", "rosepine", "lucent-orng", "ayu", "material"),
            Palettes.map { it.key },
        )
        assertEquals(DefaultPaletteKey, Palettes.first().key)
    }

    @Test
    fun unknownPaletteFallsBackToDefault() {
        assertEquals(DefaultPaletteKey, paletteByKey("does-not-exist").key)
    }

    @Test
    fun everyVariantHasSpec() {
        AnimationVariant.entries.forEach { variant ->
            assertTrue("Missing spec for $variant", VariantSpecs.containsKey(variant))
        }
    }

    @Test
    fun variantFromKeyFallsBackToFull() {
        assertEquals(AnimationVariant.FULL, AnimationVariant.fromKey("nope"))
        assertEquals(AnimationVariant.FULL, AnimationVariant.fromKey(null))
        assertEquals(AnimationVariant.SUBTLE, AnimationVariant.fromKey("subtle"))
        assertEquals(AnimationVariant.VIVID, AnimationVariant.fromKey("vivid"))
    }

    @Test
    fun defaultsMatchPrototype() {
        val defaults = AppSettings()
        assertEquals(1f, defaults.speed, 0f)
        assertEquals(1f, defaults.intensity, 0f)
        assertEquals(90f, defaults.softness, 0f)
        assertEquals(AnimationVariant.FULL, defaults.variant)
        assertEquals("zorza", defaults.palette)
        assertEquals(false, defaults.reduceMotion)
        assertEquals(2048, defaults.contextSize)
        assertEquals(1024, defaults.maxTokens)
        assertEquals(ThemeModePref.DARK, defaults.themeMode)
        assertEquals(true, defaults.showWelcome)
    }
}
