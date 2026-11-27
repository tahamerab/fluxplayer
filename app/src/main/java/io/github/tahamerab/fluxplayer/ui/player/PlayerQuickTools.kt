package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.player.MxBlue

/**
 * Collapsible MX quick-tools strip: one-tap pills for the player's secondary
 * tools. Every pill is wired to a real action — no dead buttons.
 */
@Composable
fun PlayerQuickToolsStrip(
    loopLabel: String,
    nightOn: Boolean,
    muted: Boolean,
    rotateLabel: String,
    hasChapters: Boolean,
    onBackgroundPlay: () -> Unit,
    onPip: () -> Unit,
    onEqualizer: () -> Unit,
    onSpeed: () -> Unit,
    onSleep: () -> Unit,
    onAbRepeat: () -> Unit,
    onLoop: () -> Unit,
    onNight: () -> Unit,
    onMute: () -> Unit,
    onScreenshot: () -> Unit,
    onRotate: () -> Unit,
    onChapters: () -> Unit,
    modifier: Modifier = Modifier
) {
    @Composable
    fun Tool(icon: ImageVector, label: String, active: Boolean = false, action: () -> Unit) {
        Row(
            Modifier.background(if (active) MxBlue else Color(0xB3000000), RoundedCornerShape(20.dp))
                .clickable { action() }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.width(8.dp))
    }
    LazyRow(modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
        item { Tool(Icons.Filled.Headset, "Background play") { onBackgroundPlay() } }
        item { Tool(Icons.Filled.PictureInPictureAlt, "PiP") { onPip() } }
        item { Tool(Icons.Filled.GraphicEq, "Equalizer") { onEqualizer() } }
        item { Tool(Icons.Filled.Speed, "Speed") { onSpeed() } }
        item { Tool(Icons.Filled.Bedtime, "Sleep") { onSleep() } }
        item { Tool(Icons.Filled.Repeat, "A–B repeat") { onAbRepeat() } }
        item { Tool(Icons.Filled.Loop, "Loop: $loopLabel") { onLoop() } }
        item { Tool(Icons.Filled.Nightlight, "Night mode", active = nightOn) { onNight() } }
        item { Tool(if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp, if (muted) "Unmute" else "Mute", active = muted) { onMute() } }
        item { Tool(Icons.Filled.PhotoCamera, "Screenshot") { onScreenshot() } }
        item { Tool(Icons.Filled.ScreenRotation, rotateLabel) { onRotate() } }
        if (hasChapters) {
            item { Tool(Icons.Filled.BookmarkBorder, "Chapters") { onChapters() } }
        }
    }
}
