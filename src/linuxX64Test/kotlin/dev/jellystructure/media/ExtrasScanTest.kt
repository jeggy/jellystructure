package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinItem
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.MediaExtra
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import platform.posix.getpid
import kotlin.concurrent.AtomicInt
import kotlin.concurrent.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11501 (a-title-shows-its-extras FR-1, FR-2, FR-5; Acceptance 1) — a stand-in Jellyfin answers `SpecialFeatures`, `LocalTrailers` and
 * `Seasons`; the scan keeps exactly what it resolved, in FR-5's order, and a failed read keeps what was stored. Stand-in names only (the repository is public).
 */
class ExtrasScanTest {
    private val dir = "/tmp/jellystructure-test-extras-scan-${getpid()}"

    /** Per Jellyfin id: the `SpecialFeatures` and `LocalTrailers` bodies, or "503". */
    private val features = AtomicReference(mapOf<String, String>())
    private val trailers = AtomicReference(mapOf<String, String>())
    private val usersHits = AtomicInt(0)
    private val usersDown = AtomicReference(false)
    private val seasons = AtomicReference("""{"Items":[]}""")
    private fun set(ref: AtomicReference<Map<String, String>>, id: String, body: String) { while (true) { val b = ref.value; if (ref.compareAndSet(b, b + (id to body))) return } }

    private val jellyfin = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("/Users") {
                usersHits.incrementAndGet()
                if (usersDown.value) call.respondText("not mocked", status = HttpStatusCode.NotFound)
                else call.respondText("""[{"Id":"u-admin","Name":"admin","Policy":{"IsAdministrator":true}}]""", ContentType.Application.Json)
            }
            get("/Items/{id}/SpecialFeatures") {
                val body = features.value[call.parameters["id"]!!] ?: "[]"
                if (body == "503") call.respondText("busy", status = HttpStatusCode.ServiceUnavailable) else call.respondText(body, ContentType.Application.Json)
            }
            get("/Items/{id}/LocalTrailers") {
                val body = trailers.value[call.parameters["id"]!!] ?: "[]"
                if (body == "503") call.respondText("busy", status = HttpStatusCode.ServiceUnavailable) else call.respondText(body, ContentType.Application.Json)
            }
            get("/Shows/{id}/Seasons") { call.respondText(seasons.value, ContentType.Application.Json) }
        }
    }.also { it.start(wait = false) }

    private lateinit var configStore: ConfigStore
    private lateinit var scanner: Scanner
    private lateinit var reader: ExtrasReader
    private val lib = LibraryMapping("lib-hv", "Library H", "homevideos", "/jf/lib", "$dir/lib")

    @BeforeTest
    fun setUp() {
        platform.posix.system("rm -rf '$dir'; mkdir -p '$dir/lib'")
        val base = "http://127.0.0.1:${runBlocking { jellyfin.engine.resolvedConnectors().first().port }}"
        configStore = ConfigStore("$dir/config.toml")
        runBlocking {
            configStore.update(AppConfig(libraries = listOf(lib)).let { it.copy(apiKeys = it.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "token")) })
        }
        val client = JellyfinClient()
        scanner = Scanner(configStore, TmdbClient(configStore), client, JsTagStore("$dir/tags.json"))
        reader = ExtrasReader(client, configStore)
    }

    @AfterTest
    fun tearDown() {
        jellyfin.stop(0, 0)
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun extra(id: String, name: String, type: String? = "Featurette", ticks: Long? = 60_000L * 10_000L, path: String = "/jf/lib/V1/Featurettes/$name.mkv", primary: Boolean = false, mediaType: String? = "Video") =
        """{"Id":"$id","Name":"$name","Type":"Video","MediaType":${mediaType?.let { "\"$it\"" }},"ExtraType":${type?.let { "\"$it\"" }},"RunTimeTicks":${ticks},"Path":"$path","ImageTags":{${if (primary) "\"Primary\":\"tag1\"" else ""}}}"""

    private fun file(name: String): String {
        val p = "$dir/lib/$name"
        SystemFileSystem.sink(Path(p)).buffered().use { it.writeString("not a real video") }
        return p
    }

    private fun homeVideo() = JellyfinItem(id = "jf-v1", name = "Video V1", year = 2020, path = "/jf/lib/v1.mkv", type = "Video").also { file("v1.mkv") }

    @Test
    fun `a scan keeps what Jellyfin resolved with kind runtime local path and picture`() = runBlocking<Unit> {
        set(features, "jf-v1", "[${extra("x2", "Making of", "BehindTheScenes", primary = true)},${extra("x1", "Cut scene", "DeletedScene", ticks = null)}]")
        set(trailers, "jf-v1", "[${extra("t1", "Teaser", "Trailer", path = "/jf/lib/V1/teaser-trailer.mkv")}]")
        val row = assertNotNull(scanner.scanItem(homeVideo()))
        val extras = assertNotNull(row.extras)
        assertEquals(setOf("x1", "x2", "t1"), extras.map { it.jellyfinId }.toSet())
        val making = extras.first { it.jellyfinId == "x2" }
        assertEquals("behind_the_scenes", making.kind)
        assertEquals(60_000L, making.runtimeMs)
        assertEquals("$dir/lib/V1/Featurettes/Making of.mkv", making.path)   // mapped through the library mapping, as a film's path is
        assertTrue(making.hasImage)
        assertEquals("deleted_scene", extras.first { it.jellyfinId == "x1" }.kind)
        assertNull(extras.first { it.jellyfinId == "x1" }.runtimeMs)
        assertEquals("trailer", extras.first { it.jellyfinId == "t1" }.kind)   // a local trailer is just another extra
        assertTrue(extras.all { it.season == null })
    }

    @Test
    fun `a rescan after one extra is removed drops it`() = runBlocking<Unit> {
        set(features, "jf-v1", "[${extra("x1", "One")},${extra("x2", "Two")}]")
        assertEquals(setOf("x1", "x2"), scanner.scanItem(homeVideo())!!.extras!!.map { it.jellyfinId }.toSet())
        set(features, "jf-v1", "[${extra("x2", "Two")}]")
        assertEquals(listOf("x2"), scanner.scanItem(homeVideo())!!.extras!!.map { it.jellyfinId })
        set(features, "jf-v1", "[]")
        assertEquals(emptyList(), scanner.scanItem(homeVideo())!!.extras)   // none is a fact: empty, not unread
    }

    @Test
    fun `a failed read leaves the row's extras unread so the stored list stays`() = runBlocking<Unit> {
        val db = createDatabase("$dir/test.db")
        val store = MediaStore(db, JsTagStore("$dir/tags2.json"), configStore)
        set(features, "jf-v1", "[${extra("x1", "One")}]")
        store.addOrUpdate(scanner.scanItem(homeVideo())!!)
        assertEquals(listOf("x1"), store.resolveByJellyfinId("jf-v1")!!.extras!!.map { it.jellyfinId })

        set(features, "jf-v1", "503")
        val failed = scanner.scanItem(homeVideo())!!
        assertNull(failed.extras, "a failed read says nothing, it does not say empty")
        store.addOrUpdate(failed)
        assertEquals(listOf("x1"), store.resolveByJellyfinId("jf-v1")!!.extras!!.map { it.jellyfinId }, "the stored list is kept")

        set(features, "jf-v1", "[]")
        store.addOrUpdate(scanner.scanItem(homeVideo())!!)
        assertEquals(emptyList(), store.resolveByJellyfinId("jf-v1")!!.extras, "a good empty read does empty it")
    }

    @Test
    fun `a Jellyfin that cannot list its users is asked once and not once per title`() = runBlocking {
        usersDown.value = true
        repeat(5) { assertNull(reader.read("jf-v$it", MediaKind.HOME_VIDEO, lib)) }
        assertEquals(1, usersHits.value, "the failed lookup is remembered for a moment")
    }

    @Test
    fun `a failed trailers read fails the whole read`() = runBlocking {
        set(features, "jf-v1", "[${extra("x1", "One")}]")
        set(trailers, "jf-v1", "503")
        assertNull(reader.read("jf-v1", MediaKind.HOME_VIDEO, lib))
    }

    @Test
    fun `theme videos theme songs samples and anything that is not a video are never extras`() = runBlocking {
        set(features, "jf-v1", "[${extra("a", "Theme", "ThemeVideo")},${extra("b", "Song", "ThemeSong")},${extra("c", "Sample", "Sample")}," +
            "${extra("d", "Audio only", "Featurette", mediaType = "Audio")},${extra("e", "Real", "Featurette")}]")
        assertEquals(listOf("e"), reader.read("jf-v1", MediaKind.HOME_VIDEO, lib)!!.map { it.jellyfinId })
    }

    @Test
    fun `an unknown ExtraType reads as extra and an item in both lists is one extra`() = runBlocking {
        set(features, "jf-v1", "[${extra("a", "Odd", "Unknown")},${extra("b", "Other", null)},${extra("c", "Both", "Trailer")}]")
        set(trailers, "jf-v1", "[${extra("c", "Both", "Trailer")}]")
        val read = reader.read("jf-v1", MediaKind.HOME_VIDEO, lib)!!
        assertEquals(listOf("a", "b", "c"), read.map { it.jellyfinId }.sorted())
        assertEquals("extra", read.first { it.jellyfinId == "a" }.kind)
        assertEquals("extra", read.first { it.jellyfinId == "b" }.kind)
        assertEquals(1, read.count { it.jellyfinId == "c" })
    }

    @Test
    fun `extras sort by name in natural order`() = runBlocking {
        set(features, "jf-v1", "[${extra("a", "10 Tenth")},${extra("b", "2 Second")},${extra("c", "1 First")},${extra("d", "alpha")}]")
        assertEquals(listOf("1 First", "2 Second", "10 Tenth", "alpha"), reader.read("jf-v1", MediaKind.HOME_VIDEO, lib)!!.map { it.name })
    }

    @Test
    fun `a series carries its own extras first then each season's by number with Specials last`() = runBlocking {
        seasons.value = """{"Items":[{"Id":"s0","IndexNumber":0},{"Id":"s2","IndexNumber":2},{"Id":"s1","IndexNumber":1}]}"""
        set(features, "jf-sr", "[${extra("own", "Series wide")}]")
        set(features, "s0", "[${extra("sp", "Special bits")}]")
        set(features, "s2", "[${extra("b", "Season two")}]")
        set(features, "s1", "[${extra("a", "Season one")}]")
        val read = reader.read("jf-sr", MediaKind.TV_SHOW, lib)!!
        assertEquals(listOf("own", "a", "b", "sp"), read.map { it.jellyfinId })
        assertEquals(listOf<Int?>(null, 1, 2, 0), read.map { it.season })
    }

    @Test
    fun `one season's failed read keeps the series' stored list`() = runBlocking {
        seasons.value = """{"Items":[{"Id":"s1","IndexNumber":1}]}"""
        set(features, "jf-sr", "[${extra("own", "Series wide")}]")
        set(features, "s1", "503")
        assertNull(reader.read("jf-sr", MediaKind.TV_SHOW, lib))
    }

    @Test
    fun `an extra Jellyfin lists as an item is never indexed as a title`() = runBlocking {
        val asItem = homeVideo().copy(extraType = "Featurette")
        assertNull(scanner.scanItem(asItem))
    }

    @Test
    fun `the extras index finds an extra's title and nothing else`() = runBlocking<Unit> {
        val db = createDatabase("$dir/test2.db")
        val store = MediaStore(db, JsTagStore("$dir/tags3.json"), configStore)
        store.addOrUpdate(MediaItem(
            id = "t-1", title = "Title 1", year = 2020, kind = MediaKind.MOVIE, path = "$dir/lib/t1.mkv", jellyfinId = "jf-t1", tmdbId = null,
            originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(),
            extras = listOf(MediaExtra("x-1", "Extra 1", "featurette", 1000L, "$dir/lib/t1/x1.mkv")),
        ))
        val (owner, extra) = assertNotNull(store.resolveExtra("x-1"))
        assertEquals("t-1", owner.id)
        assertEquals("Extra 1", extra.name)
        assertNull(store.resolveExtra("jf-t1"), "a title's own id is not an extra")
        assertNull(store.resolveExtra("nope"))
        assertNull(store.resolveByJellyfinId("x-1"), "an extra is never resolved as a title")
    }
}
