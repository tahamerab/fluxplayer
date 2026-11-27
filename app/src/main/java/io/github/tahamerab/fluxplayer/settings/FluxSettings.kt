package io.github.tahamerab.fluxplayer.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SettingsState(
    val seekSeconds: Int = 10,
    val resumeMode: String = "ask",      // ask | always | never
    val accent: Long = 0xFF2196F3,
    val lightTheme: Boolean = false,
    // --- Phase 1 library preferences ---
    val homeView: String = "folders",    // folders | all | tree
    val layoutGrid: Boolean = true,
    val sortField: String = "date",      // date | name | size | duration | path | watched
    val sortAscending: Boolean = false,
    val themeMode: String = "dark",      // dark | light | black (True Black AMOLED)
    val excludedFolders: Set<String> = emptySet(),  // bucket names hidden from the library
    val scanRoots: Set<String> = emptySet(),        // if non-empty, only paths under these prefixes are shown
    val defaultUserAgent: String = "",
    // --- Phase 2 player preferences ---
    val decoderMode: String = "hwplus",  // hw | hwplus | sw
    val followSystemBrightness: Boolean = true,
    val volumeBoost: Boolean = true,     // allow 100-200% software boost
    val doubleTapCenterPlayPause: Boolean = true,
    val seekSensitivity: Float = 1.0f,   // multiplier for horizontal scrub distance
    val lockMode: String = "standard",   // standard | kids
    val kidsTouchEffects: Boolean = true,
    val showRemainingTime: Boolean = false,
    // --- Phase 3 subtitle & audio preferences ---
    val subFont: String = "sans-serif",
    val customSubFont: String = "",
    val subItalic: Boolean = false,
    val subShadow: Int = 0,
    val subAlignX: String = "center",
    val subAlignY: String = "bottom",
    val subAssOverride: String = "no",   // no | scale | force | strip
    val subBgEnabled: Boolean = false,
    val subBgOpacity: Float = 0.5f,
    val onlineSubLangs: Set<String> = setOf("ara", "eng"),
    val subGestures: Boolean = true,
    val bassBoost: Int = 0,              // 0..100
    val virtualizer: Int = 0,            // 0..100
    // --- Phase 2.5 (MX redesign) ---
    val classicSwatch: String = "mxblue",
    val appLanguage: String = "system",  // system | en | ar
    val subCodepage: String = "auto"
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
        val theme = when (val tm = prefs!!.getString("theme_mode", null)) { "black" -> "amoled"; null -> if (legacyLight) "light" else "dark"; else -> tm }
        _state.value = SettingsState(
            seekSeconds = prefs!!.getInt("seek_seconds", 10),
            resumeMode = prefs!!.getString("resume_mode", "ask") ?: "ask",
            accent = prefs!!.getLong("accent", 0xFF2196F3).let { if (it == 0xFF03A9F4L) 0xFF2196F3 else it } // migrate the old forced default to MX Blue,
            lightTheme = theme == "light",
            homeView = prefs!!.getString("home_view", "folders") ?: "folders",
            layoutGrid = prefs!!.getBoolean("layout_grid", true),
            sortField = prefs!!.getString("sort_field", "date") ?: "date",
            sortAscending = prefs!!.getBoolean("sort_ascending", false),
            themeMode = theme,
            excludedFolders = prefs!!.getStringSet("excluded_folders", emptySet()) ?: emptySet(),
            scanRoots = prefs!!.getStringSet("scan_roots", emptySet()) ?: emptySet(),
            defaultUserAgent = prefs!!.getString("default_user_agent", "") ?: "",
            decoderMode = prefs!!.getString("decoder_mode", "hwplus") ?: "hwplus",
            followSystemBrightness = prefs!!.getBoolean("follow_system_brightness", true),
            volumeBoost = prefs!!.getBoolean("volume_boost", true),
            doubleTapCenterPlayPause = prefs!!.getBoolean("dt_center_pp", true),
            seekSensitivity = prefs!!.getFloat("seek_sensitivity", 1.0f),
            lockMode = prefs!!.getString("lock_mode", "standard") ?: "standard",
            kidsTouchEffects = prefs!!.getBoolean("kids_touch_effects", true),
            showRemainingTime = prefs!!.getBoolean("show_remaining", false),
            subFont = prefs!!.getString("sub_font", "sans-serif") ?: "sans-serif",
            customSubFont = prefs!!.getString("sub_font_custom", "") ?: "",
            subItalic = prefs!!.getBoolean("sub_italic", false),
            subShadow = prefs!!.getInt("sub_shadow", 0),
            subAlignX = prefs!!.getString("sub_align_x", "center") ?: "center",
            subAlignY = prefs!!.getString("sub_align_y", "bottom") ?: "bottom",
            subAssOverride = prefs!!.getString("sub_ass_override", "no") ?: "no",
            subBgEnabled = prefs!!.getBoolean("sub_bg_enabled", false),
            subBgOpacity = prefs!!.getFloat("sub_bg_opacity", 0.5f),
            onlineSubLangs = prefs!!.getStringSet("online_sub_langs", setOf("ara", "eng")) ?: setOf("ara", "eng"),
            subGestures = prefs!!.getBoolean("sub_gestures", true),
            bassBoost = prefs!!.getInt("bass_boost", 0),
            virtualizer = prefs!!.getInt("virtualizer", 0),
            classicSwatch = prefs!!.getString("classic_swatch", "mxblue") ?: "mxblue",
            appLanguage = prefs!!.getString("app_language", "system") ?: "system",
            subCodepage = prefs!!.getString("sub_codepage", "auto") ?: "auto"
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
            ?.putString("decoder_mode", new.decoderMode)
            ?.putBoolean("follow_system_brightness", new.followSystemBrightness)
            ?.putBoolean("volume_boost", new.volumeBoost)
            ?.putBoolean("dt_center_pp", new.doubleTapCenterPlayPause)
            ?.putFloat("seek_sensitivity", new.seekSensitivity)
            ?.putString("lock_mode", new.lockMode)
            ?.putBoolean("kids_touch_effects", new.kidsTouchEffects)
            ?.putBoolean("show_remaining", new.showRemainingTime)
            ?.putString("sub_font", new.subFont)
            ?.putString("sub_font_custom", new.customSubFont)
            ?.putBoolean("sub_italic", new.subItalic)
            ?.putInt("sub_shadow", new.subShadow)
            ?.putString("sub_align_x", new.subAlignX)
            ?.putString("sub_align_y", new.subAlignY)
            ?.putString("sub_ass_override", new.subAssOverride)
            ?.putBoolean("sub_bg_enabled", new.subBgEnabled)
            ?.putFloat("sub_bg_opacity", new.subBgOpacity)
            ?.putStringSet("online_sub_langs", new.onlineSubLangs)
            ?.putBoolean("sub_gestures", new.subGestures)
            ?.putInt("bass_boost", new.bassBoost)
            ?.putInt("virtualizer", new.virtualizer)
            ?.putString("classic_swatch", new.classicSwatch)
            ?.putString("app_language", new.appLanguage)
            ?.putString("sub_codepage", new.subCodepage)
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
    fun setDecoderMode(v: String) = update(_state.value.copy(decoderMode = v))
    fun setFollowSystemBrightness(v: Boolean) = update(_state.value.copy(followSystemBrightness = v))
    fun setVolumeBoost(v: Boolean) = update(_state.value.copy(volumeBoost = v))
    fun setDoubleTapCenterPlayPause(v: Boolean) = update(_state.value.copy(doubleTapCenterPlayPause = v))
    fun setSeekSensitivity(v: Float) = update(_state.value.copy(seekSensitivity = v))
    fun setLockMode(v: String) = update(_state.value.copy(lockMode = v))
    fun setKidsTouchEffects(v: Boolean) = update(_state.value.copy(kidsTouchEffects = v))
    fun setShowRemainingTime(v: Boolean) = update(_state.value.copy(showRemainingTime = v))
    fun setSubFont(v: String) = update(_state.value.copy(subFont = v))
    fun setCustomSubFont(v: String) = update(_state.value.copy(customSubFont = v))
    fun setSubItalic(v: Boolean) = update(_state.value.copy(subItalic = v))
    fun setSubShadow(v: Int) = update(_state.value.copy(subShadow = v))
    fun setSubAlignX(v: String) = update(_state.value.copy(subAlignX = v))
    fun setSubAlignY(v: String) = update(_state.value.copy(subAlignY = v))
    fun setSubAssOverride(v: String) = update(_state.value.copy(subAssOverride = v))
    fun setSubBg(enabled: Boolean, opacity: Float) = update(_state.value.copy(subBgEnabled = enabled, subBgOpacity = opacity))
    fun setOnlineSubLangs(v: Set<String>) = update(_state.value.copy(onlineSubLangs = v))
    fun setSubGestures(v: Boolean) = update(_state.value.copy(subGestures = v))
    fun setBassBoost(v: Int) = update(_state.value.copy(bassBoost = v))
    fun setVirtualizer(v: Int) = update(_state.value.copy(virtualizer = v))
    fun setClassicSwatch(v: String) = update(_state.value.copy(classicSwatch = v))
    fun setAppLanguage(v: String) = update(_state.value.copy(appLanguage = v))
    fun setSubCodepage(v: String) = update(_state.value.copy(subCodepage = v))
    fun current(): SettingsState = _state.value
}
