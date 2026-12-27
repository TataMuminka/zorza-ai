package pl.tatamuminka.zorza.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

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

    val isLoaded: Boolean get() = handle != 0L

    @Synchronized
    fun load(modelPath: String, config: EngineConfig = EngineConfig()): Boolean {
        unload()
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
        if (current != 0L) LlamaBridge.nativeFreeModel(current)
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
    fun generate(prompt: String, params: GenerationParams = GenerationParams()): Flow<String> = flow {
        val h = handle
        check(h != 0L) { "Model not loaded" }
        val started = LlamaBridge.nativeStartGeneration(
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
        check(started) { "Generation failed to start" }
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val piece = LlamaBridge.nativeNextToken(h) ?: break
                if (piece.isNotEmpty()) emit(piece)
            }
        } finally {
            LlamaBridge.nativeStopGeneration(h)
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

    /** 0 = end of turn, 1 = max token limit reached, 2 = stopped or failed. */
    fun finishReason(): Int {
        val h = handle
        return if (h == 0L) 0 else LlamaBridge.nativeFinishReason(h)
    }

    companion object {
        fun nativeVersion(): String = LlamaBridge.nativeVersion()

        /** llama.cpp backend description (CPU features, enabled backends). */
        fun systemInfo(): String = runCatching { LlamaBridge.nativeSystemInfo() }.getOrDefault("")

        fun supportsGpuOffload(): Boolean = runCatching { LlamaBridge.nativeSupportsGpuOffload() }.getOrDefault(false)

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
         * Picks the number of fast cores (big/medium) from cpufreq: generation is
         * fastest when it stays off the little efficiency cores.
         */
        fun defaultThreads(): Int {
            val cores = Runtime.getRuntime().availableProcessors()
            val freqs = (0 until cores).mapNotNull { index ->
                runCatching {
                    java.io.File("/sys/devices/system/cpu/cpu$index/cpufreq/cpuinfo_max_freq")
                        .readText().trim().toLong()
                }.getOrNull()
            }
            if (freqs.isEmpty()) return (cores / 2).coerceIn(2, 6)
            val max = freqs.max()
            // Only the prime/big cores: medium cores add contention and slow
            // down prompt processing on big.LITTLE SoCs.
            val fast = freqs.count { it >= max * 0.85 }
            return fast.coerceIn(2, 4)
        }
    }
}
