package dev.jellystructure.shared.tv

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** DEB-5849 (FR-4, FR-7) — a sheet the holder lets go is handed to [ScrubSheetHolder]'s dispose, which is how Samsung revokes a blob URL. */
class ScrubSheetHolderTest {
    private val previews = ScrubPreviews("/u/{sheet}.jpg", 320, 180, 10, 10, 250, 10_000)

    private class Rig {
        val gates = HashMap<Int, CompletableDeferred<String?>>()
        val disposed = mutableListOf<String>()
        var changes = 0
        fun holder() = ScrubSheetHolder<String>(previews = ScrubPreviews("/u/{sheet}.jpg", 320, 180, 10, 10, 250, 10_000), scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            dispose = { disposed += it }) { n -> withContext(NonCancellable) { gates.getOrPut(n) { CompletableDeferred() }.await() } }.also { it.onChange = { changes++ } }
        fun answer(n: Int, v: String?) { gates.getOrPut(n) { CompletableDeferred() }.complete(v) }
    }

    @Test fun anEvictedSheetAndEveryHeldOneOnReleaseAreDisposed() {
        val r = Rig(); val h = r.holder()
        h.aim(50_000); r.answer(0, "s0")
        h.aim(1_500_000); r.answer(1, "s1")
        h.aim(2_400_000); r.answer(2, "s2")
        assertEquals(listOf("s0"), r.disposed, "the oldest of three goes")
        h.release()
        assertEquals(listOf("s0", "s1", "s2"), r.disposed)
    }

    @Test fun aSheetThatLandsAfterTheChromeHidFromALoaderThatCannotBeCancelledIsDisposedAtOnce() {
        val r = Rig(); val h = r.holder()
        h.aim(50_000); h.release(); r.answer(0, "late")
        assertEquals(listOf("late"), r.disposed)
    }

    @Test fun theOwnerIsToldWhenASheetLandsFailsOrIsFreed() {
        val r = Rig(); val h = r.holder()
        h.aim(50_000); r.answer(0, null)
        assertEquals(1, r.changes)
        h.release()
        assertEquals(2, r.changes)
    }

    // DEB-8858 (FR-7) — what a play's scrubs showed: a scrub with a picture drawn is shown, one that ended with none is missing, and the cause is the last seen.
    @Test fun aScrubThatDrewAPictureIsShownAndOneThatEndedWithNoneIsMissingWithItsCause() {
        val r = Rig(); val h = r.holder()
        h.aim(50_000); r.answer(0, "s0")
        assertTrue(h.frameAt(50_000) is ScrubPreviewFrame.Ready)
        h.stats.endScrub()
        assertEquals(1, h.stats.shown); assertEquals(0, h.stats.missing)
        h.aim(1_500_000); assertTrue(h.frameAt(1_500_000) is ScrubPreviewFrame.Loading)
        r.answer(1, null)
        assertEquals(ScrubPreviewFrame.None, h.frameAt(1_500_000))
        h.stats.endScrub()
        assertEquals(1, h.stats.shown); assertEquals(1, h.stats.missing); assertEquals("fetch", h.stats.failure)
        h.stats.endScrub()
        assertEquals(1, h.stats.missing, "a second end with no scrub between counts nothing")
    }

    @Test fun aSheetThatArrivedButWillNotDecodeIsDecodeAndNoDescriptorIsItsOwnCause() {
        val h = ScrubSheetHolder<String>(ScrubPreviews("/u/{sheet}.jpg", 320, 180, 10, 10, 250, 10_000), CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)) { throw ScrubSheetDecodeError() }
        h.aim(50_000); h.release()
        assertEquals("decode", h.stats.failure); assertEquals(1, h.stats.missing, "release ends the scrub the chrome hid on")
        val none = ScrubTileStats()
        none.noDescriptor(); none.endScrub()
        assertEquals(1, none.missing); assertEquals("no_descriptor", none.failure)
    }

    // DEB-11787 (FR-5) — a glide fetches the sheet the target will be in 1 s ahead, skips the ones it passes, keeps two, and lands on its own sheet.

    /** A loader that counts what is asked, what is in flight and what is decoded and not yet let go. */
    private class Counting {
        val asked = mutableListOf<Int>()
        var inFlight = 0; var maxInFlight = 0
        var live = 0; var maxLive = 0
        private val gates = HashMap<Int, CompletableDeferred<String?>>()
        suspend fun load(n: Int): String? {
            asked += n
            inFlight++; maxInFlight = maxOf(maxInFlight, inFlight)
            try { return gates.getOrPut(n) { CompletableDeferred() }.await().also { live++; maxLive = maxOf(maxLive, live) } } finally { inFlight-- }
        }
        fun answerAll() { gates.values.toList().forEach { it.complete("s") } }   // a snapshot: completing one resumes the loader at once (Unconfined), which asks for the next sheet and adds to gates
        fun disposed() { live-- }
    }

    /** 720 tiles of 10 s in 100 to a sheet: a 2 h title in eight sheets of 1000 s. */
    private val film = ScrubPreviews("/u/{sheet}.jpg", 320, 180, 10, 10, 720, 10_000)

    /** 250 tiles: three sheets. */
    private val three = ScrubPreviews("/u/{sheet}.jpg", 320, 180, 10, 10, 250, 10_000)

    private fun counting(c: Counting, p: ScrubPreviews = film) =
        ScrubSheetHolder<String>(p, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), dispose = { c.disposed() }) { c.load(it) }

    @Test fun a120xGlideAcrossThreeSheetsFetchesEachOnceInOrder() {
        val c = Counting(); val h = counting(c, three)
        var pos = 0L
        while (pos < 2_500_000L) {   // 2500 s at 120×: a tick is 100 ms, so 12 s of film
            h.aim(pos, speedX = 120); c.answerAll()
            pos += 12_000L
        }
        assertEquals(listOf(0, 1, 2), c.asked)
        assertEquals(1, c.maxInFlight)
        assertTrue(c.maxLive <= 2 + 1, "two held, and the third as it lands before the oldest goes")
    }

    @Test fun aSlowGlideFetchesTheNeighbourWithinThreeTilesAsTheHoldDoes() {
        val c = Counting(); val h = counting(c)
        h.aim(900_000L, speedX = 30); c.answerAll()   // 30 s ahead of tile 90 is still tile 93: sheet 0 only
        assertEquals(listOf(0), c.asked)
        h.aim(970_000L, speedX = 30); c.answerAll()   // tile 97 is within three of the edge
        assertEquals(listOf(0, 1), c.asked)
    }

    @Test fun a1440xGlideOnATwoHourTitleNeverHasTwoInFlightNeverHoldsMoreThanTwoAndSkipsSheets() {
        val c = Counting(); val h = counting(c)
        var pos = 0L
        var tick = 0
        var blank = 0
        while (pos < 7_200_000L) {   // 5 s at 1440×, a tick of 400 ms: 576 s of film, and a fetch takes five ticks to land
            h.aim(pos, speedX = 1440)
            if (tick % 5 == 4) c.answerAll()
            if (tick >= 5 && h.frameAt(pos, gliding = true) is ScrubPreviewFrame.Loading) blank++
            pos += 576_000L; tick++
        }
        assertEquals(1, c.maxInFlight, "one sheet in flight at a time")
        assertTrue(c.asked.zipWithNext().all { (a, b) -> b > a }, "in the direction of travel, never back: ${c.asked}")
        assertTrue(c.asked.size < 8, "sheets it passes are skipped: ${c.asked}")
        assertTrue(c.maxLive <= 3, "no more than two held, and a third only as it lands before the oldest is let go: ${c.maxLive}")
        assertEquals(0, blank, "once a sheet is held, the tile draws a picture")
    }

    @Test fun aBackwardGlideFetchesTheSheetsBehindInOrder() {
        val c = Counting(); val h = counting(c, three)
        var pos = 2_490_000L
        while (pos > 0L) { h.aim(pos, speedX = -120); c.answerAll(); pos -= 12_000L }
        assertEquals(listOf(2, 1, 0), c.asked)
    }

    @Test fun aTargetWhoseSheetIsNotDecodedKeepsTheNearestPictureUnderTheSpinnerOnlyDuringAGlide() {
        val c = Counting(); val h = counting(c)
        h.aim(50_000L); c.answerAll()
        assertIs<ScrubPreviewFrame.Ready<String>>(h.frameAt(50_000L))
        val far = h.frameAt(3_500_000L, gliding = true)
        val stale = assertIs<ScrubPreviewFrame.Stale<String>>(far)
        assertEquals(99, stale.tile.let { it.x / 320 + it.y / 180 * 10 }, "the nearest tile of sheet 0 to the target: its last")
        assertEquals(ScrubPreviewFrame.Loading, h.frameAt(3_500_000L, gliding = false), "outside a glide the spinner alone stands")
        assertEquals(ScrubPreviewFrame.Loading, ScrubSheetHolder<String>(film, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)) { null }.frameAt(500L, gliding = true), "nothing held, nothing to keep")
    }

    @Test fun theLandingsSheetIsFetchedAtReleaseAheadOfAFetchItDoesNotNeed() {
        val c = Counting(); val h = counting(c)
        h.aim(500_000L, speedX = 100)          // sheet 0 in flight, unanswered
        h.aim(900_000L, speedX = 1300)         // ahead is sheet 2: it waits
        assertEquals(listOf(0), c.asked)
        h.aim(1_240_000L, speedX = 0, landing = true)   // the key is up: the landing is in sheet 1
        assertEquals(listOf(0, 1), c.asked, "the fetch for sheet 0 is let go and the landing's sheet starts")
        assertEquals(1, c.maxInFlight)
    }
}
