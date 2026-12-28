package pl.tatamuminka.zorza.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class EngineConfig(
    val contextSize: Int = 2048,
    val threads: Int = 4,
    val threadsBatch: Int = 4,
    /** 0 = CPU only; 99 = offload all layers to GPU (Vulkan). */
    val gpuLayers: Int = 0,
    /** Q8_0 KV cache: roughly halves the KV memory, allowing bigger contexts. */
    val quantizedKv: Boolean = true,
)

data class GenerationParams(
    val maxTokens: Int = 1024,
    val temperature: Float = 0.8f,
    val topK: Int = 40,
    val topP: Float = 0.95f,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    /** -1 = random seed each time, otherwise a fixed seed for reproducible output. */
    val seed: Int = -1,
)

data class ChatTurn(val role: String, val content: String)

/** High-level wrapper around the native llama.cpp session. */
class LlamaEngine {

    @Volatile
    private var handle: Long = 0L

    @Volatile
    private var projectorLoaded: Boolean = false

    /** True when an mmproj vision projector is attached to the current model. */
    val hasProjector: Boolean get() = projectorLoaded

    // Serializes generations: a new generation waits until the previous one
    // has fully finished its native cleanup (stop flag, finally block).
    private val genMutex = Mutex()

    val isLoaded: Boolean get() = handle != 0L

    @Synchronized
    fun load(modelPath: String, config: EngineConfig = EngineConfig()): Boolean {
        unload()
        projectorLoaded = false
        val loaded = LlamaBridge.nativeLoadModel(
            modelPath,
            config.contextSize,
            config.threads,
            config.threadsBatch,
            config.gpuLayers,
            config.quantizedKv,
        )
        handle = loaded
        return loaded != 0L
    }

    @Synchronized
    fun unload() {
        val current = handle
        handle = 0L
        projectorLoaded = false
        if (current != 0L) LlamaBridge.nativeFreeModel(current)
    }

    /** Loads the mmproj vision projector for the current model (requires a vision model). */
    @Synchronized
    fun loadProjector(mmprojPath: String, threads: Int): Boolean {
        val h = handle
        if (h == 0L) return false
        val ok = runCatching { LlamaBridge.nativeInitMtmd(h, mmprojPath, threads) }.getOrDefault(false)
        projectorLoaded = ok
        return ok
    }

    fun modelDesc(): String? = handle.takeIf { it != 0L }?.let { LlamaBridge.nativeModelDesc(it) }

    fun contextSize(): Int = handle.takeIf { it != 0L }?.let { LlamaBridge.nativeContextSize(it) } ?: 0

    /**
     * Formats the conversation with the model's own chat template. Falls back to
     * ChatML when the model has no template known to llama.cpp.
     */
    fun buildPrompt(turns: List<ChatTurn>): String {
        val h = handle
        if (h != 0L) {
            val roles = turns.map { it.role }.toTypedArray()
            val contents = turns.map { it.content }.toTypedArray()
            val formatted = LlamaBridge.nativeFormatChat(h, roles, contents, true)
            if (!formatted.isNullOrEmpty()) return formatted
        }
        return buildString {
            turns.forEach {
                append("<|im_start|>").append(it.role).append('\n').append(it.content).append("<|im_end|>\n")
            }
            append("<|im_start|>assistant\n")
        }
    }

    /** Streams generated text pieces. Cancelling the collector stops generation. */
    fun generate(
        prompt: String,
        params: GenerationParams = GenerationParams(),
        imagePaths: List<String> = emptyList(),
    ): Flow<String> = flow {
        genMutex.withLock {
            val h = handle
            check(h != 0L) { "Model not loaded" }
            val started = if (imagePaths.isEmpty()) {
                LlamaBridge.nativeStartGeneration(
                    h,
                    prompt,
                    params.maxTokens,
                    params.temperature,
                    params.topK,
                    params.topP,
                    params.minP,
                    params.repeatPenalty,
                    params.seed,
                )
            } else {
                check(projectorLoaded) { "Vision projector not loaded" }
                LlamaBridge.nativeStartGenerationWithImages(
                    h,
                    prompt,
                    imagePaths.toTypedArray(),
                    params.maxTokens,
                    params.temperature,
                    params.topK,
                    params.topP,
                    params.minP,
                    params.repeatPenalty,
                    params.seed,
                )
            }
            check(started) { "Generation failed to start" }
            try {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val piece = LlamaBridge.nativeNextToken(h) ?: break
                    if (piece.isNotEmpty()) emit(piece)
                }
                // finishReason 3 = native exception (e.g. broken GPU backend);
                // surface it as an error instead of silently ending the answer.
                if (LlamaBridge.nativeFinishReason(h) == 3) {
                    throw IllegalStateException("Native generation error")
                }
            } finally {
                LlamaBridge.nativeStopGeneration(h)
            }
        }
    }.flowOn(Dispatchers.Default)

    fun stop() {
        val h = handle
        if (h != 0L) LlamaBridge.nativeStopGeneration(h)
    }

    /** Tokens currently in the context (prompt + generated of the last turn). */
    fun tokensUsed(): Int {
        val h = handle
        return if (h == 0L) 0 else LlamaBridge.nativeTokensUsed(h)
    }

    /** 0 = end of turn, 1 = max token limit reached, 2 = stopped or failed, 3 = native error. */
    fun finishReason(): Int {
        val h = handle
        return if (h == 0L) 0 else LlamaBridge.nativeFinishReason(h)
    }

    companion object {
        fun nativeVersion(): String = LlamaBridge.nativeVersion()

        /** llama.cpp backend description (CPU features, enabled backends). */
        fun systemInfo(): String = runCatching { LlamaBridge.nativeSystemInfo() }.getOrDefault("")

        fun supportsGpuOffload(): Boolean = runCatching { LlamaBridge.nativeSupportsGpuOffload() }.getOrDefault(false)

        /**
         * The arm64 library is compiled for ARMv8.2-A (dotprod + fp16). Older
         * ARMv8.0/8.1 CPUs lack those instructions and would crash with SIGILL,
         * so loading is gated on the runtime HWCAP check.
         */
        fun cpuSupported(): Boolean = runCatching { LlamaBridge.nativeCpuSupported() }.getOrDefault(true)

        /** Names/descriptions of the GPU devices visible to ggml (e.g. "Vulkan0: PowerVR ..."). */
        fun gpuDeviceNames(): String = runCatching { LlamaBridge.nativeGpuDeviceNames() }.getOrDefault("")

        /**
         * Some mobile GPUs produce wrong results with the Vulkan backend
         * (PowerVR in Tensor/Pixel: corrupted inference or failed pipelines),
         * so GPU offload is blocked for them.
         */
        fun isGpuBlocked(): Boolean {
            val names = gpuDeviceNames()
            return names.contains("PowerVR", ignoreCase = true) || names.contains("Imagination", ignoreCase = true)
        }

        /**
         * Number of worker threads: half of the logical cores, capped at 4 —
         * measurements on Pixel 10 Pro: 4 threads = 112 tok/s prompt prefill,
         * 5 threads = 98 tok/s, 2 threads = 62 tok/s.
         */
        fun defaultThreads(): Int = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
    }
}
