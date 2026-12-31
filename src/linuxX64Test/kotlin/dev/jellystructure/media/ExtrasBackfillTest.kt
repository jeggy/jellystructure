package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinItem
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.db.createDatabase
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
import kotlin.concurrent.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * DEB-11755 (a-title-shows-its-extras FR-2, amended 2026-12-31) — a title the scheduled scan's freshness filter left out was never read for
 * extras; every Library run reads the unread ones, writes the extras and nothing else, and leaves a failed read for the next run.
 * Stand-in names only (the repository is public).
 */
class ExtrasBackfillTest {
    private val dir = "/tmp/jellystructure-test-extras-backfill-${getpid()}"
    private val features = AtomicReference(mapOf<String, String>())
    private fun set(id: String, body: String) { while (true) { val b = features.value; if (features.compareAndSet(b, b + (id to body))) return } }

    private val jellyfin = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("/Users") { call.respondText("""[{"Id":"u-admin","Name":"admin","Policy":{"IsAdministrator":true}}]""", ContentType.Application.Json) }
            get("/Items/{id}/SpecialFeatures") {
                val body = features.value[call.parameters["id"]!!] ?: "[]"
                if (body == "503") call.respondText("busy", status = HttpStatusCode.ServiceUnavailable) else call.respondText(body, ContentType.Application.Json)
            }
            get("/Items/{id}/LocalTrailers") { call.respondText("[]", ContentType.Application.Json) }
        }
    }.also { it.start(wait = false) }

    private lateinit var scanner: Scanner
    private lateinit var store: MediaStore
    private val libA = LibraryMapping("lib-a", "Library A", "homevideos", "/jf/a", "$dir/a")
    private val libB = LibraryMapping("lib-b", "Library B", "homevideos", "/jf/b", "$dir/b")

    @BeforeTest
    fun setUp() {
        platform.posix.system("rm -rf '$dir'; mkdir -p '$dir/a' '$dir/b'")
        val base = "http://127.0.0.1:${runBlocking { jellyfin.engine.resolvedConnectors().first().port }}"
        val configStore = ConfigStore("$dir/config.toml")
        runBlocking {
            configStore.update(AppConfig(libraries = listOf(libA, libB)).let { it.copy(apiKeys = it.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "token")) })
        }
        scanner = Scanner(configStore, TmdbClient(configStore), JellyfinClient(), JsTagStore("$dir/tags.json"))
        store = MediaStore(createDatabase("$dir/test.db"), JsTagStore("$dir/tags2.json"), configStore)
    }

    @AfterTest
    fun tearDown() {
        jellyfin.stop(0, 0)
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun extra(id: String, name: String) =
        """{"Id":"$id","Name":"$name","Type":"Video","MediaType":"Video","ExtraType":"Featurette","RunTimeTicks":600000000,"Path":"/jf/a/$name.mkv","ImageTags":{}}"""

    /** Stored with its extras unread: Jellyfin refused the read while the scan ran, which is what a scan that never ran looks like on the row. */
    private suspend fun storeUnread(id: String, lib: String, file: String) {
        val p = "$dir/$lib/$file"
        SystemFileSystem.sink(Path(p)).buffered().use { it.writeString("not a real video") }
        set(id, "503")
        val jf = JellyfinItem(id = id, name = "Video $id", year = 2020, path = "/jf/$lib/$file", type = "Video")
        store.addOrUpdate(assertNotNull(scanner.scanItem(jf)))
        assertNull(store.resolveByJellyfinId(id)!!.extras)
    }

    @Test
    fun `a title never read gets its extras and a title already read is left alone`() = runBlocking<Unit> {
        storeUnread("jf-1", "a", "one.mkv")
        storeUnread("jf-2", "a", "two.mkv")
        set("jf-1", "[${extra("x1", "Making of")}]")
        set("jf-2", "[]")
        store.updateOne(store.resolveByJellyfinId("jf-2")!!.let { it.copy(extras = emptyList()) })   // read, and Jellyfin said none
        set("jf-2", "[${extra("x2", "Appears later")}]")
        val examinedBefore = store.lastExaminedAt(store.resolveByJellyfinId("jf-1")!!.id)

        assertEquals(1, ExtrasBackfill.run(store, scanner, null))

        assertEquals(listOf("x1"), store.resolveByJellyfinId("jf-1")!!.extras!!.map { it.jellyfinId })
        assertEquals(emptyList(), store.resolveByJellyfinId("jf-2")!!.extras, "a read title keeps its tier: [] is not read again here")
        assertEquals(examinedBefore, store.lastExaminedAt(store.resolveByJellyfinId("jf-1")!!.id), "reading extras does not advance the freshness clock")
        assertEquals("x1", store.resolveExtra("x1")!!.second.jellyfinId, "the extra now plays under its title")
    }

    @Test
    fun `a failed read leaves the title unread for the next run`() = runBlocking<Unit> {
        storeUnread("jf-1", "a", "one.mkv")
        assertEquals(0, ExtrasBackfill.run(store, scanner, null))
        assertNull(store.resolveByJellyfinId("jf-1")!!.extras)
        set("jf-1", "[${extra("x1", "Making of")}]")
        assertEquals(1, ExtrasBackfill.run(store, scanner, null))
        assertEquals(listOf("x1"), store.resolveByJellyfinId("jf-1")!!.extras!!.map { it.jellyfinId })
    }

    @Test
    fun `a run for one library reads only that library's titles`() = runBlocking<Unit> {
        storeUnread("jf-a", "a", "a.mkv")
        storeUnread("jf-b", "b", "b.mkv")
        set("jf-a", "[]"); set("jf-b", "[]")
        val libraryOfA = store.resolveByJellyfinId("jf-a")!!.libraryId
        assertEquals(1, ExtrasBackfill.run(store, scanner, libraryOfA))
        assertEquals(emptyList(), store.resolveByJellyfinId("jf-a")!!.extras)
        assertNull(store.resolveByJellyfinId("jf-b")!!.extras)
    }

    @Test
    fun `a run reads at most the cap with the longest-unscanned first and says how many are left`() = runBlocking<Unit> {
        storeUnread("jf-1", "a", "one.mkv")
        storeUnread("jf-2", "a", "two.mkv")
        storeUnread("jf-3", "a", "three.mkv")
        val picked = ExtrasBackfill.pick(store.allItems(), limit = 2)
        assertEquals(2, picked.items.size)
        assertEquals(1, picked.remaining)
        assertEquals(picked.items.sortedBy { it.scannedAt }, picked.items)
    }

    @Test
    fun `a title Jellyfin no longer lists is not read`() = runBlocking<Unit> {
        storeUnread("jf-1", "a", "one.mkv")
        store.updateOne(store.resolveByJellyfinId("jf-1")!!.copy(missingFromSource = true))
        assertEquals(0, ExtrasBackfill.pick(store.allItems()).items.size)
    }
}
