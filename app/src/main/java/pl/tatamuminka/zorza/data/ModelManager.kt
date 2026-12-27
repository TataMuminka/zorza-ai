package pl.tatamuminka.zorza.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import pl.tatamuminka.zorza.R
import pl.tatamuminka.zorza.engine.ChatTurn
import pl.tatamuminka.zorza.engine.EngineConfig
import pl.tatamuminka.zorza.engine.GenerationParams
import pl.tatamuminka.zorza.engine.LlamaEngine

data class InstalledModel(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val meta: GgufMeta? = null,
)

data class DeviceInfo(val label: String, val ramGb: Int)

sealed interface DownloadStatus {
    data class Running(val done: Long, val total: Long) : DownloadStatus
    data object Done : DownloadStatus
    data class Failed(val message: String) : DownloadStatus
}

sealed interface BenchmarkState {
    data object Running : BenchmarkState
    data class Done(val tokensPerSecond: Float, val tokens: Int) : BenchmarkState
    data class Failed(val message: String) : BenchmarkState
}

data class RecommendedModel(
    val id: String,
    val title: String,
    val description: String,
    val repo: String,
    val fileName: String,
    val approxBytes: Long,
    val minRamGb: Int,
)

/** Curated catalogue shown as "recommended for your phone". */
object RecommendedModels {
    val all: List<RecommendedModel> = listOf(
        RecommendedModel(
            id = "smollm2-135m",
            title = "SmolLM2 135M",
            description = "Bardzo szybki, do testów (głównie angielski)",
            repo = "bartowski/SmolLM2-135M-Instruct-GGUF",
            fileName = "SmolLM2-135M-Instruct-Q4_K_M.gguf",
            approxBytes = 105_454_432L,
            minRamGb = 3,
        ),
        RecommendedModel(
            id = "qwen2.5-0.5b",
            title = "Qwen2.5 0.5B",
            description = "Lekki, szybki (słaby polski)",
            repo = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            approxBytes = 491_400_032L,
            minRamGb = 4,
        ),
        RecommendedModel(
            id = "muszka-1.5b",
            title = "Muszka 1.5B",
            description = "Polski, mały i szybki (Q6_K, 8192 ctx)",
            repo = "Fibogacci/muszka-instruct-1.5b-v1.0-GGUF",
            fileName = "muszka-instruct-1.5b-v1.0-Q6_K.gguf",
            approxBytes = 1_313_116_256L,
            minRamGb = 4,
        ),
        RecommendedModel(
            id = "gemma3-1b",
            title = "Gemma 3 1B",
            description = "Mały; polski podstawowy",
            repo = "bartowski/google_gemma-3-1b-it-GGUF",
            fileName = "google_gemma-3-1b-it-Q4_K_M.gguf",
            approxBytes = 806_058_496L,
            minRamGb = 6,
        ),
        RecommendedModel(
            id = "qwen2.5-1.5b",
            title = "Qwen2.5 1.5B",
            description = "Zbalansowany (lepszy angielski)",
            repo = "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            approxBytes = 1_117_320_736L,
            minRamGb = 8,
        ),
        RecommendedModel(
            id = "bielik-4.5b",
            title = "Bielik 4.5B v3.0",
            description = "Polski model (Bielik) — bardzo dobry polski",
            repo = "speakleash/Bielik-4.5B-v3.0-Instruct-GGUF",
            fileName = "Bielik-4.5B-v3.0-Instruct.Q8_0.gguf",
            approxBytes = 5_061_215_424L,
            minRamGb = 12,
        ),
        RecommendedModel(
            id = "bielik-11b",
            title = "Bielik 11B v2.2",
            description = "Duży polski model (Bielik) — wymaga dużo RAM",
            repo = "speakleash/Bielik-11B-v2.2-Instruct-GGUF",
            fileName = "Bielik-11B-v2.2-Instruct.Q4_K_M.gguf",
            approxBytes = 6_724_050_432L,
            minRamGb = 14,
        ),
        RecommendedModel(
            id = "gemma4-e2b",
            title = "Gemma 4 E2B",
            description = "Najlepsza jakość i polski na telefonie",
            repo = "unsloth/gemma-4-E2B-it-GGUF",
            fileName = "gemma-4-E2B-it-Q4_K_M.gguf",
            approxBytes = 3_106_738_272L,
            minRamGb = 12,
        ),
    )

    fun forRam(ramGb: Int): List<RecommendedModel> = all.filter { it.minRamGb <= ramGb }
}

/** Manages installed GGUF files and downloads from Hugging Face. */
class ModelManager(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val hf = HfClient()
    private val jobsLock = Any()
    private val jobs = mutableMapOf<String, Job>()

    /** Base file names with an active download job: prevents sharing a .part/target. */
    private val activeTargets = mutableSetOf<String>()

    private val modelsDir: File
        get() = File(appContext.filesDir, "models").apply { mkdirs() }

    private val _installed = MutableStateFlow<List<InstalledModel>>(emptyList())
    val installed: StateFlow<List<InstalledModel>> = _installed.asStateFlow()

    init {
        // Scanning model metadata is disk I/O: never do it on the main thread.
        refresh()
    }

    private val _downloads = MutableStateFlow<Map<String, DownloadStatus>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadStatus>> = _downloads.asStateFlow()

    private val _benchmarks = MutableStateFlow<Map<String, BenchmarkState>>(emptyMap())
    val benchmarks: StateFlow<Map<String, BenchmarkState>> = _benchmarks.asStateFlow()

    private val device: DeviceInfo by lazy { detectDevice() }
    val deviceInfo: DeviceInfo get() = device

    fun refresh() {
        scope.launch { _installed.value = scanModels() }
    }

    private fun scanModels(): List<InstalledModel> =
        modelsDir.listFiles { file -> file.isFile && file.name.endsWith(".gguf", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val meta = GgufReader.read(file)
                InstalledModel(
                    name = file.name,
                    path = file.absolutePath,
                    sizeBytes = file.length(),
                    meta = meta?.let { m ->
                        if (m.quantization != null) m else m.copy(quantization = GgufReader.quantFromName(file.name))
                    },
                )
            }
            ?: emptyList()

    fun downloadKey(repo: String, fileName: String): String = "$repo/$fileName"

    suspend fun search(query: String): List<HfRepo> = withContext(Dispatchers.IO) { hf.searchModels(query) }

    suspend fun files(repo: String): List<HfFile> = withContext(Dispatchers.IO) { hf.listGgufFiles(repo) }

    fun download(repo: String, fileName: String) {
        val key = downloadKey(repo, fileName)
        // Two repos can carry the same base file name; both would share the
        // same .part/target file, so only one download per target may run.
        val targetName = File(fileName.substringAfterLast('/')).name.takeIf { it.isNotBlank() && it != "." && it != ".." }
        if (targetName == null) {
            setStatus(key, DownloadStatus.Failed("Nieprawidłowa nazwa pliku"))
            return
        }
        var started: Job? = null
        synchronized(jobsLock) {
            if (jobs[key]?.isActive == true) return
            if (!activeTargets.add(targetName)) {
                setStatus(key, DownloadStatus.Failed("Ten plik jest już pobierany"))
                return
            }
            setStatus(key, DownloadStatus.Running(0, 0))
            var myJob: Job? = null
            val job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val target = File(modelsDir, targetName)
                    val part = File(modelsDir, target.name + ".part")
                    var attempt = 0
                    while (true) {
                        attempt++
                        try {
                            // Fail closed: metadata and a valid SHA-256 are required.
                            val files = hf.listGgufFiles(repo)
                            val meta = files.firstOrNull { it.path == fileName }
                                ?: files.firstOrNull { it.path.endsWith("/$fileName") }
                                ?: error("Nie znaleziono pliku $fileName w repozytorium")
                            val expectedSha = meta.sha256?.trim()?.lowercase()
                                ?.takeIf { h -> h.length == 64 && h.all { it in "0123456789abcdef" } }
                                ?: error("Brak poprawnej sumy SHA-256 dla pliku")
                            downloadWithResume(hf.downloadUrl(repo, fileName), part, key)
                            if (meta.size > 0 && part.length() != meta.size) {
                                part.delete()
                                error("Rozmiar pliku nie zgadza się")
                            }
                            val actual = sha256Of(part)
                            if (actual == null || !actual.equals(expectedSha, ignoreCase = true)) {
                                part.delete()
                                error("Suma SHA-256 się nie zgadza")
                            }
                            if (target.exists()) target.delete()
                            if (!part.renameTo(target)) error("Nie udało się zapisać pliku")
                            break
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            if (attempt >= MAX_DOWNLOAD_ATTEMPTS) throw error
                            delay(attempt * 1500L)
                            setStatus(key, DownloadStatus.Running(part.length(), 0))
                        }
                    }
                    refresh()
                    setStatus(key, DownloadStatus.Done)
                } catch (cancelled: CancellationException) {
                    setStatus(key, DownloadStatus.Failed("Anulowano"))
                    throw cancelled
                } catch (error: Throwable) {
                    setStatus(key, DownloadStatus.Failed(friendlyError(error)))
                } finally {
                    synchronized(jobsLock) {
                        activeTargets.remove(targetName)
                        if (jobs[key] === myJob) jobs.remove(key)
                    }
                }
            }
            myJob = job
            jobs[key] = job
            started = job
        }
        started?.start()
    }

    /** Runs a short generation with a separate engine and reports tokens/second. */
    fun benchmark(model: InstalledModel) {
        if (_benchmarks.value[model.path] is BenchmarkState.Running) return
        _benchmarks.update { it + (model.path to BenchmarkState.Running) }
        scope.launch {
            val engine = LlamaEngine()
            try {
                val threads = LlamaEngine.defaultThreads()
                val loaded = engine.load(
                    model.path,
                    EngineConfig(contextSize = 512, threads = threads, threadsBatch = threads),
                )
                if (!loaded) {
                    _benchmarks.update { it + (model.path to BenchmarkState.Failed("Nie udało się załadować modelu")) }
                    return@launch
                }
                val prompt = engine.buildPrompt(listOf(ChatTurn("user", "Write one short sentence about the sun.")))
                var tokens = 0
                val started = System.nanoTime()
                engine.generate(prompt, GenerationParams(maxTokens = 48, temperature = 0.7f)).collect { tokens++ }
                val seconds = (System.nanoTime() - started) / 1_000_000_000.0
                val state = if (tokens == 0 || seconds <= 0.0) {
                    BenchmarkState.Failed("Brak tokenów")
                } else {
                    BenchmarkState.Done((tokens / seconds).toFloat(), tokens)
                }
                _benchmarks.update { it + (model.path to state) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                _benchmarks.update { it + (model.path to BenchmarkState.Failed(friendlyError(error))) }
            } finally {
                engine.unload()
            }
        }
    }

    fun cancel(key: String) {
        val job = synchronized(jobsLock) { jobs.remove(key) }
        job?.cancel()
    }

    fun delete(model: InstalledModel) {
        runCatching { File(model.path).delete() }
        refresh()
    }

    private fun setStatus(key: String, status: DownloadStatus) {
        _downloads.update { it + (key to status) }
    }

    private fun friendlyError(error: Throwable): String = when (error) {
        is UnknownHostException -> appContext.getString(R.string.error_dns)
        is SocketTimeoutException -> appContext.getString(R.string.error_timeout)
        is ConnectException -> appContext.getString(R.string.error_connect)
        else -> error.message ?: appContext.getString(R.string.error_download_generic)
    }

    private suspend fun downloadWithResume(url: String, part: File, key: String) {
        var existing = if (part.exists()) part.length() else 0L
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ZorzaAI")
            if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
        }
        val code = connection.responseCode
        if (code == 416) { // stale .part file: start over
            connection.disconnect()
            part.delete()
            error("HTTP 416")
        }
        if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
            connection.disconnect()
            error("HTTP $code")
        }
        if (code == HttpURLConnection.HTTP_OK) {
            existing = 0L
            part.delete()
        }
        val total = connection.contentLengthLong.takeIf { it > 0 }?.let { existing + it } ?: 0L
        try {
            connection.inputStream.use { input ->
                FileOutputStream(part, existing > 0).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = existing
                    var lastUpdate = System.currentTimeMillis()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val now = System.currentTimeMillis()
                        if (now - lastUpdate >= 150) {
                            lastUpdate = now
                            setStatus(key, DownloadStatus.Running(done, total))
                        }
                    }
                    setStatus(key, DownloadStatus.Running(done, if (total > 0) total else done))
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun detectDevice(): DeviceInfo {
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        val ramGb = (memoryInfo.totalMem / (1024.0 * 1024.0 * 1024.0)).toInt().coerceAtLeast(1)
        val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        val label = if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model".trim()
        return DeviceInfo(label, ramGb)
    }

    companion object {
        private const val TAG = "ZorzaModels"
        private const val MAX_DOWNLOAD_ATTEMPTS = 3

        fun sha256Of(file: File): String? = runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}

/** Process-wide model manager so downloads survive screen changes. */
object ModelManagerHolder {
    @Volatile
    private var instance: ModelManager? = null

    fun get(context: Context): ModelManager =
        instance ?: synchronized(this) {
            instance ?: ModelManager(context.applicationContext).also { instance = it }
        }
}
