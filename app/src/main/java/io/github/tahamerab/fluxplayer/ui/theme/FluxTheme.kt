package io.github.tahamerab.fluxplayer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import io.github.tahamerab.fluxplayer.settings.SettingsState

/**
 * Modern MX Player Pro palette — every legibility token set explicitly:
 *  - Dark (MX Signature Navy-Slate): bg/surface #101820, cards #1A2330, high #222E3E
 *  - AMOLED: pure black, cards #12151B, high #1C212A
 *  - Light: bg #F5F7FA, white surfaces, cards #EAF0F6
 *  - Dark text tokens: on #F4F7FA, variant #8A97A6 · Light: on #121820, variant #5A6775
 * themeMode: adaptive | dark | light | amoled (legacy "black" migrated to amoled).
 * Primary = user accent (default Classic MX Blue #2196F3, overridable by swatches).
 */
object FluxTheme {
    private val OnDark = Color(0xFFF4F7FA)
    private val OnDarkVariant = Color(0xFF8A97A6)

    fun colorScheme(settings: SettingsState, systemDark: Boolean = true): ColorScheme {
        val accent = Color(settings.accent)
        val useDark = when (settings.themeMode) {
            "light" -> false
            "adaptive" -> systemDark
            else -> true
        }
        return when {
            !useDark -> lightColorScheme(
                primary = accent, onPrimary = Color.White,
                secondary = Color(0xFF0288D1), onSecondary = Color.White,
                background = Color(0xFFF5F7FA), onBackground = Color(0xFF121820),
                surface = Color.White, onSurface = Color(0xFF121820),
                surfaceVariant = Color(0xFFEAF0F6), onSurfaceVariant = Color(0xFF5A6775),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = Color(0xFFF5F7FA),
                surfaceContainer = Color(0xFFEAF0F6),
                surfaceContainerHigh = Color(0xFFDEE8F2),
                surfaceContainerHighest = Color(0xFFD2E0EE),
                primaryContainer = Color(0xFFD6EAFB), onPrimaryContainer = Color(0xFF0B3D66),
                outline = Color(0xFFB9C7D6)
            )
            settings.themeMode == "amoled" || settings.themeMode == "black" -> darkColorScheme(
                primary = accent, onPrimary = Color.White,
                secondary = Color(0xFF29B6F6), onSecondary = Color(0xFF06222E),
                background = Color.Black, onBackground = OnDark,
                surface = Color.Black, onSurface = OnDark,
                surfaceVariant = Color(0xFF12151B), onSurfaceVariant = OnDarkVariant,
                surfaceContainerLowest = Color.Black,
                surfaceContainerLow = Color(0xFF0A0B0E),
                surfaceContainer = Color(0xFF12151B),
                surfaceContainerHigh = Color(0xFF1C212A),
                surfaceContainerHighest = Color(0xFF242A33),
                primaryContainer = Color(0xFF14304A), onPrimaryContainer = Color(0xFFCFE8FA),
                outline = Color(0xFF39424D)
            )
            else -> darkColorScheme(
                primary = accent, onPrimary = Color.White,
                secondary = Color(0xFF29B6F6), onSecondary = Color(0xFF06222E),
                background = Color(0xFF101820), onBackground = OnDark,
                surface = Color(0xFF101820), onSurface = OnDark,
                surfaceVariant = Color(0xFF1A2330), onSurfaceVariant = OnDarkVariant,
                surfaceContainerLowest = Color(0xFF0C1219),
                surfaceContainerLow = Color(0xFF101820),
                surfaceContainer = Color(0xFF1A2330),
                surfaceContainerHigh = Color(0xFF222E3E),
                surfaceContainerHighest = Color(0xFF2A3748),
                primaryContainer = Color(0xFF14304A), onPrimaryContainer = Color(0xFFCFE8FA),
                outline = Color(0xFF33404F)
            )
        }
    }
}
