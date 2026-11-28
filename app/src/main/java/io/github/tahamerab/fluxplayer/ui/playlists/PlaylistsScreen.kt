package io.github.tahamerab.fluxplayer.ui.playlists

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import io.github.tahamerab.fluxplayer.player.PlayerActivity
import io.github.tahamerab.fluxplayer.R
import io.github.tahamerab.fluxplayer.data.FluxDatabase
import io.github.tahamerab.fluxplayer.data.Playlist
import io.github.tahamerab.fluxplayer.data.PlaylistItem
import io.github.tahamerab.fluxplayer.player.PlayerController
import io.github.tahamerab.fluxplayer.ui.theme.MxTopAppBar
import kotlinx.coroutines.launch

/**
 * Real VIDEO PLAYLISTS screen (Part B): SQLite-backed playlists with create /
 * rename / delete, item reorder + removal, and sequential playback as the
 * player queue. Replaces the old bookmarks-only placeholder sheet.
 */
@Composable
fun PlaylistsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { FluxDatabase.get(context).dao() }
    val playlists by dao.playlistsFlow().collectAsState(initial = emptyList())
    var openId by remember { mutableStateOf<Long?>(null) }
    var createOpen by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }
    var menuFor by remember { mutableStateOf<Playlist?>(null) }

    var detailItems by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    var detailTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(openId, detailTick) {
        detailItems = openId?.let { dao.playlistItems(it) } ?: emptyList()
    }
    val openPlaylist = playlists.firstOrNull { it.id == openId }

    fun playFrom(items: List<PlaylistItem>, index: Int) {
        if (items.isEmpty()) return
        PlayerController.setQueue(
            items.map { PlayerController.QueueItem(it.source, it.title, it.mediaKey) },
            index.coerceIn(0, items.size - 1)
        )
        val item = items[index.coerceIn(0, items.size - 1)]
        context.startActivity(PlayerActivity.intent(context, item.source, item.title, item.mediaKey, 0))
    }

    Column(Modifier.fillMaxSize()) {
        MxTopAppBar(
            title = openPlaylist?.name ?: stringResource(R.string.playlists_title),
            showBack = true,
            onNavClick = { if (openId != null) openId = null else onBack() }
        )
        if (openId == null) {
            Button(
                onClick = { createName = ""; createOpen = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Filled.Add, "Create playlist")
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.playlists_create))
            }
            if (playlists.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No playlists yet.\nCreate one, then add videos from the library (⋮ menu or multi-select).",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                items(playlists, key = { it.id }) { pl ->
                    var count by remember(pl.id) { mutableIntStateOf(-1) }
                    LaunchedEffect(pl.id, detailTick) { count = dao.playlistItems(pl.id).size }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth().clickable { openId = pl.id }
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.PlaylistPlay, pl.name, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(pl.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (count >= 0) "$count videos" else "…",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                scope.launch { playFrom(dao.playlistItems(pl.id), 0) }
                            }) { Icon(Icons.Filled.PlayArrow, "Play playlist", tint = MaterialTheme.colorScheme.primary) }
                            Box {
                                IconButton(onClick = { menuFor = pl }) {
                                    Icon(Icons.Filled.MoreVert, "Playlist options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                DropdownMenu(expanded = menuFor == pl, onDismissRequest = { menuFor = null }) {
                                    DropdownMenuItem(text = { Text("Rename") }, onClick = {
                                        renameTarget = pl; renameText = pl.name; menuFor = null
                                    })
                                    DropdownMenuItem(text = { Text("Delete") }, onClick = {
                                        deleteTarget = pl; menuFor = null
                                    })
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // ---- playlist detail ----
            Button(
                onClick = { playFrom(detailItems, 0) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                enabled = detailItems.isNotEmpty()
            ) {
                Icon(Icons.Filled.PlayArrow, "Play all")
                Spacer(Modifier.width(8.dp))
                Text("Play all (${detailItems.size})")
            }
            if (detailItems.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("This playlist is empty.\nAdd videos from the library.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                items(detailItems, key = { it.id }) { item ->
                    var itemMenu by remember { mutableStateOf(false) }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth().clickable { playFrom(detailItems, detailItems.indexOf(item)) }
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${detailItems.indexOf(item) + 1}", style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(26.dp))
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Box {
                                IconButton(onClick = { itemMenu = true }) {
                                    Icon(Icons.Filled.MoreVert, "Item options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                DropdownMenu(expanded = itemMenu, onDismissRequest = { itemMenu = false }) {
                                    DropdownMenuItem(text = { Text("Move up") }, onClick = {
                                        val idx = detailItems.indexOf(item)
                                        scope.launch { dao.movePlaylistItem(item.playlistId, idx, idx - 1); detailTick++ }
                                        itemMenu = false
                                    })
                                    DropdownMenuItem(text = { Text("Move down") }, onClick = {
                                        val idx = detailItems.indexOf(item)
                                        scope.launch { dao.movePlaylistItem(item.playlistId, idx, idx + 1); detailTick++ }
                                        itemMenu = false
                                    })
                                    DropdownMenuItem(text = { Text("Remove") }, onClick = {
                                        scope.launch { dao.removePlaylistItem(item.id); detailTick++ }
                                        itemMenu = false
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (createOpen) {
        AlertDialog(
            onDismissRequest = { createOpen = false },
            title = { Text("New playlist") },
            text = {
                OutlinedTextField(value = createName, onValueChange = { createName = it },
                    label = { Text("Playlist name") }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = createName.trim()
                    if (name.isNotEmpty()) scope.launch { dao.createPlaylist(name) }
                    createOpen = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { createOpen = false }) { Text("Cancel") } }
        )
    }
    renameTarget?.let { pl ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(value = renameText, onValueChange = { renameText = it },
                    label = { Text("Name") }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = renameText.trim()
                    if (name.isNotEmpty()) scope.launch { dao.renamePlaylist(pl.id, name) }
                    renameTarget = null
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }
    deleteTarget?.let { pl ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete playlist") },
            text = { Text("Delete \"${pl.name}\" and its ${""}items? The videos themselves stay on your device.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { dao.deletePlaylist(pl.id) }
                    if (openId == pl.id) openId = null
                    deleteTarget = null
                    Toast.makeText(context, "Playlist deleted", Toast.LENGTH_SHORT).show()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}
