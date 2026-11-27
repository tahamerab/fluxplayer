package io.github.tahamerab.fluxplayer.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SettingsState(
    val seekSeconds: Int = 10,
    val resumeMode: String = "ask",      // ask | always | never
    val accent: Long = 0xFF03A9F4,
    val lightTheme: Boolean = false,
    // --- Phase 1 library preferences ---
    val homeView: String = "folders",    // folders | all | tree
    val layoutGrid: Boolean = true,
    val sortField: String = "date",      // date | name | size | duration | path | watched
    val sortAscending: Boolean = false,
    val themeMode: String = "dark",      // dark | light | black (True Black AMOLED)
    val excludedFolders: Set<String> = emptySet(),  // bucket names hidden from the library
    val scanRoots: Set<String> = emptySet(),        // if non-empty, only paths under these prefixes are shown
    val defaultUserAgent: String = ""
)

/** Small persisted settings store (SharedPreferences + StateFlow for instant UI updates). */
object FluxSettings {
    private var prefs: android.content.SharedPreferences? = null
    private val _state = MutableStateFlow(SettingsState())
    val state: StateFlow<SettingsState> = _state

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("flux_settings", Context.MODE_PRIVATE)
        val legacyLight = prefs!!.getBoolean("light_theme", false)
        val theme = prefs!!.getString("theme_mode", null) ?: if (legacyLight) "light" else "dark"
        _state.value = SettingsState(
            seekSeconds = prefs!!.getInt("seek_seconds", 10),
            resumeMode = prefs!!.getString("resume_mode", "ask") ?: "ask",
            accent = prefs!!.getLong("accent", 0xFF03A9F4),
            lightTheme = theme == "light",
            homeView = prefs!!.getString("home_view", "folders") ?: "folders",
            layoutGrid = prefs!!.getBoolean("layout_grid", true),
            sortField = prefs!!.getString("sort_field", "date") ?: "date",
            sortAscending = prefs!!.getBoolean("sort_ascending", false),
            themeMode = theme,
            excludedFolders = prefs!!.getStringSet("excluded_folders", emptySet()) ?: emptySet(),
            scanRoots = prefs!!.getStringSet("scan_roots", emptySet()) ?: emptySet(),
            defaultUserAgent = prefs!!.getString("default_user_agent", "") ?: ""
        )
    }

    private fun update(new: SettingsState) {
        _state.value = new
        prefs?.edit()
            ?.putInt("seek_seconds", new.seekSeconds)
            ?.putString("resume_mode", new.resumeMode)
            ?.putLong("accent", new.accent)
            ?.putBoolean("light_theme", new.themeMode == "light")
            ?.putString("home_view", new.homeView)
            ?.putBoolean("layout_grid", new.layoutGrid)
            ?.putString("sort_field", new.sortField)
            ?.putBoolean("sort_ascending", new.sortAscending)
            ?.putString("theme_mode", new.themeMode)
            ?.putStringSet("excluded_folders", new.excludedFolders)
            ?.putStringSet("scan_roots", new.scanRoots)
            ?.putString("default_user_agent", new.defaultUserAgent)
            ?.apply()
    }

    fun setSeekSeconds(v: Int) = update(_state.value.copy(seekSeconds = v))
    fun setResumeMode(v: String) = update(_state.value.copy(resumeMode = v))
    fun setAccent(v: Long) = update(_state.value.copy(accent = v))
    fun setLightTheme(v: Boolean) = update(_state.value.copy(lightTheme = v, themeMode = if (v) "light" else "dark"))
    fun setHomeView(v: String) = update(_state.value.copy(homeView = v))
    fun setLayoutGrid(v: Boolean) = update(_state.value.copy(layoutGrid = v))
    fun setSort(field: String, ascending: Boolean) = update(_state.value.copy(sortField = field, sortAscending = ascending))
    fun setThemeMode(v: String) = update(_state.value.copy(themeMode = v, lightTheme = v == "light"))
    fun setExcludedFolders(v: Set<String>) = update(_state.value.copy(excludedFolders = v))
    fun setScanRoots(v: Set<String>) = update(_state.value.copy(scanRoots = v))
    fun setDefaultUserAgent(v: String) = update(_state.value.copy(defaultUserAgent = v))
    fun current(): SettingsState = _state.value
}
