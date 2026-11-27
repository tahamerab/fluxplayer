package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.player.MxBlue

/**
 * Modern MX quick-tools: a row of 38dp circular translucent pills directly
 * beneath the player's top bar (Speed showing its live value like "1X",
 * Background Play, Rotation, Mute, PiP) plus a ">" expand pill revealing the
 * remaining tools (EQ, A–B Repeat, Sleep, Screenshot, Night Mode, Loop, Chapters).
 */
@Composable
fun PlayerQuickToolsStrip(
    loopLabel: String,
    nightOn: Boolean,
    muted: Boolean,
    rotateLabel: String,
    hasChapters: Boolean,
    speedLabel: String = "1X",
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
    var expanded by remember { mutableStateOf(false) }

    @Composable
    fun CircleTool(icon: ImageVector, active: Boolean = false, action: () -> Unit) {
        Box(
            Modifier.size(38.dp)
                .background(if (active) MxBlue else Color(0x88101820), CircleShape)
                .clickable { action() },
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(19.dp))
        }
    }

    Column(modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).background(Color(0x88101820), CircleShape).clickable { onSpeed() },
                contentAlignment = Alignment.Center
            ) {
                Text(speedLabel, color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
            CircleTool(Icons.Filled.Headset) { onBackgroundPlay() }
            CircleTool(Icons.Filled.ScreenRotation) { onRotate() }
            CircleTool(if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp, active = muted) { onMute() }
            CircleTool(Icons.Filled.PictureInPictureAlt) { onPip() }
            CircleTool(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown) { expanded = !expanded }
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleTool(Icons.Filled.GraphicEq) { onEqualizer() }
                CircleTool(Icons.Filled.Repeat) { onAbRepeat() }
                CircleTool(Icons.Filled.Bedtime) { onSleep() }
                CircleTool(Icons.Filled.PhotoCamera) { onScreenshot() }
                CircleTool(Icons.Filled.Nightlight, active = nightOn) { onNight() }
                CircleTool(Icons.Filled.Loop) { onLoop() }
                if (hasChapters) {
                    CircleTool(Icons.Filled.BookmarkBorder) { onChapters() }
                }
            }
        }
    }
}
