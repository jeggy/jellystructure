package dev.jellystructure.autofetch

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * DEB-8046 (DEB-8045, FR-4.2, FR-3.3; *Acceptance* 26) — a series that has just started is a series. `Nordvest` is the stand-in: TMDB `9000002`,
 * `Returning Series`, one episode so far (`S1:E1`, 2026-12-06), and a second state with `S1:E2` (2026-12-13).
 */
class SeriesJustStartedTest {
    private val h = Harness()
    private val ai = FakeAi()

    @AfterTest
    fun tearDown() = h.close()

    private val s1e1 = TmdbEpisodeFact(1, 1, "Fyrsta kvøld", "2026-12-06")
    private val s1e2 = TmdbEpisodeFact(1, 2, "Annað kvøld", "2026-12-13")

    private fun airing(status: Boolean? = true, vararg eps: TmdbEpisodeFact = arrayOf(s1e1)) {
        h.world.tmdbName = "Nordvest"; h.world.stillAiring = status; h.world.tmdbEps = eps.toList()
    }

    private suspend fun save() = h.service.save(SaveRequest(h.nordvestUrl, 9000002, false, h.nordvestRecipe))

    private fun refusal(r: SaveResult) = (r as SaveResult.Refused).reason

    // ---- the floor: FR-4.2 *The listing floor* ---------------------------------------------------------------------------------

    @Test
    fun `a still-airing series with one episode TMDB has passes the proof unproven`() = runBlocking<Unit> {
        airing()
        val saved = save() as SaveResult.Saved
        assertTrue(saved.proof.ok); assertFalse(saved.proof.proven, "one agreement is not proven")
        assertEquals(1, saved.proof.agreements); assertEquals(1, saved.proof.tmdbChecked)
        assertFalse(saved.fetcher.proven)
    }

    @Test
    fun `an ended series a TMDB that cannot be reached and a page-only fetcher keep a floor of two`() = runBlocking<Unit> {
        airing(false)
        assertTrue(refusal(save()).startsWith("the listing yields 1 item; a series needs at least two"))
        airing(null)
        assertTrue(refusal(save()).startsWith("the listing yields 1 item; a series needs at least two"))
        h.world.stillAiring = true // the page-only fetcher never asks: nothing outside the page says the programme recurs
        h.site.onlyOnePage = true
        val pageOnly = h.service.save(SaveRequest(h.dagbokUrl, null, true, h.dagbokRecipe)) as SaveResult.Refused
        assertTrue(pageOnly.reason.startsWith("the listing yields 1 item; a series needs at least two"), pageOnly.reason)
    }

    @Test
    fun `a lone item TMDB does not back fails Confirm this is a series`() = runBlocking<Unit> {
        // published 2026-12-06, TMDB dates S01E01 on 2026-11-01 under another name
        airing(true, TmdbEpisodeFact(1, 1, "Eitt heilt annað", "2026-11-01"))
        assertEquals("the listing yields 1 item, and TMDB does not confirm it as an episode of this series", refusal(save()))
        // TMDB has no such episode at all
        airing(true, s1e2)
        assertEquals("the listing yields 1 item, and TMDB does not confirm it as an episode of this series", refusal(save()))
        assertTrue(h.tools.probed.isEmpty(), "the media is not touched before TMDB confirms the item")
    }

    @Test
    fun `a one-item mapped listing passes only when its item is an episode TMDB has and agrees with`() = runBlocking<Unit> {
        airing()
        val mapped = h.nordvestRecipe.copy(numbering = NumberingSpec("mapped"), pattern = emptyList())
        val reason = "the listing yields 1 item, and TMDB does not confirm it as an episode of this series"
        suspend fun saveMapped(row: MapRow) = h.service.save(SaveRequest(h.nordvestUrl, 9000002, false, mapped, mapping = listOf(row), accept = emptyList()))
        assertEquals(reason, refusal(saveMapped(MapRow("/serier/nordvest/1", "Nordvest S1:E1", 1, 2, "lacks"))))
        assertTrue(saveMapped(MapRow("/serier/nordvest/1", "Nordvest S1:E1", 1, 1, "agrees")) is SaveResult.Saved)
        assertEquals(reason, refusal(saveMapped(MapRow("/nowhere", "Nothing", 1, 1, "none"))))
    }

    // ---- Proven as it airs ------------------------------------------------------------------------------------------------------

    @Test
    fun `a run that sees the second agreeing episode stores the fetcher as proven and says so`() = runBlocking<Unit> {
        airing()
        val f = (save() as SaveResult.Saved).fetcher
        val first = h.engine.run(f.id, RunTrigger.MANUAL)!!
        assertFalse(h.store.fetcher(f.id)!!.proven, "one item on the page leaves it unproven")
        assertTrue(first.lines.none { "now proven" in it.text }, first.lines.toString())
        assertEquals(1, first.placed)

        h.site.nordvestEpisodes = 2
        h.world.tmdbEps = listOf(s1e1, s1e2)
        val second = h.engine.run(f.id, RunTrigger.MANUAL)!!
        assertEquals(1, second.placed, "S01E02 is an episode TMDB has")
        assertTrue(h.store.fetcher(f.id)!!.proven)
        assertTrue(second.lines.any { it.text == "pattern now proven: 2 episodes agree with TMDB" }, second.lines.toString())

        // From then on it is like any proven fetcher: an episode TMDB lacks is filed under *Not on TMDB yet*, not left waiting.
        h.site.nordvestEpisodes = 3
        val third = h.engine.run(f.id, RunTrigger.MANUAL)!!
        assertEquals(1, third.placed)
        assertEquals(1, h.store.queueOf(f.id).size)
        assertTrue(third.lines.none { "now proven" in it.text }, "it is proven once")
    }

    @Test
    fun `an episode TMDB lacks waits for a number while the fetcher is unproven`() = runBlocking<Unit> {
        airing()
        val f = (save() as SaveResult.Saved).fetcher
        h.site.nordvestEpisodes = 2
        val r = h.engine.run(f.id, RunTrigger.MANUAL)!! // TMDB still has only S01E01
        assertEquals(1, r.placed)
        assertFalse(h.store.fetcher(f.id)!!.proven)
        assertTrue(r.lines.any { it.kind == "waiting" && "not proven" in it.text }, r.lines.toString())
    }

    @Test
    fun `a second episode that disagrees with TMDB leaves the fetcher unproven`() = runBlocking<Unit> {
        airing()
        val f = (save() as SaveResult.Saved).fetcher
        h.engine.run(f.id, RunTrigger.MANUAL)
        h.site.nordvestEpisodes = 2
        h.world.tmdbEps = listOf(s1e1, TmdbEpisodeFact(1, 2, "Eitt heilt annað", "2026-11-01"))
        val r = h.engine.run(f.id, RunTrigger.MANUAL)!!
        assertFalse(h.store.fetcher(f.id)!!.proven)
        assertTrue(r.lines.none { "now proven" in it.text }, r.lines.toString())
    }

    // ---- the investigation ----------------------------------------------------------------------------------------------------

    private fun investigator() = Investigator(
        ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world),
        libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-12-08" },
    )

    private fun investigate() = runBlocking { investigator().run("inv1", h.nordvestUrl, 9000002, false, null) { } }

    private val nordvestAnswer = """{"verdict":"series","reason":"Just started.","recipe":{"list":{"kind":"html","item_selector":"li.ep","fields":{"title":"a","link":"a@href","published":"time@datetime","id":"@data-id"}},"media":{"kind":"hls","manifest":"https://play.example.dk/media/{id}/master.m3u8"},"numbering":"source","pattern":[{"on":"title","regex":"S(?<season>\\d+):E\\d+"},{"on":"title","regex":"E(?<episode>\\d+)"}],"hosts":["play.example.dk"],"audio_language":"fao"},"examples":[{"title":"Nordvest S1:E1","season":1,"episode":1}]}"""

    private fun firstMessage(): String = Json.parseToJsonElement(ai.sent[0]).jsonObject["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
    private fun system(): String = Json.parseToJsonElement(ai.sent[0]).jsonObject["system"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content

    @Test
    fun `a model that answers series for the one episode reaches the review and was told the floor is one`() {
        airing()
        ai.answer(nordvestAnswer)
        val out = investigate()
        assertEquals("review", out.view.state, out.view.reason)
        val review = assertNotNull(out.view.review)
        assertEquals(1, review.found); assertFalse(review.proven)
        assertEquals("1 episode so far, and it agrees with TMDB. The pattern is proven when a second one does; until then an episode TMDB lacks waits for your number.", review.proof)
        assertTrue("the listing floor is ONE" in firstMessage(), firstMessage())
        assertTrue("still airing" in system(), "step 3 says a still-airing series with one episode so far is a series")
    }

    @Test
    fun `an ended series is not told the floor is one`() {
        airing(false)
        ai.answer(nordvestAnswer)
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        val out = investigate()
        assertFalse("floor is ONE" in firstMessage())
        assertEquals("failed", out.view.state)
    }

    @Test
    fun `a manifest with a key system ends with FR-3 3s words never Not a series`() {
        airing()
        h.site.drm = true
        ai.answer(nordvestAnswer)
        val out = investigate()
        assertEquals("this site protects its videos; Auto-fetch does not get past that", out.view.reason)
        assertFalse(out.view.notASeries)
        assertFalse("answer not_a_series" in system().substringAfter("If the manifest is protected by DRM").substringBefore("\n"), "the prompt no longer says to refuse DRM itself")
    }

    @Test
    fun `videos not found counts the listing against the floor`() {
        airing()
        ai.answer("""{"verdict":"videos_not_found","reason":"x","recipe":{"list":{"kind":"html","item_selector":"li.ep","fields":{"title":"a","link":"a@href","id":"@data-id"}},"media":{"kind":"hls","manifest":"","manifest_field":"","item_page":null},"numbering":"source","pattern":[],"hosts":["play.example.dk"]}}""")
        val out = investigate()
        assertTrue(out.view.videosNotFound, out.view.reason)
        assertEquals("It didn't work: play.example.dk lists 1 episode, but Auto-fetch could not find how it plays them.", out.view.reason)
    }
}
