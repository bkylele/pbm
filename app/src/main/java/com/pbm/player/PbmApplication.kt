package com.pbm.player

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.pbm.player.ui.components.artworkImageLoader

/** Application class; its only job is to provide the app-wide artwork image loader to Coil. */
class PbmApplication : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader = artworkImageLoader(context)
}
