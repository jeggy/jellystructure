package dev.jellystructure.shared.tv

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlin.test.Test
import kotlin.test.assertEquals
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
}
