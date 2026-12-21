package dev.jellystructure.ravilo.ui.desktop

import dev.jellystructure.ravilo.castv2.CastDevice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-9802 (R330 FR-R330-2a) — a device that gave no answer is asked again while discovery runs. */
@OptIn(ExperimentalCoroutinesApi::class)
class CastAvailabilityRetryTest {
    private fun device(id: String) = CastDevice.fromTxt(mapOf("id" to id, "fn" to id, "md" to "Google Nest Hub", "ca" to "201221"), "10.0.0.$id", 8009)!!

    @Test fun `every device is asked at once and again each period until the scope ends`() = runTest {
        val asked = mutableListOf<String>()
        val job = launch { keepAsking(10_000, { listOf(device("1"), device("2")) }) { asked += it.id } }
        advanceTimeBy(1)
        assertEquals(listOf("1", "2"), asked, "asked as soon as it is seen")
        advanceTimeBy(10_000)
        assertEquals(listOf("1", "2", "1", "2"), asked, "asked again after the period")
        job.cancel()
        advanceTimeBy(30_000)
        assertEquals(4, asked.size, "nothing runs once the sheet is closed")
    }

    @Test fun `the list is read afresh on every round`() = runTest {
        var list = listOf(device("1"))
        val asked = mutableListOf<String>()
        val job = launch { keepAsking(10_000, { list }) { asked += it.id } }
        advanceTimeBy(1)
        list = listOf(device("1"), device("3"))
        advanceTimeBy(10_000)
        assertEquals(listOf("1", "1", "3"), asked)
        job.cancel()
    }
}
