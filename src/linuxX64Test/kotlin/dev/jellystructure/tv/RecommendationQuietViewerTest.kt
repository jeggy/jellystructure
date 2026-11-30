package dev.jellystructure.tv

import dev.jellystructure.ai.AiJobs
import dev.jellystructure.ai.AiRequests
import dev.jellystructure.ai.AiViewers
import dev.jellystructure.auth.DeviceIdentityRegistry
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinPlayItem
import dev.jellystructure.auth.JellyfinUserData
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.ProcessingConfig
import dev.jellystructure.config.QuietChoice
import dev.jellystructure.config.RecommendationsStep
import dev.jellystructure.config.SuggestionsProcessing
import dev.jellystructure.config.SuggestionsStep
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.GenreCatalog
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-2827 (DEB-2823, FR-2, FR-3.6) — a viewer who has watched nothing new since their last AI order (*Rebuild, skip the AI*) or last
 * build (*Skip both*) is not re-ranked or not rebuilt, from Jellyfin's own last-played dates; and the AI tab's estimate follows the
 * schedule. The hook is [AiJobs.enqueueRerank] itself, so the queue under test is the real one.
 */
class RecommendationQuietViewerTest {
    private lateinit var dbPath: String
    private lateinit var db: JellystructureDb
    private lateinit var configStore: ConfigStore
    private lateinit var mediaStore: MediaStore
    private lateinit var devices: RaviloDeviceService
    private lateinit var ai: AiJobs
    private val histories = HashMap<String, RecommendationService.History>()

    @BeforeTest
    fun setUp() {
        GenreCatalog.replaceForTest(emptyMap())
        DeviceIdentityRegistry.clear()
        dbPath = "/tmp/jellystructure-test-quiet-viewer-${getpid()}.db"
        db = createDatabase(dbPath)
        configStore = ConfigStore("/tmp/jellystructure-test-quiet-viewer-${getpid()}.toml")
        mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-quiet-viewer-${getpid()}-tags.json"), configStore)
        devices = RaviloDeviceService(db)
        ai = AiJobs(db, configStore, library = { mediaStore.liveItems() }, client = dev.jellystructure.ai.AnthropicClient(NoSend), clock = { 1_790_000_000L })
        runBlocking {
            configStore.update(configStore.current.copy(ai = dev.jellystructure.config.AiConfig(
                enabled = true, apiKey = "sk-ant-test-0000abcd",
                rerank = dev.jellystructure.config.AiJobConfig(enabled = true, model = "claude-opus-5", effort = "medium", monthlyLimitUsd = 5.0),
            )))
            (1..70).forEach { mediaStore.addOrUpdate(film(it)) }
        }
    }

    @AfterTest
    fun tearDown() {
        for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$suffix") }
    }

    private object NoSend : dev.jellystructure.ai.AnthropicClient.Transport {
        override suspend fun get(url: String, apiKey: String) = error("nothing may be sent")
        override suspend fun post(url: String, apiKey: String, body: String) = error("nothing may be sent")
    }

    /** A service over the shared database; its hook only queues, it never sends. */
    private fun newService() = RecommendationService(db, mediaStore, JellyfinClient(), configStore, devices, historySource = { d -> histories[d.jellyfinUserId] })
        .also { s -> s.afterBuild = { inputs, reason, by -> ai.enqueueRerank(inputs, reason, by); Unit } }

    private fun film(n: Int) = MediaItem(
        id = "m$n", title = "Film $n", year = 2000 + n % 20, kind = MediaKind.MOVIE, path = "/lib/m$n.mkv", tmdbId = 2000 + n,
        originalLanguage = "en", posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L,
        jellyfinId = "jf$n", genres = listOf("G${n % 3}"),
    )

    private fun login(user: String) = devices.loginDevice(
        deviceId = "tv-$user", deviceName = "TV", jellyfinUserId = user, jellyfinUsername = user,
        jellyfinUserToken = "jf-$user", isAdmin = false, isKids = false, appVersion = null, platform = "tv",
    ).first

    private val old = "2026-09-20T10:00:00.0000000Z"
    private val future = "2099-01-01T10:00:00.0000000Z"
    /** Written after every play in [old] (the first of the two): the AI order, in epoch seconds. */
    private val orderedAt = 1_790_000_000L

    private fun watched(date: String) = RecommendationService.History(
        listOf(JellyfinPlayItem(id = "jf1", type = "Movie", name = "x", userData = JellyfinUserData(played = true, lastPlayedDate = date))), emptyList(), emptySet())

    /** ann watched nothing since [old]; ben watched something in [future]. Both already have an AI order from [orderedAt]. */
    private fun twoViewersWithAnOrder() {
        for ((u, date) in listOf("ann" to old, "ben" to future)) {
            val d = login(u)
            histories[u] = watched(date)
            db.aiQueries.putOrder(u, RecommendationEngine.scopeKey(d), 0L, "jf5", "because", orderedAt)
        }
    }

    private fun quiet(recs: String?) = runBlocking {
        configStore.update(configStore.current.copy(processing = ProcessingConfig(suggestions = SuggestionsProcessing(recommendationsQuiet = recs))))
    }

    private fun waiting(): List<String> = db.aiQueries.waitingFor(AiRequests.RERANK_JOB).executeAsList().map { it.label }.sorted()

    @Test
    fun `an absent choice reads as skip_ai and an unknown word too`() {
        assertEquals(QuietChoice.SKIP_AI, QuietChoice.of(null))
        assertEquals(QuietChoice.SKIP_AI, QuietChoice.of("whatever"))
        assertEquals(QuietChoice.SKIP_BOTH, QuietChoice.of("skip_both"))
        assertEquals(QuietChoice.REBUILD, QuietChoice.of(" rebuild "))
    }

    @Test
    fun `skip_ai rebuilds a quiet viewer and queues no AI for them`() = runBlocking {
        twoViewersWithAnOrder()
        val s = newService()
        val line = s.buildAll()
        assertEquals(listOf("ben"), waiting(), "ann watched nothing since her AI order; ben did")
        assertEquals(1L, s.versionFor("ann"), "ann's free list was rebuilt")
        assertTrue("1 re-ranked" in line && "1 skipped, nothing new watched" in line, line)
    }

    @Test
    fun `a viewer with no AI order is never quiet for the AI step`() = runBlocking {
        for (u in listOf("ann", "ben")) { login(u); histories[u] = watched(old) }
        val s = newService()
        val line = s.buildAll()
        assertEquals(listOf("ann", "ben"), waiting())
        assertTrue("skipped" !in line, line)
    }

    @Test
    fun `skip_both leaves a quiet viewer's list exactly as it is and rebuilds the other`() = runBlocking {
        for ((u, date) in listOf("ann" to old, "ben" to old)) { login(u); histories[u] = watched(date) }
        val s = newService()
        quiet(QuietChoice.SKIP_BOTH)
        s.buildAll()   // nobody has a list yet: both are built
        assertEquals(1L, s.versionFor("ann")); assertEquals(1L, s.versionFor("ben"))
        histories["ben"] = watched(future)
        db.aiQueries.deleteQueuedForJob(AiRequests.RERANK_JOB)
        val line = s.buildAll()
        assertEquals(1L, s.versionFor("ann"), "ann watched nothing since her list was built: not rebuilt")
        assertEquals(2L, s.versionFor("ben"))
        assertEquals(listOf("ben"), waiting())
        assertTrue("1 skipped, nothing new watched" in line, line)
        assertTrue(s.lastBuiltAt() != null, "the starter lists are always rebuilt")
    }

    @Test
    fun `rebuild is today's behaviour`() = runBlocking {
        twoViewersWithAnOrder()
        quiet(QuietChoice.REBUILD)
        val s = newService()
        val line = s.buildAll()
        assertEquals(listOf("ann", "ben"), waiting())
        assertTrue("skipped" !in line, line)
    }

    @Test
    fun `a run started by hand with the AI ticked ignores the rule and one without it applies it`() = runBlocking {
        twoViewersWithAnOrder()
        val s = newService()
        s.buildAll(RecommendationService.REASON_RUN_BY_HAND, askAi = false)
        assertEquals(emptyList(), waiting())
        s.buildAll(RecommendationService.REASON_RUN_BY_HAND, askAi = true, ignoreQuiet = true)
        assertEquals(listOf("ann", "ben"), waiting(), "the one way to re-rank the whole household by hand")
    }

    @Test
    fun `a viewer switched off is not counted as skipped`() = runBlocking {
        twoViewersWithAnOrder()
        val s = newService()
        s.rerankSwitch.set("ann", false, "admin", 1L)
        val line = s.buildAll()
        assertTrue("skipped" !in line, line)
    }

    @Test
    fun `the quiet choice round-trips through config_toml`() = runBlocking {
        configStore.update(configStore.current.copy(processing = ProcessingConfig(suggestions = SuggestionsProcessing(recommendationsQuiet = "skip_both", suggestionsQuiet = "rebuild"))))
        val reread = ConfigStore("/tmp/jellystructure-test-quiet-viewer-${getpid()}.toml").also { it.load() }.current.processing!!.suggestions
        assertEquals("skip_both", reread.recommendationsQuiet)
        assertEquals("rebuild", reread.suggestionsQuiet)
    }

    // ─── FR-3.6 — the AI tab's estimate follows the schedule ────────────────────

    private fun schedule(recs: String, sugg: String = "0 4 * * 1") = runBlocking {
        configStore.update(configStore.current.copy(processing = ProcessingConfig(suggestions = SuggestionsProcessing(recommendationsSchedule = recs, suggestionsSchedule = sugg))))
    }

    @Test
    fun `the estimate is runs a month times viewers switched on and says it is the most a month can cost`() = runBlocking {
        schedule("0 4 * * *")
        val daily = ai.status(viewers = 4).rerank
        assertTrue("4 viewers switched on × 31 runs a month" in daily.estimateBasis && "the most a month can cost" in daily.estimateBasis, daily.estimateBasis)
        schedule("0 4 1 * *")
        val monthly = ai.status(viewers = 4).rerank
        assertTrue("4 viewers switched on × 1 run a month" in monthly.estimateBasis, monthly.estimateBasis)
        assertEquals(31L, daily.estimateMicroUsd.getValue("claude-opus-5") / monthly.estimateMicroUsd.getValue("claude-opus-5"))
        schedule("")
        val byHand = ai.status(viewers = 4).rerank
        assertTrue("no scheduled runs" in byHand.estimateBasis, byHand.estimateBasis)
        assertTrue(byHand.estimateMicroUsd.values.all { it == 0L })
    }

    @Test
    fun `every five hours fires about 155 times in the longest month and weekly 4 or 5`() {
        val c = configStore.current.copy(processing = ProcessingConfig(suggestions = SuggestionsProcessing(recommendationsSchedule = "0 */5 * * *", suggestionsSchedule = "0 4 * * 2")), general = dev.jellystructure.config.GeneralConfig(timezone = "UTC"))
        val now = 1_794_484_800L
        assertTrue(dev.jellystructure.media.ProcessingSchedule.firesPerMonth(c, RecommendationsStep.STEP, null, now) in 154..156)
        assertTrue(dev.jellystructure.media.ProcessingSchedule.firesPerMonth(c, SuggestionsStep.STEP, null, now) in 4..5)
    }
}
