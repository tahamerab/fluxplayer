package io.github.tahamerab.fluxplayer.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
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
import io.github.tahamerab.fluxplayer.data.FluxDatabase
import io.github.tahamerab.fluxplayer.settings.FluxSettings
import io.github.tahamerab.fluxplayer.subs.OnlineSubResult
import io.github.tahamerab.fluxplayer.subs.OnlineSubtitles
import io.github.tahamerab.fluxplayer.subs.SubCue
import io.github.tahamerab.fluxplayer.subs.SubtitleTools
import io.github.tahamerab.fluxplayer.tools.AudioExtractor
import io.github.tahamerab.fluxplayer.tools.TrimExporter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** MX Player blue — the accent of the whole player UI. */
val MxBlue = Color(0xFF03A9F4)
val MxBlueLight = Color(0xFF4FC3F7)

class PlayerActivity : ComponentActivity() {
    private val inPip = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        FluxSettings.init(this)
        val source = intent.getStringExtra(EXTRA_SOURCE) ?: run { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "FluxPlayer"
        val mediaKey = intent.getStringExtra(EXTRA_KEY) ?: source
        val startMs = intent.getLongExtra(EXTRA_START_MS, 0)
        val ua = intent.getStringExtra(EXTRA_UA)?.takeIf { it.isNotBlank() }
        val headers = intent.getStringExtra(EXTRA_HEADERS)?.lines()?.filter { it.isNotBlank() } ?: emptyList()
        PlayerController.play(this, source, title, mediaKey, startMs, ua, headers)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color(0xFF101010), primary = MxBlue)) {
                PlayerScreen(title = title, mediaKey = mediaKey, inPip = inPip.value,
                    onEnterPip = { enterPip() }, onBack = { finish() }, onFinish = { finish() })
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

        fun intent(context: Context, source: String, title: String, mediaKey: String, startMs: Long = 0,
                   userAgent: String? = null, headers: List<String> = emptyList()): Intent =
            Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_SOURCE, source)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_KEY, mediaKey)
                putExtra(EXTRA_START_MS, startMs)
                if (!userAgent.isNullOrBlank()) putExtra(EXTRA_UA, userAgent)
                if (headers.isNotEmpty()) putExtra(EXTRA_HEADERS, headers.joinToString("\n"))
            }
    }
}

private enum class Sheet { NONE, TRACKS, SPEED, AUDIO, MORE, BOOKMARKS, TRIM, MENU, QUEUE }

private fun fmt(sec: Double): String {
    if (sec.isNaN() || sec < 0) return "0:00"
    val t = sec.toInt()
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** MX-style seek bar: thin track, buffered layer, blue played layer, round thumb; drag or tap to seek. */
@Composable
private fun MxSeekBar(positionSec: Double, durationSec: Double, bufferedSec: Double, onSeek: (Double) -> Unit, modifier: Modifier = Modifier) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val played = if (durationSec > 0) (positionSec / durationSec).toFloat().coerceIn(0f, 1f) else 0f
    val buffered = if (durationSec > 0) (bufferedSec / durationSec).toFloat().coerceIn(0f, 1f) else 0f
    val shown = dragFraction ?: played
    Box(
        modifier.height(30.dp)
            .pointerInput(durationSec) {
                detectTapGestures { offset ->
                    if (durationSec > 0) onSeek((offset.x / size.width).coerceIn(0f, 1f) * durationSec)
                }
            }
            .pointerInput(durationSec) {
                detectDragGestures(
                    onDragStart = { offset -> dragFraction = (offset.x / size.width).coerceIn(0f, 1f) },
                    onDrag = { change, _ -> change.consume(); dragFraction = (change.position.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { dragFraction?.let { onSeek(it * durationSec) }; dragFraction = null },
                    onDragCancel = { dragFraction = null }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0xFF555555)))
        Box(Modifier.fillMaxWidth(buffered).height(3.dp).background(Color(0xFF9E9E9E)))
        Box(Modifier.fillMaxWidth(shown).height(3.dp).background(MxBlue))
        Box(Modifier.fillMaxWidth(shown), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.size(13.dp).clip(CircleShape).background(MxBlue))
        }
        if (dragFraction != null) {
            Text(fmt(shown * durationSec), color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopCenter).background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
        }
    }
}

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

    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    var pillText by remember { mutableStateOf<String?>(null) }
    var pillFraction by remember { mutableStateOf<Float?>(null) }
    var seekPreview by remember { mutableStateOf<Double?>(null) }
    var transcript by remember { mutableStateOf<List<SubCue>>(emptyList()) }
    var showTranscript by remember { mutableStateOf(false) }
    var nightMode by remember { mutableStateOf(false) }
    var eqPreset by remember { mutableStateOf("Flat") }
    var eqCustom by remember { mutableStateOf<List<Int>?>(null) }
    var abA by remember { mutableStateOf<Double?>(null) }
    var abB by remember { mutableStateOf<Double?>(null) }
    var baseSpeed by remember { mutableStateOf(1.0) }
    var boosting by remember { mutableStateOf(false) }
    var showRemaining by remember { mutableStateOf(false) }
    var sleepMin by remember { mutableStateOf(0) }
    var repeatMode by remember { mutableStateOf(PlayerController.repeatMode) }
    var resumePrompt by remember { mutableStateOf<Long?>(null) }
    var clockText by remember { mutableStateOf("") }
    var batteryPct by remember { mutableStateOf(-1) }
    var flashPaused by remember { mutableStateOf<Boolean?>(null) }
    var hwdecMode by remember { mutableStateOf("mediacodec-copy") }
    var aspectMode by remember { mutableStateOf("fit") }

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
        if (controlsVisible && !state.paused && sheet == Sheet.NONE) { delay(3500); controlsVisible = false }
    }
    LaunchedEffect(pillText) { if (pillText != null) { delay(750); pillText = null; pillFraction = null } }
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

    val subPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) materialize(uri, "sub")?.let { path ->
            engine.addSubFile(path)
            transcript = SubtitleTools.parse(File(path))
            pillText = "Subtitle loaded"
        }
    }
    val shaderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) materialize(uri, "shader")?.let { path -> engine.setShaders(listOf(path)); pillText = "Shader applied" }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) materialize(uri, "audio")?.let { engine.addAudioFile(it) }
    }

    fun applyDsp() {
        val chain = if (eqCustom != null) {
            val gains = eqCustom!!
            val eq = gains.mapIndexed { i, g -> "equalizer=f=${AudioDsp.EQ_BANDS[i]}:width_type=o:width=1.2:g=$g" }.joinToString(":")
            if (nightMode) "lavfi=[acompressor=threshold=0.089:ratio=9:attack=200:release=1000:makeup=8,$eq]" else "lavfi=[$eq]"
        } else AudioDsp.buildChain(nightMode, eqPreset)
        engine.setAudioFilters(chain)
    }

    fun cycleDecoder() {
        hwdecMode = when (hwdecMode) {
            "mediacodec-copy" -> "mediacodec"
            "mediacodec" -> "no"
            "no" -> "auto"
            else -> "mediacodec-copy"
        }
        engine.setHwdec(hwdecMode)
        pillText = "Decoder: " + when (hwdecMode) { "mediacodec-copy" -> "HW+"; "mediacodec" -> "HW"; "no" -> "SW"; else -> "Auto" }
    }

    fun cycleAspect() {
        aspectMode = when (aspectMode) { "fit" -> "fill"; "fill" -> "16:9"; "16:9" -> "4:3"; else -> "fit" }
        when (aspectMode) {
            "fit" -> { engine.setAspectOverride("-1"); engine.setPanscan(0.0) }
            "fill" -> { engine.setAspectOverride("-1"); engine.setPanscan(1.0) }
            else -> engine.setAspectOverride(aspectMode)
        }
        pillText = "Aspect: $aspectMode"
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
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

        if (!inPip) {
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(locked) {
                        detectTapGestures(
                            onTap = { if (!locked) controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                if (locked) return@detectTapGestures
                                val third = size.width / 3f
                                val step = FluxSettings.current().seekSeconds.toDouble()
                                when {
                                    offset.x < third -> { engine.seekRelative(-step); pillText = "⏪ −${step.toInt()}s" }
                                    offset.x > third * 2 -> { engine.seekRelative(step); pillText = "+${step.toInt()}s ⏩" }
                                    else -> engine.togglePause()
                                }
                            }
                        )
                    }
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
                        var totalDx = 0f; var totalDy = 0f; var mode = 0
                        var startBrightness = 0.5f; var startVolume = 100
                        detectDragGestures(
                            onDragStart = {
                                totalDx = 0f; totalDy = 0f; mode = 0
                                startBrightness = activity.window.attributes.screenBrightness.takeIf { it >= 0 } ?: 0.5f
                                startVolume = state.volume
                                controlsVisible = true
                            },
                            onDrag = { change, drag ->
                                change.consume()
                                totalDx += drag.x; totalDy += drag.y
                                if (mode == 0 && (abs(totalDx) > 24 || abs(totalDy) > 24)) {
                                    mode = if (abs(totalDx) > abs(totalDy)) 1 else if (change.position.x < size.width / 2) 2 else 3
                                }
                                when (mode) {
                                    1 -> {
                                        val delta = (totalDx / size.width) * state.durationSec.coerceAtLeast(0.0) * 0.75
                                        seekPreview = (state.timePosSec + delta).coerceIn(0.0, state.durationSec)
                                    }
                                    2 -> {
                                        val b = (startBrightness - totalDy / size.height).coerceIn(0.02f, 1f)
                                        val lp = activity.window.attributes; lp.screenBrightness = b
                                        activity.window.attributes = lp
                                        pillText = "☀ Brightness"; pillFraction = b
                                    }
                                    3 -> {
                                        val v = (startVolume - (totalDy / size.height) * 150).toInt().coerceIn(0, 300)
                                        engine.setVolume(v)
                                        pillText = "🔊 Volume"; pillFraction = v / 300f
                                    }
                                }
                            },
                            onDragEnd = { if (mode == 1) seekPreview?.let { engine.seekAbsolute(it) }; seekPreview = null; mode = 0 },
                            onDragCancel = { seekPreview = null; mode = 0 }
                        )
                    }
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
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
                        var zoom = 0.0; var subScale = 1.0
                        detectTransformGestures { centroid, pan, gestureZoom, _ ->
                            if (gestureZoom != 1f) {
                                if (centroid.y > size.height * 0.66f) {
                                    subScale = (subScale * gestureZoom).coerceIn(0.5, 2.5)
                                    engine.setSubScale(subScale)
                                    pillText = "Subtitle size ${(subScale * 100).toInt()}%"
                                } else {
                                    zoom = (zoom + kotlin.math.log2(gestureZoom.toDouble())).coerceIn(0.0, 2.0)
                                    engine.setVideoZoom(zoom)
                                    pillText = "Zoom ${(Math.pow(2.0, zoom) * 100).toInt()}%"
                                }
                            }
                            if (pan.x != 0f || pan.y != 0f) {
                                engine.setVideoPan((pan.x / size.width).toDouble() * 0.1, (pan.y / size.height).toDouble() * 0.1)
                            }
                        }
                    }
            )

            // MX gesture pill (top-center, with level bar for brightness/volume)
            pillText?.let { text ->
                Column(
                    Modifier.align(Alignment.TopCenter).padding(top = 70.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(8.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text, color = Color.White, style = MaterialTheme.typography.titleSmall)
                    pillFraction?.let { f ->
                        LinearProgressIndicator(progress = { f }, color = MxBlue,
                            modifier = Modifier.width(140.dp).padding(top = 5.dp))
                    }
                }
            }
            seekPreview?.let {
                Text("${fmt(state.timePosSec)}  →  ${fmt(it)}", color = Color.White, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.align(Alignment.Center).background(Color(0xCC000000), RoundedCornerShape(8.dp)).padding(horizontal = 18.dp, vertical = 8.dp))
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

            if (locked) {
                // MX lock: small padlock bottom-left
                IconButton(
                    onClick = { locked = false },
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 96.dp)
                        .background(Color(0x66000000), CircleShape)
                ) { Icon(Icons.Filled.Lock, "Unlock", tint = Color.White) }
            } else if (controlsVisible) {
                // ===== MX top bar =====
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White) }
                    Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (clockText.isNotEmpty()) Text(clockText, color = Color(0xFFBDBDBD), style = MaterialTheme.typography.bodySmall)
                    if (batteryPct in 0..100) Text(" 🔋$batteryPct%", color = Color(0xFFBDBDBD), style = MaterialTheme.typography.bodySmall)
                    // Decoder badge (MX HW+/HW/SW selector)
                    TextButton(onClick = { cycleDecoder() }) {
                        Text(
                            when (hwdecMode) { "mediacodec-copy" -> "HW+"; "mediacodec" -> "HW"; "no" -> "SW"; else -> "Auto" },
                            color = MxBlueLight, style = MaterialTheme.typography.titleSmall
                        )
                    }
                    IconButton(onClick = onEnterPip) { Icon(Icons.Filled.PictureInPictureAlt, "PiP", tint = Color.White) }
                }
                // ===== MX bottom bar: seek row + buttons row =====
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC000000)).padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fmt(state.timePosSec), color = Color.White, style = MaterialTheme.typography.bodySmall)
                        MxSeekBar(
                            positionSec = state.timePosSec, durationSec = state.durationSec,
                            bufferedSec = state.bufferedSec,
                            onSeek = { engine.seekAbsolute(it) },
                            modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
                        )
                        Text(
                            if (showRemaining) "−" + fmt(state.durationSec - state.timePosSec) else fmt(state.durationSec),
                            color = Color.White, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clickable { showRemaining = !showRemaining }
                        )
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { locked = true; controlsVisible = false }) { Icon(Icons.Filled.LockOpen, "Lock", tint = Color.White) }
                        IconButton(onClick = { PlayerController.playPrevious() }) { Icon(Icons.Filled.SkipPrevious, "Previous", tint = Color.White) }
                        IconButton(onClick = { engine.togglePause() }) {
                            Icon(if (state.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, "Play/Pause", tint = Color.White)
                        }
                        IconButton(onClick = { PlayerController.playNext(manual = true) }) { Icon(Icons.Filled.SkipNext, "Next", tint = Color.White) }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { sheet = Sheet.TRACKS }) { Icon(Icons.Filled.Subtitles, "Subtitles", tint = Color.White) }
                        IconButton(onClick = { sheet = Sheet.TRACKS }) { Icon(Icons.Filled.Audiotrack, "Audio", tint = Color.White) }
                        IconButton(onClick = { sheet = Sheet.QUEUE }) { Icon(Icons.Filled.PlaylistPlay, "Playlist", tint = Color.White) }
                        IconButton(onClick = { cycleAspect() }) { Icon(Icons.Filled.AspectRatio, "Aspect", tint = Color.White) }
                        IconButton(onClick = {
                            activity.requestedOrientation =
                                if (activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }) { Icon(Icons.Filled.ScreenRotation, "Rotate", tint = Color.White) }
                        IconButton(onClick = { sheet = Sheet.MENU }) { Icon(Icons.Filled.MoreVert, "Menu", tint = Color.White) }
                    }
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
                    onLoadSub = { subPicker.launch(arrayOf("text/*", "application/*", "*/*")) },
                    onLoadAudio = { audioPicker.launch(arrayOf("audio/*")) },
                    onOnlineSubLoaded = { file -> transcript = SubtitleTools.parse(file) }
                )
                Sheet.SPEED -> SpeedSheet(engine = engine, onPick = { baseSpeed = it })
                Sheet.AUDIO -> AudioSheet(
                    nightMode = nightMode, eqPreset = eqPreset, eqCustom = eqCustom, engine = engine,
                    onNight = { nightMode = it; applyDsp() },
                    onPreset = { eqPreset = it; eqCustom = null; applyDsp() },
                    onCustom = { gains -> eqCustom = gains; applyDsp() }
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
private fun TracksSheet(engine: MpvEngine, title: String, onLoadSub: () -> Unit, onLoadAudio: () -> Unit, onOnlineSubLoaded: (File) -> Unit) {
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
            TextButton(onClick = { engine.setAudioTrack(t.id); tracks = engine.tracks() }) { Text((if (t.selected) "✓ " else "") + t.label) }
        }
        TextButton(onClick = onLoadAudio) { Text("+ Load external audio…") }
        Spacer(Modifier.height(8.dp))
        Text("Subtitles (primary)", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { engine.setSubTrack(null); tracks = engine.tracks() }) { Text("Off") }
        tracks.filter { it.type == "sub" }.forEach { t ->
            TextButton(onClick = { engine.setSubTrack(t.id); tracks = engine.tracks() }) { Text((if (t.selected) "✓ " else "") + t.label) }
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
        OnlineSubDialog(
            defaultQuery = title.substringBeforeLast('.').replace(Regex("[._-]"), " "),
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
private fun OnlineSubDialog(defaultQuery: String, onDismiss: () -> Unit, onDownloaded: (File) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(defaultQuery) }
    var lang by remember { mutableStateOf("ara") }
    var results by remember { mutableStateOf<List<OnlineSubResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Online subtitles — OpenSubtitles") },
        text = {
            Column {
                OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Movie / episode name") }, singleLine = true)
                Row(Modifier.padding(vertical = 6.dp)) {
                    listOf("ara" to "العربية", "eng" to "English", "fre" to "Français", "all" to "All").forEach { (id, name) ->
                        FilterChip(selected = lang == id, onClick = { lang = id }, label = { Text(name) })
                        Spacer(Modifier.width(6.dp))
                    }
                }
                Button(onClick = {
                    searching = true
                    scope.launch { results = OnlineSubtitles.search(query, lang); searching = false; searched = true }
                }) { Text(if (searching) "Searching…" else "Search") }
                if (searched && results.isEmpty() && !searching) {
                    Text("No subtitles found. Try the exact movie name + year.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn(Modifier.heightIn(max = 260.dp)) {
                    items(results) { r ->
                        TextButton(onClick = {
                            scope.launch {
                                val file = OnlineSubtitles.download(context, r)
                                if (file != null) onDownloaded(file)
                                else Toast.makeText(context, "Download failed", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("⬇ ${r.SubFileName} (${r.LanguageName})") }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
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
private fun AudioSheet(
    nightMode: Boolean, eqPreset: String, eqCustom: List<Int>?, engine: MpvEngine,
    onNight: (Boolean) -> Unit, onPreset: (String) -> Unit, onCustom: (List<Int>) -> Unit
) {
    Column(Modifier.padding(16.dp)) {
        Text("Audio engineering", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Night Mode (dialogue boost / DRC)", modifier = Modifier.weight(1f))
            Switch(checked = nightMode, onCheckedChange = onNight)
        }
        Text("Equalizer presets", style = MaterialTheme.typography.bodyMedium)
        AudioDsp.EQ_PRESETS.keys.forEach { name ->
            TextButton(onClick = { onPreset(name) }) { Text((if (name == eqPreset && eqCustom == null) "✓ " else "") + name) }
        }
        Text("Custom 5-band EQ (dB)", style = MaterialTheme.typography.bodyMedium)
        var gains by remember(eqCustom) { mutableStateOf(eqCustom ?: listOf(0, 0, 0, 0, 0)) }
        AudioDsp.EQ_BANDS.forEachIndexed { i, hz ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${hz}Hz", modifier = Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = gains[i].toFloat(),
                    onValueChange = { v ->
                        gains = gains.toMutableList().also { it[i] = v.toInt() }
                        onCustom(gains)
                    },
                    valueRange = -12f..12f, modifier = Modifier.weight(1f)
                )
                Text("${gains[i]}", style = MaterialTheme.typography.bodySmall)
            }
        }
        var vol by remember { mutableStateOf(engine.state.value.volume) }
        Text("Volume boost: $vol% (up to 300%)", style = MaterialTheme.typography.bodyMedium)
        Slider(value = vol.toFloat(), onValueChange = { vol = it.toInt(); engine.setVolume(it.toInt()) }, valueRange = 0f..300f)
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
