package io.github.tahamerab.fluxplayer.ui.player

import android.app.Activity
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tahamerab.fluxplayer.audio.AudioDsp
import io.github.tahamerab.fluxplayer.player.MxBlue
import io.github.tahamerab.fluxplayer.player.PlayerController
import io.github.tahamerab.fluxplayer.settings.FluxSettings
import io.github.tahamerab.fluxplayer.ui.theme.MxSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DrawerPanel { ROOT, EQ, DISPLAY, NOW, INFO, MORE, TOOLS, SHORTCUTS }

private data class DrawerAction(val label: String, val icon: ImageVector, val run: () -> Unit)

/**
 * The translucent MX right-side in-player drawer (opened by ⋮): playback stays
 * visible behind it. Root = 3×4 action grid + Video Display / Shortcuts rows.
 * Sub-panels (with ← headers): Equalizer, Display Settings (Style/Screen/
 * Controls/Navigation), Now Playing, Information, Tools, More, Shortcuts.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerDrawer(
    visible: Boolean,
    landscape: Boolean,
    title: String,
    source: String,
    aspectLabel: String,
    speedLabel: String,
    eqPreset: String,
    eqCustom: List<Int>?,
    bassBoost: Int,
    virtualizer: Int,
    nightMode: Boolean,
    onPreset: (String) -> Unit,
    onCustom: (List<Int>) -> Unit,
    onBass: (Int) -> Unit,
    onVirtualizer: (Int) -> Unit,
    onNight: (Boolean) -> Unit,
    onAspect: () -> Unit,
    onSpeed: () -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onBackground: () -> Unit,
    onScreenshot: () -> Unit,
    onShare: () -> Unit,
    onExtractAudio: () -> Unit,
    onTrim: () -> Unit,
    onChapters: () -> Unit,
    onLock: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onPlayQueueItem: (Int) -> Unit,
    onClose: () -> Unit
) {
    val settings by FluxSettings.state.collectAsState()
    var panel by remember(visible) { mutableStateOf(DrawerPanel.ROOT) }
    var showAbout by remember { mutableStateOf(false) }

    val bg = when (settings.hudPreset) {
        "dark" -> Color(0xDD0A0E14)
        "amoled" -> Color(0xF2000000)
        else -> Color(0xDD101820)
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut()
    ) {
        Box(Modifier.fillMaxSize()) {
            // Scrim: tap outside closes, video stays visible.
            Box(Modifier.fillMaxSize().clickable { onClose() })
            Box(
                Modifier.align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(if (landscape) 0.45f else 0.88f)
                    .background(bg, RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp))
                    .clickable { /* consume taps inside the drawer */ }
            ) {
                Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                    // Header
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (panel != DrawerPanel.ROOT) {
                            IconButton(onClick = { panel = DrawerPanel.ROOT }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                            }
                        }
                        Text(
                            when (panel) {
                                DrawerPanel.ROOT -> "Menu"
                                DrawerPanel.EQ -> "Equalizer"
                                DrawerPanel.DISPLAY -> "Display Settings"
                                DrawerPanel.NOW -> "Now Playing (${PlayerController.queue.size})"
                                DrawerPanel.INFO -> "Information"
                                DrawerPanel.MORE -> "More"
                                DrawerPanel.TOOLS -> "Tools"
                                DrawerPanel.SHORTCUTS -> "Shortcuts"
                            },
                            color = Color.White, style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
                    }
                    Text(title, color = Color(0xFF8A97A6), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))

                    when (panel) {
                        DrawerPanel.ROOT -> {
                            val actions = listOf(
                                DrawerAction("Aspect Ratio", Icons.Filled.AspectRatio) { onAspect() },
                                DrawerAction("Speed ($speedLabel)", Icons.Filled.Speed) { onSpeed(); onClose() },
                                DrawerAction("Display", Icons.Filled.Tune) { panel = DrawerPanel.DISPLAY },
                                DrawerAction("Play Info", Icons.Filled.Info) { panel = DrawerPanel.INFO },
                                DrawerAction("Audio", Icons.Filled.Audiotrack) { onAudio(); onClose() },
                                DrawerAction("Subtitles", Icons.Filled.Subtitles) { onSubtitles(); onClose() },
                                DrawerAction("Background Play", Icons.Filled.Headset) { onBackground() },
                                DrawerAction("Equalizer", Icons.Filled.GraphicEq) { panel = DrawerPanel.EQ },
                                DrawerAction("Screenshot", Icons.Filled.PhotoCamera) { onScreenshot() },
                                DrawerAction("Share", Icons.Filled.Share) { onShare() },
                                DrawerAction("Tools", Icons.Filled.Build) { panel = DrawerPanel.TOOLS },
                                DrawerAction("More", Icons.Filled.MoreHoriz) { panel = DrawerPanel.MORE }
                            )
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(actions) { a ->
                                    Column(
                                        Modifier.clickable { a.run() }.padding(vertical = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(a.icon, a.label, tint = MxBlue, modifier = Modifier.size(25.dp))
                                        Spacer(Modifier.height(5.dp))
                                        Text(a.label, color = Color.White, fontSize = 10.5.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 12.sp)
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            DrawerRow(Icons.Filled.Videocam, "Video Display") { panel = DrawerPanel.DISPLAY }
                            DrawerRow(Icons.Filled.Tune, "Shortcuts") { panel = DrawerPanel.SHORTCUTS }
                            DrawerRow(Icons.Filled.Info, "Now Playing") { panel = DrawerPanel.NOW }
                        }
                        DrawerPanel.EQ -> EqPanel(
                            eqPreset = eqPreset, eqCustom = eqCustom,
                            bassBoost = bassBoost, virtualizer = virtualizer,
                            nightMode = nightMode,
                            onPreset = onPreset, onCustom = onCustom,
                            onBass = onBass, onVirtualizer = onVirtualizer, onNight = onNight
                        )
                        DrawerPanel.DISPLAY -> DisplayPanel()
                        DrawerPanel.NOW -> {
                            LazyColumn(Modifier.fillMaxSize()) {
                                if (PlayerController.queue.isEmpty()) {
                                    item { Text("The queue is empty.", color = Color(0xFF8A97A6), style = MaterialTheme.typography.bodyMedium) }
                                }
                                itemsIndexed(PlayerController.queue) { index, item ->
                                    val current = index == PlayerController.queueIndex
                                    Row(
                                        Modifier.fillMaxWidth().clickable { onPlayQueueItem(index); onClose() }
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            (if (current) "▶ " else "") + item.title,
                                            color = if (current) MxBlue else Color.White,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        DrawerPanel.INFO -> InfoPanel(source = source, title = title)
                        DrawerPanel.TOOLS -> {
                            Column {
                                DrawerRow(Icons.Filled.Audiotrack, "Extract Audio") { onExtractAudio(); onClose() }
                                DrawerRow(Icons.Filled.Build, "Trim Video") { onTrim(); onClose() }
                                DrawerRow(Icons.Filled.Info, "Chapters") { onChapters(); onClose() }
                            }
                        }
                        DrawerPanel.MORE -> {
                            Column {
                                DrawerRow(Icons.Filled.Delete, "Delete") { onDelete() }
                                DrawerRow(Icons.Filled.DriveFileRenameOutline, "Rename") { onRename() }
                                DrawerRow(Icons.Filled.Lock, "Lock") { onLock(); onClose() }
                                DrawerRow(Icons.Filled.Settings, "Settings") { onOpenAppSettings() }
                                DrawerRow(Icons.Filled.Info, "About") { showAbout = true }
                            }
                        }
                        DrawerPanel.SHORTCUTS -> {
                            LazyColumn(Modifier.fillMaxSize()) {
                                item {
                                    ShortcutsChecklist(
                                        selectedIds = settings.quickShortcuts,
                                        onToggle = { id, on ->
                                            FluxSettings.setQuickShortcuts(
                                                if (on) settings.quickShortcuts + id else settings.quickShortcuts - id
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAbout) {
        val context = LocalContext.current
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("About FluxPlayer") },
            text = { Text("FluxPlayer v$version — FOSS offline-first player powered by libmpv (mpv 0.42). No ads, no analytics, no telemetry.") },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun DrawerRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = MxBlue, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.bodyLarge)
    }
}


/** Bipolar vertical EQ band slider: -15..+15 dB, MX Blue fill from the center line. */
@Composable
private fun VerticalBandSlider(freq: Int, gain: Int, onChange: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (gain > 0) "+$gain" else "$gain", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier.width(34.dp).height(138.dp)
                .pointerInput(freq) {
                    detectDragGestures(
                        onDragStart = { off ->
                            val v = ((size.height / 2f - off.y) / (size.height / 2f) * 15f).toInt().coerceIn(-15, 15)
                            onChange(v)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val v = ((size.height / 2f - change.position.y) / (size.height / 2f) * 15f).toInt().coerceIn(-15, 15)
                            onChange(v)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(Color(0x33FFFFFF), RoundedCornerShape(2.dp)))
            val frac = gain / 15f
            Box(
                Modifier.width(4.dp).fillMaxHeight(kotlin.math.abs(frac) / 2f)
                    .align(Alignment.Center)
                    .offset(y = (-frac * 34.5f).dp)
                    .background(MxBlue, RoundedCornerShape(2.dp))
            )
            Box(
                Modifier.size(16.dp)
                    .align(Alignment.Center)
                    .offset(y = (-frac * 69f).dp)
                    .background(Color.White, CircleShape)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (freq >= 1000) "${freq / 1000}.${(freq % 1000) / 100} kHz" else "$freq Hz",
            color = Color(0xFF8A97A6), fontSize = 9.5.sp, textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqPanel(
    eqPreset: String,
    eqCustom: List<Int>?,
    bassBoost: Int,
    virtualizer: Int,
    nightMode: Boolean,
    onPreset: (String) -> Unit,
    onCustom: (List<Int>) -> Unit,
    onBass: (Int) -> Unit,
    onVirtualizer: (Int) -> Unit,
    onNight: (Boolean) -> Unit
) {
    val settings by FluxSettings.state.collectAsState()
    val gains = eqCustom ?: AudioDsp.EQ_PRESETS[eqPreset] ?: List(5) { 0 }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Equalizer", color = Color.White, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                MxSwitch(checked = settings.eqEnabled, onCheckedChange = { FluxSettings.setEqEnabled(it) })
            }
            Text(if (settings.eqEnabled) "ON" else "OFF — flat output", color = Color(0xFF8A97A6), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = eqCustom != null, onClick = { onCustom(gains) },
                    label = { Text("Custom") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White)
                )
                AudioDsp.EQ_PRESETS.keys.forEach { name ->
                    FilterChip(
                        selected = eqCustom == null && eqPreset == name, onClick = { onPreset(name) },
                        label = { Text(name) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                AudioDsp.EQ_BANDS.forEachIndexed { i, freq ->
                    VerticalBandSlider(freq, gains.getOrElse(i) { 0 }) { v ->
                        val next = gains.toMutableList()
                        while (next.size < 5) next.add(0)
                        next[i] = v
                        onCustom(next)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("Reverb", color = Color.White, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Off", 1 to "Room", 2 to "Hall", 3 to "Cathedral").forEach { (v, label) ->
                    FilterChip(
                        selected = settings.reverb == v, onClick = { FluxSettings.setReverb(v) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Bass Boost — $bassBoost%", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = bassBoost.toFloat(), onValueChange = { onBass(it.toInt()) },
                valueRange = 0f..100f,
                colors = SliderDefaults.colors(thumbColor = MxBlue, activeTrackColor = MxBlue)
            )
            Text("Virtualizer — $virtualizer%", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = virtualizer.toFloat(), onValueChange = { onVirtualizer(it.toInt()) },
                valueRange = 0f..100f,
                colors = SliderDefaults.colors(thumbColor = MxBlue, activeTrackColor = MxBlue)
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Night mode (dynamic range)", color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                MxSwitch(checked = nightMode, onCheckedChange = onNight)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DrawerCheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked, onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(checkedColor = MxBlue, uncheckedColor = Color(0xFF8A97A6), checkmarkColor = Color.White)
        )
        Text(label, color = Color.White, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    Text(text, color = MxBlue, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DisplayPanel() {
    val settings by FluxSettings.state.collectAsState()
    val context = LocalContext.current
    var tab by remember { mutableStateOf("Style") }
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Style", "Screen", "Controls", "Navigation").forEach { t ->
                FilterChip(
                    selected = tab == t, onClick = { tab = t }, label = { Text(t, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                when (tab) {
                    "Style" -> {
                        DrawerSectionLabel("Preset")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("default" to "Default", "dark" to "Dark", "amoled" to "AMOLED").forEach { (v, label) ->
                                FilterChip(selected = settings.hudPreset == v, onClick = { FluxSettings.setHudPreset(v) }, label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White))
                            }
                        }
                        DrawerSectionLabel("Control / progress accent")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0xFF2196F3, 0xFF03A9F4, 0xFF00BCD4, 0xFF4CAF50, 0xFFFF9800, 0xFFE91E63, 0xFF9C27B0).forEach { c ->
                                Box(
                                    Modifier.size(30.dp).background(Color(c), CircleShape)
                                        .clickable { FluxSettings.setAccent(c); FluxSettings.setClassicSwatch("custom") },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (settings.accent == c) Text("✓", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                        DrawerSectionLabel("Progress bar")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("material" to "Material", "flat" to "Flat").forEach { (v, label) ->
                                FilterChip(selected = settings.seekStyle == v, onClick = { FluxSettings.setSeekStyle(v) }, label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White))
                            }
                        }
                        DrawerCheckRow("Place progress bar below buttons", settings.seekBelowButtons) { FluxSettings.setSeekBelowButtons(it) }
                    }
                    "Screen" -> {
                        DrawerSectionLabel("Orientation")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("video" to "Use video orientation", "auto" to "Auto", "landscape" to "Landscape", "portrait" to "Portrait").forEach { (v, label) ->
                                FilterChip(selected = settings.playerOrientation == v, onClick = { FluxSettings.setPlayerOrientation(v) }, label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White))
                            }
                        }
                        DrawerSectionLabel("Full screen")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("auto" to "Auto detect", "on" to "On", "off" to "Off").forEach { (v, label) ->
                                FilterChip(selected = settings.fullscreenMode == v, onClick = { FluxSettings.setFullscreenMode(v) }, label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White))
                            }
                        }
                        DrawerSectionLabel("Brightness")
                        DrawerCheckRow("Follow system brightness", settings.followSystemBrightness) { FluxSettings.setFollowSystemBrightness(it) }
                        if (!settings.followSystemBrightness) {
                            val activity = context as? Activity
                            var level by remember {
                                mutableStateOf(activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0 } ?: 0.5f)
                            }
                            Slider(
                                value = level,
                                onValueChange = { v ->
                                    level = v
                                    activity?.window?.attributes = activity.window.attributes.apply { screenBrightness = v }
                                },
                                valueRange = 0.05f..1f,
                                colors = SliderDefaults.colors(thumbColor = MxBlue, activeTrackColor = MxBlue)
                            )
                        }
                        DrawerSectionLabel("HUD")
                        DrawerCheckRow("Elapsed time", settings.showElapsed) { FluxSettings.setShowElapsed(it) }
                        DrawerCheckRow("Battery / clock", settings.showClockBattery) { FluxSettings.setShowClockBattery(it) }
                    }
                    "Controls" -> {
                        DrawerSectionLabel("Touch action")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("ui" to "Show/hide interface", "playpause" to "Play/Pause").forEach { (v, label) ->
                                FilterChip(selected = settings.tapAction == v, onClick = { FluxSettings.setTapAction(v) }, label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White))
                            }
                        }
                        DrawerSectionLabel("Lock mode")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = settings.lockMode == "standard", onClick = { FluxSettings.setLockMode("standard") }, label = { Text("Lock") },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White))
                            FilterChip(selected = settings.lockMode == "kids" && !settings.kidsTouchEffects,
                                onClick = { FluxSettings.setLockMode("kids"); FluxSettings.setKidsTouchEffects(false) }, label = { Text("Kids lock") },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White))
                            FilterChip(selected = settings.lockMode == "kids" && settings.kidsTouchEffects,
                                onClick = { FluxSettings.setLockMode("kids"); FluxSettings.setKidsTouchEffects(true) }, label = { Text("Kids lock + touch effects") },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White))
                        }
                        DrawerSectionLabel("Gestures")
                        DrawerCheckRow("Brightness", settings.gestureBrightness) { FluxSettings.setGestureBrightness(it) }
                        DrawerCheckRow("Volume", settings.gestureVolume) { FluxSettings.setGestureVolume(it) }
                        DrawerCheckRow("Seeking", settings.gestureSeek) { FluxSettings.setGestureSeek(it) }
                        DrawerCheckRow("Playback speed (long-press boost)", settings.gestureSpeed) { FluxSettings.setGestureSpeed(it) }
                        DrawerCheckRow("Zoom & Pan", settings.gestureZoom) { FluxSettings.setGestureZoom(it) }
                        DrawerCheckRow("Double tap Play/Pause (center)", settings.doubleTapCenterPlayPause) { FluxSettings.setDoubleTapCenterPlayPause(it) }
                        DrawerCheckRow("Double tap FF/RW (sides)", settings.gestureDoubleTapSeek) { FluxSettings.setGestureDoubleTapSeek(it) }
                        DrawerCheckRow("Swipe up/down subtitle", settings.subGestures) { FluxSettings.setSubGestures(it) }
                        DrawerCheckRow("Horizontal subtitle seek", settings.subHSeek) { FluxSettings.setSubHSeek(it) }
                        DrawerCheckRow("Zoom subtitle (pinch)", settings.subPinchScale) { FluxSettings.setSubPinchScale(it) }
                        DrawerSectionLabel("Interface")
                        Text("Auto-hide after ${"%.1f".format(settings.autoHideSec)} sec", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = settings.autoHideSec, onValueChange = { FluxSettings.setAutoHideSec(it) },
                            valueRange = 1f..10f,
                            colors = SliderDefaults.colors(thumbColor = MxBlue, activeTrackColor = MxBlue)
                        )
                        DrawerCheckRow("Show interface when locked screen is touched", settings.lockTouchHint) { FluxSettings.setLockTouchHint(it) }
                    }
                    else -> { // Navigation
                        DrawerSectionLabel("Seek step")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(5, 10, 15, 30).forEach { sec ->
                                FilterChip(selected = settings.seekSeconds == sec, onClick = { FluxSettings.setSeekSeconds(sec) }, label = { Text("${sec}s") },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MxBlue, selectedLabelColor = Color.White))
                            }
                        }
                        DrawerSectionLabel("Seek sensitivity")
                        Slider(
                            value = settings.seekSensitivity, onValueChange = { FluxSettings.setSeekSensitivity(it) },
                            valueRange = 0.5f..2.5f,
                            colors = SliderDefaults.colors(thumbColor = MxBlue, activeTrackColor = MxBlue)
                        )
                        DrawerCheckRow("Fast seeking (keyframe)", settings.fastSeek) { FluxSettings.setFastSeek(it) }
                        DrawerCheckRow("Back to list when playback ends", settings.backToListOnEnd) { FluxSettings.setBackToListOnEnd(it) }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

private data class ProbeRows(val file: List<Pair<String, String>>, val media: List<Pair<String, String>>)

@Composable
private fun InfoPanel(source: String, title: String) {
    val context = LocalContext.current
    var rows by remember(source) { mutableStateOf<ProbeRows?>(null) }
    LaunchedEffect(source) {
        rows = withContext(Dispatchers.IO) {
            val uri = runCatching { Uri.parse(source) }.getOrNull()
            var size = -1L; var date = -1L; var location = source
            if (uri != null && source.startsWith("content://")) {
                runCatching {
                    context.contentResolver.query(
                        uri,
                        arrayOf(MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.DATA),
                        null, null, null
                    )?.use { c ->
                        if (c.moveToFirst()) {
                            size = c.getLong(0); date = c.getLong(1) * 1000; location = c.getString(2) ?: source
                        }
                    }
                }
            } else if (source.startsWith("file://")) {
                val f = File(Uri.parse(source).path ?: "")
                if (f.exists()) { size = f.length(); date = f.lastModified(); location = f.absolutePath }
            } else if (source.startsWith("/")) {
                val f = File(source)
                if (f.exists()) { size = f.length(); date = f.lastModified(); location = source }
            }
            var container = "—"; var resolution = "—"; var length = "—"
            var vcodec = "—"; var acodec = "—"
            val ex = MediaExtractor()
            runCatching {
                if (uri != null && source.startsWith("content://")) ex.setDataSource(context, uri, null)
                else ex.setDataSource(location)
                for (i in 0 until ex.trackCount) {
                    val f = ex.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                    when {
                        mime.startsWith("video/") -> {
                            val w = if (f.containsKey(MediaFormat.KEY_WIDTH)) f.getInteger(MediaFormat.KEY_WIDTH) else 0
                            val h = if (f.containsKey(MediaFormat.KEY_HEIGHT)) f.getInteger(MediaFormat.KEY_HEIGHT) else 0
                            val fps = if (f.containsKey(MediaFormat.KEY_FRAME_RATE)) f.getInteger(MediaFormat.KEY_FRAME_RATE) else 0
                            resolution = if (w > 0) "$w × $h" else "—"
                            vcodec = mime.removePrefix("video/").uppercase() + if (fps > 0) " · $fps fps" else ""
                            if (f.containsKey(MediaFormat.KEY_DURATION)) {
                                val d = f.getLong(MediaFormat.KEY_DURATION) / 1_000_000
                                length = "%d:%02d:%02d".format(d / 3600, (d % 3600) / 60, d % 60)
                            }
                        }
                        mime.startsWith("audio/") -> {
                            val ch = if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 0
                            val sr = if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) f.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
                            acodec = mime.removePrefix("audio/").uppercase() +
                                (if (ch > 0) " · $ch ch" else "") +
                                (if (sr > 0) " · $sr Hz" else "")
                        }
                    }
                }
                container = location.substringAfterLast('.', "").uppercase().takeIf { it.isNotBlank() } ?: "—"
            }
            ex.release()
            ProbeRows(
                file = listOf(
                    "Name" to title,
                    "Location" to location,
                    "Size" to if (size >= 0) "%.1f MB".format(size / 1e6) else "—",
                    "Date" to if (date > 0) SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(date)) else "—"
                ),
                media = listOf(
                    "Format / Container" to container,
                    "Resolution" to resolution,
                    "Length" to length,
                    "Video" to vcodec,
                    "Audio" to acodec
                )
            )
        }
    }
    val r = rows
    LazyColumn(Modifier.fillMaxSize()) {
        if (r == null) {
            item { Text("Probing…", color = Color(0xFF8A97A6), style = MaterialTheme.typography.bodyMedium) }
        } else {
            item { DrawerSectionLabel("File") }
            r.file.forEach { (k, v) ->
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(k, color = Color(0xFF8A97A6), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(86.dp))
                        Text(v, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item { DrawerSectionLabel("Media") }
            r.media.forEach { (k, v) ->
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(k, color = Color(0xFF8A97A6), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(86.dp))
                        Text(v, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
