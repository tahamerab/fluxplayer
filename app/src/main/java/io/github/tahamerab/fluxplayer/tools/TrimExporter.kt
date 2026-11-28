package io.github.tahamerab.fluxplayer.tools

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * Lossless stream-copy trim (no re-encode) via MediaExtractor + MediaMuxer.
 * Output is an MP4 in Movies/FluxPlayer. Works for MP4-family sources;
 * exotic containers may fail and report false.
 */
object TrimExporter {
    suspend fun trim(context: Context, sourcePath: String, startMs: Long, endMs: Long): Uri? {
        ProgressNotifier.start(context, ProgressNotifier.ID_TRIM, "Trimming video", File(sourcePath).name)
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val extractor = MediaExtractor()
                extractor.setDataSource(sourcePath)
                val tmp = File(context.cacheDir, "trim_${System.currentTimeMillis()}.mp4")
                val muxer = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val trackMap = mutableMapOf<Int, Int>()
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                        extractor.selectTrack(i)
                        trackMap[i] = muxer.addTrack(format)
                    }
                }
                muxer.start()
                val buffer = ByteBuffer.allocate(2 * 1024 * 1024)
                val info = MediaCodec.BufferInfo()
                extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                while (true) {
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    val timeUs = extractor.sampleTime
                    if (timeUs > endMs * 1000) break
                    val track = trackMap[extractor.sampleTrackIndex] ?: break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = timeUs - startMs * 1000
                    info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                        MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    if (info.presentationTimeUs >= 0) muxer.writeSampleData(track, buffer, info)
                    if (!extractor.advance()) break
                }
                muxer.stop(); muxer.release(); extractor.release()

                // Publish into MediaStore (Movies/FluxPlayer)
                val name = "FluxTrim_${System.currentTimeMillis()}.mp4"
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    if (Build.VERSION.SDK_INT >= 29) {
                        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/FluxPlayer")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                }
                val uri = context.contentResolver.insert(
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), values
                ) ?: return@runCatching null
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    tmp.inputStream().use { it.copyTo(out) }
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                }
                tmp.delete()
                uri
            }.getOrNull()
        }
        if (result != null) {
            ProgressNotifier.done(context, ProgressNotifier.ID_TRIM, "Video trimmed", "Saved to Movies/FluxPlayer")
        } else {
            ProgressNotifier.done(context, ProgressNotifier.ID_TRIM, "Trim failed", File(sourcePath).name)
        }
        return result
    }
}
