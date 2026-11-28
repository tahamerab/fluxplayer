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
    val dateAddedSec: Long,
    val mimeType: String = "",
    val fps: Int = 0
) {
    val extension: String get() = title.substringAfterLast('.', "").lowercase()
    val typeLabel: String get() = mimeType.ifBlank { extension.uppercase() }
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
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.MIME_TYPE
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
            val mimeI = c.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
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
                    dateAddedSec = c.getLong(dateI),
                    mimeType = if (mimeI >= 0) c.getString(mimeI) ?: "" else ""
                )
            }
        }
        applyFilters(context, items)
    }

    /**
     * Part B scan filters (all persisted in FluxSettings): extension allow-list,
     * hidden-folder visibility, and .nomedia recognition. Frame rate is probed
     * per file with MediaMetadataRetriever (the only source Android exposes).
     */
    private fun applyFilters(context: Context, raw: List<MediaItem>): List<MediaItem> {
        val st = io.github.tahamerab.fluxplayer.settings.FluxSettings.current()
        val allowedExt = st.extensionsFilter.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val nomediaFolders = mutableSetOf<String>()
        if (!st.recognizeNomedia) {
            raw.forEach { item ->
                val dir = item.path?.let { java.io.File(it).parent } ?: return@forEach
                if (dir !in nomediaFolders && java.io.File(dir, ".nomedia").exists()) nomediaFolders += dir
            }
        }
        return raw.filter { item ->
            val path = item.path ?: ""
            val hidden = path.split('/').any { seg -> seg.startsWith(".") && seg.length > 1 }
            when {
                allowedExt.isNotEmpty() && item.extension !in allowedExt -> false
                hidden && !st.showHiddenFiles -> false
                !st.recognizeNomedia && path.isNotEmpty() &&
                    (java.io.File(path).parent ?: "") in nomediaFolders -> false
                else -> true
            }
        }.map { item ->
            if (item.fps > 0) item else {
                val fps = runCatching {
                    val r = android.media.MediaMetadataRetriever()
                    try {
                        if (item.path != null && java.io.File(item.path).canRead()) r.setDataSource(item.path)
                        else r.setDataSource(context, item.uri)
                        r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                            ?.toFloatOrNull()?.toInt() ?: 0
                    } finally { runCatching { r.release() } }
                }.getOrDefault(0)
                item.copy(fps = fps)
            }
        }
    }

    data class AudioItem(
        val id: Long,
        val title: String,
        val uri: Uri,
        val path: String?,
        val durationMs: Long,
        val sizeBytes: Long,
        val artist: String,
        val dateAddedSec: Long
    ) {
        val mediaKey: String get() = "audio-$id"
    }

    suspend fun loadAudio(context: Context): List<AudioItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<AudioItem>()
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATA
        )
        runCatching {
            context.contentResolver.query(
                collection, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    items += AudioItem(
                        id = id,
                        title = c.getString(1) ?: "audio-$id",
                        uri = ContentUris.withAppendedId(collection, id),
                        path = c.getString(6),
                        durationMs = c.getLong(2),
                        sizeBytes = c.getLong(3),
                        artist = c.getString(4) ?: "",
                        dateAddedSec = c.getLong(5)
                    )
                }
            }
        }
        items
    }
}
