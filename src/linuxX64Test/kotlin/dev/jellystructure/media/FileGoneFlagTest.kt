package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.db.createDatabase
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.log.Logger
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.server.routes.runScan
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.http.ContentType
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.concurrent.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11060 (FR-1..FR-5) — a title whose file is gone is flagged missing while Jellyfin still lists it. A temporary folder is the library root,
 * a store holds a film, a music video, a home video and a series, and the reconcile step runs against the real filesystem. Stand-in names only.
 */
class FileGoneFlagTest {
    private val dir = "/tmp/jellystructure-test-file-gone-${getpid()}"
    private val root = "$dir/library"

    private val listing = AtomicReference(listOf<String>())
    private val jellyfin = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("/Items") {
                val items = listing.value.joinToString(",") { """{"Id":"$it","Name":"n-$it","Type":"Movie","Path":"${pathOf(it)}"}""" }
                call.respondText("""{"Items":[$items],"TotalRecordCount":0,"StartIndex":0}""", ContentType.Application.Json)
            }
        }
    }.also { it.start(wait = false) }

    private lateinit var db: dev.jellystructure.db.JellystructureDb
    private lateinit var store: MediaStore
    private lateinit var configStore: ConfigStore
    private lateinit var activity: ActivityLog
    private val jf = JellyfinClient()

    private fun library(name: String = "Library", local: String = root) =
        LibraryMapping(jellyfinId = "lib-1", name = name, collectionType = "movies", jellyfinPath = "", localPath = local)

    private fun pathOf(jfId: String) = when (jfId) {
        "jf-film" -> "$root/film.mkv"
        "jf-mv" -> "$root/mv.mkv"
        "jf-hv" -> "$root/hv.mkv"
        else -> "$root/series"
    }

    private fun item(id: String, kind: MediaKind) = MediaItem(
        id = "t-$id", title = "Title $id", year = 2020, kind = kind, path = pathOf("jf-$id"), jellyfinId = "jf-$id", tmdbId = null,
        originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(),
    )

    private val all = listOf("jf-film", "jf-mv", "jf-hv", "jf-series")

    @BeforeTest
    fun setUp() {
        platform.posix.system("rm -rf '$dir'; mkdir -p '$root/series'")
        for (f in listOf("film.mkv", "mv.mkv", "hv.mkv", "series/e1.mkv")) platform.posix.system("echo x > '$root/$f'")
        val base = "http://127.0.0.1:${runBlocking { jellyfin.engine.resolvedConnectors().first().port }}"
        db = createDatabase("$dir/test.db")
        configStore = ConfigStore("$dir/config.toml")
        runBlocking {
            configStore.update(
                configStore.current.copy(
                    apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "token"),
                    libraries = listOf(library()),
                ),
            )
        }
        store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        runBlocking {
            store.addOrUpdate(item("film", MediaKind.MOVIE))
            store.addOrUpdate(item("mv", MediaKind.MUSIC_VIDEO))
            store.addOrUpdate(item("hv", MediaKind.HOME_VIDEO))
            store.addOrUpdate(item("series", MediaKind.TV_SHOW))
        }
        activity = ActivityLog("$dir/activity.json", WsBroadcaster(), CoroutineScope(Dispatchers.Default))
        Logger.activityLog = activity
        listing.value = all
    }

    @AfterTest
    fun tearDown() {
        Logger.activityLog = null
        jellyfin.stop(0, 0)
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun reconcile(listed: Collection<String> = all, now: Long = 1_000L, libraries: List<LibraryMapping> = configStore.current.libraries): SourceReconcile =
        runBlocking { store.reconcileWithSource(listed.toSet(), now, fileCheckWithWarnings(libraries)::of) }

    private fun byId(id: String) = runBlocking { store.allItems().single { it.jellyfinId == id } }
    private fun flagged() = runBlocking { store.allItems().filter { it.missingFromSource }.map { it.jellyfinId!! }.toSet() }
    private fun lines() = runBlocking { activity.list(1, 100, "scan", null).entries.map { it.message } }
    private fun rm(rel: String) { platform.posix.system("rm -rf '$root/$rel'") }
    private fun touch(rel: String) { platform.posix.system("mkdir -p \"\$(dirname '$root/$rel')\"; echo x > '$root/$rel'") }

    // ── FR-1 ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a full scan flags the music video whose file and the series whose folder is gone and no other title`() {
        rm("mv.mkv"); rm("series")
        val r = reconcile()
        assertEquals(setOf("jf-mv", "jf-series"), flagged())
        assertEquals(setOf("jf-mv", "jf-series"), r.newlyMissing.map { it.jellyfinId }.toSet())
        for (id in listOf("jf-mv", "jf-series")) {
            assertEquals("file", byId(id).missingReason, id)
            assertEquals(1_000L, byId(id).missingSince, id)
        }
        assertNull(byId("jf-film").missingReason)
        assertNull(r.heldBack)
    }

    @Test
    fun `putting the file back unflags the title and clears its reason on the next scan`() {
        rm("mv.mkv")
        reconcile()
        assertEquals(setOf("jf-mv"), flagged())
        touch("mv.mkv")
        reconcile(now = 2_000L)
        assertEquals(emptySet(), flagged())
        assertNull(byId("jf-mv").missingReason)
        assertNull(byId("jf-mv").missingSince)
    }

    @Test
    fun `a title Jellyfin no longer lists is flagged with no reason as before`() {
        reconcile(listed = all - "jf-hv")
        assertEquals(setOf("jf-hv"), flagged())
        assertNull(byId("jf-hv").missingReason)
        assertEquals(1_000L, byId("jf-hv").missingSince)
    }

    @Test
    fun `a file-gone title that Jellyfin still lists stays flagged across two scans with its missingSince unchanged`() {
        rm("mv.mkv")
        reconcile(now = 1_000L)
        reconcile(now = 5_000L)
        assertEquals(setOf("jf-mv"), flagged())
        assertEquals(1_000L, byId("jf-mv").missingSince)
        assertEquals("file", byId("jf-mv").missingReason)
    }

    @Test
    fun `a file-gone title that Jellyfin then stops listing moves to no reason and keeps its missingSince`() {
        rm("mv.mkv")
        reconcile(now = 1_000L)
        reconcile(listed = all - "jf-mv", now = 5_000L)
        assertEquals(setOf("jf-mv"), flagged())
        assertNull(byId("jf-mv").missingReason)
        assertEquals(1_000L, byId("jf-mv").missingSince)
    }

    @Test
    fun `a title Jellyfin lists again but whose file is still gone is not unflagged`() {
        reconcile(listed = all - "jf-mv")
        rm("mv.mkv")
        reconcile(now = 2_000L)
        assertEquals(setOf("jf-mv"), flagged())
        assertEquals("file", byId("jf-mv").missingReason)
        assertEquals(1_000L, byId("jf-mv").missingSince)
    }

    @Test
    fun `the flag step of a store with no file check is exactly Phase 95`() {
        rm("mv.mkv")
        runBlocking { store.flagMissingFromSource(all.toSet(), 1L) }
        assertEquals(emptySet(), flagged(), "no file check: a listed title is never flagged")
    }

    // ── FR-2 ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a library root that does not exist flags nothing by its files and says so once`() {
        rm("mv.mkv")
        val libs = listOf(library(name = "Gone drive", local = "$dir/not-there"), library())
        // The titles all sit under the second root; point the first's titles at the missing one.
        runBlocking { store.addOrUpdate(item("mv", MediaKind.MUSIC_VIDEO).copy(path = "$dir/not-there/mv.mkv")) }
        reconcile(libraries = libs)
        assertEquals(emptySet(), flagged(), "the music video's library root is gone, so its file was not checked")
        assertEquals(1, lines().count { it == libraryFolderUnreadableSentence("Gone drive") }, lines().toString())
    }

    @Test
    fun `an emptied library root flags nothing by its files and a title already flagged for its file stays flagged`() {
        rm("mv.mkv")
        reconcile()
        assertEquals(setOf("jf-mv"), flagged())
        rm("film.mkv"); rm("hv.mkv"); rm("series")   // the bind mount did not come up: an empty directory is all that is left
        val r = reconcile(now = 2_000L)
        assertEquals(setOf("jf-mv"), flagged(), "nothing newly flagged, and the one flagged for its file is not unflagged")
        assertEquals("file", byId("jf-mv").missingReason)
        assertEquals(emptyList(), r.newlyMissing)
        assertEquals(1, lines().count { it == libraryFolderUnreadableSentence("Library") }, lines().toString())
    }

    @Test
    fun `a library root that is missing outright is treated the same way`() {
        platform.posix.system("rm -rf '$root'")
        reconcile()
        assertEquals(emptySet(), flagged())
        assertEquals(1, lines().count { it == libraryFolderUnreadableSentence("Library") })
    }

    @Test
    fun `with 4 titles held and 3 file-gone the scan holds back and flags none`() {
        rm("film.mkv"); rm("mv.mkv"); rm("hv.mkv")
        val r = reconcile()
        assertEquals(emptySet(), flagged())
        assertEquals(HeldBack(1_000L, 3, 4), r.heldBack)
    }

    @Test
    fun `Flag them missing flags by the same two reasons with no floor`() {
        rm("film.mkv"); rm("mv.mkv"); rm("hv.mkv")
        runBlocking { store.flagMissingFromSource(all.toSet(), 7L, fileGone = fileCheckWithWarnings(configStore.current.libraries)::of) }
        assertEquals(setOf("jf-film", "jf-mv", "jf-hv"), flagged())
        assertEquals("file", byId("jf-film").missingReason)
    }

    // ── FR-3 ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a title stored before missingReason decodes with none`() {
        val old = Json.encodeToString(MediaItem.serializer(), item("film", MediaKind.MOVIE).copy(missingFromSource = true, missingSince = 5L))
            .replace(Regex(""","missingReason":[^,}]*"""), "")
        assertTrue("missingReason" !in old)
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString(MediaItem.serializer(), old)
        assertNull(decoded.missingReason)
        assertTrue(decoded.missingFromSource)
    }

    // ── FR-5 ────────────────────────────────────────────────────────────────────────────────────────────────────

    private fun scan(libraryJellyfinId: String? = null) = runBlocking {
        val scanner = Scanner(configStore, TmdbClient(configStore), jf, JsTagStore("$dir/tags.json"), store = store)
        runScan(
            "job-1", emptySet(), store, scanner, ScanTracker(db, persistToDb = false),
            WsBroadcaster(), configStore, jf, Dispatchers.Default, libraryJellyfinId,
        )
    }

    @Test
    fun `a per-library scan flags nothing for a file that is gone`() {
        rm("mv.mkv")
        scan(libraryJellyfinId = "lib-1")
        assertEquals(emptySet(), flagged())
    }

    @Test
    fun `a full scan flags the file-gone title and Remove then works and a following scan does not store it again`() {
        rm("mv.mkv")
        scan()
        assertEquals(setOf("jf-mv"), flagged())
        assertEquals("file", byId("jf-mv").missingReason)
        assertEquals(true, runBlocking { store.deleteItem("t-mv") })
        scan()
        assertEquals(setOf("jf-film", "jf-hv", "jf-series"), runBlocking { store.allItems().map { it.jellyfinId!! }.toSet() }, "nothing stored for the removed title")
    }
}
