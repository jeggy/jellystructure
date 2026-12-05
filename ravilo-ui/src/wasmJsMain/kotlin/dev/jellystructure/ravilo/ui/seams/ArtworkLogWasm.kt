package dev.jellystructure.ravilo.ui.seams

import coil3.network.HttpException

actual fun logArtworkFailure(throwable: Throwable, attempt: Int, inWakeWindow: Boolean, sinceOnScreenMs: Long) {}

actual fun artworkHttpStatus(throwable: Throwable): Int? = (throwable as? HttpException)?.response?.code
