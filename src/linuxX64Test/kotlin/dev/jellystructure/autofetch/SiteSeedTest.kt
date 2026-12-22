package dev.jellystructure.autofetch

import dev.jellystructure.filefix.PosixFileFixShell
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-9662 (DEB-8850, FR-17.15, Acceptance 28 *A seed first*) — a site with a reader the team wrote has it proved with the session before any model call; a seed that
 * proves reaches the review with no model call, one that fails goes to the model with the refusal, and the reader's own word that the site refused the session ends the
 * investigation as *Needs a sign-in*. A stand-in site and a stand-in reader: invented names only.
 */
class SiteSeedTest {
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
    private val site = "varpid.example.fo"
    private val page = "https://$site/sendingar/royndin"
    private val before = SiteSeeds.all

    private val seed = SiteSeed(
        site,
        SeedSpec(files = listOf("reader.py"), hosts = listOf("api.varpid.example.fo"), list = "python3 reader.py list {url}", media = "python3 reader.py media",
            numbering = "source", numberingPageOnly = "date", tools = listOf("python3")),
        mapOf("reader.py" to "print('the team wrote this')\n", "seed.json" to "{}"),
    )

    @BeforeTest
    fun install() { SiteSeeds.all = mapOf(site to seed) }

    @AfterTest
    fun tearDown() { SiteSeeds.all = before; h.close() }

    private fun listing(failure: ScriptListing.Failed? = null): ScriptHost = object : ScriptHost {
        var listed = 0
        override suspend fun list(workspace: String, script: ScriptSpec, command: String, pageUrl: String): ScriptListing {
            listed++
            failure?.let { return it }
            return ScriptListing.Items((1..3).map { n -> ListedItem(title = "Royndin 2026 · $n. partur", link = "https://$site/sendingar/royndin/$n", id = "R$n", season = "2026", episode = "$n", published = "2026-0$n-10", order = n - 1) })
        }
        override suspend fun media(workspace: String, script: ScriptSpec, command: String, item: ListedItem, dest: String): ScriptMedia {
            PosixFileFixShell.writeText(dest, "mkv"); return ScriptMedia.File(dest)
        }
    }

    private fun investigator(sandbox: Sandbox? = box) = Investigator(
        ai, h.lanes, h.tools, h.world, RecipeProof(h.tools, h.world),
        libraries = { listOf(LibraryChoice(h.lib, "TV")) }, existing = { h.engine.existingCodes(it) }, today = { "2026-12-21" },
        sandbox = sandbox, sandboxProxy = proxy,
    )

    private fun run(sandbox: Sandbox? = box) = runBlocking { investigator(sandbox).run("inv1", page, 9000001, false, null) {} }
    private fun opening() = Json.parseToJsonElement(ai.sent[0]).jsonObject["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content

    private fun tmdb() { h.world.tmdbEps = (1..3).map { TmdbEpisodeFact(2026, it, "Royndin 2026 · $it. partur", "2026-0$it-10") } }

    @Test
    fun `a seed that proves reaches the review with no model call and its files in the workspace`() {
        h.tools.scriptHost = listing(); tmdb()
        val out = run()
        assertEquals("review", out.view.state, out.view.reason)
        assertEquals(0, ai.sent.size, "no model call")
        assertEquals(0, out.view.turns)
        val held = assertNotNull(out.held)
        assertEquals("script", held.recipe.list.kind)
        assertEquals("python3 reader.py list '$page'", held.recipe.list.command, "the page's address, quoted")
        assertEquals("python3 reader.py media", held.recipe.media.command)
        assertEquals(listOf("reader.py"), held.recipe.script!!.files.map { it.path })
        assertTrue(seed.isOwn(held.recipe.script))
        assertEquals("source", held.recipe.numbering.kind)
        assertEquals(3, out.view.review!!.found)
        assertTrue(box.files.any { it.second == "reader.py" && it.third.startsWith("print('the team wrote") }, "in the workspace")
        assertEquals(0, out.view.requests, "its requests are the proof's own: not on n of 60")
    }

    @Test
    fun `a page-only fetcher takes the seed's date numbering`() {
        h.tools.scriptHost = listing()
        val mr = seed.recipe(page, true)
        assertEquals("date", mr.numbering)
        assertEquals("source", seed.recipe(page, false).numbering)
    }

    @Test
    fun `a seed that fails goes to the model with the refusal and its files and the model's first message says so`() {
        h.tools.scriptHost = listing(ScriptListing.Failed("The listing script exited with 5.", "the site answered something unexpected"))
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        val out = run()
        assertEquals(1, ai.sent.size)
        assertTrue("The team's reader for this site failed today:" in opening(), opening())
        assertTrue("The listing script exited with 5." in opening() && "the site answered something unexpected" in opening(), opening())
        assertTrue(box.files.any { it.second == "reader.py" }, "the seed is in the workspace before turn 1")
        assertFalse(out.view.state == "review")
    }

    @Test
    fun `a reader that says the session was refused ends as Needs a sign-in with no model call`() {
        h.service.setSession(site, "# Netscape HTTP Cookie File\n.example.fo\tTRUE\t/\tTRUE\t1893456000\tsid\tSENTINEL-sid\n")
        h.tools.scriptHost = object : ScriptHost {
            override suspend fun list(workspace: String, script: ScriptSpec, command: String, pageUrl: String) = ScriptListing.Items((1..3).map { n -> ListedItem(title = "Royndin 2026 · $n. partur", link = "https://$site/sendingar/royndin/$n", id = "R$n", season = "2026", episode = "$n", order = n - 1) })
            override suspend fun media(workspace: String, script: ScriptSpec, command: String, item: ListedItem, dest: String) = ScriptMedia.Failed("The media script exited with 3.", stderr = "SESSION_REFUSED login.dr.dk answered login_required: the stored session has run out")
        }
        tmdb()
        val out = run()
        assertEquals(0, ai.sent.size, "no model call")
        assertTrue(out.view.needsSignIn, out.view.reason)
        assertNull(out.held)
    }

    @Test
    fun `a site without a seed is unchanged`() {
        SiteSeeds.all = emptyMap()
        h.tools.scriptHost = listing()
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        run()
        assertEquals(1, ai.sent.size)
        assertFalse("The team's reader" in opening())
        assertTrue(box.files.none { it.second == "reader.py" })
    }

    @Test
    fun `without a sandbox the seed is never tried`() {
        h.tools.scriptHost = listing()
        ai.answer("""{"verdict":"not_a_series","reason":"x"}""")
        run(sandbox = null)
        assertEquals(1, ai.sent.size)
        assertFalse("The team's reader" in opening())
    }

    @Test
    fun `a recipe whose files differ from the seed's is the agent's mend of it`() {
        val mended = ScriptSpec(files = listOf(ScriptFile("reader.py", "print('mended')\n")))
        assertFalse(seed.isOwn(mended))
        assertTrue(seed.isOwn(ScriptSpec(files = listOf(ScriptFile("reader.py", "print('the team wrote this')\n")))))
        assertFalse(seed.isOwn(null))
    }

    @Test
    fun `the dr_dk reader this build carries is complete`() {
        val dr = assertNotNull(SiteSeedFiles.files["dr.dk"], "the generated table holds dr.dk")
        val real = assertNotNull(before["dr.dk"], "SiteSeeds carries dr.dk")
        assertTrue("drtv.py" in dr && "seed.json" in dr)
        val py = real.scripts.getValue("drtv.py")
        assertTrue("mandatoryLoginEnabled" in py && "/oidc/authorize" !in py, "it reads whether DRTV requires a sign-in and does not sign in (DEB-10145)")
        assertTrue("test_drtv.py" !in dr, "test files are not embedded")
        val mr = real.recipe("https://www.dr.dk/drtv/serie/x_1", false)
        assertEquals("python3 drtv.py list 'https://www.dr.dk/drtv/serie/x_1'", mr.list.command)
        assertTrue("login.dr.dk" !in mr.hosts && "production.dr-massive.com" in mr.hosts && "api.drtv-platform.dr.dk" in mr.hosts)
        assertTrue(mr.hosts.any { it.startsWith("drod22f.") }, "the manifest's CDN hosts are recorded")
        assertTrue(mr.hosts.all { Urls.publicName(it) })
    }
}
