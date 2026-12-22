package dev.jellystructure.autofetch

import dev.jellystructure.config.ConfigStore
import dev.jellystructure.server.routes.autofetchRoutes
import dev.jellystructure.ui.AfSessionDraft
import dev.jellystructure.filefix.PosixFileFixShell
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10145 (DEB-10143, FR-3.6, FR-10.8, FR-12, FR-17.15, FR-17.16) — Acceptance 30: a site whose reader names a sign-in host is a site whose sign-in auto-fetch cannot
 * take: no session, an ending that says so, a start-up that forgets what was stored, a run that does not stop the site, a repair with no hold. The stand-in reader is
 * for `varpid.example.fo` and names `login.varpid.example.fo`; every value is a sentinel. (The file keeps DEB-9752's name; its cookie check is gone.)
 */
class SignInCookieTest {
    private val h = Harness()
    private val ai = FakeAi()
    private val site = "varpid.example.fo"
    private val host = "login.$site"
    private val plain = "plain.example.fo"
    private val before = SiteSeeds.all

    private val seed = SiteSeed(
        site,
        SeedSpec(files = listOf("reader.py"), hosts = listOf(host), list = "python3 reader.py list {url}", media = "python3 reader.py media", tools = listOf("python3"),
            signIn = SeedSignIn(host)),
        mapOf("reader.py" to "print('x')\n", "seed.json" to "{}"),
    )
    private val nothingNamed = SiteSeed(plain, SeedSpec(files = listOf("reader.py"), list = "python3 reader.py list {url}", media = "python3 reader.py media"), mapOf("reader.py" to "print('x')\n", "seed.json" to "{}"))

    @BeforeTest
    fun install() { SiteSeeds.all = mapOf(site to seed, plain to nothingNamed) }

    @AfterTest
    fun tearDown() { SiteSeeds.all = before; h.close() }

    private val header = "Cookie: " + (1..12).joinToString("; ") { "c$it=SENTINEL-$it" }
    private val future = 1_893_456_000L
    private fun line(domain: String, name: String, exp: Long = future, httpOnly: Boolean = false, flag: String = "FALSE") =
        "${if (httpOnly) "#HttpOnly_" else ""}$domain\t$flag\t/\tTRUE\t$exp\t$name\tSENTINEL-$name\n"
    private fun file(vararg lines: String) = "# Netscape HTTP Cookie File\n" + lines.joinToString("")

    private fun set(text: String, forSite: String = site) = h.service.setSession(forSite, text)
    private fun refused(r: SessionResult) = assertIs<SessionResult.Refused>(r)
    private val refusal get() = "Auto-fetch can't sign in to $site, so it takes no session for it."

    // ---- no session ----

    @Test
    fun `a Cookie header and a cookies txt holding cookies on the sign-in host are both refused 422 with the sentence and nothing is stored`() {
        for (paste in listOf(header, file(line(host, "session", httpOnly = true), line(host, "session.sig", httpOnly = true)), file(line(".$site", "session")))) {
            val r = refused(set(paste))
            assertEquals(422, r.status)
            assertEquals(refusal, r.reason)
            assertFalse("SENTINEL" in r.reason)
        }
        assertNull(h.store.session(site), "nothing was stored")
    }

    @Test
    fun `a site with no reader or a reader that names no sign-in host still takes the twelve-cookie header`() {
        assertIs<SessionResult.Saved>(set(header, plain))
        assertIs<SessionResult.Saved>(set(header, "noreader.example.fo"))
        assertEquals(plain, SiteSeeds.forSite(plain)?.domain)
        assertNull(SiteSeeds.signIn(plain))
    }

    @Test
    fun `the dr_dk reader this build carries names login_dr_dk`() {
        assertEquals("login.dr.dk", assertNotNull(before["dr.dk"]?.signIn, "the dr.dk seed names a sign-in").host)
    }

    // ---- the routes ----

    private fun app(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        val cfg = ConfigStore("${h.dir}/config.toml").also { it.load() }
        runBlocking { cfg.update(cfg.current.copy(autofetch = dev.jellystructure.config.AutofetchConfig(enabled = true))) }
        val runtime = AutofetchRuntime(h.store, h.engine, h.service, h.lanes, h.world, CoroutineScope(Dispatchers.Default))
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults = true }) }
            routing { route("/api") { autofetchRoutes(cfg, runtime) } }
        }
        block()
    }

    private fun body(text: String) = Json.encodeToString(JsonObject.serializer(), buildJsonObject { put("cookies", JsonPrimitive(text)) })

    @Test
    fun `PUT answers 422 with the sentence and GET gives the reader's site its signInHost and the other null`() = app {
        val no = client.put("/api/autofetch/sites/$site/session") { contentType(ContentType.Application.Json); setBody(body(header)) }
        assertEquals(HttpStatusCode.UnprocessableEntity, no.status)
        assertTrue(refusal in no.bodyAsText().replace("\\u0027", "'"), no.bodyAsText())
        assertFalse("SENTINEL" in no.bodyAsText())
        assertEquals(HttpStatusCode.OK, client.put("/api/autofetch/sites/$plain/session") { contentType(ContentType.Application.Json); setBody(body(header)) }.status)
        val list = Json.parseToJsonElement(client.get("/api/autofetch").bodyAsText()).jsonObject["sites"]!!.jsonArray
        val by = list.associate { it.jsonObject["site"]!!.jsonPrimitive.content to it.jsonObject["signInHost"] }
        assertEquals(kotlinx.serialization.json.JsonNull, by[plain], "a site with no reader says null")
        assertFalse("SENTINEL" in client.get("/api/autofetch").bodyAsText())
    }

    // ---- the ending ----

    private class Box : Sandbox {
        override suspend fun shell(workspace: String, command: String, timeoutSec: Int) = ExecResult(0, "ok\n")
        override suspend fun writeFile(workspace: String, path: String, text: String): String? = null
        override suspend fun clean(workspace: String) {}
    }

    private val proxy = SandboxProxy({ listOf("93.184.216.34") }, { _, deliver -> deliver(UpstreamHead(200, emptyList()), io.ktor.utils.io.ByteReadChannel("x".encodeToByteArray())) })
    private val page = "https://$site/sendingar/royndin"

    private fun items() = ScriptListing.Items((1..3).map { n -> ListedItem(title = "Royndin 2026 · $n. partur", link = "https://$site/sendingar/royndin/$n", id = "R$n", season = "2026", episode = "$n", published = "2026-0$n-10", order = n - 1) })

    private fun seeded(sandbox: Sandbox? = Box()) = Investigator(
        ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world),
        libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-12-22" },
        sandbox = sandbox, sandboxProxy = proxy,
    )

    private fun tmdb() { h.world.tmdbEps = (1..3).map { TmdbEpisodeFact(2026, it, "Royndin 2026 · $it. partur", "2026-0$it-10") } }

    private val ending = "It didn't work: $site lists 3 episodes but plays them only to someone signed in, and auto-fetch can't sign in to $site."

    @Test
    fun `a reader that exits 3 after a listing of three ends at once with no session stored and no model call`() {
        h.tools.scriptHost = object : ScriptHost {
            override suspend fun list(workspace: String, script: ScriptSpec, command: String, pageUrl: String) = items()
            override suspend fun media(workspace: String, script: ScriptSpec, command: String, item: ListedItem, dest: String) =
                ScriptMedia.Failed("The media script exited with 3.", stderr = "SESSION_REFUSED $site plays this only to someone signed in")
        }
        tmdb()
        assertNull(h.store.session(site), "no session is stored")
        val out = runBlocking { seeded().run("inv1", page, 9000001, false, null) {} }.view
        assertEquals("failed", out.state)
        assertEquals(0, ai.sent.size, "no model call")
        assertEquals(0L, out.spentMicroUsd)
        assertTrue(out.needsSignIn)
        assertEquals(host, out.signInHost)
        assertEquals(ending, out.reason)
        assertFalse("Paste a new one" in out.reason!!)
        assertFalse(runBlocking { h.lanes.forSite(site).state().stopped }, "a finding does not stop the site")
    }

    @Test
    fun `a reader that fails another way goes to the model and an accepted needs_sign_in gets the same sentence`() {
        val h2 = h
        h2.site.mediaNeedsCookie = "s=ok"; h2.site.listingExtra = """<link rel="preload" href="https://media.example.fo/">"""
        SiteSeeds.all = mapOf(site to seed)
        val recipe = """{"list":{"kind":"html","item_selector":"li.ep","fields":{"title":"a","link":"a@href","published":"time@datetime","description":"p"}},"media":{"kind":"hls","manifest":"https://media.example.fo/{value}/master.m3u8","item_page":{"pattern":"var media = '(?<value>[A-Za-z0-9]+)'"}},"numbering":"date","series":{"name":"h1","description":"p.about","image":"img.poster@src"},"hosts":["media.example.fo"],"audio_language":"fao"}"""
        ai.tool("fetch", """{"url":"https://$site/sendingar/dagbok"}""")
        ai.tool("probe", """{"url":"https://media.example.fo/DOV7327/master.m3u8"}""")
        ai.answer("""{"verdict":"needs_sign_in","reason":"Log ind","recipe":$recipe,"examples":[{"title":"Dagbók · 27. oktober","date":"2026-10-27"}]}""")
        val out = runBlocking { seeded(sandbox = null).run("inv2", h.dagbokUrl, null, true, null) {} }.view
        assertTrue(out.needsSignIn, out.reason)
        assertEquals("It didn't work: $site lists 12 episodes but plays them only to someone signed in, and auto-fetch can't sign in to $site.", out.reason)
        assertEquals(host, out.signInHost)
    }

    @Test
    fun `a site with no sign-in host keeps the old sentences`() {
        assertEquals("It didn't work: $plain lists 3 episodes but plays them only to someone signed in. Auto-fetch cannot sign in by itself.", SignIn.sentence(plain, 3))
        assertEquals("It didn't work: $plain lists 3 episodes but plays them only to someone signed in, and the session stored for $plain did not open them. Paste a new one.", SignIn.sentence(plain, 3, true))
        assertEquals(ending, SignIn.sentence(site, 3, true), "a stored session changes nothing there")
    }

    // ---- the start ----

    private fun runtime() = AutofetchRuntime(h.store, h.engine, h.service, h.lanes, h.world, CoroutineScope(Dispatchers.Unconfined))
    private fun forgotLines() = h.world.activities.filter { it.startsWith("Auto-fetch forgot the session stored for") }

    @Test
    fun `a session stored for such a site is forgotten at start with one Activity line - its kept record goes and a run-out stop resumes`() = runBlocking<Unit> {
        h.store.putSession(site, file(line(".$site", "session")), 1L, null)
        h.store.putSession(plain, file(line(".$plain", "session")), 1L, null)
        h.store.keep(site, Learned(emptyList(), listOf("$host/oidc/authorize · status 200"), "x", 1L))
        h.lanes.forSite(site).stop(SiteSessions.expiredReason(site))
        assertTrue(h.lanes.forSite(site).state().stopped)

        runtime().forgetSessionsNoSiteCanTake()
        assertNull(h.store.session(site))
        assertNull(h.store.learned(site), "FR-17.14's record goes with it")
        assertFalse(h.lanes.forSite(site).state().stopped, "the run-out stop resumes")
        assertEquals(listOf("Auto-fetch forgot the session stored for $site: it can't sign in to that site."), forgotLines())
        assertNotNull(h.store.session(plain), "another site's session is left alone")

        runtime().forgetSessionsNoSiteCanTake()
        assertEquals(1, forgotLines().size, "once")
    }

    // ---- a run ----

    @Test
    fun `a run that meets the sign-in on such a site fails with the sentence and does not stop the site - another site stops as before`() = runBlocking<Unit> {
        val lane = h.lanes.forSite(site)
        val o = lane.programFailure("yt-dlp: login required", null, needsLogin = true)
        val failed = assertIs<LaneOutcome.Failed>(o)
        assertEquals("It didn't work: $site plays this only to someone signed in, and auto-fetch can't sign in to $site.", failed.reason)
        assertFalse(lane.state().stopped)
        val other = h.lanes.forSite(plain)
        assertIs<LaneOutcome.Stopped>(other.programFailure("yt-dlp: login required", null, needsLogin = true))
        assertTrue(other.state().stopped)
    }

    // ---- a repair ----

    private var ids = 0
    private val investigations: Investigations = Investigations(
        ai,
        Investigator(ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world), libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-12-22" }),
        h.service, h.store, h.world, CoroutineScope(Dispatchers.Unconfined), h.engine,
    ) { "rep${++ids}" }

    private fun settle() = runBlocking { withTimeout(60_000) { investigations.settled() } }
    private fun couldNotRepair() = h.world.activities.filter { it.startsWith("Auto-fetch could not repair") }
    private fun answer(verdict: String) = """{"verdict":"$verdict","reason":"x","recipe":{"list":{"kind":"html","item_selector":"li.item","fields":{"title":"a","link":"a@href","published":"time@datetime","description":"p"}},"media":{"kind":"hls","manifest":"https://media.example.fo/{value}/master.m3u8","item_page":{"pattern":"var media = '(?<value>[A-Za-z0-9]+)'"}},"numbering":"date","series":{"name":"h1","description":"p.about","image":"img.poster@src"},"hosts":["media.example.fo"],"audio_language":"fao"},"examples":[{"title":"Dagbók · 27. oktober","date":"2026-10-27"}]}"""

    @Test
    fun `a repair on such a site keeps its one try a day with no hold for a session and writes its warning once`() = runBlocking<Unit> {
        h.engine.repairHook = investigations
        val f = h.saveDagbok()
        h.site.listingClass = "item"; h.site.mediaNeedsCookie = "s=ok"; h.site.gatedStatus = 404; h.site.listingExtra = """<link rel="preload" href="https://media.example.fo/">"""
        ai.answer(answer("needs_sign_in"))
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        val warning = "Auto-fetch could not repair Dagbók: $site plays it only to someone signed in, and auto-fetch can't sign in to $site."
        assertEquals(listOf(warning), couldNotRepair())
        assertEquals("needs_sign_in", h.store.lastRepair(f.id)!!.second)

        // The same day: no second try.
        h.clock.advanceHours(1); h.store.setState(f.id, "ok", "")
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(1, ai.sent.size)

        // A day later the repair runs again, though no session was saved (none can be), and does not repeat its warning.
        h.clock.advanceHours(25); h.store.setState(f.id, "ok", "")
        ai.answer(answer("needs_sign_in"))
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(2, ai.sent.size)
        assertEquals(listOf(warning), couldNotRepair(), "written once")

        // A repair that ends some other way, then one that meets the sign-in again: the warning comes back once.
        h.clock.advanceHours(25); h.store.setState(f.id, "ok", "")
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(3, ai.sent.size)
        assertEquals("failed", h.store.lastRepair(f.id)!!.second)
        h.clock.advanceHours(25); h.store.setState(f.id, "ok", "")
        ai.answer(answer("needs_sign_in"))
        h.engine.run(f.id, RunTrigger.MANUAL); settle()
        assertEquals(listOf(warning, warning), couldNotRepair())
    }
}
