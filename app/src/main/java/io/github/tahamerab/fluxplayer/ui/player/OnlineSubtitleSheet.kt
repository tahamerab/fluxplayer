package io.github.tahamerab.fluxplayer.ui.player

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.settings.FluxSettings
import io.github.tahamerab.fluxplayer.subs.OnlineSubResult
import io.github.tahamerab.fluxplayer.subs.OnlineSubtitles
import io.github.tahamerab.fluxplayer.subs.SubtitleMemory
import kotlinx.coroutines.launch
import java.io.File

/** All languages offered by the OpenSubtitles legacy API subset we expose. */
val ONLINE_SUB_LANGS = listOf(
    "ara" to "Arabic", "eng" to "English", "fre" to "French",
    "spa" to "Spanish", "ger" to "German", "tur" to "Turkish"
)

/**
 * Online subtitles, upgraded: search by name OR by OpenSubtitles MovieHash,
 * preferred-language chips persisted in FluxSettings, and a smart one-tap
 * download that saves next to the video (or into the app subtitle library),
 * loads immediately and is remembered for the next play.
 */
@Composable
fun OnlineSubtitleSheet(
    defaultQuery: String,
    source: String,
    mediaKey: String,
    videoPath: String?,
    onDismiss: () -> Unit,
    onDownloaded: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(defaultQuery) }
    var langs by remember { mutableStateOf(FluxSettings.current().onlineSubLangs) }
    var lang by remember { mutableStateOf(langs.firstOrNull() ?: "ara") }
    var results by remember { mutableStateOf<List<OnlineSubResult>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var hashInfo by remember { mutableStateOf<Pair<String, Long>?>(null) }

    LaunchedEffect(source) {
        hashInfo = OnlineSubtitles.computeHash(context, source)
    }

    Column(Modifier.padding(16.dp)) {
        Text("Online subtitles (OpenSubtitles)", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text("Preferred languages", style = MaterialTheme.typography.bodyMedium)
        Row {
            ONLINE_SUB_LANGS.forEach { (id, name) ->
                FilterChip(
                    selected = id in langs,
                    onClick = {
                        langs = if (id in langs) langs - id else langs + id
                        if (langs.isEmpty()) langs = setOf(id)
                        FluxSettings.setOnlineSubLangs(langs)
                        if (lang !in langs) lang = langs.first()
                    },
                    label = { Text(name) },
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
        Row {
            langs.forEach { id ->
                FilterChip(
                    selected = lang == id,
                    onClick = { lang = id },
                    label = { Text(ONLINE_SUB_LANGS.firstOrNull { it.first == id }?.second ?: id) },
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            label = { Text("Movie / episode name") },
            modifier = Modifier.fillMaxWidth()
        )
        Row {
            Button(
                enabled = !busy && query.isNotBlank(),
                onClick = {
                    busy = true; status = "Searching…"
                    scope.launch {
                        results = OnlineSubtitles.search(query, lang)
                        status = if (results.isEmpty()) "No results — try the hash search or another name." else "${results.size} results"
                        busy = false
                    }
                }
            ) { Text("Search by name") }
            OutlinedButton(
                enabled = !busy && hashInfo != null,
                onClick = {
                    val (hash, size) = hashInfo!!
                    busy = true; status = "Searching by file hash…"
                    scope.launch {
                        results = OnlineSubtitles.searchByHash(hash, size, lang)
                        status = if (results.isEmpty()) "No hash match for this file." else "${results.size} hash matches"
                        busy = false
                    }
                },
                modifier = Modifier.padding(start = 8.dp)
            ) { Text("Search by hash") }
        }
        Text(
            when {
                hashInfo != null -> "File hash ready: ${hashInfo!!.first.take(12)}…"
                source.startsWith("http") -> "Hash search is unavailable for streams."
                else -> "Computing file hash…"
            },
            style = MaterialTheme.typography.bodySmall
        )
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        LazyColumn(Modifier.height(260.dp)) {
            items(results) { r ->
                TextButton(
                    onClick = {
                        busy = true
                        scope.launch {
                            val file = OnlineSubtitles.downloadSmart(context, r, videoPath, mediaKey)
                            busy = false
                            if (file != null) {
                                SubtitleMemory.remember(context, mediaKey, file.absolutePath)
                                onDownloaded(file)
                            } else {
                                Toast.makeText(context, "Download failed", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("⬇ ${r.SubFileName}  (${r.LanguageName} · ★${r.SubRating})")
                }
            }
        }
        TextButton(onClick = onDismiss) { Text("Close") }
    }
}
