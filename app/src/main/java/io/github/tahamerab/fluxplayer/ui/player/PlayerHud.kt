package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.player.Chapter
import io.github.tahamerab.fluxplayer.player.MxBlueLight

private fun fmt(sec: Double): String {
    if (sec.isNaN() || sec < 0) return "0:00"
    val t = sec.toInt()
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** MX top bar: Back · Title · clock/battery · live decoder pill · Audio · Subtitles · Menu. */
@Composable
fun PlayerTopBar(
    title: String,
    clockText: String,
    batteryPct: Int,
    decoderLabel: String,
    landscape: Boolean = true,
    onBack: () -> Unit,
    onDecoder: () -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onMenu: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White) }
        Text(title, color = Color.White, maxLines = if (landscape) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (clockText.isNotEmpty()) Text(clockText, color = Color(0xFFBDBDBD), style = MaterialTheme.typography.bodySmall)
        if (batteryPct in 0..100) Text(" 🔋$batteryPct%", color = Color(0xFFBDBDBD), style = MaterialTheme.typography.bodySmall)
        IconButton(onClick = onAudio) { Icon(Icons.Filled.Audiotrack, "Audio track", tint = Color.White) }
        IconButton(onClick = onSubtitles) { Icon(Icons.Filled.Subtitles, "Subtitles", tint = Color.White) }
        TextButton(onClick = onDecoder) {
            Text(decoderLabel, color = MxBlueLight, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        IconButton(onClick = onMenu) { Icon(Icons.Filled.MoreVert, "Menu", tint = Color.White) }
    }
}

/**
 * MX bottom bar: seek row (elapsed · chapter seekbar · total/remaining toggle)
 * over the buttons row (Lock · Prev · Play/Pause · Next · Aspect · Rotate · Tools).
 * The lock button supports long-press to choose Standard vs Kids lock.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayerBottomBar(
    timePosSec: Double,
    durationSec: Double,
    bufferedSec: Double,
    chapters: List<Chapter>,
    paused: Boolean,
    showRemaining: Boolean,
    onSeek: (Double) -> Unit,
    onToggleRemaining: () -> Unit,
    onLock: () -> Unit,
    onLockLongPress: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onAspect: () -> Unit,
    onRotate: () -> Unit,
    onToggleQuickTools: () -> Unit,
    onPip: () -> Unit = {},
    seekBelow: Boolean = false,
    seekStyle: String = "material",
    showElapsed: Boolean = true
) {
    @Composable
    fun SeekRow() {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showElapsed) {
                Text(fmt(timePosSec), color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            PlayerSeekBar(
                positionSec = timePosSec, durationSec = durationSec, bufferedSec = bufferedSec,
                chapters = chapters, onSeek = onSeek, style = seekStyle,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
            )
            Text(
                if (showRemaining) "−" + fmt(durationSec - timePosSec) else fmt(durationSec),
                color = Color.White, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.clickable { onToggleRemaining() }
            )
        }
    }
    @Composable
    fun ButtonsRow() {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).combinedClickable(onClick = onLock, onLongClick = onLockLongPress),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.LockOpen, "Lock (long-press: lock type)", tint = Color.White) }
            IconButton(onClick = onPip) { Icon(Icons.Filled.PictureInPictureAlt, "Mini / PiP", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onPrev) { Icon(Icons.Filled.SkipPrevious, "Previous", tint = Color.White) }
            IconButton(onClick = onPlayPause, modifier = Modifier.size(56.dp)) {
                Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, "Play/Pause", tint = Color.White, modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = onNext) { Icon(Icons.Filled.SkipNext, "Next", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onAspect) { Icon(Icons.Filled.AspectRatio, "Aspect ratio", tint = Color.White) }
            IconButton(onClick = onRotate) { Icon(Icons.Filled.ScreenRotation, "Rotate", tint = Color.White) }
        }
    }
    Column(
        Modifier.fillMaxWidth().background(Color(0xCC000000)).padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        if (seekBelow) { ButtonsRow(); SeekRow() } else { SeekRow(); ButtonsRow() }
    }
}
