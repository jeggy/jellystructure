package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.downloads.DownloadPhase
import dev.jellystructure.ravilo.ui.downloads.controlState
import dev.jellystructure.ravilo.ui.downloads.ControlState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-9839 (DEB-10127, FR-18 to FR-20) — the phone page's rules, held to the dp. */
class PhoneTitleRulesTest {
    // ── FR-18 item 2: the primary takes the width the icon buttons leave ──

    @Test fun `a series at 412 dp leaves its primary 252 dp, a film at 360 dp leaves it 140`() {
        assertEquals(252f, PhoneLine.primaryWidth(412f - 40f, icons = 2))
        assertEquals(140f, PhoneLine.primaryWidth(360f - 40f, icons = 3))
    }

    @Test fun `a label that fits is one line, with a code and no room it goes on two, with no code it is cut`() {
        // 7 dp per sp-unit of 15 / 2: a stand-in for the text measurer, so the rule is held without a font.
        val measure = { text: String, sp: Float -> text.length * sp * 0.5f }
        val fits = PhonePrimaryLabel("Resume · S02E03", verb = "Resume", code = "S02E03")
        assertEquals(PrimaryFit.ONE_LINE, primaryFit(fits, 252f, measure))
        val fo = PhonePrimaryLabel("Byrja av nýggjum · S01E01", verb = "Byrja av nýggjum", code = "S01E01")
        assertEquals(PrimaryFit.TWO_LINES, primaryFit(fo, 200f, measure))
        val device = PhonePrimaryLabel("Play on a living room speaker with a long name")
        assertEquals(PrimaryFit.ELLIPSIS, primaryFit(device, 140f, measure))
    }

    @Test fun `the verb and the code that go on two lines are the label's own parts, the code whole`() {
        val label = PhonePrimaryLabel("Byrja av nýggjum · S01E01", verb = "Byrja av nýggjum", code = "S01E01")
        assertEquals("S01E01", label.code)
        assertTrue(label.text.endsWith(label.code!!))
    }

    // ── FR-19: the season line, the count gives way ──

    @Test fun `the count shows when the line has the room and gives way when it has not`() {
        // Season 2 (pill ~108), 3 of 10 watched (~96), two 48 dp buttons with a 4 dp gap (100): 108 + 12 + 96 + 12 + 100 = 328.
        assertTrue(seasonLineShowsCount(lineDp = 372f, pillDp = 108f, countDp = 96f, trailingDp = 100f))
        assertFalse(seasonLineShowsCount(lineDp = 320f, pillDp = 108f, countDp = 96f, trailingDp = 100f))
        assertTrue(seasonLineShowsCount(lineDp = 328f, pillDp = 108f, countDp = 96f, trailingDp = 100f), "exactly fitting is fitting")
    }

    // ── FR-19: the film's Download, by state ──

    @Test fun `the button speaks the state's word, or the percent while it runs`() {
        val words = { w: PhoneDownloadWord -> w.name.lowercase() }
        assertEquals("download", phoneDownloadSpoken(DownloadPhase.None, words))
        assertEquals("queued", phoneDownloadSpoken(DownloadPhase.WaitingWifi, words))
        assertEquals("42 %", phoneDownloadSpoken(DownloadPhase.Running(42), words))
        assertEquals("42 %", phoneDownloadSpoken(DownloadPhase.Paused(42), words))
        assertEquals("downloaded", phoneDownloadSpoken(DownloadPhase.Downloaded, words))
        assertEquals("retry", phoneDownloadSpoken(DownloadPhase.Failed(500), words))
        assertEquals(ControlState.PERCENT, DownloadPhase.Running(42).controlState())
    }

    @Test fun `the line under the primary line reads the percent while it runs, a wait's reason or a failure, and nothing at rest`() {
        val text = { key: String -> "<$key>" }
        assertEquals("42 %", phoneDownloadStatus(DownloadPhase.Running(42), null, text))
        assertEquals("42 % · <download.paused>", phoneDownloadStatus(DownloadPhase.Paused(42), null, text))
        assertEquals("Waiting for the server", phoneDownloadStatus(DownloadPhase.WaitingServer, "Waiting for the server", text))
        assertEquals("<download.waiting_wifi>", phoneDownloadStatus(DownloadPhase.WaitingWifi, null, text))
        assertEquals("<download.failed>", phoneDownloadStatus(DownloadPhase.Failed(500), null, text))
        assertNull(phoneDownloadStatus(DownloadPhase.None, null, text))
        assertNull(phoneDownloadStatus(DownloadPhase.Downloaded, null, text))
        assertNull(phoneDownloadStatus(DownloadPhase.Queued, null, text), "the clock on the button says queued; no line repeats it")
    }

    // ── FR-18 item 3: More's sheet, in order, and no More when it is empty ──

    @Test fun `More holds Trailer first, then a film's Mark Watched, then the Continue Watching item`() {
        assertEquals(listOf(PhoneMoreKind.TRAILER, PhoneMoreKind.MARK, PhoneMoreKind.CONTINUE), phoneMoreKinds(hasTrailer = true, film = true, hasContinueItem = true))
        assertEquals(listOf(PhoneMoreKind.MARK), phoneMoreKinds(hasTrailer = false, film = true, hasContinueItem = false))
        assertEquals(listOf(PhoneMoreKind.TRAILER, PhoneMoreKind.CONTINUE), phoneMoreKinds(hasTrailer = true, film = false, hasContinueItem = true))
    }

    @Test fun `a series with no trailer and no Continue Watching item has no More`() {
        assertTrue(phoneMoreKinds(hasTrailer = false, film = false, hasContinueItem = false).isEmpty())
    }

    // ── FR-18 item 4: the tab row sticks, and the open tab keeps the page from jumping ──

    @Test fun `the tab row rests where it is until the page scrolls past the bar, then follows it`() {
        assertEquals(0f, stickyOffsetPx(scrollPx = 0f, rowTopPx = 900f, barPx = 160f))
        assertEquals(0f, stickyOffsetPx(scrollPx = 740f, rowTopPx = 900f, barPx = 160f))
        assertEquals(60f, stickyOffsetPx(scrollPx = 800f, rowTopPx = 900f, barPx = 160f))
        // Where it rests on screen is its top less the scroll plus the offset: the bar's foot, always.
        assertEquals(160f, 900f - 800f + stickyOffsetPx(800f, 900f, 160f))
    }

    @Test fun `an open tab is at least a screen tall under the stuck row`() {
        assertEquals(914f - 60f - 48f, phoneTabBodyMinDp(viewportDp = 914f, barDp = 60f))
        assertEquals(0f, phoneTabBodyMinDp(viewportDp = 80f, barDp = 60f))
    }
}
