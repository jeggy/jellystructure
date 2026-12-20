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
import kotlin.test.assertTrue

/** DEB-8874 (DEB-8850, FR-17.1, FR-17.2) — `shell` and `write_file` in the investigation's tool set, against a fake sandbox. */
class SandboxToolsTest {
    private class FakeSandbox : Sandbox {
        val commands = ArrayList<Triple<String, String, Int>>()
        val files = ArrayList<Triple<String, String, String>>()
        val cleaned = ArrayList<String>()
        var result = ExecResult(0, "hello\n")
        var down = false
        override suspend fun shell(workspace: String, command: String, timeoutSec: Int): ExecResult {
            if (down) throw SandboxUnavailable("no socket")
            commands += Triple(workspace, command, timeoutSec); return result
        }
        override suspend fun writeFile(workspace: String, path: String, text: String): String? {
            if (down) throw SandboxUnavailable("no socket")
            files += Triple(workspace, path, text); return null
        }
        override suspend fun clean(workspace: String) { cleaned += workspace }
    }

    private val h = Harness()
    private val ai = FakeAi()
    private val box = FakeSandbox()
    private val proxy = SandboxProxy({ listOf("93.184.216.34") }, { _, deliver -> deliver(UpstreamHead(200, emptyList()), io.ktor.utils.io.ByteReadChannel("x".encodeToByteArray())) })

    @AfterTest
    fun tearDown() = h.close()

    private fun investigator(sandbox: Sandbox? = box) = Investigator(
        ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world),
        libraries = { emptyList() }, existing = { emptySet() }, today = { "2026-12-17" },
        sandbox = sandbox, sandboxProxy = proxy,
    )

    private fun run(sandbox: Sandbox? = box) = runBlocking { investigator(sandbox).run("inv1", h.dagbokUrl, null, true, null) {} }

    private val giveUp = """{"verdict":"not_a_series","reason":"x"}"""

    @Test
    fun `with a sandbox the model is offered shell and write_file and told about it`() {
        ai.answer(giveUp); run()
        val first = Json.parseToJsonElement(ai.sent[0]).jsonObject
        assertEquals(listOf("fetch", "probe", "shell", "write_file", "try_script", "prove"), first["tools"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content })
        val shell = first["tools"]!!.jsonArray.first { it.jsonObject["name"]!!.jsonPrimitive.content == "shell" }.jsonObject["input_schema"]!!.jsonObject
        assertEquals(listOf("command"), shell["required"]!!.jsonArray.map { it.jsonPrimitive.content }, "the timeout is optional")
        assertTrue(first["system"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content.contains("SANDBOX"))
    }

    @Test
    fun `without a sandbox the tools are not offered and a call to one is refused`() {
        ai.tool("shell", """{"command":"id"}"""); ai.answer(giveUp)
        run(sandbox = null)
        val first = Json.parseToJsonElement(ai.sent[0]).jsonObject
        assertEquals(listOf("fetch", "probe"), first["tools"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content })
        assertFalse(first["system"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content.contains("SANDBOX"))
        assertEquals("There is no tool called 'shell'.", ai.resultOf(1))
        assertTrue(ai.isError(1))
    }

    @Test
    fun `shell answers the exit code and the last 30 kB in a workspace named by the investigation`() {
        // DEB-8875: the prompt now describes script recipes and the worst-case cost of 14 more turns on a 30 kB answer passes $5; the limit is raised so this test stays about shell.
        ai.limit = 20_000_000L
        box.result = ExecResult(3, "x".repeat(40_000) + "TAIL")
        ai.tool("shell", """{"command":"python3 a.py","timeout":9999}"""); ai.tool("shell", """{"command":"ls"}"""); ai.answer(giveUp)
        run()
        assertEquals(listOf(Triple("inv-inv1", "python3 a.py", Sandbox.MAX_TIMEOUT_SEC), Triple("inv-inv1", "ls", Sandbox.DEFAULT_TIMEOUT_SEC)), box.commands)
        val text = ai.resultOf(1)
        assertTrue(text.startsWith("exit code: 3\n"), text.take(40))
        assertTrue(text.endsWith("TAIL"))
        assertEquals("exit code: 3\n".length + Sandbox.OUTPUT_BYTES, text.length)
    }

    @Test
    fun `a command that hit its limit says so`() {
        box.result = ExecResult(null, "partial", timedOut = true)
        ai.tool("shell", """{"command":"sleep 999","timeout":10}"""); ai.answer(giveUp)
        run()
        assertTrue(ai.resultOf(1).startsWith("stopped: the command ran for 10 seconds, its limit\n"), ai.resultOf(1))
    }

    @Test
    fun `write_file writes inside the workspace and refuses a path that leaves it`() {
        ai.tool("write_file", """{"path":"script.py","text":"print(1)"}""")
        for (bad in listOf("/etc/passwd", "../x", "a/../../x", "~/x", "a//b", "")) ai.tool("write_file", """{"path":"$bad","text":"x"}""")
        ai.tool("write_file", """{"path":"big.txt","text":"${"y".repeat(200_001)}"}"""); ai.answer(giveUp)
        run()
        assertEquals(listOf(Triple("inv-inv1", "script.py", "print(1)")), box.files)
        assertEquals("Wrote script.py (8 bytes).", ai.resultOf(1))
        for (i in 2..7) assertTrue(ai.isError(i), "path $i")
        assertEquals("A file is at most 200 kB.", ai.resultOf(8))
    }

    @Test
    fun `a sandbox that cannot be reached is a tool error not a failed investigation`() {
        box.down = true
        ai.tool("shell", """{"command":"id"}"""); ai.answer(giveUp)
        val out = run()
        assertTrue(ai.resultOf(1).startsWith("The sandbox is not available"), ai.resultOf(1))
        assertTrue(ai.isError(1))
        assertEquals("not_a_series".let { out.view.state == "failed" }, true)
    }

    @Test
    fun `the workspace is cleared when the investigation ends and the proxy is closed to everyone`() {
        ai.answer(giveUp); run()
        assertEquals(listOf("inv-inv1"), box.cleaned)
        var status = 0
        runBlocking { proxy.serve(ProxyRequest("GET", "https://www.varpid.example.fo/a", emptyList(), null)) { s, _, _ -> status = s } }
        assertEquals(403, status)
    }

    @Test
    fun `an investigation that runs past 45 minutes ends as out of steps with that reason`() {
        ai.tool("shell", """{"command":"id"}""", before = { h.clock.ms += (Sandbox.INVESTIGATION_LIMIT_SEC + 1) * 1000 }); ai.answer(giveUp)
        val out = run()
        assertEquals("failed", out.view.state)
        assertTrue(out.view.outOfSteps)
        assertEquals("Auto-fetch stopped after 45 minutes, its time limit.", out.view.reason)
    }

    @Test
    fun `what the sandbox printed reaches the model without a token or an e-mail address`() {
        val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dBjftJeZ4CVPmB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        box.result = ExecResult(0, "token=$jwt\nmail: someone.name+tag@mail.example.org\nhost: api-gateway.production.internal-edge.example.dk\n")
        ai.tool("shell", """{"command":"cat out"}"""); ai.answer(giveUp)
        run()
        val text = ai.resultOf(1)
        assertEquals("exit code: 0\ntoken=[token removed]\nmail: [e-mail removed]\nhost: api-gateway.production.internal-edge.example.dk\n", text)
    }

    @Test
    fun `the paths and names the model cannot choose`() {
        assertEquals("inv-abc-1_2", SandboxPaths.workspace("abc/../-1_2"))
        assertEquals("a/b.py" to null, SandboxPaths.relative("./a/b.py"))
        assertEquals(30 * 60, Sandbox.timeout(100_000)); assertEquals(1, Sandbox.timeout(0)); assertEquals(300, Sandbox.timeout(null))
        assertSandbox()
    }

    private fun assertSandbox() = assertEquals(null, SandboxPaths.relative("a\\b").first)
}
