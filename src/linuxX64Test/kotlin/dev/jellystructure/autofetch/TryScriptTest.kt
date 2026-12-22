package dev.jellystructure.autofetch

import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-9621 (DEB-8850, FR-17.14, Acceptance 28 *Trying with the session*) — `try_script` runs a workspace script with the session placed and answers scrubbed; what an
 * investigation that did not end in a saved recipe learned is kept for the site's next one; `max_turns` below 40 is raised once. A recording sandbox stands in for the
 * container, and a script is a lambda that makes requests through the proxy. Stand-in values only.
 */
@OptIn(ExperimentalEncodingApi::class)
class TryScriptTest {
    private val cookie = "SENTINEL-cookie-Zk3Pq9xW7mTv"
    private val token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ4eXoifQ.c2lnbmF0dXJlLXZhbHVlLTEyMw"
    private val mail = "someone@example.org"
    private val cookiesTxt = "# Netscape HTTP Cookie File\n.example.fo\tTRUE\t/\tTRUE\t1893456000\tsid\t$cookie\n"
    private val site = "varpid.example.fo"

    private val h = Harness()
    private val ai = FakeAi()
    private var upstream = 0
    private val proxy = SandboxProxy({ listOf("93.184.216.34") }, { _, deliver -> upstream++; deliver(UpstreamHead(200, emptyList()), ByteReadChannel("x".encodeToByteArray())) })

    @AfterTest
    fun tearDown() = h.close()

    private inner class Box : Sandbox {
        /** Each command with the session it carried (null = none). */
        val ran = ArrayList<Pair<String, String?>>()
        val written = ArrayList<Pair<String, String>>()
        var stdout = "status 200\nkeys: id, title, streams\n"
        var stderr = ""
        /** What the script does while it runs: requests through the proxy, as a real one would. */
        var requests = 0
        var statuses = ArrayList<Int>()
        /** Whether the script's requests carry a `Cookie` header, as a script that reads the session file does. */
        var sendsCookie = true

        private suspend fun serve(command: String, session: String?): ExecResult {
            ran += command to session
            if (".try.out" in command && "base64" in command) return ExecResult(0, "OUT=${Base64.encode(stdout.encodeToByteArray())}\nERR=${Base64.encode(stderr.encodeToByteArray())}\n")
            if (".try.out" in command) {
                for (n in 1..requests) proxy.serve(ProxyRequest("GET", "https://$site/api/$n?token=abc", if (sendsCookie) listOf("Cookie" to "sid=x") else emptyList(), null)) { status, _, _ -> statuses += status }
                return ExecResult(0, "EXIT=0\n")
            }
            return ExecResult(0, "")
        }
        override suspend fun shell(workspace: String, command: String, timeoutSec: Int) = serve(command, null)
        override suspend fun shellWithSession(workspace: String, command: String, timeoutSec: Int, cookiesTxt: String) = serve(command, cookiesTxt)
        override suspend fun writeFile(workspace: String, path: String, text: String): String? { written += path to text; return null }
        override suspend fun clean(workspace: String) {}
    }

    private fun investigator(box: Sandbox?) = Investigator(
        ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world),
        libraries = { emptyList() }, existing = { emptySet() }, today = { "2026-12-21" },
        sandbox = box, sandboxProxy = proxy, memory = h.store,
    )

    private fun run(box: Sandbox?, id: String = "inv1") = runBlocking { investigator(box).run(id, h.dagbokUrl, null, true, null) {} }
    private val giveUp = """{"verdict":"not_a_series","reason":"x"}"""
    private val tryIt = """{"path":"probe.py","args":["--episode","1"]}"""

    @Test
    fun `try_script on a signed-in answer returns its keys with the session placed for that command alone`() {
        h.service.setSession(site, cookiesTxt)
        val box = Box().also { it.requests = 5 }
        ai.tool("try_script", tryIt); ai.answer(giveUp)
        val out = run(box)
        assertTrue("exit code: 0" in ai.resultOf(1), ai.resultOf(1))
        assertTrue("keys: id, title, streams" in ai.resultOf(1), ai.resultOf(1))
        val script = box.ran.filter { "'probe.py'" in it.first }
        assertEquals(1, script.size)
        assertTrue("python3 'probe.py' '--episode' '1'" in script[0].first, script[0].first)
        assertEquals(cookiesTxt, script[0].second, "the session is placed for the script's own command")
        assertTrue(box.ran.filter { it !== script[0] }.all { it.second == null }, "the read-back of its output carries none")
        assertEquals(List(5) { 200 }, box.statuses)
        assertEquals(0, out.view.requests, "its requests are not on n of 60")
    }

    @Test
    fun `a cookie value and an e-mail address and a token that the script prints come back scrubbed`() {
        h.service.setSession(site, cookiesTxt)
        val box = Box().also {
            it.stdout = "sid=$cookie\nmail $mail\nBearer $token\nkeys: id\n"
            it.stderr = "warning: $mail $cookie"
        }
        ai.tool("try_script", """{"path":"probe.py"}"""); ai.answer(giveUp)
        run(box)
        val seen = ai.resultOf(1)
        assertTrue("keys: id" in seen, seen)
        for (secret in listOf(cookie, mail, token)) assertFalse(secret in seen, "'$secret' must not reach the model: $seen")
        assertFalse(cookie in ai.sent.joinToString(), "no request to the model holds the session value")
    }

    @Test
    fun `the model chooses arguments and never a shell line`() {
        val box = Box()
        ai.tool("try_script", """{"path":"probe.py","args":["a b","it's; rm -rf ~"]}"""); ai.answer(giveUp)
        run(box)
        val c = box.ran.first { "'probe.py'" in it.first }.first
        assertTrue("'a b' 'it'\\''s; rm -rf ~'" in c, c)
    }

    @Test
    fun `a path outside the workspace and a file that is not a script are refused`() {
        val box = Box()
        ai.tools("try_script", listOf("""{"path":"/etc/passwd"}""", """{"path":"../x.py"}""", """{"path":"notes.txt"}""")); ai.answer(giveUp)
        run(box)
        val results = ai.results(1)
        assertTrue(results.all { it.startsWith("try_script") || "workspace" in it || "path" in it }, results.toString())
        assertTrue(box.ran.none { "base64" in it.first || ".try.out" in it.first }, "nothing ran")
    }

    @Test
    fun `a 16th call is refused`() {
        val box = Box()
        ai.limit = 50_000_000L
        ai.tools("try_script", List(16) { tryIt }); ai.answer(giveUp)
        val out = run(box)
        assertEquals(2, ai.sent.size, "${out.view.state}: ${out.view.reason}")
        val results = ai.results(1)
        assertEquals(16, results.size)
        assertTrue(results.take(15).all { it.startsWith("exit code: 0") }, results.toString())
        assertTrue("15 calls" in results[15] && "spent" in results[15], results[15])
        assertEquals(15, box.ran.count { "'probe.py'" in it.first }, "the 16th never ran")
    }

    @Test
    fun `each call has its own 30 requests and none of them is on the model's reads`() {
        val box = Box().also { it.requests = 31 }
        ai.tools("try_script", List(2) { tryIt }); ai.answer(giveUp)
        val out = run(box)
        val results = ai.results(1)
        assertTrue(results.all { "more than 30 requests in this call" in it }, results.toString())
        // 31 asked in each call: the 31st is refused, the 30 before it are served, and the second call starts again from none.
        assertEquals(60, box.statuses.count { it == 200 })
        assertEquals(2, box.statuses.count { it == 429 })
        assertEquals(0, out.view.requests, "none of it is on the model's 60")
    }

    private val needsSignIn = """{"verdict":"needs_sign_in","reason":"401"}"""

    private val recipeJson = """{"list":{"kind":"html","item_selector":"li.ep","fields":{"title":"a","link":"a@href","published":"time@datetime","description":"p"}},"media":{"kind":"hls","manifest":"https://media.example.fo/{value}/master.m3u8","item_page":{"pattern":"var media = '(?<value>[A-Za-z0-9._-]+)'"}},"numbering":"date","series":{"name":"h1","description":"p.about","image":"img.poster@src"},"hosts":["media.example.fo"],"audio_language":"fao"}"""
    private val needsSignInWithRecipe = """{"verdict":"needs_sign_in","reason":"401","recipe":$recipeJson,"examples":[{"title":"Dagbók · 27. oktober","date":"2026-10-27"}]}"""
    private val signedInOnly = "It didn't work: $site lists 12 episodes but plays them only to someone signed in, and the session stored for $site did not open them. Paste a new one."

    /** The fixture of *A session that does not sign in*: the data address answers `200` to anyone, the media answers `4xx` to the anonymous viewer, and the stored session lacks the cookie that plays it. */
    private fun wall() { h.site.mediaNeedsCookie = "s=ok"; h.site.gatedStatus = 404; h.site.listingExtra = """<link rel="preload" href="https://media.example.fo/">""" }

    private fun runWithLibrary(box: Sandbox?, id: String = "inv1") = runBlocking {
        Investigator(ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world), libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-12-22" }, sandbox = box, sandboxProxy = proxy, memory = h.store)
            .run(id, h.dagbokUrl, null, true, null) {}
    }
    private fun lastUserMessage(sent: Int) = Json.parseToJsonElement(ai.sent[sent]).jsonObject["messages"]!!.jsonArray.last().jsonObject["content"]!!.jsonPrimitive.content
    private fun everythingSent() = ai.sent.joinToString("\n")

    @Test
    fun `a try_script that got a 2xx with the cookies sent says what was measured and never that the session works - FR-17-16`() {
        h.service.setSession(site, cookiesTxt)
        val box = Box().also { it.requests = 2 }
        ai.tool("try_script", tryIt); ai.answer(giveUp)
        run(box)
        assertTrue("Your script reached $site/api/1 with the stored cookies sent and got 200 (measured by the engine). That shows the address answers. It does not show that the viewer is signed in: many sites answer anyone. Look at what the answer holds." in ai.resultOf(1), ai.resultOf(1))
        assertFalse("works here" in everythingSent() || "do not answer `needs_sign_in`" in everythingSent(), "no text the model is sent says the session works or forbids needs_sign_in")
    }

    @Test
    fun `a needs_sign_in before any session-sent request is refused with the unsent-reads sentence and asked for one try_script`() {
        wall()
        h.service.setSession(site, cookiesTxt)
        ai.answer(needsSignInWithRecipe); ai.answer(giveUp)
        runWithLibrary(Box())
        val correction = lastUserMessage(1)
        assertTrue(SignIn.SESSION_NOT_TRIED in correction && "Run one script with `try_script`" in correction, correction)
        assertFalse("script recipe" in correction || "`prove` it" in correction, "it no longer asks for a whole recipe and its proof")
    }

    @Test
    fun `a needs_sign_in after a session-sent request is accepted whatever its status and ends with the stored session sentence and one log line`() {
        wall()
        h.service.setSession(site, cookiesTxt)
        val box = Box().also { it.requests = 1 }
        ai.tool("try_script", tryIt); ai.answer(needsSignInWithRecipe)
        lateinit var out: Outcome
        val log = h.captureLog { out = runWithLibrary(box) }
        assertEquals("failed", out.view.state)
        assertTrue(out.view.needsSignIn)
        assertEquals(signedInOnly, out.view.reason)
        assertFalse("works here" in everythingSent())
        val line = log.lines().single { "needs a sign-in with the session stored" in it }
        assertTrue("1 request sent a cookie or authorization header · the last: $site/api/1 · status 200" in line, line)
        assertFalse(cookie in log || "token=abc" in line, "no value and no query")
    }

    @Test
    fun `a script request that sent no cookie does not open the gate`() {
        wall()
        h.service.setSession(site, cookiesTxt)
        val box = Box().also { it.requests = 1; it.sendsCookie = false }
        ai.tool("try_script", tryIt); ai.answer(needsSignInWithRecipe); ai.answer(giveUp)
        runWithLibrary(box)
        assertTrue(SignIn.SESSION_NOT_TRIED in lastUserMessage(2), lastUserMessage(2))
    }

    @Test
    fun `a page whose media plays to the anonymous viewer never ends as Needs a sign-in though the session was tried`() {
        h.service.setSession(site, cookiesTxt)
        val box = Box().also { it.requests = 1 }
        ai.tool("try_script", tryIt); ai.answer(needsSignInWithRecipe); ai.answer(giveUp)
        val out = runWithLibrary(box)
        assertFalse(out.view.needsSignIn, out.view.reason)
        assertTrue(SignIn.NO_PROOF in lastUserMessage(2), lastUserMessage(2))
    }

    @Test
    fun `with no session stored the ending keeps its sentence`() {
        wall()
        ai.answer(needsSignInWithRecipe)
        val out = runWithLibrary(Box())
        assertEquals("It didn't work: $site lists 12 episodes but plays them only to someone signed in. Auto-fetch cannot sign in by itself.", out.view.reason)
    }

    @Test
    fun `the opening message of a site with a session says what a signed-in answer looks like`() {
        h.service.setSession(site, cookiesTxt)
        ai.answer(giveUp)
        run(Box())
        val opening = Json.parseToJsonElement(ai.sent[0]).jsonObject["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
        assertTrue("A signed-in answer holds what only a signed-in viewer gets" in opening && "has refused the session" in opening, opening)
    }

    @Test
    fun `a page asset that answers 200 with the session is not the session working`() {
        h.service.setSession(site, cookiesTxt)
        val box = Box().also { it.requests = 0 }
        runBlocking { proxy.serve(ProxyRequest("GET", "https://$site/app.js", emptyList(), null)) { _, _, _ -> } }
        ai.tool("try_script", tryIt); ai.answer(giveUp)
        run(box)
        assertFalse("measured by the engine" in ai.resultOf(1), ai.resultOf(1))
    }

    @Test
    fun `halfway once a run that has not tried prove is told where it stands - with a session stored it is told to use try_script`() {
        h.service.setSession(site, cookiesTxt)
        ai.maxTurns = 10
        repeat(7) { ai.tool("shell", """{"command":"ls"}""") }
        ai.answer(giveUp)
        run(Box())
        assertFalse("not yet tried `prove`" in ai.resultOf(4), "turn 4 of 10 is before the half")
        assertTrue("Turn 5 of 10, and you have not yet tried `prove`." in ai.resultOf(5) && "only `try_script` and `prove` place it" in ai.resultOf(5), ai.resultOf(5))
        assertFalse("not yet tried `prove`" in ai.resultOf(6), "once")
    }

    @Test
    fun `halfway a run that has seen the session work is told so and a run that tried prove is told nothing`() {
        h.service.setSession(site, cookiesTxt)
        ai.maxTurns = 10
        ai.tool("try_script", tryIt)
        repeat(5) { ai.tool("shell", """{"command":"ls"}""") }
        ai.answer(giveUp)
        run(Box().also { it.requests = 1 })
        assertTrue("Turn 5 of 10" in ai.resultOf(5) && "with the stored cookies sent and got 200 (measured by the engine)" in ai.resultOf(5), ai.resultOf(5))
        val ai2 = FakeAi().also { it.maxTurns = 10; it.tool("prove", """{"recipe":{}}"""); repeat(5) { _ -> it.tool("shell", """{"command":"ls"}""") }; it.answer(giveUp) }
        runBlocking { Investigator(ai2, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world), libraries = { emptyList() }, existing = { emptySet() }, today = { "2026-12-21" }, sandbox = Box(), sandboxProxy = proxy, memory = h.store).run("inv2", h.dagbokUrl, null, true, null) {} }
        assertTrue((1..5).none { "not yet tried `prove`" in ai2.resultOf(it) })
    }

    @Test
    fun `the opening message of a site with a kept record and a session says to run the kept script with try_script first`() {
        h.service.setSession(site, cookiesTxt)
        h.store.keep(site, Learned(listOf(ScriptFile("a.py", "x")), listOf("$site/x · status 200 · session placed"), "it failed", 1L))
        ai.answer(giveUp)
        run(Box())
        val opening = Json.parseToJsonElement(ai.sent[0]).jsonObject["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
        assertTrue("run a kept script with `try_script` before reading anything with your own fetch" in opening, opening)
    }

    @Test
    fun `without a sandbox there is no try_script`() {
        ai.tool("try_script", tryIt); ai.answer(giveUp)
        run(null)
        assertTrue("There is no tool called 'try_script'" in ai.resultOf(1))
        assertFalse("try_script" in Json.parseToJsonElement(ai.sent[0]).jsonObject["tools"]!!.jsonArray.joinToString { it.jsonObject["name"]!!.jsonPrimitive.content })
        assertNull(h.store.learned(site), "nothing is kept without a sandbox")
    }

    @Test
    fun `an investigation that runs out of steps leaves its scripts and its reached list and its reason for the next one`() {
        h.service.setSession(site, cookiesTxt)
        val box = Box().also { it.requests = 2 }
        ai.maxTurns = 3
        ai.tool("write_file", buildJsonObject { put("path", "probe.py"); put("text", "print('hello')") }.toString())
        ai.tool("try_script", tryIt)
        ai.tool("shell", """{"command":"ls"}""")
        val first = run(box)
        assertTrue(first.view.outOfSteps, first.view.reason)
        val kept = assertNotNull(h.store.learned(site))
        assertEquals(listOf(ScriptFile("probe.py", "print('hello')")), kept.scripts)
        assertTrue("$site/api/1 · status 200 · session placed" in kept.reached, kept.reached.toString())
        assertTrue(kept.reached.none { "?" in it || "token" in it }, "no query and no value: ${kept.reached}")
        assertTrue("3 steps" in kept.reason, kept.reason)

        // The next investigation on the site starts with them in its workspace and in its opening message.
        val ai2 = FakeAi().also { it.answer(giveUp) }
        val box2 = Box()
        runBlocking { Investigator(ai2, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world), libraries = { emptyList() }, existing = { emptySet() }, today = { "2026-12-21" }, sandbox = box2, sandboxProxy = proxy, memory = h.store).run("inv2", h.dagbokUrl, null, true, null) {} }
        assertEquals(listOf("probe.py" to "print('hello')"), box2.written, "in its workspace before turn 1")
        val opening = Json.parseToJsonElement(ai2.sent[0]).jsonObject["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
        assertTrue("An earlier investigation on this site got this far" in opening, opening)
        assertTrue("$site/api/1 · status 200 · session placed" in opening, opening)
        assertTrue("print('hello')" in opening, opening)
        assertTrue(kept.reason in opening, opening)
    }

    @Test
    fun `a saved recipe and forget session each clear what was kept`() {
        h.service.setSession(site, cookiesTxt)
        fun keep() = h.store.keep(site, Learned(listOf(ScriptFile("a.py", "x")), listOf("$site/x · status 200 · no session"), "it failed", 1L))
        keep()
        assertTrue(h.service.forgetSession(site))
        assertNull(h.store.learned(site), "Forget session clears it")
        keep()
        runBlocking { h.service.save(SaveRequest(h.dagbokUrl, null, true, h.dagbokRecipe)) }
        assertNull(h.store.learned(site), "a saved recipe clears it")
    }

    @Test
    fun `an investigation that learned nothing leaves what an earlier one kept`() {
        h.store.keep(site, Learned(listOf(ScriptFile("a.py", "x")), emptyList(), "earlier", 1L))
        ai.on = false
        run(Box())
        assertEquals("earlier", h.store.learned(site)?.reason)
    }

    @Test
    fun `the latest investigation replaces what the one before kept`() {
        h.store.keep(site, Learned(listOf(ScriptFile("a.py", "x")), listOf("old"), "earlier", 1L))
        val box = Box()
        ai.tool("write_file", buildJsonObject { put("path", "b.py"); put("text", "y") }.toString()); ai.answer(giveUp)
        run(box)
        val kept = assertNotNull(h.store.learned(site))
        assertEquals(listOf("a.py", "b.py"), kept.scripts.map { it.path }.sorted(), "the earlier scripts were in its workspace, so they are still its own")
        assertFalse("old" in kept.reached)
    }

    @Test
    fun `max_turns below 40 is raised once with the Activity line and a value saved later stays`() {
        var turns = 24
        val lines = ArrayList<String>()
        suspend fun start() = StepLimit.raiseOnce(h.store, 100L, { turns }, { turns = it; true }, { lines += it })
        runBlocking { start() }
        assertEquals(40, turns)
        assertEquals(listOf("Steps per investigation raised from 24 to 40 for the AI's new tools."), lines)
        turns = 24   // the admin saves 24 afterwards
        runBlocking { start() }
        assertEquals(24, turns, "it stays")
        assertEquals(1, lines.size)
    }

    @Test
    fun `a value of 40 or more is left alone and a save that fails is tried again at the next start`() {
        var turns = 55
        val lines = ArrayList<String>()
        runBlocking { StepLimit.raiseOnce(h.store, 1L, { turns }, { turns = it; true }, { lines += it }) }
        assertEquals(55, turns); assertTrue(lines.isEmpty())
        assertTrue(h.store.onceDone(StepLimit.ONCE))

        val h2 = Harness()
        try {
            var t = 24
            runBlocking { StepLimit.raiseOnce(h2.store, 1L, { t }, { false }, { lines += it }) }
            assertEquals(24, t); assertFalse(h2.store.onceDone(StepLimit.ONCE))
            runBlocking { StepLimit.raiseOnce(h2.store, 2L, { t }, { t = it; true }, { lines += it }) }
            assertEquals(40, t)
        } finally { h2.close() }
    }
}
