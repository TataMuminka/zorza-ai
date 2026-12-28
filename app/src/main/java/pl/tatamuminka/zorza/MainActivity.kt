package pl.tatamuminka.zorza

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.tatamuminka.zorza.data.AppDatabase
import pl.tatamuminka.zorza.data.ChatRepository
import pl.tatamuminka.zorza.data.DiagLog
import pl.tatamuminka.zorza.engine.LlamaEngine
import pl.tatamuminka.zorza.engine.EngineHolder
import pl.tatamuminka.zorza.settings.AppSettings
import pl.tatamuminka.zorza.settings.SettingsRepository
import pl.tatamuminka.zorza.ui.home.ChatSessionHolder
import pl.tatamuminka.zorza.ui.home.HomeScreen
import pl.tatamuminka.zorza.ui.models.ModelManagerScreen
import pl.tatamuminka.zorza.ui.settings.SettingsScreen
import pl.tatamuminka.zorza.ui.theme.ZorzaTheme

private enum class Screen { HOME, SETTINGS, MODELS }

private fun shareDiagnostics(context: Context, settings: AppSettings) {
    val version = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "${info.versionName} (${if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()})"
    }.getOrDefault("?")
    val text = buildString {
        appendLine("Zorza AI $version")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine("GPU: ${LlamaEngine.gpuDeviceNames().ifBlank { "-" }}")
        appendLine("GPU blocked: ${LlamaEngine.isGpuBlocked()}")
        appendLine("System: ${LlamaEngine.systemInfo()}")
        appendLine("Settings: gpu=${settings.gpuOffload}, ctx=${settings.contextSize}, maxTokens=${settings.maxTokens}, temp=${settings.temperature}, topP=${settings.topP}, topK=${settings.topK}, minP=${settings.minP}, rep=${settings.repeatPenalty}, seed=${settings.seed}, model=${settings.modelPath?.substringAfterLast('/')}")
        appendLine("--- events ---")
        append(DiagLog.dump())
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_SUBJECT, "Zorza AI diagnostics")
    }
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = SettingsRepository(applicationContext)
        setContent {
            val scope = rememberCoroutineScope()
            val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val controller = remember { EngineHolder.controller }
            val chatRepository = remember { ChatRepository(AppDatabase.get(applicationContext).chatDao()) }
            val session = remember { ChatSessionHolder.get(applicationContext, controller, chatRepository) }
            val modelStatus by controller.status.collectAsStateWithLifecycle()
            var screenName by rememberSaveable { mutableStateOf(Screen.HOME.name) }
            val screen = Screen.valueOf(screenName)

            // Stop and join an in-flight generation before the native session is replaced.
            LaunchedEffect(session, controller) {
                controller.onBeforeReload = { session.prepareForEngineChange() }
                session.onMemoriesUpdate = { entries -> scope.launch { repository.setMemories(entries) } }
            }

            val activeModelPath = session.conversationModelPath ?: settings.modelPath
            LaunchedEffect(activeModelPath, settings.contextSize, settings.gpuOffload, settings.threads, settings.quantizedKv, settings.mmprojPath) {
                // GPU capability probing touches native backends; keep it off the main thread.
                withContext(Dispatchers.IO) {
                    controller.load(
                        scope = scope,
                        path = activeModelPath,
                        contextSize = settings.contextSize,
                        gpuOffload = settings.gpuOffload,
                        threadsSetting = settings.threads,
                        kvQuantized = settings.quantizedKv,
                        mmprojPath = settings.mmprojPath,
                    )
                }
            }

            ZorzaTheme(settings) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = {
                            if (targetState.ordinal > initialState.ordinal) {
                                (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                                    (slideOutHorizontally { -it / 6 } + fadeOut())
                            } else {
                                (slideInHorizontally { -it / 6 } + fadeIn()) togetherWith
                                    (slideOutHorizontally { it / 4 } + fadeOut())
                            }
                        },
                        label = "screenTransition",
                    ) { target ->
                        when (target) {
                            Screen.HOME -> HomeScreen(
                                session = session,
                                settings = settings,
                                modelStatus = modelStatus,
                                onOpenSettings = { screenName = Screen.SETTINGS.name },
                                onToggleWebSearch = {
                                    scope.launch { repository.setWebSearchDefaultOn(!settings.webSearchDefaultOn) }
                                },
                                onWebSearchEnabledChange = { value ->
                                    scope.launch { repository.setWebSearchEnabled(value) }
                                },
                                onSelectRole = { id ->
                                    scope.launch { repository.setActiveRoleId(id) }
                                },
                            )

                            Screen.SETTINGS -> SettingsScreen(
                                settings = settings,
                                onBack = { screenName = Screen.HOME.name },
                                onModelPath = { path -> scope.launch { repository.setModelPath(path) } },
                                onMmprojPath = { path -> scope.launch { repository.setMmprojPath(path) } },
                                onContextSize = { value -> scope.launch { repository.setContextSize(value) } },
                                onMaxTokens = { value -> scope.launch { repository.setMaxTokens(value) } },
                                onThemeMode = { value -> scope.launch { repository.setThemeMode(value) } },
                                onMaterialYou = { value -> scope.launch { repository.setMaterialYou(value) } },
                                onPalette = { value -> scope.launch { repository.setPalette(value) } },
                                onAmoled = { value -> scope.launch { repository.setAmoled(value) } },
                                onVariant = { value -> scope.launch { repository.setVariant(value) } },
                                onSpeed = { value -> scope.launch { repository.setSpeed(value) } },
                                onIntensity = { value -> scope.launch { repository.setIntensity(value) } },
                                onSoftness = { value -> scope.launch { repository.setSoftness(value) } },
                                onReduceMotion = { value -> scope.launch { repository.setReduceMotion(value) } },
                                onDefaultSystemPrompt = { value -> scope.launch { repository.setDefaultSystemPrompt(value) } },
                                onActiveRoleId = { id -> scope.launch { repository.setActiveRoleId(id) } },
                                onAddRole = { role -> scope.launch { repository.setCustomRoles(settings.customRoles + role) } },
                                onDeleteRole = { id -> scope.launch { repository.setCustomRoles(settings.customRoles.filterNot { it.id == id }) } },
                                onUpdateRole = { role -> scope.launch { repository.setCustomRoles(settings.customRoles.map { if (it.id == role.id) role else it }) } },
                                onBuiltinRolePrompt = { id, prompt ->
                                    scope.launch {
                                        if (id == pl.tatamuminka.zorza.settings.RoleCatalog.DEFAULT_ID) {
                                            repository.setDefaultSystemPrompt(prompt)
                                        } else if (prompt.isBlank()) {
                                            repository.setRoleOverrides(settings.roleOverrides - id)
                                        } else {
                                            repository.setRoleOverrides(settings.roleOverrides + (id to prompt))
                                        }
                                    }
                                },
                                onResetRolePrompt = { id ->
                                    scope.launch {
                                        if (id == pl.tatamuminka.zorza.settings.RoleCatalog.DEFAULT_ID) {
                                            repository.setDefaultSystemPrompt(pl.tatamuminka.zorza.settings.RoleCatalog.DEFAULT_PROMPT)
                                        } else {
                                            repository.setRoleOverrides(settings.roleOverrides - id)
                                        }
                                    }
                                },
                                onMemoryEnabled = { value -> scope.launch { repository.setMemoryEnabled(value) } },
                                onMemoryAuto = { value -> scope.launch { repository.setMemoryAuto(value) } },
                                onMemoriesChange = { list -> scope.launch { repository.setMemories(list) } },
                                onOpenModelManager = { screenName = Screen.MODELS.name },
                                onShowWelcome = { value -> scope.launch { repository.setShowWelcome(value) } },
                                onImportJson = { json ->
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            runCatching { chatRepository.importJson(json) }
                                        }
                                        val ok = result.isSuccess && result.getOrNull() != null
                                        Toast.makeText(
                                            applicationContext,
                                            if (ok) R.string.import_json_ok else R.string.import_json_failed,
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                                onTemperature = { value -> scope.launch { repository.setTemperature(value) } },
                                onTopP = { value -> scope.launch { repository.setTopP(value) } },
                                onTopK = { value -> scope.launch { repository.setTopK(value) } },
                                onMinP = { value -> scope.launch { repository.setMinP(value) } },
                                onRepeatPenalty = { value -> scope.launch { repository.setRepeatPenalty(value) } },
                                onSeed = { value -> scope.launch { repository.setSeed(value) } },
                                onGpuOffload = { value -> scope.launch { repository.setGpuOffload(value) } },
                                onShareLogs = { shareDiagnostics(applicationContext, settings) },
                                onThreads = { value -> scope.launch { repository.setThreads(value) } },
                                onKvQuantized = { value -> scope.launch { repository.setKvQuantized(value) } },
                                onAutoCompress = { value -> scope.launch { repository.setAutoCompress(value) } },
                                onWebSearchEnabled = { value -> scope.launch { repository.setWebSearchEnabled(value) } },
                                onWebSearchDefaultOn = { value -> scope.launch { repository.setWebSearchDefaultOn(value) } },
                                onWebSearchProvider = { value -> scope.launch { repository.setWebSearchProvider(value) } },
                                onSearxngUrl = { value -> scope.launch { repository.setSearxngUrl(value) } },
                                onWebSearchMaxResults = { value -> scope.launch { repository.setWebSearchMaxResults(value) } },
                                onWebFetchPages = { value -> scope.launch { repository.setWebFetchPages(value) } },
                                onTavilyApiKey = { value -> scope.launch { repository.setTavilyApiKey(value) } },
                                onBraveApiKey = { value -> scope.launch { repository.setBraveApiKey(value) } },
                                onExaApiKey = { value -> scope.launch { repository.setExaApiKey(value) } },
                                onLoopGuard = { value -> scope.launch { repository.setLoopGuard(value) } },
                            )

                            Screen.MODELS -> ModelManagerScreen(
                                currentModelPath = settings.modelPath,
                                onBack = { screenName = Screen.SETTINGS.name },
                                onUseModel = { path -> scope.launch { repository.setModelPath(path) } },
                                onClearModel = { scope.launch { repository.setModelPath(null) } },
                            )
                        }
                    }
                }
            }
        }
    }
}
