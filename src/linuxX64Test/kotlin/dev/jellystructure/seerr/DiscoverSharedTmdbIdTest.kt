package dev.jellystructure.seerr

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.SeerrConfig
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind as StoreKind
import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.DiscoverConfig
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.SeerrFeed
import dev.jellystructure.tv.RaviloConfigService
import dev.jellystructure.tv.TvEventBus
import io.ktor.http.ContentType
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-6566 (a-tag-filter-holds-on-every-ravilo-surface, *Every tile it does see plays*) — TMDB numbers a film and a
 * series separately, so one number can be both: the library holds a film and a series that share 500, and 600 is a film
 * held without a series of that number. An *Available* card carries the id of its own kind, never the other's, and a
 * series card for a number only a film holds reads as requestable.
 */
class DiscoverSharedTmdbIdTest {
    private val suffix = getpid()
    private val dbPath = "/tmp/jellystructure-test-discover-shared-tmdb-$suffix.db"
    private lateinit var service: SeerrDiscoverService
    private lateinit var seerrStub: io.ktor.server.engine.EmbeddedServer<*, *>

    private fun result(id: Int, type: String) = """{"id":$id,"mediaType":"$type","title":"T $id","name":"T $id"}"""

    private fun held(id: String, tmdb: Int, kind: StoreKind) = MediaItem(
        id = id, title = id, year = 2020, kind = kind, path = "/lib/$id", tmdbId = tmdb,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
        scannedAt = 0L, episodes = emptyList(), tags = emptyList(), jellyfinId = "jf-$id",
    )

    @BeforeTest fun setUp() {
        seerrStub = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/api/v1/search") {
                    val all = listOf(result(500, "movie"), result(500, "tv"), result(600, "movie"), result(600, "tv"))
                    call.respondText("""{"results":[${all.joinToString(",")}]}""", ContentType.Application.Json)
                }
                get("/api/v1/person/{id}/combined_credits") {
                    call.respondText("""{"cast":[${result(600, "movie")},${result(600, "tv")}],"crew":[]}""", ContentType.Application.Json)
                }
            }
        }.start(wait = false)
        val port = runBlocking { seerrStub.engine.resolvedConnectors().first().port }
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-discover-shared-tmdb-$suffix.toml")
        runBlocking { configStore.update(configStore.current.copy(seerr = SeerrConfig(enabled = true, url = "http://127.0.0.1:$port", apiKey = "k"))) }
        val mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-discover-shared-tmdb-$suffix-tags.json"), configStore)
        runBlocking {
            mediaStore.addOrUpdate(held("film-500", 500, StoreKind.MOVIE))
            mediaStore.addOrUpdate(held("series-500", 500, StoreKind.TV_SHOW))
            mediaStore.addOrUpdate(held("film-600", 600, StoreKind.MOVIE))
        }
        val configService = RaviloConfigService(db, TvEventBus(CoroutineScope(SupervisorJob())))
        configService.save("u1", RaviloConfig(discover = DiscoverConfig(enabled = true, feeds = listOf(SeerrFeed(id = "f", name = "Popular")))))
        service = SeerrDiscoverService(configStore, SeerrClient(), configService, mediaStore)
    }

    @AfterTest fun tearDown() {
        runCatching { seerrStub.stop(100, 500) }
        dev.jellystructure.db.closeLastDatabaseForTests()
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") }
    }

    private fun device() = DeviceData("d", "tok", "u1", "viewer", "", isAdmin = false, kind = "phone")

    @Test fun `a series card and a film card that share a number each carry their own id`() = runBlocking<Unit> {
        val found = service.search("x", device())!!
        fun acq(id: Int, kind: MediaKind) = found.first { it.entry.tmdbId == id && it.entry.mediaKind == kind }.acquisition
        assertEquals("jf-film-500", acq(500, MediaKind.MOVIE).itemId)
        assertEquals("jf-series-500", acq(500, MediaKind.SERIES).itemId)
        assertEquals(AcquisitionStatus.AVAILABLE, acq(500, MediaKind.SERIES).status)
    }

    @Test fun `a series card for a number only a film holds is requestable rather than available`() = runBlocking<Unit> {
        val found = service.search("x", device())!!
        val series = found.first { it.entry.tmdbId == 600 && it.entry.mediaKind == MediaKind.SERIES }.acquisition
        assertNull(series.itemId)
        assertEquals(AcquisitionStatus.NOT_REQUESTED, series.status)
        assertEquals("jf-film-600", found.first { it.entry.tmdbId == 600 && it.entry.mediaKind == MediaKind.MOVIE }.acquisition.itemId)
    }

    @Test fun `the person overflow lists the series whose number only a film holds`() = runBlocking<Unit> {
        val overflow = service.getPersonOverflow(7, device())
        assertEquals(listOf(600 to MediaKind.SERIES), overflow.map { it.entry.tmdbId to it.entry.mediaKind })
    }
}
