package pl.tatamuminka.zorza.settings

enum class ThemeModePref { SYSTEM, LIGHT, DARK }

enum class AnimationVariant(val key: String) {
    SUBTLE("subtle"),
    FULL("full"),
    VIVID("vivid");

    companion object {
        fun fromKey(key: String?): AnimationVariant =
            entries.firstOrNull { it.key == key } ?: FULL
    }
}

data class AppSettings(
    val themeMode: ThemeModePref = ThemeModePref.DARK,
    val materialYou: Boolean = false,
    val palette: String = "zorza",
    val amoled: Boolean = false,
    val variant: AnimationVariant = AnimationVariant.FULL,
    val speed: Float = 1f,
    val intensity: Float = 1f,
    val softness: Float = 90f,
    val reduceMotion: Boolean = false,
    val modelPath: String? = null,
    val contextSize: Int = 2048,
    val maxTokens: Int = 1024,
    val defaultSystemPrompt: String = "",
    val showWelcome: Boolean = true,
)
