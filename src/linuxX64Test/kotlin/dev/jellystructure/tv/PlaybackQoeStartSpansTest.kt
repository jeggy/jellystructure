package dev.jellystructure.tv

import dev.jellystructure.db.createDatabase
import dev.jellystructure.shared.tv.PlaybackQoeReport
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-5503 (FR-25) — a first-frame report's start spans are stored in `playback_qoe`, and a report without them writes null. */
class PlaybackQoeStartSpansTest {
    private val path = "/tmp/jellystructure-test-deb5503-spans-${getpid()}.db"
    private val db = createDatabase(path)
    private val store = PlaybackQoeStore(db)

    @AfterTest fun cleanup() { platform.posix.unlink(path) }

    private class Spans(val request: Long?, val opened: Long?, val seek: Long?, val toFrame: Long?) {
        override fun toString() = "request=$request opened=$opened seek=$seek toFrame=$toFrame"
        override fun equals(other: Any?) = other is Spans && toString() == other.toString()
        override fun hashCode() = toString().hashCode()
    }

    private fun spans(device: String, item: String, play: String) =
        db.playbackQoeQueries.startSpansOf(device, item, play).executeAsOne().let {
            Spans(it.start_request_ms, it.open_to_prepared_ms, it.start_seek_ms, it.prepared_to_first_frame_ms)
        }

    @Test
    fun `a report with the spans stores all four`() {
        store.record("tv", "ps-1", PlaybackQoeReport(itemId = "a", directPlay = true, perItem = true, firstFrameMs = 13_153,
            startRequestMs = 310, openToPreparedMs = 4_200, startSeekMs = 1_900, preparedToFirstFrameMs = 6_700))
        assertEquals(Spans(310, 4_200, 1_900, 6_700), spans("tv", "a", "ps-1"))
    }

    @Test
    fun `a ladder start stores a null seek beside the other three`() {
        store.record("tv", "ps-2", PlaybackQoeReport(itemId = "b", perItem = true, firstFrameMs = 4_400,
            startRequestMs = 280, openToPreparedMs = 1_200, startSeekMs = null, preparedToFirstFrameMs = 2_900))
        assertEquals(Spans(280, 1_200, null, 2_900), spans("tv", "b", "ps-2"))
    }

    @Test
    fun `a report without them writes null`() {
        store.record("tv", "ps-3", PlaybackQoeReport(itemId = "c", perItem = true, firstFrameMs = 1_000))
        assertEquals(Spans(null, null, null, null), spans("tv", "c", "ps-3"))
    }

    @Test
    fun `a later report of the same play keeps the spans the first-frame report stored`() {
        store.record("tv", "ps-4", PlaybackQoeReport(itemId = "d", directPlay = true, perItem = true, firstFrameMs = 9_000,
            startRequestMs = 300, openToPreparedMs = 3_000, startSeekMs = 1_000, preparedToFirstFrameMs = 4_700))
        store.record("tv", "ps-4", PlaybackQoeReport(itemId = "d", directPlay = true, perItem = true, firstFrameMs = 9_000, rebufferCount = 1, rebufferMs = 2_000))
        assertEquals(Spans(300, 3_000, 1_000, 4_700), spans("tv", "d", "ps-4"))
        assertEquals(1, store.recentForDevice("tv").single { it.jellyfinId == "d" }.rebufferCount)
        assertNull(db.playbackQoeQueries.startSpansOf("tv", "d", "ps-other").executeAsOneOrNull())
    }
}
