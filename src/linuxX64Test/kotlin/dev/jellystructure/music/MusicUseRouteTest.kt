package dev.jellystructure.music

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.MusicPipeline
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.server.routes.musicRoutes
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Phase 276 (FR-276-A7) — `POST /album/{id}/use` answers 404 for an unknown album and 502 when MusicBrainz did not answer. */
class MusicUseRouteTest {
    private val base = "/tmp/jellystructure-test-use-route-${getpid()}"
    @AfterTest fun tearDown() { listOf("$base.db", "$base.db-wal", "$base.db-shm", "$base.toml").forEach { runCatching { platform.posix.remove(it) } } }

    internal class Mb(cfg: ConfigStore, private val answers: Boolean, private val gate: CompletableDeferred<Unit>? = null) : MusicBrainzClient(cfg) {
        val artistCalls = mutableListOf<String>()
        override suspend fun artist(mbid: String): MbArtist? { artistCalls += mbid; gate?.await(); return MbArtist(id = mbid, name = "Harbour Lights") }
        val jp = Pressings.release("kw-rel-jp", Pressings.ELEVEN + "kw-r12", "2006-03-08", country = "JP").copy(releaseGroup = MbReleaseGroup("rg-kw", "Kite Weather"))
        val other = jp.copy(id = "kw-rel-b", releaseGroup = MbReleaseGroup("rg-b", "Kite Weather"))
        /** DEB-11023 — the read of this group waits for the test, like a MusicBrainz that answers one group slowly. */
        var holdGroup: Pair<String, CompletableDeferred<Unit>>? = null
        val groupReads = mutableListOf<String>()
        override suspend fun release(mbid: String): MbRelease? = if (!answers) null else when (mbid) { "kw-rel-jp" -> jp; "kw-rel-b" -> other; else -> null }
        override suspend fun releaseGroup(mbid: String): MbReleaseGroup? {
            groupReads += mbid
            holdGroup?.takeIf { it.first == mbid }?.second?.await()
            return groupOf(mbid)
        }
        private fun groupOf(mbid: String): MbReleaseGroup? =
            if (answers) Pressings.group().copy(id = if (mbid == "rg-b") "rg-b" else Pressings.group().id, artistCredit = listOf(MbArtistCredit("Harbour Lights", artist = MbArtistRef("mb-hl", "Harbour Lights")))) else null
        override suspend fun releasesOf(releaseGroupMbid: String): List<MbRelease> = if (answers) listOf(jp) else emptyList()
        override suspend fun recording(mbid: String): MbRecording? = null
        // The follow pass reads these too; left alone they are real HTTP calls (and the 1 req/s limiter), and a CI box without a network hangs on them.
        override suspend fun releaseWithRels(mbid: String): MbRelease? = null
        override suspend fun recordingRels(mbid: String): MbRecording? = null
        override suspend fun recordingCredit(mbid: String): MbRecording? = null
        override suspend fun releaseUrlRels(mbid: String): MbRelease? = null
    }

    private fun app(answers: Boolean, gate: CompletableDeferred<Unit>? = null, block: suspend io.ktor.server.testing.ApplicationTestBuilder.(MusicStore, MusicMatchService, Mb) -> Unit): Unit = testApplication {
        runCatching { platform.posix.remove("$base.db") }
        val store = MusicStore(createDatabase("$base.db"))
        runBlocking { store.replaceLibrary(EditionsFixture.library().rows()) }
        val cfg = ConfigStore("$base.toml").also { it.load() }
        val jf = JellyfinClient()
        val mb = Mb(cfg, answers, gate)
        val matcher = MusicMatchService(store, mb, AcoustIdClient({ "" }), cfg, { null })
        val pipeline = MusicPipeline(
            scanner = MusicScanner(cfg, jf, store), store = store,
            matcher = matcher,
            media = MusicMediaService(store, ArtworkDownloader(TmdbClient(cfg), Screengrabber()), cfg, jf, FanartTvClient { "" }),
        )
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            routing { route("/api") { musicRoutes(cfg, pipeline, CoroutineScope(Dispatchers.Default)) } }
        }
        block(store, matcher, mb)
    }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.use(id: String, rg: String, release: String): io.ktor.client.statement.HttpResponse =
        client.post("/api/music/album/$id/use") { contentType(ContentType.Application.Json); setBody("""{"release_group":"$rg","release":"$release"}""") }

    @Test
    fun use_answers_502_and_writes_nothing_when_musicbrainz_did_not_answer() = app(answers = false) { store, _, _ ->
        val before = store.album("kw")!!
        assertEquals(HttpStatusCode.BadGateway, use("kw", "rg-x", "r-x").status)
        val after = store.album("kw")!!
        assertEquals(before.releaseGroupMbid, after.releaseGroupMbid)
        assertEquals(before.matchState, after.matchState)
        assertEquals(before.matchedAt, after.matchedAt)
    }

    @Test
    fun use_answers_404_for_an_album_not_in_the_store() = app(answers = true) { _, _, _ ->
        assertEquals(HttpStatusCode.NotFound, use("no-such-album", "rg-kw", "kw-rel-jp").status)
    }

    @Test
    fun use_answers_200_and_matches_the_album_when_musicbrainz_answers() = app(answers = true) { store, _, _ ->
        assertEquals(HttpStatusCode.OK, use("kw", "rg-kw", "kw-rel-jp").status)
        val a = store.album("kw")!!
        assertEquals(MusicMatch.MATCHED, a.matchState)
        assertNotEquals(null, a.releaseGroupMbid)
    }

    /** FR-276-A8 — the reply comes once the match is stored; the artist lookup follows at the server, unprompted. */
    @Test
    fun use_replies_before_the_artist_is_matched_and_the_artist_follows_without_another_request() {
        val gate = CompletableDeferred<Unit>()
        app(answers = true, gate) { store, matcher, mb ->
            assertEquals(HttpStatusCode.OK, use("kw", "rg-kw", "kw-rel-jp").status)
            assertEquals(MusicMatch.MATCHED, store.album("kw")!!.matchState)
            waitFor("the artist lookup starting") { mb.artistCalls.isNotEmpty() }                // the pass has started and is held on the lookup
            assertNotEquals(MusicMatch.MATCHED, store.artist("hl")!!.matchState)
            gate.complete(Unit)
            waitFor("the artist matched") { store.artist("hl")!!.matchState == MusicMatch.MATCHED }
            assertEquals("mb-hl", store.artist("hl")!!.mbid)
            waitFor("the queue empty") { matcher.followQueued() == 0 }
        }
    }

    @Test
    fun two_saves_of_the_same_album_in_a_row_leave_one_queued_pass() {
        val gate = CompletableDeferred<Unit>()
        app(answers = true, gate) { _, matcher, mb ->
            assertEquals(HttpStatusCode.OK, use("kw", "rg-kw", "kw-rel-jp").status)
            waitFor("the artist lookup starting") { mb.artistCalls.isNotEmpty() }                // the first pass is running, held
            assertEquals(HttpStatusCode.OK, use("kw", "rg-kw", "kw-rel-jp").status)
            assertEquals(HttpStatusCode.OK, use("kw", "rg-kw", "kw-rel-jp").status)
            assertEquals(1, matcher.followQueued())                // the running pass plus ONE queued, not two
            gate.complete(Unit)
            waitFor("the queue empty") { matcher.followQueued() == 0 }
        }
    }

    /** DEB-11023 (FR-276-A8) — two picks in a row end on the last one, though the first pick's group reads slower. */
    @Test
    fun two_picks_in_a_row_end_on_the_last_even_when_the_first_reads_slower() = app(answers = true) { store, _, mb ->
        val slow = CompletableDeferred<Unit>()
        mb.holdGroup = "rg-kw" to slow
        coroutineScope {
            val first = async { use("kw", "rg-kw", "kw-rel-jp").status }
            waitFor("the first read starting") { mb.groupReads.isNotEmpty() }
            val second = async { use("kw", "rg-b", "kw-rel-b").status }
            withContext(Dispatchers.Default) { delay(400) }
            slow.complete(Unit)
            val statuses = first.await() to second.await()
            val ended = store.album("kw")!!.releaseGroupMbid
            assertEquals(
                HttpStatusCode.OK to HttpStatusCode.OK, statuses,
                "statuses first/second: $statuses; group now $ended; group reads in order ${mb.groupReads}",
            )
            assertEquals("rg-b", ended, "album ended on $ended; statuses $statuses; group reads in order ${mb.groupReads}")
        }
    }

    /**
     * DEB-11114 (FR-276-A8) — the follow pass of a first pick, still reading its group when a second pick is stored, writes nothing:
     * its editions belong to the group the album has left, and the album stays as the second save made it.
     */
    @Test
    fun a_follow_read_of_the_first_group_does_not_write_over_a_second_pick() = app(answers = true) { store, matcher, mb ->
        assertEquals(true, matcher.storeMatch("kw", "rg-kw", "kw-rel-jp", "manual", false))
        val slow = CompletableDeferred<Unit>()
        mb.holdGroup = "rg-kw" to slow
        coroutineScope {
            val read = async { matcher.readEditions("kw") }
            waitFor("the editions read starting") { mb.groupReads.count { it == "rg-kw" } >= 2 }
            assertEquals(true, matcher.storeMatch("kw", "rg-b", "kw-rel-b", "manual", false))
            slow.complete(Unit)
            read.await()
        }
        val a = store.album("kw")!!
        assertEquals("rg-b", a.releaseGroupMbid)
        assertEquals(null, a.relsReadAt, "the second save's album was written over by the first group's editions read")
    }

    /** testApplication runs on virtual time, and the follow worker is on Dispatchers.Default, so the wait must be real. */
    private suspend fun waitFor(what: String, cond: suspend () -> Boolean) {
        repeat(600) { if (cond()) return; withContext(Dispatchers.Default) { delay(50) } }
        assertEquals(true, cond(), "$what not reached in 30 s")
    }
}
