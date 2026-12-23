package io.github.hazymorning.amsel.testing

import coil3.ImageLoader
import coil3.PlatformContext
import io.github.hazymorning.amsel.AmselApp
import kotlinx.coroutines.Dispatchers

class TestApp : AmselApp() {
    override fun startGraph() = Unit

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(SampleCovers()) }
        .coroutineContext(Dispatchers.Unconfined)
        .build()
}
