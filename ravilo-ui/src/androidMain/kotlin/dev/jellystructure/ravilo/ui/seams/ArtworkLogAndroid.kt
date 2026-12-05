package dev.jellystructure.ravilo.ui.seams

import android.content.Context
import coil3.SingletonImageLoader
import coil3.network.HttpException

private const val TAG = "RaviloArtwork"

actual fun artworkHttpStatus(throwable: Throwable): Int? = (throwable as? HttpException)?.response?.code

actual fun logArtworkFailure(throwable: Throwable, attempt: Int, inWakeWindow: Boolean, sinceOnScreenMs: Long) {
    val status = artworkHttpStatus(throwable)
    runCatching { android.util.Log.i(TAG, artworkFailureLine(throwable::class.simpleName ?: "Throwable", status, attempt, inWakeWindow, sinceOnScreenMs)) }   // a plain JVM unit test has no Log
}

/** DEB-6761 (FR-6) — the cache sizes on a return after 60 s or more away. */
internal fun logArtworkCacheSizes(context: Context) {
    runCatching {
        val loader = SingletonImageLoader.get(context)
        android.util.Log.i(TAG, artworkCacheLine(loader.diskCache?.size, loader.memoryCache?.size?.toLong()))
    }
}
