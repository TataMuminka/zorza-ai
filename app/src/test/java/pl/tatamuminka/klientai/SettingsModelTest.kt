package pl.tatamuminka.klientai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.tatamuminka.klientai.settings.AnimationVariant
import pl.tatamuminka.klientai.settings.AppSettings
import pl.tatamuminka.klientai.ui.anim.VariantSpecs
import pl.tatamuminka.klientai.ui.theme.DefaultPaletteKey
import pl.tatamuminka.klientai.ui.theme.Palettes
import pl.tatamuminka.klientai.ui.theme.paletteByKey

class SettingsModelTest {

    @Test
    fun palettesHaveUniqueKeys() {
        val keys = Palettes.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun palettesCoverAllThemesFromDesign() {
        assertEquals(
            listOf("carbonfox", "rosepine", "lucent-orng", "ayu", "material"),
            Palettes.map { it.key },
        )
        assertEquals(DefaultPaletteKey, Palettes.last().key)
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
        assertEquals("material", defaults.palette)
        assertEquals(false, defaults.reduceMotion)
    }
}
