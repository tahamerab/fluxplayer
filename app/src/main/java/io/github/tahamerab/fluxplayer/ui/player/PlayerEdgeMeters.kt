package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
 * Authentic MX-style vertical edge meter for brightness / volume drags:
 * icon on top, a tall thin bar filling from the bottom, live percentage below.
 * The accent shifts to orange when volume enters the >100% software-boost zone.
 */
@Composable
fun PlayerEdgeMeter(
    icon: ImageVector,
    percent: Int,
    fraction: Float,
    boost: Boolean = false,
    modifier: Modifier = Modifier
) {
    val accent = if (boost) Color(0xFFFF9800) else MxBlue
    Column(
        modifier.background(Color(0x99000000), RoundedCornerShape(22.dp)).padding(horizontal = 10.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier.height(150.dp).width(5.dp).background(Color(0xFF616161), RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(fraction.coerceIn(0f, 1f)).background(accent, RoundedCornerShape(3.dp)))
        }
        Spacer(Modifier.height(10.dp))
        Text("$percent%", color = if (boost) Color(0xFFFF9800) else Color.White, style = MaterialTheme.typography.labelMedium)
        if (boost) Text("SW Boost", color = Color(0xFFFF9800), style = MaterialTheme.typography.labelSmall)
    }
}
