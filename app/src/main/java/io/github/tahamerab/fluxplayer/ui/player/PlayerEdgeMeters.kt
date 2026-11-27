package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * MX floating pill meter, shown on the OPPOSITE side of the screen from the
 * dragging thumb (brightness drags on the left half → pill on the right;
 * volume drags on the right half → pill on the left): a sleek 42×190dp dark
 * translucent pill with the numeric level on top, a vertical rounded progress
 * bar in the middle (MX Blue, shifting to warm orange above 100% SW Boost),
 * and the Sun / Speaker icon at the bottom.
 */
@Composable
fun PlayerEdgeMeter(
    icon: ImageVector,
    percent: Int,
    fraction: Float,
    boost: Boolean = false,
    modifier: Modifier = Modifier
) {
    val accent = if (boost) Color(0xFFFF9800) else Color(0xFF2196F3)
    Column(
        modifier.width(42.dp).height(190.dp)
            .background(Color(0xBB101820), RoundedCornerShape(21.dp))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            percent.toString(),
            color = if (boost) Color(0xFFFF9800) else Color.White,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier.width(6.dp).weight(1f).background(Color(0x33FFFFFF), RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(fraction.coerceIn(0f, 1f))
                    .background(accent, RoundedCornerShape(3.dp))
            )
        }
        Spacer(Modifier.height(6.dp))
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}
