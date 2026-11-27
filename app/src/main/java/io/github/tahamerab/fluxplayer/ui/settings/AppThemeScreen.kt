package io.github.tahamerab.fluxplayer.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tahamerab.fluxplayer.settings.FluxSettings
import io.github.tahamerab.fluxplayer.ui.theme.MxTopAppBar

private data class ThemeModeCard(val id: String, val label: String, val desc: String)
private data class Swatch(val id: String, val label: String, val accent: Long, val twoToneBg: Long? = null, val forceMode: String? = null)

private val MODE_CARDS = listOf(
    ThemeModeCard("adaptive", "Adaptive", "Follows your Android system dark/light mode"),
    ThemeModeCard("dark", "Dark Theme", "MX signature navy-slate night theme"),
    ThemeModeCard("light", "Light Theme", "Soft light sky theme for daytime"),
    ThemeModeCard("amoled", "Amoled Black", "Pure black — saves battery on AMOLED screens")
)

private val SWATCHES = listOf(
    Swatch("mxblue", "MX Blue", 0xFF2196F3),
    Swatch("sky", "Sky", 0xFF03A9F4),
    Swatch("cyan", "Cyan", 0xFF00BCD4),
    Swatch("teal", "Teal", 0xFF009688),
    Swatch("emerald", "Emerald", 0xFF4CAF50),
    Swatch("orange", "Orange", 0xFFFF9800),
    Swatch("red", "Red", 0xFFF44336),
    Swatch("rose", "Rose", 0xFFE91E63),
    Swatch("purple", "Purple", 0xFF9C27B0),
    Swatch("amber", "Amber", 0xFFFFC107),
    Swatch("midnight", "Midnight", 0xFF2196F3, twoToneBg = 0xFF101820, forceMode = "dark"),
    Swatch("amoledred", "Amoled Red", 0xFFE94560, twoToneBg = 0xFF000000, forceMode = "amoled")
)

/** Small hand-drawn sky scenes for the four theme modes. */
@Composable
private fun ModeArtwork(id: String, modifier: Modifier = Modifier) {
    Canvas(modifier.background(if (id == "light") Color(0xFFAEE3FA) else if (id == "amoled") Color.Black else Color(0xFF101820))) {
        val w = size.width; val h = size.height
        fun stars(seed: Int) {
            var x = seed
            repeat(14) {
                x = (x * 1103515245 + 12345) and 0x7fffffff
                val sx = (x % 100) / 100f * w
                x = (x * 1103515245 + 12345) and 0x7fffffff
                val sy = (x % 55) / 100f * h
                drawCircle(Color.White.copy(alpha = 0.85f), radius = 1.6f, center = Offset(sx, sy))
            }
        }
        when (id) {
            "adaptive" -> {
                // right half = night
                drawRect(Color(0xFF101820), topLeft = Offset(w / 2, 0f), size = androidx.compose.ui.geometry.Size(w / 2, h))
                drawCircle(Color(0xFFFFD54F), radius = 13f, center = Offset(w * 0.22f, h * 0.3f))
                stars(7)
                drawCircle(Color(0xFFF4F7FA), radius = 10f, center = Offset(w * 0.78f, h * 0.28f))
                drawCircle(Color(0xFF101820), radius = 9f, center = Offset(w * 0.82f, h * 0.24f))
                val hills = Path().apply {
                    moveTo(0f, h); lineTo(0f, h * 0.78f); quadraticBezierTo(w * 0.3f, h * 0.6f, w * 0.55f, h * 0.8f)
                    quadraticBezierTo(w * 0.8f, h * 0.95f, w, h * 0.78f); lineTo(w, h); close()
                }
                drawPath(hills, Color(0xFF2E7D32).copy(alpha = 0.55f))
            }
            "dark" -> {
                stars(21)
                drawCircle(Color(0xFFF4F7FA), radius = 13f, center = Offset(w * 0.72f, h * 0.3f))
                drawCircle(Color(0xFF101820), radius = 11.5f, center = Offset(w * 0.78f, h * 0.24f))
                val hills = Path().apply {
                    moveTo(0f, h); lineTo(0f, h * 0.82f); quadraticBezierTo(w * 0.35f, h * 0.62f, w * 0.62f, h * 0.84f)
                    quadraticBezierTo(w * 0.85f, h * 0.98f, w, h * 0.8f); lineTo(w, h); close()
                }
                drawPath(hills, Color(0xFF1A2330))
            }
            "light" -> {
                drawCircle(Color(0xFFFFD54F), radius = 15f, center = Offset(w * 0.76f, h * 0.3f))
                val hills = Path().apply {
                    moveTo(0f, h); lineTo(0f, h * 0.8f); quadraticBezierTo(w * 0.3f, h * 0.6f, w * 0.58f, h * 0.82f)
                    quadraticBezierTo(w * 0.82f, h * 0.97f, w, h * 0.78f); lineTo(w, h); close()
                }
                drawPath(hills, Color(0xFF81C784))
                val hills2 = Path().apply {
                    moveTo(0f, h); lineTo(0f, h * 0.9f); quadraticBezierTo(w * 0.45f, h * 0.74f, w, h * 0.92f); lineTo(w, h); close()
                }
                drawPath(hills2, Color(0xFF66BB6A))
            }
            else -> { // amoled
                stars(42)
                val mountains = Path().apply {
                    moveTo(0f, h); lineTo(w * 0.22f, h * 0.52f); lineTo(w * 0.42f, h * 0.8f)
                    lineTo(w * 0.62f, h * 0.45f); lineTo(w * 0.84f, h * 0.78f); lineTo(w, h * 0.6f); lineTo(w, h); close()
                }
                drawPath(mountains, Color(0xFF1C212A))
            }
        }
    }
}

/**
 * The MX App Theme screen: a 2×2 grid of illustrated theme-mode cards
 * (Adaptive / Dark / Light / AMOLED) with a green "Using" pill on the active
 * one, then the Classic Themes accent swatch grid.
 */
@Composable
fun AppThemeScreen(onBack: () -> Unit) {
    val settings by FluxSettings.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        MxTopAppBar(title = "App Theme", showBack = true, onNavClick = onBack)
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxWidth().height(330.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
                ) {
                    items(MODE_CARDS) { card ->
                        val active = settings.themeMode == card.id
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .then(if (active) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp)) else Modifier)
                                .clickable { FluxSettings.setThemeMode(card.id) }
                                .padding(8.dp)
                        ) {
                            Box(Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(10.dp))) {
                                ModeArtwork(card.id, Modifier.fillMaxSize())
                                if (active) {
                                    Text(
                                        "Using", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                            .background(Color(0xFF4CAF50), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(card.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            Text(card.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                    }
                }
            }
            item {
                Text(
                    "Classic Themes",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 18.dp, bottom = 10.dp)
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(6),
                    modifier = Modifier.fillMaxWidth().height(168.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
                ) {
                    items(SWATCHES) { sw ->
                        val selected = settings.classicSwatch == sw.id
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(46.dp).clip(RoundedCornerShape(10.dp))
                                    .then(if (selected) Modifier.border(2.5.dp, Color.White, RoundedCornerShape(10.dp)) else Modifier)
                                    .clickable {
                                        FluxSettings.setClassicSwatch(sw.id)
                                        FluxSettings.setAccent(sw.accent)
                                        sw.forceMode?.let { FluxSettings.setThemeMode(it) }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (sw.twoToneBg != null) {
                                    Box(Modifier.fillMaxSize().background(Color(sw.twoToneBg)))
                                    Box(Modifier.fillMaxSize().padding(start = 23.dp).background(Color(sw.accent)))
                                } else {
                                    Box(Modifier.fillMaxSize().background(Color(sw.accent)))
                                }
                                if (selected) Icon(Icons.Filled.Check, "Selected", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            Text(sw.label, fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}
