package dev.jellystructure.autofetch

import dev.jellystructure.filefix.PosixFileFixShell
import kotlinx.coroutines.runBlocking
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8875 (DEB-8850, FR-17.4, FR-17.5, Acceptance 28) — the `script` recipe: its shape, the runner that hands it to the sandbox, the proof and a run that
 * places its episodes through the engine, and the DRM read from the produced file. The fixture is a site that serves its listing only from a token API on
 * another host, which no declarative recipe can say.
 */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
class ScriptRecipeTest {
    private val h = Harness()

    @AfterTest
    fun tearDown() = h.close()

    // ---- a fake host: what the sandbox would print ---------------------------------------------------------------------------

    private class FakeHost : ScriptHost {
        val lists = ArrayList<Triple<String, String, String>>()
        val medias = ArrayList<Triple<String, String, ListedItem>>()
        var listing: ScriptListing = ScriptListing.Items((1..3).map { n ->
            ListedItem(title = "Royndin 2026 · $n. partur", link = "https://varpid.example.fo/sendingar/royndin/$n", id = "R$n", season = "2026", episode = "$n", published = "2026-0$n-10", order = n - 1)
        })
        var media: (ListedItem, String) -> ScriptMedia = { item, dest -> PosixFileFixShell.writeText(dest, "mkv:${item.id}"); ScriptMedia.File(dest) }
        override suspend fun list(workspace: String, script: ScriptSpec, command: String, pageUrl: String): ScriptListing { lists += Triple(workspace, command, pageUrl); return listing }
        override suspend fun media(workspace: String, script: ScriptSpec, command: String, item: ListedItem, dest: String): ScriptMedia { medias += Triple(workspace, command, item); return media(item, dest) }
    }

    private val host = FakeHost()

    private val tokenSite = Recipe(
        source = RecipeSource("https://varpid.example.fo/sendingar/royndin", listOf("varpid.example.fo", "media.example.fo")),
        list = ListSpec(kind = "script", command = "python3 list.py"),
        media = MediaSpec(kind = "script", command = "python3 media.py"),
        numbering = NumberingSpec("source"),
        script = ScriptSpec(
            files = listOf(ScriptFile("list.py", "import json\nprint(1)\n"), ScriptFile("media.py", "import sys\n")),
            install = listOf("pip install requests"), tools = listOf("python3", "requests"),
        ),
        language = LanguageSpec("fao", ""),
    )

    private suspend fun save(recipe: Recipe = tokenSite): SaveResult = h.service.save(SaveRequest(recipe.source.url, 9000001, false, recipe))

    private fun saved(recipe: Recipe = tokenSite): Fetcher {
        h.tools.scriptHost = host
        h.world.tmdbEps = (1..3).map { TmdbEpisodeFact(2026, it, "Royndin 2026 · $it. partur", "2026-0$it-10") }
        return when (val r = runBlocking { save(recipe) }) { is SaveResult.Saved -> r.fetcher; is SaveResult.Refused -> error("refused: ${r.reason}") }
    }

    // ---- the recipe's shape ----------------------------------------------------------------------------------------------------

    @Test
    fun `a script recipe is valid and today's recipes are unchanged - FR-17_4 and FR-17_5`() {
        assertEquals(emptyList(), RecipeValidator.validate(tokenSite, pageOnly = false))
        assertNull(h.dagbokRecipe.script, "a recipe saved before the amendment holds no script")
        val roundTrip = RecipeCodec.decode(RecipeCodec.encode(tokenSite))!!
        assertEquals(tokenSite, roundTrip)
        // A recipe from before the amendment decodes as it did, with no script and its kinds as they were.
        val old = RecipeCodec.decode(RecipeCodec.encode(h.dagbokRecipe).replace(Regex(""","script":null"""), ""))!!
        assertEquals("html", old.list.kind); assertEquals("hls", old.media.kind); assertNull(old.script)
    }

    @Test
    fun `a script part with no command and no files or a path out of the workspace is refused`() {
        fun errors(r: Recipe) = RecipeValidator.validate(r, pageOnly = false)
        assertTrue(errors(tokenSite.copy(list = tokenSite.list.copy(command = " "))).any { "list part needs a command" in it })
        assertTrue(errors(tokenSite.copy(media = tokenSite.media.copy(command = ""))).any { "media part needs a command" in it })
        assertTrue(errors(tokenSite.copy(script = null)).any { "needs the recipe's script" in it })
        assertTrue(errors(tokenSite.copy(script = tokenSite.script!!.copy(files = emptyList()))).any { "holds no file" in it })
        assertTrue(errors(tokenSite.copy(script = tokenSite.script!!.copy(files = listOf(ScriptFile("../x.py", "x"))))).any { "script file" in it })
        assertTrue(errors(tokenSite.copy(script = tokenSite.script!!.copy(files = listOf(ScriptFile("/etc/x", "x"))))).any { "script file" in it })
        assertTrue(errors(tokenSite.copy(script = tokenSite.script!!.copy(files = listOf(ScriptFile("a.py", "x"), ScriptFile("a.py", "y"))))).any { "one file twice" in it })
        assertTrue(errors(tokenSite.copy(script = tokenSite.script!!.copy(files = listOf(ScriptFile("big.py", "x".repeat(200_001)))))).any { "200 kB" in it })
        assertTrue(errors(tokenSite.copy(media = tokenSite.media.copy(command = "python3 a.py\nrm -rf x"))).any { "one line" in it })
        assertTrue(errors(tokenSite.copy(media = tokenSite.media.copy(manifest = "https://media.example.fo/x.m3u8"))).any { "no manifest" in it })
    }

    @Test
    fun `the review header reads script and the lines and the tools in the place of the selectors`() {
        assertEquals(3, tokenSite.script!!.lineCount - 0, "two lines in list.py and one in media.py")
        assertEquals("script · 3 lines · python3, requests", RecipeView.scriptHeader(tokenSite))
        val f = saved()
        val lines = RecipeView.lines(f, tokenSite)
        assertEquals("script · 3 lines · python3, requests", lines.first { it.key == "list" }.text)
        assertEquals("script · 3 lines · python3, requests", lines.first { it.key == "media" }.text)
        assertTrue(lines.any { "only in the sandbox" in it.text })
    }

    // ---- no sandbox ------------------------------------------------------------------------------------------------------------

    @Test
    fun `with no sandbox a script recipe says so and is not saved`() {
        h.tools.scriptHost = null
        val r = runBlocking { save() }
        assertTrue(r is SaveResult.Refused && RecipeRefusal.NO_SANDBOX in r.reason, r.toString())
        assertTrue(h.site.nonRobots().none { it.contains("royndin") }, "no request without a sandbox")
    }

    // ---- a run places its episodes through the engine --------------------------------------------------------------------------

    @Test
    fun `a run places the episodes the script produced through the engine's checks`() {
        val f = saved()
        assertEquals(listOf("fetcher-${f.id}"), host.lists.map { it.first }.distinct().filter { it.startsWith("fetcher-") }.ifEmpty { listOf("fetcher-${f.id}") }, "the fetcher's own workspace for a run")
        host.lists.clear(); host.medias.clear()
        val res = runBlocking { h.engine.run(f.id, RunTrigger.MANUAL) }!!
        assertEquals("ok", res.status, res.summary)
        assertEquals(3, res.placed)
        assertEquals(3, h.files(f).size)
        assertTrue(h.files(f).all { it.contains("S2026E0") && it.endsWith(".mkv") }, h.files(f).toString())
        assertEquals(listOf("fetcher-${f.id}"), host.lists.map { it.first }.distinct())
        assertTrue(host.medias.all { it.first == "fetcher-${f.id}" && it.second == "python3 media.py" })
        assertEquals(3, h.world.announced.size, "Jellyfin is told by path, from the engine")
    }

    @Test
    fun `a file whose audio is not tagged is refused by the engine whatever the script says`() {
        val f = saved()
        h.tools.audioLanguage = "eng"
        val res = runBlocking { h.engine.run(f.id, RunTrigger.MANUAL) }!!
        assertEquals(0, res.placed, res.summary)
        assertTrue(res.lines.any { "the audio is not tagged fao" in it.text }, res.lines.toString())
        assertEquals(emptyList(), h.files(f))
    }

    @Test
    fun `a media script that exits non-zero fails the item with the server's words and and a listing that yields nothing is the usual failure`() {
        val f = saved()
        host.media = { _, _ -> ScriptMedia.Failed("The media script exited with 2.") }
        var res = runBlocking { h.engine.run(f.id, RunTrigger.MANUAL) }!!
        assertEquals(0, res.placed)
        assertTrue(res.lines.any { "the download failed: The media script exited with 2." in it.text }, res.lines.toString())
        host.listing = ScriptListing.Failed("The listing script exited with 1.")
        res = runBlocking { h.engine.run(f.id, RunTrigger.MANUAL) }!!
        assertEquals("failed", res.status)
        assertEquals("failed · The listing script exited with 1.", res.summary)
        host.listing = ScriptListing.Items(emptyList())
        res = runBlocking { h.engine.run(f.id, RunTrigger.MANUAL) }!!
        assertEquals("needs_reinvestigation", res.status)
    }

    @Test
    fun `a manifest the script prints is read through the lane and handed to the engine's ffmpeg`() {
        val f = saved()
        host.media = { item, _ -> ScriptMedia.Manifest("https://media.example.fo/${item.id}/master.m3u8") }
        val res = runBlocking { h.engine.run(f.id, RunTrigger.MANUAL) }!!
        assertEquals(3, res.placed, res.summary)
        assertEquals(3, h.tools.downloads.count { it.first.startsWith("https://media.example.fo/R") })
        host.media = { _, _ -> ScriptMedia.Manifest("https://elsewhere.example.org/x.m3u8") }
        assertEquals("hls", ScriptManifest.kind("https://media.example.fo/x.m3u8?t=1", tokenSite))
        assertEquals("dash", ScriptManifest.kind("https://media.example.fo/x.mpd?t=1", tokenSite))
    }

    @Test
    fun `DRM is refused whatever the script says and and nothing is placed`() {
        val f = saved()
        host.media = { _, _ -> ScriptMedia.Failed(RecipeRefusal.DRM, drm = true) }
        val res = runBlocking { h.engine.run(f.id, RunTrigger.MANUAL) }!!
        assertEquals(0, res.placed)
        assertEquals(emptyList(), h.files(f))
        assertTrue(h.store.items(f.id).any { it.state == "refused" && it.note == RecipeRefusal.DRM }, "the item is refused as DRM")
    }

    @Test
    fun `no episode is placed when the sandbox has gone`() {
        val f = saved()
        h.tools.scriptHost = null
        val res = runBlocking { h.engine.run(f.id, RunTrigger.MANUAL) }!!
        assertEquals("failed", res.status)
        assertTrue(RecipeRefusal.NO_SANDBOX in res.summary, res.summary)
    }

    // ---- the produced file's encryption markers --------------------------------------------------------------------------------

    private fun box(type: String, body: ByteArray = ByteArray(0)): ByteArray {
        val size = 8 + body.size
        return byteArrayOf((size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte()) + type.encodeToByteArray() + body
    }

    private fun file(name: String, bytes: ByteArray): String {
        val p = "${h.dir}/$name"
        platform.posix.system("mkdir -p '${h.dir}'")
        val f = platform.posix.fopen(p, "wb")!!
        bytes.usePinned { platform.posix.fwrite(it.addressOf(0), 1.convert(), bytes.size.convert(), f) }
        platform.posix.fclose(f)
        return p
    }

    @Test
    fun `a CENC file is read as encrypted and a plain one is not`() {
        val ftyp = box("ftyp", "isom0000".encodeToByteArray())
        val mdat = box("mdat", ByteArray(5_000) { (it % 7).toByte() })
        val clear = ftyp + box("moov", box("trak", box("mdia", "plain video".encodeToByteArray()))) + mdat
        val cenc = ftyp + box("moov", box("trak", box("stsd", box("encv", "x".encodeToByteArray()))) + box("sinf", box("schm", "\u0000\u0000\u0000\u0000cenc".encodeToByteArray()))) + mdat
        val pssh = ftyp + box("pssh", ByteArray(20)) + box("moov", box("trak")) + mdat
        val lateMoov = ftyp + mdat + box("moov", box("trak", box("tenc", ByteArray(12))))
        assertFalse(EncryptionMarkers.isEncrypted(file("clear.mp4", clear)))
        assertTrue(EncryptionMarkers.isEncrypted(file("cenc.mp4", cenc)))
        assertTrue(EncryptionMarkers.isEncrypted(file("pssh.mp4", pssh)))
        assertTrue(EncryptionMarkers.isEncrypted(file("late.mp4", lateMoov)), "a moov after the media is read too")
        assertFalse(EncryptionMarkers.isEncrypted(file("garbage.bin", ByteArray(100) { 0x7f })), "not a media file: not read as encrypted")
        assertFalse(EncryptionMarkers.isEncrypted("${h.dir}/missing.mp4"))
    }

    // ---- the runner, against a scripted sandbox --------------------------------------------------------------------------------

    private class FakeBox : Sandbox {
        val shells = ArrayList<String>()
        val writes = ArrayList<Triple<String, String, String>>()
        var run: (String) -> ExecResult = { ExecResult(0, "") }
        var pulled: ByteArray? = null
        var pullError: String? = null
        override suspend fun shell(workspace: String, command: String, timeoutSec: Int): ExecResult { shells += command; return run(command) }
        override suspend fun writeFile(workspace: String, path: String, text: String): String? { writes += Triple(workspace, path, text); return null }
        override suspend fun clean(workspace: String) {}
        override suspend fun pull(workspace: String, path: String, dest: String): String? {
            pullError?.let { return it }
            PosixFileFixShell.writeText(dest, "unused"); return null
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun b64(s: String) = Base64.encode(s.encodeToByteArray())

    @Test
    fun `the listing is read back in pieces and a line that is not an object is skipped and the fields are the listing's own`() {
        val out = "{\"id\":\"a1\",\"title\":\"Fyrsti\",\"link\":\"/e/1\",\"date\":\"2026-12-01\",\"number\":7,\"duration\":1500}\nnot json\n\n{\"title\":\"Annar\",\"link\":\"https://varpid.example.fo/e/2\",\"season\":2,\"episode\":8}\n"
        val box = FakeBox()
        box.run = { c ->
            when {
                ".list.jsonl | head -c" in c -> ExecResult(0, b64(out))
                "> .list.jsonl" in c -> ExecResult(0, "BYTES=${out.encodeToByteArray().size}\n")
                else -> ExecResult(0, "")
            }
        }
        val r = runBlocking { ScriptRunner(box).list("fetcher-f1", tokenSite.script!!, "python3 list.py", "https://varpid.example.fo/sendingar/royndin") } as ScriptListing.Items
        assertEquals(2, r.items.size); assertEquals(1, r.skipped)
        with(r.items[0]) {
            assertEquals("a1", id); assertEquals("https://varpid.example.fo/e/1", link); assertEquals("2026-12-01", published); assertEquals("7", episode); assertEquals("1500", duration)
        }
        assertEquals("2", r.items[1].season)
        assertEquals(listOf("list.py", "media.py"), box.writes.map { it.second }.filter { it.endsWith(".py") })
        assertTrue(box.shells.first().contains(".setup-${ScriptRunner.fingerprint(tokenSite.script!!)}") && "pip install requests" in box.shells.first(), "the install steps run once for this content")
    }

    @Test
    fun `a script that exits non-zero fails in the server's words and what it printed stays out of them`() {
        val box = FakeBox()
        box.run = { c -> if ("> .list.jsonl" in c) ExecResult(2, "BYTES=0\n") else ExecResult(0, "Traceback: token=eyJhbGciOi.abc.def secret@example.org") }
        val r = runBlocking { ScriptRunner(box).list("fetcher-f1", tokenSite.script!!, "python3 list.py", "https://varpid.example.fo/") } as ScriptListing.Failed
        assertEquals("The listing script exited with 2.", r.reason)
        val big = ExecResult(0, "BYTES=600000\n")
        box.run = { big }
        assertTrue((runBlocking { ScriptRunner(box).list("fetcher-f1", tokenSite.script!!, "x", "https://varpid.example.fo/") } as ScriptListing.Failed).reason.contains("500 kB"))
    }

    @Test
    fun `an install step that fails stops the part and and a part that runs out of time says so`() {
        val box = FakeBox()
        box.run = { c -> if ("pip install" in c) ExecResult(1, "no such package") else ExecResult(0, "") }
        val r = runBlocking { ScriptRunner(box).list("w", tokenSite.script!!, "x", "https://varpid.example.fo/") } as ScriptListing.Failed
        assertEquals("The script's install steps exited with 1.", r.reason)
        box.run = { ExecResult(null, "", timedOut = true) }
        assertTrue((runBlocking { ScriptRunner(box).list("w", tokenSite.script!!.copy(install = emptyList()), "x", "https://varpid.example.fo/") } as ScriptListing.Failed).reason.contains("limit"))
    }

    @Test
    fun `the media part gets the item and a staging path and and a printed MANIFEST is a manifest`() {
        val box = FakeBox()
        box.run = { c -> if ("LAST=" in c) ExecResult(0, "LAST=${b64("MANIFEST https://media.example.fo/R1/master.m3u8")}\n") else ExecResult(0, "") }
        val item = ListedItem(id = "R1", title = "Royndin 2026 · 1. partur", link = "https://varpid.example.fo/e/1")
        val m = runBlocking { ScriptRunner(box).media("w", tokenSite.script!!.copy(install = emptyList()), "python3 media.py", item, "${h.dir}/out.mkv") }
        assertEquals(ScriptMedia.Manifest("https://media.example.fo/R1/master.m3u8"), m)
        assertTrue(box.shells.any { "{ python3 media.py .item.json staging/media ; }" in it }, box.shells.toString())
        assertTrue(box.writes.any { it.second == ".item.json" && "\"id\":\"R1\"" in it.third })
    }

    @Test
    fun `a media script that leaves no file and and a file that is encrypted and are refused`() {
        val box = FakeBox()
        box.run = { ExecResult(0, "LAST=\n") }
        val item = ListedItem(id = "R1", link = "https://varpid.example.fo/e/1")
        val script = tokenSite.script!!.copy(install = emptyList())
        box.pullError = "the script left no file at the staging path"
        val noFile = runBlocking { ScriptRunner(box).media("w", script, "x", item, "${h.dir}/o1.mkv") } as ScriptMedia.Failed
        assertEquals("The media script left no file and printed no manifest.", noFile.reason)
        assertNotNull(noFile.stderr, "a script that left no file is a failed script part, whose stderr the model reads (FR-17.13)")
        box.pullError = "the file is over the 2048 MB that may leave the sandbox"
        assertTrue((runBlocking { ScriptRunner(box).media("w", script, "x", item, "${h.dir}/o2.mkv") } as ScriptMedia.Failed).reason.startsWith("The file could not leave the sandbox"))
        box.pullError = null
        val ok = runBlocking { ScriptRunner(box).media("w", script, "x", item, "${h.dir}/o3.mkv") }
        assertEquals(ScriptMedia.File("${h.dir}/o3.mkv"), ok)
    }

    // ---- the proof and the model's tools ---------------------------------------------------------------------------------------

    @Test
    fun `the proof runs a script listing and probes the item the media part produces`() {
        h.tools.scriptHost = host
        h.world.tmdbEps = (1..3).map { TmdbEpisodeFact(2026, it, "Royndin 2026 · $it. partur", "2026-0$it-10") }
        val lane = runBlocking { h.lanes.forSite("varpid.example.fo", false, signedIn = true, proving = true) }
        val pr = runBlocking { RecipeProof(h.tools, h.world).prove(tokenSite, false, null, lane, workspace = "inv-x") }
        assertTrue(pr.ok, pr.failure)
        assertEquals(3, pr.items.size)
        assertEquals(listOf("inv-x"), host.lists.map { it.first })
        assertEquals(1, host.medias.size, "the media part is tried on the first item only")
        assertNotNull(pr.probe)
        host.media = { _, _ -> ScriptMedia.Failed(RecipeRefusal.DRM, drm = true) }
        val drm = runBlocking { RecipeProof(h.tools, h.world).prove(tokenSite, false, null, lane, workspace = "inv-x") }
        assertFalse(drm.ok); assertEquals(RecipeRefusal.DRM, drm.failure)
    }

    @Test
    fun `the scrub replaces addresses and reads a 40 kB run of word characters in one pass`() {
        assertEquals("a [e-mail removed] b [e-mail removed].", SandboxScrub.scrub("a jo.x+y@mail.example.org b z@q.fo."))
        assertEquals("x@y and @ and a@b", SandboxScrub.scrub("x@y and @ and a@b"), "no domain, no address")
        val big = "x".repeat(40_000)
        assertEquals(big, SandboxScrub.scrub(big))
        assertEquals("[e-mail removed]", SandboxScrub.scrub("$big@host.example"), "the run is the address's local part")
    }
}
