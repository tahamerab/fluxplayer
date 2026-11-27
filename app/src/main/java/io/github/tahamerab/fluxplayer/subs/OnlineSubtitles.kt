package io.github.tahamerab.fluxplayer.subs

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

@Serializable
data class OnlineSubResult(
    val SubFileName: String = "",
    val SubLanguageID: String = "",
    val LanguageName: String = "",
    val SubFormat: String = "srt",
    val SubDownloadLink: String = "",
    val SubRating: String = "0"
)

/**
 * Online subtitle search & download via the OpenSubtitles legacy REST API.
 * Network is touched ONLY when the user explicitly searches (per the app's privacy rules).
 */
object OnlineSubtitles {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun search(query: String, languageId: String): List<OnlineSubResult> = withContext(Dispatchers.IO) {
        runCatching {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val url = URL("https://rest.opensubtitles.org/search/query-$q/sublanguageid-$languageId")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "FluxPlayer v1.1")
                connectTimeout = 15_000; readTimeout = 15_000
            }
            val text = conn.inputStream.bufferedReader().readText()
            json.decodeFromString<List<OnlineSubResult>>(text)
                .filter { it.SubDownloadLink.isNotBlank() }
                .take(25)
        }.getOrDefault(emptyList())
    }

    /** Downloads a (gzipped) subtitle and returns the local .srt file. */
    suspend fun download(context: Context, result: OnlineSubResult): File? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(result.SubDownloadLink).openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "FluxPlayer v1.1")
                connectTimeout = 15_000; readTimeout = 20_000
            }
            val raw = conn.inputStream.readBytes()
            val text = runCatching { GZIPInputStream(raw.inputStream()).readBytes().toString(Charsets.UTF_8) }
                .getOrElse { raw.toString(Charsets.UTF_8) }
            val safeName = result.SubFileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "online_sub" }
            val file = File(context.cacheDir, "onlinesub_${System.currentTimeMillis()}_$safeName")
            file.writeText(text)
            file
        }.getOrNull()
    }
}
