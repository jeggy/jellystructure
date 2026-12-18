package dev.jellystructure.autofetch

import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8876 (DEB-8850, FR-17.6) — the session is placed in the sandbox for a script's own command and for nothing else, and the proxy is borrowed for a run
 * that no investigation holds. A recording sandbox stands in for the container; stand-in values only.
 */
@OptIn(ExperimentalEncodingApi::class)
class SessionInScriptTest {
    private val h = Harness()

    @AfterTest
    fun tearDown() = h.close()

    private class RecordingBox : Sandbox {
        /** Every command, and the session it carried (null = none). */
        val ran = ArrayList<Pair<String, String?>>()
        var duringRun: () -> Unit = {}
        var output: (String) -> ExecResult = { ExecResult(0, "") }
        override suspend fun shell(workspace: String, command: String, timeoutSec: Int): ExecResult { ran += command to null; return output(command) }
        override suspend fun shellWithSession(workspace: String, command: String, timeoutSec: Int, cookiesTxt: String): ExecResult { ran += command to cookiesTxt; duringRun(); return output(command) }
        override suspend fun writeFile(workspace: String, path: String, text: String): String? = null
        override suspend fun clean(workspace: String) {}
    }

    private val cookie = "SENTINEL-cookie-Zk3Pq9xW7mTv"
    private val cookiesTxt = "# Netscape HTTP Cookie File\n.example.fo\tTRUE\t/\tTRUE\t1893456000\tsid\t$cookie\n"
    private val script = ScriptSpec(files = listOf(ScriptFile("list.py", "x")), install = listOf("pip install requests"), tools = listOf("python3"))
    private val listing = "{\"title\":\"Fyrsti\",\"link\":\"https://varpid.example.fo/e/1\"}\n"

    private fun listingBox(): RecordingBox = RecordingBox().also { box ->
        box.output = { c ->
            when {
                ".list.jsonl | head -c" in c -> ExecResult(0, Base64.encode(listing.encodeToByteArray()))
                "> .list.jsonl" in c -> ExecResult(0, "BYTES=${listing.encodeToByteArray().size}\n")
                else -> ExecResult(0, "")
            }
        }
    }

    private fun lane() = runBlocking { h.lanes.forSite("varpid.example.fo", signedIn = true, proving = true) }

    @Test
    fun `the session is with the part's own command and with no other command`() {
        h.service.setSession("varpid.example.fo", cookiesTxt)
        val box = listingBox()
        val ctx = runBlocking { ScriptRunContext.of(lane(), setOf("varpid.example.fo")) }
        assertTrue(ctx.cookiesTxt!!.contains(cookie))
        val r = runBlocking { withContext(ctx) { ScriptRunner(box).list("fetcher-f1", script, "python3 list.py", "https://varpid.example.fo/") } } as ScriptListing.Items
        assertEquals(1, r.items.size)
        val withSession = box.ran.filter { it.second != null }
        assertEquals(1, withSession.size, "one command carried the session: ${box.ran.map { it.first.take(40) to (it.second != null) }}")
        assertTrue("python3 list.py" in withSession[0].first)
        assertEquals(ctx.cookiesTxt, withSession[0].second)
        assertTrue(box.ran.filter { "pip install" in it.first || "head -c" in it.first }.all { it.second == null }, "the install steps and the read-back never carry it")
    }

    @Test
    fun `a run with no session and a view that is not signed in carry none`() {
        h.service.setSession("varpid.example.fo", cookiesTxt)
        val box = listingBox()
        val anonymous = runBlocking { h.lanes.forSite("varpid.example.fo", signedIn = false, proving = true) }
        val ctx = runBlocking { ScriptRunContext.of(anonymous, setOf("varpid.example.fo")) }
        assertNull(ctx.cookiesTxt, "the model's view never sends the session")
        runBlocking { withContext(ctx) { ScriptRunner(box).list("w", script, "python3 list.py", "https://varpid.example.fo/") } }
        assertTrue(box.ran.all { it.second == null })
        val none = listingBox()
        runBlocking { ScriptRunner(none).list("w", script, "python3 list.py", "https://varpid.example.fo/") }
        assertTrue(none.ran.all { it.second == null }, "outside any context nothing is placed")
    }

    @Test
    fun `a script that prints the session has it scrubbed from the log`() {
        h.service.setSession("varpid.example.fo", cookiesTxt)
        val box = RecordingBox()
        box.output = { c -> if ("tail -c 1500" in c) ExecResult(0, "Traceback: sid=$cookie mail=sentinel.viewer@example.invalid") else ExecResult(3, "") }
        val ctx = runBlocking { ScriptRunContext.of(lane(), setOf("varpid.example.fo")) }
        val log = h.captureLog { runBlocking { withContext(ctx) { ScriptRunner(box).list("w", script.copy(install = emptyList()), "python3 list.py", "https://varpid.example.fo/") } } }
        assertTrue("exited 3" in log, log)
        assertFalse(cookie in log); assertFalse("sentinel.viewer@example.invalid" in log)
        assertTrue("[session value removed]" in log && "[e-mail removed]" in log, log)
    }

    @Test
    fun `a run that no investigation holds the proxy for borrows it with the session's header values read`() {
        h.service.setSession("varpid.example.fo", cookiesTxt)
        val seen = ArrayList<String>()
        val proxy = SandboxProxy({ listOf("93.184.216.34") }, { _, deliver -> deliver(UpstreamHead(200, emptyList()), ByteReadChannel("ok".encodeToByteArray())) })
        val box = listingBox()
        val ctx = runBlocking { ScriptRunContext.of(lane(), setOf("varpid.example.fo")) }
        box.duringRun = {
            // The script's own request, while its command runs: the proxy is open for it, and reads the header it made from the session.
            runBlocking { proxy.serve(ProxyRequest("GET", "https://api.example.fo/t", listOf("Authorization" to "Bearer abcdefghijklmnopqrstuvwxyz0123"), null)) { s, _, b -> seen += "status $s"; b?.cancel(null) } }
        }
        runBlocking { withContext(ctx) { ScriptRunner(box, proxy, h.lanes).list("fetcher-f1", script, "python3 list.py", "https://varpid.example.fo/") } }
        assertEquals(listOf("status 200"), seen, "the proxy was open for the run")
        assertTrue("abcdefghijklmnopqrstuvwxyz0123" in ctx.secrets.all(), "the header value the session produced joined the scrub")
        val after = runBlocking { var s = 0; proxy.serve(ProxyRequest("GET", "https://api.example.fo/t", emptyList(), null)) { st, _, b -> s = st; b?.cancel(null) }; s }
        assertEquals(403, after, "and it is closed again once the run ends")
    }

    @Test
    fun `an investigation that holds the proxy keeps it`() {
        val proxy = SandboxProxy({ listOf("93.184.216.34") }, { _, deliver -> deliver(UpstreamHead(200, emptyList()), ByteReadChannel("ok".encodeToByteArray())) })
        var charged = 0
        proxy.open(SandboxAccess(h.lanes, false, { charged++; true }, {}))
        val box = listingBox()
        box.duringRun = { }
        val ctx = runBlocking { ScriptRunContext.of(lane(), setOf("varpid.example.fo")) }
        runBlocking { withContext(ctx) { ScriptRunner(box, proxy, h.lanes).list("w", script, "python3 list.py", "https://varpid.example.fo/") } }
        runBlocking { proxy.serve(ProxyRequest("GET", "https://api.example.fo/t", emptyList(), null)) { _, _, b -> b?.cancel(null) } }
        assertEquals(1, charged, "the investigation's own access is still the open one")
    }
}
