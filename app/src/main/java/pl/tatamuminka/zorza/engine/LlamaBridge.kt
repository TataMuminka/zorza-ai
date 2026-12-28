package pl.tatamuminka.zorza.engine

/** Direct JNI bindings to the native llama.cpp wrapper (`libzorza_llama.so`). */
internal object LlamaBridge {

    init {
        System.loadLibrary("zorza_llama")
    }

    external fun nativeVersion(): String

    external fun nativeLoadModel(path: String, nCtx: Int, nThreads: Int, nThreadsBatch: Int, gpuLayers: Int, quantizedKv: Boolean): Long

    external fun nativeFreeModel(handle: Long)

    external fun nativeModelDesc(handle: Long): String?

    external fun nativeContextSize(handle: Long): Int

    external fun nativeFormatChat(
        handle: Long,
        roles: Array<String>,
        contents: Array<String>,
        addAssistant: Boolean,
    ): String?

    external fun nativeStartGeneration(
        handle: Long,
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        minP: Float,
        repeatPenalty: Float,
        seed: Int,
    ): Boolean

    external fun nativeNextToken(handle: Long): String?

    external fun nativeStopGeneration(handle: Long)

    external fun nativeFinishReason(handle: Long): Int

    external fun nativeTokensUsed(handle: Long): Int

    external fun nativeSystemInfo(): String

    external fun nativeGpuDeviceNames(): String

    external fun nativeSupportsGpuOffload(): Boolean

    external fun nativeCpuSupported(): Boolean

    external fun nativeInitMtmd(handle: Long, mmprojPath: String, nThreads: Int): Boolean

    external fun nativeStartGenerationWithImages(
        handle: Long,
        prompt: String,
        imagePaths: Array<String>,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        minP: Float,
        repeatPenalty: Float,
        seed: Int,
    ): Boolean
}
