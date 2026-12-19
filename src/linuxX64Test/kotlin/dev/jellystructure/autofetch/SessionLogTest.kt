package dev.jellystructure.autofetch

import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-9293 (DEB-9097, FR-17.12) — the autofetch log says whether the stored session was attached to a read, placed for a script run and sent by a script's request,
 * with the status it got and never a value; and `needs_sign_in` with a session stored waits for a proof that had it. Stand-in site, stand-in values.
 */
class SessionLogTest {
    private val h = Harness()
    private val ai = FakeAi()
    private val site = "varpid.example.fo"
    private val media = "https://media.example.fo/DOV7327/master.m3u8"
    private val cookie = "SENTINEL-cookie-Zk3Pq9xW7mTv"
    private val cookiesTxt = "# Netscape HTTP Cookie File\n.example.fo\tTRUE\t/\tTRUE\t1893456000\ts\t$cookie\n"

    @AfterTest
    fun tearDown() = h.close()

    private fun lane(signedIn: Boolean) = runBlocking { h.lanes.forSite(site, signedIn = signedIn, proving = true) }

    private fun read(signedIn: Boolean) = h.captureLog { runBlocking { lane(signedIn).page("$media?token=SECRET-QUERY", Expect.ANY, hosts = setOf("media.example.fo")) } }

    // ---- an engine read ----

    @Test
    fun `a read with the session attached says so and the status it got`() {
        h.site.mediaNeedsCookie = "s=$cookie"
        h.service.setSession(site, cookiesTxt)
        val log = read(signedIn = true)
        assertTrue("read media.example.fo/DOV7327/master.m3u8 · session attached (1 cookie) · status 200" in log, log)
        assertFalse(cookie in log || "SECRET-QUERY" in log, "no value and no query: $log")
    }

    @Test
    fun `a read that is refused with the session attached says both`() {
        h.site.mediaNeedsCookie = "s=ok"
        h.service.setSession(site, cookiesTxt)
        val log = read(signedIn = true)
        assertTrue("session attached (1 cookie) · status 403" in log, log)
    }

    @Test
    fun `a read from a view with no session and a site with none stored say why none went`() {
        h.site.mediaNeedsCookie = "s=ok"
        h.service.setSession(site, cookiesTxt)
        assertTrue("session not attached (this view sends none) · status 403" in read(signedIn = false), "anonymous view")
        h.service.forgetSession(site)
        assertTrue("session not attached (no session is stored for $site)" in read(signedIn = true), "none stored")
    }

    @Test
    fun `a stored session whose cookies have run out or match no host says so`() {
        h.site.mediaNeedsCookie = "s=ok"
        h.service.setSession(site, "# Netscape HTTP Cookie File\n.example.fo\tTRUE\t/\tTRUE\t1000\ts\t$cookie\n")
        assertTrue("not attached (all 1 matching cookies have run out)" in read(signedIn = true), "run out")
        h.service.setSession(site, "# Netscape HTTP Cookie File\n.example.fo\tTRUE\t/\tTRUE\t1893456000\ts\t$cookie\n")
        val other = h.captureLog { runBlocking { lane(true).page("https://elsewhere.example.org/x", Expect.ANY, hosts = setOf("elsewhere.example.org")) } }
        assertTrue("session not attached (none of the 1 stored cookies matches elsewhere.example.org)" in other, other)
        val unrecorded = h.captureLog { runBlocking { lane(true).page("https://elsewhere.example.org/x", Expect.ANY) } }
        assertTrue("session not attached (elsewhere.example.org is not a host the session may go to)" in unrecorded, unrecorded)
    }

    // ---- a script run and its requests ----

    private class Box : Sandbox {
        var during: () -> Unit = {}
        override suspend fun shell(workspace: String, command: String, timeoutSec: Int) = ExecResult(0, "BYTES=0\n")
        override suspend fun shellWithSession(workspace: String, command: String, timeoutSec: Int, cookiesTxt: String): ExecResult { during(); return ExecResult(0, "BYTES=0\n") }
        override suspend fun writeFile(workspace: String, path: String, text: String): String? = null
        override suspend fun clean(workspace: String) {}
    }

    private val script = ScriptSpec(files = listOf(ScriptFile("list.py", "x")), install = emptyList(), tools = listOf("python3"))

    private fun scriptRun(signedIn: Boolean, headers: List<Pair<String, String>>): String {
        h.service.setSession(site, cookiesTxt)
        val proxy = SandboxProxy({ listOf("93.184.216.34") }, { _, deliver -> deliver(UpstreamHead(401, emptyList()), ByteReadChannel("no".encodeToByteArray())) })
        val box = Box().also { b -> b.during = { runBlocking { proxy.serve(ProxyRequest("GET", "https://$site/api/v1/video?id=SECRET-QUERY", headers, null)) { _, _, body -> body?.cancel(null) } } } }
        val ctx = runBlocking { ScriptRunContext.of(lane(signedIn), setOf(site)) }
        return h.captureLog { runBlocking { withContext(ctx) { ScriptRunner(box, proxy, h.lanes).list("fetcher-f1", script, "python3 list.py", "https://$site/") } } }
    }

    @Test
    fun `a script run with the session placed whose request sends it says so and the status`() {
        val log = scriptRun(true, listOf("Cookie" to "s=$cookie"))
        assertTrue("the listing script in fetcher-f1 ran · session placed (1 cookie) · exit 0" in log, log)
        assertTrue("script request $site/api/v1/video · session placed in the sandbox · cookie or authorization header sent · status 401" in log, log)
        assertFalse(cookie in log || "SECRET-QUERY" in log, log)
    }

    @Test
    fun `a script that places the session and never sends it says that`() {
        val log = scriptRun(true, emptyList())
        assertTrue("session placed in the sandbox · no cookie or authorization header sent · status 401" in log, log)
    }

    @Test
    fun `a script run from a view with no session says none was placed`() {
        val log = scriptRun(false, emptyList())
        assertTrue("ran · no session placed (this view sends none) · exit 0" in log, log)
    }

    // ---- needs_sign_in with a session stored ----

    private fun investigator() = Investigator(
        ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world),
        libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-12-19" }, sandbox = Box(),
    )

    private val recipeJson = """{"list":{"kind":"html","item_selector":"li.ep","fields":{"title":"a","link":"a@href","published":"time@datetime","description":"p"}},"media":{"kind":"hls","manifest":"https://media.example.fo/{value}/master.m3u8","item_page":{"pattern":"var media = '(?<value>[A-Za-z0-9._-]+)'"}},"numbering":"date","series":{"name":"h1","description":"p.about","image":"img.poster@src"},"hosts":["media.example.fo"],"audio_language":"fao"}"""
    private fun needsSignIn() = """{"verdict":"needs_sign_in","reason":"401","recipe":$recipeJson,"examples":[{"title":"Dagbók · 27. oktober","date":"2026-10-27"}]}"""

    private fun wall() { h.site.mediaNeedsCookie = "s=ok"; h.site.gatedStatus = 401; h.site.listingExtra = """<link rel="preload" href="https://media.example.fo/">""" }

    @Test
    fun `needs_sign_in with a session stored and no proof that had it is refused and the model is told to try a script`() {
        wall()
        h.service.setSession(site, cookiesTxt)
        ai.answer(needsSignIn())
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        runBlocking { investigator().run("inv1", h.dagbokUrl, null, true, null) { } }
        assertTrue(SignIn.SESSION_NOT_TRIED in ai.sent[1], ai.sent[1].takeLast(600))
        assertTrue(Sandbox.SESSION_PATH in ai.sent[1], "the correction names where a script finds the session")
    }

    @Test
    fun `needs_sign_in with no session stored is not asked for a script`() {
        wall()
        ai.answer(needsSignIn())
        val out = runBlocking { investigator().run("inv1", h.dagbokUrl, null, true, null) { } }.view
        assertTrue(out.needsSignIn, out.reason)
        assertEquals(1, ai.sent.size)
    }

    @Test
    fun `needs_sign_in is accepted once a proof with the session attached was refused`() {
        wall()
        h.service.setSession(site, "# Netscape HTTP Cookie File\n.example.fo\tTRUE\t/\tTRUE\t1893456000\ts\twrong\n")
        ai.tool("prove", """{"recipe":$recipeJson}""")
        ai.answer(needsSignIn())
        val out = runBlocking { investigator().run("inv1", h.dagbokUrl, null, true, null) { } }.view
        assertTrue(out.needsSignIn, out.reason)
        assertFalse(ai.sent.any { SignIn.SESSION_NOT_TRIED in it }, "no correction was needed once the session had been refused")
    }
}
