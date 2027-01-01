package dev.jellystructure.autofetch

import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.db.closeLastDatabaseForTests
import dev.jellystructure.db.createDatabase
import dev.jellystructure.filefix.PosixFileFixShell
import kotlinx.coroutines.runBlocking

/** DEB-2476 — the stand-in corpus the engine tests run against: `Dagbók` and `Royndin` on `varpid.example.fo`, the manifests on `media.example.fo`. */
class FakeClock : LaneClock {
    var ms = 0L
    var wall = 1_800_000_000L
    override fun nowSec() = wall + ms / 1000
    override fun monoMs() = ms
    override suspend fun sleepMs(ms: Long) { this.ms += ms }
    fun advanceHours(h: Long) { ms += h * 3_600_000L }
}

/** A site the test serves itself. Records every request with the clock reading, so pacing and "listing only" are assertions. */
class StandInSite(private val clock: FakeClock) : Transport {
    val requests = ArrayList<Pair<String, Long>>()
    /** Days of October 2026 on the page, newest first as a broadcaster lists them. */
    var days: List<Int> = (16..27).toList().reversed()
    /** DEB-3695 — when set, Dagbók lists exactly these (item number as in its link, the date the page prints), in this order: an item can be re-dated or re-uploaded. */
    var dagbokItems: List<Pair<Int, String>>? = null
    var listingStatus = 200
    var listingHeaders: Map<String, String> = emptyMap()
    var empty = false
    /** DEB-8877 (FR-17.8) — the class Dagbók's list items carry (`ep`), and the days its dates are printed later than they are: a markup change, and a page that re-dates its items. */
    var listingClass = "ep"
    var dateShift = 0
    var drm = false
    var badMedia: Set<Int> = emptySet()
    var onlyOnePage = false
    /** DEB-2698 — the master playlist is served from a redirect to this host (a CDN edge); the reply says where it ended. */
    var masterEdge: String? = null
    /** Extra `<li>` markup appended to Dagbók's list (a second item on a date already used). */
    var extraItems = ""
    /** DEB-2478 — markup after Dagbók's list (a player config that names the media host, which `probe` may then reach). */
    var listingExtra = ""
    /** DEB-3643 — markup inside each Dagbók item page's `<html>`, after its `var media` script (the site's own player script, and another site's). */
    var itemExtra = ""
    /** DEB-4341 — characters of comment lines before each Dagbók item page's `var media` inside its one inline script, so the id sits past the 1.5 kB cut. */
    var itemPadding = 0
    var robots = "User-agent: *\nDisallow: /private\n"
    /** Royndin: year-seasons with a title like `Royndin 2026 · 1. partur`. */
    var royndinParts: List<Int> = listOf(1, 2, 3)

    /** DEB-3567 — Kvøldbók, a programme that airs more than once a day: (item number, as the page prints the date), newest first. */
    var kvoldbok: List<Pair<Int, String>> = listOf(
        5 to "5. Nov. 2026 6.00 | 25m", 4 to "3. Nov. 2026 21.00 | 25m", 3 to "3. Nov. 2026 18.30 | 25m", 2 to "3. Nov. 2026 6.00 | 25m", 1 to "2. Nov. 2026 18.30 | 25m",
    )

    fun kvoldbokListing(): String = kvoldbok.joinToString("\n", "<html><body><h1>Kvøldbók</h1><p class=\"about\">Tíðindi dagliga.</p><img class=\"poster\" src=\"/img/kvoldbok.jpg\"><ul>", "</ul></body></html>") { (n, at) ->
        """<li class="ep"><a href="/sendingar/kvoldbok/$n">Kvøldbók · $n</a><span class="when">$at</span><p>Lýsing $n</p></li>"""
    }

    /** DEB-8046 (DEB-8045) — Nordvest on `play.example.dk`: a series that has just started. Its second state, `nordvest-2`, adds `S1:E2` (published 2026-12-13). */
    var nordvestEpisodes: Int = 1

    fun nordvestListing(): String = (nordvestEpisodes downTo 1).joinToString("\n", "<html><body><h1>Nordvest</h1><ul>", "</ul></body></html>") { n ->
        val day = when (n) { 1 -> "06"; 2 -> "13"; else -> "20" }
        """<li class="ep" data-id="NV$n"><a href="/serier/nordvest/$n">Nordvest S1:E$n</a><time datetime="2026-12-$day">$day.12.2026</time></li>"""
    }

    fun nonRobots() = requests.filter { !it.first.endsWith("/robots.txt") }.map { it.first }
    fun reset() = requests.clear()

    private fun month(d: Int) = "oktober"

    fun dagbokListing(): String {
        if (empty) return "<html><body><h1>Dagbók</h1><p class=\"about\">Dagligur tátturin.</p><ul></ul></body></html>"
        val shown = (dagbokItems ?: days.map { it to "2026-10-$it" }).let { if (onlyOnePage) it.take(1) else it }
        val items = shown.joinToString("\n") { (d, date0) ->
            val date = if (dateShift == 0) date0 else "2026-10-${d + dateShift}"
            """<li class="$listingClass"><a href="/sendingar/dagbok/$d">Dagbók · $d. oktober</a><time datetime="$date">$d.10.2026</time><p>Lýsing $d</p></li>"""
        }
        return """<html><body><h1>Dagbók</h1><p class="about">Dagligur tátturin.</p><img class="poster" src="/img/dagbok.jpg"><ul>$items$extraItems</ul>$listingExtra</body></html>"""
    }

    fun royndinListing(): String = royndinParts.joinToString("\n", "<html><body><h1>Royndin</h1><ul>", "</ul></body></html>") { n ->
        """<li class="ep" data-id="R$n"><a href="/sendingar/royndin/$n">Royndin 2026 · $n. partur</a><time datetime="2026-0${n}-10">10.0$n.2026</time></li>"""
    }

    private val master = """#EXTM3U
#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,AUDIO="a"
low.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=4000000,RESOLUTION=1920x1080,AUDIO="a"
high.m3u8
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="fo",LANGUAGE="fo",DEFAULT=YES,URI="audio.m3u8"
"""

    /** DEB-3613 (FR-3.6) — when set (`s=ok`), the media host answers `403` to a request that does not carry that cookie. */
    var mediaNeedsCookie: String? = null
    /** Every request with the `Cookie:` header it carried (null = none), in order. */
    val cookiesSeen = ArrayList<Pair<String, String?>>()
    /** DEB-8876 (FR-17.7) — what the media host answers a request it refuses (`mediaNeedsCookie` not carried): `403` as DEB-3613 had it, or a `404` as DR does. */
    var gatedStatus = 403
    /** DEB-3613 — a media host that answers `403` whatever is sent (the session has run out). */
    var mediaRefusesAll = false

    private fun gated(url: String, cookie: String?): Boolean {
        if (Urls.host(url) != "media.example.fo") return false
        if (mediaRefusesAll) return true
        val need = mediaNeedsCookie ?: return false
        return cookie?.contains(need) != true
    }

    override suspend fun get(url: String): HttpReply = get(url) { null }

    override suspend fun get(url: String, cookieFor: (String) -> String?): HttpReply {
        val cookie = cookieFor(url)
        cookiesSeen += url to cookie
        if (gated(url, cookie)) { requests += url to clock.ms; return HttpReply(gatedStatus, emptyMap(), "") }
        return serve(url)
    }

    private fun serve(url: String): HttpReply {
        requests += url to clock.ms
        val path = Urls.path(url)
        return when {
            path == "/robots.txt" -> HttpReply(200, emptyMap(), robots)
            path == "/sendingar/dagbok" -> if (listingStatus != 200) HttpReply(listingStatus, listingHeaders, "") else HttpReply(200, emptyMap(), dagbokListing())
            path == "/sendingar/kvoldbok" -> HttpReply(200, emptyMap(), kvoldbokListing())
            path.startsWith("/sendingar/kvoldbok/") -> HttpReply(200, emptyMap(), "<html><script>var media = 'KV${path.substringAfterLast('/')}';</script></html>")
            Urls.host(url) == "play.example.dk" && path == "/serier/nordvest" -> HttpReply(200, emptyMap(), nordvestListing())
            path == "/sendingar/royndin" -> HttpReply(200, emptyMap(), royndinListing())
            path.startsWith("/sendingar/dagbok/") -> {
                val d = path.substringAfterLast('/').toInt()
                val media = if (d in badMedia) "../etc/passwd" else "DOV73$d"
                HttpReply(200, emptyMap(), "<html><script>${"// filler filler filler filler filler filler filler filler\n".repeat(itemPadding / 56)}var media = '$media';\n// end</script>$itemExtra</html>")
            }
            path == "/js/player.js" -> HttpReply(200, mapOf("Content-Type" to "application/javascript"), "function url(media){ return 'https://media.example.fo/' + media + '/master.m3u8'; } <p>not html</p>" + "x".repeat(70_000))
            path.endsWith("/master.m3u8") -> HttpReply(200, emptyMap(), if (drm) master + "#EXT-X-KEY:METHOD=SAMPLE-AES,KEYFORMAT=\"com.apple.streamingkeydelivery\",URI=\"skd://x\"\n" else master, masterEdge?.let { "https://$it/video/x.smil/playlist.m3u8" })
            else -> HttpReply(404, emptyMap(), "")
        }
    }
}

class FakeTools(private val clock: FakeClock, private val dir: String) : MediaTools {
    /** DEB-8875 (FR-17.4) — what runs a `script` recipe part; null = no sandbox. */
    var scriptHost: ScriptHost? = null
    override val scripts: ScriptHost? get() = scriptHost
    var downloads = ArrayList<Pair<String, Long>>()
    var overlapping = false
    private var active = 0
    var audioLanguage = "fao"
    var first = "Tracks"
    var duration = 1800.0
    var failDownload = false
    /** What a successful download reports back, like the subtitle note of FR-6.4 (DEB-2872). */
    var downloadNote = ""
    /** Called with the work path just before the download "finishes" — lets a test put something at the final path. */
    var onDownload: (String) -> Unit = {}

    val probed = ArrayList<String>()

    // ---- DEB-2480 — yt-dlp, as the fake binds it ----
    /** The entries yt-dlp's flat playlist gives: (id, url, title, upload_date). Newest first. */
    var ytdlpEntries: List<List<String>> = (16..27).toList().reversed().map { d -> listOf("N$d", "https://varpid.example.fo/sendingar/dagbok/$d", "Dagbók · $d. oktober", "202610$d") }
    var ytdlpListingOut: YtDlpOutput? = null
    var ytdlpInfoOut: YtDlpOutput? = null
    var ytdlpFail: ToolResult? = null
    val ytdlpListings = ArrayList<String>()
    val ytdlpInfos = ArrayList<String>()
    val ytdlpDownloads = ArrayList<YtDlpDownload>()

    /** DEB-3613 — the `cookies.txt` each yt-dlp read and download was handed (null = none), in order. */
    val ytdlpCookies = ArrayList<String?>()
    val probeCookies = ArrayList<String?>()

    override suspend fun ytdlpListing(url: String, cookies: String?): YtDlpOutput {
        ytdlpCookies += cookies
        ytdlpListings += url
        return ytdlpListingOut ?: YtDlpOutput(true, body = """{"_type":"playlist","entries":[""" + ytdlpEntries.joinToString(",") { e ->
            """{"id":"${e[0]}","url":"${e[1]}","title":"${e[2]}","upload_date":${if (e[3].isBlank()) "null" else "\"${e[3]}\""}}"""
        } + "]}")
    }

    /** DEB-3407 — an item's own date answer, by link: a `--print` line of the three fields; the default is none of them. */
    var ytdlpDateOf: (String) -> String? = { null }
    val ytdlpDateReads = ArrayList<String>()
    /** DEB-3839 — when set, every item date read answers this (a failure, say) instead of [ytdlpDateOf]. */
    var ytdlpDateOut: YtDlpOutput? = null

    override suspend fun ytdlpDate(url: String, cookies: String?): YtDlpOutput {
        ytdlpCookies += cookies
        ytdlpDateReads += url
        ytdlpDateOut?.let { return it }
        val d = ytdlpDateOf(url)
        return YtDlpOutput(true, body = if (d == null) "{}" else """{"upload_date":"$d"}""")
    }

    override suspend fun ytdlpInfo(url: String, cookies: String?): YtDlpOutput {
        ytdlpCookies += cookies
        ytdlpInfos += url
        return ytdlpInfoOut ?: YtDlpOutput(true, body = """{"id":"x","duration":$duration,"formats":[{"vcodec":"none","acodec":"mp4a"},{"vcodec":"avc1","acodec":"none"}]}""" +
            (ytdlpDateOf(url)?.let { "\n" + """{"upload_date":"$it"}""" } ?: ""))
    }

    override suspend fun ytdlpDownload(d: YtDlpDownload, stop: () -> Boolean): ToolResult {
        ytdlpDownloads += d
        ytdlpCookies += d.cookies
        downloads += d.link to clock.ms
        clock.ms += 5_000
        ytdlpFail?.let { return it }
        onDownload(d.outPath)
        PosixFileFixShell.writeText(d.outPath, "mkv:" + d.link)
        return ToolResult(true, downloadNote)
    }

    /** DEB-11817 — false makes every manifest probe (the proof's media read) find no video, while [download] is a separate switch, [failDownload]. */
    var probeOk = true
    override suspend fun probeManifest(url: String, text: String, kind: String, cookies: String?): ManifestFacts { probed += url; probeCookies += cookies; return ManifestFacts(probeOk, duration) }

    override suspend fun download(spec: DownloadSpec, stop: () -> Boolean): ToolResult {
        if (++active > 1) overlapping = true
        downloads += spec.manifestUrl to clock.ms
        clock.ms += 5_000
        active--
        if (failDownload) return ToolResult(false, "boom")
        onDownload(spec.outPath)
        PosixFileFixShell.writeText(spec.outPath, "mkv:" + spec.manifestUrl)
        return ToolResult(true, downloadNote)
    }

    override suspend fun inspect(path: String) = FileFacts(duration, listOf(audioLanguage), emptyList(), 1080, 1_900_000_000L)
    override suspend fun firstTopLevel(path: String) = first
    /** The numbering each thumbnail was asked for under (DEB-5432, FR-15.7). */
    val thumbnailNumberings = ArrayList<String>()
    override suspend fun thumbnail(path: String, durationSec: Double, out: String, numbering: String): Boolean { thumbnailNumberings += numbering; return PosixFileFixShell.writeText(out, "jpg") }
    /** The moments the fixed rule would pick, so a test can see them stored; [blackAt] is a moment every cut there refuses (FR-9.4). */
    var blackAt: Int? = null
    override suspend fun frameAt(path: String, atSec: Int, out: String): Boolean = atSec != blackAt && PosixFileFixShell.writeText(out, "jpg@$atSec")
    override suspend fun stills(path: String, durationSec: Double, outFiles: List<String>): List<Int> =
        outFiles.mapIndexedNotNull { i, f -> val at = (durationSec * (i + 1) / (outFiles.size + 1)).toInt(); if (frameAt(path, at, f)) at else null }
}

class FakeWorld(private val clock: FakeClock, val lib: String) : AutofetchWorld {
    var on = true
    var viewers = false
    val playingPaths = HashSet<String>()
    var kind = TmdbKind.SERIES
    var tmdbName: String? = "Royndin"
    var tmdbEps: List<TmdbEpisodeFact>? = emptyList()
    var sonarr: String? = null
    var tmdbCalls = 0
    /** DEB-8046 — what TMDB says of whether the series is still airing; null is *could not be reached* (the listing floor is then two). */
    var stillAiring: Boolean? = null
    val announced = ArrayList<Pair<String, String>>()
    val activities = ArrayList<String>()
    val histories = ArrayList<String>()
    val forgotten = ArrayList<String>()
    val stops = ArrayList<Pair<String, String>>()
    val images = ArrayList<String>()
    /** FR-9.3 — what an explicit re-sync of a season finds: per episode path. Null = the library has not got the series / TMDB unreachable. */
    var resync: (List<String>) -> Map<String, EpisodeAfterSync>? = { null }
    val resyncs = ArrayList<Triple<String, Int, Int>>()
    val runsStarted = ArrayList<String>()
    val runsEnded = ArrayList<String>()
    val activityRuns = ArrayList<Pair<String?, String>>()

    override fun enabled() = on
    override fun libraries() = listOf(LibraryMapping(jellyfinId = "tv", name = "TV", collectionType = "tvshows", localPath = lib))
    override fun nowSec() = clock.nowSec()
    override fun waitForViewers() = viewers
    override suspend fun episodePlaying(path: String) = path in playingPaths
    override suspend fun tmdbKind(id: Int): TmdbKind { tmdbCalls++; return kind }
    override suspend fun tmdbSeriesName(id: Int): String? { tmdbCalls++; return tmdbName }
    override suspend fun tmdbStillAiring(id: Int): Boolean? = stillAiring
    override suspend fun tmdbEpisodes(id: Int): List<TmdbEpisodeFact>? { tmdbCalls++; return tmdbEps }
    override suspend fun sonarrReason(tmdbId: Int?, seriesPath: String) = sonarr
    override suspend fun announce(path: String, updateType: String) { announced += path to updateType }
    override suspend fun history(path: String, text: String) { histories += text }
    override suspend fun activity(level: String, message: String, runId: String?) { activities += message; activityRuns += runId to message }
    override suspend fun activityStart(runId: String, trigger: String) { runsStarted += runId }
    override suspend fun activityEnd(runId: String) { runsEnded += runId }
    override suspend fun resyncSeason(seriesPath: String, tmdbId: Int, season: Int, episodePaths: List<String>): Map<String, EpisodeAfterSync>? {
        resyncs += Triple(seriesPath, tmdbId, season); return resync(episodePaths)
    }
    override fun stillsDir() = "${lib.substringBeforeLast('/')}/stills"
    override suspend fun forgetEpisode(path: String) { forgotten += path }
    override suspend fun fetchImage(url: String, dest: String, lane: SiteLane): Boolean { images += url; return PosixFileFixShell.writeText(dest, "img") }
    override suspend fun notifySiteStopped(site: String, reason: String) { stops += site to reason }
    /** DEB-11810 — the webhook's `autofetch_fetcher_sign_in`: (fetcher, site, sentence), once per entry into *Can't sign in*. */
    val signIns = ArrayList<Triple<String, String, String>>()
    override suspend fun notifyFetcherSignIn(fetcher: String, site: String, sentence: String) { signIns += Triple(fetcher, site, sentence) }
    /** DEB-11810 — the webhook's `autofetch_fetcher_waiting`: (fetcher, site, sentence), once per entry into *Waiting for you*. */
    val waitings = ArrayList<Triple<String, String, String>>()
    override suspend fun notifyFetcherWaiting(fetcher: String, site: String, sentence: String) { waitings += Triple(fetcher, site, sentence) }
}

/** Everything one engine test needs: a real SQLite file, a real temp library, and the fakes. */
class Harness {
    val dir = "/tmp/autofetch-engine-${platform.posix.getpid()}-${platform.posix.rand()}"
    val lib = "$dir/tv"
    val clock = FakeClock()
    val site = StandInSite(clock)
    val tools = FakeTools(clock, dir)
    val world = FakeWorld(clock, lib)
    val store: AutofetchStore
    val lanes: SiteLanes
    val engine: AutofetchEngine
    val service: AutofetchService
    private var ids = 0

    init {
        platform.posix.system("rm -rf '$dir'; mkdir -p '$lib'")
        store = AutofetchStore(createDatabase("$dir/test.db"))
        lanes = SiteLanes(store, site, clock, store)
        engine = AutofetchEngine(store, lanes, tools, world)
        service = AutofetchService(store, engine, lanes, tools, world) { "f${++ids}" }
    }

    /** DEB-8876 — what the backend logged while [block] ran, as the log file would hold it. */
    fun <T> captureLog(block: () -> T): String {
        val logDir = "$dir/log-${++ids}"
        val file = dev.jellystructure.log.LogFile(logDir)
        val before = dev.jellystructure.log.Logger.logFile
        dev.jellystructure.log.Logger.logFile = file
        try { block() } finally { dev.jellystructure.log.Logger.logFile = before; runBlocking { file.close() } }
        val path = "$logDir/jellystructure.log"
        return if (kotlinx.io.files.SystemFileSystem.exists(kotlinx.io.files.Path(path))) dev.jellystructure.io.FileIo.readText(kotlinx.io.files.Path(path)) else ""
    }

    fun close() {
        closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    val dagbokRecipe = Recipe(
        source = RecipeSource("https://varpid.example.fo/sendingar/dagbok", listOf("varpid.example.fo", "media.example.fo")),
        list = ListSpec(
            kind = "html", itemSelector = "li.ep",
            fields = mapOf("title" to Field("a"), "link" to Field("a", "href"), "published" to Field("time", "datetime"), "description" to Field("p")),
        ),
        media = MediaSpec(kind = "hls", manifest = "https://media.example.fo/{value}/master.m3u8", itemPage = ItemPageSpec(pattern = """var media = '(?<value>[A-Za-z0-9._-]+)'""")),
        numbering = NumberingSpec("date"),
        series = SeriesSpec(name = Field("h1"), description = Field("p.about"), image = Field("img.poster", "src")),
        language = LanguageSpec("fao", ""),
    )

    /** DEB-3567 — the same recipe as Dagbók's, for a listing whose published text is `3. Nov. 2026 18.30 | 25m`. */
    val kvoldbokUrl = "https://varpid.example.fo/sendingar/kvoldbok"
    fun kvoldbokRecipe(numbering: String = "datetime") = dagbokRecipe.copy(
        source = dagbokRecipe.source.copy(url = kvoldbokUrl),
        list = dagbokRecipe.list.copy(fields = dagbokRecipe.list.fields + ("published" to Field("span.when"))),
        numbering = NumberingSpec(numbering, WhenSpec("published",
            """(?<day>\d{1,2})\.\s*(?<month>\p{L}+)\.?\s+(?<year>\d{4})(?:\s+(?<hour>\d{1,2})[.:](?<minute>\d{2}))?""", mapOf("nov" to 11))),
    )
    suspend fun saveKvoldbok(retention: RetentionSpec? = null): Fetcher =
        when (val r = service.save(SaveRequest(kvoldbokUrl, null, true, kvoldbokRecipe(), retention = retention))) {
            is SaveResult.Saved -> r.fetcher
            is SaveResult.Refused -> error("save refused: ${r.reason}")
        }

    val royndinRecipe = Recipe(
        source = RecipeSource("https://varpid.example.fo/sendingar/royndin", listOf("varpid.example.fo", "media.example.fo")),
        list = ListSpec(
            kind = "html", itemSelector = "li.ep",
            fields = mapOf("title" to Field("a"), "link" to Field("a", "href"), "published" to Field("time", "datetime"), "id" to Field("", "data-id")),
        ),
        media = MediaSpec(kind = "hls", manifest = "https://media.example.fo/{id}/master.m3u8"),
        pattern = listOf(PatternRule("title", """(?<season>\d{4})"""), PatternRule("title", """(?<episode>\d+)\. partur""")),
        language = LanguageSpec("fao", ""),
    )

    /** DEB-8046 — Nordvest: the season and episode come from the title (`Nordvest S1:E2`). */
    val nordvestUrl = "https://play.example.dk/serier/nordvest"
    val nordvestRecipe = Recipe(
        source = RecipeSource(nordvestUrl, listOf("play.example.dk")),
        list = ListSpec(
            kind = "html", itemSelector = "li.ep",
            fields = mapOf("title" to Field("a"), "link" to Field("a", "href"), "published" to Field("time", "datetime"), "id" to Field("", "data-id")),
        ),
        media = MediaSpec(kind = "hls", manifest = "https://play.example.dk/media/{id}/master.m3u8"),
        pattern = listOf(PatternRule("title", """S(?<season>\d+):E\d+"""), PatternRule("title", """E(?<episode>\d+)""")),
        language = LanguageSpec("fao", ""),
    )

    val dagbokUrl = "https://varpid.example.fo/sendingar/dagbok"
    suspend fun saveDagbok(retention: RetentionSpec? = null): Fetcher =
        when (val r = service.save(SaveRequest(dagbokUrl, null, true, dagbokRecipe, retention = retention))) {
            is SaveResult.Saved -> r.fetcher
            is SaveResult.Refused -> error("save refused: ${r.reason}")
        }

    fun seasonDir(f: Fetcher) = "${f.seriesPath}/Season 2026"
    fun files(f: Fetcher): List<String> = store.items(f.id).mapNotNull { it.placedPath }.map { it.substringAfterLast('/') }.sorted()
    fun onDisk(path: String) = PosixFileFixShell.exists(path)
}
