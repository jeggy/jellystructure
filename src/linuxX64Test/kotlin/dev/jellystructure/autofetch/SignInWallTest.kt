package dev.jellystructure.autofetch

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * DEB-8876 (DEB-8850, FR-17.6, FR-17.7, Acceptance 28 *The sign-in wall* and *The session is never sent*) — a sign-in wall is found by the engine's own anonymous
 * media read of two listed items, a program's message is never the reason on screen, and the session's values never reach a request to Anthropic or a log line.
 * Stand-in site, stand-in values.
 */
class SignInWallTest {
    private val h = Harness()
    private val ai = FakeAi()
    private val site = "varpid.example.fo"

    @AfterTest
    fun tearDown() = h.close()

    private fun investigator(sandbox: Sandbox? = null) = Investigator(
        ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world),
        libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-12-18" },
        sandbox = sandbox,
    )

    private fun run(sandbox: Sandbox? = null) = runBlocking { investigator(sandbox).run("inv1", h.dagbokUrl, null, true, null) { } }

    private val recipeJson = """{"list":{"kind":"html","item_selector":"li.ep","fields":{"title":"a","link":"a@href","published":"time@datetime","description":"p"}},"media":{"kind":"hls","manifest":"https://media.example.fo/{value}/master.m3u8","item_page":{"pattern":"var media = '(?<value>[A-Za-z0-9._-]+)'"}},"numbering":"date","series":{"name":"h1","description":"p.about","image":"img.poster@src"},"hosts":["media.example.fo"],"audio_language":"fao"}"""
    private fun answer(verdict: String, reason: String = "Log ind for at afspille") =
        """{"verdict":"$verdict","reason":"$reason","recipe":$recipeJson,"examples":[{"title":"Dagbók · 27. oktober","date":"2026-10-27"}]}"""

    private val sentence = "It didn't work: $site lists 12 episodes but plays them only to someone signed in. Auto-fetch cannot sign in by itself."

    /** DR's wall: the media of every item answers `404` to a viewer who is not signed in, and plays with the session's cookie. */
    private fun wall(status: Int = 404) { h.site.mediaNeedsCookie = "sid=ok"; h.site.gatedStatus = status; h.site.listingExtra = """<link rel="preload" href="https://media.example.fo/">""" }

    // ---- FR-17.7 ----

    @Test
    fun `a 404 on the anonymous media of two items and a needs_sign_in answer end as Needs a sign-in in FR-3_6's sentence`() {
        wall()
        ai.tool("fetch", """{"url":"https://$site/sendingar/dagbok"}""")
        ai.answer(answer("needs_sign_in"))
        val out = run().view
        assertEquals("failed", out.state)
        assertTrue(out.needsSignIn, out.reason); assertFalse(out.notASeries)
        assertEquals(sentence, out.reason)
        assertFalse(runBlocking { h.lanes.forSite(site).state().stopped }, "a finding of the investigation does not stop the site")
        val anonymous = h.site.cookiesSeen.filter { Urls.host(it.first) == "media.example.fo" }
        assertTrue(anonymous.isNotEmpty() && anonymous.all { it.second == null }, "the media reads of the wall proof carry no session: $anonymous")
    }

    @Test
    fun `without the answer a 404 is not a sign-in and the model reads the site's status`() {
        wall()
        ai.tool("fetch", """{"url":"https://$site/sendingar/dagbok"}""")
        ai.answer(answer("series", "A daily programme."))
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        val out = run().view
        assertFalse(out.needsSignIn)
        assertTrue("the site answered 404" in ai.sent[2], "the correction names what the site answered")
    }

    @Test
    fun `a page that says sign in to play whose media plays anonymously is not a wall`() {
        h.site.listingExtra = """<link rel="preload" href="https://media.example.fo/">"""
        ai.tool("fetch", """{"url":"https://$site/sendingar/dagbok"}""")
        ai.answer(answer("needs_sign_in"))
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        val out = run().view
        assertFalse(out.needsSignIn)
        assertTrue(SignIn.NO_PROOF in ai.sent[2], "refused for want of proof, as DEB-3839 had it")
    }

    @Test
    fun `a media host that errors with a 500 is not a wall`() {
        wall(500)
        ai.tool("fetch", """{"url":"https://$site/sendingar/dagbok"}""")
        ai.answer(answer("needs_sign_in"))
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        assertFalse(run().view.needsSignIn)
        assertTrue(SignIn.NO_PROOF in ai.sent[2])
    }

    @Test
    fun `a reader that finds no playable format on two items counts and its message stays off the screen`() {
        val recipe = """{"list":{"kind":"ytdlp"},"media":{"kind":"ytdlp"},"numbering":"date","series":{"name":"h1","description":"p.about","image":"img.poster@src"},"hosts":[],"audio_language":"fao"}"""
        h.tools.ytdlpInfoOut = YtDlpOutput(false, message = "ERROR: [dr] No video formats found! SECRET-PROGRAM-WORDS")
        ai.tool("fetch", """{"url":"https://$site/sendingar/dagbok"}""")
        ai.answer("""{"verdict":"needs_sign_in","reason":"Log ind","recipe":$recipe,"examples":[]}""")
        val out = run().view
        assertTrue(out.needsSignIn, out.reason)
        assertEquals(sentence, out.reason)
        assertFalse("No video formats" in out.reason!! || "SECRET-PROGRAM-WORDS" in out.report!!.body)
    }

    @Test
    fun `another program's message is never the reason on screen and the model and the log still get it`() {
        val recipe = """{"list":{"kind":"ytdlp"},"media":{"kind":"ytdlp"},"numbering":"date","series":{"name":"h1","description":"p.about","image":"img.poster@src"},"hosts":[],"audio_language":"fao"}"""
        h.tools.ytdlpInfoOut = YtDlpOutput(false, message = "ERROR: Unsupported format SECRET-PROGRAM-WORDS")
        ai.tool("fetch", """{"url":"https://$site/sendingar/dagbok"}""")
        repeat(3) { ai.answer("""{"verdict":"series","reason":"x","recipe":$recipe,"examples":[]}""") }
        val log = h.captureLog {
            val out = run().view
            assertEquals("failed", out.state)
            assertFalse("SECRET-PROGRAM-WORDS" in (out.reason ?: ""), "the screen's reason: ${out.reason}")
            assertFalse("SECRET-PROGRAM-WORDS" in out.report!!.body, "the bug report")
            assertTrue("yt-dlp could not read it" in out.reason!!, out.reason)
        }
        assertTrue("SECRET-PROGRAM-WORDS" in ai.sent[2], "the model reads what the program said, to correct from it")
        assertTrue("program said: ERROR: Unsupported format SECRET-PROGRAM-WORDS" in log, log)
    }

    // ---- FR-17.6 ----

    private val cookie = "SENTINEL-cookie-Zk3Pq9xW7mTv"
    private val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJzZW50aW5lbCJ9.c2lnbmF0dXJl"
    private val mail = "sentinel.viewer@example.invalid"
    private val cookiesTxt = "# Netscape HTTP Cookie File\n.example.fo\tTRUE\t/\tTRUE\t1893456000\tsid\t$cookie\n"

    private class Box(val out: String) : Sandbox {
        override suspend fun shell(workspace: String, command: String, timeoutSec: Int) = ExecResult(0, out)
        override suspend fun writeFile(workspace: String, path: String, text: String): String? = null
        override suspend fun clean(workspace: String) {}
    }

    private val scriptRecipe = """{"list":{"kind":"script","item_selector":"","url":"","items_path":"","fields":{"title":"","link":"","published":"","description":"","id":"","season":"","episode":"","duration":"","image":""},"command":"python3 list.py"},"media":{"kind":"script","manifest":"","command":"python3 media.py"},"numbering":"source","date_pattern":{"on":"published","regex":"","months":[]},"pattern":[],"script":{"files":["list.py","media.py"],"install":[],"tools":["python3"]},"hosts":["varpid.example.fo","media.example.fo"],"audio_language":"fao","subtitle_language":""}"""

    @Test
    fun `the session's value an e-mail address and a token never reach a request to Anthropic or a log line`() {
        h.service.setSession(site, cookiesTxt)
        // A listing whose items carry the session's value, an address and a token in their titles, and no number: the proof's failure then names the title.
        h.tools.scriptHost = object : ScriptHost {
            override suspend fun list(workspace: String, script: ScriptSpec, command: String, pageUrl: String) = ScriptListing.Items((1..3).map { n ->
                ListedItem(title = "Part $n $cookie $mail $jwt", link = "https://varpid.example.fo/sendingar/royndin/$n", id = "R$n", order = n - 1)
            })
            override suspend fun media(workspace: String, script: ScriptSpec, command: String, item: ListedItem, dest: String): ScriptMedia = ScriptMedia.Failed("x")
        }
        ai.tool("shell", buildJsonObject { put("command", "cat out.txt") }.toString())
        ai.tool("write_file", buildJsonObject { put("path", "list.py"); put("text", "print(1)") }.toString())
        ai.tool("write_file", buildJsonObject { put("path", "media.py"); put("text", "print(2)") }.toString())
        ai.tool("prove", """{"recipe":$scriptRecipe}""")
        ai.answer("""{"verdict":"series","reason":"x","recipe":$scriptRecipe,"examples":[]}""")
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        val log = h.captureLog { runBlocking { investigator(Box("sid=$cookie\nuser $mail\nauth $jwt\n")).run("inv1", "https://varpid.example.fo/sendingar/royndin", 9000001, false, null) { } } }
        assertTrue(ai.sent.size >= 6, "the investigation ran to its end: ${ai.sent.size} requests")
        for ((i, request) in ai.sent.withIndex()) {
            assertFalse(cookie in request, "request $i holds the session's value")
            assertFalse(mail in request, "request $i holds an e-mail address")
            assertFalse(jwt in request, "request $i holds a token")
        }
        assertFalse(cookie in log || mail in log || jwt in log, "a log line holds one: $log")
        assertTrue("[session value removed]" in ai.resultOf(1), "the shell's output is scrubbed: ${ai.resultOf(1)}")
        assertTrue("[session value removed]" in ai.resultOf(4) || "[token removed]" in ai.resultOf(4), "so is the proof's report: ${ai.resultOf(4)}")
    }

    @Test
    fun `the model is told the session is set and where a script finds it and fetch and probe still send none`() {
        h.service.setSession(site, cookiesTxt)
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        run(Box(""))
        assertTrue("The session is SET" in ai.sent[0] && Sandbox.SESSION_PATH in ai.sent[0], "the opening message says so")
        assertTrue(Sandbox.SESSION_PATH in ai.sent[0] && "scrubbed of session values" in ai.sent[0], "and so does the system prompt")
        assertFalse(cookie in ai.sent[0])
        ai.sent.clear()
        h.site.cookiesSeen.clear()
        ai.tool("fetch", """{"url":"https://$site/sendingar/dagbok"}""")
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        run(Box(""))
        assertTrue(h.site.cookiesSeen.filter { Urls.host(it.first) == site && "robots" !in it.first }.all { it.second == null }, "the model's fetch carries no session")
        assertNotNull(h.site.cookiesSeen.firstOrNull())
    }
}
