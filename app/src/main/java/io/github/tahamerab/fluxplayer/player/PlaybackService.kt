package io.github.tahamerab.fluxplayer.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Background playback done properly (Phase 3):
 * - A real android.media.session.MediaSession synced with the mpv state
 *   (playing/paused, exact position & speed, duration — Android 13+ shows
 *   the system media seekbar from this).
 * - Notification.MediaStyle with Previous / Play-Pause / Next / Close and
 *   the video frame as lockscreen artwork.
 * - Headset & Bluetooth media buttons via the session callback.
 * - AudioFocusRequest: pause on loss, auto-resume after transient loss,
 *   smooth ducking on LOSS_TRANSIENT_CAN_DUCK.
 * - ACTION_AUDIO_BECOMING_NOISY: instant pause when headphones disconnect.
 * All framework APIs (API 26+ native) — zero new dependencies.
 */
class PlaybackService : Service() {

    private lateinit var mediaSession: MediaSession
    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null
    // Headset button multi-press detection (double = Next, triple = Previous).
    private var pressCount = 0
    private var pressHandler: Handler? = null
    private val pressRunnable = Runnable {
        when (pressCount) {
            1 -> {
                val paused = runCatching { PlayerController.engine().state.value.paused }.getOrDefault(true)
                if (paused) PlayerController.mediaPlay() else PlayerController.mediaPause()
            }
            2 -> PlayerController.mediaNext()
            else -> if (pressCount >= 3) PlayerController.mediaPrevious()
        }
        pressCount = 0
    }
    private var resumeOnGain = false
    private var ducked = false
    private var preDuckVolume = 100.0
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var artwork: Bitmap? = null
    private var artworkSource: String = ""
    private var lastTitle: String = ""
    private var lastNotifSig: String = ""

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (io.github.tahamerab.fluxplayer.settings.FluxSettings.current().pauseOnHeadsetDisconnect) PlayerController.mediaPause()
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        val engine = PlayerController.engine()
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> { resumeOnGain = false; PlayerController.mediaPause() }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (!engine.state.value.paused) { resumeOnGain = true; PlayerController.mediaPause() }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                preDuckVolume = engine.volumeLevel()
                ducked = true
                engine.setVolume((preDuckVolume * 0.3).toInt())
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (ducked) { engine.setVolume(preDuckVolume.toInt()); ducked = false }
                if (resumeOnGain) { resumeOnGain = false; PlayerController.mediaPlay() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)
        pressHandler = Handler(Looper.getMainLooper())
        mediaSession = MediaSession(this, "FluxPlayer")
        mediaSession.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = PlayerController.mediaPlay()
            override fun onPause() = PlayerController.mediaPause()
            override fun onSkipToNext() = PlayerController.mediaNext()
            override fun onSkipToPrevious() = PlayerController.mediaPrevious()
            override fun onSeekTo(pos: Long) = PlayerController.mediaSeekTo(pos / 1000.0)
            override fun onStop() = PlayerController.mediaStop(this@PlaybackService)

            /**
             * Headset / Bluetooth button multi-press: a single press toggles
             * play/pause (after a short window), a double press skips to Next
             * and a triple press goes to Previous — the MX convention.
             */
            override fun onMediaButtonEvent(intent: android.content.Intent): Boolean {
                if (!io.github.tahamerab.fluxplayer.settings.FluxSettings.current().mediaButtons) return super.onMediaButtonEvent(intent)
                val ev = intent.getParcelableExtra<android.view.KeyEvent>(android.content.Intent.EXTRA_KEY_EVENT)
                    ?: return super.onMediaButtonEvent(intent)
                if (ev.action != android.view.KeyEvent.ACTION_DOWN) return true
                return when (ev.keyCode) {
                    android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    android.view.KeyEvent.KEYCODE_HEADSETHOOK -> {
                        if (!io.github.tahamerab.fluxplayer.settings.FluxSettings.current().mediaMultiPress) {
                            pressCount = 1
                            pressRunnable.run()
                            return true
                        }
                        pressCount++
                        pressHandler?.removeCallbacks(pressRunnable)
                        if (pressCount >= 3) pressRunnable.run()
                        else pressHandler?.postDelayed(pressRunnable, 380)
                        true
                    }
                    android.view.KeyEvent.KEYCODE_MEDIA_NEXT -> { PlayerController.mediaNext(); true }
                    android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { PlayerController.mediaPrevious(); true }
                    else -> super.onMediaButtonEvent(intent)
                }
            }
        }, Handler(Looper.getMainLooper()))
        mediaSession.isActive = io.github.tahamerab.fluxplayer.settings.FluxSettings.current().mediaButtons
        requestAudioFocus()
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(noisyReceiver, filter)
        }
        scope.launch { while (isActive) { syncSession(); delay(1000) } }
    }

    private fun requestAudioFocus() {
        if (!io.github.tahamerab.fluxplayer.settings.FluxSettings.current().playAlone) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build()
        focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(focusListener, Handler(Looper.getMainLooper()))
            .build()
        audioManager.requestAudioFocus(focusRequest!!)
    }

    private fun syncSession() {
        runCatching {
            val engine = PlayerController.engine()
            val st = engine.state.value
            val source = PlayerController.currentSource
            if (source != artworkSource) {
                artworkSource = source
                scope.launch {
                    artwork = withContext(Dispatchers.IO) {
                        if (!PlayerController.currentPrivate &&
                            io.github.tahamerab.fluxplayer.settings.FluxSettings.current().albumArt
                        ) loadArtwork(source) else null
                    }
                    lastNotifSig = ""
                }
            }
            mediaSession.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
                            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or
                            PlaybackState.ACTION_STOP
                    )
                    .setState(
                        if (st.paused) PlaybackState.STATE_PAUSED else PlaybackState.STATE_PLAYING,
                        (st.timePosSec * 1000).toLong(),
                        st.speed.toFloat()
                    )
                    .build()
            )
            val title = if (PlayerController.currentPrivate) "FluxPlayer"
                else PlayerController.currentTitle.ifBlank { "FluxPlayer" }
            if (title != lastTitle) {
                lastTitle = title
                mediaSession.setMetadata(
                    android.media.MediaMetadata.Builder()
                        .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, title)
                        .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, "FluxPlayer")
                        .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, (st.durationSec * 1000).toLong())
                        .apply { artwork?.let { putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }
                        .build()
                )
            }
            val sig = "$title|${st.paused}|${artwork != null}"
            if (sig != lastNotifSig) {
                lastNotifSig = sig
                getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
            }
        }
    }

    private fun loadArtwork(source: String): Bitmap? = runCatching {
        if (source.isBlank() || source.startsWith("http")) return null
        val retriever = MediaMetadataRetriever()
        try {
            if (source.startsWith("content://")) retriever.setDataSource(this, Uri.parse(source))
            else retriever.setDataSource(source)
            val frame = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            frame?.let {
                if (it.width > 256) Bitmap.createScaledBitmap(it, 256, (256f * it.height / it.width).toInt().coerceAtLeast(1), true) else it
            }
        } finally {
            retriever.release()
        }
    }.getOrNull()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE, ACTION_STOP, ACTION_NEXT, ACTION_PREV ->
                PlayerController.handleServiceAction(this, intent.action!!)
        }
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        lastNotifSig = ""
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val channelId = "flux_playback"
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Playback", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        fun actionIntent(action: String, code: Int) = PendingIntent.getService(
            this, code,
            Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val paused = PlayerController.engine().state.value.paused
        @Suppress("DEPRECATION")
        fun act(icon: Int, label: String, action: String, code: Int) =
            Notification.Action.Builder(icon, label, actionIntent(action, code)).build()
        return Notification.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(
                if (PlayerController.currentPrivate) "FluxPlayer"
                else PlayerController.currentTitle.ifBlank { "FluxPlayer" }
            )
            .setContentText(if (paused) "Paused" else "Playing")
            .setLargeIcon(artwork)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .addAction(act(android.R.drawable.ic_media_previous, "Previous", ACTION_PREV, 3))
            .addAction(act(if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause, if (paused) "Play" else "Pause", ACTION_TOGGLE, 1))
            .addAction(act(android.R.drawable.ic_media_next, "Next", ACTION_NEXT, 4))
            .addAction(act(android.R.drawable.ic_menu_close_clear_cancel, "Close", ACTION_STOP, 2))
            .build()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(noisyReceiver) }
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        if (::mediaSession.isInitialized) {
            mediaSession.isActive = false
            mediaSession.release()
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_TOGGLE = "io.github.tahamerab.fluxplayer.TOGGLE"
        const val ACTION_STOP = "io.github.tahamerab.fluxplayer.STOP"
        const val ACTION_NEXT = "io.github.tahamerab.fluxplayer.NEXT"
        const val ACTION_PREV = "io.github.tahamerab.fluxplayer.PREV"
        private const val NOTIF_ID = 42

        fun start(context: Context) {
            val intent = Intent(context, PlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }

        fun stop(context: Context) = context.stopService(Intent(context, PlaybackService::class.java))
    }
}
