package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10068 (DEB-9778 FR-1, FR-2, FR-3) — the calm TV chrome's decisions, with no composition: the setting, *Ends at*, the time left, the row and the
 * line under what is playing.
 */
class PlayerCalmChromeTest {
    private val utc = TimeZone.UTC
    private val min = 60_000L
    /** 21:14:20 UTC on some day, as an epoch: the day is no part of the test. */
    private val at2114_20 = 20_000L * 24 * 60 * min + (21 * 60 + 14) * min + 20_000L

    // ── FR-2: Ends at ────────────────────────────────────────────────────────────────

    @Test
    fun `Ends at rounds up to the whole minute`() {
        // 21:14:20 + 33:28 = 21:47:48 → 21:48
        assertEquals("21:48", endsAtText(at2114_20, 33 * min + 28_000L, utc))
        // 21:14:20 + 33:40 = 21:48:00 exactly → stays 21:48, never 21:49
        assertEquals("21:48", endsAtText(at2114_20, 33 * min + 40_000L, utc))
        // one second more is already the next minute
        assertEquals("21:49", endsAtText(at2114_20, 33 * min + 41_000L, utc))
    }

    @Test
    fun `Ends at never reads before the film really ends`() {
        for (leftSec in listOf(1L, 59L, 60L, 61L, 1799L, 2008L, 5400L, 6001L)) {
            val end = endsAtEpochMs(at2114_20, leftSec * 1000)
            assertTrue(end >= at2114_20 + leftSec * 1000, "left=$leftSec")
            assertTrue(end - (at2114_20 + leftSec * 1000) < min, "left=$leftSec")
            assertEquals(0L, end % min, "left=$leftSec is a whole minute")
        }
    }

    @Test
    fun `Ends at moves on while paused, because it reads the clock`() {
        val left = 33 * min + 28_000L
        assertEquals("21:48", endsAtText(at2114_20, left, utc))
        // ten minutes later with the position unchanged: ten minutes on
        assertEquals("21:58", endsAtText(at2114_20 + 10 * min, left, utc))
    }

    @Test
    fun `Ends at with nothing left, or a position past the end, is the clock rounded up`() {
        assertEquals("21:15", endsAtText(at2114_20, 0L, utc))
        assertEquals("21:15", endsAtText(at2114_20, -5_000L, utc))
    }

    @Test
    fun `the clock is 24-hour and zero-padded`() {
        assertEquals("21:14", clockText(at2114_20, utc))
        assertEquals("00:05", clockText(20_000L * 24 * 60 * min + 5 * min, utc))
    }

    // ── FR-2: the time left ────────────────────────────────────────────────────────────

    @Test
    fun `the time left reads minus m ss, and h mm ss from an hour`() {
        assertEquals("−33:28", timeLeftText(33 * min + 28_000L))
        assertEquals("−1:10:48", timeLeftText(70 * min + 48_000L))
        assertEquals("−0:00", timeLeftText(0L))
        assertEquals("−0:00", timeLeftText(-1L))
    }

    @Test
    fun `the last second reads one, not zero`() {
        assertEquals("−0:01", timeLeftText(1L))
        assertEquals("−0:01", timeLeftText(1_000L))
        assertEquals("−0:02", timeLeftText(1_001L))
    }

    // ── FR-2, FR-3, DEB-10879 (FR-14): the row ───────────────────────────────────────

    @Test
    fun `an episode with a next episode has Episodes, play, audio and subs, next`() {
        assertEquals(
            listOf(PlFocus.EPISODES, PlFocus.PLAY, PlFocus.TRACKS, PlFocus.NEXT_EP),
            calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = false),
        )
    }

    @Test
    fun `an episode with one before it has Previous and Episodes left of play, in that order`() {
        assertEquals(
            listOf(PlFocus.PREVIOUS_EP, PlFocus.EPISODES, PlFocus.PLAY, PlFocus.TRACKS, PlFocus.NEXT_EP, PlFocus.SPEAKERS),
            calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = true, hasPrevious = true),
        )
    }

    @Test
    fun `the last episode has no Next`() {
        assertEquals(
            listOf(PlFocus.EPISODES, PlFocus.PLAY, PlFocus.TRACKS),
            calmRowOrder(isEpisode = true, hasNextEp = false, hasSpeakers = false),
        )
    }

    @Test
    fun `a film has neither Previous, Episodes nor Next, and nothing stands left of play`() {
        assertEquals(listOf(PlFocus.PLAY, PlFocus.TRACKS), calmRowOrder(isEpisode = false, hasNextEp = false, hasSpeakers = false))
        // a film never has a next or a previous episode to offer, even if they were passed in
        assertEquals(listOf(PlFocus.PLAY, PlFocus.TRACKS), calmRowOrder(isEpisode = false, hasNextEp = true, hasSpeakers = false, hasPrevious = true))
    }

    @Test
    fun `Speakers stands after Next, picture in picture and full screen after it`() {
        assertEquals(
            listOf(PlFocus.EPISODES, PlFocus.PLAY, PlFocus.TRACKS, PlFocus.NEXT_EP, PlFocus.SPEAKERS),
            calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = true),
        )
        assertEquals(
            listOf(PlFocus.PLAY, PlFocus.TRACKS, PlFocus.SPEAKERS, PlFocus.PIP, PlFocus.FULLSCREEN),
            calmRowOrder(isEpisode = false, hasNextEp = false, hasSpeakers = true, hasPip = true, hasFullscreen = true),
        )
    }

    @Test
    fun `the bar and the removed -10 and +30 are not in the row, and Audio and Subs is Right, OK from play`() {
        for (ep in listOf(true, false)) for (next in listOf(true, false)) for (sp in listOf(true, false)) for (prev in listOf(true, false)) {
            val row = calmRowOrder(ep, next, sp, hasPrevious = prev)
            assertFalse(PlFocus.SEEK_BAR in row)
            assertFalse(PlFocus.SKIP_BACK in row)
            assertFalse(PlFocus.SKIP_FWD in row)
            assertEquals(PlFocus.TRACKS, row[row.indexOf(PlFocus.PLAY) + 1], "Right, OK")
        }
    }

    /** The key walk of `dpadLeft` / `dpadRight` over [calmRowOrder]: one step, and nothing at an end. */
    private fun walk(row: List<PlFocus>, from: PlFocus, step: Int): PlFocus {
        val i = row.indexOf(from) + step
        return if (i in row.indices) row[i] else from
    }

    @Test
    fun `from play Left reaches Episodes, Left again Previous, and the ends do nothing`() {
        val row = calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = true, hasPrevious = true)
        assertEquals(PlFocus.EPISODES, walk(row, PlFocus.PLAY, -1))
        assertEquals(PlFocus.PREVIOUS_EP, walk(row, PlFocus.EPISODES, -1))
        assertEquals(PlFocus.PREVIOUS_EP, walk(row, PlFocus.PREVIOUS_EP, -1), "Left from the leftmost does nothing")
        assertEquals(PlFocus.SPEAKERS, walk(row, PlFocus.SPEAKERS, 1), "Right from the rightmost does nothing")
        assertEquals(PlFocus.TRACKS, walk(row, PlFocus.PLAY, 1))
    }

    @Test
    fun `on a series' first episode the left holds Episodes alone`() {
        val row = calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = false, hasPrevious = false)
        assertEquals(PlFocus.EPISODES, row.first())
        assertFalse(PlFocus.PREVIOUS_EP in row)
    }

    @Test
    fun `the row's drawn order has the left group before play and the right group after it`() {
        val items = calmRowItems(CalmSurface.TV, isEpisode = true, hasNextEp = true, hasSpeakers = true, hasPrevious = true)
        assertEquals(
            listOf(CalmRowItem.PREVIOUS, CalmRowItem.EPISODES, CalmRowItem.PLAY, CalmRowItem.TRACKS, CalmRowItem.NEXT, CalmRowItem.SPEAKERS),
            items,
        )
    }

    @Test
    fun `the desktop and the phone have no Previous and keep their order`() {
        val desk = calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = false, surface = CalmSurface.DESKTOP, hasPrevious = true)
        assertFalse(PlFocus.PREVIOUS_EP in desk)
        assertEquals(listOf(PlFocus.SKIP_BACK, PlFocus.PLAY, PlFocus.SKIP_FWD, PlFocus.TRACKS, PlFocus.EPISODES, PlFocus.NEXT_EP), desk)
        assertFalse(PlFocus.PREVIOUS_EP in calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = false, surface = CalmSurface.PHONE, hasPrevious = true))
    }

    @Test
    fun `Speakers never moves play - a crowded right group drops picture in picture and full screen`() {
        // today's TV (neither offered): nothing dropped
        assertEquals(PlFocus.SPEAKERS, calmRowOrder(true, true, true, hasPrevious = true).last())
        // so many right-hand controls that the group would reach play: the two icons go, Speakers stays
        val crowded = calmRowOrder(true, true, true, hasPip = true, hasFullscreen = true, hasPrevious = true)
        assertFalse(PlFocus.PIP in crowded)
        assertFalse(PlFocus.FULLSCREEN in crowded)
        assertEquals(PlFocus.SPEAKERS, crowded.last())
        // a film with them all still has room
        assertEquals(listOf(PlFocus.PLAY, PlFocus.TRACKS, PlFocus.SPEAKERS, PlFocus.PIP, PlFocus.FULLSCREEN), calmRowOrder(false, false, true, hasPip = true, hasFullscreen = true))
        assertTrue(calmRightGroupReachesPlay(wordedPills = 3, iconPills = 2))
        assertFalse(calmRightGroupReachesPlay(wordedPills = 3, iconPills = 0))
    }

    // ── DEB-10879 (FR-15): Previous ───────────────────────────────────────────────────

    private fun ep(id: String, kicker: String) = PlayerEpisodeEntry(
        id = id, numberLabel = null, title = "t-$id", kicker = kicker, durationLabel = "42m", progressPct = 0f, watched = false, stillUrls = emptyList(), overview = null,
    )

    private val twoSeasons = listOf(ep("s1e1", "S01E01"), ep("s1e2", "S01E02"), ep("s2e1", "S02E01"), ep("s2e2", "S02E02"))

    @Test
    fun `Previous is the entry just before the playing one, across a season boundary`() {
        assertEquals("s1e1", calmPreviousEpisode(twoSeasons, 1, nothingFollows = false, shuffled = false)?.id)
        assertEquals("s1e2", calmPreviousEpisode(twoSeasons, 2, nothingFollows = false, shuffled = false)?.id, "S02E01 plays season 1's last")
    }

    @Test
    fun `no Previous for the list's first entry, with no list, or an index off the list`() {
        assertNull(calmPreviousEpisode(twoSeasons, 0, nothingFollows = false, shuffled = false))
        assertNull(calmPreviousEpisode(null, 3, nothingFollows = false, shuffled = false))
        assertNull(calmPreviousEpisode(emptyList(), 0, nothingFollows = false, shuffled = false))
        assertNull(calmPreviousEpisode(twoSeasons, 9, nothingFollows = false, shuffled = false))
        assertNull(calmPreviousEpisode(twoSeasons, -1, nothingFollows = false, shuffled = false))
    }

    @Test
    fun `no Previous on a newest-first series or during a shuffle`() {
        assertNull(calmPreviousEpisode(twoSeasons, 2, nothingFollows = true, shuffled = false))
        assertNull(calmPreviousEpisode(twoSeasons, 2, nothingFollows = false, shuffled = true))
    }

    // ── FR-2: the line under what is playing ────────────────────────────────────────────

    @Test
    fun `an episode reads its code and its title`() {
        assertEquals("S03E01 · Pilot", calmEpisodeLine(true, "S03E01", "Series · S03E01", "Pilot", null))
    }

    @Test
    fun `an episode with no rail entry takes the code from the kicker`() {
        assertEquals("S03E01 · Pilot", calmEpisodeLine(true, null, "Series · S03E01", "Pilot", null))
        assertEquals("S03E01 · Pilot", calmEpisodeLine(true, null, "S03E01", "Pilot", null))
        assertEquals("Pilot", calmEpisodeLine(true, null, null, "Pilot", null))
    }

    @Test
    fun `a film reads its year, or nothing`() {
        assertEquals("1999", calmEpisodeLine(false, null, null, "A Film", 1999))
        assertNull(calmEpisodeLine(false, null, null, "A Film", null))
    }

    // ── FR-1: which chrome a play opens with ────────────────────────────────────────────

    @Test
    fun `off, a play opens the shipped chrome everywhere`() {
        for (f in LayoutFamily.values()) for (h in listOf(true, false)) assertNull(calmChromeFor(false, h, f, tvPlatform = true), "$f handset=$h")
    }

    @Test
    fun `on, every client has a surface - the phone's player, the TV, and every other window the desktop's`() {
        assertEquals(CalmSurface.TV, calmChromeFor(true, handset = false, family = LayoutFamily.TV, tvPlatform = true))
        assertEquals(CalmSurface.PHONE, calmChromeFor(true, handset = true, family = LayoutFamily.PHONE, tvPlatform = false))
        assertEquals(CalmSurface.DESKTOP, calmChromeFor(true, handset = false, family = LayoutFamily.DESKTOP, tvPlatform = false))
        // R337 — a desktop window under 600 dp is laid out as a phone but is still the desktop's player (its `handset` is false).
        assertEquals(CalmSurface.DESKTOP, calmChromeFor(true, handset = false, family = LayoutFamily.PHONE, tvPlatform = false))
    }

    @Test
    fun `Ravilo Web at a wide window is in the TV family but draws the desktop's chrome - it is never a TV`() {
        // DEB-10406 — isDesktopPlatform is false on the web, so its wide window has LayoutFamily.TV; only a TV platform draws the TV's chrome.
        assertEquals(CalmSurface.DESKTOP, calmChromeFor(true, handset = false, family = LayoutFamily.TV, tvPlatform = false))
        assertEquals(CalmSurface.PHONE, calmChromeFor(true, handset = true, family = LayoutFamily.TV, tvPlatform = false))
    }
}

/** DEB-10068 (FR-1) — the setting is off by default, kept on the device and gone from nowhere but its own switch. */
class NewVideoPlayerSettingTest {
    private class Store {
        val map = HashMap<String, String>()
        fun setting() = NewVideoPlayerSetting({ map[it] }, { k, v -> if (v == null) map.remove(k) else map[k] = v })
    }

    @Test
    fun `it is off by default`() {
        assertFalse(Store().setting().enabled)
    }

    @Test
    fun `turned on it survives a new reader of the same device store`() {
        val store = Store()
        store.setting().enabled = true
        assertTrue(store.setting().enabled, "a restart reads the same store")
        assertEquals("1", store.map[NewVideoPlayerSetting.KEY])
    }

    @Test
    fun `turned off it returns to the default and leaves no key behind`() {
        val store = Store()
        store.setting().enabled = true
        store.setting().enabled = false
        assertFalse(store.setting().enabled)
        assertFalse(NewVideoPlayerSetting.KEY in store.map)
    }

    @Test
    fun `it does not follow the viewer to another device, because another device is another store`() {
        val here = Store().also { it.setting().enabled = true }
        val there = Store()
        assertFalse(there.setting().enabled)
        assertTrue(here.setting().enabled)
    }

    @Test
    fun `a device store that throws reads as off and does not crash a play`() {
        val broken = NewVideoPlayerSetting({ error("no store") }, { _, _ -> error("no store") })
        assertFalse(broken.enabled)
        broken.enabled = true
        assertFalse(broken.enabled)
    }

    @Test
    fun `any value but on reads as off`() {
        val store = Store()
        store.map[NewVideoPlayerSetting.KEY] = "0"
        assertFalse(store.setting().enabled)
        store.map[NewVideoPlayerSetting.KEY] = "true"
        assertFalse(store.setting().enabled)
    }
}
