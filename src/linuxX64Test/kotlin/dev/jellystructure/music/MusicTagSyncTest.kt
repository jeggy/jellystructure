package dev.jellystructure.music

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.log.Logger
import dev.jellystructure.media.ActivityLog
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.JsTag
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicCredit
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicMbCredit
import dev.jellystructure.model.MusicTrack
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-7166 (FR-1 to FR-4) — a song's and an album's jellystructure tag reaches Jellyfin, and the pass puts right what drifted.
 * Acceptance 1 (song and album legs), 2, 3 and 4 of `music-tags-reach-jellyfin-and-gate-access.md`, against a fake Jellyfin on the
 * loopback that keeps each item's `Tags` the way Jellyfin's item update does.
 */
class MusicTagSyncTest {
    private val base = "/tmp/jellystructure-test-tagsync-${getpid()}"
    private val created = ArrayList<String>()
    private var nth = 0

    private var previousActivity: ActivityLog? = null

    @AfterTest fun tearDown() {
        Logger.activityLog = previousActivity
        dev.jellystructure.db.closeLastDatabaseForTests()
        created.forEach { runCatching { platform.posix.remove(it) } }
    }

    private fun file(name: String): String = "$base-${nth++}-$name".also { created += it; created += "$it-wal"; created += "$it-shm"; runCatching { platform.posix.remove(it) } }

    private val hl = MusicCredit("hl", "Harbour Lights")

    /** The fake: each item's tags, every call it saw, and a switch that makes the writes fail. */
    private class Jellyfin(val tags: MutableMap<String, MutableList<String>> = HashMap()) {
        val calls = ArrayList<String>()
        var failWrites = false
        /** Every read of one item, by id (DEB-7316). */
        val gets = ArrayList<String>()
        /** The accounts `GET /Users` answers, as JSON. */
        var usersJson = """[{"Id":"u1","Name":"admin","Policy":{"IsAdministrator":true}}]"""
        /** An account whose tag lists hide an item that carries none of [visibleTags] answers 404 for it (Jellyfin's behaviour, DEB-7238). */
        val hiddenUnless = HashMap<String, Set<String>>()
        val posts get() = calls.filter { it.startsWith("POST /Items/") && !it.contains("/Refresh") }
        val refreshes get() = calls.filter { it.contains("/Refresh") }
    }

    private fun <T> withJellyfin(fake: Jellyfin, block: suspend (ConfigStore) -> T): T = runBlocking {
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/Users") {
                    call.respondText(fake.usersJson, ContentType.Application.Json)
                }
                get("/Items/{id}") {
                    // Jellyfin 12.1 answers 400 to the read without a user (DEB-4074).
                    if (call.request.queryParameters["userId"] == null) return@get call.respond(HttpStatusCode.BadRequest)
                    val id = call.parameters["id"]!!
                    fake.gets += "$id as ${call.request.queryParameters["userId"]}"
                    val t = fake.tags[id] ?: return@get call.respond(HttpStatusCode.NotFound)
                    val sees = fake.hiddenUnless[call.request.queryParameters["userId"]]
                    if (sees != null && t.none { it in sees }) return@get call.respond(HttpStatusCode.NotFound)
                    call.respondText("""{"Id":"$id","Name":"Name of $id","Type":"Audio","LockData":false,"Tags":${JsonArray(t.map { kotlinx.serialization.json.JsonPrimitive(it) })}}""", ContentType.Application.Json)
                }
                get("/Items") {
                    val tag = call.request.queryParameters["Tags"]
                    val ids = fake.tags.filterValues { tag in it }.keys
                    call.respondText("""{"Items":[${ids.joinToString(",") { """{"Id":"$it","Name":"n","Type":"Audio"}""" }}],"TotalRecordCount":${ids.size}}""", ContentType.Application.Json)
                }
                post("/Items/{id}/Refresh") {
                    fake.calls += "POST /Items/${call.parameters["id"]}/Refresh"
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/Items/{id}") {
                    val id = call.parameters["id"]!!
                    val body = Json.parseToJsonElement(call.receiveText()).jsonObject
                    if (fake.failWrites) return@post call.respond(HttpStatusCode.InternalServerError)
                    assertEquals("Name of $id", body["Name"]!!.jsonPrimitive.content, "the whole item goes back, not a partial body")
                    assertEquals(false, body["LockData"]!!.jsonPrimitive.content.toBoolean(), "nothing is locked")
                    val now = body["Tags"]!!.jsonArray.map { it.jsonPrimitive.content }
                    fake.calls += "POST /Items/$id ${now.joinToString("|")}"
                    fake.tags[id] = now.toMutableList()
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().first().port
            val cfg = ConfigStore(file("cfg.toml")).also { it.load() }
            cfg.update(cfg.current.copy(apiKeys = cfg.current.apiKeys.copy(jellyfinUrl = "http://127.0.0.1:$port", jellyfinToken = "key")))
            block(cfg)
        } finally {
            server.stop(100, 500)
        }
    }

    private class Rig(val store: MusicStore, val sync: MusicTagSync, val service: MusicJsTagService, val now: LongArray)

    private fun rig(cfg: ConfigStore, albums: List<MusicAlbum>, tracks: List<MusicTrack>, definedNames: List<String> = listOf("paid", "live"), artists: List<MusicArtist> = emptyList()): Rig {
        val store = MusicStore(createDatabase(file("db")))
        runBlocking { store.replaceLibrary(MusicLibraryRows("l", artists, albums, tracks)) }
        val media = MusicMediaService(store, ArtworkDownloader(TmdbClient(cfg), Screengrabber()), cfg, JellyfinClient(), FanartTvClient { "" })
        val defined = JsTagStore(file("tags.json")).also { s -> definedNames.forEach { s.create(JsTag(it)) } }
        val now = longArrayOf(1_000_000L)
        val sync = MusicTagSync(store, media, cfg, JellyfinClient(), { defined.all().map { it.name } }, scope = null, clock = { now[0] })
        sync.attach()
        return Rig(store, sync, MusicJsTagService(store, defined), now)
    }

    private fun folder(name: String): String = "$base-$name".also { SystemFileSystem.createDirectories(Path(it)); created += "$it/album.nfo"; created += "$it/album.nfo.tmp"; created += "$it/artist.nfo"; created += "$it/artist.nfo.tmp" }

    private fun artist(id: String, path: String? = null, state: String = MusicMatch.MATCHED) = MusicArtist(id = id, libraryId = "l", name = "Harbour Lights", path = path, matchState = state)

    private fun album(id: String, path: String? = null, state: String = MusicMatch.MATCHED) =
        MusicAlbum(id = id, libraryId = "l", title = "Kite Weather", path = path, albumArtists = listOf(hl), matchState = state)

    private fun track(id: String, albumId: String = "a1", path: String? = null) =
        MusicTrack(id = id, albumId = albumId, libraryId = "l", title = "Song $id", path = path, artists = listOf(hl))

    // ── Acceptance 1: it reaches Jellyfin ──

    @Test
    fun tagging_a_song_sends_one_item_update_with_the_tag_and_keeps_a_tag_that_is_not_ours() {
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf("from-elsewhere")))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1")), listOf(track("t1")))
            r.service.add(MusicJsTagRow.TRACK, listOf("t1"), "paid")
            assertEquals(1, r.sync.drain())
            assertEquals(listOf("POST /Items/t1 from-elsewhere|paid"), fake.posts)
            assertTrue(fake.refreshes.isEmpty(), "a song is not refreshed")
        }
    }

    @Test
    fun removing_a_song_tag_takes_it_off_and_leaves_the_other_tags() {
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf("from-elsewhere", "paid", "live")))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1")), listOf(track("t1")))
            r.service.add(MusicJsTagRow.TRACK, listOf("t1"), "paid"); r.service.add(MusicJsTagRow.TRACK, listOf("t1"), "live")
            r.sync.drain()
            fake.calls.clear()
            r.service.remove(MusicJsTagRow.TRACK, listOf("t1"), listOf("paid"))
            r.sync.drain()
            assertEquals(listOf("POST /Items/t1 from-elsewhere|live"), fake.posts)
        }
    }

    @Test
    fun deleting_a_tag_takes_it_off_every_item_even_though_the_name_is_no_longer_defined() {
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf("paid"), "t2" to mutableListOf("paid", "x")))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1")), listOf(track("t1"), track("t2")), definedNames = emptyList())
            r.store.addJsTags(MusicJsTagWriter.ADMIN, listOf(MusicJsTagRow("t1", MusicJsTagRow.TRACK, "paid", 1), MusicJsTagRow("t2", MusicJsTagRow.TRACK, "paid", 1)))
            r.sync.drain(); fake.calls.clear()
            r.service.strip("paid")
            r.sync.drain()
            assertEquals(listOf(), fake.tags["t1"]!!.toList())
            assertEquals(listOf("x"), fake.tags["t2"]!!.toList())
            assertEquals(2, fake.posts.size)
        }
    }

    @Test
    fun a_bulk_change_sends_one_update_per_item_and_refreshes_no_library() {
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf(), "t2" to mutableListOf(), "t3" to mutableListOf()))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1")), listOf(track("t1"), track("t2"), track("t3")))
            r.service.add(MusicJsTagRow.TRACK, listOf("t1", "t2", "t3"), "paid")
            r.service.add(MusicJsTagRow.TRACK, listOf("t1", "t2", "t3"), "live")
            r.sync.drain()
            assertEquals(3, fake.posts.size, "one update per item, however many tags a bulk change put on it: ${fake.posts}")
            assertEquals(listOf("live", "paid"), fake.tags["t1"].orEmpty().toList(), "both tags in one update, in the store's order (same second, then by name)")
            assertTrue(fake.calls.none { it.contains("Library") })
        }
    }

    @Test
    fun tagging_an_album_writes_the_tag_into_album_nfo_and_asks_for_one_refresh_and_untagging_takes_it_back_off() {
        val dir = folder("matched")
        val fake = Jellyfin(hashMapOf("a1" to mutableListOf()))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1", dir)), listOf(track("t1")))
            r.service.add(MusicJsTagRow.ALBUM, listOf("a1"), "paid")
            r.sync.drain()
            val nfo = FileIo.readText(Path("$dir/album.nfo"))
            assertTrue("<tag>paid</tag>" in nfo, nfo)
            assertEquals(listOf("POST /Items/a1/Refresh"), fake.refreshes)
            assertTrue(fake.posts.isEmpty(), "the NFO is the way, so no item update")
            assertTrue("<lockdata>" !in nfo, "nothing is locked")

            fake.calls.clear()
            r.service.remove(MusicJsTagRow.ALBUM, listOf("a1"), listOf("paid"))
            r.sync.drain()
            assertTrue("<tag>" !in FileIo.readText(Path("$dir/album.nfo")))
            assertEquals(listOf("POST /Items/a1/Refresh"), fake.refreshes)
        }
    }

    @Test
    fun an_unmatched_album_has_no_nfo_so_its_tag_goes_through_the_item_update() {
        val dir = folder("unmatched")
        val fake = Jellyfin(hashMapOf("a1" to mutableListOf()))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1", dir, MusicMatch.UNMATCHED)), emptyList())
            r.service.add(MusicJsTagRow.ALBUM, listOf("a1"), "paid")
            r.sync.drain()
            assertEquals(listOf("POST /Items/a1 paid"), fake.posts)
            assertTrue(!SystemFileSystem.exists(Path("$dir/album.nfo")))
        }
    }

    // ── DEB-7166 (FR-5): Acceptance 1's artist leg ──

    @Test
    fun tagging_an_artist_writes_the_tag_into_artist_nfo_and_asks_for_one_refresh_and_untagging_takes_it_back_off() {
        val dir = folder("artist-matched")
        val fake = Jellyfin(hashMapOf("ar1" to mutableListOf()))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, emptyList(), emptyList(), artists = listOf(artist("ar1", dir)))
            r.service.add(MusicJsTagRow.ARTIST, listOf("ar1"), "paid")
            r.sync.drain()
            val nfo = FileIo.readText(Path("$dir/artist.nfo"))
            assertTrue("  <tag>paid</tag>" in nfo.lines(), nfo)
            assertEquals(listOf("POST /Items/ar1/Refresh"), fake.refreshes)
            assertTrue(fake.posts.isEmpty(), "the NFO is the way, so no item update")
            assertTrue("<lockdata>" !in nfo, "nothing is locked")

            fake.calls.clear()
            r.service.remove(MusicJsTagRow.ARTIST, listOf("ar1"), listOf("paid"))
            r.sync.drain()
            assertTrue("<tag>" !in FileIo.readText(Path("$dir/artist.nfo")))
            assertEquals(listOf("POST /Items/ar1/Refresh"), fake.refreshes)
        }
    }

    @Test
    fun an_unmatched_artist_has_no_nfo_so_its_tag_goes_through_the_item_update_and_a_foreign_nfo_is_left_byte_for_byte() {
        val dir = folder("artist-unmatched")
        val foreign = folder("artist-foreign")
        val other = "<artist>\n  <name>Someone else's</name>\n</artist>\n"
        FileIo.writeText(Path("$foreign/artist.nfo"), other)
        val fake = Jellyfin(hashMapOf("ar1" to mutableListOf("from-elsewhere"), "ar2" to mutableListOf()))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, emptyList(), emptyList(), artists = listOf(artist("ar1", dir, MusicMatch.UNMATCHED), artist("ar2", foreign).copy(nfoHash = MusicNfo.hash("<artist>what we last wrote</artist>"))))
            r.service.add(MusicJsTagRow.ARTIST, listOf("ar1", "ar2"), "paid")
            r.sync.drain()
            assertEquals(setOf("POST /Items/ar1 from-elsewhere|paid", "POST /Items/ar2 paid"), fake.posts.toSet())
            assertTrue(!SystemFileSystem.exists(Path("$dir/artist.nfo")))
            assertEquals(other, FileIo.readText(Path("$foreign/artist.nfo")))
            assertTrue(fake.refreshes.isEmpty())
        }
    }

    @Test
    fun the_pass_repairs_an_artist_too_and_a_full_nfo_write_keeps_the_artists_tag() {
        val dir = folder("artist-pass")
        val fake = Jellyfin(hashMapOf("ar1" to mutableListOf()))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, emptyList(), emptyList(), artists = listOf(artist("ar1", dir, MusicMatch.UNMATCHED)))
            r.store.addJsTags(MusicJsTagWriter.ADMIN, listOf(MusicJsTagRow("ar1", MusicJsTagRow.ARTIST, "paid", 1)))
            assertEquals(1, r.sync.pass())
            assertEquals(listOf("paid"), fake.tags["ar1"].orEmpty().toList())
            fake.tags["ar1"] = mutableListOf("paid", "live")   // a jellystructure-named tag the record never had
            r.now[0] += 2 * 60 * 60_000L
            assertEquals(1, r.sync.pass())
            assertEquals(listOf("paid"), fake.tags["ar1"].orEmpty().toList())
            // The step that writes every NFO (write_music_nfo) writes the artist's tag as well, so it never drops it.
            val matched = r.store.snapshot().artists.getValue("ar1").copy(matchState = MusicMatch.MATCHED)
            runBlocking { r.store.putArtist(matched) }
            runBlocking { MusicMediaService(r.store, ArtworkDownloader(TmdbClient(cfg), Screengrabber()), cfg, JellyfinClient(), FanartTvClient { "" }).writeNfos() }
            assertTrue("  <tag>paid</tag>" in FileIo.readText(Path("$dir/artist.nfo")).lines())
        }
    }

    // ── Acceptance 2: not ours to overwrite ──

    @Test
    fun a_rewritten_album_nfo_with_overwrite_off_is_left_byte_for_byte_and_the_tag_goes_through_the_item_update() {
        val dir = folder("foreign")
        val other = "<album>\n  <title>Someone else's</title>\n</album>\n"
        FileIo.writeText(Path("$dir/album.nfo"), other)
        val fake = Jellyfin(hashMapOf("a1" to mutableListOf("from-elsewhere")))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1", dir).copy(nfoHash = MusicNfo.hash("<album>what we last wrote</album>"))), emptyList())
            r.service.add(MusicJsTagRow.ALBUM, listOf("a1"), "paid")
            r.sync.drain()
            assertEquals(other, FileIo.readText(Path("$dir/album.nfo")))
            assertEquals(listOf("POST /Items/a1 from-elsewhere|paid"), fake.posts)
            assertTrue(fake.refreshes.isEmpty())
        }
    }

    // ── DEB-11673 (FR-276-B1): Clear match rewrites our own album.nfo, never a drifted one ──

    @Test
    fun clear_match_rewrites_our_own_album_nfo_without_the_match_and_leaves_a_drifted_one() {
        val dir = folder("clear-own")
        val drifted = folder("clear-drift")
        withJellyfin(Jellyfin(hashMapOf("a1" to mutableListOf(), "a2" to mutableListOf()))) { cfg ->
            val matched = { id: String, d: String -> album(id, d).copy(releaseMbid = "rel-1", releaseGroupMbid = "rg-1", primaryType = "Album", secondaryTypes = listOf("Compilation")) }
            val r = rig(cfg, listOf(matched("a1", dir), matched("a2", drifted)), emptyList())
            val media = MusicMediaService(r.store, ArtworkDownloader(TmdbClient(cfg), Screengrabber()), cfg, JellyfinClient(), FanartTvClient { "" })
            runBlocking { media.saveAlbum("a1", sync = false); media.saveAlbum("a2", sync = false) }
            assertTrue("musicbrainzalbumid" in FileIo.readText(Path("$dir/album.nfo")))
            val foreign = "<album>\n  <title>Someone else's</title>\n</album>\n"
            FileIo.writeText(Path("$drifted/album.nfo"), foreign)
            runBlocking {
                for (id in listOf("a1", "a2")) {
                    val a = r.store.album(id)!!
                    r.store.putAlbum(a.copy(matchState = MusicMatch.UNMATCHED, releaseMbid = null, releaseGroupMbid = null, primaryType = null, secondaryTypes = emptyList()))
                    media.rewriteClearedNfo(id)
                }
            }
            val text = FileIo.readText(Path("$dir/album.nfo"))
            assertTrue("musicbrainzalbumid" !in text && "releasetype" !in text && "compilation" !in text, text)
            assertEquals(foreign, FileIo.readText(Path("$drifted/album.nfo")))
        }
    }

    // ── DEB-11786 (FR-276-B3): a scan that drops an unmatched album's leftover match rewrites our own album.nfo ──

    @Test
    fun a_scan_that_heals_an_album_rewrites_our_own_album_nfo_and_leaves_a_drifted_one_or_an_unhealed_album() {
        val dir = folder("heal-own")
        val drifted = folder("heal-drift")
        val untouched = folder("heal-none")
        withJellyfin(Jellyfin(hashMapOf("a1" to mutableListOf(), "a2" to mutableListOf(), "a3" to mutableListOf()))) { cfg ->
            val matched = { id: String, d: String -> album(id, d).copy(releaseMbid = "rel-1", releaseGroupMbid = "rg-1", primaryType = "Album", secondaryTypes = listOf("Compilation")) }
            val r = rig(cfg, listOf(matched("a1", dir), matched("a2", drifted), matched("a3", untouched)), emptyList())
            val media = MusicMediaService(r.store, ArtworkDownloader(TmdbClient(cfg), Screengrabber()), cfg, JellyfinClient(), FanartTvClient { "" })
            runBlocking { for (id in listOf("a1", "a2", "a3")) media.saveAlbum(id, sync = false) }
            val foreign = "<album>\n  <title>Someone else's</title>\n</album>\n"
            FileIo.writeText(Path("$drifted/album.nfo"), foreign)
            val before = FileIo.readText(Path("$untouched/album.nfo"))
            // a1 and a2 were cleared by the old code: unmatched and locked, the match's fields still on them; a3 is matched
            runBlocking { for (id in listOf("a1", "a2")) r.store.putAlbum(r.store.album(id)!!.copy(matchState = MusicMatch.UNMATCHED, matchLocked = true, releaseMbid = null, releaseGroupMbid = null)) }
            val prev = r.store.snapshot()
            val lib = dev.jellystructure.config.LibraryMapping(jellyfinId = "l", name = "Music", collectionType = "music")
            val jfAlbums = listOf("a1" to dir, "a2" to drifted, "a3" to untouched).map { (id, p) ->
                dev.jellystructure.auth.JellyfinMusicItem(id = id, name = "Kite Weather", type = "MusicAlbum", path = p)
            }
            val rows = MusicIngest.build(lib, dev.jellystructure.auth.JellyfinMusicLibrary(emptyList(), jfAlbums, emptyList()), prev.artists, prev.albums, prev.tracks, 2000, { false })
            runBlocking {
                r.store.replaceLibrary(rows)
                assertEquals(setOf("a1", "a2"), rows.healedAlbums)
                rows.healedAlbums.forEach { media.rewriteClearedNfo(it) }   // what the scanner's onHealed does (Main.kt)
            }
            val text = FileIo.readText(Path("$dir/album.nfo"))
            assertTrue("musicbrainzalbumid" !in text && "releasetype" !in text && "compilation" !in text, text)
            assertEquals(foreign, FileIo.readText(Path("$drifted/album.nfo")))
            assertEquals(before, FileIo.readText(Path("$untouched/album.nfo")))
        }
    }

    // ── Acceptance 3: it survives an upgrade ──

    @Test
    fun a_lidarr_upgraded_song_whose_tag_the_carry_gave_the_new_id_has_it_on_its_new_jellyfin_item_after_the_scan() {
        val fake = Jellyfin(hashMapOf("old" to mutableListOf("paid"), "new" to mutableListOf()))
        withJellyfin(fake) { cfg ->
            val oldTrack = track("old").copy(path = "/m/hl/a1/01 Waltz.mp3", position = 1)
            val r = rig(cfg, listOf(album("a1")), listOf(oldTrack))
            r.service.add(MusicJsTagRow.TRACK, listOf("old"), "paid"); r.sync.drain(); fake.calls.clear()
            val sc = MusicScanner(cfg, JellyfinClient(), r.store)
            val prev = r.store.snapshot()
            val rows = MusicLibraryRows("l", emptyList(), listOf(album("a1")), listOf(oldTrack.copy(missingSince = 9), track("new").copy(path = "/m/hl/a1/01 Waltz.flac", position = 1)))
            r.store.replaceLibrary(rows)
            sc.carryJsTags(prev, rows)
            assertEquals(listOf("paid"), r.store.snapshot().jsTagsOf("new"))
            r.sync.afterScan(setOf("new"))
            assertEquals(listOf("paid"), fake.tags["new"].orEmpty().toList())
            assertEquals(1, fake.posts.count { it.startsWith("POST /Items/new ") }, "sent once, not once by the carry and again by the scan: ${fake.posts}")
        }
    }

    // ── DEB-11510: a moved album keeps the tag its album.nfo holds ──

    @Test
    fun a_moved_album_whose_nfo_tag_jellyfin_reads_keeps_it_when_the_carry_found_it_by_the_ids_jellyfin_reports() {
        val fake = Jellyfin(hashMapOf("a-old" to mutableListOf("paid"), "a-new" to mutableListOf("paid")))
        withJellyfin(fake) { cfg ->
            val old = album("a-old").copy(path = "/m/hl/Kite", releaseMbid = "rel-1")
            val r = rig(cfg, listOf(old), emptyList())
            r.service.add(MusicJsTagRow.ALBUM, listOf("a-old"), "paid"); r.sync.drain(); fake.calls.clear()
            val sc = MusicScanner(cfg, JellyfinClient(), r.store)
            val prev = r.store.snapshot()
            val moved = album("a-new").copy(title = "Kite Weather (2001)", path = "/m/moved/Kite", jellyfinProviderIds = mapOf("MusicBrainzAlbum" to "rel-1"))
            val rows = MusicLibraryRows("l", emptyList(), listOf(old.copy(missingSince = 9), moved), emptyList())
            r.store.replaceLibrary(rows)
            sc.carryJsTags(prev, rows)
            assertEquals(listOf("paid"), r.store.snapshot().jsTagsOf("a-new"))
            r.sync.afterScan(setOf("a-new"))
            assertEquals(listOf("paid"), fake.tags["a-new"].orEmpty().toList(), "the tag the moved album.nfo holds is not stripped: ${fake.posts}")
            assertTrue(fake.posts.none { it.startsWith("POST /Items/a-new ") && "paid" !in it }, "no write sends the album without the tag: ${fake.posts}")
        }
    }

    // ── DEB-7316: a 404 is counted and said once, never retried before the next pass ──

    private fun <T> withRing(block: suspend (ActivityLog) -> T): T = runBlocking {
        previousActivity = Logger.activityLog
        val ring = ActivityLog(file("activity.json"), WsBroadcaster(), CoroutineScope(Dispatchers.Default))
        Logger.activityLog = ring
        block(ring)
    }

    @Test
    fun items_jellyfin_answers_404_for_are_said_once_per_send_and_per_pass_and_read_once_each_until_the_next_pass() {
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf()))   // t2, t3 and t4 are not Jellyfin's to tag now
        withRing { ring ->
            withJellyfin(fake) { cfg ->
                val r = rig(cfg, listOf(album("a1")), listOf(track("t1"), track("t2"), track("t3"), track("t4")))
                r.service.add(MusicJsTagRow.TRACK, listOf("t1", "t2", "t3", "t4"), "paid")
                assertEquals(1, r.sync.drain())
                assertEquals(listOf("t1", "t2", "t3", "t4"), fake.gets.map { it.substringBefore(" ") }, "one read each, no retry in the send: ${fake.gets}")
                val lines = ring.list(1, 100, null, null).entries.map { it.message }
                assertTrue(lines.none { "updateItemTags" in it }, "no line per item: $lines")
                assertEquals(1, lines.count { it.startsWith("music tags: 3 of 4 item(s) were not sent") && "3 answered 404" in it }, "$lines")

                fake.gets.clear()
                assertEquals(0, r.sync.drain(), "nothing queued, nothing read")
                assertEquals(0, r.sync.pass(), "the first pass runs, and repairs none: t2, t3 and t4 are still missing from Jellyfin")
                assertEquals(listOf("t2", "t3", "t4"), fake.gets.map { it.substringBefore(" ") })
                val afterPass = ring.list(1, 100, null, null).entries.map { it.message }
                assertEquals(1, afterPass.count { it.startsWith("music tags: 3 item(s) differed from Jellyfin, 0 repaired (3 answered 404") }, "$afterPass")
                assertTrue(afterPass.none { "updateItemTags" in it })

                fake.gets.clear()
                r.now[0] += MusicTagSync.INTERVAL_MS - 1
                r.sync.pass()
                assertTrue(fake.gets.isEmpty(), "not retried before the next pass: ${fake.gets}")
                r.now[0] += 1
                r.sync.pass()
                assertEquals(listOf("t2", "t3", "t4"), fake.gets.map { it.substringBefore(" ") }, "the next pass looks again")
            }
        }
    }

    @Test
    fun the_checking_account_is_an_administrator_whose_tag_lists_hide_nothing() {
        // The first administrator has an allowed list (DEB-7238): an untagged song is a 404 for it, so it could never be given its first tag.
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf()))
        fake.usersJson = """[{"Id":"u1","Name":"admin","Policy":{"IsAdministrator":true,"AllowedTags":["paid"]}},{"Id":"u2","Name":"admin2","Policy":{"IsAdministrator":true}}]"""
        fake.hiddenUnless["u1"] = setOf("paid")
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1")), listOf(track("t1")))
            r.service.add(MusicJsTagRow.TRACK, listOf("t1"), "paid")
            assertEquals(1, r.sync.drain())
            assertEquals(listOf("t1 as u2"), fake.gets)
            assertEquals(listOf("paid"), fake.tags["t1"].orEmpty().toList())
        }
    }

    // ── Acceptance 4: the pass ──

    @Test
    fun the_pass_puts_back_a_tag_removed_in_jellyfin_and_takes_off_one_the_record_no_longer_has_and_keeps_the_others() {
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf("from-elsewhere"), "t2" to mutableListOf("live", "from-elsewhere"), "t3" to mutableListOf("paid")))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1")), listOf(track("t1"), track("t2"), track("t3")))
            r.store.addJsTags(MusicJsTagWriter.ADMIN, listOf(MusicJsTagRow("t1", MusicJsTagRow.TRACK, "paid", 1), MusicJsTagRow("t3", MusicJsTagRow.TRACK, "paid", 1)))
            r.sync.drain(); fake.calls.clear()
            // t1: Jellyfin lost the tag. t2: Jellyfin has a jellystructure-named tag the record never had. t3: already right.
            fake.tags["t1"] = mutableListOf("from-elsewhere")
            assertEquals(2, r.sync.pass())
            assertEquals(listOf("from-elsewhere", "paid"), fake.tags["t1"].orEmpty().toList())
            assertEquals(listOf("from-elsewhere"), fake.tags["t2"].orEmpty().toList())
            assertEquals(listOf("paid"), fake.tags["t3"].orEmpty().toList())
            assertEquals(2, fake.posts.size, "the item that was right is not touched: ${fake.posts}")
        }
    }

    @Test
    fun a_pass_runs_at_most_hourly_and_after_a_scan() {
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf()))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1")), listOf(track("t1")))
            r.store.addJsTags(MusicJsTagWriter.ADMIN, listOf(MusicJsTagRow("t1", MusicJsTagRow.TRACK, "paid", 1)))
            assertEquals(1, r.sync.pass())
            fake.tags["t1"] = mutableListOf()
            r.now[0] += 59 * 60_000L
            assertEquals(0, r.sync.pass(), "inside the hour")
            r.sync.afterScan(emptySet())
            assertEquals(listOf("paid"), fake.tags["t1"].orEmpty().toList(), "after a scan, whatever the hour says")
        }
    }

    @Test
    fun a_failed_send_never_undoes_the_tag_and_is_retried_by_the_next_pass_not_in_a_loop() {
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf()))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1")), listOf(track("t1")))
            fake.failWrites = true
            r.service.add(MusicJsTagRow.TRACK, listOf("t1"), "paid")
            assertEquals(0, r.sync.drain())
            assertEquals(listOf("paid"), r.store.snapshot().jsTagsOf("t1"), "the database is the record")
            assertEquals(0, r.sync.drain(), "nothing is queued to retry; there is no loop")
            fake.failWrites = false
            r.now[0] += 61 * 60_000L
            assertEquals(1, r.sync.pass())
            assertEquals(listOf("paid"), fake.tags["t1"].orEmpty().toList())
        }
    }

    // ── DEB-7166 FR-7: the disagreement finding reads music ──

    @Test
    fun the_diff_names_what_the_record_has_and_jellyfin_lacks_and_the_reverse_and_repair_fixes_exactly_those() {
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf(), "t2" to mutableListOf("paid"), "t3" to mutableListOf("paid", "from-elsewhere")))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1")), listOf(track("t1"), track("t2"), track("t3")))
            r.store.addJsTags(MusicJsTagWriter.ADMIN, listOf(MusicJsTagRow("t1", MusicJsTagRow.TRACK, "paid", 1), MusicJsTagRow("t3", MusicJsTagRow.TRACK, "paid", 1)))
            r.sync.drain(); fake.calls.clear()
            fake.tags["t1"] = mutableListOf(); fake.tags["t2"] = mutableListOf("paid")   // Jellyfin lost t1's tag and has one on t2 the record never had
            val d = r.sync.diff("paid")!!
            assertEquals(listOf("t1"), d.missingInJellyfin.map { it.id })
            assertEquals(listOf("t2"), d.missingHere.map { it.id })
            assertEquals("Song t1", d.missingInJellyfin.single().title)
            assertEquals(2, r.sync.repair("paid", d))
            assertEquals(listOf("paid"), fake.tags["t1"].orEmpty().toList())
            assertEquals(emptyList(), fake.tags["t2"].orEmpty().toList())
            assertEquals(listOf("paid", "from-elsewhere"), fake.tags["t3"].orEmpty().toList(), "an item that agreed is not touched")
            assertEquals(2, fake.posts.size, "${fake.posts}")
            assertTrue(r.sync.diff("paid")!!.all.isEmpty())
        }
    }

    @Test
    fun a_tag_that_is_not_one_of_ours_is_never_a_finding_for_the_item_jellyfin_has_it_on() {
        val fake = Jellyfin(hashMapOf("t1" to mutableListOf("household")))
        withJellyfin(fake) { cfg ->
            val r = rig(cfg, listOf(album("a1")), listOf(track("t1")))
            assertTrue(r.sync.diff("household")!!.all.isEmpty(), "js-tags.json does not name it, so it is not ours to count or take off")
        }
    }

    // ── DEB-11030 (one-person-is-one-artist FR-10): an `mb-` artist's tag reaches Jellyfin on everything credited to them ──

    private val bo = MusicMbCredit("m-bo", "Bo Vale")
    private val ava = MusicMbCredit("m-ava", "Ava North", " & ")

    /** A duo album (and its song) naming Bo, a guest song of Bo's on another album, and a song of that album Bo is not on. Bo has no Jellyfin row, so they are `mb-m-bo`. */
    private fun withBo(cfg: ConfigStore): Rig {
        val r = rig(
            cfg,
            listOf(album("a-duo").copy(mbArtists = listOf(ava, bo)), album("a-other")),
            listOf(track("t-duo", "a-duo"), track("t-guest", "a-other").copy(mbArtists = listOf(ava, bo)), track("t-plain", "a-other")),
        )
        runBlocking { r.store.syncMusicBrainzArtists(100) }
        return r
    }

    private fun boFake() = Jellyfin(hashMapOf("a-duo" to mutableListOf(), "t-duo" to mutableListOf(), "t-guest" to mutableListOf(), "t-plain" to mutableListOf(), "a-other" to mutableListOf()))

    @Test
    fun a_tag_on_an_mb_artist_is_sent_as_the_same_tag_on_every_album_and_song_credited_to_them_and_on_nothing_else() {
        val fake = boFake()
        withJellyfin(fake) { cfg ->
            val r = withBo(cfg)
            assertEquals(1, r.service.add(MusicJsTagRow.ARTIST, listOf("mb-m-bo"), "paid"), "an mb- artist takes a tag")
            assertEquals(3, r.sync.drain())
            assertEquals(listOf("paid"), fake.tags["a-duo"].orEmpty().toList())
            assertEquals(listOf("paid"), fake.tags["t-duo"].orEmpty().toList(), "an album's credit covers its songs")
            assertEquals(listOf("paid"), fake.tags["t-guest"].orEmpty().toList(), "a guest song, though its album is not credited")
            assertEquals(emptyList(), fake.tags["t-plain"].orEmpty().toList())
            assertEquals(emptyList(), fake.tags["a-other"].orEmpty().toList())
            assertTrue(fake.calls.none { it.contains("mb-m-bo") }, "nothing is sent for the artist: ${fake.calls}")
            assertEquals(listOf("mb-m-bo"), r.store.snapshot().jsTags.keys.toList(), "the record stays one row, on the artist")
        }
    }

    @Test
    fun the_hourly_check_sees_no_drift_after_the_send_and_repairs_a_credited_item_that_lost_the_tag() {
        val fake = boFake()
        withJellyfin(fake) { cfg ->
            val r = withBo(cfg)
            r.service.add(MusicJsTagRow.ARTIST, listOf("mb-m-bo"), "paid")
            r.sync.drain(); fake.calls.clear()
            assertEquals(0, r.sync.pass(), "Jellyfin has the effective tags, so nothing differs")
            assertTrue(fake.posts.isEmpty(), "${fake.posts}")
            fake.tags["t-guest"] = mutableListOf()
            r.now[0] += 2 * 60 * 60_000L
            assertEquals(1, r.sync.pass())
            assertEquals(listOf("paid"), fake.tags["t-guest"].orEmpty().toList())
        }
    }

    @Test
    fun removing_the_artists_tag_takes_it_off_everything_credited_to_them_but_not_an_album_that_carries_it_itself() {
        val fake = boFake()
        withJellyfin(fake) { cfg ->
            val r = withBo(cfg)
            r.service.add(MusicJsTagRow.ALBUM, listOf("a-duo"), "paid")
            r.service.add(MusicJsTagRow.ARTIST, listOf("mb-m-bo"), "paid")
            r.sync.drain()
            r.service.remove(MusicJsTagRow.ARTIST, listOf("mb-m-bo"), listOf("paid"))
            r.sync.drain()
            assertEquals(listOf("paid"), fake.tags["a-duo"].orEmpty().toList(), "its own tag stays")
            assertEquals(emptyList(), fake.tags["t-guest"].orEmpty().toList())
            assertEquals(emptyList(), fake.tags["t-duo"].orEmpty().toList(), "the song had it only through the artist")
        }
    }

    @Test
    fun an_mb_artist_with_no_tag_changes_nothing() {
        val fake = boFake()
        withJellyfin(fake) { cfg ->
            val r = withBo(cfg)
            assertEquals(0, r.sync.drain())
            assertEquals(0, r.sync.pass())
            assertTrue(fake.posts.isEmpty() && fake.refreshes.isEmpty(), "${fake.calls}")
        }
    }
}
