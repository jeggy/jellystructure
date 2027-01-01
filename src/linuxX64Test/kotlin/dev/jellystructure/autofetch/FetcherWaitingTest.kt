package dev.jellystructure.autofetch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11818 (DEB-11810 piece 2, FR-4.3, FR-10.2 *Waiting for you*, FR-12 `attention`, Acceptance 31's *Waiting for you* and *Nothing else moves*) — a fetcher with items
 * waiting for a number says so on its row, once on the Dashboard, the webhook and Activity, and keeps its schedule. Stand-in site and stub webhook, invented names only.
 */
class FetcherWaitingTest {
    private val h = Harness()
    private val runtime = AutofetchRuntime(h.store, h.engine, h.service, h.lanes, h.world, CoroutineScope(Dispatchers.Default))
    private val url = "https://varpid.example.fo/sendingar/royndin"

    @AfterTest
    fun tearDown() = h.close()

    /** A `mapped` fetcher with three episodes approved and placed, and TMDB naming them all. */
    private fun mappedFetcher(): Fetcher = runBlocking {
        h.world.tmdbEps = (1..6).map { TmdbEpisodeFact(1, it, "Fyrsti $it", "2026-0$it-12", "Lýsing $it") }
        val rows = (1..3).map { MapRow("/sendingar/royndin/$it", "Royndin 2026 · $it. partur", 1, it, "same part $it") }
        val r = h.service.save(SaveRequest(url, 9000001, false, h.royndinRecipe.copy(numbering = NumberingSpec("mapped"), pattern = emptyList()), mapping = rows, accept = listOf("R1", "R2", "R3")))
        val f = (r as SaveResult.Saved).fetcher
        run(f)
        f
    }

    private fun run(f: Fetcher) = runBlocking { h.engine.run(f.id, RunTrigger.MANUAL)!! }
    private fun attention(f: Fetcher) = runtime.view(h.store.fetcher(f.id)!!).attention
    private val tail = "Auto-fetch downloads nothing it cannot number."

    @Test
    fun `one waiting item reads Waiting for you once and the schedule goes on`() = runBlocking<Unit> {
        val f = mappedFetcher()
        assertNull(attention(f), "nothing waits: nothing to say")
        assertTrue(runtime.dashboardRows(true).isEmpty()); assertTrue(h.world.waitings.isEmpty())

        h.site.royndinParts = listOf(1, 2, 3, 4)
        run(f)
        val one = "1 item waits for your number, the oldest published 2026-04-10. $tail"
        assertEquals(AttentionView("waiting", one), attention(f))
        val rows = runtime.dashboardRows(tabShown = true)
        assertEquals(listOf("autofetch_fetcher_waiting:${f.id}"), rows.map { it.id })
        assertEquals("autofetch", rows.single().domain); assertEquals("/ai?tab=fetchers", rows.single().href); assertEquals(one, rows.single().sentence)
        assertEquals("/settings?tab=ai", runtime.dashboardRows(tabShown = false).single().href)
        assertEquals(listOf(Triple(f.name, f.site, one)), h.world.waitings, "one notification")
        assertEquals(1, h.world.activities.count { it == "Auto-fetch · ${f.name} · $one" }, "one Activity warning")
        assertEquals("ok", h.store.fetcher(f.id)!!.state)
        assertTrue(runBlocking { runtime.due(h.clock.nowSec() + 7 * 86_400) }.any { it.id == f.id }, "the fetcher stays due")

        // A second item on the next run: the sentence counts two, and nothing more is sent.
        h.site.royndinParts = listOf(1, 2, 3, 4, 5)
        run(f)
        assertEquals("2 items wait for your number, the oldest published 2026-04-10. $tail", attention(f)!!.sentence)
        assertEquals(1, h.world.waitings.size, "more items waiting is not entering again")
        assertEquals(1, runtime.dashboardRows(true).size)
        assertEquals(1, h.world.activities.count { "wait for your number" in it || "waits for your number" in it })
    }

    @Test
    fun `approving every waiting item clears it and a later waiting item notifies again`() = runBlocking<Unit> {
        val f = mappedFetcher()
        h.site.royndinParts = listOf(1, 2, 3, 4, 5)
        run(f)
        assertEquals(1, h.world.waitings.size)
        for ((id, n) in listOf("R4" to 4, "R5" to 5)) assertTrue(h.service.approveNumber(f.id, id, 1, n) is NumberResult.Approved)
        assertNull(attention(f)); assertTrue(runtime.dashboardRows(true).isEmpty())
        run(f)
        assertNull(attention(f))

        h.site.royndinParts = listOf(1, 2, 3, 4, 5, 6)
        run(f)
        assertEquals(AttentionView("waiting", "1 item waits for your number, the oldest published 2026-06-10. $tail"), attention(f))
        assertEquals(2, h.world.waitings.size, "it left the state and came back")
    }

    @Test
    fun `a paused fetcher with a waiting item still carries it`() = runBlocking<Unit> {
        val f = mappedFetcher()
        h.site.royndinParts = listOf(1, 2, 3, 4)
        run(f)
        assertNull(h.service.update(f.id, null, null, enabled = false))
        assertEquals("waiting", attention(f)!!.kind)
        assertEquals(1, runtime.dashboardRows(true).size)
    }

    @Test
    fun `the sentence leaves the date out when no waiting item has one`() {
        fun item(id: String, published: String?) = FetchItem(
            fetcherId = "f", itemId = id, link = "https://x.example/$id", title = id, description = null, published = published, order = 0, season = null, episode = null,
            duration = null, mediaValue = null, state = "waiting", failures = 0, note = "", placedPath = null, placedAt = null, missingSince = null,
        )
        assertEquals("1 item waits for your number. $tail", WaitingItems.sentence(listOf(item("a", null))))
        assertEquals("2 items wait for your number. $tail", WaitingItems.sentence(listOf(item("a", ""), item("b", "  "))))
        assertEquals("3 items wait for your number, the oldest published 2026-02-03. $tail", WaitingItems.sentence(listOf(item("a", null), item("b", "2026-02-03"), item("c", "2026-05-01"))))
    }

    @Test
    fun `Site stopped and Needs re-investigation outrank it and a fetcher with nothing waiting carries none`() = runBlocking<Unit> {
        val f = mappedFetcher()
        h.site.royndinParts = listOf(1, 2, 3, 4)
        run(f)
        h.store.setState(f.id, "needs_reinvestigation", "the page changed")
        assertNull(attention(f), "Needs re-investigation is the state shown")
        h.store.setState(f.id, "ok", "")
        assertEquals("waiting", attention(f)!!.kind)
        h.store.setState(f.id, AutofetchEngine.STATE_SIGN_IN, "x")
        assertEquals("sign_in", attention(f)!!.kind, "Can't sign in outranks it")
    }
}
