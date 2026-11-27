package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.player.Chapter
import io.github.tahamerab.fluxplayer.player.MxBlue

private fun fmt(sec: Double): String {
    val t = sec.toInt()
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Chapter list sheet: tap any chapter to jump straight to it. */
@Composable
fun ChaptersSheet(chapters: List<Chapter>, currentSec: Double, onSeek: (Double) -> Unit) {
    val currentIndex = chapters.indexOfLast { it.timeSec <= currentSec }
    Column(Modifier.padding(16.dp)) {
        Text("Chapters — ${chapters.size}", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.heightIn(max = 380.dp)) {
            itemsIndexed(chapters) { index, ch ->
                TextButton(onClick = { onSeek(ch.timeSec) }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "${index + 1}.  ${fmt(ch.timeSec)}   ${ch.title}",
                        color = if (index == currentIndex) MxBlue else Color.Unspecified,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}
