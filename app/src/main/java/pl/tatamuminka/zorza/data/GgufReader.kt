package pl.tatamuminka.zorza.data

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream

data class GgufMeta(
    val architecture: String? = null,
    val name: String? = null,
    val contextLength: Int? = null,
    val quantization: String? = null,
)

/**
 * Reads the small header/metadata part of a GGUF file (no weights touched):
 * architecture, name, context length and quantization type.
 */
object GgufReader {

    private const val MAGIC = 0x46554747 // "GGUF" as little-endian int
    private const val MAX_STRING = 1 shl 20
    private const val MAX_KV = 512
    private const val MAX_SKIP_BUDGET = 4_000_000L

    private val FILE_TYPE = mapOf(
        0 to "F32", 1 to "F16", 2 to "Q4_0", 3 to "Q4_1", 7 to "Q8_0", 8 to "Q5_0", 9 to "Q5_1",
        10 to "Q2_K", 11 to "Q3_K_S", 12 to "Q3_K_M", 13 to "Q3_K_L", 14 to "Q4_K_S", 15 to "Q4_K_M",
        16 to "Q5_K_S", 17 to "Q5_K_M", 18 to "Q6_K", 19 to "IQ2_XXS", 20 to "IQ2_XS", 21 to "IQ3_XXS",
        22 to "IQ1_S", 23 to "IQ4_NL", 24 to "IQ3_S", 25 to "IQ2_S", 26 to "IQ4_XS", 27 to "I8",
        28 to "I16", 29 to "I32", 30 to "I64", 31 to "F64", 32 to "IQ1_M", 33 to "BF16",
        34 to "TQ1_0", 35 to "TQ2_0", 36 to "MXFP4",
    )

    private val FILE_NAME_QUANT = Regex("(?i)(IQ\\d[_A-Z0-9]*|Q\\d[_A-Z0-9]*|BF16|F16|F32)")

    fun read(file: File): GgufMeta? = runCatching {
        DataInputStream(BufferedInputStream(FileInputStream(file), 64 * 1024)).use { input ->
            if (input.readIntLe() != MAGIC) return null
            val version = input.readIntLe()
            if (version !in 2..3) return null
            input.readLongLe() // tensor count
            val kvCount = input.readLongLe()
            if (kvCount < 0 || kvCount > MAX_KV) return null

            var architecture: String? = null
            var name: String? = null
            var contextLength: Int? = null
            var fileType: Int? = null

            val budget = longArrayOf(MAX_SKIP_BUDGET)
            var i = 0L
            while (i < kvCount) {
                val key = input.readString() ?: return null
                val type = input.readIntLe()
                when {
                    key == "general.architecture" && type == 8 -> architecture = input.readString()
                    key == "general.name" && type == 8 -> name = input.readString()
                    key == "general.file_type" && (type == 4 || type == 5) -> fileType = input.readIntLe()
                    key.endsWith(".context_length") && (type == 4 || type == 5) -> contextLength = input.readIntLe()
                    else -> input.skipValue(type, budget) ?: return null
                }
                i++
            }
            val quant = fileType?.let { FILE_TYPE[it] } ?: quantFromName(file.name)
            GgufMeta(architecture = architecture, name = name, contextLength = contextLength, quantization = quant)
        }
    }.getOrNull()

    fun quantFromName(fileName: String): String? =
        FILE_NAME_QUANT.find(fileName.replace(Regex("\\.[^.]+$"), ""))?.value

    private fun DataInputStream.readIntLe(): Int {
        val b0 = readUnsignedByte()
        val b1 = readUnsignedByte()
        val b2 = readUnsignedByte()
        val b3 = readUnsignedByte()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun DataInputStream.readLongLe(): Long {
        val lo = readIntLe().toLong() and 0xFFFFFFFFL
        val hi = readIntLe().toLong() and 0xFFFFFFFFL
        return lo or (hi shl 32)
    }

    private fun DataInputStream.readString(): String? {
        val len = readLongLe()
        if (len < 0 || len > MAX_STRING) return null
        val bytes = ByteArray(len.toInt())
        readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    /** Skips a metadata value; returns null on malformed data or when the budget is exhausted. */
    private fun DataInputStream.skipValue(type: Int, budget: LongArray): Boolean? {
        when (type) {
            0, 1, 7 -> readUnsignedByte()            // u8, i8, bool
            2, 3 -> skipFully(2)                      // u16, i16
            4, 5, 6 -> skipFully(4)                   // u32, i32, f32
            10, 11, 12 -> skipFully(8)                // u64, i64, f64
            8 -> return skipString()
            9 -> {                                    // array
                val elementType = readIntLe()
                val count = readLongLe()
                if (count < 0 || count > budget[0]) return null
                budget[0] -= count
                if (elementType == 8) {
                    var i = 0L
                    while (i < count) {
                        if (skipString() == null) return null
                        i++
                    }
                } else {
                    val size = elementSize(elementType) ?: return null
                    skipFully(count * size)
                }
            }
            else -> return null
        }
        return true
    }

    /** Skips a length-prefixed string without allocating its content. */
    private fun DataInputStream.skipString(): Boolean? {
        val len = readLongLe()
        if (len < 0 || len > MAX_STRING) return null
        skipFully(len)
        return true
    }

    private fun elementSize(type: Int): Long? = when (type) {
        0, 1, 7 -> 1L
        2, 3 -> 2L
        4, 5, 6 -> 4L
        10, 11, 12 -> 8L
        else -> null
    }

    private fun DataInputStream.skipFully(count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = skipBytes(remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            if (skipped <= 0) {
                if (read() < 0) return
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }
}
