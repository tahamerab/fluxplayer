package io.github.tahamerab.fluxplayer.ui.theme

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import io.github.tahamerab.fluxplayer.settings.FluxSettings

/** MX Blue switch: checked track/thumb are ALWAYS the MX blue primary — no Material purple leaks. */
@Composable
fun MxSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = Color(0xFF1E88E5),
            checkedBorderColor = Color(0xFF1E88E5),
            uncheckedThumbColor = Color(0xFF9AA5B4),
            uncheckedTrackColor = Color(0xFF2A333F),
            uncheckedBorderColor = Color(0xFF3A4552)
        )
    )
}

/** The MX top app bar color: #1976D2 in Light mode, #181E27 dark slate in Dark/AMOLED. */
fun mxBarColor(): Color =
    if (FluxSettings.current().themeMode == "light") Color(0xFF1976D2) else Color(0xFF181E27)

/**
 * Authentic MX top app bar: elevated MX-colored bar, crisp white bold title,
 * hamburger on root screens, back arrow on sub-screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MxTopAppBar(
    title: String,
    showBack: Boolean,
    onNavClick: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = { Text(title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1) },
        navigationIcon = {
            IconButton(onClick = onNavClick) {
                Icon(
                    if (showBack) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Menu,
                    contentDescription = if (showBack) "Back" else "Menu",
                    tint = Color.White
                )
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = mxBarColor(),
            titleContentColor = Color.White,
            navigationIconContentColor = Color.White,
            actionIconContentColor = Color.White
        )
    )
}
