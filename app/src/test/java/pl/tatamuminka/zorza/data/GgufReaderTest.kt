package pl.tatamuminka.zorza.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GgufReaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun gguf(vararg entries: Pair<String, Any>, version: Int = 3): ByteArray {
        val out = ByteArrayOutputStream()
        fun int(v: Int) {
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        }
        fun long(v: Long) {
            out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array())
        }
        fun str(s: String) {
            long(s.toByteArray().size.toLong())
            out.write(s.toByteArray())
        }
        int(0x46554747) // GGUF
        int(version)
        long(0) // tensors
        long(entries.size.toLong())
        entries.forEach { (key, value) ->
            str(key)
            when (value) {
                is String -> { int(8); str(value) }
                is Int -> { int(4); int(value) }
                is Long -> { int(10); long(value) }
                else -> error("unsupported")
            }
        }
        return out.toByteArray()
    }

    @Test
    fun readsArchitectureNameContextAndQuantization() {
        val file = File(tempFolder.root, "model-Q4_K_M.gguf")
        file.writeBytes(
            gguf(
                "general.architecture" to "llama",
                "general.name" to "Test Model",
                "general.file_type" to 15,
                "llama.context_length" to 4096,
            ),
        )
        val meta = GgufReader.read(file)!!
        assertEquals("llama", meta.architecture)
        assertEquals("Test Model", meta.name)
        assertEquals(4096, meta.contextLength)
        assertEquals("Q4_K_M", meta.quantization)
    }

    @Test
    fun fallsBackToQuantizationFromFileName() {
        val file = File(tempFolder.root, "qwen2.5-0.5b-instruct-q4_k_m.gguf")
        file.writeBytes(gguf("general.architecture" to "qwen2"))
        val meta = GgufReader.read(file)!!
        assertEquals("qwen2", meta.architecture)
        assertEquals("q4_k_m", meta.quantization)
        assertNull(meta.contextLength)
    }

    @Test
    fun rejectsNonGgufFiles() {
        val file = File(tempFolder.root, "notes.gguf")
        file.writeText("not a model")
        assertNull(GgufReader.read(file))
    }

    @Test
    fun hugeArrayCountIsRejected() {
        // Metadata with an array claiming an absurd number of elements must be
        // rejected quickly instead of looping over gigabytes.
        val out = ByteArrayOutputStream()
        fun int(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun long(v: Long) = out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array())
        fun str(s: String) { long(s.toByteArray().size.toLong()); out.write(s.toByteArray()) }
        int(0x46554747); int(3); long(0); long(1)
        str("tokenizer.tokens")
        int(9)            // array
        int(8)            // of strings
        long(1_000_000_000_000L)
        val file = File(tempFolder.root, "huge.gguf")
        file.writeBytes(out.toByteArray())
        assertNull(GgufReader.read(file))
    }
}
