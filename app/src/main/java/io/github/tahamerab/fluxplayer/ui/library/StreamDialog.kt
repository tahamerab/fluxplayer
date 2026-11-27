package io.github.tahamerab.fluxplayer.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.data.StreamEntry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

fun encodeHeaders(lines: List<String>): String =
    runCatching { Json.encodeToString(lines.filter { it.isNotBlank() }) }.getOrDefault("[]")

fun decodeHeaders(json: String): List<String> =
    runCatching { Json.decodeFromString<List<String>>(json) }.getOrDefault(emptyList())

/**
 * MX-style Network Stream dialog: URL + optional title, custom User-Agent and
 * HTTP headers, plus one-tap replay of recent streams (persisted in stream_history).
 */
@Composable
fun StreamDialog(
    history: List<StreamEntry>,
    defaultUserAgent: String,
    onPlay: (url: String, title: String, userAgent: String, headers: List<String>) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var userAgent by remember { mutableStateOf(defaultUserAgent) }
    var headersText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Play network stream") },
        text = {
            Column {
                OutlinedTextField(value = url, onValueChange = { url = it }, placeholder = { Text("https://… / http://…m3u8 / rtsp://…") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = title, onValueChange = { title = it }, placeholder = { Text("Title (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = userAgent, onValueChange = { userAgent = it }, placeholder = { Text("User-Agent (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = headersText, onValueChange = { headersText = it },
                    placeholder = { Text("HTTP headers, one per line — e.g. Referer: https://example.com") },
                    minLines = 2, modifier = Modifier.fillMaxWidth()
                )
                if (history.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("Recent streams", style = MaterialTheme.typography.titleSmall)
                    LazyColumn(Modifier.heightIn(max = 180.dp)) {
                        items(history, key = { it.url }) { entry ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    url = entry.url; title = entry.title; userAgent = entry.userAgent
                                    headersText = decodeHeaders(entry.headersJson).joinToString("\n")
                                }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.title.ifBlank { entry.url }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                    Text(entry.url, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { onDeleteHistory(entry.url) }) { Icon(Icons.Filled.Delete, "Remove") }
                            }
                        }
                    }
                }
                Text("Direct URLs, HLS, DASH and RTSP play through libmpv. The network is used only for streams you start.",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (url.isNotBlank()) {
                    onPlay(url.trim(), title.trim(), userAgent.trim(), headersText.lines().map { it.trim() }.filter { it.contains(':') })
                }
            }) { Text("Play") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
