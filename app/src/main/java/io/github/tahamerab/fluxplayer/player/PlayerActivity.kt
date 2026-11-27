package io.github.tahamerab.fluxplayer.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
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
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.tahamerab.fluxplayer.audio.AudioDsp
import io.github.tahamerab.fluxplayer.data.Bookmark
import io.github.tahamerab.fluxplayer.data.FluxDatabase
import io.github.tahamerab.fluxplayer.subs.SubCue
import io.github.tahamerab.fluxplayer.subs.SubtitleTools
import io.github.tahamerab.fluxplayer.tools.TrimExporter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.abs

class PlayerActivity : ComponentActivity() {
    private val inPip = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val source = intent.getStringExtra(EXTRA_SOURCE) ?: run { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "FluxPlayer"
        val mediaKey = intent.getStringExtra(EXTRA_KEY) ?: source
        val startMs = intent.getLongExtra(EXTRA_START_MS, 0)
        PlayerController.play(this, source, title, mediaKey, startMs)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color(0xFF101010), primary = Color(0xFF7C4DFF))) {
                PlayerScreen(title = title, mediaKey = mediaKey, inPip = inPip.value, onEnterPip = { enterPip() }, onBack = { finish() })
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

        fun intent(context: Context, source: String, title: String, mediaKey: String, startMs: Long = 0): Intent =
            Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_SOURCE, source)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_KEY, mediaKey)
                putExtra(EXTRA_START_MS, startMs)
            }
    }
}

private enum class Sheet { NONE, TRACKS, SPEED, AUDIO, MORE, BOOKMARKS, TRIM }

private fun fmt(sec: Double): String {
    if (sec.isNaN() || sec < 0) return "0:00"
    val t = sec.toInt()
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerScreen(title: String, mediaKey: String, inPip: Boolean, onEnterPip: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val engine = remember { PlayerController.engine() }
    val state by engine.state.collectAsState()
    val scope = rememberCoroutineScope()
    val dao = remember { FluxDatabase.get(context).dao() }

    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    var gestureHint by remember { mutableStateOf<String?>(null) }
    var seekPreview by remember { mutableStateOf<Double?>(null) }
    var transcript by remember { mutableStateOf<List<SubCue>>(emptyList()) }
    var showTranscript by remember { mutableStateOf(false) }
    var nightMode by remember { mutableStateOf(false) }
    var eqPreset by remember { mutableStateOf("Flat") }
    var abA by remember { mutableStateOf<Double?>(null) }
    var abB by remember { mutableStateOf<Double?>(null) }
    var baseSpeed by remember { mutableStateOf(1.0) }
    var boosting by remember { mutableStateOf(false) }

    val bookmarks by dao.bookmarksFlow(mediaKey).collectAsState(initial = emptyList())

    // Auto-hide controls while playing
    LaunchedEffect(controlsVisible, state.paused) {
        if (controlsVisible && !state.paused && sheet == Sheet.NONE) {
            delay(3500); controlsVisible = false
        }
    }
    LaunchedEffect(gestureHint) { if (gestureHint != null) { delay(700); gestureHint = null } }

    fun materialize(uri: Uri, prefix: String): String? = runCatching {
        val f = File(context.cacheDir, "${prefix}_${abs(uri.hashCode())}")
        context.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
        f.absolutePath
    }.getOrNull()

    val subPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            materialize(uri, "sub")?.let { path ->
                engine.addSubFile(path)
                transcript = SubtitleTools.parse(File(path))
                gestureHint = "Subtitle loaded"
            }
        }
    }
    val shaderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            materialize(uri, "shader")?.let { path -> engine.setShaders(listOf(path)); gestureHint = "Shader applied" }
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) materialize(uri, "audio")?.let { engine.addAudioFile(it) }
    }

    fun applyDsp() { engine.setAudioFilters(AudioDsp.buildChain(nightMode, eqPreset)) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Video surface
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
            // Gesture layer
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(locked) {
                        detectTapGestures(
                            onTap = { if (!locked) controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                if (locked) return@detectTapGestures
                                val third = size.width / 3f
                                when {
                                    offset.x < third -> { engine.seekRelative(-10.0); gestureHint = "−10s" }
                                    offset.x > third * 2 -> { engine.seekRelative(10.0); gestureHint = "+10s" }
                                    else -> engine.togglePause()
                                }
                            }
                        )
                    }
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
                        var totalDx = 0f; var totalDy = 0f; var mode = 0 // 1=seek 2=brightness 3=volume
                        var startBrightness = 0.5f; var startVolume = 100
                        detectDragGestures(
                            onDragStart = { offset ->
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
                                        gestureHint = "Brightness ${(b * 100).toInt()}%"
                                    }
                                    3 -> {
                                        val v = (startVolume - (totalDy / size.height) * 150).toInt().coerceIn(0, 300)
                                        engine.setVolume(v)
                                        gestureHint = "Volume $v%"
                                    }
                                }
                            },
                            onDragEnd = {
                                if (mode == 1) seekPreview?.let { engine.seekAbsolute(it) }
                                seekPreview = null; mode = 0
                            },
                            onDragCancel = { seekPreview = null; mode = 0 }
                        )
                    }
                    .pointerInput(locked) {
                        // Long-press hold = temporary 2x speed boost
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
                        var zoom = 0.0
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            if (gestureZoom != 1f) {
                                zoom = (zoom + kotlin.math.log2(gestureZoom.toDouble())).coerceIn(0.0, 2.0)
                                engine.setVideoZoom(zoom)
                                gestureHint = "Zoom ${(Math.pow(2.0, zoom) * 100).toInt()}%"
                            }
                            if (pan.x != 0f || pan.y != 0f) {
                                engine.setVideoPan((pan.x / size.width).toDouble() * 0.1, (pan.y / size.height).toDouble() * 0.1)
                            }
                        }
                    }
            )

            // Gesture hint overlay
            gestureHint?.let {
                Text(it, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.align(Alignment.Center).background(Color(0x99000000)).padding(horizontal = 18.dp, vertical = 8.dp))
            }
            seekPreview?.let {
                Text("${fmt(it)} / ${fmt(state.durationSec)}", color = Color.White, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.align(Alignment.Center).background(Color(0x99000000)).padding(horizontal = 18.dp, vertical = 8.dp))
            }
            if (boosting) {
                Text("2.0x »", color = Color(0xFFB388FF), style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp))
            }
            // Live subtitle line (transcript helper)
            if (state.currentSubText.isNotBlank()) {
                Text(state.currentSubText, color = Color(0xFFFFEB3B), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp).background(Color(0x80000000)).padding(6.dp))
            }

            if (locked) {
                IconButton(
                    onClick = { locked = false },
                    modifier = Modifier.align(Alignment.CenterStart).padding(12.dp)
                ) { Icon(Icons.Filled.Lock, "Unlock", tint = Color.White) }
            } else if (controlsVisible) {
                // Top bar
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White) }
                    Text(title, color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
                    IconButton(onClick = onEnterPip) { Icon(Icons.Filled.PictureInPictureAlt, "PiP", tint = Color.White) }
                    IconButton(onClick = { locked = true; controlsVisible = false }) { Icon(Icons.Filled.LockOpen, "Lock", tint = Color.White) }
                }
                // Center play/pause
                IconButton(
                    onClick = { engine.togglePause() },
                    modifier = Modifier.align(Alignment.Center).size(76.dp)
                ) {
                    Icon(
                        if (state.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        "Play/Pause", tint = Color.White, modifier = Modifier.size(64.dp)
                    )
                }
                // Bottom controls
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fmt(state.timePosSec), color = Color.White, style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = if (state.durationSec > 0) (state.timePosSec / state.durationSec).toFloat() else 0f,
                            onValueChange = { engine.seekAbsolute(it * state.durationSec) },
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        Text(fmt(state.durationSec), color = Color.White, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        IconButton(onClick = { sheet = Sheet.TRACKS }) { Icon(Icons.Filled.Subtitles, "Tracks", tint = Color.White) }
                        IconButton(onClick = { sheet = Sheet.SPEED }) { Icon(Icons.Filled.Speed, "Speed", tint = Color.White) }
                        IconButton(onClick = { sheet = Sheet.AUDIO }) { Icon(Icons.Filled.GraphicEq, "Audio", tint = Color.White) }
                        IconButton(onClick = { sheet = Sheet.BOOKMARKS }) { Icon(Icons.Filled.Bookmark, "Bookmarks", tint = Color.White) }
                        IconButton(onClick = { sheet = Sheet.TRIM }) { Icon(Icons.Filled.ContentCut, "Trim", tint = Color.White) }
                        IconButton(onClick = { showTranscript = !showTranscript }) { Icon(Icons.Filled.TextFields, "Transcript", tint = if (showTranscript) Color(0xFFB388FF) else Color.White) }
                        IconButton(onClick = { sheet = Sheet.MORE }) { Icon(Icons.Filled.MoreVert, "More", tint = Color.White) }
                    }
                }
            }

            // Transcript panel
            if (showTranscript) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 260.dp)
                        .padding(bottom = 118.dp).background(Color(0xE6000000)).padding(10.dp)
                ) {
                    Text("Transcript", color = Color(0xFFB388FF), style = MaterialTheme.typography.titleSmall)
                    if (transcript.isEmpty()) {
                        Text("Load an external .srt/.vtt subtitle from the Tracks menu to browse its lines here. Tap any line to jump to it.",
                            color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(Modifier.heightIn(max = 220.dp)) {
                            items(transcript) { cue ->
                                val active = state.timePosSec * 1000 >= cue.startMs && state.timePosSec * 1000 < cue.endMs
                                TextButton(onClick = { engine.seekAbsolute(cue.startMs / 1000.0) }) {
                                    Text("${fmt(cue.startMs / 1000.0)}  ${cue.text.replace("\n", " ")}",
                                        color = if (active) Color(0xFFFFEB3B) else Color.White,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (sheet != Sheet.NONE) {
        ModalBottomSheet(onDismissRequest = { sheet = Sheet.NONE }) {
            when (sheet) {
                Sheet.TRACKS -> TracksSheet(
                    engine = engine,
                    onLoadSub = { subPicker.launch(arrayOf("text/*", "application/*", "*/*")) },
                    onLoadAudio = { audioPicker.launch(arrayOf("audio/*")) },
                    onClose = { sheet = Sheet.NONE }
                )
                Sheet.SPEED -> Column(Modifier.padding(16.dp)) {
                    Text("Playback speed", style = MaterialTheme.typography.titleMedium)
                    listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 4.0).forEach { sp ->
                        TextButton(onClick = { engine.setSpeed(sp); baseSpeed = sp; sheet = Sheet.NONE }) {
                            Text("${sp}x", color = if (abs(state.speed - sp) < 0.01) Color(0xFF7C4DFF) else Color.Unspecified)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Sheet.AUDIO -> AudioSheet(
                    nightMode = nightMode, eqPreset = eqPreset, engine = engine,
                    onNight = { nightMode = it; applyDsp() },
                    onPreset = { eqPreset = it; applyDsp() }
                )
                Sheet.BOOKMARKS -> Column(Modifier.padding(16.dp)) {
                    Text("Bookmarks", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = {
                        scope.launch {
                            dao.addBookmark(Bookmark(mediaKey = mediaKey, title = title, timeMs = (state.timePosSec * 1000).toLong(), note = "", createdAt = System.currentTimeMillis()))
                        }
                    }) { Text("Add bookmark at ${fmt(state.timePosSec)}") }
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(bookmarks) { bm ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { engine.seekAbsolute(bm.timeMs / 1000.0); sheet = Sheet.NONE }, modifier = Modifier.weight(1f)) {
                                    Text("${fmt(bm.timeMs / 1000.0)}  ${bm.note}")
                                }
                                IconButton(onClick = { scope.launch { dao.deleteBookmark(bm.id) } }) {
                                    Icon(Icons.Filled.Delete, "Delete")
                                }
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
                    engine = engine,
                    onShader = { shaderPicker.launch(arrayOf("*/*")) },
                    onScreenshot = { withSubs ->
                        val dir = File(context.getExternalFilesDir(null), "FluxShots").apply { mkdirs() }
                        val path = File(dir, "shot_${System.currentTimeMillis()}.png").absolutePath
                        engine.screenshotToFile(path, withSubs)
                        Toast.makeText(context, "Frame saved: $path", Toast.LENGTH_SHORT).show()
                    }
                )
                Sheet.NONE -> {}
            }
        }
    }
}

@Composable
private fun TracksSheet(engine: MpvEngine, onLoadSub: () -> Unit, onLoadAudio: () -> Unit, onClose: () -> Unit) {
    var tracks by remember { mutableStateOf<List<TrackInfo>>(emptyList()) }
    var subDelay by remember { mutableStateOf(0.0) }
    var audioDelay by remember { mutableStateOf(0.0) }
    LaunchedEffect(Unit) {
        tracks = engine.tracks()
        subDelay = engine.subDelay(); audioDelay = engine.audioDelay()
    }
    Column(Modifier.padding(16.dp)) {
        Text("Audio tracks", style = MaterialTheme.typography.titleMedium)
        tracks.filter { it.type == "audio" }.forEach { t ->
            TextButton(onClick = { engine.setAudioTrack(t.id); tracks = engine.tracks() }) {
                Text((if (t.selected) "✓ " else "") + t.label)
            }
        }
        TextButton(onClick = onLoadAudio) { Text("+ Load external audio…") }
        Spacer(Modifier.height(8.dp))
        Text("Subtitles (primary)", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { engine.setSubTrack(null); tracks = engine.tracks() }) { Text("Off") }
        tracks.filter { it.type == "sub" }.forEach { t ->
            TextButton(onClick = { engine.setSubTrack(t.id); tracks = engine.tracks() }) {
                Text((if (t.selected) "✓ " else "") + t.label)
            }
        }
        Text("Secondary subtitles (top)", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { engine.setSecondarySubTrack(null) }) { Text("Off") }
        tracks.filter { it.type == "sub" }.forEach { t ->
            TextButton(onClick = { engine.setSecondarySubTrack(t.id) }) { Text(t.label) }
        }
        TextButton(onClick = onLoadSub) { Text("+ Load external subtitle (.srt/.vtt)…") }
        Spacer(Modifier.height(8.dp))
        Text("Subtitle delay: ${"%.1f".format(subDelay)}s", style = MaterialTheme.typography.bodyMedium)
        Slider(value = subDelay.toFloat(), onValueChange = { subDelay = it.toDouble(); engine.setSubDelay(it.toDouble()) }, valueRange = -5f..5f)
        Text("Audio delay: ${"%.1f".format(audioDelay)}s", style = MaterialTheme.typography.bodyMedium)
        Slider(value = audioDelay.toFloat(), onValueChange = { audioDelay = it.toDouble(); engine.setAudioDelay(it.toDouble()) }, valueRange = -5f..5f)
        Text("Subtitle size", style = MaterialTheme.typography.bodyMedium)
        var subScale by remember { mutableStateOf(1f) }
        Slider(value = subScale, onValueChange = { subScale = it; engine.setSubScale(it.toDouble()) }, valueRange = 0.5f..2.5f)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AudioSheet(nightMode: Boolean, eqPreset: String, engine: MpvEngine, onNight: (Boolean) -> Unit, onPreset: (String) -> Unit) {
    Column(Modifier.padding(16.dp)) {
        Text("Audio engineering", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Night Mode (dialogue boost / DRC)", modifier = Modifier.weight(1f))
            Switch(checked = nightMode, onCheckedChange = onNight)
        }
        Text("Equalizer presets", style = MaterialTheme.typography.bodyMedium)
        AudioDsp.EQ_PRESETS.keys.forEach { name ->
            TextButton(onClick = { onPreset(name) }) {
                Text((if (name == eqPreset) "✓ " else "") + name)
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
        Text("A: ${abA?.let { fmt(it) } ?: "—"}   B: ${abB?.let { fmt(it) } ?: "—"}   now: ${fmt(state.timePosSec)}",
            style = MaterialTheme.typography.bodyMedium)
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
private fun MoreSheet(engine: MpvEngine, onShader: () -> Unit, onScreenshot: (Boolean) -> Unit) {
    var hwdec by remember { mutableStateOf("auto") }
    Column(Modifier.padding(16.dp)) {
        Text("More", style = MaterialTheme.typography.titleMedium)
        Text("Decoding: $hwdec", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf("auto" to "Auto (HW→SW)", "no" to "SW", "mediacodec" to "HW").forEach { (mode, label) ->
                TextButton(onClick = { hwdec = mode; engine.setHwdec(mode) }) { Text(label) }
            }
        }
        Text("Aspect ratio", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf("-1" to "Fit", "16:9" to "16:9", "4:3" to "4:3", "2.35:1" to "Crop 2.35").forEach { (v, label) ->
                TextButton(onClick = { engine.setAspectOverride(v) }) { Text(label) }
            }
        }
        TextButton(onClick = { onScreenshot(false) }) { Text("📷 Capture frame (clean, no subtitles)") }
        TextButton(onClick = { onScreenshot(true) }) { Text("📷 Capture frame (with subtitles)") }
        TextButton(onClick = onShader) { Text("🎨 Load GLSL shader (Anime4K / FSR)…") }
        TextButton(onClick = { engine.clearShaders() }) { Text("Clear shaders") }
        TextButton(onClick = { engine.setVideoZoom(0.0); engine.setVideoPan(0.0, 0.0) }) { Text("Reset zoom / pan") }
        Spacer(Modifier.height(12.dp))
    }
}
