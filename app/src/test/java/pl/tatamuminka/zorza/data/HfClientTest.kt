package pl.tatamuminka.zorza.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HfClientTest {

    @Test
    fun parsesSearchResults() {
        val body = """[
            {"id": "Qwen/Qwen2.5-0.5B-Instruct-GGUF", "downloads": 12345},
            {"id": "bartowski/Some-Model-GGUF", "downloads": 7},
            {"noise": true}
        ]"""
        val repos = HfClient.parseSearchResults(body)
        assertEquals(2, repos.size)
        assertEquals("Qwen/Qwen2.5-0.5B-Instruct-GGUF", repos[0].id)
        assertEquals(12345L, repos[0].downloads)
    }

    @Test
    fun parsesTreeFilesFilteringGguf() {
        val body = """[
            {"path": "model-Q4_K_M.gguf", "size": 500, "lfs": {"oid": "abc123"}},
            {"path": "README.md", "size": 10},
            {"path": "sub/model-Q8_0.gguf", "size": 900}
        ]"""
        val files = HfClient.parseTreeFiles(body)
        assertEquals(2, files.size)
        assertEquals("model-Q4_K_M.gguf", files[0].path)
        assertEquals(500L, files[0].size)
        assertEquals("abc123", files[0].sha256)
        assertEquals("sub/model-Q8_0.gguf", files[1].path)
    }

    @Test
    fun invalidJsonReturnsEmpty() {
        assertTrue(HfClient.parseSearchResults("nope").isEmpty())
        assertTrue(HfClient.parseTreeFiles("{}").isEmpty())
    }

    @Test
    fun recommendationsFilterByRam() {
        val small = RecommendedModels.forRam(4)
        assertTrue(small.isNotEmpty())
        assertTrue(small.all { it.minRamGb <= 4 })
        val big = RecommendedModels.forRam(16)
        assertTrue(big.size >= small.size)
        assertTrue(big.any { it.id == "gemma4-e2b" })
    }
}
