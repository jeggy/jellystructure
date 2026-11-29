package dev.jellystructure.shared.tv

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
