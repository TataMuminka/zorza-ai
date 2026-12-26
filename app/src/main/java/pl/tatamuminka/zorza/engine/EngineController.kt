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

    init {
        runCatching { Log.i("ZorzaEngine", "native llama.cpp " + LlamaEngine.nativeVersion()) }
            .onFailure { Log.e("ZorzaEngine", "native library unavailable", it) }
    }

    fun load(scope: CoroutineScope, path: String?) {
        val current = _status.value
        if (path.isNullOrBlank()) {
            if (current is ModelStatus.None && !engine.isLoaded) return
            loadJob?.cancel()
            engine.unload()
            _status.value = ModelStatus.None
            return
        }
        // Recomposition/rotation must not reload a model that is already loaded.
        if ((current is ModelStatus.Ready && current.path == path && engine.isLoaded) ||
            (current is ModelStatus.Loading && current.path == path && loadJob?.isActive == true)
        ) {
            return
        }
        loadJob?.cancel()
        _status.value = ModelStatus.Loading(path)
        loadJob = scope.launch(Dispatchers.IO) {
            val threads = LlamaEngine.defaultThreads()
            val ok = runCatching {
                engine.load(path, EngineConfig(threads = threads, threadsBatch = threads))
            }.getOrDefault(false)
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
