package dev.jellystructure.ravilo.ui.screens

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * DEB-10068 (DEB-9778 FR-2, FR-3) — what the calm TV chrome decides, with no composition: the clock, *Ends at*, the time left, the row's order and
 * the line under what is playing. All computed on the device; nothing here asks the server.
 */

private const val MINUTE_MS = 60_000L

/** DEB-10072 (FR-1) — the three places the new chrome is drawn: the TV (FR-2), the phone held sideways (FR-9) and the desktop and Ravilo Web (FR-10). */
internal enum class CalmSurface { TV, PHONE, DESKTOP }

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

/** DEB-10072 (FR-9, FR-10) — what stands on the row of any surface, left to right as the surface draws it. [VOLUME] and [MORE] are not controls the keys walk. */
internal enum class CalmRowItem { VOLUME, SKIP_BACK, PLAY, SKIP_FWD, TRACKS, PREVIOUS, EPISODES, NEXT, SPEAKERS, PIP, FULLSCREEN, MORE }

/**
 * FR-2, FR-9, FR-10, DEB-10879 (FR-14) — which controls the row draws, by surface and by what is playing, left to right as the surface draws them.
 * - **TV:** *Previous* (an episode with one before it) and *Episodes* (an episode) at the left gutter, ▶ in the middle, then *Audio & Subs*, *Next* (an episode
 *   with a next one), *Speakers* where [TvSpeakers] shows, and last picture in picture and full screen where the host has them. No −10 / +30.
 * - **Phone:** −10 · ▶ · +30, *Audio & Subs* by name, then ⋯ — which holds the rest ([calmMoreItems]), so nothing else stands on the row.
 * - **Desktop and web:** the volume, −10 · ▶ · +30, *Audio & Subs*, then for an episode *Episodes* and *Next*, picture in picture (the web) and full screen.
 */
internal fun calmRowItems(
    surface: CalmSurface, isEpisode: Boolean, hasNextEp: Boolean, hasSpeakers: Boolean = false, hasPip: Boolean = false, hasFullscreen: Boolean = false,
    hasPrevious: Boolean = false,
): List<CalmRowItem> = buildList {
    when (surface) {
        CalmSurface.TV -> {
            if (isEpisode && hasPrevious) add(CalmRowItem.PREVIOUS)
            if (isEpisode) add(CalmRowItem.EPISODES)
            add(CalmRowItem.PLAY)
        }
        CalmSurface.PHONE -> { add(CalmRowItem.SKIP_BACK); add(CalmRowItem.PLAY); add(CalmRowItem.SKIP_FWD) }
        CalmSurface.DESKTOP -> { add(CalmRowItem.VOLUME); add(CalmRowItem.SKIP_BACK); add(CalmRowItem.PLAY); add(CalmRowItem.SKIP_FWD) }
    }
    add(CalmRowItem.TRACKS)
    if (surface == CalmSurface.PHONE) { add(CalmRowItem.MORE); return@buildList }
    if (surface != CalmSurface.TV && isEpisode) add(CalmRowItem.EPISODES)
    if (isEpisode && hasNextEp) add(CalmRowItem.NEXT)
    if (surface == CalmSurface.TV && hasSpeakers) add(CalmRowItem.SPEAKERS)
    // FR-14 — Speakers never moves ▶: when the right group would reach it, picture in picture and full screen are dropped (the shipped TV has neither).
    val dropsIcons = surface == CalmSurface.TV && calmRightGroupReachesPlay(1 + (if (isEpisode && hasNextEp) 1 else 0) + (if (hasSpeakers) 1 else 0), (if (hasPip) 1 else 0) + (if (hasFullscreen) 1 else 0))
    if (hasPip && !dropsIcons) add(CalmRowItem.PIP)
    if (hasFullscreen && !dropsIcons) add(CalmRowItem.FULLSCREEN)
}

/**
 * FR-14 — the TV's stage is 960 dp wide, ▶ at its middle. The right group (a worded pill is about 124 dp with its gap, an icon about 52) reaches ▶ when it is wider
 * than the half-stage less the gutter, ▶'s own half and the clear gap the left group keeps (48 + 22 + 16 dp).
 */
internal fun calmRightGroupReachesPlay(wordedPills: Int, iconPills: Int): Boolean =
    iconPills > 0 && wordedPills * 124 + iconPills * 52 > 960 / 2 - 48 - 22 - 16

/**
 * DEB-10879 (FR-15) — the entry *Previous* plays: the one just before the playing episode in the episode rail's own list, in its order and across seasons.
 * None when the rail's list has none before it (a series' first episode, or no list), on a newest-first series ([nothingFollows], which has no *Next* either) or
 * during a shuffle.
 */
internal fun calmPreviousEpisode(episodes: List<PlayerEpisodeEntry>?, currentIndex: Int, nothingFollows: Boolean, shuffled: Boolean): PlayerEpisodeEntry? =
    if (nothingFollows || shuffled || episodes == null || currentIndex < 1 || currentIndex > episodes.size) null else episodes[currentIndex - 1]

/** FR-9 — what ⋯ holds on the phone, in the owner's order: *Episodes* (an episode), *Next* (an episode with a next one — by his decision of 2026-12-21), *Lock*, *Picture in picture* (where there is one). */
internal enum class CalmMoreItem { EPISODES, NEXT, LOCK, PIP }

internal fun calmMoreItems(isEpisode: Boolean, hasNextEp: Boolean, hasPip: Boolean): List<CalmMoreItem> = buildList {
    if (isEpisode) add(CalmMoreItem.EPISODES)
    if (isEpisode && hasNextEp) add(CalmMoreItem.NEXT)
    add(CalmMoreItem.LOCK)
    if (hasPip) add(CalmMoreItem.PIP)
}

/**
 * FR-2, FR-3, DEB-10879 (FR-14) — the controls Left and Right walk: [calmRowItems] without the two that no key reaches (the volume, ⋯). On the TV that is Previous,
 * Episodes, ▶, Audio & Subs, Next, Speakers, picture in picture and full screen; on the desktop −10 and +30 stand either side of ▶.
 */
internal fun calmRowOrder(
    isEpisode: Boolean, hasNextEp: Boolean, hasSpeakers: Boolean, hasPip: Boolean = false, hasFullscreen: Boolean = false, surface: CalmSurface = CalmSurface.TV,
    hasPrevious: Boolean = false,
): List<PlFocus> = calmRowItems(surface, isEpisode, hasNextEp, hasSpeakers, hasPip, hasFullscreen, hasPrevious).mapNotNull { it.focus }

internal val CalmRowItem.focus: PlFocus? get() = when (this) {
    CalmRowItem.SKIP_BACK -> PlFocus.SKIP_BACK
    CalmRowItem.PLAY -> PlFocus.PLAY
    CalmRowItem.SKIP_FWD -> PlFocus.SKIP_FWD
    CalmRowItem.TRACKS -> PlFocus.TRACKS
    CalmRowItem.PREVIOUS -> PlFocus.PREVIOUS_EP
    CalmRowItem.EPISODES -> PlFocus.EPISODES
    CalmRowItem.NEXT -> PlFocus.NEXT_EP
    CalmRowItem.SPEAKERS -> PlFocus.SPEAKERS
    CalmRowItem.PIP -> PlFocus.PIP
    CalmRowItem.FULLSCREEN -> PlFocus.FULLSCREEN
    CalmRowItem.VOLUME, CalmRowItem.MORE -> null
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
