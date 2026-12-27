package pl.tatamuminka.zorza.engine

import android.util.Log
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
    private var loadedContextSize: Int = 0
    private var loadedGpuOffload: Boolean = false

    /** True when the current model is running with GPU offload. */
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
        load(scope, path, loadedContextSize, gpuOffload = false, force = true)
    }

    fun load(scope: CoroutineScope, path: String?, contextSize: Int = 2048, gpuOffload: Boolean = false, force: Boolean = false) {
        val current = _status.value
        if (path.isNullOrBlank()) {
            if (current is ModelStatus.None && !engine.isLoaded) return
            loadJob?.cancel()
            engine.unload()
            loadedContextSize = 0
            gpuActive = false
            _status.value = ModelStatus.None
            return
        }
        // Recomposition/rotation must not reload a model that is already loaded;
        // context-size or GPU-offload changes require a reload.
        if (!force && current is ModelStatus.Ready && current.path == path && engine.isLoaded &&
            loadedContextSize == contextSize && loadedGpuOffload == gpuOffload
        ) {
            return
        }
        if (!force && current is ModelStatus.Loading && current.path == path &&
            loadedContextSize == contextSize && loadedGpuOffload == gpuOffload &&
            loadJob?.isActive == true
        ) {
            return
        }
        loadJob?.cancel()
        loadedContextSize = contextSize
        loadedGpuOffload = gpuOffload
        _status.value = ModelStatus.Loading(path)
        loadJob = scope.launch(Dispatchers.IO) {
            val threads = LlamaEngine.defaultThreads()
            fun tryLoad(layers: Int): Boolean = runCatching {
                engine.load(
                    path,
                    EngineConfig(
                        contextSize = contextSize,
                        threads = threads,
                        threadsBatch = threads,
                        gpuLayers = layers,
                    ),
                )
            }.getOrDefault(false)

            var ok = if (gpuOffload) tryLoad(99) else false
            gpuActive = ok
            if (gpuOffload && !ok) {
                Log.w("ZorzaEngine", "GPU offload failed, falling back to CPU")
                ok = tryLoad(0)
            }
            if (!gpuOffload) ok = tryLoad(0)
            if (ok) Log.i("ZorzaEngine", "model loaded, gpuActive=$gpuActive")
            _status.value = if (ok) {
                ModelStatus.Ready(path, engine.modelDesc() ?: "GGUF model")
            } else {
                ModelStatus.Error(path, "Nie udało się załadować modelu")
            }
        }
    }
}

/** Process-wide engine instance: survives activity recreation (rotation). */
object EngineHolder {
    val controller: EngineController by lazy { EngineController() }
}
