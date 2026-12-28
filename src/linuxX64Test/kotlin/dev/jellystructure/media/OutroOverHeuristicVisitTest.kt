package dev.jellystructure.media

import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.Episode
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-11089 (159 FR-SEG2-3b) — a season holding an untouched heuristic credits row is offered once; its visit record says so. */
class OutroOverHeuristicVisitTest {
    private val dir = "/tmp/jellystructure-test-outro-visit-${getpid()}"
    private lateinit var store: MediaSegmentStore
    private lateinit var runs: StepRunStore

    @BeforeTest fun setUp() {
        platform.posix.system("mkdir -p '$dir'")
        val db = createDatabase("$dir/test.db")
        store = MediaSegmentStore(db)
        runs = StepRunStore(db)
    }

    @AfterTest fun tearDown() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun eps(n: Int) = (1..n).map { Episode(filename = "e$it.mkv", path = "$dir/e$it.mkv", seasonNumber = 1, episodeNumber = it, tracks = emptyList(), issueCount = 0) }

    private fun heuristic(n: Int, locked: Boolean = false, checkedAt: Long? = null, source: String = SegmentSource.HEURISTIC) =
        store.upsertSegment("show", "e$n.mkv", n, SegmentKind.CREDITS, 1_398_000L, null, source, 0.4, locked, checkedAt)

    private fun due(episodes: List<Episode>) = PipelineStepOps.seasonNeedsOutroVisit("show", 1, episodes, store, runs.forItem("show"))

    @Test fun `a season with an untouched heuristic row and no record is offered`() {
        heuristic(1); heuristic(2)
        assertTrue(due(eps(2)))
    }

    @Test fun `a season with the record is not offered`() {
        heuristic(1); heuristic(2)
        runs.record("show", PipelineStepOps.outroVisitStep(1), StepRunStore.OK, "2 upgraded")
        assertFalse(due(eps(2)))
    }

    @Test fun `the record of another season does not hide this one`() {
        heuristic(1); heuristic(2)
        runs.record("show", PipelineStepOps.outroVisitStep(2), StepRunStore.OK, "0 upgraded")
        assertTrue(due(eps(2)))
    }

    @Test fun `a season whose heuristic rows are locked or confirmed is not offered`() {
        heuristic(1, locked = true); heuristic(2, checkedAt = 5L)
        assertFalse(due(eps(2)))
    }

    @Test fun `a season whose credits are fingerprint or manual is not offered`() {
        heuristic(1, source = SegmentSource.FINGERPRINT); heuristic(2, source = SegmentSource.MANUAL)
        assertFalse(due(eps(2)))
    }

    @Test fun `a season of one single-part episode is not offered`() {
        heuristic(1)
        assertFalse(due(eps(1)))
    }

    private fun show(id: String, episodes: List<Episode>) =
        dev.jellystructure.model.MediaItem(id = id, title = "Invented $id", year = 2001, path = "$dir/$id", kind = dev.jellystructure.model.MediaKind.TV_SHOW,
            tmdbId = null, originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L, episodes = episodes)

    @Test fun `a series outside the working set is offered and one holding the record is not`() {
        heuristic(1); heuristic(2)
        for (n in 1..2) store.upsertSegment("done", "e$n.mkv", n, SegmentKind.CREDITS, 1_398_000L, null, SegmentSource.HEURISTIC, 0.4, false, null)
        runs.record("done", PipelineStepOps.outroVisitStep(1), StepRunStore.OK, "2 upgraded")
        val found = PipelineStepOps.outroVisitCandidates(listOf(show("show", eps(2)), show("done", eps(2))), store) { runs.forItem(it) }
        assertEquals(listOf("show"), found.map { it.item.id })
        assertEquals(1, found.single().season)
    }

    @Test fun `the record is written when the season run finishes and not when it yields`() = runBlocking {
        val written = mutableListOf<String>()
        val finished = PipelineStepOps.runSeasonSegments(emptyList(), true, { false }, { _, _ -> false }, { false }, { false })
        PipelineStepOps.recordOutroVisit(finished, true, 3) { written += it }
        assertEquals(listOf("3 upgraded"), written)

        written.clear()
        val yielded = PipelineStepOps.runSeasonSegments(emptyList(), true, { false }, { _, _ -> false }, { false }, { true })
        PipelineStepOps.recordOutroVisit(yielded, true, 3) { written += it }
        assertTrue(written.isEmpty())

        val cancelled = PipelineStepOps.runSeasonSegments(emptyList(), true, { true }, { _, _ -> false }, { false }, { false })
        PipelineStepOps.recordOutroVisit(cancelled, true, 3) { written += it }
        assertTrue(written.isEmpty())

        val noFingerprint = PipelineStepOps.runSeasonSegments(emptyList(), false, { false }, { _, _ -> false }, { false }, { false })
        PipelineStepOps.recordOutroVisit(noFingerprint, false, 0) { written += it }
        assertTrue(written.isEmpty())
    }
}
