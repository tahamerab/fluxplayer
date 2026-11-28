package io.github.tahamerab.fluxplayer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.tahamerab.fluxplayer.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import io.github.tahamerab.fluxplayer.backup.BackupManager
import io.github.tahamerab.fluxplayer.data.FluxDatabase
import io.github.tahamerab.fluxplayer.data.LibraryRepository
import io.github.tahamerab.fluxplayer.data.MediaItem
import io.github.tahamerab.fluxplayer.player.PlayerActivity
import io.github.tahamerab.fluxplayer.player.PlayerController
import io.github.tahamerab.fluxplayer.settings.FluxSettings
import io.github.tahamerab.fluxplayer.data.StreamEntry
import io.github.tahamerab.fluxplayer.data.WatchEntry
import io.github.tahamerab.fluxplayer.ui.library.MediaInfoDialog
import io.github.tahamerab.fluxplayer.ui.library.StreamDialog
import io.github.tahamerab.fluxplayer.ui.library.encodeHeaders
import io.github.tahamerab.fluxplayer.ui.theme.FluxTheme
import io.github.tahamerab.fluxplayer.ui.theme.MxTopAppBar
import io.github.tahamerab.fluxplayer.ui.settings.SettingsScreen
import io.github.tahamerab.fluxplayer.ui.settings.AppThemeScreen
import io.github.tahamerab.fluxplayer.ui.menu.MenuHubScreen
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.activity.result.IntentSenderRequest
import android.provider.MediaStore
import io.github.tahamerab.fluxplayer.tools.AudioExtractor
import java.io.File
import io.github.tahamerab.fluxplayer.vault.VaultItem
import io.github.tahamerab.fluxplayer.vault.VaultManager
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

class MainActivity : FragmentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val lang = newBase.getSharedPreferences("flux_settings", Context.MODE_PRIVATE)
            .getString("app_language", "system") ?: "system"
        if (lang == "system") { super.attachBaseContext(newBase); return }
        val locale = java.util.Locale(lang)
        java.util.Locale.setDefault(locale)
        val config = android.content.res.Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settings by FluxSettings.state.collectAsState()
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            MaterialTheme(colorScheme = FluxTheme.colorScheme(settings, systemDark)) {
                FluxRoot()
            }
        }
    }
}

private enum class Screen { LIBRARY, VAULT, SETTINGS, HUB, THEME, PLAYLISTS, MANAGER }

@Composable
private fun FluxRoot() {
    val context = LocalContext.current
    var screen by remember { mutableStateOf(Screen.LIBRARY) }
    val rootSettings by FluxSettings.state.collectAsState()
    var lastBackAt by remember { mutableLongStateOf(0L) }
    val rootActivity = LocalContext.current as? android.app.Activity
    androidx.activity.compose.BackHandler(enabled = rootSettings.doubleTapBackExit && screen == Screen.LIBRARY) {
        val now = System.currentTimeMillis()
        if (now - lastBackAt < 2000) {
            rootActivity?.finish()
        } else {
            lastBackAt = now
            Toast.makeText(rootActivity, "Press Back again to exit", Toast.LENGTH_SHORT).show()
        }
    }
    var settingsCategory by remember { mutableStateOf<String?>(null) }
    var settingsNonce by remember { mutableIntStateOf(0) }
    var streamSignal by remember { mutableIntStateOf(0) }
    var playlistsSignal by remember { mutableIntStateOf(0) }
    var toolRequest by remember { mutableStateOf<String?>(null) }
    var toolNonce by remember { mutableIntStateOf(0) }

    fun goSettings(cat: String?) {
        settingsCategory = cat; settingsNonce++
        screen = Screen.SETTINGS
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(Modifier.padding(padding).fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            when (screen) {
                Screen.LIBRARY -> LibraryScreen(
                    streamSignal = streamSignal,
                    playlistsSignal = playlistsSignal,
                    toolRequest = toolRequest,
                    toolNonce = toolNonce,
                    onOpenVault = { screen = Screen.VAULT },
                    onOpenHub = { screen = Screen.HUB },
                    onOpenPlaylists = { screen = Screen.PLAYLISTS },
                    onOpenSettings = { goSettings(null) }
                )
                Screen.VAULT -> VaultScreen(onBack = { screen = Screen.LIBRARY })
                Screen.PLAYLISTS -> io.github.tahamerab.fluxplayer.ui.playlists.PlaylistsScreen(onBack = { screen = Screen.LIBRARY })
                Screen.MANAGER -> io.github.tahamerab.fluxplayer.ui.manager.MediaManagerScreen(onBack = { screen = Screen.LIBRARY })
                Screen.SETTINGS -> SettingsScreen(
                    onBack = { screen = Screen.LIBRARY },
                    startCategory = settingsCategory,
                    startNonce = settingsNonce
                )
                Screen.HUB -> MenuHubScreen(
                    onBack = { screen = Screen.LIBRARY },
                    onOpenVault = { screen = Screen.VAULT },
                    onOpenPlaylists = { screen = Screen.PLAYLISTS },
                    onOpenManager = { screen = Screen.MANAGER },
                    onOpenStream = { screen = Screen.LIBRARY; streamSignal++ },
                    onExtractAudio = { screen = Screen.LIBRARY; toolRequest = "extract"; toolNonce++ },
                    onTrimVideo = { screen = Screen.LIBRARY; toolRequest = "trim"; toolNonce++ },
                    onOpenBackup = { goSettings("general") },
                    onOpenTheme = { screen = Screen.THEME },
                    onOpenSettings = { goSettings(null) }
                )
                Screen.THEME -> AppThemeScreen(onBack = { screen = Screen.HUB })
            }
        }
    }
}

@Composable
private fun SectionLabelText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
}

private fun fmtDur(ms: Long): String {
    val s = ms / 1000; val h = s / 3600; val m = (s % 3600) / 60; val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
}

private fun fmtSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1e9)
    bytes >= 1_000_000 -> "%.0f MB".format(bytes / 1e6)
    else -> "%.0f KB".format(bytes / 1e3)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun LibraryScreen(
    streamSignal: Int = 0,
    playlistsSignal: Int = 0,
    toolRequest: String? = null,
    toolNonce: Int = 0,
    onOpenVault: () -> Unit = {},
    onOpenHub: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenPlaylists: () -> Unit
) {
    val context = LocalContext.current
    val dao = remember { FluxDatabase.get(context).dao() }
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var bucket by remember { mutableStateOf<String?>(null) }
    val settings by FluxSettings.state.collectAsState()
    val libScope = rememberCoroutineScope()
    var grid by remember { mutableStateOf(FluxSettings.current().layoutGrid) }
    var showUrl by remember { mutableStateOf(false) }
    LaunchedEffect(streamSignal) { if (streamSignal > 0) showUrl = true }
    var showPlaylists by remember { mutableStateOf(false) }
    var showTools by remember { mutableStateOf(false) }
    var allBookmarks by remember { mutableStateOf<List<io.github.tahamerab.fluxplayer.data.Bookmark>>(emptyList()) }
    LaunchedEffect(playlistsSignal) { if (playlistsSignal > 0) showPlaylists = true }
    LaunchedEffect(showPlaylists) { if (showPlaylists) allBookmarks = dao.allBookmarks() }
    fun extractAudioOf(item: MediaItem) {
        libScope.launch {
            val tmpDir = File(context.cacheDir, "audio_extract").apply { mkdirs() }
            val tmp = File(tmpDir, "src_${item.id}")
            val copied = runCatching {
                context.contentResolver.openInputStream(item.uri)?.use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                } != null
            }.getOrDefault(false)
            val srcPath = if (!item.path.isNullOrBlank() && File(item.path).exists()) item.path
                else if (copied) tmp.absolutePath else null
            if (srcPath == null) {
                Toast.makeText(context, "Could not read that video for extraction", Toast.LENGTH_LONG).show()
            } else {
                val out = AudioExtractor.extract(context, srcPath, item.title)
                Toast.makeText(context, if (out != null) "Audio saved to Music/FluxPlayer" else "Extraction failed", Toast.LENGTH_LONG).show()
            }
        }
    }
    var searchActive by remember { mutableStateOf(false) }
    var selectMode by remember { mutableStateOf(false) }
    var sortBy by remember { mutableStateOf(FluxSettings.current().sortField) }
    val videoListState = rememberLazyListState()
    val videoGridState = rememberLazyGridState()
    var sortAsc by remember { mutableStateOf(FluxSettings.current().sortAscending) }
    var viewMode by remember { mutableStateOf(FluxSettings.current().homeView) }
    var showAllVideos by remember { mutableStateOf(FluxSettings.current().homeView == "all") }
    var treePath by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableStateOf(0) }
    val selectedIds = remember { mutableStateListOf<Long>() }
    var excludeFolder by remember { mutableStateOf<String?>(null) }
    var batchRename by remember { mutableStateOf(false) }
    var playlistPickerItems by remember { mutableStateOf<List<MediaItem>?>(null) }
    var showSelectionMenu by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var menuItem by remember { mutableStateOf<MediaItem?>(null) }
    var propsItem by remember { mutableStateOf<MediaItem?>(null) }
    var renameItem by remember { mutableStateOf<MediaItem?>(null) }
    val history by dao.historyFlow().collectAsState(initial = emptyList())
    val historyByKey = remember(history) { history.associateBy { it.mediaKey } }

    LaunchedEffect(toolNonce) {
        if (toolNonce > 0) {
            val resume = history.firstOrNull { !it.completed && it.positionMs > 5_000 }
            val resumeItem = items.firstOrNull { it.mediaKey == resume?.mediaKey }
            when (toolRequest) {
                "extract" -> if (resumeItem != null) extractAudioOf(resumeItem)
                    else Toast.makeText(context, "Play a video first", Toast.LENGTH_SHORT).show()
                "trim" -> if (resumeItem != null && resume != null) {
                    context.startActivity(PlayerActivity.intent(context, resumeItem.uri.toString(), resumeItem.title, resumeItem.mediaKey, resume.positionMs))
                    Toast.makeText(context, "Use \u22EE \u2192 Trim in the player", Toast.LENGTH_LONG).show()
                } else Toast.makeText(context, "Play a video first", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(granted, reloadTick) {
        if (granted) { loading = true; items = LibraryRepository.loadVideos(context); loading = false }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.startActivity(PlayerActivity.intent(context, uri.toString(), uri.lastPathSegment ?: "File", "file-${uri.hashCode()}"))
        }
    }

    fun selectedItems(): List<MediaItem> = items.filter { it.id in selectedIds }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        reloadTick++; selectedIds.clear()
    }
    /** Part B: optionally remove sidecar subtitle files next to a deleted video. */
    fun deleteSidecars(item: MediaItem) {
        if (!FluxSettings.current().deleteSubtitlesTogether) return
        val path = item.path ?: return
        runCatching {
            val file = java.io.File(path)
            val base = file.nameWithoutExtension
            file.parentFile?.listFiles()?.forEach { sibling ->
                if (sibling.name.startsWith(base) &&
                    sibling.extension.lowercase() in setOf("srt", "ass", "ssa", "vtt", "sub")
                ) {
                    runCatching { sibling.delete() }
                }
            }
        }
    }

    fun deleteSelected() {
        val uris = selectedItems().map { it.uri }
        if (uris.isEmpty()) return
        selectedItems().forEach { deleteSidecars(it) }
        if (Build.VERSION.SDK_INT >= 30) {
            // Scoped Storage: system delete confirmation for batch deletes.
            val pending = MediaStore.createDeleteRequest(context.contentResolver, uris)
            deleteLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
        } else {
            libScope.launch {
                var deleted = 0
                uris.forEach { deleted += runCatching { context.contentResolver.delete(it, null, null) }.getOrDefault(0) }
                Toast.makeText(context, "Deleted $deleted of ${uris.size} videos", Toast.LENGTH_LONG).show()
                selectedIds.clear(); reloadTick++
            }
        }
    }
    fun toggleSelect(item: MediaItem) {
        if (item.id in selectedIds) selectedIds.remove(item.id) else selectedIds.add(item.id)
    }


    PullToRefreshBox(isRefreshing = loading, onRefresh = { reloadTick++ }, modifier = Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        val inSubView = bucket != null || showAllVideos || (viewMode == "tree" && treePath != null)
        val barTitle = when {
            bucket != null -> bucket!!
            showAllVideos || viewMode == "all" -> "All Videos"
            viewMode == "tree" -> treePath?.substringAfterLast('/') ?: "Tree"
            else -> stringResource(R.string.folders)
        }
        if (searchActive) {
            val searchFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { searchFocus.requestFocus() }
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { searchActive = false; query = "" }) {
                    Icon(Icons.Filled.ArrowBack, "Close search", tint = MaterialTheme.colorScheme.onSurface)
                }
                TextField(
                    value = query, onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_videos), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).focusRequester(searchFocus),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface, unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        cursorColor = MaterialTheme.colorScheme.primary,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                    )
                )
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear", tint = MaterialTheme.colorScheme.onSurface) }
                }
            }
        } else {
            MxTopAppBar(
                title = barTitle,
                showBack = inSubView,
                showNav = inSubView,
                onNavClick = {
                    when {
                        bucket != null || showAllVideos -> { bucket = null; showAllVideos = false; viewMode = "folders"; FluxSettings.setHomeView("folders") }
                        viewMode == "tree" && treePath != null -> {
                            val parent = treePath!!.substringBeforeLast('/', "")
                            treePath = parent.ifEmpty { null }
                        }
                        else -> Unit
                    }
                },
                actions = {
                    IconButton(onClick = { searchActive = true }) { Icon(Icons.Filled.Search, "Search") }
                    IconButton(onClick = { showSort = true }) { Icon(Icons.Filled.ViewList, "View options") }
                    IconButton(onClick = onOpenHub) {
                        Icon(Icons.Filled.AccountCircle, "Menu & tools", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(27.dp))
                    }
                }
            )
        }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        if (selectedIds.isNotEmpty() || selectMode) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selectedIds.clear(); selectMode = false }) { Icon(Icons.Filled.Close, "Clear selection", tint = Color.White) }
                Text(if (selectedIds.isEmpty()) "Tap videos to select" else "${selectedIds.size} selected", color = Color.White, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    val sel = selectedItems()
                    if (sel.isNotEmpty()) {
                        PlayerController.setQueue(sel.map { PlayerController.QueueItem(it.uri.toString(), it.title, it.mediaKey) }, 0)
                        context.startActivity(PlayerActivity.intent(context, sel.first().uri.toString(), sel.first().title, sel.first().mediaKey, 0))
                        selectedIds.clear()
                    }
                }) { Icon(Icons.Filled.PlayArrow, "Play selection", tint = Color.White) }
                IconButton(onClick = {
                    val uris = ArrayList(selectedItems().map { it.uri })
                    if (uris.isNotEmpty()) {
                        val share = android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
                            type = "video/*"; putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, uris)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(android.content.Intent.createChooser(share, "Share videos"))
                    }
                }) { Icon(Icons.Filled.Share, "Share selection", tint = Color.White) }
                IconButton(onClick = { deleteSelected() }) { Icon(Icons.Filled.Delete, "Delete selection", tint = Color.White) }
                IconButton(onClick = { playlistPickerItems = selectedItems() }) { Icon(Icons.Filled.PlaylistAdd, "Add selection to playlist", tint = Color.White) }
                IconButton(onClick = { showSelectionMenu = true }) { Icon(Icons.Filled.MoreVert, "More actions", tint = Color.White) }
            }
        }
        if (!granted) {
            Spacer(Modifier.height(24.dp))
            Text("FluxPlayer needs permission to see the videos stored on this phone. Nothing leaves your device — the app is fully offline.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                permLauncher.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE)
            }) { Text("Allow media access") }
            return@Column
        }
        val visibleItems = remember(items, settings.excludedFolders, settings.scanRoots) {
            items.filter { item ->
                item.bucket !in settings.excludedFolders &&
                    (settings.scanRoots.isEmpty() || (item.path != null && settings.scanRoots.any { root -> item.path.startsWith(root) }))
            }
        }
        val buckets = remember(visibleItems) { visibleItems.map { it.bucket }.distinct().sorted() }
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        val filtered = visibleItems.filter {
            (bucket == null || it.bucket == bucket) && (query.isBlank() || it.title.contains(query, ignoreCase = true))
        }.let { list ->
            val sorted = when (sortBy) {
                "name", "title" -> list.sortedBy { it.title.lowercase() }
                "size" -> list.sortedBy { it.sizeBytes }
                "duration", "length" -> list.sortedBy { it.durationMs }
                "path" -> list.sortedBy { (it.path ?: it.title).lowercase() }
                "watched", "played" -> list.sortedBy { historyByKey[it.mediaKey]?.lastPlayedAt ?: 0L }
                "status" -> list.sortedBy {
                    val h = historyByKey[it.mediaKey]
                    when { h == null -> 0; h.completed -> 2; else -> 1 }
                }
                "resolution" -> list.sortedBy { it.width.toLong() * it.height }
                "fps" -> list.sortedBy { it.fps }
                "type" -> list.sortedBy { it.typeLabel.lowercase() }
                else -> list.sortedBy { it.dateAddedSec }
            }
            if (sortAsc) sorted else sorted.reversed()
        }

        fun playItem(item: MediaItem) {
            val queueItems = filtered.map { PlayerController.QueueItem(it.uri.toString(), it.title, it.mediaKey) }
            PlayerController.setQueue(queueItems, filtered.indexOf(item).coerceAtLeast(0))
            val start = if (FluxSettings.current().resumeMode == "always" &&
                !(FluxSettings.current().resumeOnlyFirst && filtered.indexOf(item) > 0)
            )
                historyByKey[item.mediaKey]?.takeIf { !it.completed }?.positionMs ?: 0 else 0
            context.startActivity(PlayerActivity.intent(context, item.uri.toString(), item.title, item.mediaKey, start))
        }
        if (viewMode == "tree" && bucket == null && !showAllVideos && query.isBlank()) {
            // Directory tree view: navigate real folders level by level.
            val allDirs = remember(visibleItems) {
                visibleItems.mapNotNull { it.path?.substringBeforeLast('/') }.distinct()
            }
            val childDirs = remember(allDirs, treePath) {
                val tp = treePath
                allDirs.filter { d ->
                    if (tp == null) true else d.startsWith("$tp/") && !d.removePrefix("$tp/").contains('/')
                }.map { d -> if (tp == null) "/" + d.trim('/').split('/').first() else d }.distinct().sorted()
            }
            val hereFiles = remember(visibleItems, treePath) {
                val tp = treePath ?: return@remember emptyList()
                visibleItems.filter { it.path?.substringBeforeLast('/') == tp }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxSize()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (treePath != null) {
                            IconButton(onClick = {
                                val parent = treePath!!.substringBeforeLast('/', "")
                                treePath = parent.ifEmpty { null }
                            }) { Icon(Icons.Filled.ArrowBack, "Up") }
                        }
                        Text(treePath ?: "Storage", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                items(childDirs) { dir ->
                    val count = visibleItems.count { (it.path ?: "").startsWith(dir) }
                    Row(
                        Modifier.fillMaxWidth().clickable { treePath = dir }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Folder, null, tint = Color(0xFF29B6F6), modifier = Modifier.size(48.dp))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(dir.substringAfterLast('/'), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$count videos · $dir", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                items(hereFiles, key = { it.id }) { item ->
                    MediaRow(item, historyByKey[item.mediaKey]?.positionMs, historyByKey[item.mediaKey]?.durationMs,
                        selected = item.id in selectedIds, onMenu = { menuItem = item },
                        onClick = { if (selectMode || selectedIds.isNotEmpty()) toggleSelect(item) else playItem(item) },
                        onLongPress = { toggleSelect(item) })
                }
            }
            return@Column
        }
        if (viewMode == "folders" && bucket == null && !showAllVideos && query.isBlank() && !searchActive) {
            // MX quick-shortcut pill row
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            ) {
                item { ShortcutPill(Icons.Filled.MusicNote, stringResource(R.string.pill_audio)) { filePicker.launch(arrayOf("audio/*")) } }
                item { ShortcutPill(Icons.Filled.Lock, stringResource(R.string.pill_privacy)) { onOpenVault() } }
                item { ShortcutPill(Icons.Filled.PlaylistPlay, stringResource(R.string.pill_playlists)) { onOpenPlaylists() } }
                item { ShortcutPill(Icons.Filled.Link, stringResource(R.string.pill_network_stream)) { showUrl = true } }
                item { ShortcutPill(Icons.Filled.Build, stringResource(R.string.pill_tools)) { showTools = true } }
            }
        }
        if (viewMode == "folders" && bucket == null && !showAllVideos && query.isBlank()) {
            // MX-style home: folders first — 3-column grid by default, list as an option
            val recentBucket = history.maxByOrNull { it.lastPlayedAt }
                ?.let { e -> items.firstOrNull { it.mediaKey == e.mediaKey }?.bucket }
            fun unwatchedIn(list: List<MediaItem>) = list.count {
                val h = historyByKey[it.mediaKey]; h == null || (!h.completed && h.positionMs <= 5_000)
            }
            if (grid) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        FolderCell(
                            name = "All videos", count = visibleItems.size,
                            unwatched = unwatchedIn(visibleItems), recent = false, movie = true,
                            onClick = { showAllVideos = true }, onLongClick = {}
                        )
                    }
                    items(buckets) { b ->
                        val inB = visibleItems.filter { it.bucket == b }
                        FolderCell(
                            name = b, count = inB.size,
                            unwatched = unwatchedIn(inB), recent = b == recentBucket, movie = false,
                            onClick = { bucket = b },
                            onLongClick = { excludeFolder = b }
                        )
                    }
                }
            } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxSize()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { showAllVideos = true }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Movie, null, tint = Color(0xFF29B6F6), modifier = Modifier.size(48.dp))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("All videos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                            Text("${visibleItems.size} videos", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                items(buckets) { b ->
                    val inB = visibleItems.filter { it.bucket == b }
                    val hasNew = inB.any { System.currentTimeMillis() - it.dateAddedSec * 1000 < 7L * 24 * 3600 * 1000 }
                    Row(
                        Modifier.fillMaxWidth().combinedClickable(onClick = { bucket = b }, onLongClick = { excludeFolder = b }).padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Folder, null, tint = Color(0xFF29B6F6), modifier = Modifier.size(48.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(b, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${inB.size} videos · ${fmtSize(inB.sumOf { it.sizeBytes })}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        if (hasNew) {
                            Text("NEW", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                                modifier = Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                        IconButton(onClick = { excludeFolder = b }) { Icon(Icons.Filled.MoreVert, "Folder options", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            }
            return@Column
        }
        if (filtered.isEmpty()) {
            Text("No videos found on this device yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 20.dp))
            return@Column
        }
        if (grid) {
            LaunchedEffect(bucket, showAllVideos, filtered.size) {
                if (FluxSettings.current().scrollToLastMedia && filtered.isNotEmpty()) {
                    val lastKey = history.firstOrNull()?.mediaKey
                    val idx = filtered.indexOfFirst { it.mediaKey == lastKey }
                    if (idx >= 0) runCatching {
                        if (grid) videoGridState.scrollToItem(idx) else videoListState.scrollToItem(idx)
                    }
                }
            }
            LazyVerticalGrid(columns = GridCells.Fixed(2), state = videoGridState, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.id }) { item ->
                    MediaCard(item, historyByKey[item.mediaKey]?.positionMs, historyByKey[item.mediaKey]?.durationMs,
                        selected = item.id in selectedIds, onMenu = { menuItem = item },
                        fields = liveSettings.viewFields, cacheThumbs = liveSettings.cacheThumbnails,
                        onThumbClick = { if (liveSettings.selectViaThumbnail) { selectMode = true; toggleSelect(item) } },
                        onClick = { if (selectMode || selectedIds.isNotEmpty()) toggleSelect(item) else playItem(item) },
                        onLongPress = { toggleSelect(item) })
                }
            }
        } else {
            LazyColumn(state = videoListState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { item ->
                    MediaRow(item, historyByKey[item.mediaKey]?.positionMs, historyByKey[item.mediaKey]?.durationMs,
                        selected = item.id in selectedIds, onMenu = { menuItem = item },
                        fields = liveSettings.viewFields, cacheThumbs = liveSettings.cacheThumbnails,
                        onThumbClick = { if (liveSettings.selectViaThumbnail) { selectMode = true; toggleSelect(item) } },
                        onClick = { if (selectMode || selectedIds.isNotEmpty()) toggleSelect(item) else playItem(item) },
                        onLongPress = { toggleSelect(item) })
                }
            }
        }
        }
    }
        // Persistent Resume FAB — jump straight back into the last video.
        val fabResume = history.firstOrNull { !it.completed && it.positionMs > 5_000 }
        if (fabResume != null && selectedIds.isEmpty() && liveSettings.floatingResumeButton) {
            FloatingActionButton(
                onClick = {
                    val item = items.firstOrNull { it.mediaKey == fabResume.mediaKey }
                    if (item != null) {
                        PlayerController.setQueue(items.map { PlayerController.QueueItem(it.uri.toString(), it.title, it.mediaKey) }, items.indexOf(item).coerceAtLeast(0))
                        context.startActivity(PlayerActivity.intent(context, item.uri.toString(), item.title, item.mediaKey, fabResume.positionMs))
                    } else {
                        context.startActivity(PlayerActivity.intent(context, fabResume.sourceUri, fabResume.title, fabResume.mediaKey, fabResume.positionMs))
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                shape = CircleShape,
                containerColor = Color(0xFF1E88E5), contentColor = Color.White
            ) { Icon(Icons.Filled.PlayArrow, "Resume") }
        }
    }

    if (showUrl) {
        val streams by dao.streamsFlow().collectAsState(initial = emptyList())
        StreamDialog(
            history = streams,
            defaultUserAgent = settings.defaultUserAgent,
            onPlay = { url, title, ua, headers ->
                libScope.launch {
                    dao.upsertStream(StreamEntry(url, title, ua, encodeHeaders(headers), System.currentTimeMillis()))
                }
                if (ua.isNotBlank()) FluxSettings.setDefaultUserAgent(ua)
                context.startActivity(
                    PlayerActivity.intent(context, url, title.ifBlank { url }, "url-${url.hashCode()}", 0,
                        ua.takeIf { it.isNotBlank() }, headers)
                )
                showUrl = false
            },
            onDeleteHistory = { u -> libScope.launch { dao.deleteStream(u) } },
            onDismiss = { showUrl = false }
        )
    }

    if (showPlaylists) {
        ModalBottomSheet(onDismissRequest = { showPlaylists = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 30.dp)) {
                Text("Playlists & Bookmarks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                val resume = history.firstOrNull { !it.completed && it.positionMs > 5_000 }
                if (resume != null) {
                    TextButton(onClick = {
                        showPlaylists = false
                        val item = items.firstOrNull { it.mediaKey == resume.mediaKey }
                        if (item != null) context.startActivity(PlayerActivity.intent(context, item.uri.toString(), item.title, item.mediaKey, resume.positionMs))
                    }) { Text("\u25B6 Continue: ${resume.title} (${fmtDur(resume.positionMs)})", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                if (allBookmarks.isEmpty()) {
                    Text("No bookmarks yet. While watching a video, open \u22EE \u2192 Bookmark to save moments here.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(allBookmarks) { bm ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    showPlaylists = false
                                    val item = items.firstOrNull { it.mediaKey == bm.mediaKey }
                                    if (item != null) context.startActivity(PlayerActivity.intent(context, item.uri.toString(), item.title, item.mediaKey, bm.timeMs))
                                }.padding(vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Bookmark, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(bm.title, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (bm.note.isNotBlank()) Text(bm.note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                }
                                Text(fmtDur(bm.timeMs), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
    if (showTools) {
        ModalBottomSheet(onDismissRequest = { showTools = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 30.dp)) {
                Text("Tools", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                val resume = history.firstOrNull { !it.completed && it.positionMs > 5_000 }
                val resumeItem = items.firstOrNull { it.mediaKey == resume?.mediaKey }
                TextButton(onClick = {
                    showTools = false
                    if (resumeItem != null) extractAudioOf(resumeItem)
                    else Toast.makeText(context, "Play a video first", Toast.LENGTH_SHORT).show()
                }) { Text("Extract audio (last played video)") }
                TextButton(onClick = {
                    showTools = false
                    if (resumeItem != null && resume != null) {
                        context.startActivity(PlayerActivity.intent(context, resumeItem.uri.toString(), resumeItem.title, resumeItem.mediaKey, resume.positionMs))
                        Toast.makeText(context, "Use \u22EE \u2192 Trim in the player", Toast.LENGTH_LONG).show()
                    } else Toast.makeText(context, "Play a video first", Toast.LENGTH_SHORT).show()
                }) { Text("Trim video (last played video)") }
                Text("Every video also has Extract audio and Properties in its \u22EE menu.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (showSort) {
        ModalBottomSheet(onDismissRequest = { showSort = false }) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                var dView by remember { mutableStateOf(viewMode) }
                var dGrid by remember { mutableStateOf(grid) }
                var dSort by remember { mutableStateOf(sortBy) }
                var dAsc by remember { mutableStateOf(sortAsc) }
                val curSettings = FluxSettings.current()
                var dFields by remember { mutableStateOf(curSettings.viewFields) }
                var dNomedia by remember { mutableStateOf(curSettings.recognizeNomedia) }
                var dHidden by remember { mutableStateOf(curSettings.showHiddenFiles) }
                var dNewTag by remember { mutableStateOf(curSettings.newTagDays > 0) }
                var fieldsOpen by remember { mutableStateOf(false) }
                var advancedOpen by remember { mutableStateOf(false) }
                Text("View", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        SectionLabelText("View Mode")
                        listOf("folders" to "All folders", "all" to "Files", "tree" to "Folders").forEach { (mode, label) ->
                            Row(Modifier.fillMaxWidth().clickable { dView = mode }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = dView == mode, onClick = { dView = mode })
                                Text(label, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        SectionLabelText("Layout")
                        listOf(false to "List", true to "Grid").forEach { (g, label) ->
                            Row(Modifier.fillMaxWidth().clickable { dGrid = g }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = dGrid == g, onClick = { dGrid = g })
                                Text(label, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                SectionLabelText("Sort")
                val sortKeys = listOf(
                    Triple("title", "Title", Icons.Filled.SortByAlpha),
                    Triple("date", "Date", Icons.Filled.CalendarMonth),
                    Triple("played", "Played time", Icons.Filled.History),
                    Triple("status", "Status", Icons.Filled.CheckCircle),
                    Triple("length", "Length", Icons.Filled.Timer),
                    Triple("size", "Size", Icons.Filled.Storage),
                    Triple("resolution", "Resolution", Icons.Filled.AspectRatio),
                    Triple("path", "Path", Icons.Filled.Folder),
                    Triple("fps", "Frame rate", Icons.Filled.Speed),
                    Triple("type", "Type", Icons.Filled.Movie)
                )
                LazyVerticalGrid(columns = GridCells.Fixed(5), modifier = Modifier.fillMaxWidth().height(118.dp)) {
                    items(sortKeys) { (key, label, icon) ->
                        Column(
                            Modifier.padding(3.dp).background(if (dSort == key) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
                                .clickable { dSort = key }.padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(icon, label, tint = if (dSort == key) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                            Text(label, style = MaterialTheme.typography.labelSmall, color = if (dSort == key) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
                val dirLabels = when (dSort) {
                    "title" -> "↑ A – Z" to "↓ Z – A"
                    "size" -> "↑ Smallest" to "↓ Largest"
                    "length" -> "↑ Shortest" to "↓ Longest"
                    "resolution", "fps" -> "↑ Lowest" to "↓ Highest"
                    else -> "↑ Oldest" to "↓ Newest"
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))) {
                    Box(Modifier.weight(1f).background(if (dAsc) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(8.dp)).clickable { dAsc = true }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(dirLabels.first, color = if (dAsc) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box(Modifier.weight(1f).background(if (!dAsc) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(8.dp)).clickable { dAsc = false }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(dirLabels.second, color = if (!dAsc) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { fieldsOpen = !fieldsOpen }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Fields", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    Icon(if (fieldsOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, "Toggle fields", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (fieldsOpen) {
                    val fieldDefs = listOf(
                        "thumbnail" to "Thumbnail", "length" to "Length", "extension" to "File extension",
                        "played" to "Played time", "resolution" to "Resolution", "framerate" to "Frame rate",
                        "path" to "Path", "size" to "Size", "date" to "Date"
                    )
                    LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxWidth().height(118.dp)) {
                        items(fieldDefs) { (key, label) ->
                            Row(Modifier.clickable { dFields = if (key in dFields) dFields - key else dFields + key }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = key in dFields, onCheckedChange = { dFields = if (it) dFields + key else dFields - key })
                                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { advancedOpen = !advancedOpen }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Advanced", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    Icon(if (advancedOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, "Toggle advanced", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (advancedOpen) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Recognize .nomedia", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        Switch(checked = dNomedia, onCheckedChange = { dNomedia = it })
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Show hidden files", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        Switch(checked = dHidden, onCheckedChange = { dHidden = it })
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Show NEW tag", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        Switch(checked = dNewTag, onCheckedChange = { dNewTag = it })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 20.dp)) {
                    TextButton(onClick = { showSort = false }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(onClick = {
                        viewMode = dView; grid = dGrid; sortBy = dSort; sortAsc = dAsc
                        bucket = null; treePath = null; showAllVideos = dView == "all"
                        FluxSettings.setHomeView(dView); FluxSettings.setLayoutGrid(dGrid); FluxSettings.setSort(dSort, dAsc)
                        FluxSettings.setViewFields(dFields); FluxSettings.setRecognizeNomedia(dNomedia)
                        FluxSettings.setShowHiddenFiles(dHidden)
                        FluxSettings.setNewTagDays(if (dNewTag) (FluxSettings.current().newTagDays.takeIf { it > 0 } ?: 7) else 0)
                        reloadTick++
                        showSort = false
                    }, modifier = Modifier.weight(1f)) { Text("Done") }
                }
            }
        }
    }

    val scope = rememberCoroutineScope()

    playlistPickerItems?.let { targets ->
        val playlists by dao.playlistsFlow().collectAsState(initial = emptyList())
        var createName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { playlistPickerItems = null },
            title = { Text("Add to playlist") },
            text = {
                Column {
                    if (playlists.isEmpty()) {
                        Text("No playlists yet — create one below.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LazyColumn(Modifier.heightIn(max = 240.dp)) {
                        items(playlists, key = { it.id }) { pl ->
                            TextButton(onClick = {
                                libScope.launch {
                                    targets.forEach { dao.addPlaylistItem(pl.id, it.mediaKey, it.uri.toString(), it.title) }
                                    Toast.makeText(context, "Added ${targets.size} video(s) to \"${pl.name}\"", Toast.LENGTH_SHORT).show()
                                }
                                playlistPickerItems = null
                            }) { Text(pl.name) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = createName, onValueChange = { createName = it },
                            label = { Text("New playlist") }, singleLine = true, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            val name = createName.trim()
                            if (name.isNotEmpty()) {
                                libScope.launch {
                                    val newId = dao.createPlaylist(name)
                                    targets.forEach { dao.addPlaylistItem(newId, it.mediaKey, it.uri.toString(), it.title) }
                                    Toast.makeText(context, "Created \"$name\" with ${targets.size} video(s)", Toast.LENGTH_SHORT).show()
                                }
                            }
                            playlistPickerItems = null
                        }) { Text("Create") }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { playlistPickerItems = null }) { Text("Cancel") } }
        )
    }
    menuItem?.let { item ->
        AlertDialog(
            onDismissRequest = { menuItem = null },
            title = { Text(item.title, maxLines = 2) },
            text = {
                Column {
                    TextButton(onClick = {
                        val queueItems = items.map { PlayerController.QueueItem(it.uri.toString(), it.title, it.mediaKey) }
                        PlayerController.setQueue(queueItems, items.indexOf(item).coerceAtLeast(0))
                        context.startActivity(PlayerActivity.intent(context, item.uri.toString(), item.title, item.mediaKey, 0))
                        menuItem = null
                    }) { Text("▶ Play") }
                    TextButton(onClick = {
                        val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "video/*"; putExtra(android.content.Intent.EXTRA_STREAM, item.uri)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(android.content.Intent.createChooser(share, "Share video"))
                        menuItem = null
                    }) { Text("Share…") }
                    TextButton(onClick = {
                        scope.launch {
                            val vault = VaultManager(context)
                            if (!vault.isPinSet()) Toast.makeText(context, "Create the vault PIN first (Vault tab)", Toast.LENGTH_LONG).show()
                            else if (vault.importUri(item.uri, item.title) != null) Toast.makeText(context, "Copied into Private Vault", Toast.LENGTH_SHORT).show()
                            else Toast.makeText(context, "Vault import failed", Toast.LENGTH_SHORT).show()
                        }
                        menuItem = null
                    }) { Text("Move a copy to Private Vault") }
                    TextButton(onClick = {
                        scope.launch {
                            val path = item.path?.takeIf { File(it).canRead() } ?: run {
                                val f = File(context.cacheDir, "extract_${item.id}")
                                context.contentResolver.openInputStream(item.uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                                f.absolutePath
                            }
                            val uri = AudioExtractor.extract(context, path, item.title)
                            Toast.makeText(context, if (uri != null) "Audio saved to Music/FluxPlayer" else "Audio extraction failed", Toast.LENGTH_LONG).show()
                        }
                        menuItem = null
                    }) { Text("Extract audio (MP3/M4A)") }
                    TextButton(onClick = { propsItem = item; menuItem = null }) { Text("Properties") }
                    TextButton(onClick = { playlistPickerItems = listOf(item); menuItem = null }) { Text("Add to playlist") }
                    if (liveSettings.allowEditing) {
                    TextButton(onClick = { renameItem = item; menuItem = null }) { Text("Rename") }
                    }
                    if (liveSettings.allowEditing) {
                    TextButton(onClick = {
                        scope.launch {
                            val deleted = runCatching { context.contentResolver.delete(item.uri, null, null) }.getOrDefault(0)
                            Toast.makeText(context, if (deleted > 0) "Deleted — reopen the library to refresh" else "Delete needs system confirmation or failed", Toast.LENGTH_LONG).show()
                        }
                        menuItem = null
                    }) { Text("Delete", color = Color(0xFFEF5350)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { menuItem = null }) { Text("Close") } }
        )
    }

    propsItem?.let { item ->
        MediaInfoDialog(item) { propsItem = null }
    }

    renameItem?.let { item ->
        var newName by remember(item.id) { mutableStateOf(item.title) }
        AlertDialog(
            onDismissRequest = { renameItem = null },
            title = { Text("Rename") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val ok = runCatching {
                            val values = android.content.ContentValues().apply {
                                put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, newName)
                            }
                            context.contentResolver.update(item.uri, values, null, null) > 0
                        }.getOrDefault(false)
                        Toast.makeText(context, if (ok) "Renamed — reopen the library to refresh" else "Rename not allowed for this file", Toast.LENGTH_LONG).show()
                    }
                    renameItem = null
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameItem = null }) { Text("Cancel") } }
        )
    }

    excludeFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { excludeFolder = null },
            title = { Text("Exclude folder?") },
            text = { Text("\"$folder\" will be hidden from the library. You can bring it back anytime in Settings → Library.") },
            confirmButton = {
                TextButton(onClick = {
                    FluxSettings.setExcludedFolders(settings.excludedFolders + folder)
                    if (bucket == folder) bucket = null
                    excludeFolder = null
                }) { Text("Exclude") }
            },
            dismissButton = { TextButton(onClick = { excludeFolder = null }) { Text("Cancel") } }
        )
    }

    if (showSelectionMenu) {
        val sel = selectedItems()
        AlertDialog(
            onDismissRequest = { showSelectionMenu = false },
            title = { Text("${sel.size} selected") },
            text = {
                Column {
                    TextButton(onClick = { batchRename = true; showSelectionMenu = false }) { Text("Rename…") }
                    TextButton(onClick = {
                        libScope.launch {
                            val vault = VaultManager(context)
                            if (!vault.isPinSet()) {
                                Toast.makeText(context, "Create the vault PIN first (Vault tab)", Toast.LENGTH_LONG).show()
                            } else {
                                var ok = 0
                                sel.forEach { if (vault.importUri(it.uri, it.title) != null) ok++ }
                                Toast.makeText(context, "Copied $ok of ${sel.size} videos into the Private Vault", Toast.LENGTH_LONG).show()
                            }
                        }
                        showSelectionMenu = false
                    }) { Text("Move copies to Private Vault") }
                    TextButton(onClick = {
                        libScope.launch {
                            val now = System.currentTimeMillis()
                            sel.forEach {
                                dao.upsertHistory(WatchEntry(it.mediaKey, it.title, it.uri.toString(), it.durationMs, it.durationMs, now, true))
                            }
                            Toast.makeText(context, "Marked ${sel.size} as watched", Toast.LENGTH_SHORT).show()
                        }
                        selectedIds.clear(); showSelectionMenu = false
                    }) { Text("Mark as watched") }
                    TextButton(onClick = {
                        libScope.launch { sel.forEach { dao.deleteHistory(it.mediaKey) } }
                        selectedIds.clear(); showSelectionMenu = false
                    }) { Text("Mark as unwatched") }
                    if (sel.size == 1) {
                        TextButton(onClick = { propsItem = sel.first(); showSelectionMenu = false }) { Text("Properties / Media Info") }
                        TextButton(onClick = {
                            val item = sel.first()
                            libScope.launch {
                                val path = item.path?.takeIf { File(it).canRead() } ?: run {
                                    val f = File(context.cacheDir, "extract_${item.id}")
                                    context.contentResolver.openInputStream(item.uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                                    f.absolutePath
                                }
                                val uri = AudioExtractor.extract(context, path, item.title)
                                Toast.makeText(context, if (uri != null) "Audio saved to Music/FluxPlayer" else "Audio extraction failed", Toast.LENGTH_LONG).show()
                            }
                            showSelectionMenu = false
                        }) { Text("Extract audio") }
                    }
                    TextButton(onClick = { showSelectionMenu = false; deleteSelected() }) { Text("Delete", color = Color(0xFFEF5350)) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showSelectionMenu = false }) { Text("Close") } }
        )
    }

    if (batchRename) {
        var baseName by remember { mutableStateOf("") }
        val sel = selectedItems()
        AlertDialog(
            onDismissRequest = { batchRename = false },
            title = { Text("Rename ${sel.size} video(s)") },
            text = {
                Column {
                    OutlinedTextField(value = baseName, onValueChange = { baseName = it }, placeholder = { Text("New name") }, singleLine = true)
                    if (sel.size > 1) Text("Files become: name 1.ext, name 2.ext, … (extensions kept)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (baseName.isNotBlank()) {
                        libScope.launch {
                            var ok = 0
                            sel.forEachIndexed { index, item ->
                                val ext = item.title.substringAfterLast('.', "")
                                val nn = (if (sel.size == 1) baseName else "$baseName ${index + 1}") + if (ext.isNotBlank()) ".$ext" else ""
                                val done = runCatching {
                                    val values = android.content.ContentValues().apply {
                                        put(MediaStore.Video.Media.DISPLAY_NAME, nn)
                                    }
                                    context.contentResolver.update(item.uri, values, null, null) > 0
                                }.getOrDefault(false)
                                if (done) ok++
                            }
                            Toast.makeText(context, "Renamed $ok of ${sel.size} (some files may be protected by the system)", Toast.LENGTH_LONG).show()
                            selectedIds.clear(); reloadTick++
                        }
                    }
                    batchRename = false
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { batchRename = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCard(item: MediaItem, posMs: Long?, durMs: Long?, selected: Boolean = false, onMenu: () -> Unit = {}, fields: Set<String> = setOf("thumbnail", "length", "extension", "played", "resolution", "framerate", "path", "size", "date"), cacheThumbs: Boolean = true, onThumbClick: (() -> Unit)? = null, onClick: () -> Unit, onLongPress: () -> Unit = {}) {
    val isNew = FluxSettings.current().newTagDays > 0 && System.currentTimeMillis() - item.dateAddedSec * 1000 < FluxSettings.current().newTagDays.toLong() * 24 * 3600 * 1000
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongPress)
    ) {
        Column {
            Box {
                if ("thumbnail" in fields && cacheThumbs) {
                    AsyncImage(model = item.uri, contentDescription = item.title, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = onThumbClick != null) { onThumbClick?.invoke() })
                } else {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = onThumbClick != null) { onThumbClick?.invoke() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Movie, item.title, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(34.dp))
                    }
                }
                if ("resolution" in fields && item.resolutionLabel.isNotEmpty())
                    Text(item.resolutionLabel, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopStart).padding(5.dp).background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                if ("length" in fields)
                Text(fmtDur(item.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                if (isNew && !selected) {
                    Text("NEW", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                }
                if (selected) {
                    Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, "Selected", tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
                if (posMs != null && durMs != null && durMs > 0) {
                    LinearProgressIndicator(
                        progress = { posMs.toFloat() / durMs },
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                        color = Color(0xFF1E88E5), trackColor = Color(0x33000000)
                    )
                }
            }
            Row(Modifier.padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.Top) {
                Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f).padding(top = 4.dp))
                IconButton(onClick = onMenu, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.MoreVert, "Video options", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
            val cardMeta = buildList {
                if ("size" in fields) add(fmtSize(item.sizeBytes))
                if ("framerate" in fields && item.fps > 0) add("${item.fps} fps")
                if ("extension" in fields && item.extension.isNotEmpty()) add(item.extension.uppercase())
                if ("date" in fields) add(java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(item.dateAddedSec * 1000)))
                if ("path" in fields && item.path != null) add(item.path.substringBeforeLast('/').substringAfterLast('/'))
                if ("played" in fields && posMs != null && posMs > 0) add("Played ${fmtDur(posMs)}")
            }
            if (cardMeta.isNotEmpty()) {
                Text(cardMeta.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
            }
        }
    }
}

/** MX quick-shortcut pill (surfaceContainer, 10dp radius, primary icon + label). */
@Composable
private fun ShortcutPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp))
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * MX folder grid cell: big folder glyph (#424C58 in dark, soft blue-grey in light),
 * coral-red unwatched-count badge at the top-right, centered name (primary blue for
 * the most recently played folder) and a muted "N videos" subtitle.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCell(
    name: String, count: Int, unwatched: Int, recent: Boolean, movie: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit
) {
    val settings by FluxSettings.state.collectAsState()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (settings.themeMode) { "light" -> false; "adaptive" -> systemDark; else -> true }
    Column(
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(74.dp), contentAlignment = Alignment.Center) {
            Icon(
                if (movie) Icons.Filled.Movie else Icons.Filled.Folder, null,
                tint = if (dark) Color(0xFF424C58) else Color(0xFFB0BEC5),
                modifier = Modifier.size(66.dp)
            )
            if (unwatched > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = 0.dp).size(20.dp)
                        .background(Color(0xFFE94560), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (unwatched > 99) "99+" else unwatched.toString(), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            name, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            color = if (recent && settings.lastMediaHighlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
        Text(
            if (count == 1) "1 video" else "$count videos",
            fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaRow(item: MediaItem, posMs: Long?, durMs: Long?, selected: Boolean = false, onMenu: () -> Unit = {}, fields: Set<String> = setOf("thumbnail", "length", "extension", "played", "resolution", "framerate", "path", "size", "date"), cacheThumbs: Boolean = true, onThumbClick: (() -> Unit)? = null, onClick: () -> Unit, onLongPress: () -> Unit = {}) {
    val isNew = FluxSettings.current().newTagDays > 0 && System.currentTimeMillis() - item.dateAddedSec * 1000 < FluxSettings.current().newTagDays.toLong() * 24 * 3600 * 1000
    Card(
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongPress)
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                if ("thumbnail" in fields && cacheThumbs) {
                    AsyncImage(model = item.uri, contentDescription = item.title, contentScale = ContentScale.Crop,
                        modifier = Modifier.width(116.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = onThumbClick != null) { onThumbClick?.invoke() })
                } else {
                    Box(Modifier.width(116.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = onThumbClick != null) { onThumbClick?.invoke() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Movie, item.title, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
                    }
                }
                if ("resolution" in fields && item.resolutionLabel.isNotEmpty())
                    Text(item.resolutionLabel, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopStart).padding(3.dp).background(Color(0xCC000000), RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
                if ("length" in fields)
                Text(fmtDur(item.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).background(Color(0xCC000000), RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
                if (posMs != null && durMs != null && durMs > 0) {
                    LinearProgressIndicator(
                        progress = { posMs.toFloat() / durMs },
                        modifier = Modifier.align(Alignment.BottomCenter).width(116.dp).height(3.dp),
                        color = Color(0xFF1E88E5), trackColor = Color(0x33000000)
                    )
                }
                if (selected) {
                    Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(20.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, "Selected", tint = Color.White, modifier = Modifier.size(13.dp))
                    }
                }
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isNew) {
                        Text("NEW", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp))
                    }
                    val rowMeta = buildList {
                        if ("path" in fields) add(item.path?.substringBeforeLast('/') ?: item.bucket)
                        if ("size" in fields) add(fmtSize(item.sizeBytes))
                        if ("date" in fields) add(java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(item.dateAddedSec * 1000)))
                        if ("framerate" in fields && item.fps > 0) add("${item.fps} fps")
                        if ("extension" in fields && item.extension.isNotEmpty()) add(item.extension.uppercase())
                        if ("played" in fields && posMs != null && posMs > 0) add("Played ${fmtDur(posMs)}")
                    }
                    Text(if (rowMeta.isEmpty()) item.bucket else rowMeta.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = onMenu) {
                Icon(Icons.Filled.MoreVert, "Video options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun VaultScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as FragmentActivity
    val vault = remember { VaultManager(context) }
    var unlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var vaultItems by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    val scope = rememberCoroutineScope()
    var vaultMenu by remember { mutableStateOf(false) }
    var changePinOpen by remember { mutableStateOf(false) }
    var curPin by remember { mutableStateOf("") }
    var changeNewPin by remember { mutableStateOf("") }
    var recoveryOpen by remember { mutableStateOf(false) }
    var recQ by remember { mutableStateOf("") }
    var recA by remember { mutableStateOf("") }
    var forgotOpen by remember { mutableStateOf(false) }
    var forgotAnswer by remember { mutableStateOf("") }
    var forgotNewPin by remember { mutableStateOf("") }
    var showLibraryPicker by remember { mutableStateOf(false) }
    var libraryItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    val pickerChecked = remember { mutableStateListOf<Long>() }
    LaunchedEffect(showLibraryPicker) {
        if (showLibraryPicker && libraryItems.isEmpty()) {
            libraryItems = LibraryRepository.loadVideos(context)
        }
    }

    fun refresh() { vaultItems = vault.items() }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val name = uri.lastPathSegment ?: "video"
                if (vault.importUri(uri, name) != null) { refresh(); Toast.makeText(context, "Imported into vault", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back") }
            Text(stringResource(R.string.vault_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.weight(1f))
            if (unlocked) {
                Box {
                    IconButton(onClick = { vaultMenu = true }) { Icon(Icons.Filled.MoreVert, "Vault options") }
                    DropdownMenu(expanded = vaultMenu, onDismissRequest = { vaultMenu = false }) {
                        DropdownMenuItem(text = { Text("Change PIN") }, onClick = { vaultMenu = false; curPin = ""; changeNewPin = ""; changePinOpen = true })
                        DropdownMenuItem(text = { Text("PIN recovery…") }, onClick = { vaultMenu = false; recQ = vault.recoveryQuestion() ?: ""; recA = ""; recoveryOpen = true })
                        DropdownMenuItem(text = { Text("Lock vault") }, onClick = { vaultMenu = false; unlocked = false })
                    }
                }
            }
        }
        Text("Media here is copied into app-private storage — invisible to the gallery and other apps.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        if (!vault.isPinSet()) {
            Text("Create a vault PIN (used when biometrics are unavailable):")
            OutlinedTextField(value = newPin, onValueChange = { newPin = it }, label = { Text("New PIN (4+ digits)") }, singleLine = true)
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                if (newPin.length >= 4) { vault.setPin(newPin); unlocked = true; refresh(); Toast.makeText(context, "Vault created", Toast.LENGTH_SHORT).show() }
            }) { Text("Create vault") }
            return@Column
        }
        if (!unlocked) {
            Button(onClick = {
                val manager = BiometricManager.from(context)
                if (manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS) {
                    val prompt = BiometricPrompt(activity, Executors.newSingleThreadExecutor(),
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                activity.runOnUiThread { unlocked = true; refresh() }
                            }
                        })
                    prompt.authenticate(
                        BiometricPrompt.PromptInfo.Builder()
                            .setTitle("Unlock FluxPlayer Vault")
                            .setNegativeButtonText("Use PIN")
                            .build()
                    )
                } else Toast.makeText(context, "Biometrics not available — use your PIN", Toast.LENGTH_SHORT).show()
            }) { Text("🔓 Unlock with biometrics") }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = pinInput, onValueChange = { pinInput = it }, label = { Text("Vault PIN") }, singleLine = true)
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                if (vault.verifyPin(pinInput)) { unlocked = true; refresh() } else Toast.makeText(context, "Wrong PIN", Toast.LENGTH_SHORT).show()
            }) { Text("Unlock with PIN") }
            if (vault.hasRecovery()) {
                TextButton(onClick = { forgotAnswer = ""; forgotNewPin = ""; forgotOpen = true }) { Text("Forgot PIN?") }
            }
            return@Column
        }
        Row {
            Button(onClick = { showLibraryPicker = true }) { Text("Select files from library") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { importPicker.launch(arrayOf("video/*", "audio/*")) }) { Text("File picker") }
        }
        Spacer(Modifier.height(10.dp))
        if (vaultItems.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(76.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                        .clickable { showLibraryPicker = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Add, "Add files", tint = Color.White, modifier = Modifier.size(38.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("Select Files To Add", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text("Your private folder is empty.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vaultItems, key = { it.id }) { item ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Private copy · ${fmtSize(vault.fileFor(item).length())}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = {
                            val f = vault.fileFor(item)
                            context.startActivity(PlayerActivity.intent(context, f.absolutePath, item.name, "vault-${item.id}", isPrivate = true))
                        }) { Icon(Icons.Filled.PlayArrow, "Play") }
                        IconButton(onClick = { vault.delete(item); refresh() }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                }
            }
        }
        if (vaultItems.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                FloatingActionButton(
                    onClick = { showLibraryPicker = true },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = Color.White
                ) { Icon(Icons.Filled.Add, "Add files") }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { unlocked = false }) { Text("Lock vault") }
    }

    if (changePinOpen) {
        AlertDialog(
            onDismissRequest = { changePinOpen = false },
            title = { Text("Change PIN") },
            text = {
                Column {
                    OutlinedTextField(value = curPin, onValueChange = { curPin = it }, label = { Text("Current PIN") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = changeNewPin, onValueChange = { changeNewPin = it }, label = { Text("New PIN (4+ digits)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (vault.verifyPin(curPin) && changeNewPin.length >= 4) {
                        vault.setPin(changeNewPin)
                        Toast.makeText(context, "PIN changed", Toast.LENGTH_SHORT).show()
                        changePinOpen = false
                    } else Toast.makeText(context, "Wrong current PIN or new PIN too short", Toast.LENGTH_SHORT).show()
                }) { Text("Change") }
            },
            dismissButton = { TextButton(onClick = { changePinOpen = false }) { Text("Cancel") } }
        )
    }
    if (recoveryOpen) {
        AlertDialog(
            onDismissRequest = { recoveryOpen = false },
            title = { Text("PIN recovery") },
            text = {
                Column {
                    Text("If you forget your PIN, answer this question to reset it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = recQ, onValueChange = { recQ = it }, label = { Text("Security question") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = recA, onValueChange = { recA = it }, label = { Text("Answer") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (recQ.isNotBlank() && recA.isNotBlank()) {
                        vault.setRecovery(recQ.trim(), recA)
                        Toast.makeText(context, "Recovery saved", Toast.LENGTH_SHORT).show()
                        recoveryOpen = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { recoveryOpen = false }) { Text("Cancel") } }
        )
    }
    if (forgotOpen) {
        AlertDialog(
            onDismissRequest = { forgotOpen = false },
            title = { Text("Reset PIN") },
            text = {
                Column {
                    Text(vault.recoveryQuestion() ?: "", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = forgotAnswer, onValueChange = { forgotAnswer = it }, label = { Text("Your answer") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = forgotNewPin, onValueChange = { forgotNewPin = it }, label = { Text("New PIN (4+ digits)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (vault.verifyRecovery(forgotAnswer) && forgotNewPin.length >= 4) {
                        vault.setPin(forgotNewPin)
                        unlocked = true; refresh()
                        Toast.makeText(context, "PIN reset — vault unlocked", Toast.LENGTH_SHORT).show()
                        forgotOpen = false
                    } else Toast.makeText(context, "Wrong answer or PIN too short", Toast.LENGTH_SHORT).show()
                }) { Text("Reset PIN") }
            },
            dismissButton = { TextButton(onClick = { forgotOpen = false }) { Text("Cancel") } }
        )
    }
    if (showLibraryPicker) {
        AlertDialog(
            onDismissRequest = { showLibraryPicker = false },
            title = { Text("Select Files To Add") },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    libraryItems.groupBy { it.bucket }.forEach { (bucket, bucketItems) ->
                        item {
                            Text(bucket, style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = 6.dp))
                        }
                        items(bucketItems, key = { it.id }) { item ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { if (item.id in pickerChecked) pickerChecked.remove(item.id) else pickerChecked.add(item.id) }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = item.id in pickerChecked,
                                    onCheckedChange = { if (it) pickerChecked.add(item.id) else pickerChecked.remove(item.id) }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                    Text(fmtSize(item.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val chosen = libraryItems.filter { it.id in pickerChecked }
                    scope.launch {
                        var added = 0
                        chosen.forEach { item ->
                            val result = item.path?.let { vault.importFile(it, item.title) }
                                ?: vault.importUri(item.uri, item.title)
                            if (result != null) added++
                        }
                        refresh()
                        Toast.makeText(context, "Added $added file(s) to the vault", Toast.LENGTH_SHORT).show()
                    }
                    pickerChecked.clear()
                    showLibraryPicker = false
                }) { Text("Add (${pickerChecked.size})") }
            },
            dismissButton = { TextButton(onClick = { showLibraryPicker = false }) { Text("Cancel") } }
        )
    }
}
