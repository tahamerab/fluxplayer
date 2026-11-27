package io.github.tahamerab.fluxplayer

import android.os.Bundle
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.tahamerab.fluxplayer.player.MpvEngine

private val AmoledScheme = darkColorScheme(
    background = Color.Black, surface = Color(0xFF0A0A0A),
    primary = Color(0xFF7C4DFF), onBackground = Color(0xFFF2F2F2), onSurface = Color(0xFFF2F2F2)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = AmoledScheme) {
                FluxHome()
            }
        }
    }
}

@Composable
private fun FluxHome() {
    val context = LocalContext.current
    val engine = remember { MpvEngine.create(context) }
    var nowPlaying by remember { mutableStateOf<String?>(null) }
    var paused by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { onDispose { engine.destroy() } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            engine.loadFile(uri.toString())
            nowPlaying = uri.lastPathSegment ?: uri.toString()
            paused = false
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).padding(20.dp)) {
        Text("FluxPlayer", style = MaterialTheme.typography.headlineLarge)
        Text(
            "Offline-first · libmpv engine · ${engine.mpvVersion}",
            style = MaterialTheme.typography.bodyMedium, color = Color(0xFF9E9E9E)
        )
        Spacer(Modifier.height(16.dp))
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : android.view.SurfaceHolder.Callback {
                        override fun surfaceCreated(h: android.view.SurfaceHolder) = engine.attachSurface(h.surface)
                        override fun surfaceDestroyed(h: android.view.SurfaceHolder) = engine.detachSurface()
                        override fun surfaceChanged(h: android.view.SurfaceHolder, f: Int, w: Int, ht: Int) {}
                    })
                }
            },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF111111))
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = { picker.launch(arrayOf("video/*", "audio/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Open a video / audio file")
        }
        if (nowPlaying != null) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { paused = !paused; engine.setPaused(paused) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (paused) "Resume" else "Pause") }
            Text("Now playing: $nowPlaying", color = Color(0xFFBDBDBD), style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Phase 1 skeleton: verified libmpv AAR, AMOLED UI, signed release pipeline. " +
            "Full gestures, subtitles suite and library arrive in Phases 2-5.",
            color = Color(0xFF757575), style = MaterialTheme.typography.bodySmall
        )
    }
}
