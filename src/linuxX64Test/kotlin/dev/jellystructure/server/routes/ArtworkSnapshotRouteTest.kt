package dev.jellystructure.server.routes

import dev.jellystructure.auth.SessionData
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.filefix.FileFixShell
import dev.jellystructure.filefix.ShellResult
import dev.jellystructure.media.ArtworkSnapshots
import dev.jellystructure.media.FfmpegSnapshotTools
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.SnapshotDto
import dev.jellystructure.media.SnapshotTools
import dev.jellystructure.media.assetFilePath
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.math.abs
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10841 (DEB-10826; studio FR-2, FR-13.2; home-video spec A-3) — the studio's snapshot routes against a fake ffmpeg, so the rules around it
 * (the window, the spacing, the token store, the errors) are what is tested. The real cut is `StillPick` + `FetchCommands.frame`, which
 * auto-fetch's own tests (`ProductionMediaToolsFrameAtTest`) already hold.
 */
class ArtworkSnapshotRouteTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = "/tmp/jellystructure-test-10841-${getpid()}"
    private lateinit var db: JellystructureDb
    private lateinit var store: MediaStore
    private lateinit var configStore: ConfigStore
    private lateinit var tools: FakeTools
    private lateinit var snapshots: ArtworkSnapshots
    private var clock = 1_000_000L

    /** Durations by path; a path not in the map cannot be read. A frame is a text file `WxH`; [black] moments are refused when asked to be. */
    private class FakeTools : SnapshotTools {
        val durations = HashMap<String, Double>()
        val black = HashSet<Int>()
        var frame = "1920x1080"
        val cuts = ArrayList<Triple<String, Int, Boolean>>()
        /** Runs at the start of every cut, with the number of the cut (0-based); a test makes one never finish with `awaitCancellation()`. */
        var beforeCut: (suspend (Int) -> Unit)? = null
        override suspend fun duration(path: String) = durations[path]
        override suspend fun cut(path: String, atSec: Int, out: String, rejectBlack: Boolean): Boolean {
            beforeCut?.invoke(cuts.size)
            cuts += Triple(path, atSec, rejectBlack)
            if (rejectBlack && atSec in black) return false
            SystemFileSystem.sink(Path(out)).buffered().use { it.write(frame.encodeToByteArray()) }
            return true
        }
        override suspend fun imageSize(path: String): Pair<Int, Int>? {
            val text = runCatching { SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() }.decodeToString() }.getOrNull() ?: return null
            val m = Regex("""^(\d+)x(\d+)$""").find(text) ?: return 800 to 1200   // a real picture an upload brought
            return m.groupValues[1].toInt() to m.groupValues[2].toInt()
        }
        override suspend fun toJpeg(src: String, out: String): Boolean {
            SystemFileSystem.sink(Path(out)).buffered().use { it.write("800x1200".encodeToByteArray()) }
            return true
        }
        override suspend fun enlarge(src: String, out: String, factor: Double): Boolean {
            val (w, h) = imageSize(src)!!
            SystemFileSystem.sink(Path(out)).buffered().use { it.write("${(w * factor).toInt()}x${(h * factor).toInt()}".encodeToByteArray()) }
            return true
        }
    }

    @BeforeTest
    fun setUp() {
        SystemFileSystem.createDirectories(Path("$dir/lib/Film (2000)"))
        db = createDatabase("$dir/test.db")
        configStore = ConfigStore("$dir/config.toml")
        store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        tools = FakeTools()
        snapshots = ArtworkSnapshots("$dir/artwork-snapshots", tools, now = { clock }, random = Random(7))
        tools.durations["/m/film.mkv"] = 6000.0
        tools.durations["/m/home.mp4"] = 600.0
        for (e in 1..6) tools.durations["/m/show/e$e.mkv"] = 1500.0
        runBlocking {
            store.addOrUpdate(item("film-1", MediaKind.MOVIE, "/m/film.mkv"))
            store.addOrUpdate(item("film-gone", MediaKind.MOVIE, "/m/not-there.mkv"))
            store.addOrUpdate(item("home-1", MediaKind.HOME_VIDEO, "/m/home.mp4"))
            store.addOrUpdate(item("film-nofile", MediaKind.MOVIE, ""))
            store.addOrUpdate(item("show-1", MediaKind.TV_SHOW, "/m/show").copy(episodes = (1..6).map { ep(it) }))
            store.addOrUpdate(item("show-empty", MediaKind.TV_SHOW, "/m/empty"))
            store.addOrUpdate(item("film-art", MediaKind.MOVIE, "$dir/lib/Film (2000)/Film (2000).mkv"))
        }
    }

    @AfterTest
    fun tearDown() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun item(id: String, kind: MediaKind, path: String) = MediaItem(
        id = id, title = "Title $id", year = 2000, kind = kind, path = path, tmdbId = null, originalLanguage = "en",
        posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(),
    )

    private fun ep(n: Int) = Episode(filename = "e$n.mkv", path = "/m/show/e$n.mkv", seasonNumber = if (n <= 3) 1 else 2, episodeNumber = if (n <= 3) n else n - 3, tracks = emptyList(), issueCount = 0)

    private fun run(block: suspend io.ktor.client.HttpClient.() -> Unit) = testApplication {
        application {
            install(ContentNegotiation) { json(json) }
            intercept(ApplicationCallPipeline.Plugins) {
                call.attributes.put(SessionKey, SessionData("t", "u-root", "root", "jf", Long.MAX_VALUE))
            }
            routing { route("/api") { artworkSnapshotRoutes(store, snapshots) } }
        }
        client.block()
    }

    private suspend fun io.ktor.client.HttpClient.snap(id: String, body: String = """{"count":6}"""): HttpResponse =
        post("/api/media/$id/artwork/snapshots") { contentType(ContentType.Application.Json); setBody(body) }

    private fun HttpResponse.list(text: String): List<SnapshotDto> = json.decodeFromString(ListSerializer(SnapshotDto.serializer()), text)

    private suspend fun io.ktor.client.HttpClient.six(id: String, body: String = """{"count":6}"""): List<SnapshotDto> {
        val r = snap(id, body)
        assertEquals(HttpStatusCode.OK, r.status)
        return r.list(r.bodyAsText())
    }

    // DEB-11494 (FR-2.7) — a cut is interactive work with a ceiling: the request answers in time, never spins.
    private fun shortCeiling() { snapshots = ArtworkSnapshots("$dir/artwork-snapshots", tools, now = { clock }, random = Random(7), requestCeilingMs = 400) }

    @Test fun `cuts that never finish answer 502 with the slow-read line inside the ceiling`() {
        tools.beforeCut = { awaitCancellation() }
        shortCeiling()
        run {
            val t0 = TimeSource.Monotonic.markNow()
            val r = snap("film-1")
            assertEquals(HttpStatusCode.BadGateway, r.status)
            assertTrue(ArtworkSnapshots.SLOW_READ in r.bodyAsText(), r.bodyAsText())
            assertTrue(t0.elapsedNow() < 10.seconds, "answered in ${t0.elapsedNow()}")
            val one = snap("film-1", """{"at":90}""")
            assertEquals(HttpStatusCode.BadGateway, one.status)
            assertTrue(ArtworkSnapshots.SLOW_READ in one.bodyAsText(), one.bodyAsText())
        }
        assertTrue(SystemFileSystem.list(Path("$dir/artwork-snapshots")).isEmpty(), "a cancelled cut leaves no file behind")
    }

    @Test fun `a request out of time answers with the frames it has cut so far`() {
        tools.beforeCut = { n -> if (n >= 2) awaitCancellation() }
        shortCeiling()
        run {
            val frames = six("film-1")
            assertEquals(2, frames.size)
            for (f in frames) assertEquals(HttpStatusCode.OK, get("/api/media/film-1/artwork/snapshots/${f.token}").status)
        }
        assertEquals(2, SystemFileSystem.list(Path("$dir/artwork-snapshots")).size, "only the kept frames are on disk")
    }

    /** Records the command lines the studio hands the shell. */
    private class RecordingShell : FileFixShell {
        val commands = ArrayList<String>()
        override suspend fun run(cmd: String): ShellResult { commands += cmd; return ShellResult(0, "1920x1080") }
        override suspend fun runStoppable(cmd: String, marker: String, shouldStop: () -> Boolean): ShellResult? = run(cmd)
        override fun writeText(path: String, text: String) = true
        override fun exists(path: String) = true
        override fun remove(path: String) {}
        override fun stat(path: String): Pair<Long, Long>? = null
        override fun listDir(dir: String): List<String> = emptyList()
    }

    @Test fun `the studio's ffmpeg and ffprobe lines are best-effort IO with a 20 s ceiling and never idle`() = runBlocking {
        val shell = RecordingShell()
        val real = FfmpegSnapshotTools(shell)
        real.duration("/m/a'b.mkv")
        real.cut("/m/a'b.mkv", 90, "/tmp/x.jpg", rejectBlack = true)
        real.imageSize("/tmp/x.jpg")
        real.toJpeg("/tmp/x.png", "/tmp/x.jpg")
        real.enlarge("/tmp/x.jpg", "/tmp/y.jpg", 2.0)
        assertEquals(5, shell.commands.size)
        for (c in shell.commands) {
            assertTrue("ionice -c2 -n7" in c, c)
            assertFalse("ionice -c3" in c, c)
            assertTrue(c.startsWith("timeout -k 2 20 nice -n 19 "), c)
        }
    }

    @Test fun `six moments all inside the window and pairwise an eighth of it apart`() = run {
        val frames = six("film-1")
        assertEquals(6, frames.size)
        // 6000 s: window 600..5400 (first and last minute and 10 % clear), an eighth of it is 600 s.
        val moments = frames.map { it.at!! }.sorted()
        assertTrue(moments.all { it in 600..5400 }, "$moments")
        assertTrue(moments.zipWithNext().all { (a, b) -> b - a >= 600 }, "$moments")
        assertTrue(frames.all { it.width == 1920 && it.height == 1080 && it.episode == null })
        assertTrue(tools.cuts.all { it.third }, "the picked ones are cut with the black check")
    }

    @Test fun `a short video uses the middle 80 percent only`() = run {
        val frames = six("home-1")
        assertTrue(frames.all { it.at!! in 60..540 }, "${frames.map { it.at }}")
    }

    @Test fun `exclude is honoured and each press shows new moments`() = run {
        val first = six("film-1")
        val seen = first.map { it.at!! }
        val more = six("film-1", """{"count":6,"exclude":[${seen.joinToString(",")}]}""")
        assertEquals(6, more.size)
        val floor = 4800 / 64.0
        for (m in more) assertTrue(seen.none { abs(it - m.at!!) < floor }, "${m.at} is within $floor of $seen")
        val moments = more.map { it.at!! }.sorted()
        assertTrue(moments.zipWithNext().all { (a, b) -> b - a >= 600 }, "$moments")
        val again = six("film-1", """{"count":6,"exclude":[${(seen + moments).joinToString(",")}]}""")
        assertNotEquals(moments, again.map { it.at!! }.sorted())
    }

    @Test fun `a black frame is nudged to another moment`() = run {
        val first = six("film-1").map { it.at!! }
        tools.black += first[2]
        tools.cuts.clear()
        val second = six("film-1").map { it.at!! }
        assertFalse(first[2] in second)
        assertEquals(6, second.size)
    }

    @Test fun `at past the runtime is 400 and at inside it is cut as asked`() = run {
        val past = snap("film-1", """{"at":6001}""")
        assertEquals(HttpStatusCode.BadRequest, past.status)
        assertTrue("1:40:00" in past.bodyAsText(), past.bodyAsText())
        val ok = snap("film-1", """{"at":90}""")
        assertEquals(HttpStatusCode.OK, ok.status)
        assertEquals(90, ok.list(ok.bodyAsText()).single().at)
        assertEquals(HttpStatusCode.BadRequest, snap("film-1", """{"at":-1}""").status)
    }

    @Test fun `the admin's own moment is not refused for being dark`() = run {
        tools.black += 30
        val r = snap("film-1", """{"at":30}""")
        assertEquals(HttpStatusCode.OK, r.status)
        assertEquals(false, tools.cuts.last().third)
    }

    @Test fun `a file that cannot be read is 502 and no video file is 404`() = run {
        assertEquals(HttpStatusCode.BadGateway, snap("film-gone").status)
        assertEquals(HttpStatusCode.BadGateway, snap("film-gone", """{"at":10}""").status)
        assertEquals(HttpStatusCode.NotFound, snap("film-nofile").status)
        assertEquals(HttpStatusCode.NotFound, snap("show-empty").status)
        assertEquals(HttpStatusCode.NotFound, snap("nope").status)
    }

    @Test fun `a series' six come from more than one episode and a season poster keeps to its season`() = run {
        val frames = six("show-1")
        assertEquals(6, frames.size)
        assertEquals(6, frames.map { it.episode }.toSet().size, "six episodes, one frame each")
        val two = six("show-1", """{"count":6,"season":2}""")
        assertEquals(6, two.size)
        assertEquals(setOf("e4.mkv", "e5.mkv", "e6.mkv"), two.map { it.episode }.toSet())
        assertEquals(HttpStatusCode.BadRequest, snap("show-1", """{"at":60}""").status, "a moment in a series needs an episode")
        val moment = snap("show-1", """{"at":60,"episode":"e2.mkv"}""")
        assertEquals("e2.mkv", moment.list(moment.bodyAsText()).single().episode)
    }

    @Test fun `an unreadable episode is skipped and the rest still answer`() = run {
        for (e in 4..6) tools.durations.remove("/m/show/e$e.mkv")
        val frames = six("show-1")
        assertEquals(setOf("e1.mkv", "e2.mkv", "e3.mkv"), frames.map { it.episode }.toSet(), "fewer than asked is an answer")
        for (e in 1..3) tools.durations.remove("/m/show/e$e.mkv")
        assertEquals(HttpStatusCode.BadGateway, snap("show-1").status, "no episode can be read")
    }

    @Test fun `a series of ten episodes fills an unreadable one's share from another`() = run {
        runBlocking { store.addOrUpdate(item("show-10", MediaKind.TV_SHOW, "/m/ten").copy(episodes = (1..10).map { n -> ep(n).copy(filename = "t$n.mkv", path = "/m/ten/t$n.mkv", seasonNumber = 1, episodeNumber = n) })) }
        for (n in 1..10) tools.durations["/m/ten/t$n.mkv"] = 1500.0
        tools.durations.remove("/m/ten/t1.mkv")   // the spread starts on episode 1
        val frames = six("show-10")
        assertEquals(6, frames.size)
        assertEquals(6, frames.map { it.episode }.toSet().size)
        assertFalse("t1.mkv" in frames.map { it.episode })
    }

    @Test fun `home videos are cut like any film`() = run {
        assertEquals(6, six("home-1").size)
    }

    @Test fun `frames are written under the data directory and served no-store and gone after an hour`() = run {
        val f = six("film-1").first()
        val file = snapshots.fileOf(f.token)
        assertTrue(file.startsWith("$dir/artwork-snapshots/"))
        assertTrue(SystemFileSystem.exists(Path(file)))
        val got = get("/api/media/film-1/artwork/snapshots/${f.token}")
        assertEquals(HttpStatusCode.OK, got.status)
        assertEquals("no-store", got.headers[HttpHeaders.CacheControl])
        assertEquals(ContentType.Image.JPEG, got.contentType()?.withoutParameters())
        assertTrue(got.bodyAsBytes().isNotEmpty())
        assertEquals(HttpStatusCode.NotFound, get("/api/media/home-1/artwork/snapshots/${f.token}").status, "a token belongs to its item")
        assertEquals(HttpStatusCode.NotFound, get("/api/media/film-1/artwork/snapshots/..%2F..%2Fetc").status)
        clock += 3599
        assertEquals(HttpStatusCode.OK, get("/api/media/film-1/artwork/snapshots/${f.token}").status)
        clock += 1
        assertEquals(HttpStatusCode.NotFound, get("/api/media/film-1/artwork/snapshots/${f.token}").status)
        assertFalse(SystemFileSystem.exists(Path(file)), "the file is deleted with its token")
    }

    @Test fun `a sweep deletes every expired file and a save's discard deletes the item's`() = run {
        val a = six("film-1")
        clock += 1800
        val b = six("home-1")
        clock += 1800
        snapshots.sweep()
        assertTrue(a.none { SystemFileSystem.exists(Path(snapshots.fileOf(it.token))) })
        assertTrue(b.all { SystemFileSystem.exists(Path(snapshots.fileOf(it.token))) })
        snapshots.discard("home-1")
        assertTrue(b.none { SystemFileSystem.exists(Path(snapshots.fileOf(it.token))) })
    }

    @Test fun `the current poster is copied into a token and a missing one is 404`() = run {
        assertEquals(HttpStatusCode.NotFound, post("/api/media/film-art/artwork/snapshots/from") { contentType(ContentType.Application.Json); setBody("""{"asset":"poster"}""") }.status)
        assertEquals(HttpStatusCode.BadRequest, post("/api/media/film-art/artwork/snapshots/from") { contentType(ContentType.Application.Json); setBody("""{"asset":"logo"}""") }.status)
        val poster = assetFilePath(store.get("film-art")!!, "poster.jpg")
        SystemFileSystem.sink(Path(poster)).buffered().use { it.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)) }
        val r = post("/api/media/film-art/artwork/snapshots/from") { contentType(ContentType.Application.Json); setBody("""{"asset":"poster"}""") }
        assertEquals(HttpStatusCode.OK, r.status)
        val dto = json.decodeFromString(SnapshotDto.serializer(), r.bodyAsText())
        assertEquals("poster", dto.source)
        assertNull(dto.at)
        assertEquals(800 to 1200, dto.width to dto.height)
        assertEquals(HttpStatusCode.OK, get("/api/media/film-art/artwork/snapshots/${dto.token}").status)
    }

    private suspend fun io.ktor.client.HttpClient.upload(bytes: ByteArray) =
        post("/api/media/film-1/artwork/snapshots/from") {
            setBody(MultiPartFormDataContent(formData {
                append("file", bytes, Headers.build { append(HttpHeaders.ContentDisposition, "filename=\"p.bin\"") })
            }))
        }

    @Test fun `an upload is checked by its signature`() = run {
        assertEquals(HttpStatusCode.BadRequest, upload("<html>504 Gateway</html>".encodeToByteArray()).status)
        assertEquals(HttpStatusCode.BadRequest, upload("GIF89a....".encodeToByteArray()).status, "a GIF is not one of the three")
        val jpeg = upload(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 9))
        assertEquals(HttpStatusCode.OK, jpeg.status)
        assertEquals("upload", json.decodeFromString(SnapshotDto.serializer(), jpeg.bodyAsText()).source)
        val png = upload(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10))
        assertEquals(HttpStatusCode.OK, png.status, "a PNG is converted to the token's JPEG")
        val webp = upload("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".encodeToByteArray())
        assertEquals(HttpStatusCode.OK, webp.status)
    }

    private suspend fun io.ktor.client.HttpClient.enlarge(id: String, token: String, body: String) =
        post("/api/media/$id/artwork/snapshots/$token/enlarge") { contentType(ContentType.Application.Json); setBody(body) }

    @Test fun `Enlarge makes a new token labelled with its factor and where it came from`() = run {
        tools.frame = "800x600"   // under a poster's minimum in both sides
        val src = snapshots.cutSnapshots(store.get("film-1")!!, 1, emptyList(), 60, null, null).single()
        val r = enlarge("film-1", src.token, """{"factor":1.5,"target":"poster"}""")
        assertEquals(HttpStatusCode.OK, r.status)
        val big = json.decodeFromString(SnapshotDto.serializer(), r.bodyAsText())
        assertNotEquals(src.token, big.token)
        assertEquals(1200 to 900, big.width to big.height)
        assertEquals(1.5, big.enlarged?.factor)
        assertEquals(800 to 600, big.enlarged?.fromWidth to big.enlarged?.fromHeight)
        assertEquals(60, big.at)
        assertEquals(HttpStatusCode.OK, get("/api/media/film-1/artwork/snapshots/${src.token}").status, "the source token stays")
        val again = json.decodeFromString(SnapshotDto.serializer(), enlarge("film-1", big.token, """{"factor":2,"target":"poster"}""").bodyAsText())
        assertEquals(3.0, again.enlarged?.factor, "an enlarged picture keeps its first size in the label")
        assertEquals(800, again.enlarged?.fromWidth)
        assertEquals(2400 to 1800, again.width to again.height)
    }

    @Test fun `Enlarge is refused for a large picture and a bad factor and a gone token and a result past 8192`() = run {
        val src = snapshots.cutSnapshots(store.get("film-1")!!, 1, emptyList(), 60, null, null).single()
        assertEquals(HttpStatusCode.BadRequest, enlarge("film-1", src.token, """{"factor":3}""").status)
        assertEquals(HttpStatusCode.BadRequest, enlarge("film-1", src.token, """{"factor":2,"target":"backdrop"}""").status, "1920 x 1080 already meets a backdrop")
        assertEquals(HttpStatusCode.OK, enlarge("film-1", src.token, """{"factor":2}""").status, "with no target, below the poster's height is below")
        assertEquals(HttpStatusCode.NotFound, enlarge("film-1", "0".repeat(32), """{"factor":2}""").status)
        assertEquals(HttpStatusCode.NotFound, enlarge("home-1", src.token, """{"factor":2}""").status, "another item's token")
        tools.frame = "5000x1000"   // a wide strip: under a poster's height, but doubling it passes 8192
        val strip = snapshots.cutSnapshots(store.get("film-1")!!, 1, emptyList(), 70, null, null).single()
        val r = enlarge("film-1", strip.token, """{"factor":2,"target":"poster"}""")
        assertEquals(HttpStatusCode.BadRequest, r.status)
        assertTrue("8192" in r.bodyAsText(), r.bodyAsText())
    }

    @Test fun `nothing in an answer or a refusal names a path`() = run {
        val texts = listOf(snap("film-gone"), snap("film-1", """{"at":999999}""")).map { it.bodyAsText() }
        assertTrue(texts.none { "/m/" in it }, "$texts")
    }
}
