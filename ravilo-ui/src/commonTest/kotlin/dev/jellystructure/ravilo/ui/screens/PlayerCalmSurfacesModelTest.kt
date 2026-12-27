package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-10072 (DEB-9778 FR-9, FR-10) — which controls the row draws on each surface, for a film and for an episode, and what ⋯ holds. No composition:
 * the chrome draws what these say.
 */
class PlayerCalmSurfacesModelTest {
    private fun row(surface: CalmSurface, episode: Boolean, next: Boolean = episode, speakers: Boolean = false, pip: Boolean = false, full: Boolean = false) =
        calmRowItems(surface, isEpisode = episode, hasNextEp = next, hasSpeakers = speakers, hasPip = pip, hasFullscreen = full)

    // ── The phone, held sideways (FR-9) ─────────────────────────────────────────

    @Test
    fun `the phone's row is minus 10, play, plus 30, Audio and Subs by name, then the dots - for a film and an episode alike`() {
        val expected = listOf(CalmRowItem.SKIP_BACK, CalmRowItem.PLAY, CalmRowItem.SKIP_FWD, CalmRowItem.TRACKS, CalmRowItem.MORE)
        assertEquals(expected, row(CalmSurface.PHONE, episode = false))
        assertEquals(expected, row(CalmSurface.PHONE, episode = true, next = true))
        assertEquals(expected, row(CalmSurface.PHONE, episode = true, next = false))
    }

    @Test
    fun `nothing that lives in the dots stands on the phone's row`() {
        val r = row(CalmSurface.PHONE, episode = true, next = true, speakers = true, pip = true, full = true)
        for (gone in listOf(CalmRowItem.EPISODES, CalmRowItem.NEXT, CalmRowItem.PIP, CalmRowItem.FULLSCREEN, CalmRowItem.SPEAKERS, CalmRowItem.VOLUME)) assertFalse(gone in r, "$gone")
    }

    @Test
    fun `the dots hold Episodes, Next, Lock and Picture in picture, in that order, for an episode with a next one`() {
        assertEquals(listOf(CalmMoreItem.EPISODES, CalmMoreItem.NEXT, CalmMoreItem.LOCK, CalmMoreItem.PIP), calmMoreItems(isEpisode = true, hasNextEp = true, hasPip = true))
    }

    @Test
    fun `the dots drop Next on a season's last episode, Episodes and Next on a film, and Picture in picture where there is none`() {
        assertEquals(listOf(CalmMoreItem.EPISODES, CalmMoreItem.LOCK, CalmMoreItem.PIP), calmMoreItems(isEpisode = true, hasNextEp = false, hasPip = true))
        assertEquals(listOf(CalmMoreItem.LOCK, CalmMoreItem.PIP), calmMoreItems(isEpisode = false, hasNextEp = false, hasPip = true))
        assertEquals(listOf(CalmMoreItem.LOCK), calmMoreItems(isEpisode = false, hasNextEp = true, hasPip = false), "a film has no next episode, whatever the host says")
        assertEquals(listOf(CalmMoreItem.EPISODES, CalmMoreItem.NEXT, CalmMoreItem.LOCK), calmMoreItems(isEpisode = true, hasNextEp = true, hasPip = false))
    }

    @Test
    fun `Rotate is in the dots only while the system's rotation is locked, and it is last`() {
        assertFalse(CalmMoreItem.ROTATE in calmMoreItems(isEpisode = true, hasNextEp = true, hasPip = true, hasFullscreen = true))
        assertEquals(CalmMoreItem.ROTATE, calmMoreItems(isEpisode = true, hasNextEp = true, hasPip = true, hasFullscreen = true, hasRotate = true).last())
        assertEquals(listOf(CalmMoreItem.LOCK, CalmMoreItem.ROTATE), calmMoreItems(isEpisode = false, hasNextEp = false, hasPip = false, hasRotate = true))
    }

    @Test
    fun `Full screen is in the dots only where the host offers it, after Picture in picture and before Rotate`() {
        assertFalse(CalmMoreItem.FULLSCREEN in calmMoreItems(isEpisode = false, hasNextEp = false, hasPip = true, hasRotate = true))
        assertEquals(
            listOf(CalmMoreItem.LOCK, CalmMoreItem.PIP, CalmMoreItem.FULLSCREEN, CalmMoreItem.ROTATE),
            calmMoreItems(isEpisode = false, hasNextEp = false, hasPip = true, hasFullscreen = true, hasRotate = true),
        )
    }

    @Test
    fun `the S M L row ends the Subtitles list on the phone and the desktop, and the TV has none`() {
        assertTrue(calmShowsSubtitleSize(CalmSurface.PHONE))
        assertTrue(calmShowsSubtitleSize(CalmSurface.DESKTOP))
        assertFalse(calmShowsSubtitleSize(CalmSurface.TV))
    }

    @Test
    fun `the top strip clears the close button the frame draws on Linux, and stands at the edge where there is none`() {
        assertEquals(androidx.compose.ui.unit.Dp(0f), calmStripEndClearance(androidx.compose.ui.unit.Dp(0f)))
        assertEquals(androidx.compose.ui.unit.Dp(48f + 20f), calmStripEndClearance(androidx.compose.ui.unit.Dp(48f)))
    }

    @Test
    fun `Lock is always in the dots - the shipped rail always had it`() {
        for (ep in listOf(true, false)) for (next in listOf(true, false)) for (pip in listOf(true, false)) assertTrue(CalmMoreItem.LOCK in calmMoreItems(ep, next, pip))
    }

    // ── The desktop and the web (FR-10) ─────────────────────────────────────────

    @Test
    fun `the desktop's row for an episode is the volume, minus 10, play, plus 30, Audio and Subs, Episodes, Next, picture in picture and full screen`() {
        assertEquals(
            listOf(
                CalmRowItem.VOLUME, CalmRowItem.SKIP_BACK, CalmRowItem.PLAY, CalmRowItem.SKIP_FWD, CalmRowItem.TRACKS,
                CalmRowItem.EPISODES, CalmRowItem.NEXT, CalmRowItem.PIP, CalmRowItem.FULLSCREEN,
            ),
            row(CalmSurface.DESKTOP, episode = true, next = true, pip = true, full = true),
        )
    }

    @Test
    fun `a film on the desktop has neither Episodes nor Next`() {
        assertEquals(
            listOf(CalmRowItem.VOLUME, CalmRowItem.SKIP_BACK, CalmRowItem.PLAY, CalmRowItem.SKIP_FWD, CalmRowItem.TRACKS, CalmRowItem.FULLSCREEN),
            row(CalmSurface.DESKTOP, episode = false, next = true, full = true),
        )
    }

    @Test
    fun `picture in picture is the web's - the Mac and Linux, which have none, draw no such button`() {
        assertTrue(CalmRowItem.PIP in row(CalmSurface.DESKTOP, episode = false, pip = true, full = true))
        assertFalse(CalmRowItem.PIP in row(CalmSurface.DESKTOP, episode = false, pip = false, full = true))
    }

    @Test
    fun `the last episode of a season has Episodes but no Next on the desktop`() {
        val r = row(CalmSurface.DESKTOP, episode = true, next = false)
        assertTrue(CalmRowItem.EPISODES in r)
        assertFalse(CalmRowItem.NEXT in r)
    }

    @Test
    fun `the desktop never draws Speakers - that is the TV's button`() {
        assertFalse(CalmRowItem.SPEAKERS in row(CalmSurface.DESKTOP, episode = true, speakers = true))
    }

    // ── The TV keeps its row ────────────────────────────────────────────────────

    @Test
    fun `the TV's row has neither minus 10 nor plus 30 nor a volume, and keeps Speakers`() {
        // DEB-10879 (FR-14), DEB-11124 (FR-21 step 1) — Episodes stands left of play; when the measured row has no room for them the two icons are dropped (the shipped TV offers neither)
        val r = calmRowItems(CalmSurface.TV, isEpisode = true, hasNextEp = true, hasSpeakers = true, hasPip = true, hasFullscreen = true, dropIcons = true)
        assertEquals(listOf(CalmRowItem.EPISODES, CalmRowItem.PLAY, CalmRowItem.TRACKS, CalmRowItem.NEXT, CalmRowItem.SPEAKERS), r)
        assertEquals(
            listOf(CalmRowItem.PLAY, CalmRowItem.TRACKS, CalmRowItem.SPEAKERS, CalmRowItem.PIP, CalmRowItem.FULLSCREEN),
            row(CalmSurface.TV, episode = false, speakers = true, pip = true, full = true),
        )
    }

    // ── What the keys walk ──────────────────────────────────────────────────────

    @Test
    fun `the keys walk the desktop's row without the volume`() {
        assertEquals(
            listOf(PlFocus.SKIP_BACK, PlFocus.PLAY, PlFocus.SKIP_FWD, PlFocus.TRACKS, PlFocus.EPISODES, PlFocus.NEXT_EP, PlFocus.PIP, PlFocus.FULLSCREEN),
            calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = false, hasPip = true, hasFullscreen = true, surface = CalmSurface.DESKTOP),
        )
    }

    @Test
    fun `the keys walk the TV's row with play in the middle`() {
        // DEB-10879 (FR-14) — the first focus is still play, but the walk starts at Previous · Episodes
        assertEquals(PlFocus.PREVIOUS_EP, calmRowOrder(isEpisode = true, hasNextEp = true, hasSpeakers = false, hasPrevious = true).first())
    }

    // ── The slot stands on one line ─────────────────────────────────────────────

    @Test
    fun `the TV's slot line is the one it always stood on`() {
        assertEquals(CALM_SLOT_BOTTOM, calmSlotBottom(CalmSurface.TV))
    }

    @Test
    fun `on every surface the slot stands above the bar, not on the row`() {
        for (surface in CalmSurface.values()) {
            val m = calmMetrics(surface)
            assertTrue(calmSlotBottom(surface) > m.padBottom + m.play + CALM_TIMES_HEIGHT + CALM_BAR_BAND, "$surface")
        }
    }

    // ── The house floors (FR-9, FR-12) ──────────────────────────────────────────

    @Test
    fun `the phone's targets are at least 48 dp and its text at least 13 sp`() {
        val m = calmMetrics(CalmSurface.PHONE)
        assertTrue(m.target.value >= 48f && m.pillHeight.value >= 48f && m.play.value >= 48f)
        for (t in listOf(m.clockText, m.lineText, m.synopsisText, m.timesText, m.pillText)) assertTrue(t.value >= 13f, "$t")
        val p = calmPanelMetrics(CalmSurface.PHONE)
        assertTrue(p.row.value >= 48f && p.small.value >= 13f && p.text.value >= 13f)
    }

    @Test
    fun `the desktop's targets are at least 44`() {
        val m = calmMetrics(CalmSurface.DESKTOP)
        assertTrue(m.target.value >= 44f && m.pillHeight.value >= 44f)
    }
}
