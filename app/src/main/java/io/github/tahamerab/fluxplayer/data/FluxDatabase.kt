package io.github.tahamerab.fluxplayer.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "watch_history")
data class WatchEntry(
    @PrimaryKey val mediaKey: String,
    val title: String,
    val sourceUri: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastPlayedAt: Long,
    val completed: Boolean
)

@Serializable
@Entity(tableName = "bookmarks")
data class Bookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaKey: String,
    val title: String,
    val timeMs: Long,
    val note: String,
    val createdAt: Long
)

@Dao
interface FluxDao {
    @Query("SELECT * FROM watch_history ORDER BY lastPlayedAt DESC")
    fun historyFlow(): Flow<List<WatchEntry>>

    @Query("SELECT * FROM watch_history WHERE mediaKey = :key")
    suspend fun historyFor(key: String): WatchEntry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: WatchEntry)

    @Query("DELETE FROM watch_history WHERE mediaKey = :key")
    suspend fun deleteHistory(key: String)

    @Query("SELECT * FROM watch_history")
    suspend fun allHistory(): List<WatchEntry>

    @Query("SELECT * FROM bookmarks WHERE mediaKey = :key ORDER BY timeMs ASC")
    fun bookmarksFlow(key: String): Flow<List<Bookmark>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    suspend fun allBookmarks(): List<Bookmark>

    @Insert
    suspend fun addBookmark(bookmark: Bookmark)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    @Query("DELETE FROM bookmarks")
    suspend fun clearBookmarks()

    @Query("DELETE FROM watch_history")
    suspend fun clearHistory()
}

@Database(entities = [WatchEntry::class, Bookmark::class], version = 1, exportSchema = false)
abstract class FluxDatabase : RoomDatabase() {
    abstract fun dao(): FluxDao

    companion object {
        @Volatile private var instance: FluxDatabase? = null
        fun get(context: Context): FluxDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, FluxDatabase::class.java, "flux.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build().also { instance = it }
        }
    }
}
