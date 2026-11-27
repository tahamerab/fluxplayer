package io.github.tahamerab.fluxplayer.tools

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import io.github.tahamerab.fluxplayer.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Full media information for the Properties / Media Info dialog. */
data class MediaInfo(
    val container: String,
    val videoCodec: String,
    val resolution: String,
    val fps: String,
    val bitrate: String,
    val hdr: String,
    val audioSummary: String,
    val subtitleSummary: String,
    val duration: String,
    val size: String,
    val path: String
)

/**
 * Fast, mpv-free probe on Dispatchers.IO using MediaExtractor (track formats,
 * codec, fps, color transfer for HDR) + MediaMetadataRetriever (duration/bitrate).
 */
object MediaProbe {
    suspend fun probe(context: Context, item: MediaItem): MediaInfo = withContext(Dispatchers.IO) {
        var videoCodec = "—"; var fps = "—"; var hdr = "SDR"; var bitrate = "—"
        var audio = "None"; var subs = "None"
        val extractor = MediaExtractor()
        runCatching {
            extractor.setDataSource(context, item.uri, null)
            var audioCount = 0; var subCount = 0
            val audioLangs = mutableListOf<String>(); val subLangs = mutableListOf<String>()
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                when {
                    mime.startsWith("video/") -> {
                        videoCodec = mime.removePrefix("video/").uppercase()
                        if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            fps = format.getInteger(MediaFormat.KEY_FRAME_RATE).toString() + " fps"
                        }
                        val transfer = if (format.containsKey(MediaFormat.KEY_COLOR_TRANSFER))
                            format.getInteger(MediaFormat.KEY_COLOR_TRANSFER) else -1
                        val standard = if (format.containsKey(MediaFormat.KEY_COLOR_STANDARD))
                            format.getInteger(MediaFormat.KEY_COLOR_STANDARD) else -1
                        hdr = when {
                            transfer == MediaFormat.COLOR_TRANSFER_ST2084 -> "HDR10 / HDR10+ (PQ)"
                            transfer == MediaFormat.COLOR_TRANSFER_HLG -> "HLG HDR"
                            standard == MediaFormat.COLOR_STANDARD_BT2020 -> "HDR (BT.2020)"
                            else -> "SDR"
                        }
                    }
                    mime.startsWith("audio/") -> {
                        audioCount++
                        val lang = if (format.containsKey(MediaFormat.KEY_LANGUAGE)) format.getString(MediaFormat.KEY_LANGUAGE) else null
                        audioLangs += (mime.removePrefix("audio/").uppercase()) + (lang?.let { " ($it)" } ?: "")
                    }
                    mime.startsWith("text/") || mime.contains("cea") || mime.contains("subtitle") -> {
                        subCount++
                        val lang = if (format.containsKey(MediaFormat.KEY_LANGUAGE)) format.getString(MediaFormat.KEY_LANGUAGE) else null
                        subLangs += lang ?: mime.substringAfter('/')
                    }
                }
            }
            if (audioCount > 0) audio = "$audioCount track(s): " + audioLangs.joinToString(", ")
            if (subCount > 0) subs = "$subCount track(s): " + subLangs.joinToString(", ")
        }
        extractor.release()

        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, item.uri)
            val br = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
            if (br != null && br > 0) bitrate = "%.1f Mbps".format(br / 1_000_000.0)
        }
        retriever.release()

        val container = (item.path ?: item.title).substringAfterLast('.', "").uppercase().ifBlank { "—" }
        val durSec = item.durationMs / 1000
        MediaInfo(
            container = container,
            videoCodec = videoCodec,
            resolution = if (item.width > 0) "${item.width}×${item.height} (${item.resolutionLabel})" else "—",
            fps = fps, bitrate = bitrate, hdr = hdr,
            audioSummary = audio, subtitleSummary = subs,
            duration = "%d:%02d:%02d".format(durSec / 3600, (durSec % 3600) / 60, durSec % 60),
            size = when {
                item.sizeBytes >= 1_000_000_000 -> "%.2f GB".format(item.sizeBytes / 1e9)
                item.sizeBytes >= 1_000_000 -> "%.1f MB".format(item.sizeBytes / 1e6)
                else -> "%.0f KB".format(item.sizeBytes / 1e3)
            },
            path = item.path ?: item.uri.toString()
        )
    }
}
