package dev.jellystructure.music

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.sha256Hex
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.LrcText
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicCredit
import dev.jellystructure.model.MusicLyrics
import dev.jellystructure.model.MusicLyricsSource
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicRecording
import dev.jellystructure.model.MusicRecordingFacts
import dev.jellystructure.model.MusicTrack
import dev.jellystructure.model.MusicVersionChoice
import dev.jellystructure.model.MusicVersions
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 277 (FR-277-8a, DEB-7427) — a live song gets LRCLIB's words and never its timing. The model's `wordsOnly`, the pure
 * strip function, and `fetchLyrics` over real sidecar files in a temp folder with LRCLIB's answer faked.
 */
class LiveLyricsWordsOnlyTest {
    private val base = "/tmp/jellystructure-test-live-lyrics-${getpid()}"
    private val dir = "$base-files"
    private lateinit var db: dev.jellystructure.db.JellystructureDb
    private lateinit var store: MusicStore
    private lateinit var cfg: ConfigStore
    private lateinit var media: MusicMediaService
    private lateinit var history: MediaHistory
    private lateinit var versions: MusicVersionService
    private val hl = MusicCredit("x", "Harbour Lights")

    private val synced = "[ar:Harbour Lights]\n[00:01.00]First line\n[00:05.50]Second line\n[00:09.00]\n[00:10.00]Third line\n"
    private val words = "First line\nSecond line\n\nThird line"

    private fun path(name: String) = "$dir/$name"
    private fun put(name: String, text: String) = FileIo.writeText(Path(path(name)), text)
    private fun has(name: String) = SystemFileSystem.exists(Path(path(name)))
    private fun read(name: String) = FileIo.readText(Path(path(name)))

    private fun track(id: String, title: String, album: String = "kw", mbid: String? = null, d: (MusicTrack) -> MusicTrack = { it }) =
        d(MusicTrack(id = id, albumId = album, libraryId = "l", title = title, artists = listOf(hl), durationMs = 200_000L, path = path("$id.flac"),
            recordingMbid = mbid, recordingState = mbid?.let { MusicRecording.AGREES }))

    private suspend fun load(vararg tracks: MusicTrack) {
        store.replaceLibrary(MusicLibraryRows("l", listOf(dev.jellystructure.model.MusicArtist(id = "x", name = "Harbour Lights", libraryId = "l")),
            listOf(MusicAlbum(id = "kw", libraryId = "l", title = "Kite Weather", albumArtists = listOf(hl), matchState = MusicMatch.MATCHED)), tracks.toList()))
    }

    private fun answer(synced: String? = null, plain: String? = null) = Lrclib.Lyrics(synced, plain, false, 77L)
    private fun lrclib(a: Lrclib.Lyrics?) { media.lrclibFind = { _, _, _, _ -> a } }
    private fun t(id: String) = store.snapshot().tracks.getValue(id)

    @BeforeTest fun setUp() {
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$base.db$s") }
        SystemFileSystem.createDirectories(Path(dir))
        db = createDatabase("$base.db")
        store = MusicStore(db)
        history = MediaHistory(db)
        cfg = ConfigStore("$base.toml").also { runBlocking { it.load() } }
        media = MusicMediaService(store, ArtworkDownloader(TmdbClient(cfg), Screengrabber()), cfg, JellyfinClient(), FanartTvClient { "" }, history)
        versions = MusicVersionService(store, history)
    }

    @AfterTest fun tearDown() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        SystemFileSystem.list(Path(dir)).forEach { runCatching { platform.posix.remove(it.toString()) } }
        runCatching { platform.posix.remove(dir) }
        listOf("$base.db", "$base.db-wal", "$base.db-shm", "$base.toml").forEach { runCatching { platform.posix.remove(it) } }
    }

    // ── 1. the strip function ──

    @Test
    fun the_strip_drops_id_tags_and_removes_line_and_word_tags() {
        assertEquals(words, LrcText.strip(synced))
        val enhanced = "[ti:Salt]\n[length: 03:20]\n[00:12.00] <00:12.00> Hello <00:12.60> world\n[00:15.00]<00:15.00>Again"
        assertEquals("Hello world\nAgain", LrcText.strip(enhanced))
    }

    @Test
    fun a_line_with_two_tags_appears_twice_in_time_order() {
        val lrc = "[00:10.00]Verse one\n[00:20.00][01:30.00]Chorus\n[00:40.00]Verse two\n"
        assertEquals("Verse one\nChorus\nVerse two\nChorus", LrcText.strip(lrc))
    }

    @Test
    fun the_strip_keeps_verse_gaps_trims_the_edges_and_leaves_plain_text_alone() {
        assertEquals("a\n\nb", LrcText.strip("\n[00:01.00]a\n\n[00:05.00]b\n\n"))
        val plain = "Just the words\nof a song\n\nand a verse"
        assertEquals(plain, LrcText.strip(plain))
    }

    // ── 2. MusicVersions.Answer.wordsOnly ──

    private fun of(t: MusicTrack, facts: MusicRecordingFacts? = null, choices: Map<String, Boolean> = emptyMap()) =
        MusicVersions.of(t, listOf(t), facts, choices.mapValues { (k, on) -> MusicVersionChoice(k, on, 1) })

    @Test
    fun words_only_is_true_for_a_live_song_from_any_source() {
        assertTrue(of(track("a", "Salt", mbid = "r1"), facts = MusicRecordingFacts("r1", live = true)).wordsOnly, "MusicBrainz")
        assertTrue(of(track("b", "Salt (live at the harbour)")).wordsOnly, "the title")
        assertTrue(of(track("c", "Salt"), choices = mapOf(MusicVersions.LIVE to true)).wordsOnly, "the owner's tick")
        assertTrue(of(track("d", "Salt (radio session)")).wordsOnly, "Session")
        assertTrue(of(track("e", "Salt"), choices = mapOf(MusicVersions.SESSION to true)).wordsOnly, "Session alone")
    }

    @Test
    fun words_only_is_false_for_a_studio_song_and_when_the_owner_removed_an_automatic_live() {
        assertFalse(of(track("a", "Salt")).wordsOnly)
        assertFalse(of(track("b", "Salt (live at the harbour)"), choices = mapOf(MusicVersions.LIVE to false)).wordsOnly)
    }

    @Test
    fun blocks_lyrics_wins_for_a_live_instrumental() {
        val a = of(track("a", "Salt (live) (instrumental)"))
        assertTrue(a.blocksLyrics)
        assertFalse(a.wordsOnly)
    }

    // ── 3. a new lookup ──

    @Test
    fun a_live_song_with_a_synced_answer_gets_the_plain_words_and_no_lrc() = runBlocking {
        load(track("p", "Salt (live)"), track("s", "Fog Bank (live)"), track("st", "Kite Weather"))
        media.lrclibFind = { _, title, _, _ -> if (title.startsWith("Salt")) answer(synced = synced, plain = "The plain words") else answer(synced = synced) }
        media.fetchLyrics(scopeAll = true)
        assertEquals("The plain words", read("p.txt")); assertFalse(has("p.lrc"))
        assertEquals(MusicLyrics.PLAIN, t("p").lyricsState)
        assertTrue(t("p").lyricsWordsOnly)
        assertEquals(sha256Hex("The plain words"), t("p").lyricsHash)
        assertEquals(MusicLyricsSource.LRCLIB, t("p").lyricsSource)
        assertEquals(77L, t("p").lyricsLrclibId)
        // The stripped synced text when there is no plain text; and a studio song still gets its .lrc.
        assertEquals(words, read("s.txt")); assertFalse(has("s.lrc"))
        assertTrue(t("s").lyricsWordsOnly)
        assertEquals(synced, read("st.lrc")); assertFalse(has("st.txt"))
        assertEquals(MusicLyrics.SYNCED, t("st").lyricsState)
        assertFalse(t("st").lyricsWordsOnly)
    }

    @Test
    fun a_live_song_with_a_plain_only_answer_is_plain_but_not_words_only() = runBlocking {
        load(track("p", "Salt (live)"))
        lrclib(answer(plain = "Just words"))
        media.fetchLyrics(scopeAll = true)
        assertEquals("Just words", read("p.txt"))
        assertFalse(t("p").lyricsWordsOnly)
    }

    // ── 4. what is already on disk ──

    /** A track whose `.lrc` jellystructure wrote: source lrclib, hash of the file as written. */
    private fun ours(id: String, title: String = "$id (live)") = track(id, title) { it.copy(lyricsState = MusicLyrics.SYNCED, lyricsCheckedAt = 5, lyricsSource = MusicLyricsSource.LRCLIB, lyricsHash = sha256Hex(synced)) }

    @Test
    fun our_lrc_on_a_live_song_becomes_a_txt_and_the_album_says_so() = runBlocking {
        put("a.lrc", synced); put("b.elrc", synced)
        load(ours("a"), ours("b"))
        val summary = media.fetchLyrics(scopeAll = false).sentence()
        assertEquals(words, read("a.txt")); assertFalse(has("a.lrc"))
        assertEquals(words, read("b.txt")); assertFalse(has("b.elrc"))
        for (id in listOf("a", "b")) {
            assertEquals(MusicLyrics.PLAIN, t(id).lyricsState)
            assertTrue(t(id).lyricsWordsOnly)
            assertEquals(sha256Hex(words), t(id).lyricsHash)
            assertEquals(MusicLyricsSource.LRCLIB, t(id).lyricsSource)
        }
        assertTrue(summary.contains("2 live songs"), summary)
        assertEquals(listOf("Timing removed from 2 live songs — the words are kept"), history.forItem("kw").filter { it.action == "music_lyrics" }.map { it.detail })
    }

    @Test
    fun a_found_lrc_and_an_edited_one_are_left_byte_identical() = runBlocking {
        put("f.lrc", synced); put("e.lrc", synced + "[00:11.00]Added by hand\n")
        load(track("f", "Found (live)") { it.copy(lyricsState = MusicLyrics.SYNCED, lyricsSource = MusicLyricsSource.FOUND) },
            track("e", "Edited (live)") { it.copy(lyricsState = MusicLyrics.SYNCED, lyricsSource = MusicLyricsSource.LRCLIB, lyricsHash = sha256Hex(synced)) })
        media.fetchLyrics(scopeAll = true)
        assertEquals(synced, read("f.lrc")); assertFalse(has("f.txt"))
        assertEquals(synced + "[00:11.00]Added by hand\n", read("e.lrc")); assertFalse(has("e.txt"))
        assertTrue(history.forItem("kw").none { it.detail.startsWith("Timing removed") })
    }

    @Test
    fun our_lrc_beside_someone_elses_txt_loses_only_the_lrc() = runBlocking {
        put("a.lrc", synced); put("a.txt", "Their own words")
        load(ours("a"))
        media.fetchLyrics(scopeAll = false)
        assertFalse(has("a.lrc"))
        assertEquals("Their own words", read("a.txt"))
        assertEquals(MusicLyrics.PLAIN, t("a").lyricsState)
        assertFalse(t("a").lyricsWordsOnly)
        assertNotNull(t("a").lyricsSource).let { assertNotEquals(MusicLyricsSource.LRCLIB, it) }
    }

    @Test
    fun a_studio_songs_lrc_is_left_alone() = runBlocking {
        put("a.lrc", synced)
        load(ours("a", "Kite Weather"))
        media.fetchLyrics(scopeAll = true)
        assertEquals(synced, read("a.lrc")); assertFalse(has("a.txt"))
    }

    // ── 5. the way back ──

    private suspend fun convertedLive(): Unit {
        put("a.lrc", synced)
        load(ours("a"))
        media.fetchLyrics(scopeAll = false)
        assertTrue(t("a").lyricsWordsOnly)
    }

    @Test
    fun unticking_live_clears_the_check_and_a_synced_answer_brings_the_lrc_back() = runBlocking {
        convertedLive()
        assertNotNull(t("a").lyricsCheckedAt)
        versions.set("a", MusicVersions.LIVE, on = false)
        assertNull(t("a").lyricsCheckedAt)
        lrclib(answer(synced = synced))
        media.fetchLyrics(scopeAll = false)
        assertEquals(synced, read("a.lrc")); assertFalse(has("a.txt"))
        assertEquals(MusicLyrics.SYNCED, t("a").lyricsState)
        assertFalse(t("a").lyricsWordsOnly)
        assertEquals(sha256Hex(synced), t("a").lyricsHash)
        // Ticking Live back converts it again.
        versions.set("a", MusicVersions.LIVE, on = true)
        media.fetchLyrics(scopeAll = false)
        assertEquals(words, read("a.txt")); assertFalse(has("a.lrc"))
        assertTrue(t("a").lyricsWordsOnly)
    }

    @Test
    fun a_plain_only_answer_keeps_the_txt_and_no_answer_keeps_everything() = runBlocking {
        convertedLive()
        versions.set("a", MusicVersions.LIVE, on = false)
        lrclib(null)
        media.fetchLyrics(scopeAll = false)
        assertEquals(words, read("a.txt")); assertTrue(t("a").lyricsWordsOnly)
        lrclib(answer(plain = "Other words"))
        media.fetchLyrics(scopeAll = false)
        assertEquals(words, read("a.txt")); assertFalse(has("a.lrc"))
        assertFalse(t("a").lyricsWordsOnly)
    }

    @Test
    fun a_txt_that_is_not_ours_or_was_edited_is_never_replaced() = runBlocking {
        convertedLive()
        put("a.txt", words + "\nAn edit")
        versions.set("a", MusicVersions.LIVE, on = false)
        lrclib(answer(synced = synced))
        media.fetchLyrics(scopeAll = true)
        assertEquals(words + "\nAn edit", read("a.txt")); assertFalse(has("a.lrc"))
    }
}
