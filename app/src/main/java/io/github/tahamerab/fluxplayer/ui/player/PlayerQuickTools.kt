package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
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
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tahamerab.fluxplayer.player.MxBlue

/** One entry of the MX quick-shortcut registry. */
data class QuickTool(
    val id: String,
    val label: String,
    val icon: ImageVector?,
    val active: Boolean = false
)

/** The 12 MX shortcuts, in canonical order. */
val QUICK_TOOL_ORDER = listOf(
    "rotation", "speed", "background", "loop", "mute", "shuffle",
    "equalizer", "sleep", "ab", "night", "screenshot", "pip"
)

fun quickToolLabel(id: String): String = when (id) {
    "rotation" -> "Screen Rotation"
    "speed" -> "Playback Speed"
    "background" -> "Background Play"
    "loop" -> "Loop"
    "mute" -> "Mute"
    "shuffle" -> "Shuffle"
    "equalizer" -> "Equalizer"
    "sleep" -> "Sleep Timer"
    "ab" -> "A-B Repeat"
    "night" -> "Night Mode"
    "screenshot" -> "Screenshot"
    "pip" -> "Picture-in-Picture"
    else -> id
}

fun quickToolIcon(id: String, muted: Boolean = false): ImageVector? = when (id) {
    "rotation" -> Icons.Filled.ScreenRotation
    "speed" -> Icons.Filled.Speed
    "background" -> Icons.Filled.Headset
    "loop" -> Icons.Filled.Loop
    "mute" -> if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp
    "shuffle" -> Icons.Filled.Shuffle
    "equalizer" -> Icons.Filled.GraphicEq
    "sleep" -> Icons.Filled.Bedtime
    "ab" -> Icons.Filled.Repeat
    "night" -> Icons.Filled.Nightlight
    "screenshot" -> Icons.Filled.PhotoCamera
    "pip" -> Icons.Filled.PictureInPictureAlt
    else -> null
}

/**
 * Customizable MX shortcut bar beneath the player's top bar.
 * Collapsed: the user's selected shortcuts as 38dp translucent circular pills
 * (Speed shows its live value, e.g. "1X") + a ">" expand pill.
 * Expanded: all 12 shortcuts in a labelled grid + a "Customise" tile that
 * opens the persisted 2-column checkbox selector.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerQuickToolsStrip(
    tools: List<QuickTool>,
    selectedIds: Set<String>,
    speedLabel: String,
    onTool: (String) -> Unit,
    onCustomise: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    @Composable
    fun CirclePill(tool: QuickTool) {
        Box(
            Modifier.size(38.dp)
                .background(if (tool.active) MxBlue else Color(0x88101820), CircleShape)
                .clickable { onTool(tool.id) },
            contentAlignment = Alignment.Center
        ) {
            if (tool.id == "speed") {
                Text(speedLabel, color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            } else if (tool.icon != null) {
                Icon(tool.icon, tool.label, tint = Color.White, modifier = Modifier.size(19.dp))
            }
        }
    }

    Column(modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
        if (!expanded) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                tools.filter { it.id in selectedIds }.forEach { CirclePill(it) }
                Box(
                    Modifier.size(38.dp).background(Color(0x88101820), CircleShape)
                        .clickable { expanded = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Show all shortcuts", tint = Color.White, modifier = Modifier.size(19.dp))
                }
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                maxItemsInEachRow = 6
            ) {
                tools.forEach { tool ->
                    Column(
                        Modifier.width(56.dp).clickable { onTool(tool.id) },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.size(38.dp)
                                .background(if (tool.active) MxBlue else Color(0x88101820), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (tool.id == "speed") {
                                Text(speedLabel, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            } else if (tool.icon != null) {
                                Icon(tool.icon, tool.label, tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            tool.label, color = Color.White, fontSize = 8.5.sp,
                            textAlign = TextAlign.Center, maxLines = 2, lineHeight = 10.sp
                        )
                    }
                }
                Column(
                    Modifier.width(56.dp).clickable { onCustomise() },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(38.dp).background(Color(0x88101820), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Tune, "Customise", tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.height(3.dp))
                    Text("Customise", color = Color.White, fontSize = 8.5.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 10.sp)
                }
                Column(
                    Modifier.width(56.dp).clickable { expanded = false },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(38.dp).background(Color(0x88101820), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.KeyboardArrowUp, "Collapse", tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.height(3.dp))
                    Text("Less", color = Color.White, fontSize = 8.5.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 10.sp)
                }
            }
        }
    }
}

/** The 2-column checkbox selector behind "Customise" — persisted in FluxSettings. */
@Composable
fun ShortcutsChecklist(
    selectedIds: Set<String>,
    onToggle: (String, Boolean) -> Unit
) {
    Column {
        QUICK_TOOL_ORDER.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth()) {
                pair.forEach { id ->
                    Row(
                        Modifier.weight(1f).clickable { onToggle(id, id !in selectedIds) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = id in selectedIds,
                            onCheckedChange = { onToggle(id, it) },
                            colors = CheckboxDefaults.colors(checkedColor = MxBlue, uncheckedColor = Color(0xFF8A97A6))
                        )
                        Text(quickToolLabel(id), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
