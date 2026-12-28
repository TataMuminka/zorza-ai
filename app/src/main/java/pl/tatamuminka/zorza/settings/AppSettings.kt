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
    val mmprojPath: String? = null,
    val contextSize: Int = 2048,
    val maxTokens: Int = 1024,
    val defaultSystemPrompt: String = RoleCatalog.DEFAULT_PROMPT,
    val showWelcome: Boolean = true,
    val temperature: Float = 0.8f,
    val topP: Float = 0.95f,
    val topK: Int = 40,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    val seed: Int = -1,
    val gpuOffload: Boolean = false,
    val threads: Int = 0,
    val quantizedKv: Boolean = true,
    val autoCompress: Boolean = true,
    val webSearchEnabled: Boolean = true,
    /** When true every message searches the web first (persisted; toggled by the Web chip in chat). */
    val webSearchDefaultOn: Boolean = true,
    val webSearchProvider: String = "duckduckgo",
    val searxngUrl: String = "",
    val webSearchMaxResults: Int = 4,
    val webFetchPages: Boolean = true,
    /** Decrypted in memory only; persisted encrypted via [SecretsStore]. */
    val tavilyApiKey: String = "",
    val braveApiKey: String = "",
    val exaApiKey: String = "",
    /** Stops generations that fall into a repetition loop. */
    val loopGuard: Boolean = true,
    /** Active chat role id (system prompt preset); applied when a chat has no prompt of its own. */
    val activeRoleId: String = RoleCatalog.DEFAULT_ID,
    val customRoles: List<ChatRole> = emptyList(),
    /** User edits of built-in role prompts (roleId -> prompt). */
    val roleOverrides: Map<String, String> = emptyMap(),
    val memoryEnabled: Boolean = true,
    val memoryAuto: Boolean = true,
    val memories: List<MemoryEntry> = emptyList(),
)
