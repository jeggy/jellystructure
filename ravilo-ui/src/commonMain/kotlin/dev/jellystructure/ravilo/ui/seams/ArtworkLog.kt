package dev.jellystructure.ravilo.ui.seams

/**
 * DEB-6761 (DEB-4390, FR-6, 2026-12-01) — what a failed artwork load writes to logcat under the tag `RaviloArtwork`:
 * the exception's class, the HTTP status if there was one, the attempt number, whether the wake window was open, and
 * the milliseconds since the app came on screen. Never the URL (a library path), never the exception's message (it
 * can carry one). Logcat only: nothing here reaches the server.
 */
internal fun artworkFailureLine(exceptionClass: String, httpStatus: Int?, attempt: Int, inWakeWindow: Boolean, sinceOnScreenMs: Long): String =
    "load failed: $exceptionClass status=${httpStatus ?: "-"} attempt=$attempt wake=${if (inWakeWindow) "open" else "closed"} sinceOnScreen=${sinceOnScreenMs}ms"

/** DEB-6761 (FR-6) — the line after a return on screen from 60 s or more away; a memory cache at 0 says Android trimmed it. */
internal fun artworkCacheLine(diskBytes: Long?, memoryBytes: Long?): String =
    "returned after 60 s or more: disk=${diskBytes ?: "-"} B memory=${memoryBytes ?: "-"} B"

/** Writes one failed load's [artworkFailureLine] on Android; nothing elsewhere (FR-6 is the Stue TV's). */
expect fun logArtworkFailure(throwable: Throwable, attempt: Int, inWakeWindow: Boolean, sinceOnScreenMs: Long)
