package dev.jellystructure.autofetch

import dev.jellystructure.filefix.PosixFileFixShell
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
 * DEB-8875 (DEB-8850, FR-17.2, FR-17.4, Acceptance 28 *A script recipe end to end*) — the model writes a script for a site whose listing sits behind a token
 * API on another host, tries it with `prove`, answers with a script recipe, and the investigation reaches the review with it.
 */
class ScriptInvestigationTest {
    private class Box : Sandbox {
        val files = ArrayList<Triple<String, String, String>>()
        override suspend fun shell(workspace: String, command: String, timeoutSec: Int) = ExecResult(0, "ok\n")
        override suspend fun writeFile(workspace: String, path: String, text: String): String? { files += Triple(workspace, path, text); return null }
        override suspend fun clean(workspace: String) {}
    }

    private val h = Harness()
    private val ai = FakeAi()
    private val box = Box()
    private val proxy = SandboxProxy({ listOf("93.184.216.34") }, { _, deliver -> deliver(UpstreamHead(200, emptyList()), io.ktor.utils.io.ByteReadChannel("x".encodeToByteArray())) })

    @AfterTest
    fun tearDown() = h.close()

    private fun host(): ScriptHost = object : ScriptHost {
        override suspend fun list(workspace: String, script: ScriptSpec, command: String, pageUrl: String) = ScriptListing.Items((1..3).map { n ->
            ListedItem(title = "Royndin 2026 · $n. partur", link = "https://varpid.example.fo/sendingar/royndin/$n", id = "R$n", season = "2026", episode = "$n", published = "2026-0$n-10", order = n - 1)
        })
        override suspend fun media(workspace: String, script: ScriptSpec, command: String, item: ListedItem, dest: String): ScriptMedia {
            PosixFileFixShell.writeText(dest, "mkv"); return ScriptMedia.File(dest)
        }
    }

    private fun investigator(sandbox: Sandbox? = box) = Investigator(
        ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world),
        libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-12-18" },
        sandbox = sandbox, sandboxProxy = proxy,
    )

    private val recipe = """{"list":{"kind":"script","item_selector":"","url":"","items_path":"","fields":{"title":"","link":"","published":"","description":"","id":"","season":"","episode":"","duration":"","image":""},"command":"python3 list.py"},"media":{"kind":"script","manifest":"","command":"python3 media.py"},"numbering":"source","date_pattern":{"on":"published","regex":"","months":[]},"pattern":[],"script":{"files":["list.py","media.py"],"install":["pip install requests"],"tools":["python3","requests"]},"hosts":["varpid.example.fo","media.example.fo"],"audio_language":"fao","subtitle_language":""}"""
    private fun answer(r: String = recipe) = """{"verdict":"series","reason":"The listing sits behind a token API.","recipe":$r,"examples":[{"title":"Royndin 2026 · 1. partur","season":2026,"episode":1}]}"""

    private fun run() = runBlocking { investigator().run("inv1", "https://varpid.example.fo/sendingar/royndin", 9000001, false, null) {} }

    private fun write(path: String, text: String) = ai.tool("write_file", buildJsonObject { put("path", path); put("text", text) }.toString())

    @Test
    fun `the model writes the script and tries it with prove and the answer reaches the review as a script recipe`() {
        h.tools.scriptHost = host()
        h.world.tmdbEps = (1..3).map { TmdbEpisodeFact(2026, it, "Royndin 2026 · $it. partur", "2026-0$it-10") }
        write("list.py", "import json\nprint(json.dumps({}))\n"); write("media.py", "import sys\n")
        ai.tool("prove", """{"recipe":$recipe}"""); ai.answer(answer())
        val out = run()
        assertEquals("The recipe proves: 3 items, 3 numbered, the first one's media reads as 1800 s. Answer with it, and the engine proves it again.", ai.resultOf(3))
        assertEquals("review", out.view.state, out.view.reason)
        val held = assertNotNull(out.held)
        assertEquals("script", held.recipe.list.kind); assertEquals("script", held.recipe.media.kind)
        assertEquals(listOf("list.py", "media.py"), held.recipe.script!!.files.map { it.path })
        assertEquals("import sys\n", held.recipe.script!!.files[1].text, "the text is the server's own record of what was written")
        assertEquals(listOf("pip install requests"), held.recipe.script!!.install)
        assertEquals(3, out.view.review!!.found)
        assertEquals(listOf("inv-inv1", "inv-inv1"), box.files.map { it.first })
    }

    @Test
    fun `prove is offered with a sandbox and answers a refusal in the words an answer gets`() {
        h.tools.scriptHost = host()
        val bad = recipe.replace("\"command\":\"python3 list.py\"", "\"command\":\"\"")
        write("list.py", "x"); write("media.py", "y")
        ai.tool("prove", """{"recipe":$bad}"""); ai.tool("prove", """{"recipe":$recipe}"""); ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        run()
        val first = Json.parseToJsonElement(ai.sent[0]).jsonObject
        assertTrue("prove" in first["tools"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content })
        assertEquals("the script list part needs a command", ai.resultOf(3))
        assertTrue(ai.isError(3))
        assertTrue(ai.resultOf(4).startsWith("The recipe proves: 3 items"))
    }

    @Test
    fun `an answer that names a file never written is sent back and prove names it too`() {
        h.tools.scriptHost = host()
        write("list.py", "x")
        ai.tool("prove", """{"recipe":$recipe}"""); ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        run()
        assertEquals("script.files names 'media.py', which you never wrote with write_file in this investigation", ai.resultOf(2))
    }

    @Test
    fun `without a sandbox prove is not offered and a script answer is refused in the words of FR-17_4`() {
        h.tools.scriptHost = host()
        ai.tool("prove", """{"recipe":$recipe}"""); ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        runBlocking { investigator(sandbox = null).run("inv1", "https://varpid.example.fo/sendingar/royndin", 9000001, false, null) {} }
        assertEquals("There is no tool called 'prove'.", ai.resultOf(1))
        assertEquals(listOf("fetch", "probe", "tmdb_series"), Json.parseToJsonElement(ai.sent[0]).jsonObject["tools"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content })
    }
}
