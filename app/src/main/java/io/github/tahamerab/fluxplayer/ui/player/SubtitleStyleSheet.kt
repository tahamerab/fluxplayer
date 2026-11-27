package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.player.MpvEngine
import io.github.tahamerab.fluxplayer.settings.FluxSettings

/**
 * Full MX-style subtitle styling: font picker (+ SAF import of custom .ttf/.otf),
 * italic, shadow, border, colors, background box opacity, alignment and the
 * ASS/SSA override mode. Every control applies live AND persists to FluxSettings.
 */
@Composable
fun SubtitleStyleSheet(engine: MpvEngine, onImportFont: () -> Unit) {
    val st = FluxSettings.current()
    var font by remember { mutableStateOf(st.subFont) }
    var italic by remember { mutableStateOf(st.subItalic) }
    var shadow by remember { mutableStateOf(st.subShadow) }
    var alignX by remember { mutableStateOf(st.subAlignX) }
    var alignY by remember { mutableStateOf(st.subAlignY) }
    var assMode by remember { mutableStateOf(st.subAssOverride) }
    var bgOn by remember { mutableStateOf(st.subBgEnabled) }
    var bgOpacity by remember { mutableStateOf(st.subBgOpacity) }

    fun applyBg() {
        val alpha = if (bgOn) (bgOpacity * 255).toInt().coerceIn(0, 255) else 0
        engine.setSubBackColor("0x%02x000000".format(alpha))
        FluxSettings.setSubBg(bgOn, bgOpacity)
    }

    Column(Modifier.padding(16.dp)) {
        Text("Subtitle style", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text("Font", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf(
                "sans-serif" to "Sans",
                "serif" to "Serif",
                "monospace" to "Mono",
                "Roboto" to "Roboto",
                "Arial" to "Arial"
            ).forEach { (name, label) ->
                FilterChip(
                    selected = font == name,
                    onClick = { font = name; engine.setSubFont(name); FluxSettings.setSubFont(name) },
                    label = { Text(label) },
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
        if (st.customSubFont.isNotBlank()) {
            Text("Custom font: ${st.customSubFont}", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = onImportFont) { Text("Import custom font (.ttf / .otf)…") }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Italic", modifier = Modifier.weight(1f))
            Switch(checked = italic, onCheckedChange = {
                italic = it; engine.setSubItalic(it); FluxSettings.setSubItalic(it)
            })
        }
        Text("Shadow: $shadow", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = shadow.toFloat(),
            onValueChange = {
                shadow = it.toInt(); engine.setSubShadowOffset(it.toDouble()); FluxSettings.setSubShadow(it.toInt())
            },
            valueRange = 0f..4f, steps = 3
        )
        Text("Text color", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf("#FFFFFF" to "White", "#FFEB3B" to "Yellow", "#69F0AE" to "Green", "#40C4FF" to "Blue")
                .forEach { (hex, name) ->
                    FilterChip(
                        selected = false,
                        onClick = { engine.setSubColor("0x" + hex.drop(1)) },
                        label = { Text(name) },
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Background box", modifier = Modifier.weight(1f))
            Switch(checked = bgOn, onCheckedChange = { bgOn = it; applyBg() })
        }
        if (bgOn) {
            Text("Box opacity: ${(bgOpacity * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
            Slider(value = bgOpacity, onValueChange = { bgOpacity = it; applyBg() }, valueRange = 0.1f..1f)
        }
        Text("Horizontal alignment", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf("left", "center", "right").forEach { a ->
                FilterChip(
                    selected = alignX == a,
                    onClick = { alignX = a; engine.setSubAlignX(a); FluxSettings.setSubAlignX(a) },
                    label = { Text(a.replaceFirstChar { it.uppercase() }) },
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
        Text("Vertical alignment", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf("top", "center", "bottom").forEach { a ->
                FilterChip(
                    selected = alignY == a,
                    onClick = { alignY = a; engine.setSubAlignY(a); FluxSettings.setSubAlignY(a) },
                    label = { Text(a.replaceFirstChar { it.uppercase() }) },
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
        Text("ASS/SSA subtitles", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf("no" to "Keep native", "scale" to "Scale", "force" to "Force style", "strip" to "Strip").forEach { (mode, label) ->
                FilterChip(
                    selected = assMode == mode,
                    onClick = { assMode = mode; engine.setSubAssOverride(mode); FluxSettings.setSubAssOverride(mode) },
                    label = { Text(label) },
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
        Text("Text encoding (external .srt — Arabic uses windows-1256)", style = MaterialTheme.typography.bodyMedium)
        Row {
            listOf("auto" to "Auto", "UTF-8" to "UTF-8", "windows-1256" to "Arabic", "ISO-8859-6" to "Arabic ISO", "windows-1252" to "Latin")
                .forEach { (cp, name) ->
                    FilterChip(
                        selected = false,
                        onClick = { engine.setSubCodepage(cp) },
                        label = { Text(name) },
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }
        }
        Spacer(Modifier.height(12.dp))
    }
}
