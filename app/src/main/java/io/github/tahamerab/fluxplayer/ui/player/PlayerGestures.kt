package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.runtime.mutableIntStateOf

import androidx.compose.runtime.mutableFloatStateOf

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures

import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.player.MpvEngine
import kotlin.math.roundToInt

/**
 * MX volume model: one continuous 0–200% value split across two domains.
 * 0–100% drives Android STREAM_MUSIC (mpv stays at 100); 100–200% pins the
 * system stream at max and drives mpv's software volume (volume-max=200).
 */
object VolumeSplit {
    private fun audioManager(context: Context): AudioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun currentPercent(context: Context, mpvVolume: Int): Float {
        val am = audioManager(context)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val sys = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return if (mpvVolume > 100) 100f + (mpvVolume - 100)
        else (sys.toFloat() / max.toFloat()) * 100f
    }

    fun apply(context: Context, engine: MpvEngine, percent: Float, boostEnabled: Boolean) {
        val cap = if (boostEnabled) 200f else 100f
        val p = percent.coerceIn(0f, cap)
        val am = audioManager(context)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        if (p <= 100f) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, (p / 100f * max).roundToInt(), 0)
            engine.setVolume(100)
        } else {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
            engine.setVolume(p.roundToInt())
        }
    }

    /** Current system brightness as 0..1 (used when "follow system brightness" is on). */
    fun systemBrightnessRatio(context: Context): Float = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 125) / 255f
    }.getOrDefault(0.5f)
}

private fun fmtHms(sec: Double): String {
    val t = kotlin.math.abs(sec).toInt()
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Center scrub HUD in MX format: `14:20 [+00:35]` plus the chapter title when present. */
@Composable
fun SeekHud(targetSec: Double, deltaSec: Double, chapterTitle: String?, modifier: Modifier = Modifier) {
    val sign = if (deltaSec >= 0) "+" else "-"
    Column(
        modifier.background(Color(0xCC000000), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            fmtHms(targetSec),
            color = Color.White, style = MaterialTheme.typography.headlineMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
        )
        Text(
            "[$sign${fmtHms(deltaSec)}]",
            color = Color(0xFFBDBDBD), style = MaterialTheme.typography.titleMedium
        )
        if (!chapterTitle.isNullOrBlank()) {
            Text(chapterTitle, color = Color(0xFFBDBDBD), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * MX double-tap ripple: curved side zone with chevrons and the stacked seconds
 * total (-10s, -20s, -30s…). [tick] increments on every consecutive double-tap
 * to restart the fade animation.
 */
@Composable
fun DoubleTapRipple(side: Int, totalSeconds: Int, tick: Int, modifier: Modifier = Modifier) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(tick) {
        alpha.snapTo(0.85f)
        alpha.animateTo(0f, animationSpec = tween(650))
    }
    if (alpha.value <= 0.01f) return
    Box(
        modifier.alpha(alpha.value)
            .clip(CircleShape)
            .background(Color(0xFF03A9F4).copy(alpha = 0.25f))
            .padding(horizontal = 26.dp, vertical = 34.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                if (side < 0) Icons.Filled.FastRewind else Icons.Filled.FastForward,
                null, tint = Color.White, modifier = Modifier.size(34.dp)
            )
            Text(
                (if (side < 0) "-" else "+") + "${totalSeconds}s",
                color = Color.White, style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

/**
 * MX subtitle-band gestures (Phase 3), active only in the strip where the
 * subtitles live: vertical drag moves the subtitle position (sub-pos),
 * horizontal flick jumps to the previous/next subtitle cue (sub-seek).
 * Pinch-to-resize in the same band stays in the player's transform handler.
 * The main seek/brightness/volume drag explicitly ignores drags that start
 * in this band while the feature is enabled, so nothing ever conflicts.
 */
@Composable
fun SubtitleBandGestures(
    engine: io.github.tahamerab.fluxplayer.player.MpvEngine,
    onHud: (String) -> Unit,
    modifier: Modifier = Modifier,
    hSeekEnabled: Boolean = true,
    pinchEnabled: Boolean = true
) {
    var subScale by remember { mutableFloatStateOf(1f) }
    var totalDx by remember { mutableFloatStateOf(0f) }
    var totalDy by remember { mutableFloatStateOf(0f) }
    var startPos by remember { mutableIntStateOf(100) }
    Box(
        modifier.pointerInput(engine) {
            detectDragGestures(
                onDragStart = {
                    totalDx = 0f; totalDy = 0f
                    startPos = engine.subPos()
                },
                onDragEnd = {
                    if (hSeekEnabled && kotlin.math.abs(totalDx) > 60f && kotlin.math.abs(totalDx) > kotlin.math.abs(totalDy)) {
                        if (totalDx > 0) { engine.subSeek(1); onHud("⏭ Next subtitle line") }
                        else { engine.subSeek(-1); onHud("⏮ Previous subtitle line") }
                    }
                },
                onDragCancel = {},
                onDrag = { _, dragAmount ->
                    totalDx += dragAmount.x
                    totalDy += dragAmount.y
                    if (kotlin.math.abs(totalDy) > kotlin.math.abs(totalDx) && size.height > 0) {
                        val np = (startPos - (totalDy / size.height * 60f).toInt()).coerceIn(0, 150)
                        engine.setSubPos(np)
                        onHud("Sub Position: $np%")
                    }
                }
            )
        }
        .then(
            if (pinchEnabled) Modifier.pointerInput(engine) {
                detectTransformGestures { _, _, zoom, _ ->
                    if (zoom != 1f) {
                        subScale = (subScale * zoom).coerceIn(0.5f, 3f)
                        engine.setSubScale(subScale.toDouble())
                        onHud("Subtitle size ${(subScale * 100).toInt()}%")
                    }
                }
            } else Modifier
        )
    )
}
