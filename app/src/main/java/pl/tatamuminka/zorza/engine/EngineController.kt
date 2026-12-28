package pl.tatamuminka.zorza.engine

import android.util.Log
import pl.tatamuminka.zorza.data.DiagLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ModelStatus {
    data object None : ModelStatus
    data class Loading(val path: String) : ModelStatus
    data class Ready(val path: String, val desc: String) : ModelStatus
    data class Error(val path: String, val message: String) : ModelStatus
}

/** Owns the single [LlamaEngine] instance and its load state. */
class EngineController(val engine: LlamaEngine = LlamaEngine()) {

    private val _status = MutableStateFlow<ModelStatus>(ModelStatus.None)
    val status: StateFlow<ModelStatus> = _status.asStateFlow()

    private var loadJob: Job? = null
    private var loadSeq: Long = 0L
    private var loadedContextSize: Int = 0
    private var loadedGpuOffload: Boolean = false
    private var loadedThreads: Int = 0
    private var loadedKvQuantized: Boolean = true
    private var loadedMmproj: String? = null

    /**
     * Called (and awaited) before the native session is unloaded or replaced.
     * The chat session registers its cleanup here, so an in-flight generation
     * is stopped and joined before the native model/context are freed.
     */
    var onBeforeReload: (suspend () -> Unit)? = null

    /** True when the current model is running with GPU offload. */
    @Volatile
    var gpuActive: Boolean = false
        private set

    init {
        runCatching { Log.i("ZorzaEngine", "native llama.cpp " + LlamaEngine.nativeVersion()) }
            .onFailure { Log.e("ZorzaEngine", "native library unavailable", it) }
    }

    /** Called when a GPU generation fails: reloads the model on the CPU. */
    fun fallbackToCpu(scope: CoroutineScope) {
        val current = _status.value
        val path = (current as? ModelStatus.Ready)?.path ?: return
        if (!gpuActive) return
        gpuActive = false
        loadedGpuOffload = false
        Log.w("ZorzaEngine", "falling back to CPU after GPU failure")
        DiagLog.add("GPU generation failed - falling back to CPU")
        load(scope, path, loadedContextSize, gpuOffload = false, threadsSetting = loadedThreads, kvQuantized = loadedKvQuantized, force = true, mmprojPath = loadedMmproj)
    }

    fun load(scope: CoroutineScope, path: String?, contextSize: Int = 2048, gpuOffload: Boolean = false, threadsSetting: Int = 0, kvQuantized: Boolean = true, force: Boolean = false, mmprojPath: String? = null) {
        val current = _status.value
        val gpuBlocked = gpuOffload && LlamaEngine.isGpuBlocked()
        val useGpu = gpuOffload && !gpuBlocked
        if (gpuBlocked) {
            Log.w("ZorzaEngine", "GPU offload blocked for this device: " + LlamaEngine.gpuDeviceNames())
            DiagLog.add("GPU offload blocked for device: " + LlamaEngine.gpuDeviceNames())
        }
        if (path.isNullOrBlank()) {
            if (current is ModelStatus.None && !engine.isLoaded) return
            val seq = ++loadSeq
            loadJob?.cancel()
            loadedContextSize = 0
            gpuActive = false
            _status.value = ModelStatus.None
            loadJob = scope.launch(Dispatchers.IO) {
                runCatching { onBeforeReload?.invoke() }
                if (seq != loadSeq) return@launch
                engine.unload()
            }
            return
        }
        if (!LlamaEngine.cpuSupported()) {
            loadJob?.cancel()
            engine.unload()
            loadedContextSize = 0
            gpuActive = false
            DiagLog.add("model load FAILED: CPU lacks ARMv8.2 dotprod/fp16")
            _status.value = ModelStatus.Error(path, CPU_UNSUPPORTED_MESSAGE)
            return
        }
        // Recomposition/rotation must not reload a model that is already loaded;
        // context-size or GPU-offload changes require a reload.
        if (!force && current is ModelStatus.Ready && current.path == path && engine.isLoaded &&
            loadedContextSize == contextSize && loadedGpuOffload == useGpu &&
            loadedThreads == threadsSetting && loadedKvQuantized == kvQuantized && loadedMmproj == mmprojPath
        ) {
            return
        }
        if (!force && current is ModelStatus.Loading && current.path == path &&
            loadedContextSize == contextSize && loadedGpuOffload == useGpu &&
            loadedThreads == threadsSetting && loadedKvQuantized == kvQuantized &&
            loadedMmproj == mmprojPath &&
            loadJob?.isActive == true
        ) {
            return
        }
        loadJob?.cancel()
        val seq = ++loadSeq
        loadedContextSize = contextSize
        loadedGpuOffload = useGpu
        loadedThreads = threadsSetting
        loadedKvQuantized = kvQuantized
        loadedMmproj = mmprojPath
        DiagLog.add("load start: ctx=$contextSize, gpuRequested=$gpuOffload, gpuUsed=$useGpu, threads=${LlamaEngine.defaultThreads()}")
        _status.value = ModelStatus.Loading(path)
        loadJob = scope.launch(Dispatchers.IO) {
            val threads = if (threadsSetting > 0) threadsSetting else LlamaEngine.defaultThreads()
            DiagLog.add("load: threads=$threads, kvQuantized=$kvQuantized")
            // Stop and join any running generation before the native session is replaced.
            runCatching { onBeforeReload?.invoke() }
            if (seq != loadSeq) return@launch
            fun tryLoad(layers: Int): Boolean = runCatching {
                engine.load(
                    path,
                    EngineConfig(
                        contextSize = contextSize,
                        threads = threads,
                        threadsBatch = threads,
                        gpuLayers = layers,
                        quantizedKv = kvQuantized,
                    ),
                )
            }.getOrDefault(false)

            var ok = if (useGpu) tryLoad(99) else false
            if (seq != loadSeq) return@launch
            val gpuOk = ok
            if (useGpu && !ok) {
                Log.w("ZorzaEngine", "GPU offload failed, falling back to CPU")
                DiagLog.add("GPU offload failed during load, retrying CPU")
                ok = tryLoad(0)
                if (seq != loadSeq) return@launch
            }
            if (!useGpu) ok = tryLoad(0)
            if (seq != loadSeq) return@launch
            gpuActive = if (useGpu) gpuOk else false
            if (ok && !mmprojPath.isNullOrBlank()) {
                val projectorOk = runCatching { engine.loadProjector(mmprojPath, threads) }.getOrDefault(false)
                DiagLog.add(if (projectorOk) "vision projector loaded: ${mmprojPath.substringAfterLast('/')}" else "vision projector FAILED: ${mmprojPath.substringAfterLast('/')}")
                Log.i("ZorzaEngine", "mmproj loaded=$projectorOk")
            }
            if (ok) {
                Log.i("ZorzaEngine", "model loaded, gpuActive=$gpuActive")
                DiagLog.add("model loaded: gpuActive=$gpuActive")
            } else {
                DiagLog.add("model load FAILED")
            }
            _status.value = if (ok) {
                ModelStatus.Ready(path, engine.modelDesc() ?: "GGUF model")
            } else {
                ModelStatus.Error(path, "Nie udało się załadować modelu")
            }
        }
    }

    private companion object {
        const val CPU_UNSUPPORTED_MESSAGE =
            "Ten procesor nie obsługuje instrukcji ARMv8.2 (dotprod/fp16) wymaganych przez tę wersję aplikacji"
    }
}

/** Process-wide engine instance: survives activity recreation (rotation). */
object EngineHolder {
    val controller: EngineController by lazy { EngineController() }
}
