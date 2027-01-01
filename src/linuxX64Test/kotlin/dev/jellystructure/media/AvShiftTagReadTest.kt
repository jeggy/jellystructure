package dev.jellystructure.media

import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingSnapshot
import io.ktor.http.ContentType
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-11782 (FR-7) — the check reads the file's `JELLYSTRUCTURE_AV_SHIFT` tag with its probe and stores it beside the reading
 * (the seam stands in for ffprobe), and migration 117 adds the column to a database that has rows already.
 */
class AvShiftTagReadTest {
    private val dir = "/tmp/jellystructure-test-avshift-tag-${getpid()}"
    private val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("/health") { call.respondText("""{"ok":true,"gpu":"stand-in","vram_total_gb":8.0,"model":"test-model","busy":false}""", ContentType.Application.Json) }
            post("/stat") { call.respondText("""{"exists":true,"size":1}""", ContentType.Application.Json) }
            post("/measure") {
                val w = listOf("900.0", "2700.0", "4320.0").joinToString(",") { """{"start_s":$it,"offset_frames":-1,"conf":3.0,"frames":800,"faces":[]}""" }
                call.respondText("""{"windows":[$w],"others":[],"decode":"cpu","seconds":4.1}""", ContentType.Application.Json)
            }
        }
    }.start(wait = false)
    private val port = runBlocking { server.engine.resolvedConnectors().first().port }
    private lateinit var db: JellystructureDb
    private lateinit var configStore: ConfigStore
    private lateinit var store: MediaStore

    @BeforeTest
    fun setUp() {
        SystemFileSystem.createDirectories(Path(dir))
        db = createDatabase("$dir/test.db")
        configStore = ConfigStore("$dir/config.toml")
        runBlocking { configStore.update(configStore.current.copy(avsync = dev.jellystructure.config.AvSyncConfig(enabled = true, url = "http://127.0.0.1:$port", timeoutS = 30))) }
        store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
    }

    @AfterTest
    fun tearDown() {
        server.stop(0, 0)
        platform.posix.system("rm -rf '$dir'")
    }

    private fun film(name: String): MediaItem {
        val path = "$dir/$name.mkv"
        FileIo.writeText(Path(path), "not a real film — only its size and mtime are read here")
        return MediaItem(
            id = name, title = "Film", year = 2020, kind = MediaKind.MOVIE, path = path, tmdbId = null,
            originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, runtime = 90,
            tracks = listOf(Track(0, "0:v:0", TrackKind.VIDEO, "h264", null, null, true, false), Track(1, "0:a:0", TrackKind.AUDIO, "eac3", "eng", null, true, false)),
        )
    }

    private fun service(tag: suspend (String) -> Long?) =
        AvSyncService(db, FileIntegrityService(db, SeedingSnapshot(configStore, QBittorrentClient())), configStore, store, null, probeShiftTag = tag)

    @Test
    fun `the check stores the tag it read beside the reading`() = runBlocking<Unit> {
        val item = film("tagged")
        service { 160L }.check(item, item.path).getOrThrow()
        assertEquals(160L, db.fileAvSyncQueries.byPath(item.path).executeAsOne().shift_tag)
    }

    @Test
    fun `a file without the tag stores 0 — read and absent is not the same as not read`() = runBlocking<Unit> {
        val item = film("untagged")
        service { 0L }.check(item, item.path).getOrThrow()
        assertEquals(0L, db.fileAvSyncQueries.byPath(item.path).executeAsOne().shift_tag)
    }

    @Test
    fun `a probe that could not read the file leaves the tag unread`() = runBlocking<Unit> {
        val item = film("unreadable")
        service { null }.check(item, item.path).getOrThrow()
        assertNull(db.fileAvSyncQueries.byPath(item.path).executeAsOne().shift_tag)
    }

    @Test
    fun `a re-check stores the tag the file has now`() = runBlocking<Unit> {
        val item = film("rechecked")
        service { 160L }.check(item, item.path).getOrThrow()
        FileIo.writeText(Path(item.path), "the undone file — a different size from the one the row was written for")
        service { 0L }.check(item, item.path).getOrThrow()
        assertEquals(0L, db.fileAvSyncQueries.byPath(item.path).executeAsOne().shift_tag)
    }

    @Test
    fun `migration 117 adds the column and keeps the rows — they read NULL until their next check`() = runBlocking<Unit> {
        val file = "$dir/migrate.db"
        val before = createDatabase(file)
        before.fileAvSyncQueries.put("/m/old.mkv", 10L, 20L, 1L, "m", "0:a:0", null, "[]", "[]", null, 5L)
        before.fileAvSyncQueries.setShiftTag(160L, "/m/old.mkv")
        val v = JellystructureDb.Schema.version.toInt()
        val raw = app.cash.sqldelight.driver.native.NativeSqliteDriver(co.touchlab.sqliter.DatabaseConfiguration(
            name = file.substringAfterLast('/'), version = v, create = {}, upgrade = { _, _, _ -> },
            extendedConfig = co.touchlab.sqliter.DatabaseConfiguration.Extended(basePath = file.substringBeforeLast('/')),
        ))
        raw.execute(null, "ALTER TABLE file_av_sync DROP COLUMN shift_tag", 0)
        raw.execute(null, "PRAGMA user_version = ${v - 1}", 0)
        raw.close()

        val after = createDatabase(file)
        val row = after.fileAvSyncQueries.byPath("/m/old.mkv").executeAsOne()
        assertEquals(10L, row.size)
        assertNull(row.shift_tag)
        after.fileAvSyncQueries.setShiftTag(-200L, "/m/old.mkv")
        assertEquals(-200L, after.fileAvSyncQueries.byPath("/m/old.mkv").executeAsOne().shift_tag)
    }
}
