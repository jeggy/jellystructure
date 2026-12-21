package dev.jellystructure.bazarr

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.BazarrConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.SubtitleCheckConfig
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.log.Logger
import dev.jellystructure.media.ActivityLog
import dev.jellystructure.media.FileIntegrityService
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.subtitles.Cue
import dev.jellystructure.subtitles.CueParser
import dev.jellystructure.subtitles.CueCodec
import dev.jellystructure.subtitles.FitGroup
import dev.jellystructure.subtitles.SubtitleCheckService
import dev.jellystructure.subtitles.SubtitleReferences
import dev.jellystructure.subtitles.SubtitleVerdicts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Phase 273 (§C) — the steering loop against a stand-in Bazarr that records what it is asked to do. Synthetic cue
 * tracks only; the "video" files are placeholders the check never reads.
 */
class BazarrSteeringTest {
    private val dir = "/tmp/jellystructure-test-steer-${getpid()}"
    private lateinit var db: JellystructureDb
    private lateinit var config: ConfigStore
    private lateinit var store: MediaStore
    private lateinit var checks: SubtitleCheckService
    private lateinit var steering: BazarrSteering
    private lateinit var fake: FakeBazarr
    private lateinit var scope: CoroutineScope

    class FakeBazarr : BazarrOps {
        val calls = ArrayList<String>()
        var movies = listOf<BazarrMovie>()
        var series = listOf<BazarrSeries>()
        var episodes = listOf<BazarrEpisode>()
        var history = listOf<BazarrHistoryRow>()
        val uploads = ArrayList<Pair<String, ByteArray>>()
        /** DEB-6732 — Bazarr refuses the sync, the move and the blacklist. */
        var refusing = false
        /** DEB-9626 — what Bazarr does to the file when it accepts a sync (by file name) or a move; none = it rejects the result and leaves the file as it was. */
        var onSync: ((String) -> Unit)? = null
        var onShift: ((String, Long) -> Unit)? = null
        override suspend fun allMovies(url: String, apiKey: String) = movies
        override suspend fun allSeries(url: String, apiKey: String) = series
        override suspend fun episodesFor(url: String, apiKey: String, sonarrSeriesId: Int) = episodes.filter { it.sonarrSeriesId == sonarrSeriesId }
        override suspend fun episodeById(url: String, apiKey: String, sonarrEpisodeId: Int) = episodes.firstOrNull { it.sonarrEpisodeId == sonarrEpisodeId }
        override suspend fun movieById(url: String, apiKey: String, radarrId: Int) = movies.firstOrNull { it.radarrId == radarrId }
        override suspend fun movieHistoryRows(url: String, apiKey: String, radarrId: Int?, start: Int, length: Int) = history.filter { it.radarrId == radarrId }
        override suspend fun episodeHistoryRows(url: String, apiKey: String, episodeId: Int?, start: Int, length: Int) = history.filter { it.sonarrEpisodeId == episodeId }
        override suspend fun syncSubtitle(url: String, apiKey: String, type: String, id: Int, language: String, path: String, reference: String?, maxOffsetSeconds: Int?, noFixFramerate: Boolean?, gss: Boolean?, forced: Boolean, hi: Boolean): Boolean {
            calls += "sync $type $id $language ${path.substringAfterLast('/')} ref=$reference max=$maxOffsetSeconds nofix=$noFixFramerate"
            if (!refusing) onSync?.invoke(path.substringAfterLast('/'))
            return !refusing
        }
        override suspend fun shiftSubtitle(url: String, apiKey: String, type: String, id: Int, language: String, path: String, shiftMs: Long, forced: Boolean, hi: Boolean): Boolean {
            calls += "shift $type $id $language ${path.substringAfterLast('/')} by=$shiftMs"
            if (!refusing) onShift?.invoke(path.substringAfterLast('/'), shiftMs)
            return !refusing
        }
        override suspend fun blacklistEpisodeSubtitle(url: String, apiKey: String, seriesId: Int, episodeId: Int, provider: String, subsId: String, language: String, subtitlesPath: String): Boolean {
            calls += "blacklist episode $episodeId $provider $subsId ${subtitlesPath.substringAfterLast('/')}"; return true
        }
        override suspend fun blacklistMovieSubtitle(url: String, apiKey: String, radarrId: Int, provider: String, subsId: String, language: String, subtitlesPath: String): Boolean {
            calls += "blacklist movie $radarrId $provider $subsId ${subtitlesPath.substringAfterLast('/')}"; return !refusing
        }
        override suspend fun uploadEpisodeSubtitle(url: String, apiKey: String, seriesId: Int, episodeId: Int, language: String, forced: Boolean, hi: Boolean, fileName: String, content: ByteArray): Boolean {
            calls += "upload episode $episodeId $language"; uploads += fileName to content; return true
        }
        override suspend fun uploadMovieSubtitle(url: String, apiKey: String, radarrId: Int, language: String, forced: Boolean, hi: Boolean, fileName: String, content: ByteArray): Boolean {
            calls += "upload movie $radarrId $language"; uploads += fileName to content; return true
        }
        override suspend fun deleteMovieSubtitle(url: String, apiKey: String, radarrId: Int, language: String, forced: Boolean, hi: Boolean, path: String): Boolean {
            calls += "delete movie $radarrId ${path.substringAfterLast('/')}"; return true
        }
        override suspend fun deleteEpisodeSubtitle(url: String, apiKey: String, seriesId: Int, episodeId: Int, language: String, forced: Boolean, hi: Boolean, path: String): Boolean {
            calls += "delete episode $episodeId ${path.substringAfterLast('/')}"; return true
        }
        override suspend fun searchProvidersEpisode(url: String, apiKey: String, episodeId: Int) = emptyList<BazarrProviderResult>()
        override suspend fun downloadProviderEpisodeSubtitle(url: String, apiKey: String, seriesId: Int, episodeId: Int, hi: Boolean, forced: Boolean, provider: String, subtitle: String) = false
    }

    private fun episodeCues(seed: Int): List<Cue> {
        val r = Random(seed)
        val out = ArrayList<Cue>()
        var t = 8_000L
        while (t < 21 * 60_000L) {
            val len = r.nextLong(1_000, 5_000)
            out += Cue(t, t + len)
            t += len + if (r.nextInt(12) == 0) r.nextLong(20_000, 50_000) else r.nextLong(200, 6_000)
        }
        return out
    }

    private fun srt(cues: List<Cue>): String = cues.mapIndexed { i, c ->
        fun two(v: Long) = v.toString().padStart(2, '0')
        fun clock(ms: Long) = "${two(ms / 3_600_000)}:${two(ms / 60_000 % 60)}:${two(ms / 1000 % 60)},${(ms % 1000).toString().padStart(3, '0')}"
        "${i + 1}\n${clock(c.startMs)} --> ${clock(c.endMs)}\nline\n"
    }.joinToString("\n")

    private fun write(path: String, text: String) = runBlocking { FileIo.writeText(Path(path), text) }

    private fun embed(video: String, cues: List<Cue>) {
        val st = FileIntegrityService.stampOf(video)!!
        db.subtitleCheckQueries.putReference(video, SubtitleReferences.EMBEDDED, st.size, st.mtime, "s:0", 10, CueCodec.encode(cues), 0)
    }

    private val videoTrack = Track(0, "0:v:0", TrackKind.VIDEO, "h264", null, null, true, false, durationMs = 22 * 60_000L)

    @BeforeTest
    fun setUp() = runBlocking {
        SystemFileSystem.createDirectories(Path("$dir/Film (2020)"))
        SystemFileSystem.createDirectories(Path("$dir/Show/Season 1"))
        db = createDatabase("$dir/test.db")
        config = ConfigStore("$dir/config.toml").also { it.load() }
        config.update(config.current.copy(bazarr = BazarrConfig(enabled = true, url = "http://bazarr.test", apiKey = "k"), subtitleCheck = SubtitleCheckConfig(action = "fix")))
        store = MediaStore(db, JsTagStore("$dir/tags.json"), config)
        checks = SubtitleCheckService(db, store, config, SubtitleReferences(db, JellyfinClient(), config), MediaHistory(db))
        SubtitleVerdicts.reportOnly = { config.current.subtitleCheck.reportOnly }
        checks.init()
        fake = FakeBazarr()
        scope = CoroutineScope(SupervisorJob())
        steering = BazarrSteering(db, store, config, fake, BazarrService(config, fake), JellyfinClient(), MediaHistory(db), scope)
        steering.checks = checks
        steering.changeWaitMs = 100; steering.changePollMs = 10
        checks.steering = steering
        store.addOrUpdate(film())
        store.addOrUpdate(show())
    }

    @AfterTest
    fun tearDown() {
        Logger.activityLog = null
        scope.cancel()
        platform.posix.system("rm -rf '$dir'")
    }

    private val filmVideo get() = "$dir/Film (2020)/Film.mkv"
    private fun film() = MediaItem(
        id = "film", title = "Film", year = 2020, kind = MediaKind.MOVIE, path = filmVideo, tmdbId = null, imdbId = "tt0000001",
        originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = listOf(videoTrack),
    )
    private fun ep(n: Int) = "$dir/Show/Season 1/Show.S01E0$n.mkv"
    private fun show() = MediaItem(
        id = "show", title = "Show", year = 2020, kind = MediaKind.TV_SHOW, path = "$dir/Show", tmdbId = null, tvdbId = 42,
        originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(),
        episodes = (1..2).map { n -> Episode(filename = "Show.S01E0$n.mkv", path = ep(n), seasonNumber = 1, episodeNumber = n, tracks = listOf(videoTrack), issueCount = 0) },
    )

    /** A film with a right Danish, a 50 s late English and a wrong Croatian subtitle; Bazarr placed the Croatian one. */
    private fun filmWithThree() {
        write(filmVideo, "placeholder")
        val ref = episodeCues(1)
        write("$dir/Film (2020)/Film.da.srt", srt(ref))
        write("$dir/Film (2020)/Film.en.srt", srt(ref.map { Cue(it.startMs + 50_000, it.endMs + 50_000) }))
        write("$dir/Film (2020)/Film.hr.srt", srt(episodeCues(2)))
        embed(filmVideo, ref)
        fake.movies = listOf(BazarrMovie(title = "Film", path = "/media/movies/Film (2020)/Film.mkv", imdbId = "tt0000001", radarrId = 7))
        fake.history = listOf(BazarrHistoryRow(action = 1, provider = "opensubtitlescom", subsId = "123", subtitlesPath = "/media/movies/Film (2020)/Film.hr.srt", radarrId = 7))
    }

    /** What Bazarr does to a subtitle when it moves every line by [ms]: the file on disk is rewritten. */
    private fun shiftFile(name: String, ms: Long) {
        val path = "$dir/Film (2020)/$name"
        write(path, srt(CueParser.parse(FileIo.readBytes(Path(path)).decodeToString()).map { Cue(it.startMs + ms, it.endMs + ms) }))
    }

    /** Bazarr lines the 50 s late English subtitle up, whichever tool is asked. */
    private fun bazarrFixesTheLateOne() {
        fake.onSync = { shiftFile(it, -50_000) }
        fake.onShift = { name, ms -> shiftFile(name, ms) }
    }

    @Test
    fun `fix syncs the late one and blacklists the wrong one only once`() = runBlocking {
        bazarrFixesTheLateOne()
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertTrue(fake.calls.any { it == "sync movie 7 en Film.en.srt ref=s:0 max=120 nofix=false" }, "${fake.calls}")
        assertTrue(fake.calls.any { it == "blacklist movie 7 opensubtitlescom 123 Film.hr.srt" }, "${fake.calls}")
        assertTrue(fake.calls.none { it.contains("Film.da.srt") }, "${fake.calls}")
        assertTrue(db.subtitleCheckQueries.settledByPath("$dir/Film (2020)/Film.da.srt").executeAsOneOrNull() != null, "the right one is kept")
        val before = fake.calls.size
        steering.act("film", filmVideo)
        assertEquals(before, fake.calls.size, "nothing is done twice for the same file: ${fake.calls}")
    }

    private fun syncCalls() = fake.calls.count { it.startsWith("sync ") }
    private fun defer(on: Boolean) = runBlocking { config.update(config.current.copy(scan = config.current.scan.copy(deferWhilePlaying = on))) }

    @Test
    fun `an automatic sync waits while a TV plays and the defer switch is on`() = runBlocking {
        defer(true); steering.playing = { true }
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertEquals(0, syncCalls(), "${fake.calls}")
    }

    @Test
    fun `an automatic sync goes ahead while a TV plays and the defer switch is off`() = runBlocking {
        defer(false); steering.playing = { true }
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertEquals(1, syncCalls(), "${fake.calls}")
    }

    @Test
    fun `a press on a fix button moves the file while a TV plays and the defer switch is on`() = runBlocking {
        bazarrFixesTheLateOne()
        defer(true); steering.playing = { true }
        config.update(config.current.copy(subtitleCheck = config.current.subtitleCheck.copy(action = "report")))
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertEquals(0, syncCalls(), "${fake.calls}")
        steering.fixGroup(FitGroup.SHIFT); waitFor(FitGroup.SHIFT)
        assertEquals(1, fake.calls.count { it.startsWith("shift ") }, "${fake.calls}")
    }

    @Test
    fun `ask proposes and an approval does it`() = runBlocking {
        config.update(config.current.copy(subtitleCheck = config.current.subtitleCheck.copy(action = "ask")))
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertEquals(emptyList(), fake.calls)
        val waiting = steering.waiting()
        assertEquals(setOf("sync", "blacklist"), waiting.map { it.action }.toSet())
        assertTrue(steering.approve(waiting.first { it.action == "blacklist" }.id))
        assertTrue(fake.calls.any { it.startsWith("blacklist movie 7") }, "${fake.calls}")
        assertTrue(steering.dismiss(waiting.first { it.action == "sync" }.id))
        assertEquals(emptyList(), steering.waiting())
    }

    @Test
    fun `report does nothing and hides nothing`() = runBlocking {
        config.update(config.current.copy(subtitleCheck = config.current.subtitleCheck.copy(action = "report")))
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertEquals(emptyList(), fake.calls)
        assertTrue(SubtitleVerdicts.isOffered("Film.hr.srt"))
        val would = BazarrSteering.preview(db.subtitleCheckQueries.allChecks().executeAsList())
        assertEquals(BazarrSteering.FixPreview(sync = 1, replace = 1, move = 0, ask = 0, hide = 2), would, "the report run says what Fix it would do: the 50 s late one is hidden too until synced")
    }

    @Test
    fun `with no budget left nothing is blacklisted`() = runBlocking {
        config.update(config.current.copy(subtitleCheck = config.current.subtitleCheck.copy(dailyDownloadBudget = 0)))
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertTrue(fake.calls.none { it.startsWith("blacklist") }, "${fake.calls}")
        assertTrue(fake.calls.any { it.startsWith("sync") }, "a sync costs no download: ${fake.calls}")
    }

    @Test
    fun `a blind upgrade over a settled subtitle is undone with the kept copy`() = runBlocking {
        write(filmVideo, "placeholder")
        val ref = episodeCues(3)
        val good = srt(ref)
        write("$dir/Film (2020)/Film.da.srt", good)
        embed(filmVideo, ref)
        fake.movies = listOf(BazarrMovie(title = "Film", path = "/media/movies/Film (2020)/Film.mkv", imdbId = "tt0000001", radarrId = 7))
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertTrue(fake.calls.isEmpty())
        // Bazarr's upgrade writes another episode's subtitle over the same file name.
        write("$dir/Film (2020)/Film.da.srt", srt(episodeCues(4)) + "\n")
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertTrue(fake.calls.any { it == "upload movie 7 da" }, "${fake.calls}")
        assertEquals(good, fake.uploads.single().second.decodeToString())
        assertTrue(fake.calls.none { it.startsWith("blacklist") || it.startsWith("delete") }, "a restore is not followed by a removal: ${fake.calls}")
    }

    @Test
    fun `a subtitle that belongs to the next episode is given to it`() = runBlocking {
        write(ep(1), "one"); write(ep(2), "two")
        val c1 = episodeCues(11); val c2 = episodeCues(12)
        embed(ep(1), c1); embed(ep(2), c2)
        write("$dir/Show/Season 1/Show.S01E01.da.srt", srt(c2))
        fake.series = listOf(BazarrSeries(title = "Show", path = "/media/series/Show", tvdbId = 42, sonarrSeriesId = 5))
        fake.episodes = listOf(
            BazarrEpisode(title = "One", path = "/media/series/Show/Season 1/Show.S01E01.mkv", season = 1, episode = 1, sonarrSeriesId = 5, sonarrEpisodeId = 101),
            BazarrEpisode(title = "Two", path = "/media/series/Show/Season 1/Show.S01E02.mkv", season = 1, episode = 2, sonarrSeriesId = 5, sonarrEpisodeId = 102),
        )
        val out = checks.checkVideo(show(), ep(1), SubtitleCheckService.Mode.INLINE)
        assertEquals("other_episode", out.rows.single().verdict)
        assertEquals("S01E02", out.rows.single().match_label)
        steering.act("show", ep(1))
        assertTrue(fake.calls.any { it == "upload episode 102 da" }, "${fake.calls}")
        assertTrue(fake.calls.any { it == "delete episode 101 Show.S01E01.da.srt" }, "not from Bazarr, so deleted rather than blacklisted: ${fake.calls}")
    }

    // ── Phase 302 ─────────────────────────────────────────────────────────────────────────────

    private fun rows() = db.subtitleCheckQueries.allChecks().executeAsList()

    @Test
    fun `each verdict is one cause and severity is what a viewer meets`() = runBlocking {
        filmWithThree()
        write("$dir/Film (2020)/Film.sv.srt", srt(episodeCues(1).map { Cue(it.startMs + 1_200, it.endMs + 1_200) }))
        config.update(config.current.copy(subtitleCheck = config.current.subtitleCheck.copy(action = "report")))
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        val by = rows().associate { it.language to FitGroup.of(it) }
        assertEquals(mapOf<String?, FitGroup?>("da" to null, "en" to FitGroup.SHIFT, "hr" to FitGroup.WRONG, "sv" to FitGroup.SLIGHT), by)
        val shift = rows().filter { FitGroup.of(it) == FitGroup.SHIFT }
        assertEquals("critical", FitGroup.severity(FitGroup.SHIFT, shift, reportOnly = true), "on Only report every one is offered")
        assertEquals("warning", FitGroup.severity(FitGroup.SHIFT, shift, reportOnly = false), "hidden once the switch says Fix it")
        assertEquals("info", FitGroup.severity(FitGroup.SLIGHT, rows().filter { FitGroup.of(it) == FitGroup.SLIGHT }, reportOnly = true))
    }

    private suspend fun waitFor(group: FitGroup) { repeat(200) { if (steering.run(group.id) == null) return; delay(20) } }

    @Test
    fun `a press fixes the group through Bazarr whatever the mode`() = runBlocking {
        bazarrFixesTheLateOne()
        config.update(config.current.copy(subtitleCheck = config.current.subtitleCheck.copy(action = "report")))
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertEquals(emptyList(), fake.calls, "Only report does nothing by itself")
        val run = steering.fixGroup(FitGroup.SHIFT)
        assertEquals(1, run?.total)
        waitFor(FitGroup.SHIFT)
        // FR-302-8 — the 50 s late file is moved 50 s earlier (a negative amount), not synced; the check after finds it in sync (acceptance 7).
        assertEquals(1, fake.calls.size, "${fake.calls}")
        val by = fake.calls.single().substringAfter("shift movie 7 en Film.en.srt by=").toLong()
        assertTrue(by in -50_300..-49_700, "late by 50 s means moved earlier by about 50 s: ${fake.calls}")
        assertEquals("in_sync", rows().single { it.language == "en" }.verdict)
        // The wrong one is a group of its own, replaced through Bazarr's blacklist.
        steering.fixGroup(FitGroup.WRONG); waitFor(FitGroup.WRONG)
        assertTrue(fake.calls.contains("blacklist movie 7 opensubtitlescom 123 Film.hr.srt"), "${fake.calls}")
    }

    @Test
    fun `a moved subtitle that is still off is replaced and never moved twice`() = runBlocking {
        // Bazarr moves it, but only 30 s of the 50.
        fake.onShift = { name, _ -> shiftFile(name, -30_000) }
        config.update(config.current.copy(subtitleCheck = config.current.subtitleCheck.copy(action = "ask")))
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        steering.act("film", filmVideo)
        assertTrue(steering.waiting().any { it.action == "sync" }, "Ask me first proposes the sync")
        val late = rows().single { it.language == "en" }
        assertEquals(FixWords.SHIFTED, steering.fixRow(late).words, "a press is not held back by the waiting proposal")
        assertTrue(steering.waiting().none { it.sidecar_path == late.sidecar_path }, "the proposal is answered")
        // The press checked the file as Bazarr left it: still 20 s off, so it is replaced (deleted through Bazarr: it did not come from Bazarr).
        val now = rows().single { it.language == "en" }
        assertEquals(FitGroup.SHIFT, FitGroup.of(now))
        // A press made on the row as it was before the move says the check has not run.
        assertEquals(FixWords.WAIT_FOR_CHECK, steering.fixRow(late).words)
        assertTrue(steering.fixRow(now).done)
        assertEquals(1, fake.calls.count { it.startsWith("shift") }, "${fake.calls}")
        assertTrue(fake.calls.contains("delete movie 7 Film.en.srt"), "${fake.calls}")
        assertNull(steering.run(FitGroup.SHIFT.id))
    }

    /** A 50 s late file in the `speed` group (its scale says 4 % off), as the check would have judged one. */
    private fun speedRow(r: dev.jellystructure.db.Subtitle_check) = r.copy(scale = 1.04, drift_ms_per_hour = 4_000)

    @Test
    fun `a sync Bazarr rejects is not done and never makes the next press wait`() = runBlocking {
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        val row = speedRow(rows().single { it.language == "en" })
        val before = FileIo.readBytes(Path(row.sidecar_path)).decodeToString()
        val first = steering.fixRow(row)
        assertListed(first)
        assertTrue(!first.done)
        assertEquals(FixWords.COULDNT_LINE_UP, first.words)
        assertEquals(before, FileIo.readBytes(Path(row.sidecar_path)).decodeToString(), "the file is unchanged")
        assertEquals("failed", db.subtitleCheckQueries.lastAttempt(row.sidecar_path, "sync").executeAsOne().state)
        // The next press goes on to the replacement (speed) and never answers "Waiting for the check".
        val second = steering.fixRow(row)
        assertListed(second)
        assertEquals(FixWords.REPLACED_REMOVED, second.words)
        assertEquals(1, syncCalls(), "Bazarr is not asked to sync the same unchanged file again: ${fake.calls}")
    }

    @Test
    fun `a slight subtitle whose sync is rejected is left alone press after press`() = runBlocking {
        filmWithThree()
        write("$dir/Film (2020)/Film.sv.srt", srt(episodeCues(1).map { Cue(it.startMs + 1_200, it.endMs + 1_200) }))
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        val row = rows().single { it.language == "sv" }
        assertEquals(FitGroup.SLIGHT, FitGroup.of(row))
        assertEquals(FixWords.COULDNT_LINE_UP, steering.fixRow(row).words)
        assertEquals(FixWords.COULDNT_LINE_UP, steering.fixRow(row).words)
        assertEquals(1, syncCalls(), "${fake.calls}")
        assertTrue(fake.calls.none { it.startsWith("delete") || it.startsWith("blacklist") }, "a readable file is not replaced: ${fake.calls}")
    }

    @Test
    fun `a sync recorded earlier on a file that is unchanged since counts for nothing`() = runBlocking {
        filmWithThree()
        bazarrFixesTheLateOne()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        val late = rows().single { it.language == "en" }
        // What production holds: a sync logged `done` at the call, the file untouched (Bazarr rejected it later), the check never rerun.
        db.subtitleCheckQueries.insertAction("sync", "done", "film", filmVideo, late.sidecar_path, "en", null, null, 0, "hash=${late.content_hash};reference=s:0;max=120", late.checked_at + 5, late.checked_at + 5)
        assertEquals(FixWords.SHIFTED, steering.fixRow(late).words, "the group's own tool is tried, and no wait is answered")
    }

    @Test
    fun `a speed subtitle whose recorded sync changed nothing goes on to a replacement`() = runBlocking {
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        val late = rows().single { it.language == "en" }
        db.subtitleCheckQueries.insertAction("sync", "done", "film", filmVideo, late.sidecar_path, "en", null, null, 0, "hash=${late.content_hash};reference=s:0;max=120", late.checked_at + 5, late.checked_at + 5)
        assertEquals(FixWords.REPLACED_REMOVED, steering.fixRow(speedRow(late)).words)
        assertEquals(0, syncCalls(), "${fake.calls}")
    }

    @Test
    fun `a check row for a video no longer in the library is in no group`() = runBlocking {
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        assertEquals(setOf(FitGroup.SHIFT, FitGroup.WRONG), rows().mapNotNull { FitGroup.of(it) }.toSet())
        assertEquals(0, checks.dropGone(), "a title still in the library keeps its rows")
        store.addOrUpdate(film().copy(missingFromSource = true))
        assertEquals(true, store.deleteItem("film"))
        assertEquals(3, checks.dropGone())
        assertEquals(emptyList(), rows().mapNotNull { FitGroup.of(it) })
    }

    @Test
    fun `a Bazarr that lists no film marks nothing`() = runBlocking {
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        fake.movies = emptyList()
        assertEquals(emptySet(), steering.unknownToBazarr(rows()), "an empty list tells nothing: Bazarr may be down")
    }

    @Test
    fun `a film missing from a Bazarr that knows others is marked`() = runBlocking {
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        fake.movies = listOf(BazarrMovie(title = "Other", path = "/media/movies/Other (2019)/Other.mkv", imdbId = "tt0000009", radarrId = 9))
        assertEquals(rows().map { it.sidecar_path }.toSet(), steering.unknownToBazarr(rows()))
    }

    @Test
    fun `an episode missing from a series Bazarr knows is marked`() = runBlocking {
        misfiledEpisode()
        fake.episodes = fake.episodes.filter { it.episode == 2 }
        assertEquals(setOf(episodeRow().sidecar_path), steering.unknownToBazarr(rows()))
    }

    @Test
    fun `the move asks Bazarr for each part with its sign`() {
        assertEquals("shift_offset(h=0,m=-1,s=-47,ms=-500)", shiftOffsetMod(-107_500))
        assertEquals("shift_offset(h=1,m=1,s=1,ms=250)", shiftOffsetMod(3_661_250))
        assertEquals("shift_offset(h=0,m=0,s=0,ms=0)", shiftOffsetMod(0))
    }

    // ── DEB-6732 — a press is a run, and every subtitle says what happened to it ──────────────────

    private fun budget(n: Int) = runBlocking { config.update(config.current.copy(subtitleCheck = config.current.subtitleCheck.copy(dailyDownloadBudget = n))) }

    /** Show S01E01 holds the subtitle of S01E02 (an `episode` group row); [source] says Bazarr placed it, so a replace is a blacklist. */
    private suspend fun misfiledEpisode(source: Boolean = false, destinationHasGood: Boolean = false, episodesInBazarr: Int = 2, seriesInBazarr: Boolean = true) {
        write(ep(1), "one"); write(ep(2), "two")
        val c1 = episodeCues(11); val c2 = episodeCues(12)
        embed(ep(1), c1); embed(ep(2), c2)
        write("$dir/Show/Season 1/Show.S01E01.da.srt", srt(c2))
        fake.series = if (seriesInBazarr) listOf(BazarrSeries(title = "Show", path = "/media/series/Show", tvdbId = 42, sonarrSeriesId = 5)) else emptyList()
        fake.episodes = listOf(
            BazarrEpisode(title = "One", path = "/media/series/Show/Season 1/Show.S01E01.mkv", season = 1, episode = 1, sonarrSeriesId = 5, sonarrEpisodeId = 101),
            BazarrEpisode(title = "Two", path = "/media/series/Show/Season 1/Show.S01E02.mkv", season = 1, episode = 2, sonarrSeriesId = 5, sonarrEpisodeId = 102),
        ).take(episodesInBazarr)
        if (source) fake.history = listOf(BazarrHistoryRow(action = 1, provider = "opensubtitlescom", subsId = "9", subtitlesPath = "/media/series/Show/Season 1/Show.S01E01.da.srt", sonarrEpisodeId = 101))
        if (destinationHasGood) {
            write("$dir/Show/Season 1/Show.S01E02.da.srt", srt(c2))
            checks.checkVideo(show(), ep(2), SubtitleCheckService.Mode.INLINE)
        }
        checks.checkVideo(show(), ep(1), SubtitleCheckService.Mode.INLINE)
    }

    private fun episodeRow() = rows().single { it.video_path == ep(1) }

    private fun assertListed(o: FixOutcome) = assertTrue(FixWords.isListed(o), "not on FR-5's list: ${o.words}")

    @Test
    fun `a press on a film answers with a reason from the list on every path that does nothing`() = runBlocking {
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        val late = rows().single { it.language == "en" }
        val wrong = rows().single { it.language == "hr" }
        fun not(words: String, o: FixOutcome) { assertListed(o); assertTrue(!o.done, "${o.words}"); assertEquals(words, o.words) }

        not(FixWords.GONE, steering.fixRow(late.copy(item_id = "nope")))
        not(FixWords.LEFT_GROUP, steering.fixRow(late.copy(verdict = "in_sync")))
        budget(0)
        not(FixWords.BUDGET, steering.fixRow(wrong))
        budget(50)
        bazarrFixesTheLateOne()
        assertEquals(FixWords.SHIFTED, steering.fixRow(late).words)
        not(FixWords.WAIT_FOR_CHECK, steering.fixRow(late))
        assertEquals(FixWords.REPLACED_BLACKLISTED, steering.fixRow(wrong).words)
        not(FixWords.ALREADY_DONE, steering.fixRow(wrong))
        config.update(config.current.copy(bazarr = null))
        not(FixWords.NOT_CONNECTED, steering.fixRow(late))
    }

    @Test
    fun `a call Bazarr refuses is answered as an error naming the call`() = runBlocking {
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        fake.refusing = true
        val sync = steering.fixRow(rows().single { it.language == "en" })
        val replace = steering.fixRow(rows().single { it.language == "hr" })
        assertListed(sync); assertListed(replace)
        assertEquals("Bazarr answered an error: the move was not accepted", sync.words)
        assertEquals("Bazarr answered an error: the blacklist was not accepted", replace.words)
        assertTrue(!sync.done && !replace.done)
    }

    @Test
    fun `a film Bazarr does not know says so`() = runBlocking {
        filmWithThree()
        fake.movies = emptyList()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        val o = steering.fixRow(rows().single { it.language == "en" })
        assertListed(o)
        assertEquals(FixWords.NO_FILM, o.words)
    }

    @Test
    fun `a sync of a drifting subtitle says it fixed the speed`() = runBlocking {
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        bazarrFixesTheLateOne()
        val late = rows().single { it.language == "en" }
        assertEquals(FixWords.SYNCED_SPEED, steering.fixRow(speedRow(late)).words)
    }

    @Test
    fun `a press on a misfiled subtitle answers with a reason from the list on every path that does nothing`() = runBlocking {
        fun not(words: String, o: FixOutcome) { assertListed(o); assertTrue(!o.done, "${o.words}"); assertEquals(words, o.words) }
        // Bazarr placed the file and the budget is spent, so the replace after the move says so and the move's own reason is the answer.
        misfiledEpisode(source = true)
        budget(0)
        val r = episodeRow()
        assertEquals("other_episode", r.verdict)
        not(FixWords.NO_MATCH, steering.fixRow(r.copy(match_video_path = null)))
        platform.posix.remove(r.sidecar_path)
        not(FixWords.UNREADABLE, steering.fixRow(r))
        assertEquals(emptyList(), fake.calls, "nothing was asked of Bazarr")
    }

    @Test
    fun `a press on a series or an episode Bazarr does not know says which`() = runBlocking {
        misfiledEpisode(seriesInBazarr = false)
        assertEquals(FixWords.NO_SERIES, steering.fixRow(episodeRow()).also { assertListed(it) }.words)
    }

    @Test
    fun `a press whose own episode is not in Bazarr says so`() = runBlocking {
        misfiledEpisode(episodesInBazarr = 0)
        assertEquals(FixWords.NO_EPISODE, steering.fixRow(episodeRow()).also { assertListed(it) }.words)
    }

    @Test
    fun `a misfiled subtitle whose episode is not in Bazarr says so`() = runBlocking {
        misfiledEpisode(source = true, episodesInBazarr = 1)
        budget(0)
        assertEquals(FixWords.DEST_NOT_IN_BAZARR, steering.fixRow(episodeRow()).also { assertListed(it) }.words)
    }

    @Test
    fun `a misfiled subtitle whose episode already has a good one says so`() = runBlocking {
        misfiledEpisode(source = true, destinationHasGood = true)
        budget(0)
        val o = steering.fixRow(episodeRow())
        assertListed(o)
        assertEquals(FixWords.DEST_HAS_GOOD, o.words)
    }

    @Test
    fun `a misfiled subtitle is moved and then searched again for and a second press says it is done`() = runBlocking {
        misfiledEpisode(source = true)
        val o = steering.fixRow(episodeRow())
        assertListed(o)
        assertEquals("moved to S01E02, then searched again for this one", o.words)
        assertTrue(fake.calls.any { it == "upload episode 102 da" } && fake.calls.any { it.startsWith("blacklist episode 101") }, "${fake.calls}")
        assertEquals(FixWords.ALREADY_DONE, steering.fixRow(episodeRow()).words)
    }

    @Test
    fun `a misfiled subtitle that did not come from Bazarr is moved and removed`() = runBlocking {
        misfiledEpisode()
        assertEquals("moved to S01E02, then searched again for this one", steering.fixRow(episodeRow()).words)
        assertTrue(fake.calls.contains("delete episode 101 Show.S01E01.da.srt"), "${fake.calls}")
    }

    private suspend fun runsOf(log: ActivityLog) = log.runSummaries().filter { it.scope == SubtitleFixRuns.SCOPE }
    private suspend fun waitForRun(log: ActivityLog, n: Int) { repeat(300) { if (runsOf(log).count { it.finishedAt != null } >= n) return; delay(20) } }

    @Test
    fun `a press is a run in the activity log with one line per subtitle`() = runBlocking {
        val log = ActivityLog("$dir/activity.json", WsBroadcaster(), scope)
        Logger.activityLog = log
        val changed = ArrayList<String>()
        steering.onFixChanged = { changed += it }
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        val run = steering.fixGroup(FitGroup.WRONG, by = "tester")
        assertEquals(1, run?.total)
        assertEquals(1, runsOf(log).size, "the run is in the log before the press answers")
        assertNull(runsOf(log).single().finishedAt)
        waitForRun(log, 1)
        val summary = runsOf(log).single()
        assertEquals("admin", summary.trigger)
        assertEquals("finished", summary.outcome)
        assertEquals("wrong", SubtitleFixRuns.groupOf(summary.runId))
        val lines = log.list(1, 100, null, null, summary.runId, null).entries
        val subtitleLines = lines.filter { it.step != null }
        assertEquals(1, subtitleLines.size, "one line per subtitle: ${lines.map { it.message }}")
        assertEquals(SubtitleFixRuns.STEP_DONE, subtitleLines.single().step)
        assertEquals("Film · hr · Film.hr.srt — replaced: blacklisted, searching again", subtitleLines.single().message)
        assertTrue(lines.any { it.message.contains("pressed by tester") }, "who pressed it is in the run: ${lines.map { it.message }}")
        assertEquals(listOf("wrong", "wrong"), changed, "once after the subtitle and once at the end")
        // Again: the same file's content was already acted on, so the run is one not-done line with its reason, and the page keeps it.
        steering.fixGroup(FitGroup.WRONG)
        waitForRun(log, 2)
        val last = SubtitleFixRuns.last(log, listOf("wrong", "shift"))
        assertEquals(setOf("wrong"), last.keys)
        assertEquals(SubtitleFixRuns.Tally(0, 1, FixWords.ALREADY_DONE, 1), last.getValue("wrong").tally)
        assertTrue(last.getValue("wrong").runId != summary.runId, "the newest finished press, not the first")
    }

    @Test
    fun `a press that finds the group already being fixed starts no second run`() = runBlocking {
        val log = ActivityLog("$dir/activity.json", WsBroadcaster(), scope)
        Logger.activityLog = log
        filmWithThree()
        checks.checkVideo(film(), filmVideo, SubtitleCheckService.Mode.INLINE)
        assertTrue(steering.fixGroup(FitGroup.WRONG) != null)
        assertNull(steering.fixGroup(FitGroup.WRONG), "the second press is refused")
        waitForRun(log, 1)
        assertEquals(1, runsOf(log).size)
    }
}
