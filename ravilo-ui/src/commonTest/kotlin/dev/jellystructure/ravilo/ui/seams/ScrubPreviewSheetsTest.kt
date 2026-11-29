package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.ScrubPreviewFrame
import dev.jellystructure.shared.tv.ScrubPreviews
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** DEB-5849 (FR-4) — nothing before the first step, one fetch for a run of steps, the neighbour near an edge, one in flight, two held, freed on hide. */
class ScrubPreviewSheetsTest {
    /** 250 tiles, 10 x 10 to a sheet: three sheets, one tile every 10 s, so tile n starts at n * 10 000 ms. */
    private val previews = ScrubPreviews("/api/tv/previews/i/s/320/{sheet}.jpg", 320, 180, 10, 10, 250, 10_000)

    private class Loader {
        val asked = mutableListOf<Int>()
        var inFlight = 0
        var maxInFlight = 0
        val gates = HashMap<Int, CompletableDeferred<String?>>()
        suspend fun load(sheet: Int): String? {
            asked += sheet
            inFlight++; maxInFlight = maxOf(maxInFlight, inFlight)
            try { return gates.getOrPut(sheet) { CompletableDeferred() }.await() } finally { inFlight-- }
        }
        fun answer(sheet: Int, value: String?) { gates.getOrPut(sheet) { CompletableDeferred() }.complete(value) }
    }

    private fun holder(loader: Loader, p: ScrubPreviews = previews): ScrubPreviewSheets<String> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        return ScrubPreviewSheets(p, scope) { loader.load(it) }
    }

    private fun tile(n: Int) = n * 10_000L

    @Test fun nothingIsFetchedBeforeTheFirstStep() {
        val l = Loader()
        val h = holder(l)
        assertEquals(ScrubPreviewFrame.Loading, h.frameAt(tile(3)))   // reading a frame asks for nothing
        assertEquals(emptyList(), l.asked)
        h.aim(tile(3))
        assertEquals(listOf(0), l.asked)
    }

    @Test fun fiveMoreStepsInsideOneSheetMakeNoFurtherRequest() {
        val l = Loader(); val h = holder(l)
        h.aim(tile(10)); l.answer(0, "sheet0")
        for (n in 11..15) h.aim(tile(n))
        assertEquals(listOf(0), l.asked)
        val f = assertIs<ScrubPreviewFrame.Ready<String>>(h.frameAt(tile(15)))
        assertEquals("sheet0", f.sheet)
        assertEquals(5 * 320, f.tile.x); assertEquals(1 * 180, f.tile.y)
    }

    @Test fun theSpinnerShowsWhileTheSheetIsOnItsWayAndThePictureOnceItLands() {
        val l = Loader(); val h = holder(l)
        h.aim(tile(10))
        assertEquals(ScrubPreviewFrame.Loading, h.frameAt(tile(10)))
        l.answer(0, "sheet0")
        assertIs<ScrubPreviewFrame.Ready<String>>(h.frameAt(tile(10)))
    }

    @Test fun theNeighbourIsFetchedWithinThreeTilesOfAnEdgeAndNotBefore() {
        val l = Loader(); val h = holder(l)
        h.aim(tile(50)); l.answer(0, "s0"); h.aim(tile(96))
        assertEquals(listOf(0), l.asked, "tile 96 is 4 from the edge")
        h.aim(tile(97)); l.answer(1, "s1")
        assertEquals(listOf(0, 1), l.asked)
        h.aim(tile(98)); h.aim(tile(99))
        assertEquals(listOf(0, 1), l.asked, "the neighbour is held now")
    }

    @Test fun theSheetBeforeIsFetchedNearTheStartOfASheet() {
        val l = Loader(); val h = holder(l)
        h.aim(tile(101)); l.answer(1, "s1")
        assertEquals(listOf(1, 0), l.asked)
    }

    @Test fun onlyOneSheetIsInFlightAndANewerTargetReplacesAWaitingOne() {
        val l = Loader(); val h = holder(l)
        h.aim(tile(5))        // sheet 0 in flight
        h.aim(tile(105))      // sheet 1 waits
        h.aim(tile(205))      // sheet 2 replaces it
        assertEquals(listOf(0), l.asked)
        l.answer(0, "s0")
        assertEquals(listOf(0, 2), l.asked)
        assertEquals(1, l.maxInFlight)
    }

    @Test fun atMostTwoDecodedSheetsAreHeld() {
        val l = Loader(); val h = holder(l)
        h.aim(tile(50)); l.answer(0, "s0")
        h.aim(tile(150)); l.answer(1, "s1")
        h.aim(tile(240)); l.answer(2, "s2")   // sheet 0 goes
        assertEquals(ScrubPreviewFrame.Loading, h.frameAt(tile(50)))
        assertIs<ScrubPreviewFrame.Ready<String>>(h.frameAt(tile(150)))
        assertIs<ScrubPreviewFrame.Ready<String>>(h.frameAt(tile(240)))
    }

    @Test fun hidingTheChromeFreesEverySheetAndAFailedSheetIsNotRetriedUntilThen() {
        val l = Loader(); val h = holder(l)
        h.aim(tile(50)); l.answer(0, null)
        assertEquals(ScrubPreviewFrame.None, h.frameAt(tile(50)))
        h.aim(tile(51)); h.aim(tile(52))
        assertEquals(listOf(0), l.asked, "a failed fetch is not retried in that scrub")
        h.release()
        assertEquals(ScrubPreviewFrame.Loading, h.frameAt(tile(50)))
        l.gates.clear(); h.aim(tile(50)); l.answer(0, "again")
        assertEquals(listOf(0, 0), l.asked)
        h.release()
        assertEquals(ScrubPreviewFrame.Loading, h.frameAt(tile(50)), "freed")
    }

    @Test fun aFetchStillRunningWhenTheChromeHidesNeverLandsAfterwards() {
        val l = Loader(); val h = holder(l)
        h.aim(tile(50)); h.release()
        l.answer(0, "late")
        assertEquals(ScrubPreviewFrame.Loading, h.frameAt(tile(50)))
        assertTrue(l.inFlight == 0)
    }

    @Test fun aDescriptorWithNothingToCutGivesNoTile() {
        val h = holder(Loader(), previews.copy(count = 0))
        h.aim(0)
        assertEquals(ScrubPreviewFrame.None, h.frameAt(0))
    }
}
