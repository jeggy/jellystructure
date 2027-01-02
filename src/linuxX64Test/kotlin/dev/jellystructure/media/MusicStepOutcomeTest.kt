package dev.jellystructure.media

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class MusicStepOutcomeTest {
    @Test fun a_success_returns_its_own_sentence() = runBlocking {
        assertEquals("3 albums", musicStepOutcome("scan_music", Result.success("3 albums")))
    }

    @Test fun a_cancellation_reads_cancelled() = runBlocking {
        assertEquals("cancelled", musicStepOutcome("fetch_music_artwork", Result.failure(CancellationException("run cancelled"))))
    }

    @Test fun any_other_failure_reads_failed() = runBlocking {
        assertEquals("failed — see the log", musicStepOutcome("write_tags", Result.failure(IllegalStateException("boom"))))
    }
}
