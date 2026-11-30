package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.Dest
import dev.jellystructure.ravilo.ui.music.BookPlayback
import dev.jellystructure.ravilo.ui.music.MusicPlayerState
import dev.jellystructure.shared.tv.AudiobookDetail
import dev.jellystructure.shared.tv.AudiobookPartItem
import dev.jellystructure.shared.tv.LiveTvChannel
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-3718 (FR-R386-4 amendment 1, acceptance 4a; FR-R386-13, acceptance 4) — what plays on this Mac, the resume record
 * and its one read. The relaunch's own pick-up (the engine playing again) is the Mac QA row's.
 */
class UpdateResumeTest {
    private class Memory : ResumeStore {
        var json: String? = null
        override fun read() = json
        override fun write(json: String?) { this.json = json }
    }

    private val mem = Memory().also { UpdateResume.store = it }
    @AfterTest fun reset() = UpdateResume.resetForTest()

    private val song = MusicTrackItem("t1", "Song", album = "Album")
    private val queued = MusicPlayerState(queue = listOf(song), index = 0)
    private val player = Dest.Player(itemId = "i", title = "T", displayName = "d")
    private val book = BookPlayback(AudiobookDetail(id = "b", title = "B", parts = listOf(AudiobookPartItem("p0", 0, 60_000L))))

    // ── acceptance 4a — the one function ──

    @Test fun `a film and a live channel in this Mac's own player are playing`() {
        assertTrue(playsOnThisMac(player, MusicPlayerState(), musicLinked = false))
        assertTrue(playsOnThisMac(Dest.LiveTv("c", "d"), MusicPlayerState(), musicLinked = false))
    }

    @Test fun `the local music engine playing, not linked, is playing`() {
        assertTrue(playsOnThisMac(Dest.Home("d"), queued.copy(playing = true), musicLinked = false))
    }

    @Test fun `music playing while linked, and the remote on top, are not playing here`() {
        assertEquals(false, playsOnThisMac(Dest.Home("d"), queued.copy(playing = true), musicLinked = true))
        assertEquals(false, playsOnThisMac(Dest.Remote("d"), MusicPlayerState(), musicLinked = false))
        assertEquals(false, playsOnThisMac(Dest.Remote("d"), queued.copy(playing = true), musicLinked = true))
    }

    @Test fun `nothing at all is not playing, and paused music is not playing`() {
        assertEquals(false, playsOnThisMac(null, MusicPlayerState(), musicLinked = false))
        assertEquals(false, playsOnThisMac(Dest.Home("d"), queued, musicLinked = false))
    }

    // ── which record the restart writes ──

    @Test fun `music and a book, playing or paused, write a record`() {
        assertEquals(ResumeRecord(ResumeKind.MUSIC, true, 5L), resumeRecordFor(Dest.Home("d"), queued.copy(playing = true), false, 5L))
        assertEquals(ResumeRecord(ResumeKind.MUSIC, false, 5L), resumeRecordFor(Dest.Home("d"), queued, false, 5L))
        assertEquals(ResumeRecord(ResumeKind.BOOK, true, 5L), resumeRecordFor(Dest.Home("d"), MusicPlayerState(book = book, playing = true), false, 5L))
    }

    @Test fun `a cast and nothing loaded write nothing`() {
        assertNull(resumeRecordFor(Dest.Home("d"), queued.copy(playing = true), true, 5L))
        assertNull(resumeRecordFor(Dest.Home("d"), MusicPlayerState(), false, 5L))
    }

    private val place = FilmPlace("i", "s", 61_000L, playing = true, audioIndex = 2, subIndex = 4, burnedSubIndex = 4, sessionAudioIndex = 3)

    @Test fun `a film or episode writes its id, place and track choice, playing or paused`() {
        assertEquals(
            ResumeRecord(ResumeKind.FILM, true, 5L, itemId = "i", seriesId = "s", positionMs = 61_000L, audioIndex = 2, subIndex = 4, burnedSubIndex = 4, sessionAudioIndex = 3),
            resumeRecordFor(player, MusicPlayerState(), false, 5L, film = place),
        )
        assertEquals(false, resumeRecordFor(player, MusicPlayerState(), false, 5L, film = place.copy(playing = false))?.playing)
    }

    @Test fun `a film writes nothing without its place, for another item, or from a download`() {
        assertNull(resumeRecordFor(player, queued.copy(playing = true), false, 5L), "no place known yet")
        assertNull(resumeRecordFor(player, MusicPlayerState(), false, 5L, film = place.copy(itemId = "other")))
        assertNull(resumeRecordFor(player.copy(fromDownload = true), MusicPlayerState(), false, 5L, film = place))
    }

    @Test fun `a live channel writes its id and no position`() {
        assertEquals(ResumeRecord(ResumeKind.LIVE, true, 5L, channelId = "c"), resumeRecordFor(Dest.LiveTv("c", "d"), MusicPlayerState(), false, 5L))
    }

    private fun channel(id: String, unavailable: Boolean = false) =
        LiveTvChannel(id, "n", 1, 1, true, null, "c", false, unavailable = unavailable)

    @Test fun `a recorded channel that is gone or off air cannot be tuned`() {
        assertNull(liveChannelProblem(listOf(channel("c")), "c"))
        assertEquals("gone", liveChannelProblem(listOf(channel("x")), "c"))
        assertEquals("off air", liveChannelProblem(listOf(channel("c", unavailable = true)), "c"))
    }

    // ── the record: round trip, once, and age ──

    @Test fun `the record round-trips for each kind and is gone after one read`() = runTest {
        val records = mapOf(
            ResumeKind.MUSIC to { playing: Boolean -> ResumeRecord(ResumeKind.MUSIC, playing, 1_000L) },
            ResumeKind.BOOK to { playing: Boolean -> ResumeRecord(ResumeKind.BOOK, playing, 1_000L) },
            ResumeKind.FILM to { playing: Boolean ->
                ResumeRecord(ResumeKind.FILM, playing, 1_000L, itemId = "i", seriesId = "s", positionMs = 61_000L, audioIndex = 2, subIndex = -1, burnedSubIndex = 4, sessionAudioIndex = 3)
            },
            ResumeKind.LIVE to { playing: Boolean -> ResumeRecord(ResumeKind.LIVE, playing, 1_000L, channelId = "c") },
        )
        for ((kind, make) in records) for (playing in listOf(true, false)) {
            val record = make(playing)
            UpdateResume.capture = { record }
            var flushed = false
            assertEquals("update: resume saved $kind ${if (playing) "playing" else "paused"}", UpdateResume.beforeHandover { flushed = true })
            assertTrue(flushed, "the engine saves before the record is written")
            assertEquals(ResumeRead.Use(record), UpdateResume.take(2_000L))
            assertEquals(ResumeRead.None, UpdateResume.take(2_000L), "used once")
            assertNull(mem.json)
        }
    }

    @Test fun `a record from the first piece, without the new fields, still decodes`() {
        mem.json = """{"kind":"book","playing":false,"savedAtMs":1000}"""
        assertEquals(ResumeRead.Use(ResumeRecord(ResumeKind.BOOK, false, 1_000L)), UpdateResume.take(2_000L))
        mem.json = """{"kind":"film","playing":true,"savedAtMs":1000}"""
        assertEquals(ResumeRead.Use(ResumeRecord(ResumeKind.FILM, true, 1_000L)), UpdateResume.take(2_000L), "the app skips it for want of an item")
    }

    @Test fun `nothing playing writes no record`() = runTest {
        UpdateResume.capture = { null }
        assertNull(UpdateResume.beforeHandover { })
        assertNull(mem.json)
        assertEquals(ResumeRead.None, UpdateResume.take(0L))
    }

    @Test fun `the record holds no title, only ids and numbers`() = runTest {
        UpdateResume.capture = { ResumeRecord(ResumeKind.MUSIC, true, 7L) }
        UpdateResume.beforeHandover { }
        assertEquals("""{"kind":"music","playing":true,"savedAtMs":7}""", mem.json?.replace(" ", ""))
        UpdateResume.capture = { resumeRecordFor(player, MusicPlayerState(), false, 7L, film = place) }
        UpdateResume.beforeHandover { }
        assertEquals(
            """{"kind":"film","playing":true,"savedAtMs":7,"itemId":"i","seriesId":"s","positionMs":61000,"audioIndex":2,"subIndex":4,"burnedSubIndex":4,"sessionAudioIndex":3}""",
            mem.json?.replace(" ", ""), "the player's title (\"T\") is not in it",
        )
    }

    @Test fun `a record older than 15 minutes is skipped, and deleted unused`() = runTest {
        val at = 1_000_000L
        UpdateResume.capture = { ResumeRecord(ResumeKind.MUSIC, true, at) }
        UpdateResume.beforeHandover { }
        assertEquals(ResumeRead.Skipped(ResumeKind.MUSIC, "too old"), UpdateResume.take(at + UpdateResume.MAX_AGE_MS + 1))
        assertNull(mem.json)
        UpdateResume.beforeHandover { }
        assertEquals(ResumeRead.Use(ResumeRecord(ResumeKind.MUSIC, true, at)), UpdateResume.take(at + UpdateResume.MAX_AGE_MS), "15 minutes exactly is still fresh")
    }

    @Test fun `a record from the future (clock skew), an unreadable one and an unknown kind are skipped`() {
        mem.json = """{"kind":"music","playing":true,"savedAtMs":9000}"""
        assertEquals(ResumeRead.Skipped(ResumeKind.MUSIC, "too old"), UpdateResume.take(1L))
        mem.json = "not json"
        assertEquals(ResumeRead.Skipped("unknown", "unreadable"), UpdateResume.take(1L))
        mem.json = """{"kind":"hologram","playing":true,"savedAtMs":1}"""
        assertEquals(ResumeRead.Skipped("hologram", "unknown kind"), UpdateResume.take(2L))
        assertNull(mem.json)
    }

    @Test fun `the start line names the kind and the outcome, and nothing else`() {
        assertEquals("update: resume music → started", UpdateResume.startLine(ResumeKind.MUSIC, "started"))
        assertEquals("update: resume book → skipped (no book)", UpdateResume.startLine(ResumeKind.BOOK, "skipped (no book)"))
    }

    @Test fun `a flush that throws still writes the record`() = runTest {
        UpdateResume.capture = { ResumeRecord(ResumeKind.MUSIC, true, 1L) }
        assertEquals("update: resume saved music playing", UpdateResume.beforeHandover { error("disk") })
        assertTrue(mem.json != null)
    }
}
