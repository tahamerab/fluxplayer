package io.github.tahamerab.fluxplayer.player

import android.content.Context
import android.content.Intent
import android.view.Surface
import io.github.tahamerab.fluxplayer.data.FluxDatabase
import io.github.tahamerab.fluxplayer.data.WatchEntry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** App-wide playback singleton: one engine shared by the player UI and the background service. */
object PlayerController {
    private var engine: MpvEngine? = null
    private var appContext: Context? = null
    private var historyJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    enum class RepeatMode { OFF, ALL, ONE, SHUFFLE }
    data class QueueItem(val source: String, val title: String, val key: String)

    var queue: List<QueueItem> = emptyList()
        private set
    var queueIndex: Int = -1
        private set
    var repeatMode: RepeatMode = RepeatMode.ALL
    private var lastEofHandledAt: Long = 0

    var currentKey: String = ""
        private set
    var currentTitle: String = ""
        private set
    var currentSource: String = ""
        private set

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    private fun ensureEngine(): MpvEngine {
        val ctx = appContext ?: error("PlayerController not initialized")
        return engine ?: MpvEngine.create(ctx).also { engine = it }
    }

    val state: StateFlow<PlayerState> get() = ensureEngine().state
    fun engine(): MpvEngine = ensureEngine()

    /** source: file path, http(s) URL, or content:// URI (resolved to a playable path first). */
    fun play(context: Context, source: String, title: String, mediaKey: String, startMs: Long = 0,
             userAgent: String? = null, httpHeaders: List<String> = emptyList()) {
        init(context)
        currentSource = resolvePlayable(context, source)
        currentTitle = title
        currentKey = mediaKey
        val eng = ensureEngine()
        // Apply per-stream HTTP config BEFORE loadfile so the request uses it.
        if (currentSource.startsWith("http")) {
            userAgent?.let { eng.setUserAgent(it) }
            eng.setHttpHeaders(httpHeaders)
        }
        eng.loadFile(currentSource)
        if (startMs > 1_000) {
            scope.launch { delay(600); runCatching { eng.seekAbsolute(startMs / 1000.0) } }
        }
        startHistoryTracking()
        PlaybackService.start(context)
    }

    private fun resolvePlayable(context: Context, source: String): String {
        if (!source.startsWith("content://")) return source
        // Prefer a direct readable file path from MediaStore; otherwise stream-copy to cache.
        runCatching {
            context.contentResolver.query(android.net.Uri.parse(source), arrayOf(android.provider.MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val path = c.getString(0)
                    if (path != null && File(path).canRead()) return path
                }
            }
        }
        val cacheFile = File(context.cacheDir, "flux_stream_${source.hashCode()}")
        if (!cacheFile.exists() || cacheFile.length() == 0L) {
            context.contentResolver.openInputStream(android.net.Uri.parse(source))?.use { input ->
                cacheFile.outputStream().use { input.copyTo(it) }
            }
        }
        return cacheFile.absolutePath
    }

    fun attachSurface(surface: Surface) = engine?.attachSurface(surface)
    fun detachSurface() = engine?.detachSurface()

    fun setQueue(items: List<QueueItem>, startIndex: Int) {
        queue = items; queueIndex = startIndex
    }

    fun playNext(manual: Boolean = false) {
        if (queue.isEmpty()) return
        val next = when {
            repeatMode == RepeatMode.SHUFFLE && queue.size > 1 -> (queue.indices - queueIndex).random()
            else -> queueIndex + 1
        }
        if (next in queue.indices) {
            queueIndex = next
            val item = queue[next]
            appContext?.let { play(it, item.source, item.title, item.key) }
        } else if (manual || repeatMode == RepeatMode.ALL) {
            if (queue.isNotEmpty()) {
                queueIndex = 0
                val item = queue[0]
                appContext?.let { play(it, item.source, item.title, item.key) }
            }
        }
    }

    fun playQueueItem(index: Int) {
        if (index in queue.indices) {
            queueIndex = index
            val item = queue[index]
            appContext?.let { play(it, item.source, item.title, item.key) }
        }
    }

    fun playPrevious() {
        if (queue.isEmpty()) return
        val prev = queueIndex - 1
        if (prev in queue.indices) {
            queueIndex = prev
            val item = queue[prev]
            appContext?.let { play(it, item.source, item.title, item.key) }
        }
    }

    private fun startHistoryTracking() {
        historyJob?.cancel()
        val ctx = appContext ?: return
        historyJob = scope.launch {
            val dao = FluxDatabase.get(ctx).dao()
            while (isActive) {
                delay(5_000)
                val eng = engine ?: break
                val st = eng.state.value
                // Auto-advance on end of file (playlist behaviour)
                if (st.eofReached && st.fileLoaded && System.currentTimeMillis() - lastEofHandledAt > 3000) {
                    lastEofHandledAt = System.currentTimeMillis()
                    when {
                        repeatMode == RepeatMode.ONE -> eng.seekAbsolute(0.0)
                        queue.isNotEmpty() -> playNext()
                    }
                }
                if (st.fileLoaded && st.durationSec > 0) {
                    dao.upsertHistory(
                        WatchEntry(
                            mediaKey = currentKey,
                            title = currentTitle,
                            sourceUri = currentSource,
                            positionMs = (st.timePosSec * 1000).toLong(),
                            durationMs = (st.durationSec * 1000).toLong(),
                            lastPlayedAt = System.currentTimeMillis(),
                            completed = st.durationSec > 0 && st.timePosSec >= st.durationSec - 5
                        )
                    )
                }
            }
        }
    }

    fun stopPlayback(context: Context) {
        historyJob?.cancel()
        engine?.stop()
        PlaybackService.stop(context)
    }

    fun handleServiceAction(context: Context, action: String) {
        val eng = engine ?: return
        when (action) {
            PlaybackService.ACTION_TOGGLE -> eng.togglePause()
            PlaybackService.ACTION_STOP -> stopPlayback(context)
        }
    }
}
