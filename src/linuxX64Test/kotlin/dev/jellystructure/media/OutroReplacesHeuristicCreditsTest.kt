package dev.jellystructure.media

import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** DEB-11069 (159 FR-SEG2-3a) — an untouched heuristic credits row is open to the outro fingerprint pass. */
class OutroReplacesHeuristicCreditsTest {
    private val dir = "/tmp/jellystructure-test-outro-heuristic-${getpid()}"
    private val durationSec = 1400.0
    private val heuristicStartMs = 1_398_000L
    private val windowStartMs = ((durationSec - FfmpegRunner.OUTRO_FINGERPRINT_WINDOW_SEC) * 1000).toLong()

    @AfterTest fun tearDown() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun item(n: Int) = MediaItem(
        id = "show", title = "Invented Show", year = 2020, kind = MediaKind.TV_SHOW, path = "$dir/show", tmdbId = 1,
        originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(),
        episodes = (1..n).map { Episode(filename = "e$it.mkv", path = "$dir/show/e$it.mkv", seasonNumber = 1, episodeNumber = it, tracks = emptyList(), issueCount = 0) },
    )

    /** Tails of noise; with [shared], a common 150-frame block (~18 s) at a per-episode position. */
    private class FakeFingerprints(private val shared: Boolean) : FingerprintService("/tmp/unused-fp") {
        override suspend fun getOrComputeOutro(seriesId: String, ep: Episode, durationSec: Double): TailFingerprint {
            val n = ep.episodeNumber ?: 0
            val rnd = Random(1000 + n)
            val frames = MutableList(2000) { rnd.nextInt() }
            if (shared) {
                val block = Random(7).let { r -> List(150) { r.nextInt() } }
                val at = 1200 + n * 40
                block.forEachIndexed { i, v -> frames[at + i] = v }
            }
            return TailFingerprint(frames, ((durationSec - FfmpegRunner.OUTRO_FINGERPRINT_WINDOW_SEC) * 1000).toLong())
        }
    }

    private fun run(shared: Boolean, n: Int, seed: MediaSegmentStore.() -> Unit): MediaSegmentStore {
        platform.posix.system("mkdir -p '$dir'")
        val store = MediaSegmentStore(createDatabase("$dir/test.db"))
        store.seed()
        runBlocking {
            PipelineStepOps.detectOutroFingerprintsForSeason(
                item(n), store, FakeFingerprints(shared), item(n).episodes, force = false, durationOf = { durationSec },
            )
        }
        return store
    }

    private fun MediaSegmentStore.heuristic(n: Int, locked: Boolean = false, checkedAt: Long? = null, source: String = SegmentSource.HEURISTIC) =
        upsertSegment("show", "e$n.mkv", n, SegmentKind.CREDITS, heuristicStartMs, null, source, 0.4, locked, checkedAt)

    private fun MediaSegmentStore.credits(n: Int) = assertNotNull(getSegment("show", "e$n.mkv", n, SegmentKind.CREDITS))

    @Test fun untouchedHeuristicRowBecomesFingerprint() {
        val s = run(shared = true, n = 3) { heuristic(1); heuristic(2); heuristic(3) }
        for (n in 1..3) {
            val row = s.credits(n)
            assertEquals(SegmentSource.FINGERPRINT, row.source, "e$n")
            // findIntroMatch's toMs adds its fixed 2.641479 s fingerprint offset (SegmentDetection.FRAME_OFFSET_SEC, private).
            val expected = windowStartMs + ((2.641479 + (1200 + n * 40) * SegmentDetection.FRAME_SEC) * 1000).toLong()
            assertTrue(kotlin.math.abs(row.startMs - expected) <= 600, "e$n start ${row.startMs} vs $expected")
        }
    }

    @Test fun lockedCheckedChapterRowsStay() {
        val s = run(shared = true, n = 5) {
            heuristic(1); heuristic(2, locked = true); heuristic(3, checkedAt = 1_700_000_000L)
            heuristic(4, source = SegmentSource.CHAPTER)
        }
        assertEquals(SegmentSource.FINGERPRINT, s.credits(1).source)
        assertEquals(SegmentSource.FINGERPRINT, s.credits(5).source)
        for (n in 2..4) assertEquals(heuristicStartMs, s.credits(n).startMs, "e$n start")
        assertEquals(SegmentSource.HEURISTIC, s.credits(2).source)
        assertEquals(SegmentSource.HEURISTIC, s.credits(3).source)
        assertEquals(SegmentSource.CHAPTER, s.credits(4).source)
    }

    @Test fun noMatchLeavesHeuristicRow() {
        val s = run(shared = false, n = 3) { heuristic(1); heuristic(2); heuristic(3) }
        for (n in 1..3) {
            assertEquals(SegmentSource.HEURISTIC, s.credits(n).source, "e$n")
            assertEquals(heuristicStartMs, s.credits(n).startMs, "e$n")
        }
    }
}
