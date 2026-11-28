package io.github.tahamerab.fluxplayer.ui.menu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.tahamerab.fluxplayer.R
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.tahamerab.fluxplayer.ui.theme.MxTopAppBar

private data class HubTool(val label: String, val icon: ImageVector, val action: () -> Unit)

/**
 * The full-screen MX Tools & Menu Hub (opened from the top-right hub icon):
 * Card 1 = 3-column blue-icon utility grid, Card 2 = App Theme / Settings,
 * Card 3 = About.
 */
@Composable
fun MenuHubScreen(
    onBack: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenManager: () -> Unit,
    onOpenStream: () -> Unit,
    onExtractAudio: () -> Unit,
    onTrimVideo: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    var showAbout by remember { mutableStateOf(false) }
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    val tools = listOf(
        HubTool(stringResource(R.string.hub_private_folder), Icons.Filled.Lock, onOpenVault),
        HubTool(stringResource(R.string.hub_playlists), Icons.Filled.PlaylistPlay, onOpenPlaylists),
        HubTool(stringResource(R.string.hub_media_manager), Icons.Filled.VideoLibrary, onOpenManager),
        HubTool(stringResource(R.string.hub_network_stream), Icons.Filled.Link, onOpenStream),
        HubTool(stringResource(R.string.hub_extract_audio), Icons.Filled.AudioFile, onExtractAudio),
        HubTool(stringResource(R.string.hub_trim_video), Icons.Filled.ContentCut, onTrimVideo),
        HubTool(stringResource(R.string.hub_backup), Icons.Filled.Backup, onOpenBackup)
    )

    Column(Modifier.fillMaxSize()) {
        MxTopAppBar(title = stringResource(R.string.menu), showBack = true, onNavClick = onBack)
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Spacer(Modifier.height(2.dp)) }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth().height(312.dp).padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(tools) { tool ->
                            Column(
                                Modifier.clickable { tool.action() }.padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(tool.icon, tool.label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    tool.label, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center, maxLines = 2
                                )
                            }
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        HubRow(Icons.Filled.Palette, stringResource(R.string.hub_app_theme), onOpenTheme)
                        HubRow(Icons.Filled.Settings, stringResource(R.string.hub_settings), onOpenSettings)
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        HubRow(Icons.Filled.Info, stringResource(R.string.hub_about), { showAbout = true }, trailing = "v$version")
                        val hubSettings by io.github.tahamerab.fluxplayer.settings.FluxSettings.state.collectAsState()
                        if (hubSettings.quitButton) {
                            HubRow(Icons.Filled.ExitToApp, stringResource(R.string.hub_quit), {
                                (context as? android.app.Activity)?.finishAffinity()
                            })
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("About FluxPlayer") },
            text = {
                Text(
                    "FluxPlayer v$version — FOSS, offline-first media player in the spirit of MX Player Pro.\n\n" +
                        "Engine: libmpv (mpv 0.42) via io.github.midasvo:libmpv.\n" +
                        "Zero ads, zero analytics, zero telemetry. The network is touched only when you open a stream or search for subtitles yourself."
                )
            },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun HubRow(icon: ImageVector, label: String, onClick: () -> Unit, trailing: String? = null) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(4.dp))
        }
        Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.size(0.dp))
    }
}
