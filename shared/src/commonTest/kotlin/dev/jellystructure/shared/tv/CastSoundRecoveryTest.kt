package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-11488 FR-25, FR-26 — a sound for a TV rides out a server restart and never reports an error as an end. */
class CastSoundRecoveryTest {
    @Test
    fun `a sound LOAD buffers two minutes ahead and ten behind`() {
        assertEquals(120, CastSoundRecovery.BUFFERING_GOAL_SEC)
        assertEquals(10, CastSoundRecovery.BUFFER_BEHIND_SEC)
    }

    @Test
    fun `the retry policy reaches a minute and goes far past the film policy`() {
        val p = CastSoundRecovery.shakaRetryParameters
        assertTrue(CastSoundRecovery.retryBudgetMs() >= 60_000L, "budget ${CastSoundRecovery.retryBudgetMs()} ms")
        assertEquals(20_000, p.timeoutMs)
        // the film's own policy ends after 7.5 s of retries; the sound's outlasts a restart that takes ten seconds
        assertTrue(CastSoundRecovery.retryBudgetMs() > CastSoundRecovery.retryBudgetMs(CastRecovery.shakaRetryParameters) * 6)
    }

    @Test
    fun `a failed MEDIA_FINISHED is a stall and only the stream's end or a stop is the end and a replaced one is nothing`() {
        assertEquals(SyncState.BUFFERING, CastSoundRecovery.stateOfFinished("ERROR"))
        assertEquals(SyncState.FINISHED, CastSoundRecovery.stateOfFinished("END_OF_STREAM"))
        assertEquals(SyncState.FINISHED, CastSoundRecovery.stateOfFinished("STOPPED"))
        assertEquals(SyncState.FINISHED, CastSoundRecovery.stateOfFinished(null))
        assertNull(CastSoundRecovery.stateOfFinished("INTERRUPTED"))
    }

    @Test
    fun `it asks again after 1 s then 2 s then every 5 s`() {
        assertEquals(listOf(1_000L, 2_000L, 5_000L, 5_000L, 5_000L), (1..5).map { CastSoundRecovery.askAgainDelayMs(it) })
    }
}
