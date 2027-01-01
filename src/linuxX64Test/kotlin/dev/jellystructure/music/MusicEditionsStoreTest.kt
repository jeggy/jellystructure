package dev.jellystructure.music

import co.touchlab.sqliter.DatabaseConfiguration
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.MusicAlbum
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Phase 305 (FR-305-1 as replaced by dev review 3) — the owner's rows, the migration, and the album JSON's new fields. */
class MusicEditionsStoreTest {
    private val base = "/tmp/jellystructure-test-editions-store-${getpid()}"
    private val files = ArrayList<String>()
    private fun db(name: String): String = "$base-$name.db".also { f -> files += f; listOf("", "-wal", "-shm").forEach { runCatching { platform.posix.remove(f + it) } } }

    @AfterTest fun tearDown() { for (f in files) listOf("", "-wal", "-shm").forEach { runCatching { platform.posix.remove(f + it) } } }

    @Test
    fun a_database_one_version_old_upgrades_and_keeps_its_music() = runBlocking<Unit> {
        val file = db("upgrade")
        val store = MusicStore(createDatabase(file))
        val lib = EditionsFixture.library()
        store.replaceLibrary(lib.rows())
        store.setChoices(listOf("rec:kw-r2"), mapOf("live" to true), 5)
        // Back to the version before 305: the four tables gone, user_version one lower.
        val v = JellystructureDb.Schema.version.toInt()
        val raw = app.cash.sqldelight.driver.native.NativeSqliteDriver(DatabaseConfiguration(
            name = file.substringAfterLast('/'), version = v, create = {}, upgrade = { _, _, _ -> },
            extendedConfig = DatabaseConfiguration.Extended(basePath = file.substringBeforeLast('/')),
        ))
        for (t in listOf("music_official_pick", "music_single_home", "music_same_song", "music_sound_pair")) raw.execute(null, "DROP TABLE $t", 0)
        // The migrations after 305's (66.sqm) run again too: their tables go with it (R368/R369's 67 and 68, 307's 69).
        for (t in listOf("playback_session", "playback_session_event", "playback_session_controller", "publish_item")) raw.execute(null, "DROP TABLE IF EXISTS $t", 0)
        // …and 310's 71 creates playback_outbox.
        raw.execute(null, "DROP TABLE IF EXISTS playback_outbox", 0)
        // …and R266's 72 creates cast_connect_launch.
        raw.execute(null, "DROP TABLE IF EXISTS cast_connect_launch", 0)
        // …and 308's 70 adds four columns to playback_qoe.
        for (c in listOf("variant_switches_down", "variant_switches_up", "variant_bandwidth_bps", "variant_height")) raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN $c", 0)
        // …and 309a0's 72 adds three more.
        for (c in listOf("bandwidth_samples", "bandwidth_bytes", "first_frame_ms")) raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN $c", 0)
        // …and R381's 73 adds five more.
        for (c in listOf("per_item", "stalls_json", "waits_json", "session_rebuffer_count", "session_rebuffer_ms")) raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN $c", 0)
        // …and 314's 75 creates file_fix and file_fix_setting.
        for (t in listOf("file_fix", "file_fix_setting")) raw.execute(null, "DROP TABLE IF EXISTS $t", 0)
        // …and 309's 77 creates device_stream_record and adds two columns to playback_qoe.
        raw.execute(null, "DROP TABLE IF EXISTS device_stream_record", 0)
        for (c in listOf("start_variant_bps", "encoder")) raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN $c", 0)
        // …and R379's 76 adds one more.
        raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN audio_decoder", 0)
        // …and DEB-2205's 84 adds the encoder's summary.
        raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN encoder_summary", 0)
        // …and DEB-2205's 86 adds the frozen-stop counters.
        for (c in listOf("frozen_count", "frozen_ms")) raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN $c", 0)
        // …and DEB-2205's 87 adds the rendered-frame count (its three device_stream_record columns go with the table dropped above).
        raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN rendered_frames", 0)
        // …and DEB-5503's 104 adds the four start spans.
        for (c in listOf("start_request_ms", "open_to_prepared_ms", "start_seek_ms", "prepared_to_first_frame_ms")) raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN $c", 0)
        // …and DEB-8858's 110 adds the three seek-preview counters.
        for (c in listOf("scrub_tiles_shown", "scrub_tiles_missing", "scrub_tile_failure")) raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN $c", 0)
        // …and DEB-9201's 111 adds four more.
        for (c in listOf("ended_by", "play_error", "play_error_recovery_tried", "play_error_position_ms")) raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN $c", 0)
        // …and 317's 78 creates file_av_sync.
        raw.execute(null, "DROP TABLE IF EXISTS file_av_sync", 0)
        // …and 320's 79 creates support_ticket and support_message.
        for (t in listOf("support_message", "support_ticket")) raw.execute(null, "DROP TABLE IF EXISTS $t", 0)
        // …and 321's 80 creates support_ai_turn.
        raw.execute(null, "DROP TABLE IF EXISTS support_ai_turn", 0)
        // …and DEB-1508's 82 creates support_seat_token (its support_message column goes with the table dropped above).
        raw.execute(null, "DROP TABLE IF EXISTS support_seat_token", 0)
        // …and DEB-2233's 85 creates tv_signin_code.
        raw.execute(null, "DROP TABLE IF EXISTS tv_signin_code", 0)
        // …and DEB-2233's 88 creates sso_attempt (and its index, which goes with it).
        raw.execute(null, "DROP TABLE IF EXISTS sso_attempt", 0)
        // …and DEB-2194's 89 creates processing_feature_run.
        raw.execute(null, "DROP TABLE IF EXISTS processing_feature_run", 0)
        // …and DEB-2476's 90 creates the five autofetch tables, and DEB-2477's 93 a sixth, the queue (their indexes go with them).
        for (t in listOf("autofetch_fetcher", "autofetch_site", "autofetch_item", "autofetch_run", "autofetch_series_mark", "autofetch_queue", "autofetch_site_session")) raw.execute(null, "DROP TABLE IF EXISTS $t", 0)
        // …and DEB-2826's 91 creates ai_viewer.
        raw.execute(null, "DROP TABLE IF EXISTS ai_viewer", 0)
        // …and DEB-3100's 92 creates stream_plan (its index goes with it).
        raw.execute(null, "DROP TABLE IF EXISTS stream_plan", 0)
        // …and DEB-3637's 99 creates file_timeline (its index goes with it).
        raw.execute(null, "DROP TABLE IF EXISTS file_timeline", 0)
        // …and DEB-3704's 100 creates music_js_tag (its index goes with it).
        raw.execute(null, "DROP TABLE IF EXISTS music_js_tag", 0)
        raw.execute(null, "DROP TABLE IF EXISTS samsung_tv_requests", 0)
        raw.execute(null, "DROP TABLE IF EXISTS known_failure", 0)
        raw.execute(null, "DROP TABLE IF EXISTS recent_search", 0)
        raw.execute(null, "DROP TABLE IF EXISTS continue_hidden", 0)
        raw.execute(null, "DROP TABLE IF EXISTS music_lidarr_tagged", 0)
        // …and DEB-8533's 107 creates monitor_token (its index goes with it).
        raw.execute(null, "DROP TABLE IF EXISTS monitor_token", 0)
        // …and DEB-8694's 109 creates person_profile.
        raw.execute(null, "DROP TABLE IF EXISTS person_profile", 0)
        // …and DEB-9621's 112 creates autofetch_site_learning and autofetch_once.
        raw.execute(null, "DROP TABLE IF EXISTS autofetch_site_learning", 0)
        raw.execute(null, "DROP TABLE IF EXISTS autofetch_once", 0)
        // …and DEB-9814's 113 creates sound_delay_vote (its index goes with it).
        raw.execute(null, "DROP TABLE IF EXISTS sound_delay_vote", 0)
        // …and DEB-10765's 114 creates audio_edition (its index goes with it).
        raw.execute(null, "DROP TABLE IF EXISTS audio_edition", 0)
        // …and DEB-10843's 115 creates artwork_style.
        raw.execute(null, "DROP TABLE IF EXISTS artwork_style", 0)
        // …and DEB-11791's 116 adds the three seek-measure columns to playback_qoe, which a replay would add twice.
        for (c in listOf("seeks", "seek_to_picture_ms_sum", "seek_to_picture_ms_max")) raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN $c", 0)
        raw.execute(null, "PRAGMA user_version = ${MIGRATION_305}", 0)
        raw.close()

        val again = MusicStore(createDatabase(file))
        val snap = again.snapshot()
        assertEquals(lib.albums.size, snap.albums.size)
        assertEquals(lib.tracks.size, snap.tracks.size)
        assertEquals(true, snap.choices["rec:kw-r2"]?.get("live")?.on)
        again.putSameSong("kw-1", "kw-3", MusicSameSong.SAME, 9)
        again.putHome("s-nl", null, 9)
        again.putSoundPairs(listOf(MusicSoundPair("kw-5", "s-lt-1", 0.1, 0.99, 0, 9)))
        assertEquals(1, MusicStore(createDatabase(file)).snapshot().soundPairs.size)
    }

    @Test
    fun same_song_is_stored_with_a_less_than_b_whatever_order_it_is_given() = runBlocking<Unit> {
        val store = MusicStore(createDatabase(db("pairs")))
        store.putSameSong("zz", "aa", MusicSameSong.NOT_SAME, 3)
        assertEquals(mapOf(("aa" to "zz") to MusicSameSong.NOT_SAME), store.snapshot().sameSong)
        val reread = MusicStore(createDatabase(files.last()))
        assertEquals(mapOf(("aa" to "zz") to MusicSameSong.NOT_SAME), reread.snapshot().sameSong)
        store.putSameSong("aa", "zz", null, 4)
        assertTrue(store.snapshot().sameSong.isEmpty())
    }

    @Test
    fun an_album_json_written_before_305_decodes_with_no_official_list() {
        val old = """{"id":"kw","title":"Kite Weather","matchState":"matched","releaseGroupMbid":"rg-kw","versionFactsAt":5}"""
        val a = Json { ignoreUnknownKeys = true }.decodeFromString(MusicAlbum.serializer(), old)
        assertNull(a.official); assertNull(a.userOfficial); assertNull(a.singleFrom); assertTrue(a.extraOrigins.isEmpty())
    }

    @Test
    fun the_owners_pick_survives_a_rescan_and_a_rematch_to_the_same_group() = runBlocking<Unit> {
        val store = MusicStore(createDatabase(db("pick")))
        val lib = EditionsFixture.library()
        store.replaceLibrary(lib.rows())
        val kw = store.album("kw")!!
        val pick = MusicOfficialPick("kw", "kw-rel-jp", "rg-kw", 7)
        store.putPick(pick, kw.copy(userOfficial = kw.official!!.copy(releaseMbid = "kw-rel-jp")))
        // A rescan: the scan's carry keeps everything Jellyfin does not own.
        val rows = MusicIngest.build(
            dev.jellystructure.config.LibraryMapping(jellyfinId = EditionsFixture.LIB, name = "Music", collectionType = "music", jellyfinPath = "/music", localPath = "/music"),
            dev.jellystructure.auth.JellyfinMusicLibrary(artists = emptyList(), tracks = emptyList(), albums = listOf(dev.jellystructure.auth.JellyfinMusicItem(id = "kw", name = "Kite Weather", type = "MusicAlbum", path = "/music/kw"))),
            emptyMap(), mapOf("kw" to store.album("kw")!!), emptyMap(), 100, { false },
        )
        store.replaceLibrary(rows.copy(albums = rows.albums.filter { it.id == "kw" }, tracks = emptyList(), artists = emptyList()))
        val reread = MusicStore(createDatabase(files.last())).snapshot()
        assertEquals(pick, reread.picks["kw"])
        assertEquals("kw-rel-jp", reread.albums["kw"]?.userOfficial?.releaseMbid)
    }

    @Test
    fun a_rematch_to_another_group_or_clear_match_drops_the_pick_with_a_history_line() = runBlocking<Unit> {
        val file = db("drop")
        val database = createDatabase(file)
        val store = MusicStore(database)
        store.replaceLibrary(EditionsFixture.library().rows())
        val kw = store.album("kw")!!
        store.putPick(MusicOfficialPick("kw", "kw-rel-jp", "rg-kw", 7), kw.copy(userOfficial = kw.official))
        val history = dev.jellystructure.media.MediaHistory(database)
        val cfg = dev.jellystructure.config.ConfigStore("$base-drop.toml").also { files += "$base-drop.toml"; it.load() }
        val matcher = MusicMatchService(store, MusicBrainzClient(cfg), AcoustIdClient({ "" }), cfg, { null }, history)
        matcher.clear("kw")
        assertNull(store.snapshot().picks["kw"])
        assertNull(store.album("kw")?.userOfficial)
        assertNotNull(history.forItem("kw").firstOrNull { it.detail.contains("Official album choice dropped") })
    }
}

/** 305's migration is 66.sqm: a database at user_version 66 runs it (and every later one) again. */
private const val MIGRATION_305 = 66
