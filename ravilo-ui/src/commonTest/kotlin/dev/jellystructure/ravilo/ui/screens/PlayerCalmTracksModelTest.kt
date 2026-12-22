package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10069 (DEB-9778 FR-5) — the four key rules of the side-by-side Audio & Subs, with no composition, on lists of different lengths: two audio rows
 * against twenty subtitle rows, the way tv-11 draws them.
 */
class PlayerCalmTracksModelTest {
    private fun shape(audio: Int = 3, audioOn: Int = 0, subs: Int = 20, subsOn: Int = 0, versions: Int = 1, versionOn: Int = 0) = calmPanelShape(
        CalmListShape(audio, audioOn), CalmListShape(subs, subsOn), CalmListShape(versions, versionOn), pictureVersions = versions,
    )

    // ── Rule 1: opens in Subtitles, on the row that is on ────────────────────────────

    @Test
    fun `it opens in Subtitles on Off when subtitles are off`() {
        assertEquals(CalmPos(CALM_LIST_SUBTITLES, 0), calmPanelOpen(shape(subsOn = 0)))
    }

    @Test
    fun `it opens in Subtitles on the row that is on, however far down it is`() {
        assertEquals(CalmPos(CALM_LIST_SUBTITLES, 13), calmPanelOpen(shape(subsOn = 13)))
        assertEquals(CalmPos(CALM_LIST_SUBTITLES, 2), calmPanelOpen(shape(subs = 3, subsOn = 2)))
    }

    @Test
    fun `it never opens on the audio list, whatever the audio row`() {
        assertEquals(CALM_LIST_SUBTITLES, calmPanelOpen(shape(audioOn = 1)).list)
    }

    // ── Rule 3: Left and Right land on the other list's chosen row ──────────────────

    @Test
    fun `Right from any audio row lands on the subtitle that is on`() {
        val s = shape(audio = 3, subs = 20, subsOn = 7)
        for (row in 0 until 3) assertEquals(CalmPos(CALM_LIST_SUBTITLES, 7), calmMove(CalmPos(CALM_LIST_AUDIO, row), CalmKey.RIGHT, s), "from audio row $row")
    }

    @Test
    fun `Left from any subtitle row lands on the audio that is on, never on the row at the same height`() {
        val s = shape(audio = 3, audioOn = 1, subs = 20, subsOn = 7)
        for (row in listOf(0, 1, 2, 7, 19)) assertEquals(CalmPos(CALM_LIST_AUDIO, 1), calmMove(CalmPos(CALM_LIST_SUBTITLES, row), CalmKey.LEFT, s), "from subtitle row $row")
    }

    @Test
    fun `a list shorter than the row it is left from still lands on a row that exists`() {
        val s = shape(audio = 2, audioOn = 1, subs = 20, subsOn = 15)
        val landed = calmMove(CalmPos(CALM_LIST_SUBTITLES, 15), CalmKey.LEFT, s)
        assertEquals(1, landed.row)
    }

    @Test
    fun `a chosen row the player has not named is the first row, not an out-of-range one`() {
        val s = shape(audioOn = -1, subs = 4, subsOn = 99)
        assertEquals(0, calmMove(CalmPos(CALM_LIST_SUBTITLES, 3), CalmKey.LEFT, s).row)
        assertEquals(3, calmPanelOpen(s).row)
    }

    @Test
    fun `Left at the first list and Right at the last do nothing`() {
        val two = shape()
        assertEquals(CalmPos(CALM_LIST_AUDIO, 2), calmMove(CalmPos(CALM_LIST_AUDIO, 2), CalmKey.LEFT, two))
        assertEquals(CalmPos(CALM_LIST_SUBTITLES, 5), calmMove(CalmPos(CALM_LIST_SUBTITLES, 5), CalmKey.RIGHT, two))
        val three = shape(versions = 2, versionOn = 1)
        assertEquals(CalmPos(CALM_LIST_PICTURE, 0), calmMove(CalmPos(CALM_LIST_PICTURE, 0), CalmKey.RIGHT, three))
        assertEquals(CalmPos(CALM_LIST_PICTURE, 1), calmMove(CalmPos(CALM_LIST_SUBTITLES, 3), CalmKey.RIGHT, three))
    }

    @Test
    fun `Right from Subtitles lands on the picture that is playing, when there is a Picture list`() {
        val s = shape(versions = 3, versionOn = 2)
        assertEquals(CalmPos(CALM_LIST_PICTURE, 2), calmMove(CalmPos(CALM_LIST_SUBTITLES, 4), CalmKey.RIGHT, s))
        assertEquals(CalmPos(CALM_LIST_SUBTITLES, 0), calmMove(CalmPos(CALM_LIST_PICTURE, 2), CalmKey.LEFT, s))
    }

    // ── Up and Down stay inside a list, stop at its ends, nothing wraps ─────────────

    @Test
    fun `Up and Down stop at the ends of lists of two, eight and twenty rows`() {
        for (n in listOf(2, 8, 20)) {
            val s = shape(audio = n, subs = n)
            for (list in listOf(CALM_LIST_AUDIO, CALM_LIST_SUBTITLES)) {
                assertEquals(CalmPos(list, 0), calmMove(CalmPos(list, 0), CalmKey.UP, s), "up at the top of $n")
                assertEquals(CalmPos(list, n - 1), calmMove(CalmPos(list, n - 1), CalmKey.DOWN, s), "down at the foot of $n")
                assertEquals(CalmPos(list, 1), calmMove(CalmPos(list, 0), CalmKey.DOWN, s))
                assertEquals(CalmPos(list, n - 2), calmMove(CalmPos(list, n - 1), CalmKey.UP, s))
            }
        }
    }

    @Test
    fun `the last of twenty subtitle rows is nineteen Downs from the first and the twentieth does nothing`() {
        val s = shape(subs = 20)
        var pos = CalmPos(CALM_LIST_SUBTITLES, 0)
        repeat(19) { pos = calmMove(pos, CalmKey.DOWN, s) }
        assertEquals(CalmPos(CALM_LIST_SUBTITLES, 19), pos)
        assertEquals(pos, calmMove(pos, CalmKey.DOWN, s))
    }

    // ── The Picture list ────────────────────────────────────────────────────────────

    @Test
    fun `Picture is a list only for a title with more than one version`() {
        assertFalse(shape(versions = 0).hasPicture)
        assertFalse(shape(versions = 1).hasPicture)
        assertTrue(shape(versions = 2).hasPicture)
        assertEquals(2, shape(versions = 1).lists.size)
        assertEquals(3, shape(versions = 2).lists.size)
    }

    // ── A list past seven rows scrolls, with a thumb ────────────────────────────────

    @Test
    fun `a list of seven rows or fewer has no thumb`() {
        assertNull(calmThumb(7, 0))
        assertNull(calmThumb(2, 0))
    }

    @Test
    fun `a longer list has a thumb that says where the window is`() {
        val top = assertNotNull(calmThumb(21, 0))
        assertEquals(0f, top.first)
        assertEquals(7f / 21, top.second)
        val foot = assertNotNull(calmThumb(21, 14))
        assertEquals(14f / 21, foot.first)
        assertEquals(1f, foot.first + foot.second)
    }

    @Test
    fun `the window moves only when the row would leave it`() {
        assertEquals(0, calmWindowStart(20, 0, 0))
        assertEquals(0, calmWindowStart(20, 6, 0))
        assertEquals(1, calmWindowStart(20, 7, 0))
        assertEquals(1, calmWindowStart(20, 3, 1))
        assertEquals(0, calmWindowStart(20, 0, 1))
        assertEquals(13, calmWindowStart(20, 19, 5))
        assertEquals(0, calmWindowStart(4, 3, 0))
    }
}
