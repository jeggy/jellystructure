package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.unit.dp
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
    hasPrevious: Boolean = false, dropIcons: Boolean = false,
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
    // FR-14, DEB-11124 (FR-21 step 1) — Speakers never moves ▶: when the measured right group would come within 16 dp of it, picture in picture and full screen go
    // ([dropIcons], decided by [calmTvFit] from the laid-out text; the shipped TV has neither).
    if (hasPip && !dropIcons) add(CalmRowItem.PIP)
    if (hasFullscreen && !dropIcons) add(CalmRowItem.FULLSCREEN)
}

/** DEB-11124 (FR-21 step 1) — [items] as the row draws them when picture in picture and full screen have gone. The one place both the drawing and the key walk read. */
internal fun calmWithoutIcons(items: List<CalmRowItem>): List<CalmRowItem> = items.filter { it != CalmRowItem.PIP && it != CalmRowItem.FULLSCREEN }

/** DEB-11124 (FR-21) — what stands right of ▶ on the TV: the controls after it, never ▶ itself. */
internal fun calmTvRight(items: List<CalmRowItem>): List<CalmRowItem> {
    val playAt = items.indexOf(CalmRowItem.PLAY)
    return if (playAt < 0) emptyList() else items.subList(playAt + 1, items.size)
}

/** DEB-11124 (FR-21) — the clear gap, in dp, between ▶ and the nearest control on the row. */
internal const val CALM_PLAY_CLEARANCE_DP = 16f

/**
 * DEB-11124 (FR-21) — how the TV's right group gives way. [step] 0 is the whole group; 1 drops picture in picture and full screen ([dropsIcons]); 2 draws Speakers as its
 * glyph and the room alone; 3 shortens the room with *…*. [speakersRoom] is the text Speakers draws at steps 2 and 3, null when it draws the word and the room (FR-1).
 */
/** [tracksWordless] is the phone's: *Audio & Subs* draws its glyph alone when the word would bring it within 16 dp of +30 (FR-21, amendment of 2026-12-27 on the phone). */
internal class CalmTvFit(val step: Int, val dropsIcons: Boolean, val speakersRoom: String?, val tracksWordless: Boolean = false) {
    override fun toString() = "CalmTvFit(step=$step, dropsIcons=$dropsIcons, speakersRoom=$speakersRoom, tracksWordless=$tracksWordless)"
}

private val CalmRoomCount = Regex(" \\+ \\d+$")

/** FR-21 step 3 — [room] cut to [keep] characters with *…* at the end; a trailing *+ n* (the rest of a group) stays whole. A room that is no longer than [keep] is returned as it is. */
internal fun calmShortenRoom(room: String, keep: Int): String {
    val count = CalmRoomCount.find(room)
    val base = if (count != null) room.substring(0, count.range.first) else room
    if (base.length <= keep) return room
    var head = base.take(keep.coerceAtLeast(1))
    if (head.last().isHighSurrogate()) head = head.dropLast(1).ifEmpty { base.take(2) }
    return head.trimEnd().ifEmpty { head } + "…" + (count?.value ?: "")
}

/**
 * DEB-11124 (FR-21) — the step the TV's right group lands on, measured. [right] is what stands after ▶ with everything the host offers; [pillWidth] is a control's width in
 * dp at rest (its padding, glyph and laid-out text), given the text Speakers draws (null: the word and the room). The group, its [gap]s and the leftmost control's
 * growth to [grow] must stay inside [budget] dp — the half-row less ▶'s half and the 16 dp clear gap — so a focused pill never comes closer.
 * With no [room] (a music group, where Speakers is only a word) steps 2 and 3 have nothing to shorten and the group stops at step 1.
 */
internal fun calmTvFit(right: List<CalmRowItem>, room: String?, budget: Float, gap: Float, grow: Float, pillWidth: (CalmRowItem, String?) -> Float): CalmTvFit {
    fun fits(items: List<CalmRowItem>, drawn: String?): Boolean {
        val pills = items.filter { it.focus != null && it != CalmRowItem.PLAY }
        if (pills.isEmpty()) return true
        val widths = pills.map { pillWidth(it, drawn) }
        return widths.sum() + gap * (pills.size - 1) + (grow - 1f) / 2f * widths.first() <= budget
    }
    if (fits(right, null)) return CalmTvFit(0, false, null)
    val kept = calmWithoutIcons(right)
    if (fits(kept, null)) return CalmTvFit(1, true, null)
    if (room == null || CalmRowItem.SPEAKERS !in kept) return CalmTvFit(1, true, null)
    if (fits(kept, room)) return CalmTvFit(2, true, room)
    for (keep in room.length - 1 downTo 1) {
        val cut = calmShortenRoom(room, keep)
        if (fits(kept, cut)) return CalmTvFit(3, true, cut)
    }
    return CalmTvFit(3, true, calmShortenRoom(room, 1))
}

/**
 * DEB-11125 (FR-21, the desktop and Ravilo Web) — how the desktop's row gives way, measured. [step] 0 is the whole row; 1 has dropped the words of [wordless] (from the right: *Next*, then
 * *Episodes*, then *Audio & Subs*; each keeps its glyph in a 44 dp target); 2 has folded the volume to its speaker button ([volumeFolded]) with every word gone; 3 is the phone's sideways row
 * ([sideways]: −10 · ▶ · +30, *Audio & Subs*, ⋯), where [tracksWordless] is the phone's own rule (FR-21, amendment of 2026-12-27).
 */
internal class CalmDesktopFit(
    val step: Int, val wordless: Set<CalmRowItem>, val volumeFolded: Boolean, val sideways: Boolean, val tracksWordless: Boolean = false,
    /** Step 4 — the side margin is 16 dp and *Audio & Subs* stands in ⋯ ([CalmSidewaysTightItems]). */
    val tight: Boolean = false,
) {
    override fun toString() = "CalmDesktopFit(step=$step, wordless=$wordless, volumeFolded=$volumeFolded, sideways=$sideways, tracksWordless=$tracksWordless, tight=$tight)"
}

/** FR-21 — the order the desktop's worded pills drop their words in: from the right. */
internal val CalmDesktopWordOrder = listOf(CalmRowItem.NEXT, CalmRowItem.EPISODES, CalmRowItem.TRACKS)

/** FR-9 — the phone's sideways row, which is what step 3 of the desktop's ladder draws. */
internal val CalmSidewaysItems = listOf(CalmRowItem.SKIP_BACK, CalmRowItem.PLAY, CalmRowItem.SKIP_FWD, CalmRowItem.TRACKS, CalmRowItem.MORE)

/** DEB-11125 (FR-21 step 4) — the desktop's row at its narrowest: ⋯ alone on the right, holding *Audio & Subs* first. */
internal val CalmSidewaysTightItems = CalmSidewaysItems.filter { it != CalmRowItem.TRACKS }

/** DEB-11125 (FR-21 step 4) — the side margin of the desktop's transport band, 40 dp, and at step 4 16 dp. */
internal const val CALM_DESKTOP_MARGIN_DP = 40f
internal const val CALM_DESKTOP_MARGIN_TIGHT_DP = 16f

/** FR-21 — half of −10 · ▶ · +30 in dp: ▶ over two, the 12 dp between, and a skip button's target (its 6 dp of ring included). The same on the phone and the desktop. */
internal fun calmCentreHalf(play: Float, target: Float): Float = play / 2f + 12f + (target + 6f)

/**
 * DEB-11125 (FR-21) — the step the desktop's row lands on. [right] is what stands right of +30 with everything the host offers (*Audio & Subs*, *Episodes*, *Next*, picture in picture, full screen);
 * [budget] is the room each side of the centre group in dp — half the row, less [calmCentreHalf] and the 16 dp clear gap. The right group ([gap] apart) and the volume ([volumeWide], or
 * [volumeNarrow] folded) must each fit it. [pillWidth] is a control's width at rest, worded or not. Each step is taken only when the one before it is not enough; when step 3's group does not
 * fit ([sidewaysFits]) the answer is step 4: the margin goes from 40 to 16 dp and *Audio & Subs* moves into ⋯.
 */
internal fun calmDesktopFit(
    right: List<CalmRowItem>, budget: Float, gap: Float, volumeWide: Float, volumeNarrow: Float, pillWidth: (CalmRowItem, Boolean) -> Float, sidewaysTracksWordless: Boolean,
    sidewaysFits: Boolean = true,
): CalmDesktopFit {
    val droppable = CalmDesktopWordOrder.filter { it in right }
    fun groupFits(wordless: Set<CalmRowItem>): Boolean {
        val widths = right.map { pillWidth(it, it in wordless) }
        return widths.isEmpty() || widths.sum() + gap * (widths.size - 1) <= budget
    }
    for (k in 0..droppable.size) {
        val dropped = droppable.take(k).toSet()
        if (groupFits(dropped) && volumeWide <= budget) return CalmDesktopFit(if (k == 0) 0 else 1, dropped, volumeFolded = false, sideways = false)
    }
    val all = droppable.toSet()
    if (groupFits(all) && volumeNarrow <= budget) return CalmDesktopFit(2, all, volumeFolded = true, sideways = false)
    if (!sidewaysFits) return CalmDesktopFit(4, emptySet(), volumeFolded = true, sideways = true, tracksWordless = true, tight = true)
    return CalmDesktopFit(3, emptySet(), volumeFolded = true, sideways = true, tracksWordless = sidewaysTracksWordless)
}

/**
 * DEB-10879 (FR-15) — the entry *Previous* plays: the one just before the playing episode in the episode rail's own list, in its order and across seasons.
 * None when the rail's list has none before it (a series' first episode, or no list), on a newest-first series ([nothingFollows], which has no *Next* either) or
 * during a shuffle.
 */
internal fun calmPreviousEpisode(episodes: List<PlayerEpisodeEntry>?, currentIndex: Int, nothingFollows: Boolean, shuffled: Boolean): PlayerEpisodeEntry? =
    if (nothingFollows || shuffled || episodes == null || currentIndex < 1 || currentIndex > episodes.size) null else episodes[currentIndex - 1]

/**
 * FR-9, DEB-11096 (FR-20) — what ⋯ holds on the phone, in the owner's order: *Episodes* (an episode), *Next* (an episode with a next one — by his decision of
 * 2026-12-21), *Lock*, *Picture in picture* (where there is one), *Full screen* (a handset-sized web tab, where [PlayerFullscreen.available]) and *Rotate* last
 * (only while the system's rotation is locked).
 */
internal enum class CalmMoreItem { TRACKS, EPISODES, NEXT, LOCK, PIP, FULLSCREEN, ROTATE }

internal fun calmMoreItems(isEpisode: Boolean, hasNextEp: Boolean, hasPip: Boolean, hasFullscreen: Boolean = false, hasRotate: Boolean = false, hasLock: Boolean = true, hasTracks: Boolean = false): List<CalmMoreItem> = buildList {
    if (hasTracks) add(CalmMoreItem.TRACKS)   // DEB-11125 (FR-21 step 4) — Audio & Subs stands first in ⋯ when the row has no room for it
    if (isEpisode) add(CalmMoreItem.EPISODES)
    if (isEpisode && hasNextEp) add(CalmMoreItem.NEXT)
    if (hasLock) add(CalmMoreItem.LOCK)   // DEB-11125 — the desktop's ⋯ (FR-21 step 3) has no lock
    if (hasPip) add(CalmMoreItem.PIP)
    if (hasFullscreen) add(CalmMoreItem.FULLSCREEN)
    if (hasRotate) add(CalmMoreItem.ROTATE)
}

/** DEB-11096 (FR-20; FR-R337-9) — how far the top strip's right end stands in from the window's edge: clear of the buttons the frame draws there (Linux's close button), by 20 dp as the toolbar does. None where there are none. */
internal fun calmStripEndClearance(controlsWidth: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    if (controlsWidth > androidx.compose.ui.unit.Dp.Hairline) controlsWidth + 20.dp else 0.dp

/**
 * DEB-11096 (FR-20; FR-R244-10, FR-R329-5) — whether the Subtitles list ends with the S / M / L row: on the phone's sheet and the Mac and Linux panel, where it sits
 * as *Sound plays on* sits under Audio. The TV has none today and gets none.
 */
internal fun calmShowsSubtitleSize(surface: CalmSurface): Boolean = surface != CalmSurface.TV

/**
 * FR-2, FR-3, DEB-10879 (FR-14) — the controls Left and Right walk: [calmRowItems] without the two that no key reaches (the volume, ⋯). On the TV that is Previous,
 * Episodes, ▶, Audio & Subs, Next, Speakers, picture in picture and full screen; on the desktop −10 and +30 stand either side of ▶.
 */
internal fun calmRowOrder(
    isEpisode: Boolean, hasNextEp: Boolean, hasSpeakers: Boolean, hasPip: Boolean = false, hasFullscreen: Boolean = false, surface: CalmSurface = CalmSurface.TV,
    hasPrevious: Boolean = false, dropIcons: Boolean = false,
): List<PlFocus> = calmRowItems(surface, isEpisode, hasNextEp, hasSpeakers, hasPip, hasFullscreen, hasPrevious, dropIcons).mapNotNull { it.focus }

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
