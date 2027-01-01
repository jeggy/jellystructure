package dev.jellystructure.tv

import dev.jellystructure.db.createDatabase
import dev.jellystructure.shared.tv.PlaybackQoeReport
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** R292 (FR-R292-11) — R220's counter finally reaches a row, with its rung and time, and is READ: a ladder firing
 *  or a restore after a recreation badges the session; a plain return from the background does not. */
class PlaybackQoeStoreRecoveryTest {
    private lateinit var dbPath: String
    private lateinit var store: PlaybackQoeStore

    @BeforeTest
    fun setUp() {
        dbPath = "/tmp/jellystructure-test-qoe-recovery-${getpid()}.db"
        store = PlaybackQoeStore(createDatabase(dbPath))
    }

    @AfterTest
    fun tearDown() {
        for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$suffix") }
    }

    @Test
    fun `the ladder's count rung and time land in the row and badge it`() {
        store.record("dev1", "ps1", PlaybackQoeReport(itemId = "i1", videoOutputRecoveries = 1, videoOutputRecoveryRung = 2, videoOutputRecoveryMs = 5_500))
        val row = store.recentForDevice("dev1").single()
        assertEquals(1, row.videoOutputRecoveries); assertEquals(2, row.videoOutputRecoveryRung); assertEquals(5_500L, row.videoOutputRecoveryMs)
        assertTrue(row.hasIssue, "a recovery is worth a second look")
    }

    @Test
    fun `a return from the background is carried but not badged and a restore after a recreation is`() {
        store.record("dev1", "ps1", PlaybackQoeReport(itemId = "i1", backgroundReturns = 2))
        val a = store.recentForDevice("dev1").single()
        assertEquals(2, a.backgroundReturns); assertFalse(a.hasIssue, "HOME and back is what viewers do")
        store.record("dev1", "ps2", PlaybackQoeReport(itemId = "i2", restoredAfterRecreate = 1))
        assertTrue(store.recentForDevice("dev1").first { it.playSessionId == "ps2" }.hasIssue)
    }

    // ── DEB-2205 (FR-1) — a frozen picture is a stop: counted, carried, badged ───────────────────────────────────────────────
    @Test
    fun `a frozen picture lands in the row with its cause and badges the session`() {
        val frozen = dev.jellystructure.shared.tv.QoeStall(afterFirstFrameMs = 60_000, positionMs = 61_000, bufferedMs = 9_000, durationMs = 5_500,
            phase = "mid", variantBps = 20_000_000, cause = "frozen_with_buffer", bufferAheadMs = 9_000, rungHeight = 2160, rungBps = 20_000_000)
        store.record("dev1", "ps1", PlaybackQoeReport(itemId = "i1", perItem = true, frozenCount = 1, frozenMs = 5_500, stalls = listOf(frozen)))
        val row = store.recentForDevice("dev1").single()
        assertEquals(1, row.frozenCount); assertEquals(5_500L, row.frozenMs)
        assertEquals("frozen_with_buffer", row.stalls.single().cause)
        assertEquals(0, row.rebufferCount, "the buffer-empty kind stays its own count")
        assertTrue(row.hasIssue, "one stop of either kind badges the play")
    }

    @Test
    fun `a report from an app before the field carries no frozen stop`() {
        store.record("dev1", "ps1", PlaybackQoeReport(itemId = "i1", perItem = true))
        val row = store.recentForDevice("dev1").single()
        assertEquals(0, row.frozenCount); assertEquals(0L, row.frozenMs)
        assertFalse(row.hasIssue)
    }

    // DEB-8858 (FR-7) — the seek-preview counts land in the row and read back; a cause the report may not name is stored as none.
    @Test
    fun `the scrub tile counts and the last failure land in the row`() {
        store.record("dev1", "ps1", PlaybackQoeReport(itemId = "i1", scrubTilesShown = 5, scrubTilesMissing = 2, scrubTileFailure = "fetch"))
        val row = store.recentForDevice("dev1").single()
        assertEquals(5, row.scrubTilesShown); assertEquals(2, row.scrubTilesMissing); assertEquals("fetch", row.scrubTileFailure)
        store.record("dev1", "ps2", PlaybackQoeReport(itemId = "i2", scrubTileFailure = "whatever"))
        store.record("dev1", "ps3", PlaybackQoeReport(itemId = "i3"))
        val rows = store.recentForDevice("dev1").associateBy { it.playSessionId }
        assertEquals(null, rows["ps2"]?.scrubTileFailure); assertEquals(0, rows["ps3"]?.scrubTilesShown)
    }

    // DEB-11791 (DEB-11787 FR-7, acceptance 10) — a report after three landed seeks keeps the count, the sum and the longest, and a later report
    // of the same play rewrites them; a report from an app before the fields stores 0.
    @Test
    fun `the seek measure lands in the row and reads back`() {
        store.record("dev1", "ps1", PlaybackQoeReport(itemId = "i1", perItem = true, seeks = 3, seekToPictureMsSum = 1_450, seekToPictureMsMax = 900))
        val row = store.recentForDevice("dev1").single()
        assertEquals(3, row.seeks); assertEquals(1_450L, row.seekToPictureMsSum); assertEquals(900L, row.seekToPictureMsMax)
        store.record("dev1", "ps1", PlaybackQoeReport(itemId = "i1", perItem = true, seeks = 4, seekToPictureMsSum = 1_700, seekToPictureMsMax = 900))
        assertEquals(4, store.recentForDevice("dev1").single().seeks)
        store.record("dev1", "ps2", PlaybackQoeReport(itemId = "i2"))
        val old = store.recentForDevice("dev1").first { it.playSessionId == "ps2" }
        assertEquals(0, old.seeks); assertEquals(0L, old.seekToPictureMsSum); assertEquals(0L, old.seekToPictureMsMax)
    }
}
