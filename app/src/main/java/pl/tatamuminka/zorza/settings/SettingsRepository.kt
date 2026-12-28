package pl.tatamuminka.zorza.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(context: Context) {

    private val store = context.applicationContext.dataStore

    val settings: Flow<AppSettings> = store.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            AppSettings(
                themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeModePref.valueOf(it) }.getOrNull() }
                    ?: ThemeModePref.DARK,
                materialYou = prefs[Keys.MATERIAL_YOU] ?: false,
                palette = prefs[Keys.PALETTE] ?: "zorza",
                amoled = prefs[Keys.AMOLED] ?: false,
                variant = AnimationVariant.fromKey(prefs[Keys.VARIANT]),
                speed = prefs[Keys.SPEED] ?: 1f,
                intensity = prefs[Keys.INTENSITY] ?: 1f,
                softness = prefs[Keys.SOFTNESS] ?: 90f,
                reduceMotion = prefs[Keys.REDUCE_MOTION] ?: false,
                modelPath = prefs[Keys.MODEL_PATH]?.takeIf { it.isNotBlank() },
                mmprojPath = prefs[Keys.MMPROJ_PATH]?.takeIf { it.isNotBlank() },
                contextSize = (prefs[Keys.CONTEXT_SIZE] ?: 2048).coerceIn(1024, 16384),
                maxTokens = (prefs[Keys.MAX_TOKENS] ?: 1024).coerceIn(128, 4096),
                defaultSystemPrompt = prefs[Keys.DEFAULT_SYSTEM_PROMPT] ?: RoleCatalog.DEFAULT_PROMPT,
                showWelcome = prefs[Keys.SHOW_WELCOME] ?: true,
                temperature = (prefs[Keys.TEMPERATURE] ?: 0.8f).coerceIn(0f, 2f),
                topP = (prefs[Keys.TOP_P] ?: 0.95f).coerceIn(0.1f, 1f),
                topK = (prefs[Keys.TOP_K] ?: 40).coerceIn(0, 100),
                minP = (prefs[Keys.MIN_P] ?: 0.05f).coerceIn(0f, 0.5f),
                repeatPenalty = (prefs[Keys.REPEAT_PENALTY] ?: 1.1f).coerceIn(1f, 1.5f),
                seed = prefs[Keys.SEED] ?: -1,
                gpuOffload = prefs[Keys.GPU_OFFLOAD] ?: false,
                threads = (prefs[Keys.THREADS] ?: 0).coerceIn(0, 8),
                quantizedKv = prefs[Keys.KV_QUANTIZED] ?: true,
                autoCompress = prefs[Keys.AUTO_COMPRESS] ?: true,
                webSearchEnabled = prefs[Keys.WEB_SEARCH_ENABLED] ?: true,
                webSearchDefaultOn = prefs[Keys.WEB_SEARCH_DEFAULT_ON] ?: true,
                webSearchProvider = prefs[Keys.WEB_SEARCH_PROVIDER] ?: "duckduckgo",
                searxngUrl = prefs[Keys.SEARXNG_URL] ?: "",
                webSearchMaxResults = (prefs[Keys.WEB_SEARCH_MAX_RESULTS] ?: 4).coerceIn(1, 8),
                webFetchPages = prefs[Keys.WEB_FETCH_PAGES] ?: true,
                tavilyApiKey = SecretsStore.decrypt(prefs[Keys.TAVILY_KEY_ENC]),
                braveApiKey = SecretsStore.decrypt(prefs[Keys.BRAVE_KEY_ENC]),
                exaApiKey = SecretsStore.decrypt(prefs[Keys.EXA_KEY_ENC]),
                loopGuard = prefs[Keys.LOOP_GUARD] ?: true,
                activeRoleId = prefs[Keys.ACTIVE_ROLE_ID] ?: RoleCatalog.DEFAULT_ID,
                customRoles = RoleCatalog.decodeCustom(prefs[Keys.CUSTOM_ROLES_JSON]),
                roleOverrides = RoleCatalog.decodeOverrides(prefs[Keys.ROLE_OVERRIDES_JSON]),
                memoryEnabled = prefs[Keys.MEMORY_ENABLED] ?: true,
                memoryAuto = prefs[Keys.MEMORY_AUTO] ?: true,
                memories = MemoryStore.decode(prefs[Keys.MEMORIES_JSON]),
            )
        }

    suspend fun setThemeMode(value: ThemeModePref) = store.edit { it[Keys.THEME_MODE] = value.name }
    suspend fun setMaterialYou(value: Boolean) = store.edit { it[Keys.MATERIAL_YOU] = value }
    suspend fun setPalette(value: String) = store.edit { it[Keys.PALETTE] = value }
    suspend fun setAmoled(value: Boolean) = store.edit { it[Keys.AMOLED] = value }
    suspend fun setVariant(value: AnimationVariant) = store.edit { it[Keys.VARIANT] = value.key }
    suspend fun setSpeed(value: Float) = store.edit { it[Keys.SPEED] = value }
    suspend fun setIntensity(value: Float) = store.edit { it[Keys.INTENSITY] = value }
    suspend fun setSoftness(value: Float) = store.edit { it[Keys.SOFTNESS] = value }
    suspend fun setReduceMotion(value: Boolean) = store.edit { it[Keys.REDUCE_MOTION] = value }

    suspend fun setModelPath(value: String?) = store.edit {
        if (value.isNullOrBlank()) it.remove(Keys.MODEL_PATH) else it[Keys.MODEL_PATH] = value
    }

    suspend fun setMmprojPath(value: String?) = store.edit {
        if (value.isNullOrBlank()) it.remove(Keys.MMPROJ_PATH) else it[Keys.MMPROJ_PATH] = value
    }

    suspend fun setContextSize(value: Int) = store.edit { it[Keys.CONTEXT_SIZE] = value.coerceIn(1024, 16384) }

    suspend fun setMaxTokens(value: Int) = store.edit { it[Keys.MAX_TOKENS] = value.coerceIn(128, 4096) }

    suspend fun setDefaultSystemPrompt(value: String) = store.edit { it[Keys.DEFAULT_SYSTEM_PROMPT] = value }

    suspend fun setShowWelcome(value: Boolean) = store.edit { it[Keys.SHOW_WELCOME] = value }

    suspend fun setTemperature(value: Float) = store.edit { it[Keys.TEMPERATURE] = value.coerceIn(0f, 2f) }
    suspend fun setTopP(value: Float) = store.edit { it[Keys.TOP_P] = value.coerceIn(0.1f, 1f) }
    suspend fun setTopK(value: Int) = store.edit { it[Keys.TOP_K] = value.coerceIn(0, 100) }
    suspend fun setMinP(value: Float) = store.edit { it[Keys.MIN_P] = value.coerceIn(0f, 0.5f) }
    suspend fun setRepeatPenalty(value: Float) = store.edit { it[Keys.REPEAT_PENALTY] = value.coerceIn(1f, 1.5f) }

    suspend fun setSeed(value: Int) = store.edit { it[Keys.SEED] = value }

    suspend fun setGpuOffload(value: Boolean) = store.edit { it[Keys.GPU_OFFLOAD] = value }

    suspend fun setThreads(value: Int) = store.edit { it[Keys.THREADS] = value.coerceIn(0, 8) }

    suspend fun setKvQuantized(value: Boolean) = store.edit { it[Keys.KV_QUANTIZED] = value }

    suspend fun setAutoCompress(value: Boolean) = store.edit { it[Keys.AUTO_COMPRESS] = value }

    suspend fun setWebSearchEnabled(value: Boolean) = store.edit { it[Keys.WEB_SEARCH_ENABLED] = value }

    suspend fun setWebSearchDefaultOn(value: Boolean) = store.edit { it[Keys.WEB_SEARCH_DEFAULT_ON] = value }

    suspend fun setWebSearchProvider(value: String) = store.edit { it[Keys.WEB_SEARCH_PROVIDER] = value }

    suspend fun setSearxngUrl(value: String) = store.edit { it[Keys.SEARXNG_URL] = value.trim() }

    suspend fun setWebSearchMaxResults(value: Int) = store.edit { it[Keys.WEB_SEARCH_MAX_RESULTS] = value.coerceIn(1, 8) }

    suspend fun setLoopGuard(value: Boolean) = store.edit { it[Keys.LOOP_GUARD] = value }

    suspend fun setActiveRoleId(value: String) = store.edit { it[Keys.ACTIVE_ROLE_ID] = value }

    suspend fun setMemoryEnabled(value: Boolean) = store.edit { it[Keys.MEMORY_ENABLED] = value }

    suspend fun setMemoryAuto(value: Boolean) = store.edit { it[Keys.MEMORY_AUTO] = value }

    suspend fun setMemories(entries: List<MemoryEntry>) = store.edit { prefs ->
        val encoded = MemoryStore.encode(entries)
        if (encoded == null) prefs.remove(Keys.MEMORIES_JSON) else prefs[Keys.MEMORIES_JSON] = encoded
    }

    suspend fun setRoleOverrides(overrides: Map<String, String>) = store.edit { prefs ->
        val encoded = RoleCatalog.encodeOverrides(overrides)
        if (encoded == null) prefs.remove(Keys.ROLE_OVERRIDES_JSON) else prefs[Keys.ROLE_OVERRIDES_JSON] = encoded
    }

    suspend fun setCustomRoles(roles: List<ChatRole>) = store.edit { prefs ->
        val encoded = RoleCatalog.encodeCustom(roles)
        if (encoded == null) prefs.remove(Keys.CUSTOM_ROLES_JSON) else prefs[Keys.CUSTOM_ROLES_JSON] = encoded
    }

    suspend fun setWebFetchPages(value: Boolean) = store.edit { it[Keys.WEB_FETCH_PAGES] = value }

    suspend fun setTavilyApiKey(value: String) = store.edit { prefs ->
        val trimmed = value.trim()
        if (trimmed.isEmpty()) prefs.remove(Keys.TAVILY_KEY_ENC)
        else SecretsStore.encrypt(trimmed)?.let { prefs[Keys.TAVILY_KEY_ENC] = it }
    }

    suspend fun setBraveApiKey(value: String) = store.edit { prefs ->
        val trimmed = value.trim()
        if (trimmed.isEmpty()) prefs.remove(Keys.BRAVE_KEY_ENC)
        else SecretsStore.encrypt(trimmed)?.let { prefs[Keys.BRAVE_KEY_ENC] = it }
    }

    suspend fun setExaApiKey(value: String) = store.edit { prefs ->
        val trimmed = value.trim()
        if (trimmed.isEmpty()) prefs.remove(Keys.EXA_KEY_ENC)
        else SecretsStore.encrypt(trimmed)?.let { prefs[Keys.EXA_KEY_ENC] = it }
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val MATERIAL_YOU = booleanPreferencesKey("material_you")
        val PALETTE = stringPreferencesKey("palette")
        val AMOLED = booleanPreferencesKey("amoled")
        val VARIANT = stringPreferencesKey("anim_variant")
        val SPEED = floatPreferencesKey("anim_speed")
        val INTENSITY = floatPreferencesKey("anim_intensity")
        val SOFTNESS = floatPreferencesKey("anim_softness")
        val REDUCE_MOTION = booleanPreferencesKey("anim_reduce")
        val MODEL_PATH = stringPreferencesKey("model_path")
        val MMPROJ_PATH = stringPreferencesKey("mmproj_path")
        val CONTEXT_SIZE = intPreferencesKey("context_size")
        val MAX_TOKENS = intPreferencesKey("max_tokens")
        val DEFAULT_SYSTEM_PROMPT = stringPreferencesKey("default_system_prompt")
        val SHOW_WELCOME = booleanPreferencesKey("show_welcome")
        val TEMPERATURE = floatPreferencesKey("temperature")
        val TOP_P = floatPreferencesKey("top_p")
        val TOP_K = intPreferencesKey("top_k")
        val MIN_P = floatPreferencesKey("min_p")
        val REPEAT_PENALTY = floatPreferencesKey("repeat_penalty")
        val SEED = intPreferencesKey("seed")
        val GPU_OFFLOAD = booleanPreferencesKey("gpu_offload")
        val THREADS = intPreferencesKey("threads")
        val KV_QUANTIZED = booleanPreferencesKey("kv_quantized")
        val AUTO_COMPRESS = booleanPreferencesKey("auto_compress")
        val WEB_SEARCH_ENABLED = booleanPreferencesKey("web_search_enabled")
        val WEB_SEARCH_DEFAULT_ON = booleanPreferencesKey("web_search_default_on")
        val WEB_SEARCH_PROVIDER = stringPreferencesKey("web_search_provider")
        val SEARXNG_URL = stringPreferencesKey("searxng_url")
        val WEB_SEARCH_MAX_RESULTS = intPreferencesKey("web_search_max_results")
        val WEB_FETCH_PAGES = booleanPreferencesKey("web_fetch_pages")
        val TAVILY_KEY_ENC = stringPreferencesKey("tavily_key_enc")
        val BRAVE_KEY_ENC = stringPreferencesKey("brave_key_enc")
        val EXA_KEY_ENC = stringPreferencesKey("exa_key_enc")
        val LOOP_GUARD = booleanPreferencesKey("loop_guard")
        val ACTIVE_ROLE_ID = stringPreferencesKey("active_role_id")
        val CUSTOM_ROLES_JSON = stringPreferencesKey("custom_roles_json")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val MEMORY_AUTO = booleanPreferencesKey("memory_auto")
        val MEMORIES_JSON = stringPreferencesKey("memories_json")
        val ROLE_OVERRIDES_JSON = stringPreferencesKey("role_overrides_json")
    }
}
