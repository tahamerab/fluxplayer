package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.audio.AudioDsp
import io.github.tahamerab.fluxplayer.settings.FluxSettings

/**
 * Audio sheet: Night Mode DRC, EQ presets, custom 5-band EQ, and the Phase 3
 * Bass Boost & Virtualizer sliders. Bass/virtualizer run as lavfi filters
 * (bass / extrastereo) inside the same AudioDsp chain — they work identically
 * with every decoder (HW/HW+/SW) and persist in FluxSettings.
 */
@Composable
fun AudioEqualizerSheet(
    nightMode: Boolean,
    eqPreset: String,
    eqCustom: List<Int>?,
    bassBoost: Int,
    virtualizer: Int,
    onNight: (Boolean) -> Unit,
    onPreset: (String) -> Unit,
    onCustom: (List<Int>) -> Unit,
    onBass: (Int) -> Unit,
    onVirtualizer: (Int) -> Unit,
    onLoadAudio: () -> Unit
) {
    Column(Modifier.padding(16.dp)) {
        Text("Audio", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Night mode (compress loud sounds)", modifier = Modifier.weight(1f))
            Switch(checked = nightMode, onCheckedChange = onNight)
        }
        Text("Equalizer preset", style = MaterialTheme.typography.bodyMedium)
        AudioDsp.EQ_PRESETS.keys.forEach { name ->
            TextButton(onClick = { onPreset(name) }) {
                Text((if (name == eqPreset && eqCustom == null) "✓ " else "") + name)
            }
        }
        Text("Bass boost: $bassBoost%", style = MaterialTheme.typography.bodyMedium)
        Slider(value = bassBoost.toFloat(), onValueChange = { onBass(it.toInt()) }, valueRange = 0f..100f)
        Text("Virtualizer (spatial widening): $virtualizer%", style = MaterialTheme.typography.bodyMedium)
        Slider(value = virtualizer.toFloat(), onValueChange = { onVirtualizer(it.toInt()) }, valueRange = 0f..100f)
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
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onLoadAudio) { Text("+ Load external audio track…") }
        Text(
            "Bass & virtualizer run inside mpv's filter chain — no extra audio-session risks.",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
    }
}
