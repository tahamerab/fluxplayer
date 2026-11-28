package io.github.tahamerab.fluxplayer.player

import android.content.Context
import android.view.Surface
import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Chapter(val timeSec: Double, val title: String)

data class TrackInfo(
    val index: Int, val id: Int, val type: String,
    val title: String?, val lang: String?, val selected: Boolean, val external: Boolean
) {
    val label: String get() = buildString {
        append(title ?: lang ?: "Track ${id}")
        if (lang != null && title != null) append(" · $lang")
        if (external) append(" · ext")
    }
}

data class PlayerState(
    val timePosSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val paused: Boolean = true,
    val eofReached: Boolean = false,
    val speed: Double = 1.0,
    val volume: Int = 100,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val currentSubText: String = "",
    val chapters: List<Chapter> = emptyList(),
    val bufferedSec: Double = 0.0,
    val fileLoaded: Boolean = false
)

/**
 * Full libmpv engine wrapper (io.github.midasvo:libmpv 1.4.0).
 * State is polled at 4 Hz from mpv properties into a StateFlow — simple and robust.
 */
class MpvEngine private constructor(private val mpv: MPVLib) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state
    private var pollJob: Job? = null

    companion object {
        fun create(context: Context): MpvEngine {
            val mpv = MPVLib.create(context.applicationContext)
                ?: error("libmpv failed to create a native instance")
            // Hybrid decoding: hardware first, seamless software fallback.
            mpv.setOptionString("hwdec", "auto")
            mpv.setOptionString("vo", "gpu")
            mpv.setOptionString("gpu-context", "android")
            // HDR -> SDR tone mapping (spec: bt.2446a) so HDR is not washed out on SDR panels.
            mpv.setOptionString("tone-mapping", "bt.2446a")
            mpv.setOptionString("audio-pitch-correction", "yes")
            // Software volume boost headroom (gestures can push beyond 100%).
            mpv.setOptionString("volume-max", "200")
            mpv.setOptionString("cache", "yes")
            mpv.setOptionString("demuxer-max-bytes", "64MiB")
            // Keep subtitle rendering via libass with embedded fonts.
            mpv.setOptionString("sub-ass", "yes")
            // Complex HarfBuzz shaping: Arabic subtitles render connected & correctly ordered.
            mpv.setOptionString("sub-ass-shaper", "complex")
            mpv.setOptionString("keep-open", "yes")
            // Auto-load sidecar subtitles sitting next to the video file (MX-style).
            mpv.setOptionString("sub-auto", "fuzzy")
            mpv.init()
            return MpvEngine(mpv).also { it.startPolling() }
        }
    }

    private fun readChapters(): List<Chapter> {
        val count = mpv.getPropertyInt("chapter-list/count") ?: 0
        if (count <= 0 || count > 500) return emptyList()
        return (0 until count).map { i ->
            Chapter(
                timeSec = mpv.getPropertyDouble("chapter-list/$i/time") ?: 0.0,
                title = mpv.getPropertyString("chapter-list/$i/title") ?: "Chapter ${i + 1}"
            )
        }
    }

    private fun startPolling() {
        pollJob = scope.launch {
            while (isActive) {
                runCatching {
                    _state.value = PlayerState(
                        timePosSec = mpv.getPropertyDouble("time-pos") ?: 0.0,
                        durationSec = mpv.getPropertyDouble("duration") ?: 0.0,
                        paused = mpv.getPropertyBoolean("pause") ?: true,
                        eofReached = mpv.getPropertyBoolean("eof-reached") ?: false,
                        speed = mpv.getPropertyDouble("speed") ?: 1.0,
                        volume = mpv.getPropertyInt("volume") ?: 100,
                        videoWidth = mpv.getPropertyInt("video-params/w") ?: 0,
                        videoHeight = mpv.getPropertyInt("video-params/h") ?: 0,
                        currentSubText = mpv.getPropertyString("sub-text") ?: "",
                        chapters = readChapters(),
                        bufferedSec = (mpv.getPropertyDouble("time-pos") ?: 0.0) + (mpv.getPropertyDouble("demuxer-cache-duration") ?: 0.0),
                        fileLoaded = (mpv.getPropertyString("path") != null)
                    )
                }
                delay(250)
            }
        }
    }

    // --- transport ---
    fun attachSurface(surface: Surface) = mpv.attachSurface(surface)
    fun detachSurface() = mpv.detachSurface()
    fun loadFile(path: String) = mpv.command(arrayOf("loadfile", path))
    fun stop() = mpv.command(arrayOf("stop"))
    fun setPaused(paused: Boolean) = mpv.setPropertyBoolean("pause", paused)
    fun togglePause() = setPaused(!(_state.value.paused))
    fun seekAbsolute(seconds: Double, fast: Boolean = false) =
        mpv.command(arrayOf("seek", seconds.toString(), "absolute", if (fast) "keyframes" else "exact"))
    fun seekRelative(seconds: Double) = mpv.command(arrayOf("seek", seconds.toString(), "relative", "exact"))
    fun setSpeed(speed: Double) = mpv.setPropertyDouble("speed", speed)
    fun setVolume(volume: Int) = mpv.setPropertyInt("volume", volume.coerceIn(0, 200))
    fun setHwdec(mode: String) { setPropertyLater("hwdec", mode) }
    private fun setPropertyLater(name: String, value: String) = mpv.setPropertyString(name, value)

    // --- tracks ---
    fun tracks(): List<TrackInfo> {
        val count = mpv.getPropertyInt("track-list/count") ?: 0
        return (0 until count).mapNotNull { i ->
            val type = mpv.getPropertyString("track-list/$i/type") ?: return@mapNotNull null
            TrackInfo(
                index = i,
                id = mpv.getPropertyInt("track-list/$i/id") ?: i,
                type = type,
                title = mpv.getPropertyString("track-list/$i/title"),
                lang = mpv.getPropertyString("track-list/$i/lang"),
                selected = mpv.getPropertyBoolean("track-list/$i/selected") ?: false,
                external = mpv.getPropertyBoolean("track-list/$i/external") ?: false
            )
        }
    }
    fun setAudioTrack(id: Int) = mpv.setPropertyInt("aid", id)
    fun setVideoTrack(id: Int) = mpv.setPropertyInt("vid", id)
    fun setSubTrack(id: Int?) = if (id == null) mpv.setPropertyString("sid", "no") else mpv.setPropertyInt("sid", id)
    fun setSecondarySubTrack(id: Int?) = if (id == null) mpv.setPropertyString("secondary-sid", "no") else mpv.setPropertyInt("secondary-sid", id)
    fun addSubFile(path: String) = mpv.command(arrayOf("sub-add", path, "select"))
    fun addAudioFile(path: String) = mpv.command(arrayOf("audio-add", path, "select"))

    // --- subtitles & audio sync / dsp ---
    fun setSubDelay(sec: Double) = mpv.setPropertyDouble("sub-delay", sec)
    fun subDelay(): Double = mpv.getPropertyDouble("sub-delay") ?: 0.0
    fun setAudioDelay(sec: Double) = mpv.setPropertyDouble("audio-delay", sec)
    fun audioDelay(): Double = mpv.getPropertyDouble("audio-delay") ?: 0.0
    fun setSubScale(scale: Double) = mpv.setPropertyDouble("sub-scale", scale)
    fun setSubPos(pos: Int) = mpv.setPropertyInt("sub-pos", pos)
    fun subStart(): Double? = mpv.getPropertyDouble("sub-start")
    fun subEnd(): Double? = mpv.getPropertyDouble("sub-end")
    fun setAudioFilters(af: String) = mpv.setPropertyString("af", af)
    fun clearAudioFilters() = mpv.setPropertyString("af", "")

    // --- A-B loop ---
    fun setAbLoopA(sec: Double) = mpv.setPropertyDouble("ab-loop-a", sec)
    fun setAbLoopB(sec: Double) = mpv.setPropertyDouble("ab-loop-b", sec)
    fun clearAbLoop() { mpv.setPropertyString("ab-loop-a", "no"); mpv.setPropertyString("ab-loop-b", "no") }

    // --- video geometry / shaders / capture ---
    fun setVideoZoom(log2Scale: Double) = mpv.setPropertyDouble("video-zoom", log2Scale)
    fun setVideoPan(x: Double, y: Double) { mpv.setPropertyDouble("video-pan-x", x); mpv.setPropertyDouble("video-pan-y", y) }
    fun setAspectOverride(value: String) = mpv.setPropertyString("video-aspect-override", value)
    fun setShaders(paths: List<String>) = mpv.setPropertyString("glsl-shaders", paths.joinToString(":"))
    fun clearShaders() = mpv.setPropertyString("glsl-shaders", "")
    fun screenshotToFile(path: String, withSubtitles: Boolean) =
        mpv.command(arrayOf("screenshot-to-file", path, if (withSubtitles) "subtitles" else "video"))

    // --- MX-parity extras ---
    fun setDeinterlace(on: Boolean) = mpv.setPropertyString("deinterlace", if (on) "yes" else "no")
    fun setPanscan(value: Double) = mpv.setPropertyDouble("panscan", value)
    fun setPitchCorrection(on: Boolean) = mpv.setPropertyString("audio-pitch-correction", if (on) "yes" else "no")
    fun setAudioSpdif(value: String) = mpv.setPropertyString("audio-spdif", value)
    fun subSeek(direction: Int) = mpv.command(arrayOf("sub-seek", direction.toString()))
    fun setSubColor(hex: String) = mpv.setPropertyString("sub-color", hex)
    fun setSubBackColor(hex: String) = mpv.setPropertyString("sub-back-color", hex)
    fun setSubBold(on: Boolean) = mpv.setPropertyString("sub-bold", if (on) "yes" else "no")
    fun setSubBorderSize(size: Double) = mpv.setPropertyDouble("sub-border-size", size)
    fun setSubFontSize(size: Int) = mpv.setPropertyInt("sub-font-size", size)
    fun setSubCodepage(cp: String) = mpv.setPropertyString("sub-codepage", cp)
    fun setAudioOnly(on: Boolean) = mpv.setPropertyString("vid", if (on) "no" else "auto")
    // --- Phase 3 full subtitle styling / sync API ---
    fun setSubItalic(on: Boolean) = mpv.setPropertyString("sub-italic", if (on) "yes" else "no")
    fun setSubShadowOffset(v: Double) = mpv.setPropertyDouble("sub-shadow-offset", v)
    fun setSubShadowColor(hex: String) = mpv.setPropertyString("sub-shadow-color", hex)
    fun setSubBorderColor(hex: String) = mpv.setPropertyString("sub-border-color", hex)
    fun setSubAlignX(v: String) = mpv.setPropertyString("sub-align-x", v)
    fun setSubAlignY(v: String) = mpv.setPropertyString("sub-align-y", v)
    fun setSubAssOverride(mode: String) = mpv.setPropertyString("sub-ass-override", mode)
    fun setSubSpeed(v: Double) = mpv.setPropertyDouble("sub-speed", v)
    fun subSpeed(): Double = mpv.getPropertyDouble("sub-speed") ?: 1.0
    fun setSubFont(name: String) = mpv.setPropertyString("sub-font", name)
    fun setSubFontsDir(path: String) = mpv.setPropertyString("sub-fonts-dir", path)
    fun subPos(): Int = mpv.getPropertyInt("sub-pos") ?: 100
    fun volumeLevel(): Double = mpv.getPropertyDouble("volume") ?: 100.0
    /** Live decoder switch: mpv reinitializes the VO in place, keeping time-pos. */
    fun setHwdecLive(mode: String) = mpv.setPropertyString("hwdec", mode)
    fun setMuted(on: Boolean) = mpv.setPropertyString("mute", if (on) "yes" else "no")
    fun setKeepAspect(on: Boolean) = mpv.setPropertyString("keepaspect", if (on) "yes" else "no")
    fun setUnscaled(on: Boolean) = mpv.setPropertyString("video-unscaled", if (on) "yes" else "no")
    /** Per-stream HTTP configuration (network streams with custom UA / headers). */
    fun setUserAgent(ua: String) { if (ua.isNotBlank()) mpv.setPropertyString("user-agent", ua) }
    fun setHttpHeaders(headers: List<String>) {
        mpv.setPropertyString("http-header-fields", headers.filter { it.isNotBlank() }.joinToString(","))
    }

    val mpvVersion: String get() = mpv.getPropertyString("mpv-version") ?: "unknown"

    fun destroy() {
        pollJob?.cancel()
        scope.cancel()
        runCatching { mpv.destroy() }
    }
}
