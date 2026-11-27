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

    init { refresh() }

    private fun refresh() {
        historyFlowState.value = readHistory()
        bookmarksFlowState.value = readBookmarks()
        streamsFlowState.value = readStreams()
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
    SQLiteOpenHelper(context.applicationContext, "flux.db", null, 2) {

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
        if (oldVersion < 2) {
            // v2 adds stream_history; existing tables untouched.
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
    }

    companion object {
        @Volatile private var instance: FluxDatabase? = null
        fun get(context: Context): FluxDatabase = instance ?: synchronized(this) {
            instance ?: FluxDatabase(context).also { instance = it }
        }
    }
}
