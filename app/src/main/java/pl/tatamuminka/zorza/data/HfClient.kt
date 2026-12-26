package pl.tatamuminka.zorza.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class HfRepo(val id: String, val downloads: Long = 0)

data class HfFile(val path: String, val size: Long, val sha256: String? = null)

/** Minimal Hugging Face Hub client for GGUF model discovery. */
class HfClient {

    fun searchModels(query: String, limit: Int = 20): List<HfRepo> {
        val q = URLEncoder.encode(query, "UTF-8")
        val body = get("https://huggingface.co/api/models?search=$q&filter=gguf&sort=downloads&direction=-1&limit=$limit")
        return parseSearchResults(body)
    }

    fun listGgufFiles(repoId: String): List<HfFile> {
        val body = get("https://huggingface.co/api/models/$repoId/tree/main?recursive=true")
        return parseTreeFiles(body)
    }

    fun downloadUrl(repoId: String, path: String): String =
        "https://huggingface.co/$repoId/resolve/main/$path"

    private fun get(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ZorzaAI")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) error("HTTP $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parseSearchResults(body: String): List<HfRepo> {
            val array = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return emptyList()
            return array.mapNotNull { element ->
                val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val downloads = obj["downloads"]?.jsonPrimitive?.longOrNull ?: 0L
                HfRepo(id, downloads)
            }
        }

        fun parseTreeFiles(body: String): List<HfFile> {
            val array = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return emptyList()
            return array.mapNotNull { element ->
                val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
                val path = obj["path"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                if (!path.endsWith(".gguf", ignoreCase = true)) return@mapNotNull null
                val size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L
                val sha = runCatching {
                    obj["lfs"]?.jsonObject?.get("oid")?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                HfFile(path, size, sha)
            }.sortedBy { it.size }
        }
    }
}
