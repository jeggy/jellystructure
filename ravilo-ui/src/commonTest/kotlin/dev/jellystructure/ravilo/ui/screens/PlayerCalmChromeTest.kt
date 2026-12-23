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

    // ── FR-2, FR-3: the row ──────────────────────────────────────────────────────────

    @Test
    fun `an episode with a next episode has play, audio and subs, episodes, next`() {
        assertEquals(
            listOf(PlFocus.PLAY, PlFocus.TRACKS, PlFocus.EPISODES, PlFocus.NEXT_EP),
            calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = false),
        )
    }

    @Test
    fun `the last episode has no Next`() {
        assertEquals(
            listOf(PlFocus.PLAY, PlFocus.TRACKS, PlFocus.EPISODES),
            calmRowOrder(isEpisode = true, hasNextEp = false, hasSpeakers = false),
        )
    }

    @Test
    fun `a film has neither Episodes nor Next`() {
        assertEquals(listOf(PlFocus.PLAY, PlFocus.TRACKS), calmRowOrder(isEpisode = false, hasNextEp = false, hasSpeakers = false))
        // a film never has a next episode to offer, even if one were passed in
        assertEquals(listOf(PlFocus.PLAY, PlFocus.TRACKS), calmRowOrder(isEpisode = false, hasNextEp = true, hasSpeakers = false))
    }

    @Test
    fun `Speakers stands last while it shows, picture in picture and full screen after it`() {
        assertEquals(
            listOf(PlFocus.PLAY, PlFocus.TRACKS, PlFocus.EPISODES, PlFocus.NEXT_EP, PlFocus.SPEAKERS),
            calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = true),
        )
        assertEquals(
            listOf(PlFocus.PLAY, PlFocus.TRACKS, PlFocus.SPEAKERS, PlFocus.PIP, PlFocus.FULLSCREEN),
            calmRowOrder(isEpisode = false, hasNextEp = false, hasSpeakers = true, hasPip = true, hasFullscreen = true),
        )
    }

    @Test
    fun `the bar and the removed -10 and +30 are not in the row, and Audio and Subs is two presses from play`() {
        for (ep in listOf(true, false)) for (next in listOf(true, false)) for (sp in listOf(true, false)) {
            val row = calmRowOrder(ep, next, sp)
            assertFalse(PlFocus.SEEK_BAR in row)
            assertFalse(PlFocus.SKIP_BACK in row)
            assertFalse(PlFocus.SKIP_FWD in row)
            assertEquals(PlFocus.PLAY, row.first(), "the first focus is play")
            assertEquals(PlFocus.TRACKS, row[1], "Right, OK")
        }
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
