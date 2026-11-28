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

    private fun log(msg: String) {
        if (io.github.tahamerab.fluxplayer.settings.FluxSettings.current().logOnlineSubs) {
            android.util.Log.d("FluxSubs", msg)
        }
    }

    suspend fun search(query: String, languageId: String): List<OnlineSubResult> = withContext(Dispatchers.IO) {
        log("search query='$query' lang=$languageId")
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

    // ---------- OpenSubtitles MovieHash ----------

    /**
     * Standard OpenSubtitles hash: file size + sum of little-endian 64-bit words
     * from the first and last 64KB. Works for file paths and content:// URIs.
     * Returns (hashHex, fileSize) or null for streams / unreadable sources.
     */
    suspend fun computeHash(context: Context, source: String): Pair<String, Long>? = withContext(Dispatchers.IO) {
        runCatching {
            val chunk = 64 * 1024
            fun sumChunk(read: (ByteArray, Int) -> Int): Long {
                val buf = ByteArray(chunk)
                val n = read(buf, chunk)
                if (n <= 0) return 0
                var sum = 0L
                val bb = java.nio.ByteBuffer.wrap(buf, 0, n).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                while (bb.remaining() >= 8) sum += bb.long
                return sum
            }
            when {
                source.startsWith("content://") -> {
                    val uri = android.net.Uri.parse(source)
                    val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return@runCatching null
                    pfd.use {
                        val size = it.statSize
                        if (size < chunk * 2) return@runCatching null
                        java.io.FileInputStream(it.fileDescriptor).use { fis ->
                            val ch = fis.channel
                            var hash = size
                            hash += sumChunk { buf, len -> ch.position(0); fis.read(buf, 0, len) }
                            hash += sumChunk { buf, len -> ch.position(size - chunk); fis.read(buf, 0, len) }
                            "%016x".format(hash) to size
                        }
                    }
                }
                source.startsWith("http") -> null
                else -> {
                    val file = File(source)
                    if (!file.canRead() || file.length() < chunk * 2) return@runCatching null
                    java.io.RandomAccessFile(file, "r").use { raf ->
                        var hash = file.length()
                        hash += sumChunk { buf, len -> raf.seek(0); raf.read(buf, 0, len) }
                        hash += sumChunk { buf, len -> raf.seek(file.length() - chunk); raf.read(buf, 0, len) }
                        "%016x".format(hash) to file.length()
                    }
                }
            }
        }.getOrNull()
    }

    /** Search by MovieHash (far more accurate than by name when it hits). */
    suspend fun searchByHash(hash: String, sizeBytes: Long, languageId: String): List<OnlineSubResult> = withContext(Dispatchers.IO) {
        log("hash search hash=$hash size=$sizeBytes lang=$languageId")
        runCatching {
            val url = URL("https://rest.opensubtitles.org/search/moviebytesize-$sizeBytes/moviehash-$hash/sublanguageid-$languageId")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "FluxPlayer v1.5")
                connectTimeout = 15_000; readTimeout = 15_000
            }
            val text = conn.inputStream.bufferedReader().readText()
            json.decodeFromString<List<OnlineSubResult>>(text)
                .filter { it.SubDownloadLink.isNotBlank() }
                .take(25)
        }.getOrDefault(emptyList())
    }

    /**
     * Smart save: next to the video file when that folder is writable
     * (<video>.<lang>.srt), otherwise into the persistent app subtitle library
     * keyed by the video's identity — never the volatile cache.
     */
    suspend fun downloadSmart(context: Context, result: OnlineSubResult, videoPath: String?, mediaKey: String): File? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(result.SubDownloadLink).openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "FluxPlayer v1.5")
                connectTimeout = 15_000; readTimeout = 20_000
            }
            val raw = conn.inputStream.readBytes()
            val text = runCatching { GZIPInputStream(raw.inputStream()).readBytes().toString(Charsets.UTF_8) }
                .getOrElse { raw.toString(Charsets.UTF_8) }
            val lang = result.SubLanguageID.ifBlank { "sub" }
            val sidecar = videoPath?.let { vp ->
                val f = File(vp)
                val parent = f.parentFile
                if (parent != null && parent.canWrite()) {
                    File(parent, f.nameWithoutExtension + "." + lang + ".srt")
                } else null
            }
            val target = sidecar ?: run {
                val dir = File(context.filesDir, "subtitles/" + mediaKey.hashCode().toUInt().toString(16)).apply { mkdirs() }
                val safeName = result.SubFileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "subtitle.$lang.srt" }
                File(dir, safeName)
            }
            target.writeText(text)
            target
        }.getOrNull()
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
