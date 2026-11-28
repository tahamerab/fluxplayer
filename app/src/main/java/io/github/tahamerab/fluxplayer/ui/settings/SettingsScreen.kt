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
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.res.stringResource
import io.github.tahamerab.fluxplayer.R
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
    Category("general", "General", "Clear watch history, clear thumbnails cache, backup & restore", Icons.Filled.Palette, Color(0xFF546E7A)),
    Category("development", "Development", "Engine, shaders, deinterlace, build diagnostics", Icons.Filled.Code, Color(0xFF37474F)),
    Category("language", "App Language", "System default / English / العربية / Français", Icons.Filled.Language, Color(0xFF00695C))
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
            title = CATEGORIES.firstOrNull { it.id == category }?.let { categoryTitle(it.id, it.title) } ?: stringResource(R.string.settings),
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
                        Icon(c.icon, c.title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(categoryTitle(c.id, c.title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Text(categorySubtitle(c.id, c.subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        SectionLabel("Library behaviour")
                        SwitchRow("Highlight the last media folder", settings.lastMediaHighlight) { FluxSettings.setLastMediaHighlight(it) }
                        SwitchRow("Scroll to last media", settings.scrollToLastMedia) { FluxSettings.setScrollToLastMedia(it) }
                        SwitchRow("Tap thumbnail to select", settings.selectViaThumbnail) { FluxSettings.setSelectViaThumbnail(it) }
                        SwitchRow("Floating resume button", settings.floatingResumeButton) { FluxSettings.setFloatingResumeButton(it) }
                        SwitchRow("Cache thumbnails", settings.cacheThumbnails) { FluxSettings.setCacheThumbnails(it) }
                        SectionLabel("Period tagged as NEW")
                        Row {
                            listOf(0 to "Off", 1 to "1 day", 3 to "3 days", 7 to "7 days", 14 to "14 days", 30 to "30 days").forEach { (days, label) ->
                                FilterChip(selected = settings.newTagDays == days, onClick = { FluxSettings.setNewTagDays(days) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("File extensions filter")
                        Text("Comma-separated extensions to show (empty = all). Example: mp4,mkv — takes effect on the next library refresh.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        var extInput by remember(settings.extensionsFilter) { mutableStateOf(settings.extensionsFilter) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = extInput, onValueChange = { extInput = it }, placeholder = { Text("mp4, mkv, avi…") }, singleLine = true, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = { FluxSettings.setExtensionsFilter(extInput.trim()) }) { Text("Save") }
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
                        SectionLabel("Display")
                        Text("Orientation, full-screen mode, tap action, auto-hide timing and every gesture toggle also live in the player's Display drawer panel — both edit the same settings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SectionLabel("Player orientation")
                        Row {
                            listOf("auto" to "Auto", "video" to "Video", "landscape" to "Landscape", "portrait" to "Portrait").forEach { (mode, label) ->
                                FilterChip(selected = settings.playerOrientation == mode, onClick = { FluxSettings.setPlayerOrientation(mode) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Full screen")
                        Row {
                            listOf("auto" to "Auto", "on" to "On", "off" to "Off").forEach { (mode, label) ->
                                FilterChip(selected = settings.fullscreenMode == mode, onClick = { FluxSettings.setFullscreenMode(mode) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Tap action")
                        Row {
                            listOf("ui" to "Show controls", "playpause" to "Play/Pause").forEach { (mode, label) ->
                                FilterChip(selected = settings.tapAction == mode, onClick = { FluxSettings.setTapAction(mode) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Default playback speed")
                        Row {
                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { v ->
                                FilterChip(selected = settings.defaultPlaybackSpeed == v, onClick = { FluxSettings.setDefaultPlaybackSpeed(v) }, label = { Text("${v}x") })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Playback")
                        SwitchRow("Remember per-video selections (audio / subtitle / decoder)", settings.rememberSelections) { FluxSettings.setRememberSelections(it) }
                        SwitchRow("Resume only the first file of a queue", settings.resumeOnlyFirst) { FluxSettings.setResumeOnlyFirst(it) }
                        SwitchRow("Back to list when playback ends", settings.backToListOnEnd) { FluxSettings.setBackToListOnEnd(it) }
                        SwitchRow("Fast seeking (jump to keyframes)", settings.fastSeek) { FluxSettings.setFastSeek(it) }
                        SwitchRow("Background play", settings.backgroundPlay) { FluxSettings.setBackgroundPlay(it) }
                        SwitchRow("Play alone (take audio focus)", settings.playAlone) { FluxSettings.setPlayAlone(it) }
                        SwitchRow("Loading animation", settings.loadingAnimation) { FluxSettings.setLoadingAnimation(it) }
                        SectionLabel("Media buttons")
                        SwitchRow("Headset / Bluetooth media buttons", settings.mediaButtons) { FluxSettings.setMediaButtons(it) }
                        SwitchRow("Multi-press: double = Next, triple = Previous", settings.mediaMultiPress) { FluxSettings.setMediaMultiPress(it) }
                        SwitchRow("Album art on lock screen / notification", settings.albumArt) { FluxSettings.setAlbumArt(it) }
                        SwitchRow("Smooth switching (volume fade on play/pause)", settings.smoothSwitch) { FluxSettings.setSmoothSwitch(it) }
                        SwitchRow("Double-tap Back to exit the app", settings.doubleTapBackExit) { FluxSettings.setDoubleTapBackExit(it) }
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

                        SwitchRow("Automatic fallback HW+ → HW → SW", settings.decoderFallback) { FluxSettings.setDecoderFallback(it) }
                    }
                    "audio" -> {
                        SwitchRow("Volume boost up to 200%", settings.volumeBoost) { FluxSettings.setVolumeBoost(it) }
                        Text(
                            "With boost on, the volume gesture runs 0–200%: 0–100% is the system volume, 100–200% is software amplification inside mpv. Bass Boost, Virtualizer and the 5-band equalizer live in the player's Audio sheet and are remembered between sessions.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )

                        SectionLabel("Playback")
                        SwitchRow("Pause on headset disconnect", settings.pauseOnHeadsetDisconnect) { FluxSettings.setPauseOnHeadsetDisconnect(it) }
                        SwitchRow("Fade in on start", settings.fadeOnStart) { FluxSettings.setFadeOnStart(it) }
                        SwitchRow("Fade on seek", settings.fadeOnSeek) { FluxSettings.setFadeOnSeek(it) }
                        SwitchRow("Audio passthrough (bitstream over HDMI/SPDIF)", settings.audioPassthrough) { FluxSettings.setAudioPassthrough(it) }
                        SectionLabel("Preferred audio language")
                        Row {
                            listOf("auto" to "Auto", "ar" to "العربية", "en" to "English", "fr" to "Français", "es" to "Español").forEach { (code, label) ->
                                FilterChip(selected = settings.preferredAudioLang == code, onClick = { FluxSettings.setPreferredAudioLang(code) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Default audio delay")
                        Row {
                            listOf(-500, -200, 0, 200, 500).forEach { ms ->
                                FilterChip(selected = settings.audioDelayDefault == ms, onClick = { FluxSettings.setAudioDelayDefault(ms) }, label = { Text(if (ms > 0) "+${ms}ms" else "${ms}ms") })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Bluetooth audio delay (auto-applied on BT output)")
                        Row {
                            listOf(0, 100, 200, 300, 500).forEach { ms ->
                                FilterChip(selected = settings.bluetoothDelay == ms, onClick = { FluxSettings.setBluetoothDelay(ms) }, label = { Text("+${ms}ms") })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        Text("The equalizer itself (presets, 5-band custom, Bass Boost, Virtualizer, Reverb) lives in the player's drawer — changes there apply live.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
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
                        SectionLabel("Default text encoding (external .srt)")
                        Row {
                            listOf("auto" to "Auto", "UTF-8" to "UTF-8", "windows-1256" to "Arabic", "ISO-8859-6" to "Arabic ISO").forEach { (cp, label) ->
                                FilterChip(selected = settings.subCodepage == cp, onClick = { FluxSettings.setSubCodepage(cp) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        Text(
                            "Font, italic, shadow, alignment, ASS handling and sync live in the player's subtitle sheets and are remembered between sessions.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )

                        SectionLabel("Subtitle folder")
                        Text("Sidecar subtitles with the same file name are auto-loaded from this folder.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        var subFolderInput by remember(settings.subtitleFolder) { mutableStateOf(settings.subtitleFolder) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = subFolderInput, onValueChange = { subFolderInput = it }, placeholder = { Text("/storage/emulated/0/Subtitles") }, singleLine = true, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = { FluxSettings.setSubtitleFolder(subFolderInput.trim()) }) { Text("Save") }
                        }
                        SectionLabel("Default subtitle sync")
                        Row {
                            listOf(-500, -200, 0, 200, 500).forEach { ms ->
                                FilterChip(selected = settings.defaultSubSync == ms, onClick = { FluxSettings.setDefaultSubSync(ms) }, label = { Text(if (ms > 0) "+${ms}ms" else "${ms}ms") })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        SectionLabel("Appearance")
                        SwitchRow("Bold subtitles", settings.subBold) { FluxSettings.setSubBold(it) }
                        SwitchRow("Italic effect for /…/ lines (external subtitles)", settings.italicSlash) { FluxSettings.setItalicSlash(it) }
                        SectionLabel("Subtitle text colour")
                        Row {
                            listOf(0xFFFFFFFFL to "White", 0xFFFFFF00L to "Yellow", 0xFF00FFFFL to "Cyan", 0xFFFF5252L to "Red", 0xFF69F0AEL to "Green").forEach { (hex, label) ->
                                FilterChip(selected = settings.subColorHex == hex, onClick = { FluxSettings.setSubColorHex(hex) }, label = { Text(label) })
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        Text("Full appearance (font, size, shadow, alignment, ASS override, background box) lives in the player's Subtitle Style sheet and is applied at playback start.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    }
                    "development" -> {
                        val pkg = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
                        SectionLabel("Diagnostics")
                        listOf(
                            "Engine" to "libmpv (mpv 0.42) · io.github.midasvo:libmpv 1.4.0",
                            "App" to "FluxPlayer ${pkg?.versionName ?: "?"} (build ${if (pkg == null) 0 else if (android.os.Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else @Suppress("DEPRECATION") pkg.versionCode.toLong()})",
                            "Android" to "Android ${android.os.Build.VERSION.RELEASE} · API ${android.os.Build.VERSION.SDK_INT}",
                            "Device" to "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
                        ).forEach { (k, v) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text(k, modifier = Modifier.width(80.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                Text(v, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Text(
                            "GLSL shaders, deinterlace and pitch correction are per-video tools: open any video, then use the ⋮ menu and the quick-tools row in the player. Decoder diagnostics (live HW/HW+/SW state and automatic fallback) are on the decoder badge in the player's top bar.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )

                        SectionLabel("Playback defaults")
                        SwitchRow("Deinterlace by default", settings.deinterlaceDefault) { FluxSettings.setDeinterlaceDefault(it) }
                        SwitchRow("OpenSubtitles debug logging", settings.logOnlineSubs) { FluxSettings.setLogOnlineSubs(it) }
                        SectionLabel("Default GLSL shader (applied at playback start)")
                        var shaderInput by remember(settings.shadersDefault) { mutableStateOf(settings.shadersDefault) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = shaderInput, onValueChange = { shaderInput = it }, placeholder = { Text("/storage/emulated/0/shader.glsl") }, singleLine = true, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = { FluxSettings.setShadersDefault(shaderInput.trim()) }) { Text("Save") }
                        }
                    }
                    "language" -> {
                        SectionLabel("App language")
                        listOf("system" to "System Default", "en" to "English", "ar" to "العربية (Arabic)", "fr" to "Français (French)").forEach { (code, label) ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    FluxSettings.setAppLanguage(code)
                                    (context as? android.app.Activity)?.recreate()
                                }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                                if (settings.appLanguage == code) {
                                    Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Text(
                            "Arabic switches the app to a right-to-left layout immediately. The main screens (library, menu, settings, playlists, media manager, vault) are translated into Arabic and French; deeper player sheets are being translated progressively.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    "general" -> {
                        SectionLabel("Data")
                        Row {
                            OutlinedButton(onClick = {
                                scope.launch { dao.clearHistory(); Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show() }
                            }) { Text("Clear watch history") }
                            Spacer(Modifier.width(10.dp))
                            OutlinedButton(onClick = {
                                scope.launch {
                                    val loader = coil.Coil.imageLoader(context)
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        runCatching { loader.diskCache?.clear() }
                                    }
                                    loader.memoryCache?.clear()
                                    Toast.makeText(context, "Thumbnail cache cleared", Toast.LENGTH_SHORT).show()
                                }
                            }) { Text("Clear thumbnails cache") }
                        }
                        SectionLabel("Backup & restore")
                        Text("Exports your watch history and bookmarks as one local JSON file. No cloud, no account.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        Row {
                            Button(onClick = { exportLauncher.launch("fluxplayer-backup.json") }) { Text("Export backup") }
                            Spacer(Modifier.width(10.dp))
                            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("Import backup") }
                        }
                        SectionLabel("Behaviour")
                        SwitchRow("Play media links opened from the browser", settings.playMediaLinks) { FluxSettings.setPlayMediaLinks(it) }
                        SwitchRow("Show Quit button in the menu", settings.quitButton) { FluxSettings.setQuitButton(it) }
                        SwitchRow("Allow editing (rename / delete in the library)", settings.allowEditing) { FluxSettings.setAllowEditing(it) }
                        SwitchRow("Delete subtitle files together with the video", settings.deleteSubtitlesTogether) { FluxSettings.setDeleteSubtitlesTogether(it) }
                        SectionLabel("Maintenance")
                        Row {
                            OutlinedButton(onClick = {
                                scope.launch {
                                    val removed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        runCatching { java.io.File(context.filesDir, "sub-fonts").deleteRecursively() }.getOrDefault(false)
                                    }
                                    Toast.makeText(context, if (removed) "Font cache cleared" else "No font cache to clear", Toast.LENGTH_SHORT).show()
                                }
                            }) { Text("Clear font cache") }
                            Spacer(Modifier.width(10.dp))
                            var confirmReset by remember { mutableStateOf(false) }
                            OutlinedButton(onClick = { confirmReset = true }) { Text("Reset all settings") }
                            if (confirmReset) {
                                AlertDialog(
                                    onDismissRequest = { confirmReset = false },
                                    title = { Text("Reset all settings") },
                                    text = { Text("Every FluxPlayer setting returns to its factory default. Your videos, history and playlists are not touched.") },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            FluxSettings.resetAll()
                                            confirmReset = false
                                            Toast.makeText(context, "Settings reset", Toast.LENGTH_SHORT).show()
                                        }) { Text("Reset") }
                                    },
                                    dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
                                )
                            }
                        }
                        Text("Backups now include your playlists as well as history and bookmarks.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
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
                        Spacer(Modifier.height(28.dp))
                    }
                }
            }
        }
    }
}


/** Part B: localized category names (values / values-ar / values-fr). */
@Composable
private fun categoryTitle(id: String, fallback: String): String = when (id) {
    "list" -> stringResource(R.string.cat_list)
    "player" -> stringResource(R.string.cat_player)
    "decoder" -> stringResource(R.string.cat_decoder)
    "audio" -> stringResource(R.string.cat_audio)
    "subtitle" -> stringResource(R.string.cat_subtitle)
    "general" -> stringResource(R.string.cat_general)
    "development" -> stringResource(R.string.cat_development)
    "language" -> stringResource(R.string.cat_language)
    else -> fallback
}

@Composable
private fun categorySubtitle(id: String, fallback: String): String = when (id) {
    "list" -> stringResource(R.string.cat_list_sub)
    "player" -> stringResource(R.string.cat_player_sub)
    "decoder" -> stringResource(R.string.cat_decoder_sub)
    "audio" -> stringResource(R.string.cat_audio_sub)
    "subtitle" -> stringResource(R.string.cat_subtitle_sub)
    "general" -> stringResource(R.string.cat_general_sub)
    "development" -> stringResource(R.string.cat_development_sub)
    "language" -> stringResource(R.string.cat_language_sub)
    else -> fallback
}
