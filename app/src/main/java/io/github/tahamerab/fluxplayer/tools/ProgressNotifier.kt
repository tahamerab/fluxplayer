package io.github.tahamerab.fluxplayer.tools

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Part B: real progress notifications for background media jobs
 * (audio extraction, video trimming). Posts an indeterminate progress
 * notification at start and a completion/failure one at the end.
 * Silently no-ops when the notification permission is not granted.
 */
object ProgressNotifier {
    private const val CHANNEL_ID = "flux_jobs"
    const val ID_AUDIO_EXTRACT = 4101
    const val ID_TRIM = 4102

    private fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun manager(context: Context): NotificationManager? {
        if (!allowed(context)) return null
        val nm = context.getSystemService(NotificationManager::class.java) ?: return null
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Media jobs", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return nm
    }

    fun start(context: Context, id: Int, title: String, text: String) {
        runCatching {
            val nm = manager(context) ?: return
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(text)
                .setProgress(0, 0, true)
                .setOngoing(true)
                .build()
            nm.notify(id, notification)
        }
    }

    fun done(context: Context, id: Int, title: String, text: String) {
        runCatching {
            val nm = manager(context) ?: return
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(false)
                .setAutoCancel(true)
                .build()
            nm.notify(id, notification)
        }
    }
}
