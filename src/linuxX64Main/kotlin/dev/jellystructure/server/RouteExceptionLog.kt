package dev.jellystructure.server

import dev.jellystructure.log.Logger
import io.ktor.utils.io.ClosedByteChannelException
import io.ktor.utils.io.ClosedReadChannelException
import io.ktor.utils.io.ClosedWriteChannelException

/**
 * DEB-7047 (FR-1) — a response that could not be written because the client closed the connection: the viewer left the
 * screen. Ktor raises it as one of the closed-channel throws, sometimes wrapped, so the whole cause chain is read.
 */
internal fun isClientHangUp(cause: Throwable): Boolean {
    var c: Throwable? = cause
    var depth = 0
    while (c != null && depth++ < 8) {
        if (c is ClosedWriteChannelException || c is ClosedReadChannelException || c is ClosedByteChannelException) return true
        c = c.cause
    }
    return false
}

/**
 * DEB-7047 (FR-1) — the route-exception handler's one line. A client hang-up is one INFO naming the redacted [path], kept out of the
 * Activity ring (so its ERROR count is not touched); every other throw is the ERROR it always was (DEB-1498: class and message).
 * Returns true when it was a hang-up, so the caller does not try to answer a connection that is gone.
 */
internal suspend fun logRouteException(path: String, cause: Throwable): Boolean {
    if (isClientHangUp(cause)) {
        Logger.info("Client closed the connection on $path: ${cause::class.simpleName}", "http", inActivity = false)
        return true
    }
    // Logger.error writes both the log line and the Activity entry in one call.
    Logger.error("Unhandled route exception on $path: ${cause::class.simpleName}: ${cause.message}", "http")
    return false
}
