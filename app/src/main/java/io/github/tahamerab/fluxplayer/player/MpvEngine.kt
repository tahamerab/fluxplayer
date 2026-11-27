package io.github.tahamerab.fluxplayer.player

import android.content.Context
import android.view.Surface
import dev.jdtech.mpv.MPVLib

/**
 * Thin, lifecycle-safe wrapper around libmpv (io.github.midasvo:libmpv).
 * Phase 1: verified engine creation with the spec's playback defaults.
 * Phase 2 builds the full gesture player surface on top of this.
 */
class MpvEngine private constructor(private val mpv: MPVLib) {

    companion object {
        fun create(context: Context): MpvEngine {
            val mpv = MPVLib.create(context.applicationContext) ?: error("libmpv failed to create a native instance")
            // Hybrid decoding: hardware first, seamless software fallback (spec §1).
            mpv.setOptionString("hwdec", "auto")
            mpv.setOptionString("vo", "gpu")
            mpv.setOptionString("gpu-context", "android")
            // HDR -> SDR tone mapping so HDR sources are not washed out on SDR panels.
            mpv.setOptionString("tone-mapping", "bt.2446a")
            mpv.setOptionString("audio-pitch-correction", "yes")
            mpv.setOptionString("cache", "yes")
            mpv.init()
            return MpvEngine(mpv)
        }
    }

    fun attachSurface(surface: Surface) = mpv.attachSurface(surface)
    fun detachSurface() = mpv.detachSurface()
    fun loadFile(path: String) = mpv.command(arrayOf("loadfile", path))
    fun setPaused(paused: Boolean) = mpv.setPropertyBoolean("pause", paused)
    fun seekAbsolute(seconds: Double) = mpv.command(arrayOf("seek", seconds.toString(), "absolute"))
    fun timePosSeconds(): Double? = mpv.getPropertyDouble("time-pos")
    fun destroy() = mpv.destroy()

    val mpvVersion: String get() = mpv.getPropertyString("mpv-version") ?: "unknown"
}
