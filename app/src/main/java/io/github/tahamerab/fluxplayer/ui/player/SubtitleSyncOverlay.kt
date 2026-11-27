package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.player.MpvEngine

/**
 * Compact floating sync bar that floats OVER the video so the user can keep
 * watching the dialogue while fine-tuning subtitle delay (50ms / 500ms steps),
 * subtitle speed (sub-speed, 0.01 steps) and audio delay — MX style.
 */
@Composable
fun SubtitleSyncOverlay(engine: MpvEngine, onClose: () -> Unit, modifier: Modifier = Modifier) {
    var tab by remember { mutableStateOf(0) } // 0 = subtitles, 1 = audio
    var subDelay by remember { mutableStateOf(engine.subDelay()) }
    var audioDelay by remember { mutableStateOf(engine.audioDelay()) }
    var subSpeed by remember { mutableStateOf(engine.subSpeed()) }

    Column(
        modifier
            .background(Color(0xCC111111), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Subtitle sync") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Audio sync") }, modifier = Modifier.padding(start = 6.dp))
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("✕", color = Color.White) }
        }
        if (tab == 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { subDelay -= 0.5; engine.setSubDelay(subDelay) }) { Text("-500ms", color = Color.White) }
                TextButton(onClick = { subDelay -= 0.05; engine.setSubDelay(subDelay) }) { Text("-50ms", color = Color.White) }
                Text(
                    "%+.2fs".format(subDelay), color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                TextButton(onClick = { subDelay += 0.05; engine.setSubDelay(subDelay) }) { Text("+50ms", color = Color.White) }
                TextButton(onClick = { subDelay += 0.5; engine.setSubDelay(subDelay) }) { Text("+500ms", color = Color.White) }
                TextButton(onClick = { subDelay = 0.0; engine.setSubDelay(0.0) }) { Text("Reset", color = Color(0xFF03A9F4)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Speed", color = Color.White, modifier = Modifier.padding(end = 4.dp))
                TextButton(onClick = { subSpeed = (subSpeed - 0.05).coerceAtLeast(0.5); engine.setSubSpeed(subSpeed) }) { Text("-0.05", color = Color.White) }
                TextButton(onClick = { subSpeed = (subSpeed - 0.01).coerceAtLeast(0.5); engine.setSubSpeed(subSpeed) }) { Text("-0.01", color = Color.White) }
                Text(
                    "%.2fx".format(subSpeed), color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                TextButton(onClick = { subSpeed = (subSpeed + 0.01).coerceAtMost(2.0); engine.setSubSpeed(subSpeed) }) { Text("+0.01", color = Color.White) }
                TextButton(onClick = { subSpeed = (subSpeed + 0.05).coerceAtMost(2.0); engine.setSubSpeed(subSpeed) }) { Text("+0.05", color = Color.White) }
                TextButton(onClick = { subSpeed = 1.0; engine.setSubSpeed(1.0) }) { Text("Reset", color = Color(0xFF03A9F4)) }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { audioDelay -= 0.5; engine.setAudioDelay(audioDelay) }) { Text("-500ms", color = Color.White) }
                TextButton(onClick = { audioDelay -= 0.05; engine.setAudioDelay(audioDelay) }) { Text("-50ms", color = Color.White) }
                Text(
                    "%+.2fs".format(audioDelay), color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                TextButton(onClick = { audioDelay += 0.05; engine.setAudioDelay(audioDelay) }) { Text("+50ms", color = Color.White) }
                TextButton(onClick = { audioDelay += 0.5; engine.setAudioDelay(audioDelay) }) { Text("+500ms", color = Color.White) }
                TextButton(onClick = { audioDelay = 0.0; engine.setAudioDelay(0.0) }) { Text("Reset", color = Color(0xFF03A9F4)) }
            }
            Spacer(Modifier.height(34.dp))
        }
    }
}
