package dev.jellystructure.autofetch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-8877 (DEB-8850, FR-17.8) — *Acceptance* 28's *Repair*: a failed run repairs itself once a day, and saves without the admin only when no placed episode moves. */
class RepairTest {
    private val h = Harness()
    private val ai = FakeAi()
    private var ids = 0

    @AfterTest
    fun tearDown() = h.close()

    private val investigations: Investigations = Investigations(
        ai,
        Investigator(ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world), libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-11-02" }),
        h.service, h.store, h.world, CoroutineScope(Dispatchers.Unconfined), h.engine,
    ) { "inv${++ids}" }

    init { h.engine.repairHook = investigations }

    /** The saved Dagbók recipe's answer, for a page whose list items now carry [cls]. */
    private fun answerFor(cls: String, exampleDate: String = "2026-10-27") = """{"verdict":"series","reason":"The list items are renamed.","recipe":{"list":{"kind":"html","item_selector":"li.$cls","fields":{"title":"a","link":"a@href","published":"time@datetime","description":"p"}},"media":{"kind":"hls","manifest":"https://media.example.fo/{value}/master.m3u8","item_page":{"pattern":"var media = '(?<value>[A-Za-z0-9._-]+)'"}},"numbering":"date","series":{"name":"h1","description":"p.about","image":"img.poster@src"},"hosts":["media.example.fo"],"audio_language":"fao"},"examples":[{"title":"Dagbók · 27. oktober","date":"$exampleDate"}]}"""

    private fun firstMessage(i: Int = 0): String = Json.parseToJsonElement(ai.sent[i]).jsonObject["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
    private fun repairedLines() = h.world.activities.filter { it.startsWith("Auto-fetch repaired") }
    private fun waitsLines() = h.world.activities.filter { it.contains("It waits for you on AI ▸ Fetchers.") }

    private fun settle() = runBlocking { withTimeout(60_000) { investigations.settled() } }

    @Test
    fun `a markup change on the saved fixture is repaired saved without the admin and the run is tried again at once`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.site.listingClass = "item"
        ai.answer(answerFor("item"))
        val r = h.engine.run(f.id, RunTrigger.MANUAL)!!
        settle()

        assertEquals("needs_reinvestigation", r.status)
        assertEquals(1, ai.sent.size)
        assertTrue("The engine's last run of this fetcher failed: the listing yields 0 videos." in firstMessage(), firstMessage())
        val now = h.store.fetcher(f.id)!!
        assertEquals("li.item", now.recipe!!.list.itemSelector)
        assertEquals("ok", now.state)
        assertEquals(12, h.files(now).size, "the retried run placed the episodes")
        assertEquals(listOf("Auto-fetch repaired Dagbók: listing changed on varpid.example.fo."), repairedLines())
        assertNull(investigations.current.value)
        assertEquals(listOf("manual", "manual"), h.store.runs(f.id).map { it.trigger }.reversed(), "the repair is no run, and the retry is one")
    }

    @Test
    fun `a second change on the same day is not repaired and one a day later is`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.site.listingClass = "item"
        ai.answer(answerFor("item"))
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(1, repairedLines().size)

        h.site.listingClass = "again"
        val r = h.engine.run(f.id, RunTrigger.MANUAL)!!
        settle()
        assertEquals("needs_reinvestigation", r.status)
        assertEquals(1, ai.sent.size, "no second model call on the same day")
        assertEquals(1, repairedLines().size)
        assertEquals("li.item", h.store.fetcher(f.id)!!.recipe!!.list.itemSelector)

        h.clock.advanceHours(25)
        ai.answer(answerFor("again"))
        h.store.setState(f.id, "ok", "")
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(2, ai.sent.size)
        assertEquals("li.again", h.store.fetcher(f.id)!!.recipe!!.list.itemSelector)
    }

    @Test
    fun `a repair that would renumber a placed episode waits in the review and saves nothing`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        assertEquals(12, h.engine.run(f.id, RunTrigger.MANUAL)!!.placed)
        h.site.listingClass = "item"; h.site.dateShift = 1
        ai.answer(answerFor("item", "2026-10-28"))
        h.engine.run(f.id, RunTrigger.MANUAL); settle()

        val v = investigations.current.value
        assertNotNull(v); assertEquals("review", v.state, v.reason); assertEquals(f.id, v.fetcherId)
        assertEquals("li.ep", h.store.fetcher(f.id)!!.recipe!!.list.itemSelector, "nothing was saved")
        assertTrue(repairedLines().isEmpty())
        assertEquals(listOf("Auto-fetch found a repair for Dagbók that changes its numbering. It waits for you on AI ▸ Fetchers."), waitsLines())
        assertEquals(2, h.store.runs(f.id).size, "the run's failure stands; no retry ran")
    }

    @Test
    fun `a repair that moves nothing is saved even with episodes already placed`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.engine.run(f.id, RunTrigger.MANUAL)
        h.site.listingClass = "item"
        ai.answer(answerFor("item"))
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals("li.item", h.store.fetcher(f.id)!!.recipe!!.list.itemSelector)
        assertEquals(1, repairedLines().size)
        assertEquals(12, h.files(h.store.fetcher(f.id)!!).size)
    }

    @Test
    fun `a media read that fails on every item is repaired as the media step`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.tools.failDownload = true
        ai.answer(answerFor("ep"))
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(1, ai.sent.size)
        assertTrue("the media read failed on every new item" in firstMessage(), firstMessage())
        assertEquals(listOf("Auto-fetch repaired Dagbók: media changed on varpid.example.fo."), repairedLines())
        assertEquals(1, ai.sent.size, "the retry fails again and is not repaired again today")
    }

    @Test
    fun `the setting turns it off and so do the job being at its limit and an investigation already holding the slot`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.site.listingClass = "item"
        ai.repair = false
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(0, ai.sent.size)
        ai.repair = true; ai.spent = ai.limit
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(0, ai.sent.size)
        ai.spent = 0
        h.store.setState(f.id, "ok", "")
        ai.gate = kotlinx.coroutines.CompletableDeferred()
        ai.answer(answerFor("item"))
        investigations.start(InvestigateRequest(fetcherId = f.id))
        h.engine.run(f.id, RunTrigger.MANUAL)
        assertEquals(1, ai.sent.size, "only the admin's investigation asked the model")
        ai.gate!!.complete(Unit); settle()
    }

    @Test
    fun `none of the cases that stand as they are starts a repair`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        // A site that slows us down (FR-2.4).
        h.site.listingStatus = 429
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        h.site.listingStatus = 200; h.clock.advanceHours(30)
        // DRM (FR-3.3): every item is refused, none failed.
        h.site.drm = true
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        h.site.drm = false
        // Sonarr taking the series (FR-3.4).
        h.world.sonarr = "Sonarr already has this series"
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(0, ai.sent.size)
        assertTrue(repairedLines().isEmpty() && waitsLines().isEmpty())
        assertNull(h.store.lastRepairStartedAt(f.id), "no repair was recorded")
    }

    @Test
    fun `a repair the model cannot make leaves the failure standing and still counts for the day`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.site.listingClass = "item"
        ai.answer("""{"verdict":"not_a_series","reason":"I cannot tell."}""")
        val r = h.engine.run(f.id, RunTrigger.MANUAL)!!
        settle()
        assertEquals("needs_reinvestigation", r.status)
        assertNull(investigations.current.value, "no failed investigation is left on the screen for an unattended repair")
        assertEquals("li.ep", h.store.fetcher(f.id)!!.recipe!!.list.itemSelector)
        assertNotNull(h.store.lastRepairStartedAt(f.id))
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(1, ai.sent.size)
    }

    // ---- a repair that ends Needs a sign-in (FR-17.16) ----------------------------------------------------------------

    private val site = "varpid.example.fo"
    private val sessionTxt = "# Netscape HTTP Cookie File\n.example.fo\tTRUE\t/\tTRUE\t1893456000\tlang\tfo\n"
    private fun signInAnswer() = answerFor("item").replace("\"verdict\":\"series\"", "\"verdict\":\"needs_sign_in\"")
    private fun wall() { h.site.mediaNeedsCookie = "s=ok"; h.site.gatedStatus = 404; h.site.listingExtra = """<link rel="preload" href="https://media.example.fo/">""" }
    private fun couldNotRepair() = h.world.activities.filter { it.startsWith("Auto-fetch could not repair") }

    @Test
    fun `a repair that ends Needs a sign-in warns once and gets no further repair until a session is saved after it began`() = runBlocking<Unit> {
        val f = h.saveDagbok()
        h.site.listingClass = "item"; wall()
        ai.answer(signInAnswer())
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(listOf("Auto-fetch could not repair Dagbók: $site plays it only to someone signed in. Paste a session for $site on AI ▸ Fetchers."), couldNotRepair())
        assertNull(investigations.current.value)
        assertEquals("needs_sign_in", h.store.lastRepair(f.id)!!.second)
        assertEquals("li.ep", h.store.fetcher(f.id)!!.recipe!!.list.itemSelector, "the site is not stopped and nothing was saved")

        // Past the 24 hours, the runs still fail and no model is asked.
        h.clock.advanceHours(30)
        h.store.setState(f.id, "ok", "")
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(1, ai.sent.size)
        assertEquals(1, couldNotRepair().size)
        // A session saved now is after the repair began, so the next failed run repairs at once, though the last repair began more than a day ago only by the clock's reading of the hold.
        h.service.setSession(site, sessionTxt)
        h.clock.advanceHours(1)
        h.store.setState(f.id, "ok", "")
        ai.answer(signInAnswer())
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(2, ai.sent.size)
        assertEquals("Auto-fetch could not repair Dagbók: the session stored for $site did not open it. Paste a new one on AI ▸ Fetchers.", couldNotRepair().last())
        // That repair is waiting on a session again.
        h.clock.advanceHours(1); h.store.setState(f.id, "ok", "")
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(2, ai.sent.size)
    }

    // ---- the check itself ---------------------------------------------------------------------------------------------

    private fun placed(id: String, season: Int, episode: Int, title: String = "T $id") = FetchItem(
        "f1", id, "https://x.example.fo/$id", title, null, null, 0, season, episode, null, null, "placed", 0, "", "/lib/$id.mkv", 1L, null, null,
    )
    private fun listed(id: String) = ListedItem(title = "T $id", link = "https://x.example.fo/$id", id = id)

    @Test
    fun `an item numbered as it was does not move one numbered otherwise or not at all does and one the page left does not`() {
        val a = listed("a"); val b = listed("b"); val c = listed("c")
        val proof = ProofResult(ok = true, items = listOf(a, b, c), numbered = listOf(a to SeasonEpisode(1, 1), b to SeasonEpisode(1, 3)))
        val rows = listOf(placed("a", 1, 1), placed("b", 1, 2), placed("c", 1, 3), placed("gone", 1, 4))
        assertEquals(listOf("b", "c"), RepairNumbering.moved(rows, proof).map { it.itemId })
    }

    @Test
    fun `an item whose id changed is matched by its link and then by its title`() {
        val proof = ProofResult(ok = true, items = listOf(listed("new1").copy(link = "https://x.example.fo/a")), numbered = listOf(listed("new1").copy(link = "https://x.example.fo/a") to SeasonEpisode(1, 9)))
        assertEquals(listOf("a"), RepairNumbering.moved(listOf(placed("a", 1, 1)), proof).map { it.itemId })
        val byTitle = ProofResult(ok = true, items = listOf(ListedItem(title = "t a ", link = "https://other/q")), numbered = listOf(ListedItem(title = "t a ", link = "https://other/q") to SeasonEpisode(1, 1)))
        assertTrue(RepairNumbering.moved(listOf(placed("a", 1, 1)), byTitle).isEmpty())
    }
}
