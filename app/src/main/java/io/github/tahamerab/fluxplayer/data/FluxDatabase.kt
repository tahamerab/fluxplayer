package io.github.tahamerab.fluxplayer.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class WatchEntry(
    val mediaKey: String,
    val title: String,
    val sourceUri: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastPlayedAt: Long,
    val completed: Boolean
)

@Serializable
data class StreamEntry(
    val url: String,
    val title: String,
    val userAgent: String,
    val headersJson: String,
    val lastPlayedAt: Long
)

@Serializable
data class Playlist(
    val id: Long = 0,
    val name: String,
    val createdAt: Long
)

@Serializable
data class PlaylistItem(
    val id: Long = 0,
    val playlistId: Long,
    val mediaKey: String,
    val source: String,
    val title: String,
    val position: Int
)

/** Per-video remembered selections (audio track / subtitle track / decoder). */
@Serializable
data class MediaMemory(
    val mediaKey: String,
    val audioTrack: Int = -1,
    val subTrack: Int = -1,
    val decoder: String = ""
)

@Serializable
data class Bookmark(
    val id: Long = 0,
    val mediaKey: String,
    val title: String,
    val timeMs: Long,
    val note: String,
    val createdAt: Long
)

/**
 * Hand-rolled SQLite persistence (watch history + bookmarks).
 * Deliberately avoids annotation-processing codegen: AGP 9's built-in Kotlin
 * is incompatible with KSP, and this schema is small enough to own directly.
 * The public API mirrors a DAO so callers stay unchanged.
 */
class FluxDao internal constructor(private val db: SQLiteDatabase) {
    private val historyFlowState = MutableStateFlow<List<WatchEntry>>(emptyList())
    private val bookmarksFlowState = MutableStateFlow<List<Bookmark>>(emptyList())
    private val streamsFlowState = MutableStateFlow<List<StreamEntry>>(emptyList())
    private val playlistsFlowState = MutableStateFlow<List<Playlist>>(emptyList())

    init { refresh() }

    private fun refresh() {
        historyFlowState.value = readHistory()
        bookmarksFlowState.value = readBookmarks()
        streamsFlowState.value = readStreams()
        playlistsFlowState.value = readPlaylists()
    }

    private fun readPlaylists(): List<Playlist> {
        val out = mutableListOf<Playlist>()
        runCatching {
            db.query("playlists", null, null, null, null, null, "createdAt ASC").use { c ->
                while (c.moveToNext()) out += Playlist(id = c.getLong(0), name = c.getString(1), createdAt = c.getLong(2))
            }
        }
        return out
    }

    fun playlistsFlow(): Flow<List<Playlist>> = playlistsFlowState

    suspend fun allPlaylists(): List<Playlist> = withContext(Dispatchers.IO) { readPlaylists() }

    suspend fun createPlaylist(name: String): Long = withContext(Dispatchers.IO) {
        val id = db.insert("playlists", null, ContentValues().apply {
            put("name", name); put("createdAt", System.currentTimeMillis())
        })
        refresh(); id
    }

    suspend fun renamePlaylist(id: Long, name: String) = withContext(Dispatchers.IO) {
        db.update("playlists", ContentValues().apply { put("name", name) }, "id=?", arrayOf(id.toString()))
        refresh()
    }

    suspend fun deletePlaylist(id: Long) = withContext(Dispatchers.IO) {
        db.delete("playlist_items", "playlistId=?", arrayOf(id.toString()))
        db.delete("playlists", "id=?", arrayOf(id.toString()))
        refresh()
    }

    suspend fun playlistItems(playlistId: Long): List<PlaylistItem> = withContext(Dispatchers.IO) {
        val out = mutableListOf<PlaylistItem>()
        db.query("playlist_items", null, "playlistId=?", arrayOf(playlistId.toString()), null, null, "position ASC").use { c ->
            while (c.moveToNext()) {
                out += PlaylistItem(
                    id = c.getLong(0), playlistId = c.getLong(1), mediaKey = c.getString(2),
                    source = c.getString(3), title = c.getString(4), position = c.getInt(5)
                )
            }
        }
        out
    }

    suspend fun addPlaylistItem(playlistId: Long, mediaKey: String, source: String, title: String) =
        withContext(Dispatchers.IO) {
            val nextPos = playlistItems(playlistId).size
            db.insert("playlist_items", null, ContentValues().apply {
                put("playlistId", playlistId); put("mediaKey", mediaKey)
                put("source", source); put("title", title); put("position", nextPos)
            })
            refresh()
        }

    suspend fun removePlaylistItem(itemId: Long) = withContext(Dispatchers.IO) {
        db.delete("playlist_items", "id=?", arrayOf(itemId.toString()))
        refresh()
    }

    suspend fun movePlaylistItem(playlistId: Long, fromIndex: Int, toIndex: Int) = withContext(Dispatchers.IO) {
        val items = playlistItems(playlistId).toMutableList()
        if (fromIndex in items.indices && toIndex in items.indices) {
            val moved = items.removeAt(fromIndex)
            items.add(toIndex, moved)
            items.forEachIndexed { idx, item ->
                db.update("playlist_items", ContentValues().apply { put("position", idx) }, "id=?", arrayOf(item.id.toString()))
            }
        }
        refresh()
    }

    suspend fun clearPlaylists() = withContext(Dispatchers.IO) {
        db.delete("playlist_items", null, null)
        db.delete("playlists", null, null)
        refresh()
    }

    suspend fun mediaMemory(key: String): MediaMemory? = withContext(Dispatchers.IO) {
        var out: MediaMemory? = null
        runCatching {
            db.query("media_memory", null, "mediaKey=?", arrayOf(key), null, null, null).use { c ->
                if (c.moveToFirst()) {
                    out = MediaMemory(mediaKey = c.getString(0), audioTrack = c.getInt(1), subTrack = c.getInt(2), decoder = c.getString(3))
                }
            }
        }
        out
    }

    suspend fun saveMediaMemory(memory: MediaMemory) = withContext(Dispatchers.IO) {
        db.replace("media_memory", null, ContentValues().apply {
            put("mediaKey", memory.mediaKey); put("audioTrack", memory.audioTrack)
            put("subTrack", memory.subTrack); put("decoder", memory.decoder)
        })
    }

    private fun readStreams(): List<StreamEntry> {
        val out = mutableListOf<StreamEntry>()
        runCatching {
            db.query("stream_history", null, null, null, null, null, "lastPlayedAt DESC").use { c ->
                while (c.moveToNext()) {
                    out += StreamEntry(
                        url = c.getString(0), title = c.getString(1), userAgent = c.getString(2),
                        headersJson = c.getString(3), lastPlayedAt = c.getLong(4)
                    )
                }
            }
        }
        return out
    }

    private fun readHistory(): List<WatchEntry> {
        val out = mutableListOf<WatchEntry>()
        db.query("watch_history", null, null, null, null, null, "lastPlayedAt DESC").use { c ->
            while (c.moveToNext()) {
                out += WatchEntry(
                    mediaKey = c.getString(0), title = c.getString(1), sourceUri = c.getString(2),
                    positionMs = c.getLong(3), durationMs = c.getLong(4), lastPlayedAt = c.getLong(5),
                    completed = c.getInt(6) == 1
                )
            }
        }
        return out
    }

    private fun readBookmarks(): List<Bookmark> {
        val out = mutableListOf<Bookmark>()
        db.query("bookmarks", null, null, null, null, null, "createdAt DESC").use { c ->
            while (c.moveToNext()) {
                out += Bookmark(
                    id = c.getLong(0), mediaKey = c.getString(1), title = c.getString(2),
                    timeMs = c.getLong(3), note = c.getString(4), createdAt = c.getLong(5)
                )
            }
        }
        return out
    }

    fun historyFlow(): Flow<List<WatchEntry>> = historyFlowState

    fun bookmarksFlow(key: String): Flow<List<Bookmark>> =
        bookmarksFlowState.map { list -> list.filter { it.mediaKey == key }.sortedBy { it.timeMs } }

    suspend fun historyFor(key: String): WatchEntry? = withContext(Dispatchers.IO) {
        historyFlowState.value.firstOrNull { it.mediaKey == key }
    }

    suspend fun upsertHistory(entry: WatchEntry) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("mediaKey", entry.mediaKey); put("title", entry.title); put("sourceUri", entry.sourceUri)
            put("positionMs", entry.positionMs); put("durationMs", entry.durationMs)
            put("lastPlayedAt", entry.lastPlayedAt); put("completed", if (entry.completed) 1 else 0)
        }
        db.insertWithOnConflict("watch_history", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        refresh()
    }

    suspend fun deleteHistory(key: String) = withContext(Dispatchers.IO) {
        db.delete("watch_history", "mediaKey = ?", arrayOf(key)); refresh()
    }

    suspend fun allHistory(): List<WatchEntry> = withContext(Dispatchers.IO) { readHistory() }
    suspend fun allBookmarks(): List<Bookmark> = withContext(Dispatchers.IO) { readBookmarks() }

    suspend fun addBookmark(bookmark: Bookmark) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("mediaKey", bookmark.mediaKey); put("title", bookmark.title)
            put("timeMs", bookmark.timeMs); put("note", bookmark.note); put("createdAt", bookmark.createdAt)
        }
        db.insert("bookmarks", null, values)
        refresh()
    }

    suspend fun deleteBookmark(id: Long) = withContext(Dispatchers.IO) {
        db.delete("bookmarks", "id = ?", arrayOf(id.toString())); refresh()
    }

    suspend fun clearBookmarks() = withContext(Dispatchers.IO) { db.delete("bookmarks", null, null); refresh() }
    suspend fun clearHistory() = withContext(Dispatchers.IO) { db.delete("watch_history", null, null); refresh() }

    fun streamsFlow(): Flow<List<StreamEntry>> = streamsFlowState

    suspend fun upsertStream(entry: StreamEntry) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("url", entry.url); put("title", entry.title); put("userAgent", entry.userAgent)
            put("headersJson", entry.headersJson); put("lastPlayedAt", entry.lastPlayedAt)
        }
        db.insertWithOnConflict("stream_history", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        refresh()
    }

    suspend fun deleteStream(url: String) = withContext(Dispatchers.IO) {
        db.delete("stream_history", "url = ?", arrayOf(url)); refresh()
    }

    suspend fun clearStreams() = withContext(Dispatchers.IO) { db.delete("stream_history", null, null); refresh() }
}

class FluxDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "flux.db", null, 3) {

    private val daoInstance: FluxDao by lazy { FluxDao(writableDatabase) }
    fun dao(): FluxDao = daoInstance

    override fun onCreate(db: SQLiteDatabase) = createAll(db)

    /**
     * NON-DESTRUCTIVE migrations only: every statement is CREATE TABLE IF NOT EXISTS
     * (or a guarded ALTER for future versions). Existing watch_history and bookmarks
     * rows are never dropped or rewritten. SQLiteOpenHelper wraps onUpgrade in a
     * transaction, so a failed step rolls back cleanly.
     */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 3) {
            // v2 adds stream_history; v3 adds playlists, playlist_items, media_memory.
            // createAll is fully IF NOT EXISTS — existing tables untouched.
            createAll(db)
        }
        // Future versions: add guarded ALTER TABLE ... ADD COLUMN blocks here.
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Keep user data: never drop tables on downgrade either.
        createAll(db)
    }

    private fun createAll(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS watch_history(
                mediaKey TEXT PRIMARY KEY, title TEXT NOT NULL, sourceUri TEXT NOT NULL,
                positionMs INTEGER NOT NULL, durationMs INTEGER NOT NULL,
                lastPlayedAt INTEGER NOT NULL, completed INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS bookmarks(
                id INTEGER PRIMARY KEY AUTOINCREMENT, mediaKey TEXT NOT NULL, title TEXT NOT NULL,
                timeMs INTEGER NOT NULL, note TEXT NOT NULL, createdAt INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS stream_history(
                url TEXT PRIMARY KEY, title TEXT NOT NULL, userAgent TEXT NOT NULL,
                headersJson TEXT NOT NULL, lastPlayedAt INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS playlists(
                id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS playlist_items(
                id INTEGER PRIMARY KEY AUTOINCREMENT, playlistId INTEGER NOT NULL, mediaKey TEXT NOT NULL,
                source TEXT NOT NULL, title TEXT NOT NULL, position INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS media_memory(
                mediaKey TEXT PRIMARY KEY, audioTrack INTEGER NOT NULL, subTrack INTEGER NOT NULL,
                decoder TEXT NOT NULL)"""
        )
    }

    companion object {
        @Volatile private var instance: FluxDatabase? = null
        fun get(context: Context): FluxDatabase = instance ?: synchronized(this) {
            instance ?: FluxDatabase(context).also { instance = it }
        }
    }
}
