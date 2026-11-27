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
            val accentColor = Color(settings.accent)
            val scheme = if (settings.lightTheme) {
                lightColorScheme(primary = accentColor, background = Color(0xFFF7F5FA), surface = Color.White)
            } else {
                darkColorScheme(background = Color.Black, surface = Color(0xFF0A0A0A), primary = accentColor,
                    onBackground = Color(0xFFF2F2F2), onSurface = Color(0xFFF2F2F2))
            }
            MaterialTheme(colorScheme = scheme) {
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
    var grid by remember { mutableStateOf(true) }
    var showUrl by remember { mutableStateOf(false) }
    var sortBy by remember { mutableStateOf("date") }
    var showAllVideos by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var menuItem by remember { mutableStateOf<MediaItem?>(null) }
    var propsItem by remember { mutableStateOf<MediaItem?>(null) }
    var renameItem by remember { mutableStateOf<MediaItem?>(null) }
    val history by dao.historyFlow().collectAsState(initial = emptyList())
    val historyByKey = remember(history) { history.associateBy { it.mediaKey } }

    LaunchedEffect(granted) {
        if (granted) { loading = true; items = LibraryRepository.loadVideos(context); loading = false }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.startActivity(PlayerActivity.intent(context, uri.toString(), uri.lastPathSegment ?: "File", "file-${uri.hashCode()}"))
        }
    }


    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("FluxPlayer", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { showSort = true }) { Icon(Icons.Filled.Sort, "Sort") }
            IconButton(onClick = { filePicker.launch(arrayOf("video/*", "audio/*")) }) { Icon(Icons.Filled.FolderOpen, "Open file") }
            IconButton(onClick = { showUrl = true }) { Icon(Icons.Filled.Link, "Open URL") }
            IconButton(onClick = { grid = !grid }) { Icon(if (grid) Icons.Filled.ViewList else Icons.Filled.GridView, "Layout") }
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
        val buckets = remember(items) { items.map { it.bucket }.distinct().sorted() }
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
        val filtered = items.filter {
            (bucket == null || it.bucket == bucket) && (query.isBlank() || it.title.contains(query, ignoreCase = true))
        }.let { list ->
            when (sortBy) {
                "name" -> list.sortedBy { it.title.lowercase() }
                "size" -> list.sortedByDescending { it.sizeBytes }
                "duration" -> list.sortedByDescending { it.durationMs }
                else -> list
            }
        }

        fun playItem(item: MediaItem) {
            val queueItems = filtered.map { PlayerController.QueueItem(it.uri.toString(), it.title, it.mediaKey) }
            PlayerController.setQueue(queueItems, filtered.indexOf(item).coerceAtLeast(0))
            val start = if (FluxSettings.current().resumeMode == "always")
                historyByKey[item.mediaKey]?.takeIf { !it.completed }?.positionMs ?: 0 else 0
            context.startActivity(PlayerActivity.intent(context, item.uri.toString(), item.title, item.mediaKey, start))
        }
        if (bucket == null && !showAllVideos && query.isBlank()) {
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
                            Text("${items.size} videos", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                items(buckets) { b ->
                    val inB = items.filter { it.bucket == b }
                    val hasNew = inB.any { System.currentTimeMillis() - it.dateAddedSec * 1000 < 7L * 24 * 3600 * 1000 }
                    Row(
                        Modifier.fillMaxWidth().clickable { bucket = b }.padding(vertical = 10.dp),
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
                IconButton(onClick = { bucket = null; showAllVideos = false }) { Icon(Icons.Filled.ArrowBack, "Back to folders") }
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
                        onClick = { playItem(item) }, onLongPress = { menuItem = item })
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { item ->
                    MediaRow(item, historyByKey[item.mediaKey]?.positionMs, historyByKey[item.mediaKey]?.durationMs,
                        onClick = { playItem(item) }, onLongPress = { menuItem = item })
                }
            }
        }
    }

    if (showUrl) {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showUrl = false },
            title = { Text("Play network stream") },
            text = {
                Column {
                    OutlinedTextField(value = url, onValueChange = { url = it }, placeholder = { Text("https://… / smb://… / http://…m3u8") }, singleLine = true)
                    Text("Direct URLs, HLS and DASH streams play through libmpv. Network is used only when you start a stream.",
                        style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (url.isNotBlank()) {
                        context.startActivity(PlayerActivity.intent(context, url.trim(), url.trim(), "url-${url.hashCode()}"))
                        showUrl = false
                    }
                }) { Text("Play") }
            },
            dismissButton = { TextButton(onClick = { showUrl = false }) { Text("Cancel") } }
        )
    }

    if (showSort) {
        AlertDialog(
            onDismissRequest = { showSort = false },
            title = { Text("Sort videos by") },
            text = {
                Column {
                    listOf("date" to "Date added (newest)", "name" to "Name", "size" to "Size", "duration" to "Duration").forEach { (key, label) ->
                        TextButton(onClick = { sortBy = key; showSort = false }) {
                            Text((if (sortBy == key) "✓ " else "") + label)
                        }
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
        AlertDialog(
            onDismissRequest = { propsItem = null },
            title = { Text("Properties") },
            text = {
                Text("Name: ${item.title}\nFolder: ${item.bucket}\nSize: ${fmtSize(item.sizeBytes)}\nDuration: ${fmtDur(item.durationMs)}\nResolution: ${item.width}×${item.height}\nPath: ${item.path ?: item.uri}")
            },
            confirmButton = { TextButton(onClick = { propsItem = null }) { Text("OK") } }
        )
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCard(item: MediaItem, posMs: Long?, durMs: Long?, onClick: () -> Unit, onLongPress: () -> Unit = {}) {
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
private fun MediaRow(item: MediaItem, posMs: Long?, durMs: Long?, onClick: () -> Unit, onLongPress: () -> Unit = {}) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF121212)), modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongPress)) {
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
