package dev.jellystructure.autofetch

import dev.jellystructure.filefix.PosixFileFixShell
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * DEB-9474 (DEB-8850, FR-17.13, Acceptance 28 *The budget*) — a sandbox investigation has 60 reads for the model's own tools, a proof's script requests are the
 * engine's (at most 30 a proof), and a script that fails is a correction, even on the last turn.
 */
class SandboxBudgetTest {
    private class Box : Sandbox {
        override suspend fun shell(workspace: String, command: String, timeoutSec: Int) = ExecResult(0, "ok\n")
        override suspend fun writeFile(workspace: String, path: String, text: String): String? = null
        override suspend fun clean(workspace: String) {}
    }

    private val h = Harness()
    private val ai = FakeAi()
    private var upstream = 0
    private val proxy = SandboxProxy({ listOf("93.184.216.34") }, { _, deliver -> upstream++; deliver(UpstreamHead(200, emptyList()), ByteReadChannel("x".encodeToByteArray())) })

    @AfterTest
    fun tearDown() = h.close()

    /** A script host whose listing makes [perList] requests through the proxy, as the real script does, and fails with exit 1 on its first [failFirst] tries. */
    private inner class Script(var failFirst: Int = 0, var perList: Int = 0) : ScriptHost {
        var lists = 0
        val statuses = ArrayList<Int>()
        override suspend fun list(workspace: String, script: ScriptSpec, command: String, pageUrl: String): ScriptListing {
            lists++
            for (n in 1..perList) proxy.serve(ProxyRequest("GET", "https://varpid.example.fo/api/$lists/$n", emptyList(), null)) { status, _, _ -> statuses += status }
            if (lists <= failFirst) return ScriptListing.Failed("The listing script exited with 1.", "Traceback (most recent call last):\nKeyError: 'token'")
            return ScriptListing.Items((1..3).map { n ->
                ListedItem(title = "Royndin 2026 · $n. partur", link = "https://varpid.example.fo/sendingar/royndin/$n", id = "R$n", season = "2026", episode = "$n", published = "2026-0$n-10", order = n - 1)
            })
        }
        override suspend fun media(workspace: String, script: ScriptSpec, command: String, item: ListedItem, dest: String): ScriptMedia {
            PosixFileFixShell.writeText(dest, "mkv"); return ScriptMedia.File(dest)
        }
    }

    private fun investigator(sandbox: Sandbox? = Box()) = Investigator(
        ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world),
        libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-12-18" },
        sandbox = sandbox, sandboxProxy = proxy,
    )

    private val recipe = """{"list":{"kind":"script","item_selector":"","url":"","items_path":"","fields":{"title":"","link":"","published":"","description":"","id":"","season":"","episode":"","duration":"","image":""},"command":"python3 list.py"},"media":{"kind":"script","manifest":"","command":"python3 media.py"},"numbering":"source","date_pattern":{"on":"published","regex":"","months":[]},"pattern":[],"script":{"files":["list.py","media.py"],"install":[],"tools":["python3"]},"hosts":["varpid.example.fo","media.example.fo"],"audio_language":"fao","subtitle_language":""}"""
    private val answer = """{"verdict":"series","reason":"A token API.","recipe":$recipe,"examples":[{"title":"Royndin 2026 · 1. partur","season":2026,"episode":1}]}"""

    private fun run(sandbox: Sandbox? = Box()) = runBlocking { investigator(sandbox).run("inv1", "https://varpid.example.fo/sendingar/royndin", 9000001, false, null) {} }
    private fun write(path: String) = ai.tool("write_file", buildJsonObject { put("path", path); put("text", "x") }.toString())
    private fun writeBoth() { write("list.py"); write("media.py") }
    private fun tmdb() { h.world.tmdbEps = (1..3).map { TmdbEpisodeFact(2026, it, "Royndin 2026 · $it. partur", "2026-0$it-10") } }

    /** The last user message of the request at [i] when it is plain text: a correction. */
    private fun correction(i: Int): String = Json.parseToJsonElement(ai.sent[i]).jsonObject["messages"]!!.jsonArray.last().jsonObject["content"]!!.jsonPrimitive.content

    @Test
    fun `a script that fails its first two proofs and passes the third reaches the review and its proofs are not on the run line`() {
        val script = Script(failFirst = 2, perList = 25).also { h.tools.scriptHost = it }
        tmdb(); writeBoth()
        // 25 requests a try, three tries: 75 requests, more than the 60 the model has. None of them is the model's.
        ai.tool("fetch", """{"url":"https://varpid.example.fo/sendingar/dagbok"}""")
        ai.answer(answer); ai.answer(answer); ai.answer(answer)
        val out = run()
        assertEquals("review", out.view.state, out.view.reason)
        assertNotNull(out.held)
        assertEquals(3, script.lists)
        assertEquals(75, script.statuses.size)
        assertTrue(script.statuses.all { it == 200 }, "every request of a proof is served: ${script.statuses.filter { it != 200 }}")
        assertEquals(1, out.view.requests, "the run line counts the model's one fetch, not the proofs' 75")
        // The correction carries the exit and the stderr's tail, which the screen never does.
        assertTrue("The listing script exited with 1." in correction(4), correction(4))
        assertTrue("KeyError: 'token'" in correction(4), correction(4))
    }

    @Test
    fun `an answer on the last turn whose script exits 1 gets a correction turn`() {
        h.tools.scriptHost = Script(failFirst = 1)
        tmdb(); ai.maxTurns = 3
        writeBoth()   // turns 1 and 2
        ai.answer(answer)   // turn 3 of 3: the last
        ai.answer(answer)   // turn 4: the correction the engine keeps
        val out = run()
        assertEquals("review", out.view.state, out.view.reason)
        assertEquals(4, out.view.turns)
        assertTrue("The listing script exited with 1." in correction(3), correction(3))
    }

    @Test
    fun `a script that keeps failing ends on its reason once no correction is left`() {
        h.tools.scriptHost = Script(failFirst = 9)
        tmdb(); writeBoth()
        ai.answer(answer); ai.answer(answer); ai.answer(answer)
        val out = run()
        assertEquals("failed", out.view.state)
        assertTrue(out.view.reason.orEmpty().contains("The listing script exited with 1."), out.view.reason)
    }

    @Test
    fun `a proof that makes 31 requests is refused with the sentence and 30 are allowed`() {
        val script = Script(perList = 31).also { h.tools.scriptHost = it }
        tmdb(); writeBoth()
        ai.answer(answer)
        ai.answerFrom { script.perList = 30; answer }
        val out = run()
        assertEquals(30, script.statuses.take(31).count { it == 200 }, "the 31st is refused: ${script.statuses}")
        assertEquals(429, script.statuses[30])
        assertTrue("the script made more than 30 requests in one proof" in correction(3), correction(3))
        assertEquals("review", out.view.state, out.view.reason)
        assertEquals(31 + 30, script.statuses.size)
        assertTrue(script.statuses.drop(31).all { it == 200 })
    }

    @Test
    fun `prove answers a script that fails with its exit and stderr`() {
        val script = Script(failFirst = 1).also { h.tools.scriptHost = it }
        tmdb(); writeBoth()
        ai.tool("prove", """{"recipe":$recipe}"""); ai.tool("prove", """{"recipe":$recipe}""")
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        run()
        assertTrue(ai.resultOf(3).startsWith("The listing script exited with 1."), ai.resultOf(3))
        assertTrue("KeyError: 'token'" in ai.resultOf(3), ai.resultOf(3))
        assertTrue(ai.resultOf(4).startsWith("The recipe proves"), ai.resultOf(4))
    }

    @Test
    fun `the model has 60 reads with the sandbox and 20 without`() {
        h.tools.scriptHost = Script()
        ai.limit = 50_000_000L   // the worst case of sixty answers' tokens is dear; this test is about reads
        val fetch = """{"url":"https://varpid.example.fo/sendingar/dagbok"}"""
        ai.tools("fetch", List(61) { fetch }); ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        val withBox = run()
        assertEquals(2, ai.sent.size, "${withBox.view.state}: ${withBox.view.reason}")
        assertEquals(60, withBox.view.requests)
        assertTrue(ai.results(1).last().contains("(60 reads)"), ai.results(1).last())
        assertTrue(ai.results(1)[59].let { !it.contains("budget") }, "the 60th read is served")
        assertTrue("at most 60 per investigation" in ai.sent[0], "the model is told 60")

        val ai2 = FakeAi().also { it.limit = 50_000_000L }
        val plain = Investigator(ai2, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world), libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-12-18" })
        ai2.tools("fetch", List(21) { fetch }); ai2.answer("""{"verdict":"not_a_series","reason":"x"}""")
        val out = runBlocking { plain.run("inv2", "https://varpid.example.fo/sendingar/dagbok", 9000001, false, null) {} }
        assertEquals(2, ai2.sent.size, "${out.view.state}: ${out.view.reason}")
        assertEquals(Investigator.MAX_TOOL_REQUESTS, out.view.requests)
        assertTrue(ai2.results(1).last().contains("(20 reads)"), ai2.results(1).last())
        assertTrue("at most 20 per investigation" in ai2.sent[0], "the model is told 20")
    }

    @Test
    fun `the bug report's run line reads of 60 with the sandbox`() {
        h.tools.scriptHost = Script(failFirst = 9)
        tmdb(); writeBoth()
        ai.answer(answer); ai.answer(answer); ai.answer(answer)
        val out = run()
        assertTrue("site requests: 0 of 60" in out.view.report!!.body, out.view.report!!.body)
    }
}
