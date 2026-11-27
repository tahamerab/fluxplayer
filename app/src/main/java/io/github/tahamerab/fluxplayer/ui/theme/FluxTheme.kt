package io.github.tahamerab.fluxplayer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import io.github.tahamerab.fluxplayer.settings.SettingsState

/**
 * MX-authentic theme tokens. EVERY token that affects text legibility is set
 * explicitly — no reliance on Material3 factory defaults — so dark text on a
 * dark background (the v1.5.0 black-on-black bug) is structurally impossible:
 *  - Dark:    surface #12161C, elevated containers #1B212A
 *  - AMOLED:  surface #000000, elevated containers #12151A
 *  - both:    onBackground/onSurface #F3F6FA, onSurfaceVariant #9AA5B4
 *  - Light:   white surfaces, deep-slate text
 * Primary is the user's accent, whose default is Classic MX Blue #1E88E5.
 */
object FluxTheme {
    private val OnDark = Color(0xFFF3F6FA)
    private val OnDarkVariant = Color(0xFF9AA5B4)

    fun colorScheme(settings: SettingsState): ColorScheme {
        val accent = Color(settings.accent)
        return when (settings.themeMode) {
            "light" -> lightColorScheme(
                primary = accent, onPrimary = Color.White,
                secondary = Color(0xFF0288D1), onSecondary = Color.White,
                background = Color(0xFFF4F7FA), onBackground = Color(0xFF14212E),
                surface = Color.White, onSurface = Color(0xFF14212E),
                surfaceVariant = Color(0xFFE8EEF5), onSurfaceVariant = Color(0xFF5A6B7E),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = Color(0xFFF0F4F9),
                surfaceContainer = Color(0xFFE8EEF5),
                surfaceContainerHigh = Color(0xFFDCE6F0),
                surfaceContainerHighest = Color(0xFFCFDEEC),
                primaryContainer = Color(0xFFD3E6F8), onPrimaryContainer = Color(0xFF0B3D66),
                outline = Color(0xFFB9C7D6)
            )
            "black" -> darkColorScheme(
                primary = accent, onPrimary = Color.White,
                secondary = Color(0xFF29B6F6), onSecondary = Color(0xFF06222E),
                background = Color.Black, onBackground = OnDark,
                surface = Color.Black, onSurface = OnDark,
                surfaceVariant = Color(0xFF12151A), onSurfaceVariant = OnDarkVariant,
                surfaceContainerLowest = Color.Black,
                surfaceContainerLow = Color(0xFF0A0C0F),
                surfaceContainer = Color(0xFF12151A),
                surfaceContainerHigh = Color(0xFF1A1E24),
                surfaceContainerHighest = Color(0xFF23282F),
                primaryContainer = Color(0xFF0D2C40), onPrimaryContainer = Color(0xFFBEE3F8),
                outline = Color(0xFF3A424C)
            )
            else -> darkColorScheme(
                primary = accent, onPrimary = Color.White,
                secondary = Color(0xFF29B6F6), onSecondary = Color(0xFF06222E),
                background = Color(0xFF0B0E13), onBackground = OnDark,
                surface = Color(0xFF12161C), onSurface = OnDark,
                surfaceVariant = Color(0xFF1B212A), onSurfaceVariant = OnDarkVariant,
                surfaceContainerLowest = Color(0xFF0B0E13),
                surfaceContainerLow = Color(0xFF12161C),
                surfaceContainer = Color(0xFF1B212A),
                surfaceContainerHigh = Color(0xFF232B36),
                surfaceContainerHighest = Color(0xFF2A333F),
                primaryContainer = Color(0xFF0D2C40), onPrimaryContainer = Color(0xFFBEE3F8),
                outline = Color(0xFF3A4552)
            )
        }
    }
}
