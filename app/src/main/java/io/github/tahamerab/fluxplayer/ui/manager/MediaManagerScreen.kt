package io.github.tahamerab.fluxplayer.ui.manager

import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.compose.ui.res.stringResource
import io.github.tahamerab.fluxplayer.player.PlayerActivity
import io.github.tahamerab.fluxplayer.R
import io.github.tahamerab.fluxplayer.data.FluxDatabase
import io.github.tahamerab.fluxplayer.data.LibraryRepository
import io.github.tahamerab.fluxplayer.data.MediaItem
import io.github.tahamerab.fluxplayer.player.PlayerController
import io.github.tahamerab.fluxplayer.ui.theme.MxTopAppBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun fmtSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(Locale.US, "%.2f GB", bytes / 1e9)
    bytes >= 1_000_000 -> String.format(Locale.US, "%.1f MB", bytes / 1e6)
    bytes >= 1_000 -> String.format(Locale.US, "%.0f KB", bytes / 1e3)
    else -> "$bytes B"
}

private fun fmtDur(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

/**
 * Media Manager dashboard (Part B): storage overview, quick filters
 * (Recently Played / Large Files / Recently Added), a Haven't Played grid,
 * and tabbed Video | Music lists with sorting.
 */
@Composable
fun MediaManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val dao = remember { FluxDatabase.get(context).dao() }
    val history by dao.historyFlow().collectAsState(initial = emptyList())
    var videos by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var audios by remember { mutableStateOf<List<LibraryRepository.AudioItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        videos = LibraryRepository.loadVideos(context)
        audios = LibraryRepository.loadAudio(context)
        loading = false
    }
    var filter by remember { mutableStateOf("home") }   // home|recent|large|added|unplayed
    var tab by remember { mutableStateOf(0) }          // 0 video | 1 music
    var sortKey by remember { mutableStateOf("date") }

    val historyByKey = remember(history) { history.associateBy { it.mediaKey } }
    val byRecent = remember(videos, history) {
        videos.filter { historyByKey.containsKey(it.mediaKey) }
            .sortedByDescending { historyByKey[it.mediaKey]?.lastPlayedAt ?: 0L }
    }
    val byLarge = remember(videos) { videos.sortedByDescending { it.sizeBytes } }
    val byAdded = remember(videos) { videos.sortedByDescending { it.dateAddedSec } }
    val unplayed = remember(videos, history) { videos.filter { !historyByKey.containsKey(it.mediaKey) } }

    fun playVideo(item: MediaItem, queue: List<MediaItem>) {
        PlayerController.setQueue(
            queue.map { PlayerController.QueueItem(it.uri.toString(), it.title, it.mediaKey) },
            queue.indexOf(item).coerceAtLeast(0)
        )
        val start = historyByKey[item.mediaKey]?.takeIf { !it.completed }?.positionMs ?: 0
        context.startActivity(PlayerActivity.intent(context, item.uri.toString(), item.title, item.mediaKey, start))
    }

    fun playAudio(item: LibraryRepository.AudioItem) {
        PlayerController.setQueue(listOf(PlayerController.QueueItem(item.uri.toString(), item.title, item.mediaKey)), 0)
        context.startActivity(PlayerActivity.intent(context, item.uri.toString(), item.title, item.mediaKey, 0))
    }

    val title = when (filter) {
        "recent" -> "Recently Played"
        "large" -> "Large Files"
        "added" -> "Recently Added"
        "unplayed" -> "Haven't Played"
        else -> stringResource(R.string.manager_title)
    }

    Column(Modifier.fillMaxSize()) {
        MxTopAppBar(
            title = title, showBack = true,
            onNavClick = { if (filter != "home") filter = "home" else onBack() }
        )
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        if (filter == "home") {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { Spacer(Modifier.height(2.dp)) }
                item {
                    // ---- storage overview ----
                    val stat = remember { StatFs(Environment.getDataDirectory().path) }
                    val total = stat.totalBytes
                    val free = stat.availableBytes
                    val used = total - free
                    val videoBytes = videos.sumOf { it.sizeBytes }
                    val audioBytes = audios.sumOf { it.sizeBytes }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.manager_storage), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { if (total > 0) used.toFloat() / total else 0f },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "${fmtSize(used)} used of ${fmtSize(total)} · ${fmtSize(free)} free",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Videos: ${fmtSize(videoBytes)} (${videos.size} files) · Music: ${fmtSize(audioBytes)} (${audios.size} files)",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(
                            Triple("recent", "Recently Played", Icons.Filled.History),
                            Triple("large", "Large Files", Icons.Filled.Storage),
                            Triple("added", "Recently Added", Icons.Filled.NewReleases)
                        ).forEach { (key, label, icon) ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).clickable { filter = key }
                            ) {
                                Column(Modifier.padding(vertical = 14.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(icon, label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                                    Spacer(Modifier.height(6.dp))
                                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }
                item {
                    Text("Haven't Played (${unplayed.size})", style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface)
                }
                if (unplayed.isEmpty()) {
                    item { Text("You have played everything in your library.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else {
                    item {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxWidth().heightIn(max = 1200.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(unplayed.take(20), key = { it.id }) { item ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                    modifier = Modifier.clickable { playVideo(item, unplayed) }
                                ) {
                                    Column {
                                        Box {
                                            AsyncImage(
                                                model = item.uri, contentDescription = item.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                            )
                                            Text(
                                                fmtDur(item.durationMs), color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
                                                    .background(Color(0xCC000000), RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                        Text(
                                            item.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        } else {
            // ---- filtered tabbed list ----
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Video") })
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Music") })
                Spacer(Modifier.width(16.dp))
                listOf("date" to "Date", "size" to "Size", "name" to "Name", "duration" to "Length").forEach { (k, l) ->
                    FilterChip(selected = sortKey == k, onClick = { sortKey = k }, label = { Text(l) })
                    Spacer(Modifier.width(6.dp))
                }
            }
            val baseVideos = when (filter) {
                "recent" -> byRecent
                "large" -> byLarge
                "added" -> byAdded
                else -> unplayed
            }
            val sortedVideos = when (sortKey) {
                "size" -> baseVideos.sortedByDescending { it.sizeBytes }
                "name" -> baseVideos.sortedBy { it.title.lowercase() }
                "duration" -> baseVideos.sortedByDescending { it.durationMs }
                else -> baseVideos.sortedByDescending { it.dateAddedSec }
            }
            val sortedAudio = when (sortKey) {
                "size" -> audios.sortedByDescending { it.sizeBytes }
                "name" -> audios.sortedBy { it.title.lowercase() }
                "duration" -> audios.sortedByDescending { it.durationMs }
                else -> audios.sortedByDescending { it.dateAddedSec }
            }
            if (tab == 0) {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sortedVideos, key = { it.id }) { item ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth().clickable { playVideo(item, sortedVideos) }
                        ) {
                            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(
                                    model = item.uri, contentDescription = item.title, contentScale = ContentScale.Crop,
                                    modifier = Modifier.width(104.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                                Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                    Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                    Text(
                                        "${fmtSize(item.sizeBytes)} · ${SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(item.dateAddedSec * 1000))}",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        item.path ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(fmtDur(item.durationMs), style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sortedAudio, key = { it.id }) { item ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth().clickable { playAudio(item) }
                        ) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.MusicNote, item.title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                                Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                    Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                    Text(
                                        "${item.artist} · ${fmtSize(item.sizeBytes)} · ${SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(item.dateAddedSec * 1000))}",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(fmtDur(item.durationMs), style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
