package io.github.tahamerab.fluxplayer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import io.github.tahamerab.fluxplayer.settings.SettingsState

/** Theme selection shared by all screens: Dark / Light / True Black AMOLED, accent-driven. */
object FluxTheme {
    fun colorScheme(settings: SettingsState): ColorScheme {
        val accent = Color(settings.accent)
        return when (settings.themeMode) {
            "light" -> lightColorScheme(
                primary = accent, background = Color(0xFFF7F5FA), surface = Color.White
            )
            "black" -> darkColorScheme(
                background = Color.Black, surface = Color.Black, surfaceVariant = Color(0xFF0A0A0A),
                primary = accent, onBackground = Color(0xFFF2F2F2), onSurface = Color(0xFFF2F2F2)
            )
            else -> darkColorScheme(
                background = Color(0xFF0B0B0F), surface = Color(0xFF141419), surfaceVariant = Color(0xFF1C1C22),
                primary = accent, onBackground = Color(0xFFF2F2F2), onSurface = Color(0xFFF2F2F2)
            )
        }
    }
}
