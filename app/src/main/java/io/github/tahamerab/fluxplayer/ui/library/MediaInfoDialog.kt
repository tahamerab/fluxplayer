package io.github.tahamerab.fluxplayer.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.data.MediaItem
import io.github.tahamerab.fluxplayer.tools.MediaInfo
import io.github.tahamerab.fluxplayer.tools.MediaProbe

/** MX-style Properties / Media Info dialog, probed asynchronously off the UI thread. */
@Composable
fun MediaInfoDialog(item: MediaItem, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var info by remember(item.id) { mutableStateOf<MediaInfo?>(null) }
    LaunchedEffect(item.id) { info = runCatching { MediaProbe.probe(context, item) }.getOrNull() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.title, maxLines = 2) },
        text = {
            val i = info
            if (i == null) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Reading media info…")
                }
            } else {
                Column {
                    @Composable
                    fun Row2(label: String, value: String) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(label, color = Color.Gray, modifier = Modifier.width(110.dp), style = MaterialTheme.typography.bodySmall)
                            Text(value, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row2("Container", i.container)
                    Row2("Video codec", i.videoCodec)
                    Row2("Resolution", i.resolution)
                    Row2("Frame rate", i.fps)
                    Row2("Bitrate", i.bitrate)
                    Row2("Dynamic range", i.hdr)
                    Row2("Audio", i.audioSummary)
                    Row2("Subtitles", i.subtitleSummary)
                    Row2("Duration", i.duration)
                    Row2("Size", i.size)
                    Row2("Path", i.path)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
