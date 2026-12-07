package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpcomingDetailMetaTest {
    private fun line(runtime: Int?) =
        upcomingDetailMetaLine("2026", "Film", "Romance", null, upcomingRuntimeMinutes(runtime)?.let { "$it min" })

    @Test
    fun `runtime 0 gives no min part`() = assertEquals("2026  ·  Film  ·  Romance", line(0))

    @Test
    fun `runtime null gives no min part`() = assertEquals("2026  ·  Film  ·  Romance", line(null))

    @Test
    fun `runtime 104 gives 104 min`() = assertEquals("2026  ·  Film  ·  Romance  ·  104 min", line(104))

    @Test
    fun `a negative runtime is unknown`() = assertNull(upcomingRuntimeMinutes(-1))
}
