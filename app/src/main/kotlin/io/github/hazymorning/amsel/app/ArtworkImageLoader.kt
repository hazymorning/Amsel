package io.github.hazymorning.amsel.app

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import io.github.hazymorning.amsel.api.localCleartext
import okhttp3.Call
import okhttp3.OkHttpClient

private const val DISK_BYTES = 256L * 1024 * 1024

fun artworkImageLoader(context: Context, http: OkHttpClient): ImageLoader {
    val calls = {
        val local = http.localCleartext()
        Call.Factory { request -> (if (request.url.isHttps) http else local).newCall(request) }
    }
    return ImageLoader.Builder(context)
        .components {
            add(ArtworkKeys)
            add(OkHttpNetworkFetcherFactory(callFactory = calls))
        }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
        .diskCache {
            DiskCache.Builder().directory(context.cacheDir.resolve("artwork")).maxSizeBytes(DISK_BYTES).build()
        }
        .build()
}
