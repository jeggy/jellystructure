package dev.jellystructure.music

import dev.jellystructure.arr.LidarrClient
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ArrConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.JsTag
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicCredit
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicTrack
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-7162 (`lidarr-imported-music-gets-the-lidarr-tag.md`, Acceptance 1–4 and 6) — Lidarr's imports get the tag `lidarr`; the
 * pass only adds, a removal by hand holds, and a Lidarr that cannot be read changes nothing.
 */
class MusicLidarrTagsTest {
    private val base = "/tmp/jellystructure-test-lidarrtags-${getpid()}"
    private val created = ArrayList<String>()
    private var nth = 0

    @AfterTest fun tearDown() { created.forEach { runCatching { platform.posix.remove(it) } } }

    private fun file(name: String): String = "$base-${nth++}-$name".also { created += it; created += "$it-wal"; created += "$it-shm"; runCatching { platform.posix.remove(it) } }

    private val lib = LibraryMapping(jellyfinId = "l", name = "Musik", collectionType = "music", jellyfinPath = "/media/music/", localPath = "/mnt/m/music/")
    private val hl = MusicCredit("hl", "Harbour Lights")

    private fun album(id: String, folder: String = "/mnt/m/music/Harbour Lights/$id") =
        MusicAlbum(id = id, libraryId = "l", title = "Album $id", path = folder, albumArtists = listOf(hl), matchState = MusicMatch.MATCHED)

    private fun song(id: String, albumId: String, name: String, ext: String = "flac", missing: Long? = null) =
        MusicTrack(id = id, albumId = albumId, libraryId = "l", title = "Song $id", path = "/mnt/m/music/Harbour Lights/$albumId/$name.$ext", artists = listOf(hl), missingSince = missing)

    /** What Lidarr says, in its own (Jellyfin's) terms. */
    private fun held(albumId: String, name: String, ext: String = "flac") = "/media/music/Harbour Lights/$albumId/$name.$ext"

    private class World(val store: MusicStore, val tags: JsTagStore, val cfg: ConfigStore, val db: dev.jellystructure.db.JellystructureDb)

    private fun world(albums: List<MusicAlbum>, tracks: List<MusicTrack>, tag: JsTag? = JsTag(name = "lidarr", scopes = listOf("MUSIC_VIDEO", "music", "audiobooks")), connected: Boolean = true): World = runBlocking {
        val db = createDatabase(file("db"))
        val store = MusicStore(db).also { it.replaceLibrary(MusicLibraryRows("l", emptyList(), albums, tracks)) }
        val defs = JsTagStore(file("tags.json")).also { s -> tag?.let { s.create(it) } }
        val cfg = ConfigStore(file("cfg.toml")).also { it.load() }
        cfg.update(AppConfig(libraries = listOf(lib), lidarr = if (connected) ArrConfig(enabled = true, url = "http://lidarr", apiKey = "k") else null))
        World(store, defs, cfg, db)
    }

    private fun pass(w: World, scan: suspend () -> Unit = {}, busy: () -> Boolean = { false }, read: suspend (String, String) -> List<String>?) =
        MusicLidarrTags(w.store, w.cfg, w.tags, { u, k -> read(u, k)?.let { LidarrClient.LidarrHoldings(it, 0) } }, scan, busy)

    private fun tagsOf(w: World, id: String) = w.store.snapshot().jsTagsOf(id)

    private val threeAlbums = listOf(album("a1"), album("a2"), album("a3"))
    private val songs = listOf(
        song("t1", "a1", "01"), song("t2", "a1", "02"),   // a1: all of it Lidarr's
        song("t3", "a2", "01"),                            // a2: placed by hand
        song("t4", "a3", "01"), song("t5", "a3", "02"),   // a3: one song Lidarr's, one put there by hand
    )
    private val lidarrHolds = listOf(held("a1", "01"), held("a1", "02"), held("a3", "01"))

    // ── Acceptance 1 ──

    @Test
    fun lidarrs_albums_and_songs_get_the_tag_and_a_hand_placed_album_does_not() = runBlocking<Unit> {
        val w = world(threeAlbums, songs)
        val o = pass(w) { _, _ -> lidarrHolds }.run()
        assertNull(o.skipped)
        assertEquals(2, o.albums); assertEquals(3, o.songs)
        for (id in listOf("a1", "a3", "t1", "t2", "t4")) assertEquals(listOf("lidarr"), tagsOf(w, id), id)
        for (id in listOf("a2", "t3", "t5")) assertEquals(emptyList(), tagsOf(w, id), id)
    }

    // ── DEB-8074, acceptance 7 ──

    @Test
    fun a_song_lidarr_only_found_on_disk_gets_no_tag_and_the_sentence_counts_it() = runBlocking<Unit> {
        val w = world(threeAlbums, songs)
        val o = MusicLidarrTags(w.store, w.cfg, w.tags, { _, _ -> LidarrClient.LidarrHoldings(listOf(held("a1", "01")), 2) }).run()
        assertEquals(1, o.albums); assertEquals(1, o.songs); assertEquals(2, o.foundOnDisk)
        for (id in listOf("a1", "t1")) assertEquals(listOf("lidarr"), tagsOf(w, id), id)
        for (id in listOf("a2", "a3", "t2", "t3", "t4", "t5")) assertEquals(emptyList(), tagsOf(w, id), id)
        assertTrue("2 found on disk, not imported" in o.sentence(), o.sentence())
    }

    // ── Acceptance 2 ──

    @Test
    fun the_pass_only_adds_and_touches_no_other_tag() = runBlocking<Unit> {
        val w = world(threeAlbums, songs, JsTag(name = "lidarr"))
        w.tags.create(JsTag(name = "Favourite"))
        w.store.addJsTags(MusicJsTagWriter.ADMIN, listOf(MusicJsTagRow("t1", MusicJsTagRow.TRACK, "Favourite", 5), MusicJsTagRow("t2", MusicJsTagRow.TRACK, "lidarr", 6)))
        pass(w) { _, _ -> lidarrHolds }.run()
        assertEquals(listOf("Favourite", "lidarr"), tagsOf(w, "t1").sorted())
        // t2 already had it by hand: it keeps its set_at.
        assertEquals(6L, w.store.snapshot().jsTags["t2"]!!.single { it.tag == "lidarr" }.setAt)
    }

    @Test
    fun the_lidarr_writer_cannot_add_remove_or_strip_through_any_other_mutator_and_nobody_else_uses_its_ledger() = runBlocking<Unit> {
        val w = world(threeAlbums, songs)
        val row = MusicJsTagRow("t1", MusicJsTagRow.TRACK, "lidarr", 1)
        assertFailsWith<IllegalArgumentException> { w.store.addJsTags(MusicJsTagWriter.LIDARR, listOf(row)) }
        w.store.addJsTags(MusicJsTagWriter.ADMIN, listOf(row))
        assertFailsWith<IllegalArgumentException> { w.store.removeJsTags(MusicJsTagWriter.LIDARR, listOf("t1" to "lidarr")) }
        assertFailsWith<IllegalArgumentException> { w.store.stripJsTag(MusicJsTagWriter.LIDARR, "lidarr") }
        val subject = MusicStore.LidarrSubject("t1", MusicJsTagRow.TRACK, "track:x")
        for (other in MusicJsTagWriter.entries.filter { it != MusicJsTagWriter.LIDARR })
            assertFailsWith<IllegalArgumentException>(other.name) { w.store.addJsTagsOnce(other, "lidarr", listOf(subject), 1) }
        assertEquals(listOf("lidarr"), tagsOf(w, "t1"))
    }

    // ── Acceptance 3 ──

    @Test
    fun a_tag_the_owner_removed_does_not_come_back() = runBlocking<Unit> {
        val w = world(threeAlbums, songs)
        val p = pass(w) { _, _ -> lidarrHolds }
        p.run()
        w.store.removeJsTags(MusicJsTagWriter.ADMIN, listOf("t1" to "lidarr", "a1" to "lidarr"))
        val again = p.run()
        assertEquals(0, again.albums + again.songs)
        assertEquals(emptyList(), tagsOf(w, "t1")); assertEquals(emptyList(), tagsOf(w, "a1"))
        assertEquals(listOf("lidarr"), tagsOf(w, "t2"))
    }

    @Test
    fun a_removal_holds_after_an_upgrade_gives_the_song_a_new_id() = runBlocking<Unit> {
        val w = world(threeAlbums, songs.map { if (it.id == "t1") song("t1", "a1", "01", ext = "mp3") else it })
        val first = listOf(held("a1", "01", "mp3"), held("a1", "02"), held("a3", "01"))
        pass(w) { _, _ -> first }.run()
        w.store.removeJsTags(MusicJsTagWriter.ADMIN, listOf("t1" to "lidarr"))
        // Lidarr upgrades the MP3 to FLAC: Jellyfin gives the file a new id, the old row goes missing.
        w.store.replaceLibrary(MusicLibraryRows("l", emptyList(), threeAlbums,
            songs.filter { it.id != "t1" } + song("t1", "a1", "01", ext = "mp3", missing = 9) + song("t1b", "a1", "01", ext = "flac")))
        val second = listOf(held("a1", "01", "flac"), held("a1", "02"), held("a3", "01"))
        val o = pass(w) { _, _ -> second }.run()
        assertEquals(0, o.songs)
        assertEquals(emptyList(), tagsOf(w, "t1b"))
    }

    @Test
    fun a_deleted_tag_that_is_defined_again_is_added_again() = runBlocking<Unit> {
        val w = world(threeAlbums, songs)
        val p = pass(w) { _, _ -> lidarrHolds }
        p.run()
        w.store.stripJsTag(MusicJsTagWriter.TAG_DELETE, "lidarr")
        assertEquals(emptyList(), tagsOf(w, "t1"))
        val o = p.run()
        assertEquals(2, o.albums); assertEquals(3, o.songs)
    }

    // ── Acceptance 4 ──

    @Test
    fun a_lidarr_that_cannot_be_read_changes_nothing() = runBlocking<Unit> {
        val w = world(threeAlbums, songs)
        w.store.addJsTags(MusicJsTagWriter.ADMIN, listOf(MusicJsTagRow("t3", MusicJsTagRow.TRACK, "lidarr", 5)))
        val before = w.store.snapshot().jsTags
        val o = pass(w) { _, _ -> null }.run()
        assertEquals("Lidarr could not be read", o.skipped)
        assertEquals(before, w.store.snapshot().jsTags)
        // …and the next pass that can read it works as if nothing had happened.
        assertEquals(3, pass(w) { _, _ -> lidarrHolds }.run().songs)
    }

    @Test
    fun a_pass_is_skipped_when_lidarr_is_off_or_the_tag_is_not_the_owners_to_use() = runBlocking<Unit> {
        assertEquals("Lidarr is not connected", pass(world(threeAlbums, songs, connected = false)) { _, _ -> lidarrHolds }.run().skipped)
        assertEquals("the tag 'lidarr' is not defined", pass(world(threeAlbums, songs, tag = null)) { _, _ -> lidarrHolds }.run().skipped)
        assertEquals("the tag 'lidarr' is not used for Music", pass(world(threeAlbums, songs, tag = JsTag(name = "lidarr", scopes = listOf("MOVIE")))) { _, _ -> lidarrHolds }.run().skipped)
    }

    // ── FR-6: a file the library has not seen yet ──

    @Test
    fun a_file_the_library_does_not_know_scans_music_twice_at_most_and_not_during_a_pipeline_run() = runBlocking<Unit> {
        val w = world(threeAlbums, songs)
        var scans = 0
        val holds = lidarrHolds + held("a1", "99")
        val p = pass(w, scan = { scans++ }) { _, _ -> holds }
        assertEquals(1, p.run().unknown); assertEquals(1, scans)
        p.run(); assertEquals(2, scans)
        p.run(); assertEquals(2, scans, "Jellyfin never listed it: no third scan")
        var busy = true
        val q = pass(w, scan = { scans++ }, busy = { busy }) { _, _ -> holds }
        q.run(); assertEquals(2, scans, "a pipeline run is in progress")
        busy = false
        q.run(); assertEquals(3, scans)
    }

    // ── DEB-11055 (DEB-7162 FR-7), Acceptance 10–12 ──

    private fun ledger(w: World) = w.db.musicLidarrTagQueries.keysFor("lidarr").executeAsList().toSet()
    private val key1 = MusicLidarrTags.trackKey("/mnt/m/music/Harbour Lights/a1/01.flac")
    private val key2 = MusicLidarrTags.trackKey("/mnt/m/music/Harbour Lights/a2/01.flac")
    private val key3 = MusicLidarrTags.trackKey("/mnt/m/music/Harbour Lights/a3/01.flac")

    /** t1/a1 imported, t2/a2 found on disk only (and carries rip-x), t3/a3 not in Lidarr at all; every one of them tagged and in the ledger, as the 12-04 backfill left them. */
    private fun backfilled(): Pair<World, MusicLidarrTags> = runBlocking {
        val w = world(threeAlbums, listOf(song("t1", "a1", "01"), song("t2", "a2", "01"), song("t3", "a3", "01")))
        var holds = LidarrClient.LidarrHoldings(listOf(held("a1", "01"), held("a2", "01"), held("a3", "01")), 0)
        MusicLidarrTags(w.store, w.cfg, w.tags, { _, _ -> holds }).run()   // the backfill: everything was counted as imported
        w.store.addJsTags(MusicJsTagWriter.ADMIN, listOf(MusicJsTagRow("t2", MusicJsTagRow.TRACK, "rip-x", 7)))
        w to MusicLidarrTags(w.store, w.cfg, w.tags, { _, _ -> LidarrClient.LidarrHoldings(listOf(held("a1", "01")), 1) })
    }

    @Test
    fun the_action_takes_lidarr_off_what_lidarr_did_not_import_and_out_of_the_ledger_and_nothing_else() = runBlocking<Unit> {
        val (w, p) = backfilled()
        assertEquals(setOf(key1, key2, key3, "album:/mnt/m/music/Harbour Lights/a1", "album:/mnt/m/music/Harbour Lights/a2", "album:/mnt/m/music/Harbour Lights/a3"), ledger(w))
        val n = p.notImported()!!
        assertEquals(setOf("t2", "t3"), n.songs.map { it.subjectId }.toSet()); assertEquals(setOf("a2", "a3"), n.albums.map { it.subjectId }.toSet())
        assertEquals(2 to 2, p.removeNotImported()?.let { it.first to it.second })
        for (id in listOf("t1", "a1")) assertEquals(listOf("lidarr"), tagsOf(w, id), id)
        for (id in listOf("t3", "a2", "a3")) assertEquals(emptyList(), tagsOf(w, id), id)
        assertEquals(listOf("rip-x"), tagsOf(w, "t2"))
        assertEquals(setOf(key1, "album:/mnt/m/music/Harbour Lights/a1"), ledger(w))
    }

    @Test
    fun no_pass_brings_it_back_but_a_real_import_after_the_action_still_counts() = runBlocking<Unit> {
        val (w, p) = backfilled()
        p.removeNotImported()
        val o = p.run()
        assertEquals(0, o.albums + o.songs)
        assertEquals(emptyList(), tagsOf(w, "a2"))
        // History gains an import event for the second file: the next pass tags that song and its album.
        val later = MusicLidarrTags(w.store, w.cfg, w.tags, { _, _ -> LidarrClient.LidarrHoldings(listOf(held("a1", "01"), held("a2", "01")), 0) })
        val again = later.run()
        assertEquals(1, again.albums); assertEquals(1, again.songs)
        assertEquals(listOf("lidarr"), tagsOf(w, "a2")); assertEquals(listOf("lidarr", "rip-x"), tagsOf(w, "t2").sorted())
        assertEquals(emptyList(), tagsOf(w, "t3"))
    }

    @Test
    fun a_lidarr_that_cannot_be_read_or_that_has_no_import_history_removes_nothing_and_leaves_the_ledger() = runBlocking<Unit> {
        val (w, _) = backfilled()
        val before = w.store.snapshot().jsTags
        val ledgerBefore = ledger(w)
        for (reading in listOf<LidarrClient.LidarrHoldings?>(null, LidarrClient.LidarrHoldings(emptyList(), 3))) {
            val p = MusicLidarrTags(w.store, w.cfg, w.tags, { _, _ -> reading })
            assertNull(p.notImported()); assertNull(p.removeNotImported())
            assertEquals(before, w.store.snapshot().jsTags); assertEquals(ledgerBefore, ledger(w))
        }
        val off = world(threeAlbums, songs, connected = false)
        assertNull(MusicLidarrTags(off.store, off.cfg, off.tags, { _, _ -> LidarrClient.LidarrHoldings(listOf(held("a1", "01")), 0) }).notImported())
    }

    @Test
    fun an_album_keeps_the_tag_while_any_of_its_present_songs_is_imported_and_a_missing_song_does_not_count() = runBlocking<Unit> {
        val w = world(listOf(album("a1")), listOf(song("t1", "a1", "01"), song("t2", "a1", "02"), song("t3", "a1", "03", missing = 9)))
        val p = MusicLidarrTags(w.store, w.cfg, w.tags, { _, _ -> LidarrClient.LidarrHoldings(listOf(held("a1", "01"), held("a1", "03")), 0) })
        p.run()
        val n = p.notImported()!!
        assertEquals(emptyList(), n.albums.map { it.subjectId }); assertEquals(emptyList(), n.songs.map { it.subjectId })
        // Hand-tagged songs in it: t2 is not imported and is counted; the album is not, because t1 is.
        w.store.addJsTags(MusicJsTagWriter.ADMIN, listOf(MusicJsTagRow("t2", MusicJsTagRow.TRACK, "lidarr", 3)))
        val m = p.notImported()!!
        assertEquals(listOf("t2"), m.songs.map { it.subjectId }); assertEquals(emptyList(), m.albums.map { it.subjectId })
    }

    // ── Acceptance 6 ──

    @Test
    fun a_path_is_mapped_through_the_librarys_jellyfin_path_and_one_outside_every_music_library_is_ignored() {
        assertEquals("/mnt/m/music/A/B/01.flac", MusicLidarrTags.localPath(listOf(lib), "/media/music/A/B/01.flac"))
        assertNull(MusicLidarrTags.localPath(listOf(lib), "/media/other/A/01.flac"))
        assertNull(MusicLidarrTags.localPath(listOf(lib), "/media/musicbox/A/01.flac"))
        val same = lib.copy(jellyfinPath = "", localPath = "/mnt/m/music")
        assertEquals("/mnt/m/music/A/01.flac", MusicLidarrTags.localPath(listOf(same), "/mnt/m/music/A/01.flac"))
        assertNull(MusicLidarrTags.localPath(listOf(same), "/elsewhere/A/01.flac"))
        assertTrue(MusicLidarrTags.trackKey("/m/a/01.flac") == MusicLidarrTags.trackKey("/m/a/01.mp3"))
    }
}
