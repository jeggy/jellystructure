package dev.jellystructure.jobs

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-11658 — an observer added while `broadcast` is delivering must not make the delivery throw, and no event may be dropped. */
class WsBroadcasterObserversTest {
    private fun event(n: Int): JobEvent = JobEvent.Started("job-$n", n)

    @Test
    fun observerAddedDuringBroadcastDoesNotThrowAndSeesLaterEvents() = runBlocking {
        val broadcaster = WsBroadcaster()
        val first = mutableListOf<JobEvent>()
        val late = mutableListOf<JobEvent>()
        var added = false
        broadcaster.observe {
            first += it
            if (!added) {
                added = true
                broadcaster.observe { e -> late += e }
            }
        }
        val second = mutableListOf<JobEvent>()
        broadcaster.observe { second += it }

        broadcaster.broadcast(event(1))
        broadcaster.broadcast(event(2))

        assertEquals(listOf(event(1), event(2)), first)
        assertEquals(listOf(event(1), event(2)), second)
        assertEquals(listOf(event(2)), late)
    }

    @Test
    fun observersAddedInOrderAreAllDelivered() = runBlocking {
        val broadcaster = WsBroadcaster()
        val seen = mutableListOf<Int>()
        repeat(50) { i -> broadcaster.observe { seen += i } }
        broadcaster.broadcast(event(1))
        assertEquals((0 until 50).toList(), seen)
    }
}
