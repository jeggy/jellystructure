package dev.jellystructure.media

import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.ProbeStamp
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-8897 (FR-8) — the stamp, the pass, adopt-or-probe, the language cascade's follow-through, hand edits, the editor's line and Re-probe. */
class TrackReprobeTest {
    private val tmp = "/tmp/jellystructure-test-reprobe-${getpid()}"
    private val dbPath = "$tmp.db"
    @AfterTest fun tearDown() { for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") } }

    private fun audio(lang: String?, def: Boolean = false, i: Int = 1) =
        Track(streamIndex = i, specifier = "0:a:${i - 1}", kind = TrackKind.AUDIO, codec = "ac3", language = lang, title = null, default = def, forced = false)
    private fun video() = Track(streamIndex = 0, specifier = "0:v:0", kind = TrackKind.VIDEO, codec = "h264", language = null, title = null, default = true, forced = false)
    private fun tracks(vararg langs: String?, defaultAt: Int = 0) = listOf(video()) + langs.mapIndexed { i, l -> audio(l, def = i == defaultAt, i = i + 1) }

    private fun film(id: String, tr: List<Track>, stamp: ProbeStamp?, scannedAt: Long = 0L, meta: String? = null, resolved: String? = "en") = MediaItem(
        id = id, title = id, year = 2000, kind = MediaKind.MOVIE, path = "/movies/$id.mkv", tmdbId = 1, originalLanguage = "en",
        posterPath = null, overview = null, tracks = tr, issueCount = 0, scannedAt = scannedAt, jellyfinId = id,
        probeStamp = stamp, metadataLanguage = meta, resolvedLanguage = resolved, fileSizeBytes = stamp?.size,
    )

    private fun ep(path: String, season: Int, n: Int, tr: List<Track>, stamp: ProbeStamp?) =
        Episode(filename = path.substringAfterLast('/'), path = path, seasonNumber = season, episodeNumber = n, tracks = tr, issueCount = 0, probeStamp = stamp, fileSizeBytes = stamp?.size)

    private fun series(id: String, vararg eps: Episode) = MediaItem(
        id = id, title = id, year = 2000, kind = MediaKind.TV_SHOW, path = "/series/$id", tmdbId = 1, originalLanguage = "en",
        posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L, episodes = eps.toList(), jellyfinId = id,
    )

    private fun stampOf(size: Long, mtime: Long, inode: Long, at: Long = 1_000L) = ProbeStamp(size, mtime, inode, at)

    /** A disk the tests move files on: stat answers from [files], the probe from [answers], and [onProbe] runs mid-probe. */
    private class Disk {
        val files = HashMap<String, FileStamp>()
        val answers = HashMap<String, ProbedTracks>()
        val probed = mutableListOf<String>()
        var onProbe: (String) -> Unit = {}
        var now = 5_000L
        val io = ProbeIo(stat = { files[it] }, probe = { p -> probed += p; onProbe(p); answers[p] ?: ProbedTracks(emptyList(), failed = true) }, nowSec = { now })
    }

    private class Follower(val reason: String? = null) : LanguageFollower {
        val started = mutableListOf<Triple<String, List<Int>, Boolean>>()
        override fun blocked(item: MediaItem, season: Int?, cfg: AppConfig): String? = reason
        override fun start(itemId: String, seasons: List<Int>, series: Boolean) { started += Triple(itemId, seasons, series) }
    }

    private class Rig(val store: MediaStore, val history: MediaHistory, val disk: Disk, val follower: Follower, val reprobe: TrackReprobe)

    private fun rig(name: String, follower: Follower = Follower()): Rig {
        val db = createDatabase(dbPath)
        val store = MediaStore(db, JsTagStore("$tmp-$name-tags.json"), ConfigStore("$tmp-$name.toml"))
        val history = MediaHistory(db)
        val disk = Disk()
        return Rig(store, history, disk, follower, TrackReprobe(store, history, { AppConfig() }, disk.io, follower))
    }

    private fun Disk.put(path: String, size: Long, mtime: Long, inode: Long, a: ProbedTracks? = null) {
        files[path] = FileStamp(size, mtime, 1L, inode)
        a?.let { answers[path] = it }
    }

    @Test
    fun aChangedSizeMtimeOrInodeIsReadAgainAndAnUnchangedStampIsNot() = runBlocking {
        val r = rig("stamp")
        val old = tracks("eng")
        for (id in listOf("a", "b", "c", "d")) r.store.addOrUpdate(film(id, old, stampOf(100, 10, 5)))
        r.disk.put("/movies/a.mkv", 100, 10, 5)                                             // unchanged
        r.disk.put("/movies/b.mkv", 150, 10, 5, ProbedTracks(tracks("eng"), false))         // size
        r.disk.put("/movies/c.mkv", 100, 99, 5, ProbedTracks(tracks("eng"), false))         // mtime
        r.disk.put("/movies/d.mkv", 100, 10, 77, ProbedTracks(tracks("eng"), false))        // inode: a copy-and-rename that keeps the size
        r.reprobe.pass()
        assertEquals(listOf("/movies/b.mkv", "/movies/c.mkv", "/movies/d.mkv"), r.disk.probed.sorted(), "an unchanged stamp costs a stat and nothing else")
        assertEquals(150L, r.store.get("b")!!.probeStamp!!.size)
        assertEquals(99L, r.store.get("c")!!.probeStamp!!.mtime)
        assertEquals(77L, r.store.get("d")!!.probeStamp!!.inode)
        assertEquals(5_000L, r.store.get("d")!!.probeStamp!!.probedAt)
        assertEquals(1_000L, r.store.get("a")!!.probeStamp!!.probedAt, "the untouched file keeps its stamp")
    }

    @Test
    fun anUnchangedFileWhoseImageTrackPredatesTheAttachedFlagIsReadOnceForIt() = runBlocking {
        // DEB-10571 (FR-144-A3) — a cover.jpg attachment stored as `mjpeg` video before Track.attachedPic existed.
        val r = rig("coverflag")
        val cover = Track(streamIndex = 9, specifier = "0:v:1", kind = TrackKind.VIDEO, codec = "mjpeg", language = null, title = null, default = false, forced = false)
        val stored = tracks("eng") + cover
        r.store.addOrUpdate(film("a", stored, stampOf(100, 10, 5)))
        r.store.addOrUpdate(film("b", tracks("eng"), stampOf(100, 10, 5)))
        val read = tracks("eng").map { if (it.kind == TrackKind.VIDEO) it.copy(attachedPic = false) else it } + cover.copy(attachedPic = true)
        r.disk.put("/movies/a.mkv", 100, 10, 5, ProbedTracks(read, false))
        r.disk.put("/movies/b.mkv", 100, 10, 5)
        assertEquals(1, TriageDetection.coverAsVideoCount(r.store.get("a")!!), "before the read the warning stands")
        r.reprobe.pass()
        assertEquals(listOf("/movies/a.mkv"), r.disk.probed, "only the file with an unread image track is read; the other costs a stat")
        assertEquals(0, TriageDetection.coverAsVideoCount(r.store.get("a")!!), "the attached picture no longer warns")
        assertEquals(5_000L, r.store.get("a")!!.probeStamp!!.probedAt)
        val row = r.history.forItem("a").single { it.action == "tracks_reprobe" }.detail
        assertTrue("reason=tracks read again for the cover-art flag" in row, row)
        assertTrue("file changed" !in row, row)
        r.disk.probed.clear()
        r.reprobe.pass()
        assertEquals(emptyList(), r.disk.probed, "read once: the flag is set, so the next pass costs a stat")
    }

    @Test
    fun aStampThatMovesDuringTheProbeStoresNothing() = runBlocking {
        val r = rig("moves")
        r.store.addOrUpdate(film("a", tracks("eng"), stampOf(100, 10, 5)))
        r.disk.put("/movies/a.mkv", 150, 10, 5, ProbedTracks(tracks("dan", "eng"), false))
        r.disk.onProbe = { p -> r.disk.files[p] = FileStamp(180, 12, 1L, 5L) }   // still being written
        r.reprobe.pass()
        assertEquals(listOf("eng"), audioLanguages(r.store.get("a")!!.tracks), "half a file is not stored")
        assertEquals(100L, r.store.get("a")!!.probeStamp!!.size)
        r.disk.onProbe = {}
        r.disk.put("/movies/a.mkv", 180, 12, 5, ProbedTracks(tracks("dan", "eng"), false))
        r.reprobe.pass()
        assertEquals(listOf<String?>("dan", "eng"), audioLanguages(r.store.get("a")!!.tracks), "the next pass reads it once it holds still")
    }

    @Test
    fun aFailedProbeStoresNothingAndIsTriedAgain() = runBlocking {
        val r = rig("failed")
        r.store.addOrUpdate(film("a", tracks("eng"), stampOf(100, 10, 5)))
        r.disk.put("/movies/a.mkv", 150, 10, 5, ProbedTracks(emptyList(), failed = true))
        r.reprobe.pass(); r.reprobe.pass()
        assertEquals(2, r.disk.probed.size, "retried every pass")
        assertEquals(listOf<String?>("eng"), audioLanguages(r.store.get("a")!!.tracks))
        r.disk.answers["/movies/a.mkv"] = ProbedTracks(tracks("eng"), failed = false)
        r.reprobe.pass()
        assertEquals(150L, r.store.get("a")!!.probeStamp!!.size)
    }

    @Test
    fun aProbeThatReadNoAudioIsStoredAsSuch() = runBlocking {
        val r = rig("noaudio")
        r.store.addOrUpdate(film("a", tracks("eng"), stampOf(100, 10, 5)))
        r.disk.put("/movies/a.mkv", 150, 10, 5, ProbedTracks(listOf(video()), failed = false))
        r.reprobe.pass()
        val a = r.store.get("a")!!
        assertEquals(emptyList(), audioLanguages(a.tracks))
        assertNull(a.resolvedLanguage, "FR-4.4: no audio left, resolvedLanguage is null")
        assertTrue(r.follower.started.isEmpty(), "and no fetch runs")
    }

    @Test
    fun tenFilesAreOneTransactionWithOneFeedBump() = runBlocking {
        val r = rig("ten")
        for (i in 1..10) {
            r.store.addOrUpdate(film("f$i", tracks("eng"), stampOf(100, 10, 5)))
            r.disk.put("/movies/f$i.mkv", 200, 10, 5, ProbedTracks(tracks("eng"), false))
        }
        val feed = r.store.feedVersion
        val res = r.reprobe.pass()
        assertEquals(10, res.titles)
        assertEquals(feed + 1, r.store.feedVersion)
        assertEquals(0, r.reprobe.pass().titles, "a second pass has nothing to write")
        assertEquals(feed + 1, r.store.feedVersion)
    }

    @Test
    fun aTitleFromBeforeThisAdoptsItsStampOnlyWhenTheProbeIsShownToBeNewer() = runBlocking {
        val r = rig("adopt")
        r.store.addOrUpdate(film("fresh", tracks("eng"), null, scannedAt = 500))   // probed at 500, file last changed at 10
        r.store.addOrUpdate(film("stale", tracks("eng"), null, scannedAt = 5))     // the file changed (10) after the last probe (5)
        r.store.addOrUpdate(film("empty", emptyList(), null, scannedAt = 500))     // nothing to adopt: it holds no tracks
        r.store.addOrUpdate(series("show", ep("/series/s1/e1.mkv", 1, 1, tracks("eng"), null)))   // no timestamp proves an episode's probe
        for (p in listOf("/movies/fresh.mkv", "/movies/stale.mkv", "/movies/empty.mkv", "/series/s1/e1.mkv")) r.disk.put(p, 100, 10, 5, ProbedTracks(tracks("eng"), false))
        val res = r.reprobe.pass()
        assertEquals(1, res.adopted)
        assertEquals(3, res.probed)
        assertEquals(listOf("/movies/empty.mkv", "/movies/stale.mkv", "/series/s1/e1.mkv"), r.disk.probed.sorted())
        assertEquals(500L, r.store.get("fresh")!!.probeStamp!!.probedAt, "an adopted stamp carries the probe's own time")
        assertNotNull(r.store.get("show")!!.episodes.single().probeStamp)
        assertEquals(0, r.history.forItem("show").size, "a first read that finds the same languages is not a change")
    }

    @Test
    fun aChangedAudioOrderStartsTheFetchAndADefaultFlagAloneDoesNot() = runBlocking {
        val r = rig("cascade")
        r.store.addOrUpdate(film("a", tracks("eng", "dan"), stampOf(100, 10, 5)))
        r.store.addOrUpdate(film("b", tracks("eng", "dan"), stampOf(100, 10, 5)))
        r.disk.put("/movies/a.mkv", 150, 11, 5, ProbedTracks(tracks("dan", "eng"), false))                    // the order changed
        r.disk.put("/movies/b.mkv", 150, 11, 5, ProbedTracks(tracks("eng", "dan", defaultAt = 1), false))     // only ★ moved
        r.reprobe.pass()
        assertEquals(listOf(Triple("a", emptyList<Int>(), false)), r.follower.started)
        assertEquals("en", r.store.get("a")!!.resolvedLanguage, "the fetch sets resolvedLanguage, not the read")
        assertTrue(r.store.get("b")!!.tracks.first { it.kind == TrackKind.AUDIO && it.language == "dan" }.default, "tracks are still stored")
        val row = r.history.forItem("a").single { it.action == "tracks_reprobe" }.detail
        assertTrue("audio eng, dan → dan, eng" in row, row)
        assertTrue("reason=file changed" in row, row)
    }

    @Test
    fun aMetadataLanguageSetByHandWinsAndTmdbOffIsSaidInTheRow() = runBlocking {
        val r = rig("choice")
        r.store.addOrUpdate(film("hand", tracks("eng"), stampOf(100, 10, 5), meta = "da"))
        r.disk.put("/movies/hand.mkv", 150, 11, 5, ProbedTracks(tracks("dan"), false))
        r.reprobe.pass()
        assertTrue(r.follower.started.isEmpty())
        assertEquals(listOf<String?>("dan"), audioLanguages(r.store.get("hand")!!.tracks), "only the tracks are stored")
        assertTrue("metadata language is set by hand" in r.history.forItem("hand").single { it.action == "tracks_reprobe" }.detail)

        val off = rig("off", Follower(reason = "Off in Settings ▸ Processing."))
        off.store.addOrUpdate(film("x", tracks("eng"), stampOf(100, 10, 5)))
        off.disk.put("/movies/x.mkv", 150, 11, 5, ProbedTracks(tracks("dan"), false))
        off.reprobe.pass()
        assertTrue(off.follower.started.isEmpty())
        assertTrue("not followed: Off in Settings ▸ Processing." in off.history.forItem("x").single { it.action == "tracks_reprobe" }.detail)
    }

    @Test
    fun anEpisodeStartsItsSeasonAndAMajorityChangeStartsTheSeries() = runBlocking {
        val r = rig("series")
        r.store.addOrUpdate(series("show",
            ep("/s/e1.mkv", 1, 1, tracks("eng"), stampOf(100, 10, 5)),
            ep("/s/e2.mkv", 1, 2, tracks("eng"), stampOf(100, 10, 6)),
            ep("/s/e3.mkv", 2, 1, tracks("eng"), stampOf(100, 10, 7)),
        ))
        r.disk.put("/s/e1.mkv", 100, 10, 5); r.disk.put("/s/e2.mkv", 100, 10, 6); r.disk.put("/s/e3.mkv", 100, 10, 7)
        r.disk.put("/s/e3.mkv", 300, 11, 7, ProbedTracks(tracks("dan"), false))   // one of three: eng is still the majority
        r.reprobe.pass()
        assertEquals(listOf(Triple("show", listOf(2), false)), r.follower.started, "that episode's season, once; the series' own language is unchanged")

        r.follower.started.clear()
        r.disk.put("/s/e1.mkv", 301, 12, 5, ProbedTracks(tracks("dan"), false))
        r.disk.put("/s/e2.mkv", 301, 12, 6, ProbedTracks(tracks("dan"), false))
        r.reprobe.pass()
        assertEquals(listOf(Triple("show", listOf(1), true)), r.follower.started, "two files of one season run it once; the majority moved, so the series runs too")
    }

    @Test
    fun aRereadNeverWritesResolvedLanguageFromTheFirstAudioTrack() = runBlocking {
        val r = rig("reprobe")
        r.store.addOrUpdate(film("a", tracks("eng", "dan"), stampOf(100, 10, 5), resolved = "en"))
        r.disk.put("/movies/a.mkv", 100, 10, 5, ProbedTracks(tracks("eng", "dan"), false))
        val same = r.reprobe.reprobeOne("/movies/a.mkv")
        assertNotNull(same)
        assertEquals("en", r.store.get("a")!!.resolvedLanguage)
        assertEquals(5_000L, r.store.get("a")!!.probeStamp!!.probedAt, "Re-probe is live on a matching stamp and records the read")
        r.disk.put("/movies/a.mkv", 150, 11, 5, ProbedTracks(tracks("dan", "eng"), false))
        val changed = r.reprobe.reprobeOne("/movies/a.mkv")!!
        assertTrue(changed.recorded)
        assertEquals("en", r.store.get("a")!!.resolvedLanguage, "only the fetch the change starts sets it")
        assertEquals(1, r.follower.started.size)
        assertNull(r.reprobe.reprobeOne("/movies/gone.mkv"), "a file that is not there stores nothing")
    }

    @Test
    fun theEditorsThreeLines() {
        val stored = stampOf(100, 1_800_000_000, 5, at = 1_800_100_000)
        val same = ProbeLine.of(stored, FileStamp(100, 1_800_000_000, 1L, 5L))
        assertTrue(same.line.startsWith("Tracks read "), same.line); assertEquals(false, same.changed)
        val moved = ProbeLine.of(stored, FileStamp(100, 1_800_200_000, 1L, 5L))
        assertTrue(moved.line.startsWith("The file changed on ") && ", after its tracks were read on " !in moved.line.substringBefore(" at ") && " after its tracks were read on " in moved.line, moved.line)
        assertEquals(true, moved.changed)
        assertEquals(ProbeLineDto("Tracks read: not recorded", false), ProbeLine.of(null, FileStamp(1, 1, 1, 1)))
    }

    @Test
    fun aHandEditedFieldIsKeptWhileTheRestTakesTheNewLanguage() {
        val was = film("a", tracks("eng"), null).copy(title = "My title", overview = "My words", genres = listOf("Drama"))
        fun entry(id: Int, snap: String) = HistoryEntry(id.toString(), "a", 0, "metadata_edit", "t", true, snap)
        // Edit 1 changed the title; edit 2 changed the overview. Their union is kept; the genres were never edited.
        val h = listOf(
            entry(2, """{"title":"My title","overview":"Old","year":2000,"genres":["Drama"]}"""),
            entry(1, """{"title":"Original","overview":"Old","year":2000,"genres":["Drama"]}"""),
        )
        val keep = HandEdits.keepFor(was, h)
        assertEquals(setOf(HandField.TITLE, HandField.OVERVIEW), keep.fields)
        val fetched = was.copy(title = "Titel", overview = "Ny tekst", genres = listOf("Drama", "Familie"), originalTitle = "Fetched")
        val kept = keep.apply(fetched)
        assertEquals("My title", kept.title); assertEquals("My words", kept.overview)
        assertEquals(listOf("Drama", "Familie"), kept.genres); assertEquals("Fetched", kept.originalTitle)
        // DEB-8901 amendment: a hand-added non-JS tag goes on the run (rule 6), even when the edit row changed the tags.
        val tagged = HandEdits.keepFor(was.copy(tags = listOf("mine")), listOf(entry(1, """{"title":"My title","overview":"My words","year":2000,"tags":[],"genres":["Drama"]}""")))
        assertTrue(HandField.entries.none { it.name == "TAGS" })
        assertEquals(listOf("tmdb"), tagged.apply(was.copy(tags = listOf("tmdb"))).tags)
        // A snapshot that cannot be read says nothing, so every field is kept.
        assertEquals(HandField.entries.toSet(), HandEdits.keepFor(was, listOf(entry(1, "not json"))).fields)
        assertTrue(HandEdits.keepFor(was, emptyList()).isEmpty)
    }

    @Test
    fun anEpisodeWithAnEpisodeMetaEditKeepsBothFields() {
        val e1 = ep("/s/e1.mkv", 1, 1, tracks("eng"), null).copy(title = "Mine", overview = "Mine too")
        val e2 = ep("/s/e2.mkv", 1, 2, tracks("eng"), null).copy(title = "Theirs", overview = "Theirs")
        val was = series("show", e1, e2)
        val keep = HandEdits.keepFor(was, listOf(HistoryEntry("1", "show", 0, "episode_meta_edit", "ep=e1.mkv")))
        val out = keep.apply(was.copy(episodes = listOf(e1.copy(title = "Titel", overview = "Tekst"), e2.copy(title = "Ny", overview = "Ny"))))
        assertEquals("Mine", out.episodes[0].title); assertEquals("Mine too", out.episodes[0].overview)
        assertEquals("Ny", out.episodes[1].title, "an episode nobody edited takes the new language")
    }
}
