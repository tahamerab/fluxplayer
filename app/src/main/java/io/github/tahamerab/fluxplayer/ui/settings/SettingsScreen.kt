package io.github.tahamerab.fluxplayer.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.backup.BackupManager
import io.github.tahamerab.fluxplayer.data.FluxDatabase
import io.github.tahamerab.fluxplayer.settings.FluxSettings
import io.github.tahamerab.fluxplayer.ui.player.ONLINE_SUB_LANGS
import io.github.tahamerab.fluxplayer.ui.theme.MxSwitch
import io.github.tahamerab.fluxplayer.ui.theme.MxTopAppBar
import kotlinx.coroutines.launch

private fun fmtDur(ms: Long): String {
    val s = ms / 1000; val h = s / 3600; val m = (s % 3600) / 60; val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
}

private data class Category(val id: String, val title: String, val subtitle: String, val icon: ImageVector, val color: Color)

private val CATEGORIES = listOf(
    Category("list", "List", "View mode, layout, sorting, hidden folders, scan roots", Icons.AutoMirrored.Filled.FormatListBulleted, Color(0xFF1E88E5)),
    Category("player", "Player", "Gestures, double-tap seek, lock type, resume behaviour", Icons.Filled.PlayArrow, Color(0xFF00897B)),
    Category("decoder", "Decoder", "Default decoder and automatic fallback", Icons.Filled.Memory, Color(0xFFFB8C00)),
    Category("audio", "Audio", "Software volume boost up to 200%", Icons.Filled.VolumeUp, Color(0xFF43A047)),
    Category("subtitle", "Subtitle", "Online subtitle languages and subtitle gestures", Icons.Filled.Subtitles, Color(0xFF5E35B1)),
    Category("general", "Theme & General", "Theme, accent color, backup & restore, watch history", Icons.Filled.Palette, Color(0xFF546E7A))
)

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
        MxSwitch(checked = checked, onCheckedChange = onChange)
    }
}

/**
 * MX-style two-level settings: a clean category list, each opening a dedicated
 * sub-screen with a back-arrow MX top bar, grouped rows and smooth scrolling.
 * All text uses explicit high-contrast scheme tokens in Light/Dark/AMOLED.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, startCategory: String? = null, startNonce: Int = 0) {
    val context = LocalContext.current
    val dao = remember { FluxDatabase.get(context).dao() }
    val scope = rememberCoroutineScope()
    val settings by FluxSettings.state.collectAsState()
    var category by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(startNonce) { if (startNonce > 0) category = startCategory }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val text = BackupManager.export(context)
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                Toast.makeText(context, "Backup exported", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = context.contentResolver.openInputStream(uri)?.readBytes()?.toString(Charsets.UTF_8)
                val ok = raw?.let { BackupManager.import(context, it) } ?: false
                Toast.makeText(context, if (ok) "Backup restored" else "Invalid backup file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        MxTopAppBar(
            title = CATEGORIES.firstOrNull { it.id == category }?.title ?: "Settings",
            showBack = true,
            onNavClick = { if (category != null) category = null else onBack() }
        )
        if (category == null) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(CATEGORIES.size) { i ->
                    val c = CATEGORIES[i]
                    Row(
                        Modifier.fillMaxWidth().clickable { category = c.id }.padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(42.dp).background(c.color, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(c.icon, c.title, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Text(c.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item {
                    Text(
                        "FluxPlayer — FOSS, offline-first media player. Engine: libmpv. Zero ads, zero analytics, zero telemetry. Network is touched only when you open a stream or search subtitles yourself.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                when (category) {
                    "list" -> {
                        SectionLabel("Home view")
                        Row {
                            listOf("folders" to "Folders", "all" to "All videos", "tree" to "Tree").forEach { (mode, label) ->
                                FilterChip(selected = settings.homeView == mode, onClick = { FluxSettings.setHomeView(mode) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Layout")
                        Row {
                            listOf(false to "List", true to "Grid").forEach { (g, label) ->
                                FilterChip(selected = settings.layoutGrid == g, onClick = { FluxSettings.setLayoutGrid(g) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Sort by")
                        Row {
                            listOf("date" to "Date", "name" to "Name", "size" to "Size").forEach { (key, label) ->
                                FilterChip(selected = settings.sortField == key, onClick = { FluxSettings.setSort(key, settings.sortAscending) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        Row {
                            listOf("duration" to "Duration", "path" to "Path", "watched" to "Status").forEach { (key, label) ->
                                FilterChip(selected = settings.sortField == key, onClick = { FluxSettings.setSort(key, settings.sortAscending) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                            FilterChip(
                                selected = false,
                                onClick = { FluxSettings.setSort(settings.sortField, !settings.sortAscending) },
                                label = { Text(if (settings.sortAscending) "Ascending ↑" else "Descending ↓") }
                            )
                        }
                        SectionLabel("Excluded folders")
                        if (settings.excludedFolders.isEmpty()) {
                            Text("None — long-press a folder in the library, or use its ⋮ menu, to exclude it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            settings.excludedFolders.sorted().forEach { folder ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(folder, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                    TextButton(onClick = { FluxSettings.setExcludedFolders(settings.excludedFolders - folder) }) { Text("Show again") }
                                }
                            }
                        }
                        SectionLabel("Custom scan roots")
                        Text("When set, only videos under these path prefixes appear in the library.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        settings.scanRoots.sorted().forEach { root ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(root, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                                TextButton(onClick = { FluxSettings.setScanRoots(settings.scanRoots - root) }) { Text("Remove") }
                            }
                        }
                        var rootInput by remember { mutableStateOf("") }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = rootInput, onValueChange = { rootInput = it }, placeholder = { Text("/storage/emulated/0/Movies") }, singleLine = true, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = { if (rootInput.isNotBlank()) { FluxSettings.setScanRoots(settings.scanRoots + rootInput.trim()); rootInput = "" } }) { Text("Add") }
                        }
                        SectionLabel("Default User-Agent for streams")
                        var uaInput by remember(settings.defaultUserAgent) { mutableStateOf(settings.defaultUserAgent) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = uaInput, onValueChange = { uaInput = it }, placeholder = { Text("Mozilla/5.0 …") }, singleLine = true, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = { FluxSettings.setDefaultUserAgent(uaInput.trim()) }) { Text("Save") }
                        }
                    }
                    "player" -> {
                        SectionLabel("Double-tap seek amount")
                        Row {
                            listOf(5, 10, 15, 30).forEach { sec ->
                                FilterChip(selected = settings.seekSeconds == sec, onClick = { FluxSettings.setSeekSeconds(sec) }, label = { Text("${sec}s") })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Resume behaviour")
                        Row {
                            listOf("ask" to "Ask me", "always" to "Always resume", "never" to "Start over").forEach { (mode, label) ->
                                FilterChip(selected = settings.resumeMode == mode, onClick = { FluxSettings.setResumeMode(mode) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Seek gesture sensitivity")
                        Row {
                            listOf(0.5f to "0.5x", 1.0f to "1x", 2.0f to "2x").forEach { (v, label) ->
                                FilterChip(selected = settings.seekSensitivity == v, onClick = { FluxSettings.setSeekSensitivity(v) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Screen lock type")
                        Row {
                            listOf("standard" to "Standard Lock", "kids" to "Kids Lock").forEach { (mode, label) ->
                                FilterChip(selected = settings.lockMode == mode, onClick = { FluxSettings.setLockMode(mode) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SwitchRow("Kids Lock touch effects", settings.kidsTouchEffects) { FluxSettings.setKidsTouchEffects(it) }
                        SwitchRow("Double-tap center = Play/Pause", settings.doubleTapCenterPlayPause) { FluxSettings.setDoubleTapCenterPlayPause(it) }
                        SwitchRow("Follow system brightness", settings.followSystemBrightness) { FluxSettings.setFollowSystemBrightness(it) }
                        SwitchRow("Show remaining time", settings.showRemainingTime) { FluxSettings.setShowRemainingTime(it) }
                    }
                    "decoder" -> {
                        SectionLabel("Default decoder")
                        Row {
                            listOf("hwplus" to "HW+", "hw" to "HW", "sw" to "SW").forEach { (mode, label) ->
                                FilterChip(selected = settings.decoderMode == mode, onClick = { FluxSettings.setDecoderMode(mode) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        Text(
                            "HW+ is fastest and battery-friendly. If a video ever refuses to start, FluxPlayer automatically falls back HW+ → HW → SW without losing your position — and you can also switch live from the decoder badge in the player.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    "audio" -> {
                        SwitchRow("Volume boost up to 200%", settings.volumeBoost) { FluxSettings.setVolumeBoost(it) }
                        Text(
                            "With boost on, the volume gesture runs 0–200%: 0–100% is the system volume, 100–200% is software amplification inside mpv. Bass Boost, Virtualizer and the 5-band equalizer live in the player's Audio sheet and are remembered between sessions.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    "subtitle" -> {
                        SectionLabel("Preferred online subtitle languages")
                        Row {
                            ONLINE_SUB_LANGS.forEach { (id, name) ->
                                FilterChip(
                                    selected = id in settings.onlineSubLangs,
                                    onClick = {
                                        val next = if (id in settings.onlineSubLangs) settings.onlineSubLangs - id else settings.onlineSubLangs + id
                                        if (next.isNotEmpty()) FluxSettings.setOnlineSubLangs(next)
                                    },
                                    label = { Text(name) }
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SwitchRow("Subtitle gestures (drag on subtitles)", settings.subGestures) { FluxSettings.setSubGestures(it) }
                        Text(
                            "Font, italic, shadow, alignment, ASS handling and sync live in the player's subtitle sheets and are remembered between sessions.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    "general" -> {
                        SectionLabel("Theme")
                        Row {
                            listOf("dark" to "MX Dark", "light" to "MX Blue Light", "black" to "AMOLED Black").forEach { (mode, label) ->
                                FilterChip(selected = settings.themeMode == mode, onClick = { FluxSettings.setThemeMode(mode) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Accent color")
                        Row {
                            listOf(0xFF1E88E5L to "MX Blue", 0xFF03A9F4L to "Sky", 0xFF00BFA5L to "Teal", 0xFFFFB300L to "Amber").forEach { (hex, name) ->
                                FilterChip(selected = settings.accent == hex, onClick = { FluxSettings.setAccent(hex) }, label = { Text(name) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        Row {
                            listOf(0xFFE53935L to "Red", 0xFF43A047L to "Green", 0xFF7C4DFFL to "Violet").forEach { (hex, name) ->
                                FilterChip(selected = settings.accent == hex, onClick = { FluxSettings.setAccent(hex) }, label = { Text(name) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Backup & restore")
                        Text("Exports your watch history and bookmarks as one local JSON file. No cloud, no account.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        Row {
                            Button(onClick = { exportLauncher.launch("fluxplayer-backup.json") }) { Text("Export backup") }
                            Spacer(Modifier.width(10.dp))
                            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("Import backup") }
                        }
                        SectionLabel("Watch history")
                        val historyList by dao.historyFlow().collectAsState(initial = emptyList())
                        if (historyList.isEmpty()) {
                            Text("Nothing watched yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        historyList.take(15).forEach { entry ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                    Text("${fmtDur(entry.positionMs)} / ${fmtDur(entry.durationMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { scope.launch { dao.deleteHistory(entry.mediaKey) } }) { Icon(Icons.Filled.Delete, "Remove") }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = {
                            scope.launch { dao.clearHistory(); Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show() }
                        }) { Text("Clear watch history") }
                        Spacer(Modifier.height(28.dp))
                    }
                }
            }
        }
    }
}
