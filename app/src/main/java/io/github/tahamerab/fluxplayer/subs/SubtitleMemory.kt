package io.github.tahamerab.fluxplayer.subs

import android.content.Context

/**
 * Remembers which downloaded subtitle belongs to which video (by mediaKey),
 * so an online subtitle auto-loads again on the next play of the same video.
 */
object SubtitleMemory {
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("flux_sub_memory", Context.MODE_PRIVATE)

    fun remember(context: Context, mediaKey: String, path: String) {
        prefs(context).edit().putString(mediaKey, path).apply()
    }

    fun pathFor(context: Context, mediaKey: String): String? =
        prefs(context).getString(mediaKey, null)?.takeIf { java.io.File(it).exists() }
}
