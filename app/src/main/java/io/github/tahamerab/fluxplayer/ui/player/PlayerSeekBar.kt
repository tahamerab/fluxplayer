package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.player.Chapter
import io.github.tahamerab.fluxplayer.player.MxBlue

private fun fmt(sec: Double): String {
    if (sec.isNaN() || sec < 0) return "0:00"
    val t = sec.toInt()
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * MX-style seek bar: thin track, buffered layer, blue played layer, round thumb,
 * drag time bubble — plus crisp chapter tick marks when the file has chapters.
 */
@Composable
fun PlayerSeekBar(
    positionSec: Double,
    durationSec: Double,
    bufferedSec: Double,
    chapters: List<Chapter> = emptyList(),
    onSeek: (Double) -> Unit,
    modifier: Modifier = Modifier,
    style: String = "material"
) {
    val trackH = if (style == "flat") 2.5.dp else 3.dp
    val thumbSize = if (style == "flat") 10.dp else 13.dp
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
        Box(Modifier.fillMaxWidth().height(trackH).background(Color(0xFF555555)))
        Box(Modifier.fillMaxWidth(buffered).height(trackH).background(Color(0xFF9E9E9E)))
        Box(Modifier.fillMaxWidth(shown).height(trackH).background(MxBlue))
        // Chapter ticks
        if (durationSec > 0) {
            chapters.forEach { ch ->
                val f = (ch.timeSec / durationSec).toFloat().coerceIn(0f, 1f)
                if (f > 0f && f < 1f) {
                    Box(Modifier.fillMaxWidth(f), contentAlignment = Alignment.CenterEnd) {
                        Box(Modifier.size(4.dp).clip(CircleShape).background(Color.White))
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth(shown), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.size(thumbSize).clip(CircleShape).background(MxBlue))
        }
        if (dragFraction != null) {
            Text(fmt(shown * durationSec), color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopCenter).background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
        }
    }
}
