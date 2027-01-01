package dev.jellystructure.autofetch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11817 (DEB-11810 piece 1, FR-3.6 *The fetcher stops its own schedule*, FR-10.2 *Can't sign in*, FR-12 `attention`, FR-17.8, FR-17.16, Acceptance 31's first four bullets) —
 * a fetcher that meets a sign-in auto-fetch cannot take enters `needs_sign_in`, spends no strike, stops its own schedule and says so, and *Try again* is its way out.
 * A stand-in site, a stand-in reader that names `login.<site>`, and a stub webhook. Invented names only.
 */
class FetcherSignInTest {
    private class Box : Sandbox {
        override suspend fun shell(workspace: String, command: String, timeoutSec: Int) = ExecResult(0, "ok\n")
        override suspend fun writeFile(workspace: String, path: String, text: String): String? = null
        override suspend fun clean(workspace: String) {}
    }

    private val h = Harness()
    private val ai = FakeAi()
    private var ids = 0
    private val site = "varpid.example.fo"
    private val before = SiteSeeds.all
    private val proxy = SandboxProxy({ listOf("93.184.216.34") }, { _, deliver -> deliver(UpstreamHead(200, emptyList()), io.ktor.utils.io.ByteReadChannel("x".encodeToByteArray())) })

    private val seed = SiteSeed(
        site,
        SeedSpec(files = listOf("reader.py"), hosts = listOf("api.varpid.example.fo"), list = "python3 reader.py list {url}", media = "python3 reader.py media",
            numbering = "source", tools = listOf("python3"), signIn = SeedSignIn("login.$site")),
        mapOf("reader.py" to "print('the team wrote this')\n", "seed.json" to "{}"),
    )

    private val investigations: Investigations = Investigations(
        ai,
        Investigator(ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world), libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) },
            today = { "2027-01-01" }, sandbox = Box(), sandboxProxy = proxy),
        h.service, h.store, h.world, CoroutineScope(Dispatchers.Unconfined), h.engine,
    ) { "inv${++ids}" }

    private val runtime = AutofetchRuntime(h.store, h.engine, h.service, h.lanes, h.world, CoroutineScope(Dispatchers.Default))

    init { SiteSeeds.all = mapOf(site to seed) }

    @AfterTest
    fun tearDown() { SiteSeeds.all = before; h.close() }

    private fun settle() = runBlocking { withTimeout(60_000) { investigations.settled() } }

    private val royndinUrl = "https://$site/sendingar/royndin"

    /** The reader lists three of the series' episodes, and its media step exits 3 with the word the reader writes when the site refused the session. */
    private fun refusingReader() {
        h.tools.scriptHost = object : ScriptHost {
            override suspend fun list(workspace: String, script: ScriptSpec, command: String, pageUrl: String) = ScriptListing.Items((1..3).map { n ->
                ListedItem(title = "Royndin 2026 · $n. partur", link = "https://$site/sendingar/royndin/$n", id = "R$n", season = "2026", episode = "$n", published = "2026-0$n-10", order = n - 1)
            })
            override suspend fun media(workspace: String, script: ScriptSpec, command: String, item: ListedItem, dest: String) =
                ScriptMedia.Failed("The media script exited with 3.", stderr = "SESSION_REFUSED login.$site answered login_required")
        }
    }

    /** A TMDB fetcher with two episodes placed, whose page then lists one new one and whose download fails with a plain error: the run the repair is asked for. */
    private suspend fun failingFetcher(): Fetcher {
        h.world.tmdbEps = (1..4).map { TmdbEpisodeFact(2026, it, "Royndin 2026 · $it. partur", "2026-0$it-10") }
        h.site.royndinParts = listOf(1, 2)
        val f = (h.service.save(SaveRequest(royndinUrl, 9000001, false, h.royndinRecipe)) as SaveResult.Saved).fetcher
        assertEquals(2, h.engine.run(f.id, RunTrigger.MANUAL)!!.placed)
        h.clock.advanceHours(2)
        h.site.royndinParts = listOf(1, 2, 3)
        h.engine.repairHook = investigations
        h.tools.failDownload = true
        // Today's probe of the saved recipe fails too (as DR's does), so the repair does not stop at *the saved recipe still proves* and the reader is tried.
        h.tools.probeOk = false
        return f
    }

    private val reason = "$site lists 3 episodes but plays them only to someone signed in, and auto-fetch can't sign in to $site."
    private fun attentionOf(f: Fetcher) = runtime.view(h.store.fetcher(f.id)!!).attention
    private fun couldNotRepair() = h.world.activities.filter { it.startsWith("Auto-fetch could not repair") }

    private var lastLog = ""
    /** The failing run and its repair, with what the backend logged meanwhile kept for a failed assertion's message. */
    private fun runAndRepair(f: Fetcher) { lastLog = h.captureLog { runBlocking { h.engine.run(f.id, RunTrigger.MANUAL); settle() } } }

    private fun assertEnteredFromRepair(f: Fetcher) {
        val now = h.store.fetcher(f.id)!!
        assertEquals("needs_sign_in", now.state, "log: $lastLog · ai: ${ai.runs} · activity: ${h.world.activities}")
        assertEquals(reason, now.stateReason)
        assertTrue(now.enabled, "the stop is the state's, not a pause")
        assertEquals(listOf(0, 0, 0), h.store.items(f.id).map { it.failures }, "the strike the run gave is given back")
        assertEquals(AttentionView("sign_in", "$reason Auto-fetch stopped this fetcher's schedule."), attentionOf(f))
        val rows = runtime.dashboardRows(tabShown = true)
        assertEquals(listOf("autofetch_fetcher_sign_in:${f.id}"), rows.map { it.id })
        assertEquals("autofetch", rows.single().domain); assertEquals("/ai?tab=fetchers", rows.single().href)
        assertEquals("$reason Auto-fetch stopped this fetcher's schedule.", rows.single().sentence)
        assertEquals(listOf(Triple(f.name, site, "$reason Auto-fetch stopped this fetcher's schedule.")), h.world.signIns, "one notification")
        assertEquals(1, couldNotRepair().size, "FR-17.16's warning is the one Activity line")
        assertEquals(0, h.world.activities.count { it.startsWith("Auto-fetch · ${f.name}") && "Auto-fetch stopped this fetcher's schedule" in it }, "and it is not written twice")
        assertFalse(runBlocking { h.lanes.forSite(site).state().stopped }, "the site is not stopped")
    }

    // ---- Can't sign in, from a repair ---------------------------------------------------------------------------------

    @Test
    fun `a repair whose reader exits 3 stops the fetcher's schedule and gives the strike back and leaves the site running`() = runBlocking<Unit> {
        refusingReader()
        val f = failingFetcher()
        runAndRepair(f)
        assertEquals(1, h.store.runs(f.id).first().lines.count { it.kind == "failed" && "retried next run" in it.text }, "the run gave its item a strike")
        assertEnteredFromRepair(f)
        assertEquals(0, ai.sent.size, "no model call")

        // A second fetcher on the site is still due on its schedule; this one is not, a week on, and nothing starts a repair.
        h.tools.probeOk = true
        val other = h.saveDagbok()
        h.clock.advanceHours(24 * 7)
        assertEquals(listOf(other.id), runtime.due(h.world.nowSec()).map { it.id })
        val runsBefore = h.store.runs(f.id).size
        assertNull(h.engine.run(f.id, RunTrigger.SCHEDULE), "a schedule does not run it")
        assertNull(h.engine.run(f.id, RunTrigger.ALL), "nor does Run all")
        settle()
        assertEquals(runsBefore, h.store.runs(f.id).size)
        assertEquals(0, ai.sent.size)
    }

    private fun readerRunsWithoutTheModel(spentMonth: Boolean) = runBlocking<Unit> {
        refusingReader()
        val f = failingFetcher()
        if (spentMonth) ai.spent = ai.limit else ai.on = false
        val spentBefore = ai.spent
        runAndRepair(f)
        assertEnteredFromRepair(f)
        assertEquals(0, ai.sent.size, "no model request")
        assertTrue(ai.recorded.isEmpty(), "no spend recorded")
        assertEquals(spentBefore, ai.spent)
    }

    @Test
    fun `the reader runs in a spent month and sends no model request and records no spend`() = readerRunsWithoutTheModel(spentMonth = true)

    @Test
    fun `the reader runs with AI switched off and sends no model request and records no spend`() = readerRunsWithoutTheModel(spentMonth = false)

    @Test
    fun `a site with no reader still needs the AI and the limit to repair`() = runBlocking<Unit> {
        SiteSeeds.all = emptyMap()
        refusingReader()
        val f = failingFetcher()
        ai.on = false
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals("ok", h.store.fetcher(f.id)!!.state)
        assertNull(h.store.lastRepair(f.id), "no repair was recorded")
    }

    // ---- Can't sign in, from a run ------------------------------------------------------------------------------------

    @Test
    fun `a run whose media read answers 403 on such a site enters the state with no repair and no strike and the site running`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.engine.repairHook = investigations
        h.site.mediaRefusesAll = true; h.site.gatedStatus = 403
        val r = h.engine.run(f.id, RunTrigger.MANUAL)!!
        settle()
        assertEquals("failed", r.status); assertEquals(0, r.placed)
        assertNull(r.failure, "a sign-in the site wants is not a recipe's fault")
        val now = h.store.fetcher(f.id)!!
        assertEquals("needs_sign_in", now.state)
        assertEquals("$site plays this only to someone signed in, and auto-fetch can't sign in to $site.", now.stateReason)
        assertTrue(h.store.items(f.id).all { it.failures == 0 }, "no strike")
        assertFalse(runBlocking { h.lanes.forSite(site).state().stopped }, "the site is not stopped")
        assertNull(h.store.lastRepair(f.id)); assertEquals(0, ai.sent.size)
        assertEquals(1, h.world.signIns.size)
        assertEquals(listOf("autofetch_fetcher_sign_in:${f.id}"), runtime.dashboardRows(tabShown = true).map { it.id })
        assertEquals(1, h.world.activities.count { it.startsWith("Auto-fetch · Dagbók · ") && it.endsWith("Auto-fetch stopped this fetcher's schedule.") }, h.world.activities.toString())
        assertEquals("sign_in", attentionOf(f)!!.kind)
    }

    @Test
    fun `a site with no reader that names a sign-in host still stops at a 403 as before`() = runBlocking<Unit> {
        SiteSeeds.all = emptyMap()
        val f = h.saveDagbok()
        h.site.mediaRefusesAll = true; h.site.gatedStatus = 403
        h.engine.run(f.id, RunTrigger.MANUAL)
        assertEquals("ok", h.store.fetcher(f.id)!!.state)
        assertTrue(runBlocking { h.lanes.forSite(site).state().stopped })
        assertNull(attentionOf(f)); assertTrue(h.world.signIns.isEmpty())
    }

    // ---- Try again ----------------------------------------------------------------------------------------------------

    @Test
    fun `Try again with the media still refused keeps the state and gives no strike and starts no repair and sends no second notification`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.engine.repairHook = investigations
        h.site.mediaRefusesAll = true; h.site.gatedStatus = 403
        h.engine.run(f.id, RunTrigger.MANUAL)
        val stateBefore = h.store.fetcher(f.id)!!
        h.clock.advanceHours(30)
        val again = h.engine.run(f.id, RunTrigger.MANUAL)!!
        settle()
        assertEquals("failed", again.status)
        assertTrue(again.lines.any { it.kind == "failed" && "plays this only to someone signed in" in it.text }, "the run line says what failed: ${again.lines}")
        val now = h.store.fetcher(f.id)!!
        assertEquals("needs_sign_in", now.state); assertEquals(stateBefore.stateReason, now.stateReason)
        assertTrue(h.store.items(f.id).all { it.failures == 0 })
        assertNull(h.store.lastRepair(f.id)); assertEquals(0, ai.sent.size)
        assertEquals(1, h.world.signIns.size, "told once")
        assertEquals(1, runtime.dashboardRows(tabShown = true).size)
    }

    @Test
    fun `Try again with the media served places the item and sets ok and clears attention and makes the schedule due again`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.site.mediaRefusesAll = true; h.site.gatedStatus = 403
        h.engine.run(f.id, RunTrigger.MANUAL)
        assertEquals("needs_sign_in", h.store.fetcher(f.id)!!.state)
        h.clock.advanceHours(30)
        assertTrue(runtime.due(h.world.nowSec()).isEmpty(), "not due while it cannot sign in")

        h.site.mediaRefusesAll = false
        val again = h.engine.run(f.id, RunTrigger.MANUAL)!!
        assertTrue(again.placed > 0, again.lines.toString())
        val now = h.store.fetcher(f.id)!!
        assertEquals("ok", now.state); assertEquals("", now.stateReason)
        assertNull(attentionOf(f))
        assertTrue(runtime.dashboardRows(tabShown = true).isEmpty())
        h.clock.advanceHours(30)
        assertEquals(listOf(f.id), runtime.due(h.world.nowSec()).map { it.id })
        assertEquals(1, h.world.signIns.size)
    }

    @Test
    fun `a Try again whose media read gets through but whose download fails sets ok and the next wall is told again`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.site.mediaRefusesAll = true; h.site.gatedStatus = 403
        h.engine.run(f.id, RunTrigger.MANUAL)
        h.site.mediaRefusesAll = false
        h.tools.failDownload = true
        h.engine.run(f.id, RunTrigger.MANUAL)
        // The media read got through (only the download failed), so the site let the fetcher in: the state is ok and the next wall is a new entry.
        assertEquals("ok", h.store.fetcher(f.id)!!.state)
        h.tools.failDownload = false
        h.site.mediaRefusesAll = true
        h.clock.advanceHours(30)
        h.engine.run(f.id, RunTrigger.MANUAL)
        assertEquals("needs_sign_in", h.store.fetcher(f.id)!!.state)
        assertEquals(2, h.world.signIns.size, "left the state and came back: told again")
        assertNotNull(attentionOf(f))
    }
}
