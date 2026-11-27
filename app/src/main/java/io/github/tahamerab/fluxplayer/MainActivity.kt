package io.github.tahamerab.fluxplayer

import android.Manifest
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.activity.result.IntentSenderRequest
import android.provider.MediaStore
import io.github.tahamerab.fluxplayer.tools.AudioExtractor
import java.io.File
import io.github.tahamerab.fluxplayer.vault.VaultItem
import io.github.tahamerab.fluxplayer.vault.VaultManager
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

private val AmoledScheme = darkColorScheme(
    background = Color.Black, surface = Color(0xFF0A0A0A),
    primary = Color(0xFF7C4DFF), onBackground = Color(0xFFF2F2F2), onSurface = Color(0xFFF2F2F2)
)

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settings by FluxSettings.state.collectAsState()
            MaterialTheme(colorScheme = FluxTheme.colorScheme(settings)) {
                FluxRoot()
            }
        }
    }
}

private enum class Tab { LIBRARY, VAULT, SETTINGS }

@Composable
private fun FluxRoot() {
    var tab by remember { mutableStateOf(Tab.LIBRARY) }
    Scaffold(
        containerColor = Color.Black,
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF0A0A0A)) {
                NavigationBarItem(selected = tab == Tab.LIBRARY, onClick = { tab = Tab.LIBRARY },
                    icon = { Icon(Icons.Filled.Movie, "Library") }, label = { Text("Library") })
                NavigationBarItem(selected = tab == Tab.VAULT, onClick = { tab = Tab.VAULT },
                    icon = { Icon(Icons.Filled.Lock, "Vault") }, label = { Text("Vault") })
                NavigationBarItem(selected = tab == Tab.SETTINGS, onClick = { tab = Tab.SETTINGS },
                    icon = { Icon(Icons.Filled.Settings, "Settings") }, label = { Text("Settings") })
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize().background(Color.Black)) {
            when (tab) {
                Tab.LIBRARY -> LibraryScreen()
                Tab.VAULT -> VaultScreen()
                Tab.SETTINGS -> SettingsScreen()
            }
        }
    }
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
private fun LibraryScreen() {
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
    var sortBy by remember { mutableStateOf(FluxSettings.current().sortField) }
    var sortAsc by remember { mutableStateOf(FluxSettings.current().sortAscending) }
    var viewMode by remember { mutableStateOf(FluxSettings.current().homeView) }
    var showAllVideos by remember { mutableStateOf(FluxSettings.current().homeView == "all") }
    var treePath by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableStateOf(0) }
    val selectedIds = remember { mutableStateListOf<Long>() }
    var excludeFolder by remember { mutableStateOf<String?>(null) }
    var batchRename by remember { mutableStateOf(false) }
    var showSelectionMenu by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var menuItem by remember { mutableStateOf<MediaItem?>(null) }
    var propsItem by remember { mutableStateOf<MediaItem?>(null) }
    var renameItem by remember { mutableStateOf<MediaItem?>(null) }
    val history by dao.historyFlow().collectAsState(initial = emptyList())
    val historyByKey = remember(history) { history.associateBy { it.mediaKey } }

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
    fun deleteSelected() {
        val uris = selectedItems().map { it.uri }
        if (uris.isEmpty()) return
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
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("FluxPlayer", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { showSort = true }) { Icon(Icons.Filled.Sort, "Sort") }
            IconButton(onClick = { filePicker.launch(arrayOf("video/*", "audio/*")) }) { Icon(Icons.Filled.FolderOpen, "Open file") }
            IconButton(onClick = { showUrl = true }) { Icon(Icons.Filled.Link, "Open URL") }
            IconButton(onClick = { grid = !grid; FluxSettings.setLayoutGrid(grid) }) { Icon(if (grid) Icons.Filled.ViewList else Icons.Filled.GridView, "Layout") }
        }
        if (selectedIds.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF03A9F4), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selectedIds.clear() }) { Icon(Icons.Filled.Close, "Clear selection", tint = Color.White) }
                Text("${selectedIds.size} selected", color = Color.White, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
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
                IconButton(onClick = { showSelectionMenu = true }) { Icon(Icons.Filled.MoreVert, "More actions", tint = Color.White) }
            }
        }
        if (!granted) {
            Spacer(Modifier.height(24.dp))
            Text("FluxPlayer needs permission to see the videos stored on this phone. Nothing leaves your device — the app is fully offline.", color = Color.LightGray)
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                permLauncher.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE)
            }) { Text("Allow media access") }
            return@Column
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("Search videos…") },
            leadingIcon = { Icon(Icons.Filled.Search, "Search") },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        )
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            listOf("folders" to "Folders", "all" to "All videos", "tree" to "Tree").forEach { (mode, label) ->
                FilterChip(
                    selected = viewMode == mode,
                    onClick = {
                        viewMode = mode; FluxSettings.setHomeView(mode)
                        bucket = null; treePath = null; showAllVideos = mode == "all"
                    },
                    label = { Text(label) }
                )
                Spacer(Modifier.width(6.dp))
            }
        }
        val visibleItems = remember(items, settings.excludedFolders, settings.scanRoots) {
            items.filter { item ->
                item.bucket !in settings.excludedFolders &&
                    (settings.scanRoots.isEmpty() || (item.path != null && settings.scanRoots.any { root -> item.path.startsWith(root) }))
            }
        }
        val buckets = remember(visibleItems) { visibleItems.map { it.bucket }.distinct().sorted() }
        // Resume banner
        val resume = history.firstOrNull { !it.completed && it.positionMs > 5_000 }
        if (resume != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1035)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable {
                    val item = items.firstOrNull { it.mediaKey == resume.mediaKey }
                    if (item != null) {
                        val queueItems = items.map { PlayerController.QueueItem(it.uri.toString(), it.title, it.mediaKey) }
                        PlayerController.setQueue(queueItems, items.indexOf(item).coerceAtLeast(0))
                        context.startActivity(PlayerActivity.intent(context, item.uri.toString(), item.title, item.mediaKey, resume.positionMs))
                    } else context.startActivity(PlayerActivity.intent(context, resume.sourceUri, resume.title, resume.mediaKey, resume.positionMs))
                }
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("▶ Continue watching", color = Color(0xFFB388FF), style = MaterialTheme.typography.labelLarge)
                    Text(resume.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LinearProgressIndicator(
                        progress = { if (resume.durationMs > 0) resume.positionMs.toFloat() / resume.durationMs else 0f },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    )
                    Text("${fmtDur(resume.positionMs)} of ${fmtDur(resume.durationMs)}", style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
                }
            }
        }
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        val filtered = visibleItems.filter {
            (bucket == null || it.bucket == bucket) && (query.isBlank() || it.title.contains(query, ignoreCase = true))
        }.let { list ->
            val sorted = when (sortBy) {
                "name" -> list.sortedBy { it.title.lowercase() }
                "size" -> list.sortedBy { it.sizeBytes }
                "duration" -> list.sortedBy { it.durationMs }
                "path" -> list.sortedBy { (it.path ?: it.title).lowercase() }
                "watched" -> list.sortedBy { historyByKey[it.mediaKey]?.lastPlayedAt ?: 0L }
                else -> list.sortedBy { it.dateAddedSec }
            }
            if (sortAsc) sorted else sorted.reversed()
        }

        fun playItem(item: MediaItem) {
            val queueItems = filtered.map { PlayerController.QueueItem(it.uri.toString(), it.title, it.mediaKey) }
            PlayerController.setQueue(queueItems, filtered.indexOf(item).coerceAtLeast(0))
            val start = if (FluxSettings.current().resumeMode == "always")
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
                        Icon(Icons.Filled.Folder, null, tint = Color(0xFF03A9F4), modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(dir.substringAfterLast('/'), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$count videos · $dir", color = Color.Gray, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                items(hereFiles, key = { it.id }) { item ->
                    MediaRow(item, historyByKey[item.mediaKey]?.positionMs, historyByKey[item.mediaKey]?.durationMs,
                        selected = item.id in selectedIds,
                        onClick = { if (selectedIds.isNotEmpty()) toggleSelect(item) else playItem(item) },
                        onLongPress = { toggleSelect(item) })
                }
            }
            return@Column
        }
        if (viewMode == "folders" && bucket == null && !showAllVideos && query.isBlank()) {
            // MX-style home: folders first, like MX Player
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxSize()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { showAllVideos = true }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Movie, null, tint = Color(0xFF03A9F4), modifier = Modifier.size(42.dp))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("All videos", style = MaterialTheme.typography.titleMedium)
                            Text("${visibleItems.size} videos", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                items(buckets) { b ->
                    val inB = visibleItems.filter { it.bucket == b }
                    val hasNew = inB.any { System.currentTimeMillis() - it.dateAddedSec * 1000 < 7L * 24 * 3600 * 1000 }
                    Row(
                        Modifier.fillMaxWidth().combinedClickable(onClick = { bucket = b }, onLongClick = { excludeFolder = b }).padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Folder, null, tint = Color(0xFF03A9F4), modifier = Modifier.size(42.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(b, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${inB.size} videos · ${fmtSize(inB.sumOf { it.sizeBytes })}", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                        }
                        if (hasNew) {
                            Text("NEW", color = Color.White, style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.background(Color(0xFF03A9F4), RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                        }
                    }
                }
            }
            return@Column
        }
        if (bucket != null || showAllVideos) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { bucket = null; showAllVideos = false; viewMode = "folders"; FluxSettings.setHomeView("folders") }) { Icon(Icons.Filled.ArrowBack, "Back to folders") }
                Text(bucket ?: "All videos", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (filtered.isEmpty()) {
            Text("No videos found on this device yet.", color = Color.Gray, modifier = Modifier.padding(top = 20.dp))
            return@Column
        }
        if (grid) {
            LazyVerticalGrid(columns = GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.id }) { item ->
                    MediaCard(item, historyByKey[item.mediaKey]?.positionMs, historyByKey[item.mediaKey]?.durationMs,
                        selected = item.id in selectedIds,
                        onClick = { if (selectedIds.isNotEmpty()) toggleSelect(item) else playItem(item) },
                        onLongPress = { toggleSelect(item) })
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { item ->
                    MediaRow(item, historyByKey[item.mediaKey]?.positionMs, historyByKey[item.mediaKey]?.durationMs,
                        selected = item.id in selectedIds,
                        onClick = { if (selectedIds.isNotEmpty()) toggleSelect(item) else playItem(item) },
                        onLongPress = { toggleSelect(item) })
                }
            }
        }
    }
        // Persistent Resume FAB — jump straight back into the last video.
        val fabResume = history.firstOrNull { !it.completed && it.positionMs > 5_000 }
        if (fabResume != null && selectedIds.isEmpty()) {
            ExtendedFloatingActionButton(
                onClick = {
                    val item = items.firstOrNull { it.mediaKey == fabResume.mediaKey }
                    if (item != null) {
                        PlayerController.setQueue(items.map { PlayerController.QueueItem(it.uri.toString(), it.title, it.mediaKey) }, items.indexOf(item).coerceAtLeast(0))
                        context.startActivity(PlayerActivity.intent(context, item.uri.toString(), item.title, item.mediaKey, fabResume.positionMs))
                    } else {
                        context.startActivity(PlayerActivity.intent(context, fabResume.sourceUri, fabResume.title, fabResume.mediaKey, fabResume.positionMs))
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp),
                containerColor = Color(0xFF03A9F4), contentColor = Color.White
            ) { Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Resume") }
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

    if (showSort) {
        AlertDialog(
            onDismissRequest = { showSort = false },
            title = { Text("Sort videos by") },
            text = {
                Column {
                    listOf(
                        "date" to "Date added", "name" to "Name", "size" to "Size",
                        "duration" to "Duration", "path" to "Path", "watched" to "Watch status"
                    ).forEach { (key, label) ->
                        TextButton(onClick = { sortBy = key; FluxSettings.setSort(key, sortAsc); showSort = false }) {
                            Text((if (sortBy == key) "✓ " else "") + label)
                        }
                    }
                    TextButton(onClick = { sortAsc = !sortAsc; FluxSettings.setSort(sortBy, sortAsc) }) {
                        Text("Order: " + if (sortAsc) "Ascending ↑" else "Descending ↓")
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showSort = false }) { Text("Close") } }
        )
    }

    val scope = rememberCoroutineScope()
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
                    TextButton(onClick = { renameItem = item; menuItem = null }) { Text("Rename") }
                    TextButton(onClick = {
                        scope.launch {
                            val deleted = runCatching { context.contentResolver.delete(item.uri, null, null) }.getOrDefault(0)
                            Toast.makeText(context, if (deleted > 0) "Deleted — reopen the library to refresh" else "Delete needs system confirmation or failed", Toast.LENGTH_LONG).show()
                        }
                        menuItem = null
                    }) { Text("Delete", color = Color(0xFFEF5350)) }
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
                    if (sel.size > 1) Text("Files become: name 1.ext, name 2.ext, … (extensions kept)", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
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
private fun MediaCard(item: MediaItem, posMs: Long?, durMs: Long?, selected: Boolean = false, onClick: () -> Unit, onLongPress: () -> Unit = {}) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF121212)), modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongPress)) {
        Column {
            Box {
                AsyncImage(model = item.uri, contentDescription = item.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF1E1E1E)))
                Row(Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
                    if (item.resolutionLabel.isNotEmpty())
                        Text(item.resolutionLabel, color = Color.White, style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.background(Color(0xCC000000)).padding(horizontal = 4.dp, vertical = 1.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(fmtDur(item.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.background(Color(0xCC000000)).padding(horizontal = 4.dp, vertical = 1.dp))
                }
                if (System.currentTimeMillis() - item.dateAddedSec * 1000 < 7L * 24 * 3600 * 1000) {
                    Text("NEW", color = Color.White, style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.align(Alignment.TopStart).padding(5.dp).background(Color(0xFF03A9F4), RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                }
                if (selected) {
                    Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).background(Color(0xFF03A9F4), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, "Selected", tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }
            Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            if (posMs != null && durMs != null && durMs > 0) {
                LinearProgressIndicator(progress = { posMs.toFloat() / durMs }, modifier = Modifier.fillMaxWidth().height(3.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaRow(item: MediaItem, posMs: Long?, durMs: Long?, selected: Boolean = false, onClick: () -> Unit, onLongPress: () -> Unit = {}) {
    Card(colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFF0D2C40) else Color(0xFF121212)), modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongPress)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(model = item.uri, contentDescription = item.title, contentScale = ContentScale.Crop,
                modifier = Modifier.width(110.dp).aspectRatio(16f / 9f).background(Color(0xFF1E1E1E)))
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text("${item.bucket} · ${fmtDur(item.durationMs)} · ${fmtSize(item.sizeBytes)}${if (item.resolutionLabel.isNotEmpty()) " · ${item.resolutionLabel}" else ""}",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                if (posMs != null && durMs != null && durMs > 0) {
                    LinearProgressIndicator(progress = { posMs.toFloat() / durMs }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun VaultScreen() {
    val context = LocalContext.current
    val activity = context as FragmentActivity
    val vault = remember { VaultManager(context) }
    var unlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var vaultItems by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    val scope = rememberCoroutineScope()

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
        Text("Private Vault", style = MaterialTheme.typography.headlineSmall)
        Text("Media here is copied into app-private storage — invisible to the gallery and other apps.",
            style = MaterialTheme.typography.bodySmall, color = Color.Gray)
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
            return@Column
        }
        Button(onClick = { importPicker.launch(arrayOf("video/*", "audio/*")) }) { Text("Import media into vault") }
        Spacer(Modifier.height(10.dp))
        if (vaultItems.isEmpty()) Text("Vault is empty.", color = Color.Gray)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vaultItems, key = { it.id }) { item ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF121212)), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Private copy · ${fmtSize(vault.fileFor(item).length())}", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                        }
                        IconButton(onClick = {
                            val f = vault.fileFor(item)
                            context.startActivity(PlayerActivity.intent(context, f.absolutePath, item.name, "vault-${item.id}"))
                        }) { Icon(Icons.Filled.PlayArrow, "Play") }
                        IconButton(onClick = { vault.delete(item); refresh() }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { unlocked = false }) { Text("Lock vault") }
    }
}

@Composable
private fun SettingsScreen() {
    val context = LocalContext.current
    val dao = remember { FluxDatabase.get(context).dao() }
    val scope = rememberCoroutineScope()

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

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(14.dp))
        Text("Backup & restore", style = MaterialTheme.typography.titleMedium)
        Text("Exports your watch history and bookmarks as one local JSON file. No cloud, no account.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        Row {
            Button(onClick = { exportLauncher.launch("fluxplayer-backup.json") }) { Text("Export backup") }
            Spacer(Modifier.width(10.dp))
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("Import backup") }
        }
        Spacer(Modifier.height(22.dp))
        Text("Playback", style = MaterialTheme.typography.titleMedium)
        val settings by FluxSettings.state.collectAsState()
        Text("Double-tap seek amount", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        Row {
            listOf(5, 10, 15, 30).forEach { sec ->
                FilterChip(selected = settings.seekSeconds == sec, onClick = { FluxSettings.setSeekSeconds(sec) }, label = { Text("${sec}s") })
                Spacer(Modifier.width(6.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Resume behaviour", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        Row {
            listOf("ask" to "Ask me", "always" to "Always resume", "never" to "Start over").forEach { (mode, label) ->
                FilterChip(selected = settings.resumeMode == mode, onClick = { FluxSettings.setResumeMode(mode) }, label = { Text(label) })
                Spacer(Modifier.width(6.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Default decoder", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        Row {
            listOf("hwplus" to "HW+", "hw" to "HW", "sw" to "SW").forEach { (mode, label) ->
                FilterChip(selected = settings.decoderMode == mode, onClick = { FluxSettings.setDecoderMode(mode) }, label = { Text(label) })
                Spacer(Modifier.width(6.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Follow system brightness", modifier = Modifier.weight(1f))
            Switch(checked = settings.followSystemBrightness, onCheckedChange = { FluxSettings.setFollowSystemBrightness(it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Volume boost up to 200%", modifier = Modifier.weight(1f))
            Switch(checked = settings.volumeBoost, onCheckedChange = { FluxSettings.setVolumeBoost(it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Double-tap center = Play/Pause", modifier = Modifier.weight(1f))
            Switch(checked = settings.doubleTapCenterPlayPause, onCheckedChange = { FluxSettings.setDoubleTapCenterPlayPause(it) })
        }
        Text("Seek gesture sensitivity", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        Row {
            listOf(0.5f to "0.5x", 1.0f to "1x", 2.0f to "2x").forEach { (v, label) ->
                FilterChip(selected = settings.seekSensitivity == v, onClick = { FluxSettings.setSeekSensitivity(v) }, label = { Text(label) })
                Spacer(Modifier.width(6.dp))
            }
        }
        Text("Screen lock type", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        Row {
            listOf("standard" to "Standard Lock", "kids" to "Kids Lock").forEach { (mode, label) ->
                FilterChip(selected = settings.lockMode == mode, onClick = { FluxSettings.setLockMode(mode) }, label = { Text(label) })
                Spacer(Modifier.width(6.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Kids Lock touch effects", modifier = Modifier.weight(1f))
            Switch(checked = settings.kidsTouchEffects, onCheckedChange = { FluxSettings.setKidsTouchEffects(it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Subtitle gestures (drag on subtitles)", modifier = Modifier.weight(1f))
            Switch(checked = settings.subGestures, onCheckedChange = { FluxSettings.setSubGestures(it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Show remaining time", modifier = Modifier.weight(1f))
            Switch(checked = settings.showRemainingTime, onCheckedChange = { FluxSettings.setShowRemainingTime(it) })
        }
        Spacer(Modifier.height(22.dp))
        Text("Appearance", style = MaterialTheme.typography.titleMedium)
        Row {
            listOf(0xFF03A9F4L to "MX Blue", 0xFF7C4DFFL to "Violet", 0xFF00BFA5L to "Teal", 0xFFFFB300L to "Amber", 0xFFE53935L to "Red", 0xFF43A047L to "Green", 0xFF1E88E5L to "Blue").forEach { (hex, name) ->
                FilterChip(selected = settings.accent == hex, onClick = { FluxSettings.setAccent(hex) }, label = { Text(name) })
                Spacer(Modifier.width(6.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Light theme (library)", modifier = Modifier.weight(1f))
            Switch(checked = settings.lightTheme, onCheckedChange = { FluxSettings.setLightTheme(it) })
        }
        Spacer(Modifier.height(22.dp))
        Text("Watch history", style = MaterialTheme.typography.titleMedium)
        val historyList by dao.historyFlow().collectAsState(initial = emptyList())
        if (historyList.isEmpty()) Text("Nothing watched yet.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        historyList.take(15).forEach { entry ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text("${fmtDur(entry.positionMs)} / ${fmtDur(entry.durationMs)}", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
                IconButton(onClick = { scope.launch { dao.deleteHistory(entry.mediaKey) } }) { Icon(Icons.Filled.Delete, "Remove") }
            }
        }
        Spacer(Modifier.height(22.dp))
        Text("Library", style = MaterialTheme.typography.titleMedium)
        Text("Home view", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        Row {
            listOf("folders" to "Folders", "all" to "All videos", "tree" to "Tree").forEach { (mode, label) ->
                FilterChip(selected = settings.homeView == mode, onClick = { FluxSettings.setHomeView(mode) }, label = { Text(label) })
                Spacer(Modifier.width(6.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Theme", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        Row {
            listOf("dark" to "Dark", "light" to "Light", "black" to "True black").forEach { (mode, label) ->
                FilterChip(selected = settings.themeMode == mode, onClick = { FluxSettings.setThemeMode(mode) }, label = { Text(label) })
                Spacer(Modifier.width(6.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Excluded folders", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        if (settings.excludedFolders.isEmpty()) {
            Text("None — long-press a folder in the library to exclude it.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        } else {
            settings.excludedFolders.sorted().forEach { folder ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(folder, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { FluxSettings.setExcludedFolders(settings.excludedFolders - folder) }) { Text("Show again") }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Custom scan roots", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        Text("When set, only videos under these path prefixes appear in the library.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        settings.scanRoots.sorted().forEach { root ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(root, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { FluxSettings.setScanRoots(settings.scanRoots - root) }) { Text("Remove") }
            }
        }
        var rootInput by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = rootInput, onValueChange = { rootInput = it }, placeholder = { Text("/storage/emulated/0/Movies") },
                singleLine = true, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                if (rootInput.isNotBlank()) { FluxSettings.setScanRoots(settings.scanRoots + rootInput.trim()); rootInput = "" }
            }) { Text("Add") }
        }
        Spacer(Modifier.height(6.dp))
        Text("Default User-Agent for streams", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        var uaInput by remember(settings.defaultUserAgent) { mutableStateOf(settings.defaultUserAgent) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = uaInput, onValueChange = { uaInput = it }, placeholder = { Text("Mozilla/5.0 …") },
                singleLine = true, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { FluxSettings.setDefaultUserAgent(uaInput.trim()) }) { Text("Save") }
        }
        Spacer(Modifier.height(22.dp))
        Text("Data", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = {
            scope.launch { dao.clearHistory(); Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show() }
        }) { Text("Clear watch history") }
        Spacer(Modifier.height(22.dp))
        Text("About", style = MaterialTheme.typography.titleMedium)
        Text("FluxPlayer 1.0.0 — FOSS, offline-first media player.\nEngine: libmpv (mpv 0.42) via io.github.midasvo:libmpv.\nZero ads, zero analytics, zero telemetry. Network is touched only when you open a stream URL yourself.",
            color = Color.Gray, style = MaterialTheme.typography.bodySmall)
    }
}
