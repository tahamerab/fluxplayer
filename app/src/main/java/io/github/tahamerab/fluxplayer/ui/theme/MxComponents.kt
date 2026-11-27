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

/** MX switch: checked track/thumb strictly follow MaterialTheme.colorScheme.primary — never purple. */
@Composable
fun MxSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val primary = androidx.compose.material3.MaterialTheme.colorScheme.primary
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = primary,
            checkedBorderColor = primary,
            uncheckedThumbColor = Color(0xFF8A97A6),
            uncheckedTrackColor = Color(0xFF2A3748),
            uncheckedBorderColor = Color(0xFF33404F)
        )
    )
}

/**
 * Modern MX top app bar: clean and borderless, matching the screen background,
 * bold onSurface title at the left, back arrow only on sub-screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MxTopAppBar(
    title: String,
    showBack: Boolean,
    onNavClick: () -> Unit,
    showNav: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    TopAppBar(
        title = { Text(title, color = scheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1) },
        navigationIcon = {
            if (showNav) {
                IconButton(onClick = onNavClick) {
                    Icon(
                        if (showBack) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Menu,
                        contentDescription = if (showBack) "Back" else "Menu",
                        tint = scheme.onSurface
                    )
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = scheme.background,
            titleContentColor = scheme.onSurface,
            navigationIconContentColor = scheme.onSurface,
            actionIconContentColor = scheme.onSurface
        )
    )
}
