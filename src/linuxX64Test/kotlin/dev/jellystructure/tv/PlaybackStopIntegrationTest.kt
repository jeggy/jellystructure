package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.shared.tv.ClientCapabilities
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Phase 310 / 312 (FR-310-8, FR-312-6, 312 dev review item 7) — a play's stops, end to end in process: the real
 * [PlaybackService] and its writer on a temporary database, against a fake Jellyfin over the loopback that records
 * every `/Sessions/Playing/Stopped` and user-data write.
 *
 * - A stop lands once, at its place, followed by one user-data write (unwatched at that place).
 * - An abandoned start (the viewer's stop arrived while it was negotiating) re-sends the viewer's own stop, never one
 *   at its own start position (0 for a play from the beginning: the stray stop at 0 that wiped 24 places).
 * - A superseded start sends Jellyfin no stop at all, only releases the old encode.
 * - A stray stop at 0 landing after ours is undone by the read-back.
 */
class PlaybackStopIntegrationTest {
    private class FakeJellyfin {
        val lock = Mutex()
        val stops = mutableListOf<Pair<String, Long>>()        // item → PositionTicks / 10 000
        val userDataWrites = mutableListOf<Pair<String, String>>()
        val releases = mutableListOf<String>()
        val starts = mutableListOf<String>()                   // item → one per /Sessions/Playing
        val markedPlayed = mutableListOf<String>()
        var psidSeq = 0
        var position = mutableMapOf<String, Long>()             // item → ticks Jellyfin holds
        var played = mutableMapOf<String, Boolean>()
        var favorite = mutableMapOf<String, Boolean>()
        /** When set: this many ms after a user-data write for the item, a stray stop at 0 resets the place. */
        var strayStopAfterMs: Long? = null
    }

    private suspend fun waitFor(what: String, timeoutMs: Long = 15_000, check: suspend () -> Boolean) {
        if (runCatching { withTimeout(timeoutMs) { while (!check()) delay(25) } }.isFailure) fail("timed out waiting for: $what")
    }

    private val ticksRe = Regex("\"PositionTicks\":(\\d+)")
    private val posRe = Regex("\"PlaybackPositionTicks\":(\\d+)")

    private class Rig(val service: PlaybackService, val fake: FakeJellyfin, val scope: CoroutineScope, val stopServer: () -> Unit)

    private fun rig(name: String, block: suspend Rig.() -> Unit) = runBlocking {
        val run = "${getpid()}-$name"
        val fake = FakeJellyfin()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/Users/{id}") { call.respondText("{}", ContentType.Application.Json) }
                // DEB-3955 — the bulk user-data read setPlayed ends with.
                get("/Items") {
                    val ids = (call.request.queryParameters["Ids"] ?: call.request.queryParameters["ids"]).orEmpty().split(',').filter { it.isNotBlank() }
                    val snap = fake.lock.withLock { ids.associateWith { (fake.position[it] ?: 0L) to (fake.played[it] ?: false) } }
                    val favs = fake.lock.withLock { ids.associateWith { fake.favorite[it] ?: false } }
                    val rows = ids.joinToString(",") { id ->
                        val (pos, pl) = snap.getValue(id)
                        """{"Id":"$id","Type":"Episode","UserData":{"PlaybackPositionTicks":$pos,"Played":$pl,"IsFavorite":${favs.getValue(id)}}}"""
                    }
                    call.respondText("""{"Items":[$rows],"TotalRecordCount":${ids.size}}""", ContentType.Application.Json)
                }
                get("/Items/{id}") {
                    val id = call.parameters["id"]!!
                    val (pos, pl) = fake.lock.withLock { (fake.position[id] ?: 0L) to (fake.played[id] ?: false) }
                    call.respondText("""{"Id":"$id","Name":"Film $id","RunTimeTicks":${2 * 3_600_000L * 10_000},"UserData":{"PlaybackPositionTicks":$pos,"Played":$pl}}""", ContentType.Application.Json)
                }
                post("/Items/{id}/PlaybackInfo") {
                    val id = call.parameters["id"]!!
                    val psid = fake.lock.withLock { "psid-${++fake.psidSeq}" }
                    call.respondText("""{"MediaSources":[{"Id":"$id","Container":"mkv","SupportsDirectPlay":true}],"PlaySessionId":"$psid"}""", ContentType.Application.Json)
                }
                post("/Sessions/Playing") {
                    val body = call.receiveText()
                    Regex("\"ItemId\":\"([^\"]+)\"").find(body)?.groupValues?.get(1)?.let { id -> fake.lock.withLock { fake.starts += id } }
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/Sessions/Playing/Progress") { call.receiveText(); call.respond(HttpStatusCode.NoContent) }
                post("/Sessions/Playing/Stopped") {
                    val body = call.receiveText()
                    val id = Regex("\"ItemId\":\"([^\"]+)\"").find(body)!!.groupValues[1]
                    val ticks = ticksRe.find(body)!!.groupValues[1].toLong()
                    fake.lock.withLock { fake.stops += id to ticks / 10_000; fake.position[id] = ticks }
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/UserItems/{id}/UserData") {
                    val id = call.parameters["id"]!!
                    val body = call.receiveText()
                    val stray = fake.lock.withLock {
                        fake.userDataWrites += id to body
                        posRe.find(body)?.groupValues?.get(1)?.toLong()?.let { fake.position[id] = it }
                        if ("\"Played\":true" in body) fake.played[id] = true
                        if ("\"Played\":false" in body) fake.played[id] = false
                        fake.strayStopAfterMs.also { fake.strayStopAfterMs = null }
                    }
                    // The stray stop at 0 that 312 is about: it lands after ours and resets the place.
                    if (stray != null) scope.launch { delay(stray); fake.lock.withLock { fake.stops += id to 0L; fake.position[id] = 0L } }
                    call.respondText("{}", ContentType.Application.Json)
                }
                post("/UserPlayedItems/{id}") {
                    val id = call.parameters["id"]!!
                    fake.lock.withLock { fake.played[id] = true; fake.position[id] = 0L; fake.markedPlayed += id }
                    call.respondText("{}", ContentType.Application.Json)
                }
                post("/UserFavoriteItems/{id}") {
                    fake.lock.withLock { fake.favorite[call.parameters["id"]!!] = true }
                    call.respondText("{}", ContentType.Application.Json)
                }
                delete("/UserFavoriteItems/{id}") {
                    fake.lock.withLock { fake.favorite[call.parameters["id"]!!] = false }
                    call.respondText("{}", ContentType.Application.Json)
                }
                delete("/UserPlayedItems/{id}") {
                    val id = call.parameters["id"]!!
                    fake.lock.withLock { fake.played[id] = false }
                    call.respondText("{}", ContentType.Application.Json)
                }
                delete("/Videos/ActiveEncodings") {
                    fake.lock.withLock { fake.releases += call.request.queryParameters["playSessionId"].orEmpty() }
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/Sessions/Capabilities/Full") { call.respond(HttpStatusCode.NoContent) }
            }
        }.start(wait = false)
        val base = "http://127.0.0.1:${server.engine.resolvedConnectors().first().port}"
        val configStore = ConfigStore("/tmp/jellystructure-test-312-$run.toml")
        configStore.update(configStore.current.copy(apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "server-token-$run")))
        val db = createDatabase("/tmp/jellystructure-test-312-$run.db")
        val mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-312-$run-tags.json"), configStore)
        for (id in listOf("film-a", "film-b", "film-c", "film-d", "film-e")) mediaStore.addOrUpdate(MediaItem(
            id = id, title = id, year = 2026, kind = MediaKind.MOVIE, path = "/tmp/$id.mkv", tmdbId = null, imdbId = null,
            originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(), jellyfinId = id,
        ))
        val service = PlaybackService(mediaStore, JellyfinClient(), configStore, PlaybackQoeStore(db), PlaybackStartSampleStore(db), RaviloDeviceService(db),
            writerScope = scope, playbackOutbox = SqlPlaybackOutbox(db, { _, _ -> null }))
        try {
            Rig(service, fake, scope) { server.stop(100, 500) }.block()
        } finally {
            scope.cancel()
            server.stop(100, 500)
            platform.posix.unlink("/tmp/jellystructure-test-312-$run.db")
        }
    }

    private fun device(id: String) = DeviceData(
        deviceId = "$id-${getpid()}", deviceToken = "dt-$id", jellyfinUserId = "u-$id", jellyfinUsername = "viewer",
        jellyfinUserToken = "jt-$id", isAdmin = false,
    )

    @Test
    fun `a stop lands once at its place — then one user-data write`() = rig("once") {
        val tv = device("phone-once")
        service.startPlayback(tv, "film-a", ClientCapabilities())
        service.stopPlayback(tv, "film-a", 1_117_014L)
        waitFor("the stop and its user data land") { fake.lock.withLock { fake.userDataWrites.any { it.first == "film-a" } } }
        delay(4_000)   // past the read-back
        fake.lock.withLock {
            assertEquals(listOf("film-a" to 1_117_014L), fake.stops.filter { it.first == "film-a" }, "one stop, at the place")
            val w = fake.userDataWrites.filter { it.first == "film-a" }
            assertEquals(1, w.size, "one user-data write, no read-back correction needed: $w")
            assertTrue("\"Played\":false" in w.single().second && "\"PlaybackPositionTicks\":11170140000" in w.single().second, w.single().second)
        }
    }

    /** DEB-3955 (FR-230-7, FR-230-9) — a tick made in Ravilo is the cache's answer at once, with no cycle between. */
    @Test
    fun `a mark and a played write put their state in the playstate cache at once`() = rig("cache-mark") {
        val tv = device("phone-cache-mark")
        service.mark(tv, "film-a", true)
        assertEquals(true, PlaystateCache.get(tv.jellyfinUserId)["film-a"]?.played)
        assertEquals(0L, PlaystateCache.get(tv.jellyfinUserId)["film-a"]?.resumeMs)
        service.setPlayed(tv, "film-b", true, listOf("film-c", "film-d"))
        val cached = PlaystateCache.get(tv.jellyfinUserId)
        assertEquals(listOf(true, true), listOf("film-c", "film-d").map { cached[it]?.played })   // the parent row is Jellyfin's roll-up, not written here
        service.setPlayed(tv, "film-c", false, listOf("film-c"))
        assertEquals(false, PlaystateCache.get(tv.jellyfinUserId)["film-c"]?.played)
    }

    @Test
    fun `an abandoned start re-sends the viewer's own stop — never one at its start position`() = rig("abandon") {
        val tv = device("phone-abandon")
        // The viewer pressed Back at 500 s while the start was still negotiating: the stop arrives first.
        service.stopPlayback(tv, "film-b", 500_000L)
        service.startPlayback(tv, "film-b", ClientCapabilities())   // starts from 0 (nothing saved yet) and finds the stop
        waitFor("the stops land") { fake.lock.withLock { fake.stops.count { it.first == "film-b" } >= 1 } }
        delay(4_000)
        fake.lock.withLock {
            val stops = fake.stops.filter { it.first == "film-b" }.map { it.second }
            assertTrue(stops.isNotEmpty() && stops.all { it == 500_000L }, "every stop at the viewer's own place, none at 0: $stops")
            assertTrue(fake.releases.contains("psid-1"), "the abandoned start's encode was released: ${fake.releases}")
        }
    }

    @Test
    fun `a superseded start sends Jellyfin no stop — and releases the old encode only when the viewer stops`() = rig("supersede") {
        val tv = device("phone-supersede")
        service.startPlayback(tv, "film-c", ClientCapabilities())
        service.reportProgress(tv, "film-c", 30_000L, false)
        service.startPlayback(tv, "film-c", ClientCapabilities())   // the same play again (a retry, a return from the background)
        delay(500)
        fake.lock.withLock {
            assertTrue(fake.stops.none { it.first == "film-c" }, "no stop while the play goes on: ${fake.stops}")
            // DEB-3036 (FR-1): the replaced stream waits for the new one's first segment (or 60 s) — it is still there.
            assertTrue(fake.releases.isEmpty(), "the replaced stream is kept behind the new one: ${fake.releases}")
        }
        assertEquals(1, service.pendingReleaseCount())
        service.stopPlayback(tv, "film-c", 600_000L)
        waitFor("the real stop lands") { fake.lock.withLock { fake.stops.any { it.first == "film-c" } } }
        waitFor("both streams are released by the viewer's stop") { fake.lock.withLock { fake.releases.containsAll(listOf("psid-1", "psid-2")) } }
        assertEquals(0, service.pendingReleaseCount())
        fake.lock.withLock { assertEquals(listOf(600_000L), fake.stops.filter { it.first == "film-c" }.map { it.second }) }
    }

    @Test
    fun `a replaced stream is released when the new one's first segment is read or after the wait — whichever is first`() = rig("supersede-timing") {
        val tv = device("phone-supersede-timing")
        // First segment of the new stream: the encoder's hook is what the player's first read fires.
        service.startPlayback(tv, "film-c", ClientCapabilities())
        service.startPlayback(tv, "film-c", ClientCapabilities())
        delay(300)
        assertTrue(fake.lock.withLock { fake.releases.isEmpty() })
        service.encoder.onSegmentServed!!.invoke("psid-2")
        waitFor("the old stream is released behind the first segment") { fake.lock.withLock { fake.releases.contains("psid-1") } }

        // No segment ever read (a failed restream, a player that went elsewhere): released when the wait is up.
        service.supersedeReleaseDelayMs = 700
        service.startPlayback(tv, "film-c", ClientCapabilities())   // psid-3 replaces psid-2
        delay(300)
        assertTrue(fake.lock.withLock { !fake.releases.contains("psid-2") }, "kept inside the wait")
        waitFor("the old stream is released when the wait is up") { fake.lock.withLock { fake.releases.contains("psid-2") } }
        assertEquals(0, service.pendingReleaseCount())
    }

    /** DEB-6454 (FR-279-13) — one song played is one Jellyfin start. */
    @Test
    fun `two music starts for the same item with no stop between post one Jellyfin start and no stop`() = rig("music-join") {
        val tv = device("mac-music-join")
        service.startMusicPlayback(tv, "film-a", ClientCapabilities(), startPositionMs = null)
        service.startMusicPlayback(tv, "film-a", ClientCapabilities(), startPositionMs = 12_000L)   // the engine's reload, or FR-9's re-ask
        delay(500)
        fake.lock.withLock {
            assertEquals(listOf("film-a"), fake.starts, "one Jellyfin start for the one play: ${fake.starts}")
            assertTrue(fake.stops.none { it.first == "film-a" }, "and no stop: ${fake.stops}")
        }
        // The join still resolves a fresh PlaybackInfo and frees the replaced stream through the supersede path.
        assertEquals(1, service.pendingReleaseCount())
    }

    @Test
    fun `a music start then a stop then a start post two Jellyfin starts`() = rig("music-stop-between") {
        val tv = device("mac-music-stop")
        service.startMusicPlayback(tv, "film-b", ClientCapabilities(), startPositionMs = null)
        service.stopPlayback(tv, "film-b", 30_000L)
        service.startMusicPlayback(tv, "film-b", ClientCapabilities(), startPositionMs = null)
        fake.lock.withLock { assertEquals(listOf("film-b", "film-b"), fake.starts, "the viewer's own play again is a new play") }
    }

    @Test
    fun `a music start for another song is its own Jellyfin start`() = rig("music-next-song") {
        val tv = device("mac-music-next")
        service.startMusicPlayback(tv, "film-c", ClientCapabilities(), startPositionMs = null)
        service.startMusicPlayback(tv, "film-d", ClientCapabilities(), startPositionMs = null)
        fake.lock.withLock { assertEquals(listOf("film-c", "film-d"), fake.starts) }
    }

    @Test
    fun `a watchdog reap tells Jellyfin the play stopped but leaves the stream — the viewer's later stop releases it`() = rig("reap-keeps-stream") {
        val tv = device("phone-reap")
        service.startPlayback(tv, "film-e", ClientCapabilities())
        // A tab closed two seconds in (no report yet): the abrupt end past the grace is read as the place gone.
        service.stopWatchdogTick({ Long.MAX_VALUE }) { false }   // the socket ended abruptly after the play began
        waitFor("the reap's stop lands") { fake.lock.withLock { fake.stops.any { it.first == "film-e" } } }
        delay(500)
        assertTrue(fake.lock.withLock { fake.releases.isEmpty() }, "the reap released nothing: ${fake.lock.withLock { fake.releases }}")

        // The place was alive after all: its report brings the play back, and its own stop now frees the stream.
        service.reportProgress(tv, "film-e", 20_000L, false)
        service.stopPlayback(tv, "film-e", 25_000L)
        waitFor("the viewer's stop releases the stream the reap spared") { fake.lock.withLock { fake.releases.contains("psid-1") } }
    }

    @Test
    fun `a reap with a fresh report writes no stop`() = rig("reap-fresh-report") {
        val tv = device("phone-fresh")
        service.startPlayback(tv, "film-e", ClientCapabilities())
        service.reportProgress(tv, "film-e", 10_000L, false)
        service.stopWatchdogTick({ Long.MAX_VALUE }) { false }   // the socket test, abrupt override and all
        delay(700)
        fake.lock.withLock {
            assertTrue(fake.stops.none { it.first == "film-e" }, "no stop for a place that reported just now: ${fake.stops}")
            assertTrue(fake.releases.isEmpty(), "nothing released: ${fake.releases}")
        }
    }

    @Test
    fun `a stray stop at 0 after ours is undone by the read-back`() = rig("stray") {
        val tv = device("phone-stray")
        fake.lock.withLock { fake.strayStopAfterMs = 500L }
        service.startPlayback(tv, "film-d", ClientCapabilities())
        service.stopPlayback(tv, "film-d", 1_117_014L)
        waitFor("the read-back writes the place again") { fake.lock.withLock { fake.userDataWrites.count { it.first == "film-d" } >= 2 } }
        fake.lock.withLock {
            assertEquals(11_170_140_000L, fake.position["film-d"], "Jellyfin holds our place again")
            assertTrue(fake.stops.any { it == ("film-d" to 0L) }, "the stray stop did land")
        }
    }

    @Test
    fun `marking an item watched sends Jellyfin no stop at 0 — a played mark and a position write`() = rig("mark") {
        val tv = device("phone-mark")
        service.mark(tv, "film-e", watched = true)
        fake.lock.withLock {
            assertTrue(fake.stops.none { it.first == "film-e" }, "no /Sessions/Playing/Stopped for a watched mark: ${fake.stops}")
            assertEquals(listOf("film-e"), fake.markedPlayed, "one played mark")
            val w = fake.userDataWrites.filter { it.first == "film-e" }
            assertEquals(1, w.size, "one position write: $w")
            assertTrue("\"PlaybackPositionTicks\":0" in w.single().second && "\"Played\"" !in w.single().second, w.single().second)
        }
    }

    /** DEB-6307 (FR-230-7, FR-230-9) — a My List press is the cache's answer at once, and an older refresh read cannot undo it. */
    @Test
    fun `a favourite write is the playstate cache's answer at once and an older read cannot undo it`() = rig("cache-fav") {
        val tv = device("phone-cache-fav")
        val uid = tv.jellyfinUserId
        PlaystateCache.replaceForTest(uid, mapOf("film-a" to dev.jellystructure.shared.tv.CardPlayState(favorite = true)))
        assertEquals(false, service.setFavorite(tv, "film-a", false)?.favorite)
        assertEquals(false, PlaystateCache.get(uid)["film-a"]?.favorite)
        assertEquals(true, service.setFavorite(tv, "film-a", true)?.favorite)
        assertEquals(true, PlaystateCache.get(uid)["film-a"]?.favorite)
        service.setFavorite(tv, "film-a", false)
        // a refresh whose read began before the write, still carrying favorite=true: dropped for that id
        val stale = mapOf("film-a" to dev.jellystructure.shared.tv.CardPlayState(favorite = true))
        assertEquals(emptySet(), PlaystateCache.withoutPreMarkReads(uid, stale, began = 0L).keys)
        // a read that began after the write replaces it
        assertEquals(setOf("film-a"), PlaystateCache.withoutPreMarkReads(uid, stale, began = Long.MAX_VALUE).keys)
    }
}
