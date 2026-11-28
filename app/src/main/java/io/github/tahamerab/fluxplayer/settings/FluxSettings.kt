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
    val subCodepage: String = "auto",
    // --- Part A: player HUD / drawer / display parity ---
    val quickShortcuts: Set<String> = setOf("speed", "rotation", "background", "mute", "pip"),
    val gestureBrightness: Boolean = true,
    val gestureVolume: Boolean = true,
    val gestureSeek: Boolean = true,
    val gestureSpeed: Boolean = true,       // long-press 2x boost
    val gestureZoom: Boolean = true,
    val gestureDoubleTapSeek: Boolean = true,
    val subPinchScale: Boolean = true,
    val subHSeek: Boolean = true,           // horizontal flick on subtitle band = cue jump
    val tapAction: String = "ui",           // ui | playpause
    val autoHideSec: Float = 3.5f,
    val hudPreset: String = "default",      // default | dark | amoled (player overlay tint)
    val seekStyle: String = "material",     // material | flat
    val seekBelowButtons: Boolean = false,
    val playerOrientation: String = "auto", // auto | video | landscape | portrait
    val fullscreenMode: String = "auto",    // auto | on | off
    val showElapsed: Boolean = true,
    val showClockBattery: Boolean = true,
    val lockTouchHint: Boolean = true,
    val fastSeek: Boolean = false,          // keyframe (fast) seeking instead of exact
    val backToListOnEnd: Boolean = false,
    val eqEnabled: Boolean = true,
    val reverb: Int = 0                     // 0 off | 1 room | 2 hall | 3 cathedral,
    // --- Part B: library view, playlists, player/audio/subtitle parity ---
    val viewFields: Set<String> = setOf("thumbnail", "length", "extension", "played", "resolution", "framerate", "path", "size", "date"),
    val recognizeNomedia: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val newTagDays: Int = 7,                // 0 = NEW tag off
    val lastMediaHighlight: Boolean = true,
    val scrollToLastMedia: Boolean = false,
    val selectViaThumbnail: Boolean = false,
    val floatingResumeButton: Boolean = true,
    val extensionsFilter: String = "",      // comma-separated, empty = all
    val doubleTapBackExit: Boolean = false,
    val quickZoom: Boolean = false,
    val resumeOnlyFirst: Boolean = false,
    val defaultPlaybackSpeed: Float = 1.0f,
    val rememberSelections: Boolean = true,
    val backgroundPlay: Boolean = true,
    val playAlone: Boolean = true,
    val mediaButtons: Boolean = true,
    val mediaMultiPress: Boolean = true,
    val albumArt: Boolean = true,
    val smoothSwitch: Boolean = false,
    val loadingAnimation: Boolean = true,
    val pauseOnHeadsetDisconnect: Boolean = true,
    val fadeOnStart: Boolean = false,
    val fadeOnSeek: Boolean = false,
    val preferredAudioLang: String = "auto",
    val audioDelayDefault: Int = 0,
    val bluetoothDelay: Int = 0,
    val audioPassthrough: Boolean = false,
    val subtitleFolder: String = "",
    val defaultSubSync: Int = 0,
    val subBold: Boolean = false,
    val subColorHex: Long = 0xFFFFFFFF,
    val italicSlash: Boolean = false,
    val playMediaLinks: Boolean = true,
    val quitButton: Boolean = false,
    val allowEditing: Boolean = true,
    val deleteSubtitlesTogether: Boolean = false,
    val cacheThumbnails: Boolean = true,
    val logOnlineSubs: Boolean = false,
    val shadersDefault: String = "",
    val deinterlaceDefault: Boolean = false,
    val decoderFallback: Boolean = true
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
            accent = prefs!!.getLong("accent", 0xFF2196F3).let { if (it == 0xFF03A9F4L) 0xFF2196F3 else it }, // migrate the old forced default to MX Blue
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
            subCodepage = prefs!!.getString("sub_codepage", "auto") ?: "auto",
            quickShortcuts = prefs!!.getStringSet("quick_shortcuts", setOf("speed", "rotation", "background", "mute", "pip")) ?: setOf("speed", "rotation", "background", "mute", "pip"),
            gestureBrightness = prefs!!.getBoolean("gesture_brightness", true),
            gestureVolume = prefs!!.getBoolean("gesture_volume", true),
            gestureSeek = prefs!!.getBoolean("gesture_seek", true),
            gestureSpeed = prefs!!.getBoolean("gesture_speed", true),
            gestureZoom = prefs!!.getBoolean("gesture_zoom", true),
            gestureDoubleTapSeek = prefs!!.getBoolean("gesture_dt_seek", true),
            subPinchScale = prefs!!.getBoolean("sub_pinch_scale", true),
            subHSeek = prefs!!.getBoolean("sub_h_seek", true),
            tapAction = prefs!!.getString("tap_action", "ui") ?: "ui",
            autoHideSec = prefs!!.getFloat("auto_hide_sec", 3.5f),
            hudPreset = prefs!!.getString("hud_preset", "default") ?: "default",
            seekStyle = prefs!!.getString("seek_style", "material") ?: "material",
            seekBelowButtons = prefs!!.getBoolean("seek_below_buttons", false),
            playerOrientation = prefs!!.getString("player_orientation", "auto") ?: "auto",
            fullscreenMode = prefs!!.getString("fullscreen_mode", "auto") ?: "auto",
            showElapsed = prefs!!.getBoolean("show_elapsed", true),
            showClockBattery = prefs!!.getBoolean("show_clock_battery", true),
            lockTouchHint = prefs!!.getBoolean("lock_touch_hint", true),
            fastSeek = prefs!!.getBoolean("fast_seek", false),
            backToListOnEnd = prefs!!.getBoolean("back_to_list_on_end", false),
            eqEnabled = prefs!!.getBoolean("eq_enabled", true),
            reverb = prefs!!.getInt("reverb", 0),
            viewFields = prefs!!.getStringSet("view_fields", setOf("thumbnail", "length", "extension", "played", "resolution", "framerate", "path", "size", "date")) ?: setOf("thumbnail", "length", "extension", "played", "resolution", "framerate", "path", "size", "date"),
            recognizeNomedia = prefs!!.getBoolean("recognize_nomedia", true),
            showHiddenFiles = prefs!!.getBoolean("show_hidden_files", false),
            newTagDays = prefs!!.getInt("new_tag_days", 7),
            lastMediaHighlight = prefs!!.getBoolean("last_media_highlight", true),
            scrollToLastMedia = prefs!!.getBoolean("scroll_to_last_media", false),
            selectViaThumbnail = prefs!!.getBoolean("select_via_thumbnail", false),
            floatingResumeButton = prefs!!.getBoolean("floating_resume_button", true),
            extensionsFilter = prefs!!.getString("extensions_filter", "") ?: "",
            doubleTapBackExit = prefs!!.getBoolean("double_tap_back_exit", false),
            quickZoom = prefs!!.getBoolean("quick_zoom", false),
            resumeOnlyFirst = prefs!!.getBoolean("resume_only_first", false),
            defaultPlaybackSpeed = prefs!!.getFloat("default_playback_speed", 1.0f),
            rememberSelections = prefs!!.getBoolean("remember_selections", true),
            backgroundPlay = prefs!!.getBoolean("background_play", true),
            playAlone = prefs!!.getBoolean("play_alone", true),
            mediaButtons = prefs!!.getBoolean("media_buttons", true),
            mediaMultiPress = prefs!!.getBoolean("media_multi_press", true),
            albumArt = prefs!!.getBoolean("album_art", true),
            smoothSwitch = prefs!!.getBoolean("smooth_switch", false),
            loadingAnimation = prefs!!.getBoolean("loading_animation", true),
            pauseOnHeadsetDisconnect = prefs!!.getBoolean("pause_headset_disconnect", true),
            fadeOnStart = prefs!!.getBoolean("fade_on_start", false),
            fadeOnSeek = prefs!!.getBoolean("fade_on_seek", false),
            preferredAudioLang = prefs!!.getString("preferred_audio_lang", "auto") ?: "auto",
            audioDelayDefault = prefs!!.getInt("audio_delay_default", 0),
            bluetoothDelay = prefs!!.getInt("bluetooth_delay", 0),
            audioPassthrough = prefs!!.getBoolean("audio_passthrough", false),
            subtitleFolder = prefs!!.getString("subtitle_folder", "") ?: "",
            defaultSubSync = prefs!!.getInt("default_sub_sync", 0),
            subBold = prefs!!.getBoolean("sub_bold", false),
            subColorHex = prefs!!.getLong("sub_color_hex", 0xFFFFFFFF),
            italicSlash = prefs!!.getBoolean("italic_slash", false),
            playMediaLinks = prefs!!.getBoolean("play_media_links", true),
            quitButton = prefs!!.getBoolean("quit_button", false),
            allowEditing = prefs!!.getBoolean("allow_editing", true),
            deleteSubtitlesTogether = prefs!!.getBoolean("delete_subs_together", false),
            cacheThumbnails = prefs!!.getBoolean("cache_thumbnails", true),
            logOnlineSubs = prefs!!.getBoolean("log_online_subs", false),
            shadersDefault = prefs!!.getString("shaders_default", "") ?: "",
            deinterlaceDefault = prefs!!.getBoolean("deinterlace_default", false),
            decoderFallback = prefs!!.getBoolean("decoder_fallback", true)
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
            ?.putStringSet("quick_shortcuts", new.quickShortcuts)
            ?.putBoolean("gesture_brightness", new.gestureBrightness)
            ?.putBoolean("gesture_volume", new.gestureVolume)
            ?.putBoolean("gesture_seek", new.gestureSeek)
            ?.putBoolean("gesture_speed", new.gestureSpeed)
            ?.putBoolean("gesture_zoom", new.gestureZoom)
            ?.putBoolean("gesture_dt_seek", new.gestureDoubleTapSeek)
            ?.putBoolean("sub_pinch_scale", new.subPinchScale)
            ?.putBoolean("sub_h_seek", new.subHSeek)
            ?.putString("tap_action", new.tapAction)
            ?.putFloat("auto_hide_sec", new.autoHideSec)
            ?.putString("hud_preset", new.hudPreset)
            ?.putString("seek_style", new.seekStyle)
            ?.putBoolean("seek_below_buttons", new.seekBelowButtons)
            ?.putString("player_orientation", new.playerOrientation)
            ?.putString("fullscreen_mode", new.fullscreenMode)
            ?.putBoolean("show_elapsed", new.showElapsed)
            ?.putBoolean("show_clock_battery", new.showClockBattery)
            ?.putBoolean("lock_touch_hint", new.lockTouchHint)
            ?.putBoolean("fast_seek", new.fastSeek)
            ?.putBoolean("back_to_list_on_end", new.backToListOnEnd)
            ?.putBoolean("eq_enabled", new.eqEnabled)
            ?.putInt("reverb", new.reverb)
            ?.putStringSet("view_fields", new.viewFields)
            ?.putBoolean("recognize_nomedia", new.recognizeNomedia)
            ?.putBoolean("show_hidden_files", new.showHiddenFiles)
            ?.putInt("new_tag_days", new.newTagDays)
            ?.putBoolean("last_media_highlight", new.lastMediaHighlight)
            ?.putBoolean("scroll_to_last_media", new.scrollToLastMedia)
            ?.putBoolean("select_via_thumbnail", new.selectViaThumbnail)
            ?.putBoolean("floating_resume_button", new.floatingResumeButton)
            ?.putString("extensions_filter", new.extensionsFilter)
            ?.putBoolean("double_tap_back_exit", new.doubleTapBackExit)
            ?.putBoolean("quick_zoom", new.quickZoom)
            ?.putBoolean("resume_only_first", new.resumeOnlyFirst)
            ?.putFloat("default_playback_speed", new.defaultPlaybackSpeed)
            ?.putBoolean("remember_selections", new.rememberSelections)
            ?.putBoolean("background_play", new.backgroundPlay)
            ?.putBoolean("play_alone", new.playAlone)
            ?.putBoolean("media_buttons", new.mediaButtons)
            ?.putBoolean("media_multi_press", new.mediaMultiPress)
            ?.putBoolean("album_art", new.albumArt)
            ?.putBoolean("smooth_switch", new.smoothSwitch)
            ?.putBoolean("loading_animation", new.loadingAnimation)
            ?.putBoolean("pause_headset_disconnect", new.pauseOnHeadsetDisconnect)
            ?.putBoolean("fade_on_start", new.fadeOnStart)
            ?.putBoolean("fade_on_seek", new.fadeOnSeek)
            ?.putString("preferred_audio_lang", new.preferredAudioLang)
            ?.putInt("audio_delay_default", new.audioDelayDefault)
            ?.putInt("bluetooth_delay", new.bluetoothDelay)
            ?.putBoolean("audio_passthrough", new.audioPassthrough)
            ?.putString("subtitle_folder", new.subtitleFolder)
            ?.putInt("default_sub_sync", new.defaultSubSync)
            ?.putBoolean("sub_bold", new.subBold)
            ?.putLong("sub_color_hex", new.subColorHex)
            ?.putBoolean("italic_slash", new.italicSlash)
            ?.putBoolean("play_media_links", new.playMediaLinks)
            ?.putBoolean("quit_button", new.quitButton)
            ?.putBoolean("allow_editing", new.allowEditing)
            ?.putBoolean("delete_subs_together", new.deleteSubtitlesTogether)
            ?.putBoolean("cache_thumbnails", new.cacheThumbnails)
            ?.putBoolean("log_online_subs", new.logOnlineSubs)
            ?.putString("shaders_default", new.shadersDefault)
            ?.putBoolean("deinterlace_default", new.deinterlaceDefault)
            ?.putBoolean("decoder_fallback", new.decoderFallback)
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
    fun setQuickShortcuts(v: Set<String>) = update(_state.value.copy(quickShortcuts = v))
    fun setGestureBrightness(v: Boolean) = update(_state.value.copy(gestureBrightness = v))
    fun setGestureVolume(v: Boolean) = update(_state.value.copy(gestureVolume = v))
    fun setGestureSeek(v: Boolean) = update(_state.value.copy(gestureSeek = v))
    fun setGestureSpeed(v: Boolean) = update(_state.value.copy(gestureSpeed = v))
    fun setGestureZoom(v: Boolean) = update(_state.value.copy(gestureZoom = v))
    fun setGestureDoubleTapSeek(v: Boolean) = update(_state.value.copy(gestureDoubleTapSeek = v))
    fun setSubPinchScale(v: Boolean) = update(_state.value.copy(subPinchScale = v))
    fun setSubHSeek(v: Boolean) = update(_state.value.copy(subHSeek = v))
    fun setTapAction(v: String) = update(_state.value.copy(tapAction = v))
    fun setAutoHideSec(v: Float) = update(_state.value.copy(autoHideSec = v))
    fun setHudPreset(v: String) = update(_state.value.copy(hudPreset = v))
    fun setSeekStyle(v: String) = update(_state.value.copy(seekStyle = v))
    fun setSeekBelowButtons(v: Boolean) = update(_state.value.copy(seekBelowButtons = v))
    fun setPlayerOrientation(v: String) = update(_state.value.copy(playerOrientation = v))
    fun setFullscreenMode(v: String) = update(_state.value.copy(fullscreenMode = v))
    fun setShowElapsed(v: Boolean) = update(_state.value.copy(showElapsed = v))
    fun setShowClockBattery(v: Boolean) = update(_state.value.copy(showClockBattery = v))
    fun setLockTouchHint(v: Boolean) = update(_state.value.copy(lockTouchHint = v))
    fun setFastSeek(v: Boolean) = update(_state.value.copy(fastSeek = v))
    fun setBackToListOnEnd(v: Boolean) = update(_state.value.copy(backToListOnEnd = v))
    fun setEqEnabled(v: Boolean) = update(_state.value.copy(eqEnabled = v))
    fun setReverb(v: Int) = update(_state.value.copy(reverb = v))
    fun setViewFields(v: Set<String>) = update(_state.value.copy(viewFields = v))
    fun setRecognizeNomedia(v: Boolean) = update(_state.value.copy(recognizeNomedia = v))
    fun setShowHiddenFiles(v: Boolean) = update(_state.value.copy(showHiddenFiles = v))
    fun setNewTagDays(v: Int) = update(_state.value.copy(newTagDays = v))
    fun setLastMediaHighlight(v: Boolean) = update(_state.value.copy(lastMediaHighlight = v))
    fun setScrollToLastMedia(v: Boolean) = update(_state.value.copy(scrollToLastMedia = v))
    fun setSelectViaThumbnail(v: Boolean) = update(_state.value.copy(selectViaThumbnail = v))
    fun setFloatingResumeButton(v: Boolean) = update(_state.value.copy(floatingResumeButton = v))
    fun setExtensionsFilter(v: String) = update(_state.value.copy(extensionsFilter = v))
    fun setDoubleTapBackExit(v: Boolean) = update(_state.value.copy(doubleTapBackExit = v))
    fun setQuickZoom(v: Boolean) = update(_state.value.copy(quickZoom = v))
    fun setResumeOnlyFirst(v: Boolean) = update(_state.value.copy(resumeOnlyFirst = v))
    fun setDefaultPlaybackSpeed(v: Float) = update(_state.value.copy(defaultPlaybackSpeed = v))
    fun setRememberSelections(v: Boolean) = update(_state.value.copy(rememberSelections = v))
    fun setBackgroundPlay(v: Boolean) = update(_state.value.copy(backgroundPlay = v))
    fun setPlayAlone(v: Boolean) = update(_state.value.copy(playAlone = v))
    fun setMediaButtons(v: Boolean) = update(_state.value.copy(mediaButtons = v))
    fun setMediaMultiPress(v: Boolean) = update(_state.value.copy(mediaMultiPress = v))
    fun setAlbumArt(v: Boolean) = update(_state.value.copy(albumArt = v))
    fun setSmoothSwitch(v: Boolean) = update(_state.value.copy(smoothSwitch = v))
    fun setLoadingAnimation(v: Boolean) = update(_state.value.copy(loadingAnimation = v))
    fun setPauseOnHeadsetDisconnect(v: Boolean) = update(_state.value.copy(pauseOnHeadsetDisconnect = v))
    fun setFadeOnStart(v: Boolean) = update(_state.value.copy(fadeOnStart = v))
    fun setFadeOnSeek(v: Boolean) = update(_state.value.copy(fadeOnSeek = v))
    fun setPreferredAudioLang(v: String) = update(_state.value.copy(preferredAudioLang = v))
    fun setAudioDelayDefault(v: Int) = update(_state.value.copy(audioDelayDefault = v))
    fun setBluetoothDelay(v: Int) = update(_state.value.copy(bluetoothDelay = v))
    fun setAudioPassthrough(v: Boolean) = update(_state.value.copy(audioPassthrough = v))
    fun setSubtitleFolder(v: String) = update(_state.value.copy(subtitleFolder = v))
    fun setDefaultSubSync(v: Int) = update(_state.value.copy(defaultSubSync = v))
    fun setSubBold(v: Boolean) = update(_state.value.copy(subBold = v))
    fun setSubColorHex(v: Long) = update(_state.value.copy(subColorHex = v))
    fun setItalicSlash(v: Boolean) = update(_state.value.copy(italicSlash = v))
    fun setPlayMediaLinks(v: Boolean) = update(_state.value.copy(playMediaLinks = v))
    fun setQuitButton(v: Boolean) = update(_state.value.copy(quitButton = v))
    fun setAllowEditing(v: Boolean) = update(_state.value.copy(allowEditing = v))
    fun setDeleteSubtitlesTogether(v: Boolean) = update(_state.value.copy(deleteSubtitlesTogether = v))
    fun setCacheThumbnails(v: Boolean) = update(_state.value.copy(cacheThumbnails = v))
    fun setLogOnlineSubs(v: Boolean) = update(_state.value.copy(logOnlineSubs = v))
    fun setShadersDefault(v: String) = update(_state.value.copy(shadersDefault = v))
    fun setDeinterlaceDefault(v: Boolean) = update(_state.value.copy(deinterlaceDefault = v))
    fun setDecoderFallback(v: Boolean) = update(_state.value.copy(decoderFallback = v))

    /** Reset every setting to its factory default (General > Reset settings). */
    fun resetAll() {
        prefs?.edit()?.clear()?.apply()
        _state.value = SettingsState()
    }
    fun current(): SettingsState = _state.value
}
