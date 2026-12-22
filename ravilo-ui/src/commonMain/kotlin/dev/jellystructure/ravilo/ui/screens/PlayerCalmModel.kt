package dev.jellystructure.ravilo.ui.screens

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * DEB-10068 (DEB-9778 FR-2, FR-3) — what the calm TV chrome decides, with no composition: the clock, *Ends at*, the time left, the row's order and
 * the line under what is playing. All computed on the device; nothing here asks the server.
 */

private const val MINUTE_MS = 60_000L

/**
 * FR-2 — *Ends at* is the device clock plus the time left, **rounded up to the whole minute**: a film never ends before the screen said it would.
 * A negative time left (a position past the duration) reads as none.
 */
internal fun endsAtEpochMs(nowMs: Long, leftMs: Long): Long {
    val end = nowMs + leftMs.coerceAtLeast(0L)
    return (end + MINUTE_MS - 1) / MINUTE_MS * MINUTE_MS
}

/** `21:14`, 24-hour, in the device's zone. */
internal fun clockText(epochMs: Long, zone: TimeZone): String {
    val t = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone)
    return t.hour.toString().padStart(2, '0') + ":" + t.minute.toString().padStart(2, '0')
}

/** FR-2 — the hour:minute *Ends at* shows now: [endsAtEpochMs] in the device's zone. */
internal fun endsAtText(nowMs: Long, leftMs: Long, zone: TimeZone): String = clockText(endsAtEpochMs(nowMs, leftMs), zone)

/** `−33:28`, or `−1:10:48` from an hour; the true minus sign, never a hyphen. Rounded up to the second, so the last second reads `−0:01`, not `−0:00`. */
internal fun timeLeftText(leftMs: Long): String {
    val secs = (leftMs.coerceAtLeast(0L) + 999L) / 1000L
    val h = secs / 3600
    val m = (secs % 3600) / 60
    val s = secs % 60
    val tail = s.toString().padStart(2, '0')
    return "−" + if (h > 0) "$h:${m.toString().padStart(2, '0')}:$tail" else "$m:$tail"
}

/**
 * FR-2, FR-3 — the row, left to right: ▶, Audio & Subs, then for an episode *Episodes* and (with a next one) *Next*, then *Speakers* where
 * [TvSpeakers] shows, and last picture in picture and full screen where the host has them. The bar is not in it: Up reaches the bar from the row.
 */
internal fun calmRowOrder(isEpisode: Boolean, hasNextEp: Boolean, hasSpeakers: Boolean, hasPip: Boolean = false, hasFullscreen: Boolean = false): List<PlFocus> =
    buildList {
        add(PlFocus.PLAY); add(PlFocus.TRACKS)
        if (isEpisode) add(PlFocus.EPISODES)
        if (isEpisode && hasNextEp) add(PlFocus.NEXT_EP)
        if (hasSpeakers) add(PlFocus.SPEAKERS)
        if (hasPip) add(PlFocus.PIP)
        if (hasFullscreen) add(PlFocus.FULLSCREEN)
    }

/**
 * FR-2 — the line under what is playing. An episode: its code and its title, by R346's one spelling (`S01E05 · Title`; the house code wins over the
 * round's `S3 · E1`). A film: its year, or nothing.
 */
internal fun calmEpisodeLine(isEpisode: Boolean, entryCode: String?, itemKicker: String?, title: String, year: Int?): String? =
    if (!isEpisode) year?.toString()
    else listOfNotNull(
        entryCode?.takeIf { it.isNotBlank() } ?: itemKicker?.substringAfterLast(" · ")?.takeIf { it.isNotBlank() },
        title.takeIf { it.isNotBlank() },
    ).joinToString(" · ").ifBlank { null }
