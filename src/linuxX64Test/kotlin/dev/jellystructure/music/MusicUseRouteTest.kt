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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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

    private class Mb(cfg: ConfigStore, private val answers: Boolean) : MusicBrainzClient(cfg) {
        val jp = Pressings.release("kw-rel-jp", Pressings.ELEVEN + "kw-r12", "2006-03-08", country = "JP").copy(releaseGroup = MbReleaseGroup("rg-kw", "Kite Weather"))
        override suspend fun release(mbid: String): MbRelease? = if (answers && mbid == "kw-rel-jp") jp else null
        override suspend fun releaseGroup(mbid: String): MbReleaseGroup? = if (answers) Pressings.group() else null
        override suspend fun releasesOf(releaseGroupMbid: String): List<MbRelease> = if (answers) listOf(jp) else emptyList()
        override suspend fun recording(mbid: String): MbRecording? = null
    }

    private fun app(answers: Boolean, block: suspend io.ktor.server.testing.ApplicationTestBuilder.(MusicStore) -> Unit) = testApplication {
        runCatching { platform.posix.remove("$base.db") }
        val store = MusicStore(createDatabase("$base.db"))
        runBlocking { store.replaceLibrary(EditionsFixture.library().rows()) }
        val cfg = ConfigStore("$base.toml").also { it.load() }
        val jf = JellyfinClient()
        val pipeline = MusicPipeline(
            scanner = MusicScanner(cfg, jf, store), store = store,
            matcher = MusicMatchService(store, Mb(cfg, answers), AcoustIdClient({ "" }), cfg, { null }),
            media = MusicMediaService(store, ArtworkDownloader(TmdbClient(cfg), Screengrabber()), cfg, jf, FanartTvClient { "" }),
        )
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            routing { route("/api") { musicRoutes(cfg, pipeline, CoroutineScope(Dispatchers.Default)) } }
        }
        block(store)
    }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.use(id: String, rg: String, release: String) =
        client.post("/api/music/album/$id/use") { contentType(ContentType.Application.Json); setBody("""{"release_group":"$rg","release":"$release"}""") }

    @Test
    fun use_answers_502_and_writes_nothing_when_musicbrainz_did_not_answer() = app(answers = false) { store ->
        val before = store.album("kw")!!
        assertEquals(HttpStatusCode.BadGateway, use("kw", "rg-x", "r-x").status)
        val after = store.album("kw")!!
        assertEquals(before.releaseGroupMbid, after.releaseGroupMbid)
        assertEquals(before.matchState, after.matchState)
        assertEquals(before.matchedAt, after.matchedAt)
    }

    @Test
    fun use_answers_404_for_an_album_not_in_the_store() = app(answers = true) {
        assertEquals(HttpStatusCode.NotFound, use("no-such-album", "rg-kw", "kw-rel-jp").status)
    }

    @Test
    fun use_answers_200_and_matches_the_album_when_musicbrainz_answers() = app(answers = true) { store ->
        assertEquals(HttpStatusCode.OK, use("kw", "rg-kw", "kw-rel-jp").status)
        val a = store.album("kw")!!
        assertEquals(MusicMatch.MATCHED, a.matchState)
        assertNotEquals(null, a.releaseGroupMbid)
    }
}
