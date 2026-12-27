package dev.jellystructure.server.routes

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionData
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.media.ArtworkAdminWrites
import dev.jellystructure.media.ArtworkStyleStore
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.ArtworkSnapshots
import dev.jellystructure.media.ArtworkVault
import dev.jellystructure.media.DirtyItemStore
import dev.jellystructure.media.FingerprintService
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.LogoDownloader
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaJobQueue
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.RealtimeIngestService
import dev.jellystructure.media.ScanTracker
import dev.jellystructure.media.Scanner
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.media.SnapshotTools
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.tmdb.TmdbClient
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
import dev.jellystructure.tv.RaviloConfigService
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.uri
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json

/**
 * DEB-10842 — the real `mediaRoutes` and `artworkStudioRoutes` against a fake Jellyfin that records every request it is sent, a fake
 * ffmpeg for the snapshot store, and a real [ArtworkVault] under [dir]. Shared by `ArtworkStudioRouteTest` and `HomeVideoPipelineTest`.
 */
class ArtworkStudioHarness(val dir: String) {
    val calls = kotlin.concurrent.AtomicReference<List<String>>(emptyList())
    private fun record(line: String) { while (true) { val cur = calls.value; if (calls.compareAndSet(cur, cur + line)) return } }
    val refreshes get() = calls.value.filter { "/Refresh" in it }

    private val fake = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            post("/Items/{id}/Refresh") {
                record("POST /Items/${call.parameters["id"]}/Refresh?${call.request.uri.substringAfter('?', "")}")
                call.respondText("", status = HttpStatusCode.NoContent)
            }
        }
    }.start(wait = false)
    private val jellyfinUrl = "http://127.0.0.1:${runBlocking { fake.engine.resolvedConnectors().first().port }}"

    /** A frame is a text file `WxH`; an upload the store was given is a real picture of any size. */
    class FakeTools : SnapshotTools {
        override suspend fun duration(path: String): Double? = 600.0
        override suspend fun cut(path: String, atSec: Int, out: String, rejectBlack: Boolean): Boolean {
            SystemFileSystem.sink(Path(out)).buffered().use { it.write(JPEG_1.copyOf()) }
            return true
        }
        override suspend fun imageSize(path: String): Pair<Int, Int>? = 800 to 1200
        override suspend fun toJpeg(src: String, out: String): Boolean = true
        override suspend fun enlarge(src: String, out: String, factor: Double): Boolean = true
    }

    private lateinit var scope: CoroutineScope
    lateinit var db: JellystructureDb
    lateinit var store: MediaStore
    lateinit var history: MediaHistory
    lateinit var artwork: ArtworkDownloader
    lateinit var vault: ArtworkVault
    lateinit var snapshots: ArtworkSnapshots
    lateinit var writes: ArtworkAdminWrites
    lateinit var missing: dev.jellystructure.media.ArtworkMissing
    lateinit var configStore: ConfigStore
    var clock = 1_700_000_000_000L

    fun open() {
        SystemFileSystem.createDirectories(Path("$dir/lib/Film (2000)"))
        SystemFileSystem.createDirectories(Path("$dir/lib/Show (2020)"))
        SystemFileSystem.createDirectories(Path("$dir/lib/Home"))
        scope = CoroutineScope(Dispatchers.Default)
    }

    fun close() {
        fake.stop(0, 0)
        scope.cancel()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    fun film(id: String = "film", jellyfinId: String? = "jf-film", folder: String = "Film (2000)"): MediaItem {
        SystemFileSystem.createDirectories(Path("$dir/lib/$folder"))
        return item(id, MediaKind.MOVIE, "$dir/lib/$folder/$folder.mkv", jellyfinId)
    }
    fun show(id: String = "show", jellyfinId: String? = "jf-show") = item(id, MediaKind.TV_SHOW, "$dir/lib/Show (2020)", jellyfinId)
        .copy(episodes = listOf(Episode(filename = "e1.mkv", path = "$dir/lib/Show (2020)/e1.mkv", seasonNumber = 1, episodeNumber = 1, tracks = emptyList(), issueCount = 0)))
    fun home(id: String = "home", jellyfinId: String? = "jf-home") = item(id, MediaKind.HOME_VIDEO, "$dir/lib/Home/Holiday.mp4", jellyfinId)

    private fun item(id: String, kind: MediaKind, path: String, jellyfinId: String?) = MediaItem(
        id = id, title = "Title $id", year = 2000, kind = kind, path = path, tmdbId = null, originalLanguage = "en",
        posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, jellyfinId = jellyfinId, tracks = emptyList(),
    )

    /** Runs [block] against the routes; [items] are stored first. */
    fun app(items: List<MediaItem>, block: suspend ApplicationTestBuilder.(HttpClient) -> Unit) = testApplication {
        db = createDatabase("$dir/test.db")
        configStore = ConfigStore("$dir/config.toml")
        configStore.update(configStore.current.copy(apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = jellyfinUrl, jellyfinToken = "tok")))
        val jellyfin = JellyfinClient()
        store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        history = MediaHistory(db)
        val broadcaster = WsBroadcaster()
        val seeding = SeedingGuard(SeedingSnapshot(configStore, QBittorrentClient()))
        val tmdb = TmdbClient(configStore)
        artwork = ArtworkDownloader(tmdb, Screengrabber())
        val segments = MediaSegmentStore(db)
        val queue = MediaJobQueue(db, store, broadcaster, jellyfin, configStore, history, seeding, null, scope, stepRuns = dev.jellystructure.media.StepRunStore(db))
        val scanner = Scanner(configStore, tmdb, jellyfin, JsTagStore("$dir/tags2.json"), store = store)
        val imdb = dev.jellystructure.imdb.ImdbClient(dir)
        val dirty = DirtyItemStore(db)
        val ingest = RealtimeIngestService(scanner, store, jellyfin, configStore, artwork, scope, broadcaster, history, null, null, imdb, queue, db, segments, dirty)
        vault = ArtworkVault("$dir/data") { clock++ }
        snapshots = ArtworkSnapshots("$dir/data/artwork-snapshots", FakeTools())
        writes = ArtworkAdminWrites(store, artwork, jellyfin, configStore, vault)
        missing = dev.jellystructure.media.ArtworkMissing(artwork)
        runBlocking { items.forEach { store.addOrUpdate(it) } }
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults = true }) }
            intercept(ApplicationCallPipeline.Plugins) {
                call.attributes.put(SessionKey, SessionData("t", "u-root", "root", "jf", Long.MAX_VALUE))
            }
            routing {
                route("/api") {
                    mediaRoutes(
                        store, scanner, artwork, tmdb, scope, ScanTracker(db), broadcaster, jellyfin, configStore, history,
                        Dispatchers.Default, seeding, SeedingSnapshot(configStore, QBittorrentClient()), RaviloConfigService(db),
                        LogoDownloader(dir, tmdb), mediaJobQueue = queue, imdbClient = imdb, fingerprintService = FingerprintService(dir),
                        mediaSegmentStore = segments, realtimeIngest = ingest, dirtyItemStore = dirty, artworkWrites = writes,
                    )
                    artworkSnapshotRoutes(store, snapshots)
                    artworkStudioRoutes(store, artwork, writes, snapshots, history)
                    artworkStyleRoutes(ArtworkStyleStore(db))   // DEB-10843
                    artworkMissingRoutes(store, missing)   // DEB-10843
                }
            }
        }
        block(client)
    }

    fun read(path: String): ByteArray? = runCatching { if (SystemFileSystem.exists(Path(path))) SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() } else null }.getOrNull()
    fun exists(path: String) = SystemFileSystem.exists(Path(path))

    suspend fun HttpClient.studio(id: String, target: String, bytes: ByteArray, recipe: String? = """{"layers":[]}"""): HttpResponse =
        post("/api/media/$id/artwork/studio") {
            setBody(MultiPartFormDataContent(formData {
                append("target", target)
                if (recipe != null) append("recipe", recipe)
                append("file", bytes, Headers.build {
                    append(HttpHeaders.ContentType, if (target == "clearlogo") "image/png" else "image/jpeg")
                    append(HttpHeaders.ContentDisposition, "filename=\"studio\"")
                })
            }))
        }

    suspend fun HttpClient.upload(id: String, type: String, bytes: ByteArray): HttpResponse =
        post("/api/media/$id/artwork/upload") {
            setBody(MultiPartFormDataContent(formData {
                append("type", type)
                append("file", bytes, Headers.build {
                    append(HttpHeaders.ContentType, "image/jpeg")
                    append(HttpHeaders.ContentDisposition, "filename=\"x\"")
                })
            }))
        }

    companion object {
        /** A JPEG by its signature, made unique by [n]. */
        fun jpeg(n: Int) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), n.toByte(), (n shr 8).toByte(), 1, 2, 3)
        fun png(n: Int) = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A, n.toByte())
        val JPEG_1 = jpeg(1)
    }
}
