package dev.jellystructure.tv

import dev.jellystructure.db.createDatabase
import dev.jellystructure.shared.tv.PlaybackQoeReport
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.newFixedThreadPoolContext
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-9201 (FR-2, FR-6, Acceptance 1) — a play that ends on a player error says so, as a code only, and keeps it. */
class PlaybackQoeEndedByTest {
    private val path = "/tmp/jellystructure-test-deb9201-qoe-${getpid()}.db"
    private val warnings = mutableListOf<String>()
    private val store = PlaybackQoeStore(createDatabase(path)) { warnings += it }

    @AfterTest fun cleanup() { platform.posix.unlink(path) }

    private fun row() = store.recentForDevice("tv").single()

    @Test
    fun `a report with the four fields stores them and badges the play`() {
        store.record("tv", "p1", PlaybackQoeReport(itemId = "film", endedBy = "error", playError = "PLAYER_ERROR_CONNECTION_FAILED",
            playErrorRecoveryTried = true, playErrorPositionMs = 2_900))
        val r = row()
        assertEquals("error", r.endedBy)
        assertEquals("PLAYER_ERROR_CONNECTION_FAILED", r.playError)
        assertEquals(true, r.playErrorRecoveryTried)
        assertEquals(2_900L, r.playErrorPositionMs)
        assertTrue(r.hasIssue)
    }

    @Test
    fun `a play_error that is not a plain token is stored as unknown`() {
        for (bad in listOf("http://x/y.mkv", "a b", "%2F", "x".repeat(65), "")) {
            store.record("tv", "p-${bad.length}", PlaybackQoeReport(itemId = "film", endedBy = "error", playError = bad))
        }
        assertEquals(setOf("unknown"), store.recentForDevice("tv").mapNotNull { it.playError }.toSet())
        store.record("tv", "ok", PlaybackQoeReport(itemId = "film", endedBy = "error", playError = "x".repeat(64)))
        assertEquals("x".repeat(64), store.recentForDevice("tv").first { it.playSessionId == "ok" }.playError)
    }

    @Test
    fun `an ended_by outside the set is stored as other and a position below zero as zero`() {
        store.record("tv", "p1", PlaybackQoeReport(itemId = "film", endedBy = "crashed", playError = "NotSupportedError", playErrorPositionMs = -5))
        assertEquals("other", row().endedBy)
        assertEquals(0L, row().playErrorPositionMs)
        for (ok in listOf("viewer", "end", "next", "remote", "error", "hidden", "replaced", "still_watching", "other")) {
            store.record("tv", "k-$ok", PlaybackQoeReport(itemId = "film", endedBy = ok))
            assertEquals(ok, store.recentForDevice("tv").first { it.playSessionId == "k-$ok" }.endedBy)
        }
    }

    @Test
    fun `a later report without the fields leaves them on the row`() {
        store.record("tv", "p1", PlaybackQoeReport(itemId = "film", endedBy = "error", playError = "PLAYER_ERROR_INVALID_OPERATION",
            playErrorRecoveryTried = false, playErrorPositionMs = 10))
        store.record("tv", "p1", PlaybackQoeReport(itemId = "film", rebufferCount = 1, perItem = true))
        val r = row()
        assertEquals(1, r.rebufferCount, "the later report's own columns still land")
        assertEquals("error", r.endedBy)
        assertEquals("PLAYER_ERROR_INVALID_OPERATION", r.playError)
        assertEquals(false, r.playErrorRecoveryTried)
        assertEquals(10L, r.playErrorPositionMs)
    }

    @Test
    fun `a report from an older app stores nulls and still writes its other columns`() {
        store.record("tv", "p1", PlaybackQoeReport(itemId = "film", droppedFrames = 4, rebufferCount = 2, perItem = true))
        val r = row()
        assertEquals(4, r.droppedFrames)
        assertNull(r.endedBy); assertNull(r.playError); assertNull(r.playErrorRecoveryTried); assertNull(r.playErrorPositionMs)
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun `the first play_error write logs one warning with ids only and a repeat does not`() {
        val report = PlaybackQoeReport(itemId = "film-id", directPlay = true, endedBy = "error", playError = "PLAYER_ERROR_NOT_SUPPORTED_FILE", playErrorRecoveryTried = false, playErrorPositionMs = 1_500)
        store.record("tv", "p1", report, encoder = "direct")
        store.record("tv", "p1", report, encoder = "direct")
        store.record("tv", "p1", PlaybackQoeReport(itemId = "film-id", rebufferCount = 1))
        assertEquals(1, warnings.size, warnings.toString())
        val line = warnings.single()
        assertTrue("device=tv item=film-id ended on a player error code=PLAYER_ERROR_NOT_SUPPORTED_FILE recovery_tried=false position_ms=1500 direct_play=true encoder=direct" in line, line)
        assertFalse("http" in line)
    }

    /**
     * DEB-10001 (DEB-9201, FR-6) — reports for one play that are in flight together. A TV that ends a play on a frozen picture
     * posts the stall's report and the final one in the same tick, and each request has its own thread: the report without the
     * fields must not write back the nulls it read before the final one landed.
     */
    @OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
    @Test
    fun `a report without the fields that races the final one leaves them on the row`() {
        val plays = 150
        val pool = newFixedThreadPoolContext(4, "deb10001-qoe")
        try {
            runBlocking {
                for (p in 0 until plays) {
                    (0 until 4).map { t ->
                        launch(pool) {
                            repeat(6) { n ->
                                if (t == 0 && n == 2) store.record("tv", "p$p", PlaybackQoeReport(itemId = "film", perItem = true, endedBy = "viewer"))
                                else store.record("tv", "p$p", PlaybackQoeReport(itemId = "film", rebufferCount = n, perItem = true))
                            }
                        }
                    }.joinAll()
                }
            }
        } finally {
            pool.close()
        }
        val rows = store.recentForDevice("tv", limit = plays + 10)
        assertEquals(plays, rows.size)
        assertEquals(emptyList(), rows.filter { it.endedBy != "viewer" }.map { it.playSessionId }, "plays whose ended_by a racing report erased")
    }
}
