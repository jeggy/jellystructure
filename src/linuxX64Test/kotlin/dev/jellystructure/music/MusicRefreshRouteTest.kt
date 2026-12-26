package dev.jellystructure.music

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.MusicPipeline
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicCandidate
import dev.jellystructure.model.MusicCredit
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicRefreshDto
import dev.jellystructure.model.MusicTrack
import dev.jellystructure.server.routes.musicRoutes
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** FR-276-A2/A3 — `POST /api/music/album/{id}/refresh`, in-process, against a fake MusicBrainz whose answer can go away. */
class MusicRefreshRouteTest {
    private val base = "/tmp/jellystructure-test-refresh-route-${getpid()}"
    private val json = Json { ignoreUnknownKeys = true }
    @AfterTest fun tearDown() { listOf("$base.db", "$base.db-wal", "$base.db-shm", "$base.toml").forEach { runCatching { platform.posix.remove(it) } } }

    private fun release(id: String, vararg lengthsSec: Int) = MbRelease(
        id = id, title = "Salt", status = "Official",
        media = listOf(MbMedium(position = 1, format = "CD", trackCount = lengthsSec.size, tracks = lengthsSec.mapIndexed { i, s ->
            MbTrack(id = "$id-t${i + 1}", position = i + 1, title = "Song ${i + 1}", length = s * 1000L, recording = MbRecording(id = "$id-rec${i + 1}", title = "Song ${i + 1}", length = s * 1000L))
        })),
    )

    private inner class Mb(cfg: ConfigStore, var down: Boolean = false) : MusicBrainzClient(cfg) {
        val evicted = mutableListOf<String>()
        override suspend fun evictReleaseGroup(releaseGroupMbid: String) { evicted += releaseGroupMbid }
        override suspend fun releaseGroup(mbid: String) = if (down) null else MbReleaseGroup(mbid, "Salt", null, "Album")
        override suspend fun releasesOf(releaseGroupMbid: String) = if (down) null else listOf(release("r-other", 100, 100), release("r-good", 200, 210))
    }

    private fun track(id: String, pos: Int, sec: Int) = MusicTrack(id = id, albumId = "alb", libraryId = "lib", title = "Song $pos", position = pos, disc = 1,
        durationMs = sec * 1000L, artists = listOf(MusicCredit("ja1", "Harbour Lights")), path = "/music/$id.mp3")

    private fun app(down: Boolean = false, block: suspend io.ktor.server.testing.ApplicationTestBuilder.(MusicStore, Mb) -> Unit) = testApplication {
        runCatching { platform.posix.remove("$base.db") }
        val store = MusicStore(createDatabase("$base.db"))
        val stale = MusicCandidate("rg1", "Salt", "Harbour Lights", score = 90, agreeing = 0, total = 2)
        val album = MusicAlbum(id = "alb", libraryId = "lib", title = "Salt", albumArtists = listOf(MusicCredit("ja1", "Harbour Lights")), trackCount = 2,
            matchState = MusicMatch.UNMATCHED, candidates = listOf(stale, stale.copy(releaseGroupMbid = "rg2")))
        runBlocking { store.replaceLibrary(MusicLibraryRows("lib", emptyList(), listOf(album), listOf(track("t1", 1, 200), track("t2", 2, 210)))) }
        val cfg = ConfigStore("$base.toml").also { it.load() }
        val jf = JellyfinClient()
        val mb = Mb(cfg, down)
        val pipeline = MusicPipeline(
            scanner = MusicScanner(cfg, jf, store), store = store,
            matcher = MusicMatchService(store, mb, AcoustIdClient({ "" }), cfg, { null }),
            media = MusicMediaService(store, ArtworkDownloader(TmdbClient(cfg), Screengrabber()), cfg, jf, FanartTvClient { "" }),
        )
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            routing { route("/api") { musicRoutes(cfg, pipeline, CoroutineScope(Dispatchers.Default)) } }
        }
        block(store, mb)
    }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.refresh(id: String, body: String) =
        client.post("/api/music/album/$id/refresh") { contentType(ContentType.Application.Json); setBody(body) }

    @Test
    fun refresh_answers_the_rescored_candidate_and_replaces_the_stored_one() = app { store, mb ->
        val r = refresh("alb", """{"release_group":"rg1"}""")
        assertEquals(HttpStatusCode.OK, r.status)
        val dto = json.decodeFromString(MusicRefreshDto.serializer(), r.bodyAsText())
        assertEquals(listOf("rg1"), mb.evicted)
        assertEquals(2, dto.candidate.candidate.agreeing); assertTrue(dto.candidate.usable)
        assertEquals("r-good", dto.candidate.candidate.bestRelease?.mbid)
        assertEquals(listOf("r-good", "r-other"), dto.releases.map { it.mbid })
        assertEquals(listOf(2, 0), store.album("alb")!!.candidates.map { it.agreeing })
    }

    @Test
    fun refresh_answers_502_when_musicbrainz_does_not_and_keeps_the_stored_candidates() = app(down = true) { store, _ ->
        val before = store.album("alb")
        assertEquals(HttpStatusCode.BadGateway, refresh("alb", """{"release_group":"rg1"}""").status)
        assertEquals(before, store.album("alb"))
    }

    @Test
    fun refresh_for_an_unknown_album_is_404_and_a_blank_group_is_400() = app { _, _ ->
        assertEquals(HttpStatusCode.NotFound, refresh("nope", """{"release_group":"rg1"}""").status)
        assertEquals(HttpStatusCode.BadRequest, refresh("alb", """{"release_group":""}""").status)
    }
}
