package io.github.tahamerab.fluxplayer.backup

import android.content.Context
import io.github.tahamerab.fluxplayer.data.Bookmark
import io.github.tahamerab.fluxplayer.data.Playlist
import io.github.tahamerab.fluxplayer.data.PlaylistItem
import io.github.tahamerab.fluxplayer.data.FluxDatabase
import io.github.tahamerab.fluxplayer.data.WatchEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class FluxBackup(
    val app: String = "FluxPlayer",
    val version: Int = 1,
    val exportedAt: Long = 0,
    val history: List<WatchEntry> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val playlistItems: List<PlaylistItem> = emptyList()
)

/** Local JSON backup/restore of watch history + bookmarks (no cloud, no account). */
object BackupManager {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    suspend fun export(context: Context): String {
        val dao = FluxDatabase.get(context).dao()
        val playlists = dao.allPlaylists()
        val items = playlists.flatMap { dao.playlistItems(it.id) }
        return json.encodeToString(
            FluxBackup(
                version = 2,
                exportedAt = System.currentTimeMillis(),
                history = dao.allHistory(),
                bookmarks = dao.allBookmarks(),
                playlists = playlists,
                playlistItems = items
            )
        )
    }

    suspend fun import(context: Context, raw: String): Boolean = runCatching {
        val backup = json.decodeFromString<FluxBackup>(raw)
        require(backup.app == "FluxPlayer")
        val dao = FluxDatabase.get(context).dao()
        dao.clearHistory(); dao.clearBookmarks(); dao.clearPlaylists()
        backup.history.forEach { dao.upsertHistory(it) }
        backup.bookmarks.forEach { dao.addBookmark(it.copy(id = 0)) }
        val idMap = mutableMapOf<Long, Long>()
        backup.playlists.forEach { pl -> idMap[pl.id] = dao.createPlaylist(pl.name) }
        backup.playlistItems.sortedBy { it.position }.forEach { item ->
            val newId = idMap[item.playlistId]
            if (newId != null) dao.addPlaylistItem(newId, item.mediaKey, item.source, item.title)
        }
        true
    }.getOrDefault(false)
}
