package io.github.tahamerab.fluxplayer.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MediaItem(
    val id: Long,
    val title: String,
    val uri: Uri,
    val path: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val bucket: String,
    val dateAddedSec: Long
) {
    val mediaKey: String get() = "media-$id"
    val resolutionLabel: String get() = when {
        width >= 3800 -> "4K"
        height >= 1080 || width >= 1920 -> "1080p"
        height >= 720 || width >= 1280 -> "720p"
        width > 0 -> "${width}x$height"
        else -> ""
    }
}

object LibraryRepository {
    suspend fun loadVideos(context: Context): List<MediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<MediaItem>()
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATA
        )
        context.contentResolver.query(
            collection, projection, null, null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idI = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameI = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val durI = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeI = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val wI = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val hI = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val bucketI = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val dateI = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val dataI = c.getColumnIndex(MediaStore.Video.Media.DATA)
            while (c.moveToNext()) {
                val id = c.getLong(idI)
                items += MediaItem(
                    id = id,
                    title = c.getString(nameI) ?: "video-$id",
                    uri = ContentUris.withAppendedId(collection, id),
                    path = if (dataI >= 0) c.getString(dataI) else null,
                    durationMs = c.getLong(durI),
                    sizeBytes = c.getLong(sizeI),
                    width = c.getInt(wI),
                    height = c.getInt(hI),
                    bucket = c.getString(bucketI) ?: "Videos",
                    dateAddedSec = c.getLong(dateI)
                )
            }
        }
        items
    }
}
