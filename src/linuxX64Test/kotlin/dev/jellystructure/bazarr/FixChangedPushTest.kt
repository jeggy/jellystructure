package dev.jellystructure.bazarr

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-6817 (DEB-6732 FR-2) — an event reaches the pages while the overview rebuild is still going, never behind it. */
class FixChangedPushTest {
    @Test
    fun `every event is pushed while the overview rebuild is still running`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val pushed = Channel<String>(Channel.UNLIMITED)
        val rebuildGate = CompletableDeferred<Unit>()   // the rebuild is slower than the whole run
        val onChanged = fixChangedPush(scope, { pushed.send(it) }, { rebuildGate.await() })
        repeat(3) { onChanged("episode") }
        val got = withTimeout(5_000) { List(3) { pushed.receive() } }
        assertEquals(listOf("episode", "episode", "episode"), got, "all three subtitles were pushed with no rebuild finished")
        assertEquals(false, rebuildGate.isCompleted)
        rebuildGate.complete(Unit)
        scope.cancel()
    }
}
