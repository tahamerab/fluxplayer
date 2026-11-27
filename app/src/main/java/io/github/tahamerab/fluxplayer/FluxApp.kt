package io.github.tahamerab.fluxplayer

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import io.github.tahamerab.fluxplayer.player.PlayerController
import io.github.tahamerab.fluxplayer.settings.FluxSettings

class FluxApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        PlayerController.init(this)
        FluxSettings.init(this)
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()
}
