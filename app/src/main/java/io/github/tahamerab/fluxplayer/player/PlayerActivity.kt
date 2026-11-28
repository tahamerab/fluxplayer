package io.github.tahamerab.fluxplayer.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.content.ContentValues
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.BatteryManager
import android.os.Bundle
import android.util.Rational
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.tahamerab.fluxplayer.audio.AudioDsp
import io.github.tahamerab.fluxplayer.data.Bookmark
import io.github.tahamerab.fluxplayer.data.MediaMemory
import io.github.tahamerab.fluxplayer.data.FluxDatabase
import io.github.tahamerab.fluxplayer.settings.FluxSettings
import io.github.tahamerab.fluxplayer.subs.OnlineSubResult
import io.github.tahamerab.fluxplayer.subs.OnlineSubtitles
import io.github.tahamerab.fluxplayer.subs.SubCue
import io.github.tahamerab.fluxplayer.subs.SubtitleTools
import io.github.tahamerab.fluxplayer.tools.AudioExtractor
import io.github.tahamerab.fluxplayer.tools.TrimExporter
import androidx.activity.compose.BackHandler
import io.github.tahamerab.fluxplayer.ui.player.ChaptersSheet
import io.github.tahamerab.fluxplayer.ui.player.DoubleTapRipple
import io.github.tahamerab.fluxplayer.ui.player.KidsLockOverlay
import io.github.tahamerab.fluxplayer.ui.player.PlayerBottomBar
import io.github.tahamerab.fluxplayer.ui.player.PlayerEdgeMeter
import io.github.tahamerab.fluxplayer.ui.player.PlayerQuickToolsStrip
import io.github.tahamerab.fluxplayer.ui.player.ShortcutsChecklist
import io.github.tahamerab.fluxplayer.ui.player.quickToolIcon
import io.github.tahamerab.fluxplayer.ui.player.quickToolLabel
import io.github.tahamerab.fluxplayer.ui.player.QUICK_TOOL_ORDER
import io.github.tahamerab.fluxplayer.ui.player.QuickTool
import io.github.tahamerab.fluxplayer.ui.player.PlayerDrawer
import io.github.tahamerab.fluxplayer.MainActivity
import io.github.tahamerab.fluxplayer.ui.player.PlayerTopBar
import io.github.tahamerab.fluxplayer.ui.player.SeekHud
import io.github.tahamerab.fluxplayer.ui.player.VolumeSplit
import io.github.tahamerab.fluxplayer.ui.player.AudioEqualizerSheet
import io.github.tahamerab.fluxplayer.ui.player.OnlineSubtitleSheet
import io.github.tahamerab.fluxplayer.ui.player.SubtitleBandGestures
import io.github.tahamerab.fluxplayer.ui.player.SubtitleStyleSheet
import io.github.tahamerab.fluxplayer.ui.player.SubtitleSyncOverlay
import io.github.tahamerab.fluxplayer.subs.SubtitleMemory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** MX Player blue — the accent of the whole player UI. */
val MxBlue = Color(0xFF2196F3)
val MxBlueLight = Color(0xFF4FC3F7)

class PlayerActivity : ComponentActivity() {
    private val inPip = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        FluxSettings.init(this)
        val viewData = intent.dataString?.takeIf {
            FluxSettings.current().playMediaLinks && intent.action == android.content.Intent.ACTION_VIEW
        }
        val source = intent.getStringExtra(EXTRA_SOURCE) ?: viewData ?: run { finish(); return }
        val isPrivate = intent.getBooleanExtra(EXTRA_PRIVATE, false)
        val title = intent.getStringExtra(EXTRA_TITLE)
            ?: viewData?.substringAfterLast('/')?.substringBefore('?')?.ifBlank { null } ?: "FluxPlayer"
        val mediaKey = intent.getStringExtra(EXTRA_KEY) ?: source
        val startMs = intent.getLongExtra(EXTRA_START_MS, 0)
        val ua = intent.getStringExtra(EXTRA_UA)?.takeIf { it.isNotBlank() }
        val headers = intent.getStringExtra(EXTRA_HEADERS)?.lines()?.filter { it.isNotBlank() } ?: emptyList()
        PlayerController.play(this, source, title, mediaKey, startMs, ua, headers, isPrivate)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color(0xFF101010), primary = MxBlue)) {
                PlayerScreen(title = title, mediaKey = mediaKey, inPip = inPip.value,
                    onEnterPip = { enterPip() },
                    onBack = { if (!FluxSettings.current().backgroundPlay) PlayerController.stopPlaybackNow(); finish() },
                    onFinish = { if (!FluxSettings.current().backgroundPlay) PlayerController.stopPlaybackNow(); finish() })
            }
        }
    }

    private fun enterPip() {
        val st = PlayerController.engine().state.value
        val w = if (st.videoWidth > 0) st.videoWidth else 16
        val h = if (st.videoHeight > 0) st.videoHeight else 9
        runCatching {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder().setAspectRatio(Rational(w.coerceIn(1, 238), h.coerceIn(1, 238))).build()
            )
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip.value = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val st = PlayerController.engine().state.value
        if (!st.paused && st.fileLoaded) enterPip()
    }

    companion object {
        const val EXTRA_SOURCE = "extra_source"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_KEY = "extra_key"
        const val EXTRA_START_MS = "extra_start_ms"
        const val EXTRA_UA = "extra_ua"
        const val EXTRA_HEADERS = "extra_headers"
        const val EXTRA_PRIVATE = "extra_private"

        fun intent(context: Context, source: String, title: String, mediaKey: String, startMs: Long = 0,
                   userAgent: String? = null, headers: List<String> = emptyList(), isPrivate: Boolean = false): Intent =
            Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_SOURCE, source)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_KEY, mediaKey)
                putExtra(EXTRA_START_MS, startMs)
                if (isPrivate) putExtra(EXTRA_PRIVATE, true)
                if (!userAgent.isNullOrBlank()) putExtra(EXTRA_UA, userAgent)
                if (headers.isNotEmpty()) putExtra(EXTRA_HEADERS, headers.joinToString("\n"))
            }
    }
}

private enum class Sheet { NONE, TRACKS, SPEED, AUDIO, MORE, BOOKMARKS, TRIM, MENU, QUEUE, CHAPTERS, STYLE }

private data class MeterState(val isVolume: Boolean, val percent: Int, val fraction: Float, val boost: Boolean)

private fun fmt(sec: Double): String {
    if (sec.isNaN() || sec < 0) return "0:00"
    val t = sec.toInt()
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** MX-style seek bar: thin track, buffered layer, blue played layer, round thumb; drag or tap to seek. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerScreen(title: String, mediaKey: String, inPip: Boolean, onEnterPip: () -> Unit, onBack: () -> Unit, onFinish: () -> Unit) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val engine = remember { PlayerController.engine() }
    val state by engine.state.collectAsState()
    val scope = rememberCoroutineScope()
    val dao = remember { FluxDatabase.get(context).dao() }
    val settings = remember { FluxSettings.current() }
    val liveSettings by FluxSettings.state.collectAsState()
    var showDrawer by remember { mutableStateOf(false) }
    var showShortcutsSheet by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<String?>(null) }

    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    var pillText by remember { mutableStateOf<String?>(null) }
    var seekPreview by remember { mutableStateOf<Double?>(null) }
    var transcript by remember { mutableStateOf<List<SubCue>>(emptyList()) }
    var showTranscript by remember { mutableStateOf(false) }
    var nightMode by remember { mutableStateOf(false) }
    var eqPreset by remember { mutableStateOf("Flat") }
    var eqCustom by remember { mutableStateOf<List<Int>?>(null) }
    var bassBoost by remember { mutableStateOf(FluxSettings.current().bassBoost) }
    var virtualizer by remember { mutableStateOf(FluxSettings.current().virtualizer) }
    var showSyncOverlay by remember { mutableStateOf(false) }
    var abA by remember { mutableStateOf<Double?>(null) }
    var abB by remember { mutableStateOf<Double?>(null) }
    var baseSpeed by remember { mutableStateOf(1.0) }
    var boosting by remember { mutableStateOf(false) }
    var showRemaining by remember { mutableStateOf(FluxSettings.current().showRemainingTime) }
    var sleepMin by remember { mutableStateOf(0) }
    var repeatMode by remember { mutableStateOf(PlayerController.repeatMode) }
    var resumePrompt by remember { mutableStateOf<Long?>(null) }
    var clockText by remember { mutableStateOf("") }
    var batteryPct by remember { mutableStateOf(-1) }
    var flashPaused by remember { mutableStateOf<Boolean?>(null) }
    var decoderMode by remember { mutableStateOf(FluxSettings.current().decoderMode) }
    var hwdecShown by remember { mutableStateOf(PlayerController.currentHwdec) }
    var aspectMode by remember { mutableStateOf("fit") }
    var lockMode by remember { mutableStateOf(FluxSettings.current().lockMode) }
    var showLockChooser by remember { mutableStateOf(false) }
    var meter by remember { mutableStateOf<MeterState?>(null) }
    var brightnessManual by remember { mutableStateOf(false) }
    var zoomLog2 by remember { mutableStateOf(0.0) }
    var panX by remember { mutableStateOf(0.0) }
    var panY by remember { mutableStateOf(0.0) }
    var rippleSide by remember { mutableStateOf(0) }
    var rippleTotal by remember { mutableStateOf(0) }
    var rippleTick by remember { mutableStateOf(0) }
    var dtSide by remember { mutableStateOf(0) }
    var dtAt by remember { mutableStateOf(0L) }
    var dtTotal by remember { mutableStateOf(0) }
    var quickOpen by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var rotateMode by remember { mutableStateOf(0) }

    val bookmarks by dao.bookmarksFlow(mediaKey).collectAsState(initial = emptyList())

    LaunchedEffect(Unit) {
        if (settings.resumeMode == "ask") {
            val entry = dao.historyFor(mediaKey)
            if (entry != null && entry.positionMs > 5_000 && entry.durationMs > 0 &&
                entry.positionMs < entry.durationMs - 10_000 && state.timePosSec < 2.0) {
                resumePrompt = entry.positionMs
            }
        }
    }
    LaunchedEffect(Unit) {
        val bm = context.getSystemService(BatteryManager::class.java)
        while (true) {
            clockText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            batteryPct = runCatching { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }.getOrDefault(-1)
            delay(20_000)
        }
    }
    LaunchedEffect(sleepMin) {
        if (sleepMin > 0) {
            delay(sleepMin * 60_000L)
            engine.setPaused(true)
            Toast.makeText(context, "Sleep timer — playback stopped", Toast.LENGTH_SHORT).show()
            onFinish()
        }
    }
    LaunchedEffect(controlsVisible, state.paused) {
        if (controlsVisible && !state.paused && sheet == Sheet.NONE && !showDrawer) { delay((liveSettings.autoHideSec * 1000).toLong()); controlsVisible = false }
    }
    LaunchedEffect(pillText) { if (pillText != null) { delay(750); pillText = null } }
    LaunchedEffect(meter) { if (meter != null) { delay(850); meter = null } }

    // Part A: Display > Screen orientation default.
    LaunchedEffect(liveSettings.playerOrientation, state.videoWidth) {
        when (liveSettings.playerOrientation) {
            "landscape" -> activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "portrait" -> activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "video" -> if (state.videoWidth > 0) {
                activity.requestedOrientation = if (state.videoWidth >= state.videoHeight)
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    // Part A: Display > Full screen (auto = follow the interface visibility).
    LaunchedEffect(liveSettings.fullscreenMode, controlsVisible) {
        val controller = androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        val types = androidx.core.view.WindowInsetsCompat.Type.systemBars()
        when (liveSettings.fullscreenMode) {
            "on" -> controller.hide(types)
            "off" -> controller.show(types)
            else -> if (controlsVisible) controller.show(types) else controller.hide(types)
        }
    }

    // Part A: Navigation > Back to list when the last queued video ends.
    LaunchedEffect(state.eofReached) {
        if (state.eofReached && liveSettings.backToListOnEnd &&
            PlayerController.queueIndex >= PlayerController.queue.size - 1
        ) {
            delay(700)
            onFinish()
        }
    }
    LaunchedEffect(rippleTick) { if (rippleTick > 0) { val t = rippleTick; delay(700); if (rippleTick == t) rippleTick = 0 } }
    LaunchedEffect(Unit) {
        PlayerController.onDecoderEvent = { msg ->
            pillText = msg
            hwdecShown = PlayerController.currentHwdec
        }
    }
    BackHandler(enabled = locked) { /* locked: Back is blocked (Kids Lock & standard lock) */ }
    // MX-style center flash when play/pause toggles
    var firstState by remember { mutableStateOf(true) }
    LaunchedEffect(state.paused) {
        if (firstState) { firstState = false; return@LaunchedEffect }
        flashPaused = state.paused
        delay(450)
        flashPaused = null
    }

    fun materialize(uri: Uri, prefix: String): String? = runCatching {
        val f = File(context.cacheDir, "${prefix}_${abs(uri.hashCode())}")
        context.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
        f.absolutePath
    }.getOrNull()

    fun italicSlashProcessed(path: String): String {
        if (!FluxSettings.current().italicSlash) return path
        return runCatching {
            val src = File(path)
            val out = File(context.cacheDir, "ital_" + src.name)
            out.writeText(
                src.readText().lines().joinToString("\n") { line ->
                    val t = line.trim()
                    if (t.length > 2 && t.startsWith("/") && t.endsWith("/")) "<i>" + t.removePrefix("/").removeSuffix("/") + "</i>" else line
                }
            )
            out.absolutePath
        }.getOrDefault(path)
    }
    val subPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) materialize(uri, "sub")?.let { path ->
            val finalPath = italicSlashProcessed(path)
            engine.addSubFile(finalPath)
            transcript = SubtitleTools.parse(File(finalPath))
            pillText = "Subtitle loaded"
        }
    }
    val shaderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) materialize(uri, "shader")?.let { path -> engine.setShaders(listOf(path)); pillText = "Shader applied" }
    }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (PlayerController.queue.size > 1) PlayerController.playNext(manual = true) else onFinish()
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) materialize(uri, "audio")?.let { engine.addAudioFile(it) }
    }

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val name = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "custom.ttf"
                val dir = File(context.filesDir, "sub-fonts").apply { mkdirs() }
                val out = File(dir, name)
                context.contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
                engine.setSubFontsDir(dir.absolutePath)
                val base = name.substringBeforeLast('.')
                engine.setSubFont(base)
                FluxSettings.setCustomSubFont(name)
                FluxSettings.setSubFont(base)
                Toast.makeText(context, "Font installed: $name", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Apply the persisted Phase 3 subtitle style + auto-load a remembered online subtitle.
    LaunchedEffect(Unit) {
        val st = FluxSettings.current()
        engine.setSubFont(st.subFont)
        if (st.customSubFont.isNotBlank()) {
            val dir = File(context.filesDir, "sub-fonts")
            if (dir.exists()) engine.setSubFontsDir(dir.absolutePath)
        }
        engine.setSubItalic(st.subItalic)
        engine.setSubShadowOffset(st.subShadow.toDouble())
        engine.setSubAlignX(st.subAlignX)
        engine.setSubAlignY(st.subAlignY)
        engine.setSubAssOverride(st.subAssOverride)
        engine.setSubCodepage(st.subCodepage)
        if (st.subBgEnabled) {
            val a = (st.subBgOpacity * 255).toInt().coerceIn(0, 255)
            engine.setSubBackColor("0x%02x000000".format(a))
        }
        delay(900)
        SubtitleMemory.pathFor(context, mediaKey)?.let { engine.addSubFile(italicSlashProcessed(it)) }
        // ---- Part B: subtitle/audio defaults, speed, deinterlace, shaders ----
        engine.setSubBold(st.subBold)
        engine.setSubColor("#%08X".format(st.subColorHex))
        if (st.defaultSubSync != 0) engine.setSubDelay(st.defaultSubSync / 1000.0)
        var totalAudioDelay = st.audioDelayDefault
        if (st.bluetoothDelay != 0) {
            val am = context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
            val btActive = am?.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)?.any {
                it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            } == true
            if (btActive) totalAudioDelay += st.bluetoothDelay
        }
        if (totalAudioDelay != 0) engine.setAudioDelay(totalAudioDelay / 1000.0)
        if (st.defaultPlaybackSpeed != 1.0f) engine.setSpeed(st.defaultPlaybackSpeed.toDouble())
        if (st.deinterlaceDefault) engine.setDeinterlace(true)
        if (st.shadersDefault.isNotBlank() && File(st.shadersDefault).exists()) {
            engine.setShaders(listOf(st.shadersDefault))
        }
        if (st.subtitleFolder.isNotBlank()) {
            val base = PlayerController.currentSource.substringAfterLast('/').substringBeforeLast('.')
            if (base.isNotBlank()) {
                File(st.subtitleFolder).listFiles()?.firstOrNull {
                    it.isFile && it.nameWithoutExtension == base &&
                        it.extension.lowercase() in setOf("srt", "ass", "ssa", "vtt")
                }?.let { engine.addSubFile(it.absolutePath) }
            }
        }
        // ---- Part B: remembered selections / preferred audio language ----
        if (!PlayerController.currentPrivate) {
            delay(500)
            val mem = if (st.rememberSelections) dao.mediaMemory(mediaKey) else null
            if (mem != null) {
                if (mem.audioTrack >= 0) engine.setAudioTrack(mem.audioTrack)
                if (mem.subTrack >= 0) engine.setSubTrack(mem.subTrack)
                else if (mem.subTrack == -2) engine.setSubTrack(null)
                if (mem.decoder.isNotBlank() && mem.decoder != decoderMode) {
                    decoderMode = mem.decoder
                    PlayerController.switchDecoder(mem.decoder)
                    hwdecShown = PlayerController.currentHwdec
                }
            } else if (st.preferredAudioLang != "auto") {
                engine.tracks().firstOrNull {
                    it.type == "audio" && (it.lang ?: "").startsWith(st.preferredAudioLang)
                }?.let { engine.setAudioTrack(it.id) }
            }
        }
    }

    fun applyDsp() {
        val st = FluxSettings.current()
        val on = st.eqEnabled
        engine.setAudioFilters(
            AudioDsp.buildChain(
                nightMode = nightMode,
                presetName = if (on) eqPreset else "Flat",
                bassBoost = if (on) bassBoost else 0,
                virtualizer = if (on) virtualizer else 0,
                customGains = if (on) eqCustom else null,
                reverb = if (on) st.reverb else 0
            )
        )
    }

    // Part A: re-apply DSP when the drawer's EQ master switch / reverb changes.
    LaunchedEffect(liveSettings.eqEnabled, liveSettings.reverb) { applyDsp() }

    fun cycleDecoder() {
        decoderMode = when (decoderMode) { "hwplus" -> "hw"; "hw" -> "sw"; else -> "hwplus" }
        FluxSettings.setDecoderMode(decoderMode)
        saveTrackMemory(context, scope, mediaKey, decoder = decoderMode)
        PlayerController.switchDecoder(decoderMode)
        hwdecShown = PlayerController.currentHwdec
    }

    fun cycleAspect() {
        val modes = listOf("fit", "stretch", "crop", "original", "16:9", "4:3")
        aspectMode = modes[(modes.indexOf(aspectMode) + 1) % modes.size]
        // Reset per-mode side effects first, then apply the chosen mode (MX behaviour).
        engine.setUnscaled(false)
        engine.setKeepAspect(true)
        engine.setPanscan(0.0)
        engine.setAspectOverride("-1")
        when (aspectMode) {
            "stretch" -> engine.setKeepAspect(false)
            "crop" -> engine.setPanscan(1.0)
            "original" -> engine.setUnscaled(true)
            "16:9", "4:3" -> engine.setAspectOverride(aspectMode)
        }
        pillText = "Aspect: " + when (aspectMode) {
            "fit" -> "Fit to Screen"; "stretch" -> "Stretch"; "crop" -> "Crop (Fill)"
            "original" -> "100% (Original)"; else -> aspectMode
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Part B: loading animation (Settings > Player) while the file opens.
        if (!state.fileLoaded && liveSettings.loadingAnimation) {
            CircularProgressIndicator(
                color = MxBlue,
                modifier = Modifier.align(Alignment.Center).size(52.dp)
            )
        }
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : android.view.SurfaceHolder.Callback {
                        override fun surfaceCreated(h: android.view.SurfaceHolder) { PlayerController.attachSurface(h.surface) }
                        override fun surfaceChanged(h: android.view.SurfaceHolder, f: Int, w: Int, ht: Int) {}
                        override fun surfaceDestroyed(h: android.view.SurfaceHolder) { PlayerController.detachSurface() }
                    })
                }
            },
            modifier = Modifier.fillMaxSize()
        )

    val speedLabelText = "${state.speed}".trimEnd('0').trimEnd('.') + "X"
    val quickTools = QUICK_TOOL_ORDER.map { id ->
        QuickTool(
            id = id, label = quickToolLabel(id), icon = quickToolIcon(id, muted),
            active = when (id) {
                "night" -> nightMode
                "mute" -> muted
                "loop" -> repeatMode == PlayerController.RepeatMode.ALL || repeatMode == PlayerController.RepeatMode.ONE
                "shuffle" -> repeatMode == PlayerController.RepeatMode.SHUFFLE
                "rotation" -> rotateMode != 0
                "sleep" -> sleepMin > 0
                else -> false
            }
        )
    }
    fun runScreenshot() {
        val dir = File(context.getExternalFilesDir(null), "FluxShots").apply { mkdirs() }
        val path = File(dir, "shot_${System.currentTimeMillis()}.png").absolutePath
        engine.screenshotToFile(path, true)
        Toast.makeText(context, "Frame saved: $path", Toast.LENGTH_SHORT).show()
    }
    val onQuickTool: (String) -> Unit = { id ->
        when (id) {
            "background" -> onBack()
            "pip" -> onEnterPip()
            "equalizer" -> sheet = Sheet.AUDIO
            "speed" -> sheet = Sheet.SPEED
            "sleep" -> {
                sleepMin = when (sleepMin) { 0 -> 15; 15 -> 30; 30 -> 60; 60 -> 90; else -> 0 }
                pillText = if (sleepMin == 0) "Sleep timer off" else "Sleep in $sleepMin min"
            }
            "ab" -> sheet = Sheet.TRIM
            "loop" -> {
                repeatMode = when (repeatMode) {
                    PlayerController.RepeatMode.OFF -> PlayerController.RepeatMode.ALL
                    PlayerController.RepeatMode.ALL -> PlayerController.RepeatMode.ONE
                    else -> PlayerController.RepeatMode.OFF
                }
                PlayerController.repeatMode = repeatMode
                pillText = "Loop: $repeatMode"
            }
            "shuffle" -> {
                repeatMode = if (repeatMode == PlayerController.RepeatMode.SHUFFLE)
                    PlayerController.RepeatMode.OFF else PlayerController.RepeatMode.SHUFFLE
                PlayerController.repeatMode = repeatMode
                pillText = if (repeatMode == PlayerController.RepeatMode.SHUFFLE) "Shuffle on" else "Shuffle off"
            }
            "night" -> { nightMode = !nightMode; applyDsp() }
            "mute" -> { muted = !muted; engine.setMuted(muted) }
            "screenshot" -> runScreenshot()
            "rotation" -> {
                rotateMode = (rotateMode + 1) % 4
                activity.requestedOrientation = when (rotateMode) {
                    1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    2 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    3 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                    else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                pillText = listOf("Rotation: Auto", "Landscape", "Portrait", "Reverse landscape")[rotateMode]
            }
        }
    }

        if (!inPip) {
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(locked) {
                        detectTapGestures(
                            onTap = {
                                if (!locked) {
                                    if (FluxSettings.current().tapAction == "playpause") engine.togglePause()
                                    else controlsVisible = !controlsVisible
                                } else if (FluxSettings.current().lockTouchHint) {
                                    pillText = "Locked \u2014 use the padlock to unlock"
                                }
                            },
                            onDoubleTap = { offset ->
                                if (locked) return@detectTapGestures
                                val third = size.width / 3f
                                val step = FluxSettings.current().seekSeconds
                                val now = System.currentTimeMillis()
                                val sidesEnabled = FluxSettings.current().gestureDoubleTapSeek
                                when {
                                    offset.x < third && sidesEnabled -> {
                                        if (dtSide == -1 && now - dtAt < 900) dtTotal += step else dtTotal = step
                                        dtSide = -1; dtAt = now
                                        engine.seekRelative(-step.toDouble())
                                        rippleSide = -1; rippleTotal = dtTotal; rippleTick++
                                    }
                                    offset.x > third * 2 && sidesEnabled -> {
                                        if (dtSide == 1 && now - dtAt < 900) dtTotal += step else dtTotal = step
                                        dtSide = 1; dtAt = now
                                        engine.seekRelative(step.toDouble())
                                        rippleSide = 1; rippleTotal = dtTotal; rippleTick++
                                    }
                                    else -> if (FluxSettings.current().doubleTapCenterPlayPause) engine.togglePause()
                                }
                            }
                        )
                    }
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
                        var totalDx = 0f; var totalDy = 0f; var mode = 0
                        var dragStartY = 0f
                        var startBrightness = 0.5f; var startVolumePercent = 100f
                        detectDragGestures(
                            onDragStart = { startPos ->
                                dragStartY = startPos.y
                                totalDx = 0f; totalDy = 0f; mode = 0
                                startBrightness = when {
                                    activity.window.attributes.screenBrightness >= 0 -> activity.window.attributes.screenBrightness
                                    FluxSettings.current().followSystemBrightness -> VolumeSplit.systemBrightnessRatio(context)
                                    else -> 0.5f
                                }
                                startVolumePercent = VolumeSplit.currentPercent(context, state.volume)
                                controlsVisible = true
                            },
                            onDrag = { change, drag ->
                                change.consume()
                                totalDx += drag.x; totalDy += drag.y
                                if (mode == 0 && (abs(totalDx) > 24 || abs(totalDy) > 24)) {
                                    mode = when {
                                        // Drags starting in the subtitle band belong to the subtitle gestures.
                                        FluxSettings.current().subGestures &&
                                            dragStartY > size.height * 0.70f && dragStartY < size.height * 0.90f -> 4
                                        abs(totalDx) > abs(totalDy) -> 1
                                        change.position.x < size.width / 2 -> 2
                                        else -> 3
                                    }
                                }
                                when (mode) {
                                    1 -> {
                                        if (FluxSettings.current().gestureSeek) {
                                            val delta = (totalDx / size.width) * state.durationSec.coerceAtLeast(0.0) * 0.75 *
                                                FluxSettings.current().seekSensitivity.toDouble()
                                            seekPreview = (state.timePosSec + delta).coerceIn(0.0, state.durationSec)
                                        }
                                    }
                                    2 -> if (FluxSettings.current().gestureBrightness) {
                                        val b = (startBrightness - totalDy / size.height).coerceIn(0.02f, 1f)
                                        val lp = activity.window.attributes; lp.screenBrightness = b
                                        activity.window.attributes = lp
                                        brightnessManual = true
                                        meter = MeterState(isVolume = false, percent = (b * 100).toInt(), fraction = b, boost = false)
                                    }
                                    3 -> if (FluxSettings.current().gestureVolume) {
                                        val boostOn = FluxSettings.current().volumeBoost
                                        val cap = if (boostOn) 200f else 100f
                                        val pct = (startVolumePercent - (totalDy / size.height) * 200f).coerceIn(0f, cap)
                                        VolumeSplit.apply(context, engine, pct, boostOn)
                                        meter = MeterState(isVolume = true, percent = pct.toInt(), fraction = pct / cap, boost = pct > 100f)
                                    }
                                }
                            },
                            onDragEnd = { if (mode == 1) seekPreview?.let { engine.seekAbsolute(it, FluxSettings.current().fastSeek) }; seekPreview = null; mode = 0 },
                            onDragCancel = { seekPreview = null; mode = 0 }
                        )
                    }
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
                        if (!FluxSettings.current().gestureSpeed) return@pointerInput
                        awaitPointerEventScope {
                            while (true) {
                                val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDown() } ?: continue
                                var boosted = false
                                val deadline = System.currentTimeMillis() + 450
                                var up = false
                                while (!up) {
                                    val ev = withTimeoutOrNull(60) { awaitPointerEvent(PointerEventPass.Initial) }
                                    if (ev == null) {
                                        if (!boosted && System.currentTimeMillis() > deadline) {
                                            baseSpeed = state.speed; engine.setSpeed(2.0); boosting = true; boosted = true
                                        }
                                        continue
                                    }
                                    if (ev.changes.any { it.id == down.id && it.changedToUp() }) up = true
                                }
                                if (boosted) { engine.setSpeed(baseSpeed); boosting = false }
                            }
                        }
                    }
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
                        var subScale = 1.0
                        detectTransformGestures { centroid, pan, gestureZoom, _ ->
                            if (gestureZoom != 1f) {
                                if (centroid.y > size.height * 0.66f) {
                                    if (FluxSettings.current().subPinchScale) {
                                        subScale = (subScale * gestureZoom).coerceIn(0.5, 2.5)
                                        engine.setSubScale(subScale)
                                        pillText = "Subtitle size ${(subScale * 100).toInt()}%"
                                    }
                                } else if (FluxSettings.current().gestureZoom) {
                                    zoomLog2 = (zoomLog2 + kotlin.math.log2(gestureZoom.toDouble())).coerceIn(-2.0, 2.0)
                                    engine.setVideoZoom(zoomLog2)
                                    pillText = "Zoom ${(Math.pow(2.0, zoomLog2) * 100).toInt()}%"
                                }
                            }
                            if ((pan.x != 0f || pan.y != 0f) && zoomLog2 > 0.01 && FluxSettings.current().gestureZoom) {
                                panX = (panX + pan.x / size.width).coerceIn(-1.0, 1.0)
                                panY = (panY + pan.y / size.height).coerceIn(-1.0, 1.0)
                                engine.setVideoPan(panX, panY)
                            }
                        }
                    }
            )

            // MX gesture pill (short text hints)
            pillText?.let { text ->
                Box(
                    Modifier.align(Alignment.TopCenter).padding(top = 70.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(8.dp)).padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(text, color = Color.White, style = MaterialTheme.typography.titleSmall)
                }
            }
            // MX floating pill meters on the OPPOSITE side of the dragging thumb:
            // brightness (left-half drag) -> right side; volume (right-half drag) -> left side.
            meter?.let { m ->
                PlayerEdgeMeter(
                    icon = if (m.isVolume) Icons.Filled.VolumeUp else Icons.Filled.BrightnessHigh,
                    percent = m.percent, fraction = m.fraction, boost = m.boost,
                    modifier = Modifier.align(if (m.isVolume) Alignment.CenterStart else Alignment.CenterEnd).padding(16.dp)
                )
            }
            // MX double-tap ripples with stacked seconds
            if (rippleTick > 0) {
                DoubleTapRipple(
                    side = rippleSide, totalSeconds = rippleTotal, tick = rippleTick,
                    modifier = Modifier.align(if (rippleSide < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 26.dp)
                )
            }
            // Frame-accurate scrub HUD: target [+delta] + chapter title
            if (!locked && FluxSettings.current().subGestures) {
                SubtitleBandGestures(
                    engine = engine,
                    onHud = { pillText = it },
                    hSeekEnabled = liveSettings.subHSeek,
                    pinchEnabled = liveSettings.subPinchScale,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 118.dp).fillMaxWidth().height(92.dp)
                )
            }
            if (showSyncOverlay && !locked) {
                SubtitleSyncOverlay(
                    engine = engine,
                    onClose = { showSyncOverlay = false },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 56.dp)
                )
            }
            seekPreview?.let { target ->
                val chapterTitle = state.chapters.lastOrNull { it.timeSec <= target }?.title
                SeekHud(
                    targetSec = target, deltaSec = target - state.timePosSec, chapterTitle = chapterTitle,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            // Quick zoom reset while zoomed in
            if (zoomLog2 > 0.01 && !locked) {
                TextButton(
                    onClick = { zoomLog2 = 0.0; panX = 0.0; panY = 0.0; engine.setVideoZoom(0.0); engine.setVideoPan(0.0, 0.0) },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 120.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(16.dp))
                ) { Text("Reset Zoom", color = Color.White) }
            }
            if (boosting) {
                Text("2.0x »", color = MxBlueLight, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 110.dp))
            }
            // MX center flash on play/pause
            flashPaused?.let { paused ->
                Box(Modifier.align(Alignment.Center).size(84.dp).clip(CircleShape).background(Color(0x66000000)),
                    contentAlignment = Alignment.Center) {
                    Icon(if (paused) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(52.dp))
                }
            }
            if (state.currentSubText.isNotBlank()) {
                Text(state.currentSubText, color = Color(0xFFFFEB3B), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 120.dp).background(Color(0x80000000)).padding(6.dp))
            }

            if (locked && lockMode == "kids") {
                KidsLockOverlay(
                    effectsEnabled = FluxSettings.current().kidsTouchEffects,
                    onUnlock = { locked = false }
                )
            } else if (locked) {
                // Standard lock: small padlock bottom-left
                IconButton(
                    onClick = { locked = false },
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 96.dp)
                        .background(Color(0x66000000), CircleShape)
                ) { Icon(Icons.Filled.Lock, "Unlock", tint = Color.White) }
            } else if (controlsVisible) {
                Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                    PlayerTopBar(
                        title = title,
                        clockText = if (liveSettings.showClockBattery) clockText else "",
                        batteryPct = if (liveSettings.showClockBattery) batteryPct else -1,
                        decoderLabel = PlayerController.hwdecLabel(hwdecShown),
                        landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
                            android.content.res.Configuration.ORIENTATION_LANDSCAPE,
                        onBack = onBack,
                        onDecoder = { cycleDecoder() },
                        onAudio = { sheet = Sheet.TRACKS },
                        onSubtitles = { sheet = Sheet.TRACKS },
                        onMenu = { showDrawer = true }
                    )
                    PlayerQuickToolsStrip(
                        tools = quickTools,
                        selectedIds = liveSettings.quickShortcuts,
                        speedLabel = speedLabelText,
                        onTool = onQuickTool,
                        onCustomise = { showShortcutsSheet = true }
                    )
                }
                Column(Modifier.align(Alignment.BottomCenter)) {
                    PlayerBottomBar(
                        timePosSec = state.timePosSec, durationSec = state.durationSec,
                        bufferedSec = state.bufferedSec, chapters = state.chapters,
                        paused = state.paused, showRemaining = showRemaining,
                        onSeek = { engine.seekAbsolute(it, liveSettings.fastSeek) },
                        onToggleRemaining = {
                            showRemaining = !showRemaining
                            FluxSettings.setShowRemainingTime(showRemaining)
                        },
                        onLock = { locked = true; controlsVisible = false },
                        onLockLongPress = { showLockChooser = true },
                        onPrev = { PlayerController.playPrevious() },
                        onPlayPause = { engine.togglePause() },
                        onNext = { PlayerController.playNext(manual = true) },
                        onAspect = { cycleAspect() },
                        onRotate = {
                            activity.requestedOrientation =
                                if (activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        },
                        onToggleQuickTools = { quickOpen = !quickOpen },
                        onPip = onEnterPip,
                        seekBelow = liveSettings.seekBelowButtons,
                        seekStyle = liveSettings.seekStyle,
                        showElapsed = liveSettings.showElapsed
                    )
                }
            }

            if (showTranscript) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 260.dp)
                        .padding(bottom = 118.dp).background(Color(0xE6000000)).padding(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Transcript", color = MxBlueLight, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { engine.subSeek(-1) }) { Text("⏮ Prev line") }
                        TextButton(onClick = { engine.subSeek(1) }) { Text("Next line ⏭") }
                    }
                    if (transcript.isEmpty()) {
                        Text("Load an external .srt/.vtt subtitle — or download one online from the Tracks menu — to browse its lines here. Prev/Next line works with any subtitle track.",
                            color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(Modifier.heightIn(max = 220.dp)) {
                            items(transcript) { cue ->
                                val active = state.timePosSec * 1000 >= cue.startMs && state.timePosSec * 1000 < cue.endMs
                                TextButton(onClick = { engine.seekAbsolute(cue.startMs / 1000.0) }) {
                                    Text("${fmt(cue.startMs / 1000.0)}  ${cue.text.replace("\n", " ")}",
                                        color = if (active) Color(0xFFFFEB3B) else Color.White, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    resumePrompt?.let { posMs ->
        AlertDialog(
            onDismissRequest = { resumePrompt = null },
            title = { Text("Resume playback?") },
            text = { Text("You left this video at ${fmt(posMs / 1000.0)}. Resume from there, or start over?") },
            confirmButton = { TextButton(onClick = { engine.seekAbsolute(posMs / 1000.0); resumePrompt = null }) { Text("Resume") } },
            dismissButton = { TextButton(onClick = { resumePrompt = null }) { Text("Start over") } }
        )
    }

    if (showLockChooser) {
        AlertDialog(
            onDismissRequest = { showLockChooser = false },
            title = { Text("Lock type") },
            text = {
                Column {
                    TextButton(onClick = {
                        lockMode = "standard"; FluxSettings.setLockMode("standard")
                        locked = true; controlsVisible = false; showLockChooser = false
                    }) { Text("Standard Lock — unlock with the padlock button") }
                    TextButton(onClick = {
                        lockMode = "kids"; FluxSettings.setLockMode("kids")
                        locked = true; controlsVisible = false; showLockChooser = false
                    }) { Text("Kids Lock — unlock by tapping the 4 corners in order") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showLockChooser = false }) { Text("Cancel") } }
        )
    }

    // Part A: translucent MX side drawer (opened from the \u22EE menu).
    val currentItem = PlayerController.queue.getOrNull(PlayerController.queueIndex)
    val currentSource = currentItem?.source ?: ""
    val currentTitle = currentItem?.title ?: title
    PlayerDrawer(
        visible = showDrawer,
        landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE,
        title = currentTitle,
        source = currentSource,
        aspectLabel = aspectMode,
        speedLabel = "${state.speed}".trimEnd('0').trimEnd('.') + "X",
        eqPreset = eqPreset, eqCustom = eqCustom,
        bassBoost = bassBoost, virtualizer = virtualizer, nightMode = nightMode,
        onPreset = { eqPreset = it; eqCustom = null; applyDsp() },
        onCustom = { eqCustom = it; applyDsp() },
        onBass = { bassBoost = it; FluxSettings.setBassBoost(it); applyDsp() },
        onVirtualizer = { virtualizer = it; FluxSettings.setVirtualizer(it); applyDsp() },
        onNight = { nightMode = it; applyDsp() },
        onAspect = { cycleAspect() },
        onSpeed = { sheet = Sheet.SPEED },
        onAudio = { sheet = Sheet.TRACKS },
        onSubtitles = { sheet = Sheet.TRACKS },
        onBackground = { onBack() },
        onScreenshot = {
            val dir = File(context.getExternalFilesDir(null), "FluxShots").apply { mkdirs() }
            val path = File(dir, "shot_${System.currentTimeMillis()}.png").absolutePath
            engine.screenshotToFile(path, true)
            Toast.makeText(context, "Frame saved: $path", Toast.LENGTH_SHORT).show()
        },
        onShare = {
            val uri = runCatching { Uri.parse(currentSource) }.getOrNull()
            if (uri != null && currentSource.startsWith("content://")) {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "video/*"; putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(share, "Share video"))
            } else Toast.makeText(context, "Sharing works for local library videos", Toast.LENGTH_SHORT).show()
        },
        onExtractAudio = {
            scope.launch {
                val srcPath = when {
                    currentSource.startsWith("/") && File(currentSource).exists() -> currentSource
                    currentSource.startsWith("file://") -> Uri.parse(currentSource).path
                    currentSource.startsWith("content://") -> {
                        val tmp = File(context.cacheDir, "drawer_extract_src")
                        runCatching {
                            context.contentResolver.openInputStream(Uri.parse(currentSource))?.use { input ->
                                tmp.outputStream().use { input.copyTo(it) }
                            }
                        }.isSuccess && tmp.exists() && tmp.length() > 0
                        if (tmp.exists() && tmp.length() > 0) tmp.absolutePath else null
                    }
                    else -> null
                }
                if (srcPath == null) {
                    Toast.makeText(context, "Extraction needs a local file", Toast.LENGTH_LONG).show()
                } else {
                    val out = io.github.tahamerab.fluxplayer.tools.AudioExtractor.extract(context, srcPath, currentTitle)
                    Toast.makeText(context, if (out != null) "Audio saved to Music/FluxPlayer" else "Extraction failed", Toast.LENGTH_LONG).show()
                }
            }
        },
        onTrim = { sheet = Sheet.TRIM },
        onChapters = { sheet = Sheet.CHAPTERS },
        onLock = { locked = true; controlsVisible = false },
        onDelete = {
            showDrawer = false
            val uri = runCatching { Uri.parse(currentSource) }.getOrNull()
            when {
                uri == null || !currentSource.startsWith("content://") ->
                    Toast.makeText(context, "Only local library videos can be deleted here", Toast.LENGTH_SHORT).show()
                Build.VERSION.SDK_INT >= 30 ->
                    deleteLauncher.launch(
                        androidx.activity.result.IntentSenderRequest.Builder(
                            MediaStore.createDeleteRequest(context.contentResolver, listOf(uri)).intentSender
                        ).build()
                    )
                else -> scope.launch {
                    val n = runCatching { context.contentResolver.delete(uri, null, null) }.getOrDefault(0)
                    if (n > 0) {
                        Toast.makeText(context, "Deleted", Toast.LENGTH_SHORT).show()
                        if (PlayerController.queue.size > 1) PlayerController.playNext(manual = true) else onFinish()
                    } else Toast.makeText(context, "Delete failed", Toast.LENGTH_SHORT).show()
                }
            }
        },
        onRename = { renameTarget = currentTitle },
        onOpenAppSettings = {
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            showDrawer = false
        },
        onPlayQueueItem = { PlayerController.playQueueItem(it) },
        onClose = { showDrawer = false }
    )

    if (showShortcutsSheet) {
        ModalBottomSheet(onDismissRequest = { showShortcutsSheet = false }) {
            Column(Modifier.padding(16.dp)) {
                Text("Customise shortcuts", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                ShortcutsChecklist(
                    selectedIds = liveSettings.quickShortcuts,
                    onToggle = { id, on ->
                        FluxSettings.setQuickShortcuts(
                            if (on) liveSettings.quickShortcuts + id else liveSettings.quickShortcuts - id
                        )
                    }
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (renameTarget != null) {
        var name by remember(renameTarget) { mutableStateOf(renameTarget!!) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename video") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("File name") })
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = runCatching { Uri.parse(currentSource) }.getOrNull()
                    val ext = currentTitle.substringAfterLast('.', "")
                    val newName = name.trim().let { n ->
                        if (ext.isNotBlank() && !n.endsWith(".$ext", ignoreCase = true)) "$n.$ext" else n
                    }
                    val ok = if (uri != null && currentSource.startsWith("content://")) {
                        runCatching {
                            context.contentResolver.update(
                                uri,
                                ContentValues().apply { put(MediaStore.Video.Media.DISPLAY_NAME, newName) },
                                null, null
                            )
                        }.getOrDefault(0)
                    } else 0
                    Toast.makeText(context, if (ok > 0) "Renamed to $newName" else "Rename failed (system restriction)", Toast.LENGTH_LONG).show()
                    renameTarget = null
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    if (sheet != Sheet.NONE) {
        ModalBottomSheet(onDismissRequest = { sheet = Sheet.NONE }) {
            when (sheet) {
                Sheet.MENU -> MxMenuSheet(
                    onOpen = { sheet = it },
                    sleepMin = sleepMin, onSleep = { sleepMin = it },
                    onToggleTranscript = { showTranscript = !showTranscript; sheet = Sheet.NONE },
                    onScreenshot = { withSubs ->
                        val dir = File(context.getExternalFilesDir(null), "FluxShots").apply { mkdirs() }
                        val path = File(dir, "shot_${System.currentTimeMillis()}.png").absolutePath
                        engine.screenshotToFile(path, withSubs)
                        Toast.makeText(context, "Frame saved: $path", Toast.LENGTH_SHORT).show()
                        sheet = Sheet.NONE
                    },
                    onExtractAudio = {
                        scope.launch {
                            val uri = AudioExtractor.extract(context, PlayerController.currentSource, title)
                            Toast.makeText(context, if (uri != null) "Audio saved to Music/FluxPlayer" else "No audio track could be extracted", Toast.LENGTH_LONG).show()
                        }
                        sheet = Sheet.NONE
                    },
                    onShader = { shaderPicker.launch(arrayOf("*/*")); sheet = Sheet.NONE },
                    engine = engine
                )
                Sheet.QUEUE -> Column(Modifier.padding(16.dp)) {
                    Text("Playlist — ${PlayerController.queue.size} videos", style = MaterialTheme.typography.titleMedium)
                    if (PlayerController.queue.isEmpty()) {
                        Text("Play a video from the library to build the playlist from its folder.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                    }
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        itemsIndexed(PlayerController.queue) { index, item ->
                            val current = index == PlayerController.queueIndex
                            TextButton(onClick = { PlayerController.playQueueItem(index); sheet = Sheet.NONE }) {
                                Text((if (current) "▶ " else "") + item.title, color = if (current) MxBlue else Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Repeat:", modifier = Modifier.padding(end = 8.dp))
                        listOf(
                            PlayerController.RepeatMode.ALL to "All",
                            PlayerController.RepeatMode.ONE to "One",
                            PlayerController.RepeatMode.SHUFFLE to "Shuffle",
                            PlayerController.RepeatMode.OFF to "Off"
                        ).forEach { (mode, label) ->
                            FilterChip(selected = repeatMode == mode, onClick = { repeatMode = mode; PlayerController.repeatMode = mode }, label = { Text(label) })
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Sheet.TRACKS -> TracksSheet(
                    engine = engine, title = title,
                    source = PlayerController.currentSource, mediaKey = mediaKey,
                    onLoadSub = { subPicker.launch(arrayOf("text/*", "application/*", "*/*")) },
                    onLoadAudio = { audioPicker.launch(arrayOf("audio/*")) },
                    onOnlineSubLoaded = { file -> transcript = SubtitleTools.parse(file) },
                    onOpenStyle = { sheet = Sheet.STYLE },
                    onOpenSync = { showSyncOverlay = true; sheet = Sheet.NONE }
                )
                Sheet.STYLE -> SubtitleStyleSheet(
                    engine = engine,
                    onImportFont = { fontPicker.launch(arrayOf("font/*", "application/octet-stream", "*/*")) }
                )
                Sheet.SPEED -> SpeedSheet(engine = engine, onPick = { baseSpeed = it })
                Sheet.AUDIO -> AudioEqualizerSheet(
                    nightMode = nightMode, eqPreset = eqPreset, eqCustom = eqCustom,
                    bassBoost = bassBoost, virtualizer = virtualizer,
                    onNight = { nightMode = it; applyDsp() },
                    onPreset = { eqPreset = it; eqCustom = null; applyDsp() },
                    onCustom = { gains -> eqCustom = gains; applyDsp() },
                    onBass = { bassBoost = it; FluxSettings.setBassBoost(it); applyDsp() },
                    onVirtualizer = { virtualizer = it; FluxSettings.setVirtualizer(it); applyDsp() },
                    onLoadAudio = { audioPicker.launch(arrayOf("audio/*")) }
                )
                Sheet.BOOKMARKS -> Column(Modifier.padding(16.dp)) {
                    Text("Bookmarks", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = {
                        scope.launch { dao.addBookmark(Bookmark(mediaKey = mediaKey, title = title, timeMs = (state.timePosSec * 1000).toLong(), note = "", createdAt = System.currentTimeMillis())) }
                    }) { Text("Add bookmark at ${fmt(state.timePosSec)}") }
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(bookmarks) { bm ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { engine.seekAbsolute(bm.timeMs / 1000.0); sheet = Sheet.NONE }, modifier = Modifier.weight(1f)) {
                                    Text("${fmt(bm.timeMs / 1000.0)}  ${bm.note}")
                                }
                                IconButton(onClick = { scope.launch { dao.deleteBookmark(bm.id) } }) { Icon(Icons.Filled.Delete, "Delete") }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Sheet.TRIM -> TrimSheet(
                    state = state, abA = abA, abB = abB,
                    onSetA = { abA = state.timePosSec; engine.setAbLoopA(state.timePosSec) },
                    onSetB = { abB = state.timePosSec; engine.setAbLoopB(state.timePosSec) },
                    onClearAb = { abA = null; abB = null; engine.clearAbLoop() },
                    onRepeatSentence = {
                        val a = engine.subStart(); val b = engine.subEnd()
                        if (a != null && b != null) { abA = a; abB = b; engine.setAbLoopA(a); engine.setAbLoopB(b); engine.seekAbsolute(a) }
                    },
                    onExport = {
                        val src = PlayerController.currentSource
                        val a = abA; val b = abB
                        if (a != null && b != null && b > a) {
                            scope.launch {
                                val uri = TrimExporter.trim(context, src, (a * 1000).toLong(), (b * 1000).toLong())
                                Toast.makeText(context, if (uri != null) "Trim saved to Movies/FluxPlayer" else "Trim failed for this file format", Toast.LENGTH_LONG).show()
                            }
                        } else Toast.makeText(context, "Set A and B points first", Toast.LENGTH_SHORT).show()
                    }
                )
                Sheet.MORE -> MoreSheet(
                    engine = engine, activity = activity, sleepMin = sleepMin,
                    onSleep = { sleepMin = it },
                    onShader = { shaderPicker.launch(arrayOf("*/*")) },
                    onScreenshot = { withSubs ->
                        val dir = File(context.getExternalFilesDir(null), "FluxShots").apply { mkdirs() }
                        val path = File(dir, "shot_${System.currentTimeMillis()}.png").absolutePath
                        engine.screenshotToFile(path, withSubs)
                        Toast.makeText(context, "Frame saved: $path", Toast.LENGTH_SHORT).show()
                    },
                    onExtractAudio = {
                        scope.launch {
                            val uri = AudioExtractor.extract(context, PlayerController.currentSource, title)
                            Toast.makeText(context, if (uri != null) "Audio saved to Music/FluxPlayer" else "No audio track could be extracted", Toast.LENGTH_LONG).show()
                        }
                    }
                )
                Sheet.CHAPTERS -> ChaptersSheet(state.chapters, state.timePosSec) { engine.seekAbsolute(it); sheet = Sheet.NONE }
                Sheet.NONE -> {}
            }
        }
    }
}

@Composable
private fun MxMenuSheet(
    onOpen: (Sheet) -> Unit, sleepMin: Int, onSleep: (Int) -> Unit,
    onToggleTranscript: () -> Unit, onScreenshot: (Boolean) -> Unit,
    onExtractAudio: () -> Unit, onShader: () -> Unit, engine: MpvEngine
) {
    var deinterlace by remember { mutableStateOf(false) }
    var audioOnly by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
        @Composable
        fun Item(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, action: () -> Unit) {
            Row(
                Modifier.fillMaxWidth().clickable { action() }.padding(horizontal = 12.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = MxBlue)
                Spacer(Modifier.width(16.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Item(Icons.Filled.Speed, "Playback speed") { onOpen(Sheet.SPEED) }
        Item(Icons.Filled.GraphicEq, "Audio & equalizer") { onOpen(Sheet.AUDIO) }
        Item(Icons.Filled.Subtitles, "Subtitle & audio tracks") { onOpen(Sheet.TRACKS) }
        Item(Icons.Filled.TextFields, "Transcript panel") { onToggleTranscript() }
        Item(Icons.Filled.Repeat, "A–B repeat & trim") { onOpen(Sheet.TRIM) }
        Item(Icons.Filled.Bookmark, "Bookmarks") { onOpen(Sheet.BOOKMARKS) }
        Item(Icons.Filled.PhotoCamera, "Screenshot (with subtitles)") { onScreenshot(true) }
        Item(Icons.Filled.MusicNote, "Extract audio") { onExtractAudio() }
        Item(Icons.Filled.AutoAwesome, "GLSL shader…") { onShader() }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Bedtime, null, tint = MxBlue)
            Spacer(Modifier.width(16.dp))
            Text("Sleep timer", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            listOf(0, 15, 30, 60).forEach { m ->
                FilterChip(selected = sleepMin == m, onClick = { onSleep(m) }, label = { Text(if (m == 0) "Off" else "$m") })
                Spacer(Modifier.width(4.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.BlurOn, null, tint = MxBlue)
            Spacer(Modifier.width(16.dp))
            Text("Deinterlace", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = deinterlace, onCheckedChange = { deinterlace = it; engine.setDeinterlace(it) })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Headphones, null, tint = MxBlue)
            Spacer(Modifier.width(16.dp))
            Text("Audio only", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = audioOnly, onCheckedChange = { audioOnly = it; engine.setAudioOnly(it) })
        }
        Spacer(Modifier.height(10.dp))
    }
}
@Composable
private fun TracksSheet(
    engine: MpvEngine, title: String, source: String, mediaKey: String,
    onLoadSub: () -> Unit, onLoadAudio: () -> Unit, onOnlineSubLoaded: (File) -> Unit,
    onOpenStyle: () -> Unit, onOpenSync: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tracks by remember { mutableStateOf<List<TrackInfo>>(emptyList()) }
    var subDelay by remember { mutableStateOf(0.0) }
    var audioDelay by remember { mutableStateOf(0.0) }
    var subScale by remember { mutableStateOf(1f) }
    var subPos by remember { mutableStateOf(100f) }
    var showOnline by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { tracks = engine.tracks(); subDelay = engine.subDelay(); audioDelay = engine.audioDelay() }
    Column(Modifier.padding(16.dp)) {
        Text("Audio tracks", style = MaterialTheme.typography.titleMedium)
        tracks.filter { it.type == "audio" }.forEach { t ->
            TextButton(onClick = { engine.setAudioTrack(t.id); tracks = engine.tracks(); saveTrackMemory(context, scope, mediaKey, audio = t.id) }) { Text((if (t.selected) "✓ " else "") + t.label) }
        }
        TextButton(onClick = onLoadAudio) { Text("+ Load external audio…") }
        Spacer(Modifier.height(8.dp))
        Text("Subtitles (primary)", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { engine.setSubTrack(null); tracks = engine.tracks(); saveTrackMemory(context, scope, mediaKey, sub = -2) }) { Text("Off") }
        tracks.filter { it.type == "sub" }.forEach { t ->
            TextButton(onClick = { engine.setSubTrack(t.id); tracks = engine.tracks(); saveTrackMemory(context, scope, mediaKey, sub = t.id) }) { Text((if (t.selected) "✓ " else "") + t.label) }
        }
        Text("Secondary subtitles (top)", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { engine.setSecondarySubTrack(null) }) { Text("Off") }
        tracks.filter { it.type == "sub" }.forEach { t ->
            TextButton(onClick = { engine.setSecondarySubTrack(t.id) }) { Text(t.label) }
        }
        Row {
            TextButton(onClick = onLoadSub) { Text("+ Load file…") }
            TextButton(onClick = { showOnline = true }) { Text("🌐 Search online (OpenSubtitles)…") }
        }
        Row {
            TextButton(onClick = onOpenStyle) { Text("🎨 Full subtitle style…") }
            TextButton(onClick = onOpenSync) { Text("⏱ Sync overlay") }
        }
        Spacer(Modifier.height(8.dp))
        Text("Subtitle delay: ${"%.1f".format(subDelay)}s", style = MaterialTheme.typography.bodyMedium)
        Slider(value = subDelay.toFloat(), onValueChange = { subDelay = it.toDouble(); engine.setSubDelay(it.toDouble()) }, valueRange = -5f..5f)
        Text("Audio delay: ${"%.1f".format(audioDelay)}s", style = MaterialTheme.typography.bodyMedium)
        Slider(value = audioDelay.toFloat(), onValueChange = { audioDelay = it.toDouble(); engine.setAudioDelay(it.toDouble()) }, valueRange = -5f..5f)
        Text("Subtitle size", style = MaterialTheme.typography.bodyMedium)
        Slider(value = subScale, onValueChange = { subScale = it; engine.setSubScale(it.toDouble()) }, valueRange = 0.5f..2.5f)
        Text("Subtitle position (100 = bottom)", style = MaterialTheme.typography.bodyMedium)
        Slider(value = subPos, onValueChange = { subPos = it; engine.setSubPos(it.toInt()) }, valueRange = 0f..100f)
        Text("Subtitle style", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf("#FFFFFF" to "White", "#FFEB3B" to "Yellow", "#69F0AE" to "Green", "#40C4FF" to "Blue").forEach { (hex, name) ->
                TextButton(onClick = { engine.setSubColor("0x" + hex.drop(1)) }) { Text(name) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bold", modifier = Modifier.weight(1f))
            var bold by remember { mutableStateOf(false) }
            Switch(checked = bold, onCheckedChange = { bold = it; engine.setSubBold(it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Background box", modifier = Modifier.weight(1f))
            var bg by remember { mutableStateOf(false) }
            Switch(checked = bg, onCheckedChange = { bg = it; engine.setSubBackColor(if (it) "0x80000000" else "0x00000000") })
        }
        Text("Text encoding (for external .srt)", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf("auto" to "Auto", "UTF-8" to "UTF-8", "windows-1256" to "Arabic", "windows-1252" to "Latin").forEach { (cp, name) ->
                TextButton(onClick = { engine.setSubCodepage(cp) }) { Text(name) }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showOnline) {
        OnlineSubtitleSheet(
            defaultQuery = title.substringBeforeLast('.').replace(Regex("[._-]"), " "),
            source = source,
            mediaKey = mediaKey,
            videoPath = source.takeUnless { it.startsWith("http") || it.startsWith("content://") },
            onDismiss = { showOnline = false },
            onDownloaded = { file ->
                engine.addSubFile(file.absolutePath)
                onOnlineSubLoaded(file)
                showOnline = false
                Toast.makeText(context, "Online subtitle loaded", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun SpeedSheet(engine: MpvEngine, onPick: (Double) -> Unit) {
    var pitch by remember { mutableStateOf(true) }
    Column(Modifier.padding(16.dp)) {
        Text("Playback speed", style = MaterialTheme.typography.titleMedium)
        listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 4.0).forEach { sp ->
            TextButton(onClick = { engine.setSpeed(sp); onPick(sp) }) { Text("${sp}x") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Pitch correction", modifier = Modifier.weight(1f))
            Switch(checked = pitch, onCheckedChange = { pitch = it; engine.setPitchCorrection(it) })
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun TrimSheet(
    state: PlayerState, abA: Double?, abB: Double?,
    onSetA: () -> Unit, onSetB: () -> Unit, onClearAb: () -> Unit,
    onRepeatSentence: () -> Unit, onExport: () -> Unit
) {
    Column(Modifier.padding(16.dp)) {
        Text("A–B loop & lossless trim", style = MaterialTheme.typography.titleMedium)
        Text("A: ${abA?.let { fmt(it) } ?: "—"}   B: ${abB?.let { fmt(it) } ?: "—"}   now: ${fmt(state.timePosSec)}", style = MaterialTheme.typography.bodyMedium)
        Row {
            Button(onClick = onSetA) { Text("Set A") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onSetB) { Text("Set B") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onClearAb) { Text("Clear") }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onRepeatSentence) { Text("↺ Repeat current subtitle sentence") }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onExport) { Text("Export trimmed clip (stream copy)") }
        Text("Trim uses Android's muxer: instant, zero quality loss, MP4 output in Movies/FluxPlayer.",
            style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MoreSheet(
    engine: MpvEngine, activity: ComponentActivity, sleepMin: Int,
    onSleep: (Int) -> Unit, onShader: () -> Unit, onScreenshot: (Boolean) -> Unit, onExtractAudio: () -> Unit
) {
    var hwdec by remember { mutableStateOf("auto") }
    var deinterlace by remember { mutableStateOf(false) }
    var audioOnly by remember { mutableStateOf(false) }
    Column(Modifier.padding(16.dp)) {
        Text("More", style = MaterialTheme.typography.titleMedium)
        Text("Decoding: $hwdec", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf("auto" to "Auto", "mediacodec" to "HW", "mediacodec-copy" to "HW+", "no" to "SW").forEach { (mode, label) ->
                TextButton(onClick = { hwdec = mode; engine.setHwdec(mode) }) { Text(label) }
            }
        }
        Text("Aspect ratio", style = MaterialTheme.typography.bodyMedium)
        Row {
            TextButton(onClick = { engine.setAspectOverride("-1"); engine.setPanscan(0.0) }) { Text("Fit") }
            TextButton(onClick = { engine.setAspectOverride("-1"); engine.setPanscan(1.0) }) { Text("Fill") }
            TextButton(onClick = { engine.setAspectOverride("16:9") }) { Text("16:9") }
            TextButton(onClick = { engine.setAspectOverride("4:3") }) { Text("4:3") }
            TextButton(onClick = { engine.setAspectOverride("2.35:1") }) { Text("2.35:1") }
        }
        Text("Screen orientation", style = MaterialTheme.typography.bodyMedium)
        Row {
            TextButton(onClick = { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR }) { Text("Auto") }
            TextButton(onClick = { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }) { Text("Landscape") }
            TextButton(onClick = { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }) { Text("Portrait") }
            TextButton(onClick = { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE }) { Text("Reverse") }
        }
        Text("Sleep timer: ${if (sleepMin == 0) "Off" else "$sleepMin min"}", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf(0, 15, 30, 45, 60, 90).forEach { m ->
                FilterChip(selected = sleepMin == m, onClick = { onSleep(m) }, label = { Text(if (m == 0) "Off" else "$m") })
                Spacer(Modifier.width(6.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Deinterlace", modifier = Modifier.weight(1f))
            Switch(checked = deinterlace, onCheckedChange = { deinterlace = it; engine.setDeinterlace(it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Audio only (screen off listening)", modifier = Modifier.weight(1f))
            Switch(checked = audioOnly, onCheckedChange = { audioOnly = it; engine.setAudioOnly(it) })
        }
        TextButton(onClick = { onScreenshot(false) }) { Text("📷 Capture frame (clean, no subtitles)") }
        TextButton(onClick = { onScreenshot(true) }) { Text("📷 Capture frame (with subtitles)") }
        TextButton(onClick = onExtractAudio) { Text("🎵 Extract audio to Music/FluxPlayer") }
        TextButton(onClick = onShader) { Text("🎨 Load GLSL shader (Anime4K / FSR)…") }
        TextButton(onClick = { engine.clearShaders() }) { Text("Clear shaders") }
        TextButton(onClick = { engine.setVideoZoom(0.0); engine.setVideoPan(0.0, 0.0) }) { Text("Reset zoom / pan") }
        Spacer(Modifier.height(12.dp))
    }
}


/** Part B: persist per-video audio/subtitle/decoder selections (Settings > Player). */
private fun saveTrackMemory(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    mediaKey: String,
    audio: Int? = null,
    sub: Int? = null,
    decoder: String? = null
) {
    if (!FluxSettings.current().rememberSelections) return
    scope.launch {
        val dao = FluxDatabase.get(context).dao()
        val cur = dao.mediaMemory(mediaKey) ?: MediaMemory(mediaKey)
        dao.saveMediaMemory(
            cur.copy(
                audioTrack = audio ?: cur.audioTrack,
                subTrack = sub ?: cur.subTrack,
                decoder = decoder ?: cur.decoder
            )
        )
    }
}
