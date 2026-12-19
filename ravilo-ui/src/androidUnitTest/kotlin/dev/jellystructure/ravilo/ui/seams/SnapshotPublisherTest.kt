package dev.jellystructure.ravilo.ui.seams

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-9269 — concurrent publishes never leave an earlier, shorter snapshot as the last write. */
class SnapshotPublisherTest {
    @Test
    fun `six racing publishes end on the fullest list`() {
        repeat(500) {
            val source = java.util.Collections.synchronizedList(mutableListOf<Int>())
            var written: List<Int> = emptyList()
            val publisher = SnapshotPublisher(
                read = { synchronized(source) { source.toList() }.also { Thread.yield() } },
                write = { written = it },
            )
            val pool = Executors.newFixedThreadPool(6)
            val start = CountDownLatch(1)
            val done = CountDownLatch(6)
            repeat(6) { i ->
                pool.execute { start.await(); source.add(i); publisher.publish(); done.countDown() }
            }
            start.countDown()
            done.await(5, TimeUnit.SECONDS)
            pool.shutdownNow()
            assertEquals(6, written.size)
        }
    }
}
