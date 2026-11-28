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

/** Extracts the audio track of a video losslessly (stream copy) into Music/FluxPlayer (.m4a). */
object AudioExtractor {
    suspend fun extract(context: Context, sourcePath: String, baseName: String): Uri? {
        ProgressNotifier.start(context, ProgressNotifier.ID_AUDIO_EXTRACT, "Extracting audio", baseName)
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val extractor = MediaExtractor()
                extractor.setDataSource(sourcePath)
                var audioTrack = -1
                for (i in 0 until extractor.trackCount) {
                    val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("audio/")) { audioTrack = i; break }
                }
                if (audioTrack < 0) return@runCatching null
                extractor.selectTrack(audioTrack)
                val tmp = File(context.cacheDir, "audio_${System.currentTimeMillis()}.m4a")
                val muxer = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val outTrack = muxer.addTrack(extractor.getTrackFormat(audioTrack))
                muxer.start()
                val buffer = ByteBuffer.allocate(1024 * 1024)
                val info = MediaCodec.BufferInfo()
                while (true) {
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.offset = 0; info.size = size
                    info.presentationTimeUs = extractor.sampleTime
                    info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                        MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    muxer.writeSampleData(outTrack, buffer, info)
                    if (!extractor.advance()) break
                }
                muxer.stop(); muxer.release(); extractor.release()

                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "${baseName.substringBeforeLast('.')}.m4a")
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                    if (Build.VERSION.SDK_INT >= 29) {
                        put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/FluxPlayer")
                        put(MediaStore.Audio.Media.IS_PENDING, 1)
                    }
                }
                val uri = context.contentResolver.insert(
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), values
                ) ?: return@runCatching null
                context.contentResolver.openOutputStream(uri)?.use { out -> tmp.inputStream().use { it.copyTo(out) } }
                if (Build.VERSION.SDK_INT >= 29) {
                    values.clear(); values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                }
                tmp.delete()
                uri
            }.getOrNull()
        }
        if (result != null) {
            ProgressNotifier.done(context, ProgressNotifier.ID_AUDIO_EXTRACT, "Audio extracted", "$baseName → Music/FluxPlayer")
        } else {
            ProgressNotifier.done(context, ProgressNotifier.ID_AUDIO_EXTRACT, "Audio extraction failed", baseName)
        }
        return result
    }
}
