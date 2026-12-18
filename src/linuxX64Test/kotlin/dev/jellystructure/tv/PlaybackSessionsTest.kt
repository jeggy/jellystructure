package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.shared.tv.SessionRoom
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * R368 — the session service on a temporary database with a fake clock: starts, joins across a song boundary, the 15 s
 * hold, lane replacement, heartbeats that push nothing, the watchdog, the 60 s linger, and a restart (304a: the
 * timeline it writes).
 */
class PlaybackSessionsTest {
    private lateinit var dbPath: String
    private lateinit var db: JellystructureDb
    private lateinit var devices: RaviloDeviceService
    private var now = 1_000_000L
    private val pushes = mutableListOf<SessionChange>()

    @BeforeTest fun setUp() {
        dbPath = "/tmp/jellystructure-test-sessions-${getpid()}.db"
        db = createDatabase(dbPath)
        devices = RaviloDeviceService(db)
    }

    @AfterTest fun tearDown() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$suffix") }
    }

    private fun service(): PlaybackSessions = PlaybackSessions(db) { now }.also { s ->
        s.notify = { pushes += it }
        // FR-R368-12 — the store's reverse lookup, as the wiring gives it: `part-N` is a part of `book-1`.
        s.bookOfPart = { id -> if (id.startsWith("part-")) "book-1" else null }
        s.describe = { id, bookId ->
            when {
                bookId != null -> SessionKind.AUDIOBOOK to SessionItem(id, "The Long Ferry", "Ingrid Lykke", "/api/tv/image/audiobook/book-1", 7_200_000)
                id.startsWith("song") -> SessionKind.MUSIC to SessionItem(id, "Song $id", "The Lanterns · Paper Harbour")
                id.startsWith("ep") -> SessionKind.EPISODE to SessionItem(id, "Little Foxes", "S01E0${id.last()}")
                else -> SessionKind.FILM to SessionItem(id, "Night Train")
            }
        }
    }

    private fun device(id: String, user: String = "u-anna", name: String = "Anna", kind: String = "phone"): DeviceData =
        devices.loginDevice(deviceId = id, deviceName = id.replaceFirstChar { it.uppercase() }, jellyfinUserId = user, jellyfinUsername = name,
            jellyfinUserToken = "jf-$user", isAdmin = false, isKids = false, kind = kind).first

    @Test fun `the first start creates one row with owner target lane and kind`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "song-1", 0, jellyfinPlaySessionId = "jf-play-1", kindHint = SessionKind.MUSIC)
        val rec = assertNotNull(s.get(id))
        assertEquals("u-anna", rec.ownerUserId)
        assertEquals("pixel", rec.targetId)
        assertEquals("audio", rec.lane)
        assertEquals(SessionKind.MUSIC, rec.kind)
        assertEquals(0, rec.queueIndex)
        assertEquals("pixel", rec.startedByDeviceId)
        assertEquals("Pixel", rec.targetName)
        assertEquals("jf-play-1", rec.jellyfinPlaySessionId)
        assertEquals(listOf<SessionChange>(SessionChange.List), pushes)
        assertEquals("started", s.timeline(id).single().second)
    }

    @Test fun `a song deep in the app's queue keeps its title after the queue report and the next song boundary`() = runBlocking {
        // Found on the Pixel: Play here resumed the queue at its 7th song, the queue report moved the index to 6 while the
        // server held one song, and the row had no title, artist, artwork or length; the next song lost them too.
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "song-7", 0, kindHint = SessionKind.MUSIC)
        s.onQueueReport(phone, dev.jellystructure.shared.tv.SessionQueueReport(sessionId = id, itemId = "song-7",
            queue = (1..9).map { "song-$it" }, queueIndex = 6))
        assertEquals("Song song-7", s.get(id)?.current?.title)
        assertEquals(id, s.onStart(phone, "song-8", 0, kindHint = SessionKind.MUSIC))
        assertEquals("Song song-8", s.get(id)?.current?.title)
        assertEquals("The Lanterns · Paper Harbour", s.get(id)?.current?.subtitle)
    }

    @Test fun `a queue report that beats the first start still gives the row its whole queue`() = runBlocking {
        // DEB-8109 (FR-R372-2), found on the Pixel: Play all of 1000 songs, then Move to Stue carried one song. The app reports a
        // queue once per change; the report came before the player's start made the row, so it was dropped for good.
        val s = service()
        val phone = device("pixel")
        val queue = (1..1000).map { "song-$it" }
        s.onQueueReport(phone, dev.jellystructure.shared.tv.SessionQueueReport(itemId = "song-1", queue = queue, queueIndex = 0))
        val id = s.onStart(phone, "song-1", 0, kindHint = SessionKind.MUSIC)
        val rec = assertNotNull(s.get(id))
        assertEquals(queue, rec.options.queueIds)
        assertTrue(rec.options.queueKnown)
    }

    @Test fun `a queue report that waited too long or names another song is not applied to a later start`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val report = dev.jellystructure.shared.tv.SessionQueueReport(itemId = "song-1", queue = listOf("song-1", "song-2"), queueIndex = 0)
        s.onQueueReport(phone, report)
        now += EARLY_QUEUE_REPORT_MS + 1
        val late = s.onStart(phone, "song-1", 0, kindHint = SessionKind.MUSIC)
        assertFalse(s.get(late)!!.options.queueKnown)
        s.onQueueReport(phone, report.copy(itemId = "song-2"))
        val other = s.onStart(phone, "song-3", 0, kindHint = SessionKind.MUSIC)
        assertFalse(s.get(other)!!.options.queueKnown)
    }

    @Test fun `music cast from a phone ends the phone's paused music session and leaves a film alone`() = runBlocking {
        // Found on the Pixel 9 Pro: after a relaunch the phone held the last song paused; casting it left that session
        // paused beside the speaker's, the same song twice in Playing everywhere.
        val s = service()
        val phone = device("pixel")
        val paused = s.onStart(phone, "song-3", 45_825, kindHint = SessionKind.MUSIC)
        s.onProgress(phone, "song-3", 45_825, paused = true)
        val film = s.onStart(phone, "film-1", 0)
        val speaker = device("rx-guest", kind = "cast")
        s.onReceiverRedeemed(speaker, "pixel", "c-guest", null)
        val cast = s.onStart(speaker, "song-3", 45_825, kindHint = SessionKind.MUSIC)
        assertEquals("replaced", s.get(paused)?.endReason)
        assertTrue(s.get(cast)!!.live)
        assertTrue(s.get(film)!!.live, "another lane is not touched")
    }

    @Test fun `a progress report naming the next song before its start keeps a title`() = runBlocking {
        // Found with the Mac: two nexts through the server, the receiver's progress for the new song came before its
        // start, and the row and the remote's queue had no title for it.
        val s = service()
        val speaker = device("rx-guest", kind = "cast")
        val id = s.onStart(speaker, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onQueueReport(speaker, dev.jellystructure.shared.tv.SessionQueueReport(sessionId = id, itemId = "song-1", queue = listOf("song-0", "song-1", "song-2"), queueIndex = 1))
        s.onProgress(speaker, "song-2", 1_000, paused = false, sessionId = id)
        assertEquals("Song song-2", s.get(id)?.current?.title)
        assertEquals(id, s.onStart(speaker, "song-2", 1_000, kindHint = SessionKind.MUSIC))
        assertEquals("Song song-2", s.get(id)?.current?.title)
    }

    @Test fun `a film player's tracks-only report keeps the session's place and an unchanged one pushes nothing`() = runBlocking {
        // R266, found live 2026-10-09: the TV app playing a film the server started reported no tracks, so the session
        // remote had no Audio & Subs. The film reports its tracks with an empty queue.
        val s = service()
        val tv = device("bedroom-tv", kind = "tv")
        val id = s.onStart(tv, "film-1", 0)
        val rev = s.get(id)!!.revision
        val audio = listOf(dev.jellystructure.shared.tv.CastTrack(index = 0, language = "dan", trackId = 200), dev.jellystructure.shared.tv.CastTrack(index = 1, language = "eng", trackId = 201))
        val subs = listOf(dev.jellystructure.shared.tv.CastTrack(index = 0, language = "dan", trackId = 100))
        val report = dev.jellystructure.shared.tv.SessionQueueReport(itemId = "film-1", audioTracks = audio, subtitleTracks = subs, audioIndex = 0, subtitleIndex = -1)
        pushes.clear()
        s.onQueueReport(tv, report)
        val rec = s.get(id)!!
        assertEquals(audio, rec.options.audioTracks)
        assertEquals(subs, rec.options.subtitleTracks)
        assertEquals(0, rec.queueIndex)
        assertEquals(rev, rec.revision, "the tracks arriving is detail, not a move")
        assertEquals(listOf<SessionChange>(SessionChange.Detail(id)), pushes)
        pushes.clear()
        s.onQueueReport(tv, report)
        assertTrue(pushes.isEmpty(), "the same report again pushes nothing")
        s.onQueueReport(tv, report.copy(audioIndex = 1))
        assertEquals(1, s.get(id)!!.options.audioIndex)
        assertEquals(listOf<SessionChange>(SessionChange.State(id)), pushes, "a pick on the TV is a state change")
    }

    @Test fun `the next-up card goes the moment the TV advances to another episode whether a start or a progress report says so`() = runBlocking {
        // DEB-6803 (one-remote FR-2): the card belongs to the episode that reported it. The new episode's player has nothing
        // to report yet, so nothing but the session itself can clear it; a remote drew *Play in 0s* over the next episode for ~25 s.
        val card = dev.jellystructure.shared.tv.SessionNextUp(secs = 12, title = "Next Episode")
        val s = service()
        val tv = device("living-tv", kind = "tv")
        val id = s.onStart(tv, "ep-1", 0)
        s.onQueueReport(tv, dev.jellystructure.shared.tv.SessionQueueReport(itemId = "ep-1", nextUp = card))
        assertEquals(12, s.get(id)!!.options.nextUp?.secs, "the card is mirrored while its episode plays")

        // By a start (a running-out advance): the join keeps the session and drops the card in the same state push.
        now += 3_000
        pushes.clear()
        assertEquals(id, s.onStart(tv, "ep-2", 0))
        assertNull(s.get(id)!!.options.nextUp, "a start of another episode clears the card")
        assertTrue(SessionChange.State(id) in pushes, "and the controllers are told at once, not at the next report")

        // A late report of the old player's card must not bring it back.
        s.onQueueReport(tv, dev.jellystructure.shared.tv.SessionQueueReport(sessionId = id, itemId = "ep-1", nextUp = card))
        assertNull(s.get(id)!!.options.nextUp, "a card reported for the episode the session left is not kept")

        // By a progress report that names the next episode before its start does.
        s.onQueueReport(tv, dev.jellystructure.shared.tv.SessionQueueReport(itemId = "ep-2", nextUp = card))
        assertEquals(12, s.get(id)!!.options.nextUp?.secs)
        s.onProgress(tv, "ep-2", 5_000, paused = false, sessionId = id)
        assertEquals(12, s.get(id)!!.options.nextUp?.secs, "a heartbeat of the same episode keeps its card")
        s.onProgress(tv, "ep-3", 1_000, paused = false, sessionId = id)
        assertNull(s.get(id)!!.options.nextUp, "a progress report for another episode clears it")
    }

    @Test fun `a queue's origin reported by its holder is kept as detail and replaced by the next report and kept through a tracks-only one`() = runBlocking {
        // DEB-6646 (one-remote FR-14) — *Playing from {context}* on a remote that reached the song through the server.
        val s = service()
        val mac = device("mac")
        val id = s.onStart(mac, "song-1", 0, kindHint = SessionKind.MUSIC)
        val queue = dev.jellystructure.shared.tv.SessionQueueReport(sessionId = id, itemId = "song-1", queue = listOf("song-1", "song-2"), queueIndex = 0)
        s.onQueueReport(mac, queue)
        assertEquals(null, s.get(id)!!.options.playingFrom, "an older app reports none")
        val rev = s.get(id)!!.revision
        pushes.clear()
        s.onQueueReport(mac, queue.copy(playingFrom = "Harbour Lights"))
        assertEquals("Harbour Lights", s.get(id)!!.options.playingFrom)
        assertEquals(rev, s.get(id)!!.revision, "the origin is detail, not a move")
        assertEquals(listOf<SessionChange>(SessionChange.Detail(id)), pushes)
        s.onQueueReport(mac, dev.jellystructure.shared.tv.SessionQueueReport(sessionId = id, itemId = "song-1"))
        assertEquals("Harbour Lights", s.get(id)!!.options.playingFrom, "a tracks-only report says nothing of the queue")
        s.onQueueReport(mac, queue.copy(playingFrom = " "))
        assertEquals(null, s.get(id)!!.options.playingFrom, "a queue with no origin draws no line")
    }

    @Test fun `a failed room add is said on the session and the rooms stay`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val speaker = device("rx-guest", kind = "cast")
        s.onReceiverRedeemed(speaker, "pixel", "c-guest", null)
        val id = s.onStart(speaker, "song-1", 0, kindHint = SessionKind.MUSIC)
        val guest = SessionRoom("c-guest", "Guest room", 6)
        s.onMembersReport(phone, dev.jellystructure.shared.tv.SessionMembersReport("song-1", listOf(guest), selectable = listOf(SessionRoom("c-stue", "Lounge"))))
        val rev = s.get(id)!!.revision
        s.onMembersReport(phone, dev.jellystructure.shared.tv.SessionMembersReport("song-1", emptyList(), failed = "Kitchen hub"))
        val after = s.get(id)!!
        assertEquals("Kitchen hub", after.roomFailed)
        assertTrue(after.revision > rev, "the remote's press is answered")
        assertEquals(listOf(guest), after.options.rooms)
        assertEquals(listOf("c-stue"), after.options.addable?.map { it.castDeviceId })
    }

    @Test fun `the phone's room report reaches the row its receiver makes later and the one made before it`() = runBlocking {
        // Found on the Pixel 9 Pro: the report lands on the phone's own row, the remote opens the receiver's, and Add a speaker… listed nothing.
        val s = service()
        val phone = device("pixel")
        val stue = SessionRoom("c-stue", "Lounge")
        val guest = SessionRoom("c-guest", "Guest room")
        val own = s.onStart(phone, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onProgress(phone, "song-1", 1_000, paused = false, sessionId = own)
        s.onMembersReport(phone, dev.jellystructure.shared.tv.SessionMembersReport("song-1", listOf(stue), selectable = listOf(stue, guest)))
        val rx = device("rx-stue", kind = "cast")
        s.onReceiverRedeemed(rx, "pixel", "c-stue", null)
        val made = s.onStart(rx, "song-1", 0, kindHint = SessionKind.MUSIC)
        assertTrue(made != own, "two rows for the one song")
        assertEquals(listOf(stue), s.get(made)!!.options.rooms, "a row made after the report starts with its rooms")
        assertEquals(listOf("c-stue", "c-guest"), s.get(made)!!.options.addable?.map { it.castDeviceId })
        // A later report (a failed add, a new room) reaches both rows.
        s.onMembersReport(phone, dev.jellystructure.shared.tv.SessionMembersReport("song-1", emptyList(), failed = "Kitchen hub", selectable = listOf(guest)))
        assertEquals("Kitchen hub", s.get(made)!!.roomFailed)
        assertEquals("Kitchen hub", s.get(own)!!.roomFailed)
        assertEquals(listOf("c-guest"), s.get(made)!!.options.addable?.map { it.castDeviceId })
        s.onMembersReport(phone, dev.jellystructure.shared.tv.SessionMembersReport("song-1", listOf(stue, guest)))
        assertEquals(listOf(stue, guest), s.get(made)!!.options.rooms)
        assertEquals(listOf(stue, guest), s.get(own)!!.options.rooms)
    }

    @Test fun `a music start with a book id is an audiobook`() = runBlocking {
        val s = service()
        val id = s.onStart(device("pixel"), "part-1", 0, bookId = "book-1")
        assertEquals(SessionKind.AUDIOBOOK, s.get(id)?.kind)
    }

    @Test fun `a song boundary inside fifteen seconds keeps the session`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "song-1", 0)
        val rev = s.get(id)!!.revision
        pushes.clear()
        s.onStop(phone, "song-1", 180_000)
        now += 14_000
        s.tick()
        val again = s.onStart(phone, "song-2", 0)
        assertEquals(id, again)
        assertEquals(rev + 1, s.get(id)!!.revision)
        assertEquals("song-2", s.get(id)!!.itemId)
        assertFalse(SessionChange.List in pushes, "a song boundary is a state, never a new list")
    }

    @Test fun `an episode auto-advance stays one session`() = runBlocking {
        val s = service()
        val tv = device("living-tv", kind = "tv")
        val id = s.onStart(tv, "ep-1", 0)
        s.onStop(tv, "ep-1", 1_300_000)
        now += 3_000
        assertEquals(id, s.onStart(tv, "ep-2", 0))
        assertEquals(SessionKind.EPISODE, s.get(id)!!.kind)
    }

    @Test fun `a book's next part stays one session`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "part-1", 0, bookId = "book-1")
        s.onStop(phone, "part-1", 600_000)
        assertEquals(id, s.onStart(phone, "part-2", 0, bookId = "book-1"))
    }

    // ── FR-R368-12 (DEB-1054) — a book's session is found by its book, not by the part it is on ──

    /**
     * The whole bug, from the entry point that needs no device: one progress report naming another part of the book
     * being listened to. Before the fix `findLocked` matched on `item_id` alone, so this missed, `onProgress` took its
     * `created` path, and a second session appeared beside the book — `kind = film`, video lane, `book_id` NULL, no
     * title (three such rows measured on prod at `v1.51-174-g5b13710e`).
     */
    @Test fun `a progress report for another part of the live book joins it and mints nothing`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "part-1", 0, bookId = "book-1")
        s.onProgress(phone, "part-1", 26_038, paused = false, bookId = "book-1")
        val rev = s.get(id)!!.revision
        s.onProgress(phone, "part-2", 332_610, paused = true, bookId = "book-1")
        assertEquals(1, s.all().count { it.live }, "one session, not a second one beside the book")
        val r = s.get(id)!!
        assertEquals("part-2", r.itemId, "the matched row moves to the part that reported")
        assertEquals(332_610, r.positionMs)
        assertEquals("book-1", r.bookId)
        assertEquals(SessionKind.AUDIOBOOK, r.kind)
        assertEquals("audio", r.lane)
        assertEquals(rev + 1, r.revision, "a new item is a change")
    }

    /** The same report with the book left off the call: the part id alone resolves to its book (the store's floor). */
    @Test fun `a part id with no book given still joins the book's session`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "part-1", 0, bookId = "book-1")
        s.onProgress(phone, "part-1", 26_038, paused = false)
        s.onProgress(phone, "part-3", 1_373_762, paused = false)
        assertEquals(1, s.all().count { it.live })
        assertEquals("part-3", s.get(id)!!.itemId)
    }

    /** FR-R368-12(2) — a **playing** report that legitimately creates a session creates an `audiobook`, with the book's words. */
    @Test fun `a playing report for a part with no live session mints an audiobook in the audio lane`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        s.onProgress(phone, "part-2", 332_610, paused = false, bookId = "book-1")
        val r = assertNotNull(s.all().singleOrNull { it.live })
        assertEquals(SessionKind.AUDIOBOOK, r.kind, "never film: the nameless row R380 FR-R380-12 forbids")
        assertEquals("audio", r.lane)
        assertEquals("book-1", r.bookId)
        assertEquals("part-2", r.itemId)
        assertEquals("The Long Ferry", r.current?.title)
        assertEquals("Ingrid Lykke", r.current?.subtitle)
        assertEquals("/api/tv/image/audiobook/book-1", r.current?.artwork)
        assertEquals(332_610, r.positionMs)
        assertEquals(SessionState.PLAYING, r.state)
    }

    /**
     * FR-R368-12(5) (added 2026-10-14) — a **paused** report that matches nothing is a bookmark, not a playback: the
     * documented restore call (one `PUT …/progress`, `paused`, no `session_id`) minted a row in the same millisecond as
     * its 200, which nobody was listening to and only a hand could end. Four prod rows came this way, all from QA's own
     * cleanup, and the fourth crossed no part boundary at all.
     */
    @Test fun `a paused report for a part with no live session mints nothing`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        pushes.clear()
        s.onProgress(phone, "part-2", 332_610, paused = true, bookId = "book-1")
        assertTrue(s.all().isEmpty(), "no session row at all, not even a titled one")
        assertTrue(pushes.isEmpty(), "and nothing to push")
        // The same call with the book left off the arguments: the part id alone still says it is a book.
        s.onProgress(phone, "part-2", 332_610, paused = true)
        assertTrue(s.all().isEmpty())
    }

    /**
     * FR-R368-12(5) is confined to a book's part: the general mint is there for a receiver whose skip outran its start
     * (the Mac, 2026-10-05) and is not narrowed by it.
     */
    @Test fun `a paused report with no match still mints for anything that is not a book part`() = runBlocking {
        val s = service()
        val mac = device("mac")
        s.onProgress(mac, "song-5", 45_000, paused = true)
        val song = assertNotNull(s.all().singleOrNull { it.live })
        assertEquals(SessionKind.MUSIC, song.kind)
        assertEquals(SessionState.PAUSED, song.state)
        s.onProgress(mac, "film-1", 90_000, paused = true)
        assertEquals(2, s.all().count { it.live })
        assertEquals(SessionKind.FILM, s.all().last { it.live }.kind)
    }

    /** The same, with the book left off: the part id alone is enough — a part is never a film. */
    @Test fun `a minted session for a bare part id is still an audiobook`() = runBlocking {
        val s = service()
        s.onProgress(device("pixel"), "part-2", 1_000, paused = false)
        val r = assertNotNull(s.all().singleOrNull { it.live })
        assertEquals(SessionKind.AUDIOBOOK, r.kind)
        assertEquals("book-1", r.bookId)
        assertEquals("audio", r.lane)
    }

    /**
     * FR-R368-12(1) asserted as an order, not as four cases: the `session_id` beats the item, the item beats the book,
     * and the book beats the stop-hold. Two live rows on one place, one on the book and one on a film with a hold.
     */
    @Test fun `the match precedence is session id then item then book then the stop hold`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val book = s.onStart(phone, "part-1", 0, bookId = "book-1")
        s.onProgress(phone, "part-1", 10_000, paused = false, bookId = "book-1")
        val film = s.onStart(phone, "film-1", 0)
        s.onProgress(phone, "film-1", 20_000, paused = false)
        s.onStop(phone, "film-1", 20_000)           // the film now holds the 15 s stop-hold, and is the newer row
        assertNotNull(s.get(film)!!.stopHoldUntil)
        // The book's own part: the item match wins over the newer row's hold.
        s.onProgress(phone, "part-1", 11_000, paused = false)
        assertEquals(11_000, s.get(book)!!.positionMs)
        // Another part of the book: no item match anywhere, so the book arm wins over the hold.
        s.onProgress(phone, "part-2", 500, paused = false)
        assertEquals("part-2", s.get(book)!!.itemId)
        assertEquals("film-1", s.get(film)!!.itemId, "the film beside it is untouched")
        assertEquals(2, s.all().count { it.live })
        // A given session_id wins over both: the row it names takes the report, and the book's row does not move.
        val bookPos = s.get(book)!!.positionMs
        s.onProgress(phone, "part-2", 900, paused = false, sessionId = film)
        assertEquals(900, s.get(film)!!.positionMs)
        assertEquals(bookPos, s.get(book)!!.positionMs, "the named session took it, not the book's")
    }

    @Test fun `a stop with no start for fifteen seconds ends it`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0)
        pushes.clear()
        s.onStop(phone, "film-1", 60_000)
        now += 14_000; s.tick()
        assertTrue(s.get(id)!!.live)
        now += 2_000; s.tick()
        val ended = s.get(id)!!
        assertEquals(SessionState.ENDED, ended.state)
        assertEquals("stopped", ended.endReason)
        assertEquals(listOf<SessionChange>(SessionChange.List), pushes)
    }

    // DEB-5706 (FR-R372-4) — a stop midway reads *Stopped*, a play-out reads *Finished* (R347's one rule).
    @Test fun `a stop at 2 29 of 9 56 ends stopped`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0, plan = SessionPlan(startOverSeriesId = null, durationMs = 596_000))
        s.onStop(phone, "film-1", 149_000)
        now += 16_000; s.tick()
        assertEquals("stopped", s.get(id)!!.endReason)
    }

    @Test fun `a stop at 9 10 of 9 56 ends finished`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0, plan = SessionPlan(startOverSeriesId = null, durationMs = 596_000))
        s.onStop(phone, "film-1", 550_000)
        now += 16_000; s.tick()
        assertEquals("finished", s.get(id)!!.endReason)
    }

    @Test fun `a stop past a trusted credits marker ends finished`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0, plan = SessionPlan(startOverSeriesId = null, durationMs = 596_000, creditsStartMs = 400_000))
        s.onStop(phone, "film-1", 420_000)
        now += 16_000; s.tick()
        assertEquals("finished", s.get(id)!!.endReason)
    }

    // DEB-8111 (FR-R372-4, FR-R372-10) — a song has no plan, so the duration the play-out test reads is the queue item's own.
    @Test fun `a speaker's last song that plays out reads finished for sixty seconds and then leaves the list`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val speaker = device("stue-receiver", kind = "cast")
        val sent = s.createStarting(phone, "cast", speaker.deviceId, "Stue", SessionKind.MUSIC, listOf(SessionItem("song-1", "Song", durationMs = 200_000)), 0, 0, SessionOptions(), phone, castDeviceId = "cast-stue")
        val id = s.onStart(speaker, "song-1", 0)
        assertEquals(sent.id, id)
        s.onStop(speaker, "song-1", 199_000)
        now += 16_000; s.tick()
        assertEquals(SessionState.ENDED, s.get(id)!!.state)
        assertEquals("finished", s.get(id)!!.endReason)
        now += 59_000; s.tick()
        assertNotNull(s.get(id), "still listed inside its 60 s")
        now += 2_000; s.tick()
        assertNull(s.get(id), "gone once the 60 s are over")
    }

    @Test fun `a song stopped midway on a speaker still reads stopped`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val speaker = device("stue-receiver", kind = "cast")
        s.createStarting(phone, "cast", speaker.deviceId, "Stue", SessionKind.MUSIC, listOf(SessionItem("song-1", "Song", durationMs = 200_000)), 0, 0, SessionOptions(), phone, castDeviceId = "cast-stue")
        val id = s.onStart(speaker, "song-1", 0)
        s.onStop(speaker, "song-1", 60_000)
        now += 16_000; s.tick()
        assertEquals("stopped", s.get(id)!!.endReason)
    }

    @Test fun `the last song paused at zero stays paused while it heartbeats`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "song-9", 0)
        s.onProgress(phone, "song-9", 0, paused = true)
        repeat(10) { now += 10_000; s.onProgress(phone, "song-9", 0, paused = true); s.tick() }
        assertEquals(SessionState.PAUSED, s.get(id)!!.state)
        assertTrue(s.get(id)!!.live)
    }

    @Test fun `another owner on the same receiver ends the first as replaced`() = runBlocking {
        val s = service()
        val speakerAnna = device("speaker-1", kind = "cast")
        val speakerBen = device("speaker-1", user = "u-ben", name = "Ben", kind = "cast")
        val first = s.onStart(speakerAnna, "song-1", 0)
        val second = s.onStart(speakerBen, "song-7", 0)
        assertNotEquals(first, second)
        assertEquals("replaced", s.get(first)!!.endReason)
        assertTrue(s.get(second)!!.live)
    }

    @Test fun `a film and a song on one device are two sessions`() = runBlocking {
        val s = service()
        val mac = device("mac")
        val song = s.onStart(mac, "song-1", 0)
        val film = s.onStart(mac, "film-1", 0)
        assertNotEquals(song, film)
        assertTrue(s.get(song)!!.live && s.get(film)!!.live)
    }

    @Test fun `a missing or unknown session id matches by device and item`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0)
        s.onProgress(phone, "film-1", 5_000, paused = false, sessionId = "ps-not-there")
        assertEquals(5_000, s.get(id)!!.positionMs)
        assertEquals(SessionState.PLAYING, s.get(id)!!.state)
    }

    @Test fun `heartbeats store the position and push nothing`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0)
        s.onProgress(phone, "film-1", 0, paused = false)
        pushes.clear()
        val rev = s.get(id)!!.revision
        var pos = 0L
        repeat(10) { now += 10_000; pos += 10_000; s.onProgress(phone, "film-1", pos, paused = false) }
        assertEquals(pos, s.get(id)!!.positionMs)
        assertEquals(rev, s.get(id)!!.revision)
        assertTrue(pushes.isEmpty())
        s.onProgress(phone, "film-1", pos, paused = true)
        assertEquals(listOf<SessionChange>(SessionChange.State(id)), pushes)
        assertEquals(listOf("started", "paused"), s.timeline(id).map { it.second })
    }

    // ── DEB-3034 (a-song-that-waits-says-so): FR-4, FR-6, FR-7 ──

    @Test fun `a wait writes waiting then waited with its length once each and bumps no revision`() = runBlocking {
        val s = service()
        val mac = device("mac")
        val id = s.onStart(mac, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onProgress(mac, "song-1", 1_000, paused = false)
        pushes.clear()
        val rev = s.get(id)!!.revision
        now += 2_000
        s.onProgress(mac, "song-1", 1_000, paused = false, waiting = true, waitDetail = "phase=mid pos=1000 buffered=0 observed=96000")
        // Every later report during the wait says waiting too: no second event. (Each stays under the 3 s drift that the
        // existing seek rule reads as a change, which is not the wait's doing.)
        now += 2_800
        s.onProgress(mac, "song-1", 1_000, paused = false, waiting = true, waitDetail = "phase=mid pos=1000 buffered=0 observed=96000")
        now += 2_800
        s.onProgress(mac, "song-1", 1_000, paused = false, waiting = true, waitDetail = "phase=mid pos=1000 buffered=0 observed=96000")
        now += 2_400
        s.onProgress(mac, "song-1", 1_000, paused = false, waiting = false)
        s.onProgress(mac, "song-1", 2_000, paused = false, waiting = false)
        val ev = s.timeline(id).filter { it.second == "waiting" || it.second == "waited" }
        assertEquals(listOf("waiting", "waited"), ev.map { it.second })
        assertEquals("mac", ev[0].third.first)
        assertEquals("phase=mid pos=1000 buffered=0 observed=96000", ev[0].third.second)
        assertEquals("8000 ms", ev[1].third.second)
        assertEquals(rev, s.get(id)!!.revision, "a wait is not a revision")
        assertTrue(pushes.isEmpty(), "no remote or receiver sees a wait: $pushes")
        assertNull(s.get(id)!!.waitingSince)
    }

    @Test fun `a stop while waiting writes waited abandoned and so does the next song`() = runBlocking {
        val s = service()
        val mac = device("mac")
        val id = s.onStart(mac, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onProgress(mac, "song-1", 0, paused = false)
        now += 2_000
        s.onProgress(mac, "song-1", 0, paused = false, waiting = true, waitDetail = "phase=start pos=0 buffered=0")
        now += 4_000
        s.onStop(mac, "song-1", 0)
        assertEquals("4000 ms abandoned", s.timeline(id).last { it.second == "waited" }.third.second)
        // The next song joins the same row; a wait that never ended before a report names another song is closed too.
        s.onStart(mac, "song-2", 0, kindHint = SessionKind.MUSIC)
        s.onProgress(mac, "song-2", 0, paused = false)
        now += 2_000
        s.onProgress(mac, "song-2", 0, paused = false, waiting = true, waitDetail = "phase=start pos=0 buffered=0")
        now += 1_500
        s.onProgress(mac, "song-3", 0, paused = false, sessionId = id)
        val ev = s.timeline(id).filter { it.second == "waiting" || it.second == "waited" }.map { it.second to it.third.second }
        assertEquals(listOf(
            "waiting" to "phase=start pos=0 buffered=0", "waited" to "4000 ms abandoned",
            "waiting" to "phase=start pos=0 buffered=0", "waited" to "1500 ms abandoned",
        ), ev)
        assertNull(s.get(id)!!.waitingSince)
    }

    @Test fun `a wait still open when the session ends is closed as abandoned`() = runBlocking {
        val s = service()
        val mac = device("mac")
        val id = s.onStart(mac, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onProgress(mac, "song-1", 0, paused = false)
        now += 2_000
        s.onProgress(mac, "song-1", 0, paused = false, waiting = true, waitDetail = "phase=mid pos=0 buffered=0")
        now += 7_000
        assertTrue(s.end(id, "stopped"))
        val tl = s.timeline(id).map { it.second }
        assertEquals(listOf("started", "waiting", "waited", "ended"), tl)
        assertEquals("7000 ms abandoned", s.timeline(id).first { it.second == "waited" }.third.second)
    }

    @Test fun `a pause ends a wait even when the report still says waiting`() = runBlocking {
        val s = service()
        val mac = device("mac")
        val id = s.onStart(mac, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onProgress(mac, "song-1", 0, paused = false)
        now += 2_000
        s.onProgress(mac, "song-1", 0, paused = false, waiting = true, waitDetail = "phase=mid pos=0 buffered=0")
        now += 1_000
        s.onProgress(mac, "song-1", 0, paused = true, waiting = true, pauseBy = "keyboard")
        assertEquals(listOf("waiting", "waited"), s.timeline(id).map { it.second }.filter { it.startsWith("wait") })
        assertEquals("1000 ms", s.timeline(id).first { it.second == "waited" }.third.second)
        assertNull(s.get(id)!!.waitingSince)
    }

    @Test fun `a wait detail is reduced to the safe alphabet and 120 characters`() = runBlocking {
        val s = service()
        val mac = device("mac")
        val id = s.onStart(mac, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onProgress(mac, "song-1", 0, paused = false)
        now += 2_000
        s.onProgress(mac, "song-1", 0, paused = false, waiting = true,
            waitDetail = "phase=mid why=<script>alert(1)</script>?token=abc/def;" + "x".repeat(200))
        val d = s.timeline(id).first { it.second == "waiting" }.third.second!!
        assertEquals(120, d.length)
        assertTrue(d.all { it.isLetterOrDigit() && it.code < 128 || it in "=._:() -" }, d)
        assertFalse("<" in d || "/" in d || ";" in d || "?" in d)
        assertNull(sanitizeTimelineDetail("   "))
        assertNull(sanitizeTimelineDetail(null))
    }

    @Test fun `a report that says nothing about waiting changes nothing as an older app`() = runBlocking {
        val s = service()
        val mac = device("mac")
        val id = s.onStart(mac, "song-1", 0, kindHint = SessionKind.MUSIC)
        repeat(5) { now += 10_000; s.onProgress(mac, "song-1", it * 10_000L, paused = false) }
        assertEquals(listOf("started"), s.timeline(id).map { it.second })
    }

    @Test fun `waiting reports write no playback_qoe row FR-6`() = runBlocking {
        val s = service()
        val mac = device("mac")
        s.onStart(mac, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onProgress(mac, "song-1", 0, paused = false)
        now += 2_000
        s.onProgress(mac, "song-1", 0, paused = false, waiting = true, waitDetail = "phase=start pos=0 buffered=0")
        now += 2_000
        s.onProgress(mac, "song-1", 0, paused = false, waiting = false)
        val qoe = PlaybackQoeStore(db)
        // `recentForDevice(…, 20)` is the whole input of the film ladder's measurement (`qoeMeasurementOf` → `takeOf`).
        assertTrue(qoe.recentForDevice("mac", 20).isEmpty())
        assertTrue(qoe.recent(50).isEmpty())
    }

    @Test fun `a pause carries what sent it as the detail of the paused event sanitised`() = runBlocking {
        val s = service()
        val mac = device("mac")
        val id = s.onStart(mac, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onProgress(mac, "song-1", 0, paused = false)
        s.onProgress(mac, "song-1", 5_000, paused = true, pauseBy = "now_playing_toggle")
        s.onProgress(mac, "song-1", 5_000, paused = true, pauseBy = "screen")   // a repeat report is not another pause
        s.onProgress(mac, "song-1", 5_000, paused = false)
        s.onProgress(mac, "song-1", 9_000, paused = true, pauseBy = "k/e;y")
        s.onProgress(mac, "song-1", 9_000, paused = false)
        s.onProgress(mac, "song-1", 9_000, paused = true)   // an older app: no source
        val paused = s.timeline(id).filter { it.second == "paused" }.map { it.third.second }
        assertEquals(listOf("now_playing_toggle", "k_e_y", null), paused)
        assertNull(s.timeline(id).first { it.second == "resumed" }.third.second)
    }

    @Test fun `a watchdog reap leaves the session paused and offline`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0)
        s.onProgress(phone, "film-1", 30_000, paused = false)
        s.onStop(phone, "film-1", 30_000)   // the watchdog's own forced stop, with the tracker's position
        s.onReaped(phone, "film-1")
        val r = s.get(id)!!
        assertTrue(r.live)
        assertTrue(r.offline)
        assertEquals(SessionState.PAUSED, r.state)
        assertEquals(30_000, r.positionMs)
        // A report from the place clears offline.
        s.onProgress(phone, "film-1", 30_000, paused = true)
        assertFalse(s.get(id)!!.offline)
    }

    /**
     * R372 — found live 2026-10-09 (evening, Mac): a failed play stayed *paused · offline* at 0:00 for hours.
     *
     * FR-R372-13 (amendment 2026-10-14) — the arm is kept, so DEB-919's one diagnostic signal still fires, but it is
     * now the **load that never reported** that carries it, not a position that reads 0. The watchdog's forced stop
     * runs first here, as it does on the real path.
     */
    @Test fun `a watchdog reap of a load that never reported ends it as failed`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0)
        pushes.clear()
        s.onStop(phone, "film-1", 0)
        s.onReaped(phone, "film-1")
        val r = s.get(id)!!
        assertFalse(r.live)
        assertEquals("failed", r.endReason)
        assertEquals(listOf<SessionChange>(SessionChange.List), pushes)
    }

    /** R372 — found live 2026-10-09 (evening): a report already on the wire when the app stopped undid the stop. */
    @Test fun `a paused report that lands after the stop keeps the hold and the session ends`() = runBlocking {
        val s = service()
        val phone = device("mac")
        val id = s.onStart(phone, "film-1", 0)
        s.onProgress(phone, "film-1", 60_000, paused = false)
        s.onStop(phone, "film-1", 61_000)
        now += 1_000
        s.onProgress(phone, "film-1", 61_000, paused = true)
        assertNotNull(s.get(id)!!.stopHoldUntil)
        now += 15_000; s.tick()
        assertEquals("stopped", s.get(id)!!.endReason)
    }

    @Test fun `a playing report after a stop still keeps the session`() = runBlocking {
        val s = service()
        val tv = device("living-tv", kind = "tv")
        val id = s.onStart(tv, "film-1", 0)
        s.onStop(tv, "film-1", 30_000)
        s.onProgress(tv, "film-1", 31_000, paused = false)
        now += 20_000; s.tick()
        assertTrue(s.get(id)!!.live)
    }

    /**
     * R372 (FR-R372-8, owner 2026-10-12) — the two windows, and they are no longer the same: a place that has gone
     * away keeps its session **10 min**, a pause on a place that is still there keeps it **4 h**. Both were 24 h, and
     * prod's `idle` had never once fired (DEB-758).
     */
    @Test fun `the 10 min offline sweep and the 4 h idle sweep`() = runBlocking {
        val s = service()
        val phone = device("pixel"); val tv = device("living-tv", kind = "tv")
        val off = s.onStart(phone, "film-1", 0)
        s.onProgress(phone, "film-1", 5_000, paused = false)
        s.onReaped(phone, "film-1")
        val paused = s.onStart(tv, "song-1", 0)
        s.onProgress(tv, "song-1", 1_000, paused = true)
        now += SESSION_OFFLINE_KEEP_MS - 1_000; s.tick()
        assertTrue(s.get(off)!!.live, "9 min 59 s of offline is not yet the 10 min")
        now += 2_000; s.tick()
        assertEquals("offline", s.get(off)!!.endReason)
        // The paused place is still there and still reporting: it keeps its own, longer window.
        assertTrue(s.get(paused)!!.live)
        now += SESSION_PAUSED_KEEP_MS - SESSION_OFFLINE_KEEP_MS - 2_000; s.tick()
        assertTrue(s.get(paused)!!.live, "4 h less a second is not yet the 4 h")
        now += 2_000; s.tick()
        assertEquals("idle", s.get(paused)!!.endReason)
    }

    /**
     * R372 (FR-R372-8) — the clock is the offline spell, never `updated_at`. Prod re-armed **27 of 46** offline rows
     * by reaping them again, and the longest lived **122 h 36 m** (DEB-758).
     */
    @Test fun `a second reap of an offline session writes no event and does not move its clock`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0)
        s.onProgress(phone, "film-1", 5_000, paused = false)
        s.onReaped(phone, "film-1")
        val spellStart = assertNotNull(s.get(id)!!.offlineSince)
        val rev = s.get(id)!!.revision
        pushes.clear()
        now += 5 * 60_000
        s.onReaped(phone, "film-1")
        assertEquals(spellStart, s.get(id)!!.offlineSince, "the clock is the spell's first offline, not this reap")
        assertEquals(rev, s.get(id)!!.revision, "a re-reap is not a change")
        assertEquals(1, s.timeline(id).count { it.second == "offline" }, "one offline event per spell")
        assertTrue(pushes.isEmpty())
        // It ends 10 min after the FIRST offline, so 5 min after the re-reap — not 10.
        now += 5 * 60_000 + 1_000; s.tick()
        assertEquals("offline", s.get(id)!!.endReason)
    }

    /** R372 (FR-R372-8, acceptance A3) — a row 5 min offline survives a restart with its clock intact. */
    @Test fun `a restart leaves an offline rows clock alone and hands back no tracker entry`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0)
        s.onProgress(phone, "film-1", 5_000, paused = false)
        s.onReaped(phone, "film-1")
        val spellStart = assertNotNull(s.get(id)!!.offlineSince)
        now += 5 * 60_000

        val restarted = service()
        // FR-R372-8 — a dead row is not handed back, so PlaybackService registers no tracker entry for it and the
        // watchdog cannot reap it again ~90 s later (prod's commonest re-arm).
        assertTrue(restarted.restore().none { it.id == id })
        assertEquals(spellStart, restarted.get(id)!!.offlineSince, "read back from the timeline's one offline event")
        assertFalse(restarted.get(id)!!.reconnecting)
        now += 5 * 60_000 - 1_000; restarted.tick()
        assertTrue(restarted.get(id)!!.live, "5 min before the restart and 5 min after is not yet the 10 min")
        now += 2_000; restarted.tick()
        assertEquals("offline", restarted.get(id)!!.endReason)
        assertEquals(1, restarted.timeline(id).count { it.second == "offline" }, "the restart writes no new offline")
    }

    /** R372 (FR-R372-8) — prod's third re-arm: a queue report bumped the row without even writing an event. */
    @Test fun `a queue report on an offline row does not extend its 10 min`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onProgress(phone, "song-1", 5_000, paused = false)
        s.onReaped(phone, "song-1")
        now += 9 * 60_000
        // A report that moves the queue's place is a change (it bumps the revision) — but not a new clock.
        s.onQueueReport(phone, dev.jellystructure.shared.tv.SessionQueueReport(sessionId = id, itemId = "song-1",
            queue = listOf("song-1", "song-2"), queueIndex = 1))
        assertTrue(s.get(id)!!.offline)
        now += 60_000 + 1_000; s.tick()
        assertEquals("offline", s.get(id)!!.endReason)
    }

    /**
     * R372 (FR-R372-8) — a report from the place clears `offline`: the row is paused-with-a-place on the 4 h window,
     * and a genuine later loss starts a new spell with its own 10 min.
     */
    @Test fun `a report clears offline onto the 4 h window and a later loss starts a new spell`() = runBlocking {
        val s = service()
        val tv = device("living-tv", kind = "tv")
        val id = s.onStart(tv, "film-1", 0)
        s.onProgress(tv, "film-1", 5_000, paused = false)
        s.onReaped(tv, "film-1")
        now += 60_000
        s.onProgress(tv, "film-1", 5_000, paused = true)
        assertFalse(s.get(id)!!.offline)
        assertNull(s.get(id)!!.offlineSince)
        now += SESSION_OFFLINE_KEEP_MS + 1_000; s.tick()
        assertTrue(s.get(id)!!.live, "the place reported: the 10 min is not the window it is on")

        s.onReaped(tv, "film-1")
        assertNotNull(s.get(id)!!.offlineSince)
        assertEquals(2, s.timeline(id).count { it.second == "offline" }, "a new spell writes its own offline")
        now += SESSION_OFFLINE_KEEP_MS + 1_000; s.tick()
        assertEquals("offline", s.get(id)!!.endReason)
    }

    @Test fun `a move keeps the session id stops the old place and starts the new one`() = runBlocking {
        val s = service()
        val stopped = mutableListOf<String>()
        s.stopPlace = { _, from -> stopped += from }
        val pixel = device("pixel"); val mac = device("mac")
        val id = s.onStart(pixel, "song-1", 0)
        s.onProgress(pixel, "song-1", 50_000, paused = false)
        val moving = s.beginMove(id, "mac", "Mac")!!
        assertEquals("Mac", moving.movingTo)
        assertEquals(id, s.onStart(mac, "song-1", moveStartMs(50_000)))
        val r = s.get(id)!!
        assertEquals("mac", r.targetId)
        assertEquals(48_000, r.positionMs)
        assertEquals(null, r.movingTo)
        assertEquals(listOf("pixel"), stopped)
        // The old place's late report starts nothing.
        s.onProgress(pixel, "song-1", 52_000, paused = false)
        assertEquals(1, s.all().count { it.live })
    }

    @Test fun `a move onto a device ends what else was live in its lane there`() = runBlocking {
        val s = service()
        s.stopPlace = { _, _ -> }
        val pixel = device("pixel"); val tv = device("tv")
        val stale = s.onStart(pixel, "film-1", 0)   // the phone's own copy, never ended (the app was reinstalled)
        val id = s.onStart(tv, "film-1", 150_000)
        s.beginMove(id, "pixel", "Pixel")!!
        assertEquals(id, s.onStart(pixel, "film-1", 148_000))
        assertEquals(false, s.get(stale)!!.live)
        // The next report from the phone lands on the moved session.
        s.onProgress(pixel, "film-1", 160_000, paused = false)
        assertEquals(160_000, s.get(id)!!.positionMs)
    }

    @Test fun `a move onto a speaker from its group takes that speaker's id and name and leaves the group's rooms`() = runBlocking {
        // Found on the Pixel 9 Pro (2026-10-05): Stue + Gæsteværelse, remove Stue. The receiver on Gæsteværelse came up
        // named after the group, and the row kept Stue's Cast device: Play on… listed Stue as busy, Gæsteværelse as free.
        val s = service()
        s.stopPlace = { _, _ -> }
        val phone = device("pixel")
        val stue = device("rx-stue", kind = "cast")
        s.onReceiverRedeemed(stue, "pixel", "c-stue", null)
        val id = s.onStart(stue, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.onMembersReport(phone, dev.jellystructure.shared.tv.SessionMembersReport("song-1",
            listOf(SessionRoom("c-stue", "Lounge"), SessionRoom("c-guest", "Guest room"))))
        assertEquals("Lounge + Guest room", placeName(s.get(id)!!))
        s.beginMove(id, "cast:c-guest", "Guest room")
        val guest = device("rx-guest", kind = "cast").copy(displayName = "Lounge + Guest room")
        s.onReceiverRedeemed(guest, "pixel", "c-guest", id)
        assertEquals(id, s.onStart(guest, "song-1", 40_000, kindHint = SessionKind.MUSIC))
        val r = s.get(id)!!
        assertEquals("rx-guest", r.targetId)
        assertEquals("c-guest", r.castDeviceId)
        assertEquals("Guest room", placeName(r))
        assertTrue(r.options.rooms.isEmpty(), "the old group's rooms stay behind")
        // The link holder's report of the new place's one room names it too.
        s.onMembersReport(phone, dev.jellystructure.shared.tv.SessionMembersReport("song-1", listOf(SessionRoom("c-guest", "Guest room"))))
        assertEquals("Guest room", placeName(s.get(id)!!))
    }

    @Test fun `a cast session keeps its Cast device and link holder across a restart`() = runBlocking {
        // Found on the Pixel 9 Pro (2026-10-05): after a backend deploy, Add a speaker said no phone nearby could reach it.
        val s = service()
        val speaker = device("rx-guest", kind = "cast")
        s.onReceiverRedeemed(speaker, "pixel", "c-guest", null)
        val id = s.onStart(speaker, "song-1", 0, kindHint = SessionKind.MUSIC)
        val after = service()
        after.restore()
        assertEquals("c-guest", after.get(id)!!.castDeviceId)
        assertEquals("pixel", after.castMinterOf("rx-guest"))
        assertEquals("c-guest", after.castDeviceOfReceiver("rx-guest"))
    }

    @Test fun `a move from a speaker to the phone clears the Cast device`() = runBlocking {
        val s = service()
        s.stopPlace = { _, _ -> }
        val phone = device("pixel")
        val stue = device("rx-stue", kind = "cast")
        s.onReceiverRedeemed(stue, "pixel", "c-stue", null)
        val id = s.onStart(stue, "song-1", 0, kindHint = SessionKind.MUSIC)
        s.beginMove(id, "pixel", "Pixel")
        assertEquals(id, s.onStart(phone, "song-1", 10_000, kindHint = SessionKind.MUSIC))
        assertNull(s.get(id)!!.castDeviceId)
    }

    @Test fun `a move with no report in 10 s fails and the old place carries on`() = runBlocking {
        val s = service()
        val pixel = device("pixel")
        val id = s.onStart(pixel, "song-1", 0)
        s.beginMove(id, "mac", "Mac")
        now += 10_001; s.tick()
        val r = s.get(id)!!
        assertEquals("Mac", r.moveFailed)
        assertEquals("pixel", r.targetId)
        assertTrue(r.live)
    }

    @Test fun `the move failure is said for 8 s then the place line comes back`() = runBlocking {
        val s = service()
        val id = s.onStart(device("pixel"), "song-1", 0)
        s.beginMove(id, "mac", "Mac")
        now += 10_001; s.tick()
        now += 7_000; s.tick()
        assertEquals("Mac", s.get(id)!!.moveFailed)
        now += 1_001; s.tick()
        assertNull(s.get(id)!!.moveFailed)
        assertTrue(s.get(id)!!.live)
    }

    @Test fun `every move starts 2 s back and never below 0`() {
        assertEquals(2_888_000, moveStartMs(2_890_000))
        assertEquals(0, moveStartMs(1_500))
    }

    @Test fun `an ended session stays listed for sixty seconds as ended`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val id = s.onStart(phone, "film-1", 0)
        assertTrue(s.end(id, "stopped"))
        now += 59_000; s.tick()
        assertEquals(SessionState.ENDED, s.get(id)?.state)
        pushes.clear()
        now += 2_000; s.tick()
        assertNull(s.get(id))
        assertEquals(listOf<SessionChange>(SessionChange.List), pushes)
    }

    @Test fun `every live session comes back reconnecting in its last state`() = runBlocking {
        val s = service()
        val phone = device("pixel"); val tv = device("living-tv", kind = "tv")
        val playing = s.onStart(phone, "song-1", 0)
        s.onProgress(phone, "song-1", 40_000, paused = false)
        val paused = s.onStart(tv, "film-1", 0)
        s.onProgress(tv, "film-1", 90_000, paused = true)
        val ended = s.onStart(device("ipad"), "film-2", 0)
        s.end(ended, "stopped")
        now += 120_000   // past the 60 s linger, so the ended row does not come back

        val restarted = service()
        val back = restarted.restore()
        assertEquals(setOf(playing, paused), back.map { it.id }.toSet())
        assertTrue(back.all { it.reconnecting })
        assertEquals(SessionState.PLAYING, restarted.get(playing)!!.state)
        assertEquals(SessionState.PAUSED, restarted.get(paused)!!.state)
        assertEquals(90_000, restarted.get(paused)!!.positionMs)
        assertTrue(restarted.isReconnecting("living-tv"))
    }

    @Test fun `shuffle and start over survive in options`() = runBlocking {
        val s = service()
        val tv = device("living-tv", kind = "tv")
        val plan = SessionPlan(startOverSeriesId = "series-1", durationMs = 1_400_000, shuffle = true, priorPositionMs = 300_000)
        val id = s.onStart(tv, "ep-3", 0, jellyfinPlaySessionId = "jf-play-9", plan = plan, directPlay = true)
        val restarted = service()
        val back = restarted.restore().single { it.id == id }
        assertEquals(plan, back.options.plan())
        assertEquals("jf-play-9", back.jellyfinPlaySessionId)
        assertTrue(back.options.directPlay)
    }

    @Test fun `a report clears reconnecting and pushes one state`() = runBlocking {
        val s = service()
        val tv = device("living-tv", kind = "tv")
        val id = s.onStart(tv, "film-1", 0)
        val restarted = service()
        restarted.restore()
        pushes.clear()
        restarted.onProgress(tv, "film-1", 12_000, paused = false)
        assertFalse(restarted.get(id)!!.reconnecting)
        assertEquals(listOf<SessionChange>(SessionChange.State(id)), pushes)
        assertTrue(restarted.timeline(id).any { it.second == "reconnected" })
    }

    @Test fun `a place silent after a restart is paused and offline not ended at 2 min and takes the 10 min`() = runBlocking {
        val s = service()
        val tv = device("living-tv", kind = "tv")
        val id = s.onStart(tv, "film-1", 0)
        s.onProgress(tv, "film-1", 50_000, paused = false)
        val restarted = service()
        restarted.restore()
        now += 119_000; restarted.tick()
        assertTrue(restarted.get(id)!!.reconnecting)
        now += 2_000; restarted.tick()
        val r = restarted.get(id)!!
        assertEquals(50_000, r.positionMs)
        assertTrue(r.live)
        assertTrue(r.offline)
        assertEquals(SessionState.PAUSED, r.state)
        // FR-R372-8 — this is the first `offline` of its spell, so the 10 min runs from here like any silent place.
        assertEquals(now, r.offlineSince)
        now += SESSION_OFFLINE_KEEP_MS + 1_000; restarted.tick()
        assertEquals("offline", restarted.get(id)!!.endReason)
    }

    @Test fun `the hourly tick drops events and ended sessions older than seven days`() = runBlocking {
        val s = service()
        val phone = device("pixel")
        val old = s.onStart(phone, "film-1", 0)
        s.end(old, "stopped")
        now += SESSION_KEEP_MS + 2 * 60 * 60_000L
        val live = s.onStart(phone, "film-2", 0)
        s.tick()
        assertTrue(s.timeline(old).isEmpty())
        assertTrue(s.timeline(live).isNotEmpty())
        assertTrue(s.get(live)!!.live)
    }

    @Test fun `the admin title of a device is the live session's`() = runBlocking {
        val s = service()
        val speaker = device("speaker-1", kind = "cast")
        s.onStart(speaker, "song-1", 0)
        assertEquals("Song song-1 · The Lanterns · Paper Harbour", s.titleOn("speaker-1"))
        assertNull(s.titleOn("nowhere"))
    }

    // ── DEB-7917 (FR-R372-16) — a screen on another account takes over the load it was sent ──

    @Test fun `a screen on another account joins the load it was sent and owns it`() = runBlocking {
        val s = service()
        val phone = device("phone-1", user = "u-anna", name = "Anna")
        val tv = device("stue-tv", user = "u-ben", name = "Ben", kind = "tv")
        val sent = s.createStarting(phone, "app", tv.deviceId, "Stue TV", SessionKind.FILM, listOf(SessionItem("film-1", "Night Train")), 0, 0, SessionOptions(), phone)
        assertNotNull(sent.loadDeadline)
        val id = s.onStart(tv, "film-1", 0)
        assertEquals(sent.id, id)
        val row = s.get(id)!!
        assertEquals("u-ben", row.ownerUserId)
        assertEquals("Ben", row.ownerName)
        assertEquals("phone-1", row.startedByDeviceId)
        assertNull(row.endedAt)
        assertNull(row.endedBy)
        assertEquals(1, s.all().count { it.live })
        assertTrue(s.all().none { it.endReason == "replaced" })
    }

    @Test fun `a screen on another account that reports a different item still replaces the load`() = runBlocking {
        val s = service()
        val phone = device("phone-1", user = "u-anna", name = "Anna")
        val tv = device("stue-tv", user = "u-ben", name = "Ben", kind = "tv")
        val sent = s.createStarting(phone, "app", tv.deviceId, "Stue TV", SessionKind.FILM, listOf(SessionItem("film-1", "Night Train")), 0, 0, SessionOptions(), phone)
        val id = s.onStart(tv, "film-2", 0)
        assertNotEquals(sent.id, id)
        assertEquals("replaced", s.get(sent.id)!!.endReason)
        assertEquals("Ben", s.get(sent.id)!!.endedBy)
    }

    @Test fun `a row with no load deadline on another account still replaces`() = runBlocking {
        val s = service()
        val phone = device("phone-1", user = "u-anna", name = "Anna")
        val tv = device("stue-tv", user = "u-ben", name = "Ben", kind = "tv")
        val first = s.onStart(tv, "film-1", 0)
        val other = device("stue-tv", user = "u-cat", name = "Cat", kind = "tv")
        val second = s.onStart(other, "film-1", 0)
        assertNotEquals(first, second)
        assertEquals("replaced", s.get(first)!!.endReason)
    }

    @Test fun `a move onto a screen of another account makes that account the owner and keeps the id`() = runBlocking {
        val s = service()
        val phone = device("phone-1", user = "u-anna", name = "Anna")
        val tv = device("stue-tv", user = "u-ben", name = "Ben", kind = "tv")
        val id = s.onStart(phone, "film-1", 0)
        s.beginMove(id, tv.deviceId, "Stue TV")
        assertEquals(id, s.onStart(tv, "film-1", 5_000))
        val row = s.get(id)!!
        assertEquals("u-ben", row.ownerUserId)
        assertEquals("Ben", row.ownerName)
        assertEquals("stue-tv", row.targetId)
        assertEquals(1, s.all().count { it.live })
    }

    @Test fun `startDecision joins a load for the reported item on another account and replaces otherwise`() {
        val base = SessionRec(
            id = "s1", ownerUserId = "u-anna", ownerName = "Anna", targetKind = "app", targetId = "tv", targetName = "TV", lane = "video",
            kind = SessionKind.FILM, itemId = "film-1", bookId = null, queue = listOf(SessionItem("film-1")), queueIndex = 0, positionMs = 0, positionAt = 0,
            state = SessionState.STARTING, options = SessionOptions(), revision = 1, startedByDeviceId = "phone", jellyfinPlaySessionId = null,
            offline = false, endReason = null, endedBy = null, createdAt = 0, updatedAt = 0, endedAt = null, loadDeadline = 10_000,
        )
        assertEquals(StartDecision.Join("s1"), startDecision(base, "u-ben", "film-1"))
        assertEquals(StartDecision.Replace("s1"), startDecision(base, "u-ben", "film-2"))
        assertEquals(StartDecision.Replace("s1"), startDecision(base, "u-ben"))
        assertEquals(StartDecision.Replace("s1"), startDecision(base.copy(loadDeadline = null), "u-ben", "film-1"))
        assertEquals(StartDecision.Replace("s1"), startDecision(base.copy(state = SessionState.PLAYING), "u-ben", "film-1"))
    }
}
