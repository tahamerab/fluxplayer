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
    fun play(context: Context, source: String, title: String, mediaKey: String, startMs: Long = 0) {
        init(context)
        currentSource = resolvePlayable(context, source)
        currentTitle = title
        currentKey = mediaKey
        val eng = ensureEngine()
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

    private fun startHistoryTracking() {
        historyJob?.cancel()
        val ctx = appContext ?: return
        historyJob = scope.launch {
            val dao = FluxDatabase.get(ctx).dao()
            while (isActive) {
                delay(5_000)
                val eng = engine ?: break
                val st = eng.state.value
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
