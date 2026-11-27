package io.github.tahamerab.fluxplayer.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SettingsState(
    val seekSeconds: Int = 10,
    val resumeMode: String = "ask",      // ask | always | never
    val accent: Long = 0xFF7C4DFF,
    val lightTheme: Boolean = false
)

/** Small persisted settings store (SharedPreferences + StateFlow for instant UI updates). */
object FluxSettings {
    private var prefs: android.content.SharedPreferences? = null
    private val _state = MutableStateFlow(SettingsState())
    val state: StateFlow<SettingsState> = _state

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("flux_settings", Context.MODE_PRIVATE)
        _state.value = SettingsState(
            seekSeconds = prefs!!.getInt("seek_seconds", 10),
            resumeMode = prefs!!.getString("resume_mode", "ask") ?: "ask",
            accent = prefs!!.getLong("accent", 0xFF7C4DFF),
            lightTheme = prefs!!.getBoolean("light_theme", false)
        )
    }

    private fun update(new: SettingsState) {
        _state.value = new
        prefs?.edit()
            ?.putInt("seek_seconds", new.seekSeconds)
            ?.putString("resume_mode", new.resumeMode)
            ?.putLong("accent", new.accent)
            ?.putBoolean("light_theme", new.lightTheme)
            ?.apply()
    }

    fun setSeekSeconds(v: Int) = update(_state.value.copy(seekSeconds = v))
    fun setResumeMode(v: String) = update(_state.value.copy(resumeMode = v))
    fun setAccent(v: Long) = update(_state.value.copy(accent = v))
    fun setLightTheme(v: Boolean) = update(_state.value.copy(lightTheme = v))
    fun current(): SettingsState = _state.value
}
