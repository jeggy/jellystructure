package dev.jellystructure.media

import dev.jellystructure.model.MediaExtra
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11529 (a-title-shows-its-extras FR-13, acceptance 9) — Apply and Undo against fakes for Jellyfin, the viewers' watch data and the
 * disk: every move is a rename, sidecars and trickplay included, nothing is copied or overwritten; watch data reaches the extra's new
 * id; a failure stops the title and leaves it whole; the record lists every path; Undo puts them back.
 */
class ExtrasApplyTest {
    private val dir = "/lib/films/Disc Film (2020)"

    /** A disk of paths (files and folders) and the three outside services the mover talks to. */
    private class Fake(initial: Collection<String>) : ExtrasPorts {
        val entries = LinkedHashSet<String>(initial)
        val calls = ArrayList<String>()
        var playing = false
        var failRenameOf: String? = null
        /** Old Jellyfin ids by path; what a viewer had watched on them. */
        val oldIds = HashMap<String, String>()
        val data = HashMap<String, ViewerData>()           // key "user|id"
        val written = ArrayList<String>()
        /** What the title's read lists once Jellyfin has been told: `path → (kind, name)` of every file it picks up. */
        var jellyfinPicksUp: Map<String, Pair<String, String>> = emptyMap()
        var told = false
        var titleItemPath: String? = null

        fun children(d: String) = entries.filter { it.startsWith("$d/") && !it.removePrefix("$d/").contains('/') }.map { it.substringAfterLast('/') }

        override suspend fun isPlaying(jellyfinId: String) = playing
        override suspend fun isLocked(path: String) = false
        override fun exists(path: String) = path in entries
        override fun listNames(dir: String) = children(dir)
        override fun mkdir(path: String) = entries.add(path).also { calls += "mkdir:${path.substringAfterLast('/')}" }
        override fun rmdir(path: String) = (children(path).isEmpty() && entries.remove(path)).also { calls += "rmdir:${path.substringAfterLast('/')}" }
        override fun rename(from: String, to: String): Boolean {
            if (failRenameOf != null && from.endsWith("/$failRenameOf")) return false
            if (from !in entries || to in entries) return false
            val moved = entries.filter { it == from || it.startsWith("$from/") }
            entries.removeAll(moved.toSet())
            entries.addAll(moved.map { to + it.removePrefix(from) })
            calls += "rename:${from.substringAfterLast('/')}"
            return true
        }
        override suspend fun itemIdAt(path: String) = oldIds[path]
        override suspend fun readUserData(jellyfinId: String): Map<String, ViewerData> =
            data.filterKeys { it.endsWith("|$jellyfinId") }.mapKeys { it.key.substringBefore('|') }
        override suspend fun readUserDataFor(userId: String, jellyfinId: String) = data["$userId|$jellyfinId"]
        override suspend fun writeUserData(userId: String, jellyfinId: String, data: ViewerData): Boolean {
            this.data["$userId|$jellyfinId"] = data; written += "$userId|$jellyfinId"; return true
        }
        override suspend fun jellyfinNotify(created: List<String>, deleted: List<String>) { told = true; calls += "notify:${created.size}/${deleted.size}" }
        override suspend fun readExtras(titleJellyfinId: String): List<MediaExtra>? {
            calls += "readExtras"
            if (!told) return emptyList()
            return jellyfinPicksUp.filterKeys { it in entries }.map { (path, kn) -> MediaExtra("new-${kn.second}", kn.second, kn.first, path = path) }
        }
        override suspend fun itemPath(jellyfinId: String) = titleItemPath
        override suspend fun pause(ms: Long) { calls += "pause" }
    }

    private val ripFiles = listOf(
        "$dir/title_t00.mkv", "$dir/title_t01.mkv", "$dir/title_t01.eng.srt", "$dir/title_t01.nfo", "$dir/title_t01-thumb.jpg",
        "$dir/title_t01.trickplay", "$dir/title_t01.trickplay/320 - 10x10.jpg", "$dir/title_t02.mkv",
    )

    private fun fake() = Fake(listOf("/lib", "/lib/films", dir) + ripFiles).also { it.titleItemPath = "$dir/title_t00.mkv" }

    private val moves = listOf(
        ExtraMove("$dir/title_t01.mkv", "$dir/extras/Making of.mkv", "extra", "Making of"),
        ExtraMove("$dir/title_t02.mkv", "$dir/behind the scenes/Outtakes.mkv", "behind_the_scenes", "Outtakes"),
    )
    private val title get() = ExtrasTitle("Disc Film", "$dir/title_t00.mkv", "title-id", moves)

    private fun Fake.jellyfinKnowsBoth() {
        jellyfinPicksUp = mapOf("$dir/extras/Making of.mkv" to ("extra" to "Making of"), "$dir/behind the scenes/Outtakes.mkv" to ("behind_the_scenes" to "Outtakes"))
    }

    private fun mover(f: Fake) = ExtrasMover(f, attempts = 3, settleMs = 1)

    @Test fun `every move is a rename and the sidecars and the trickplay folder go with the file under its new name`() = runBlocking {
        val f = fake().also { it.jellyfinKnowsBoth() }
        val out = mover(f).move(title)
        assertEquals("moved", out.state, out.error)
        assertTrue("$dir/extras/Making of.mkv" in f.entries)
        assertTrue("$dir/extras/Making of.eng.srt" in f.entries && "$dir/extras/Making of.nfo" in f.entries && "$dir/extras/Making of-thumb.jpg" in f.entries)
        assertTrue("$dir/extras/Making of.trickplay" in f.entries && "$dir/extras/Making of.trickplay/320 - 10x10.jpg" in f.entries, "the folder and what is in it")
        assertTrue("$dir/behind the scenes/Outtakes.mkv" in f.entries)
        assertTrue(f.entries.none { it.contains("title_t01") || it.contains("title_t02") }, "nothing was left behind or copied")
        assertTrue(f.calls.all { it.startsWith("rename:") || it.startsWith("mkdir:") || it.startsWith("notify:") || it == "readExtras" }, f.calls.toString())
        assertEquals(6, out.files.size, "the record lists every rename: two videos and four sidecars")
        assertTrue(out.files.contains(MovedFile("$dir/title_t01.trickplay", "$dir/extras/Making of.trickplay")))
    }

    @Test fun `an existing file is never overwritten and nothing is changed`() = runBlocking {
        val f = fake().also { it.entries += "$dir/extras"; it.entries += "$dir/extras/Making of.mkv" }
        val before = f.entries.toSet()
        val out = mover(f).move(title)
        assertEquals("failed", out.state)
        assertTrue(out.error!!.contains("already exists"), out.error)
        assertEquals(before, f.entries.toSet())
        assertTrue(f.calls.none { it.startsWith("rename:") })
    }

    @Test fun `someone playing a file stops the title before a single rename`() = runBlocking {
        val f = fake().also { it.playing = true; it.oldIds["$dir/title_t01.mkv"] = "old-1" }
        val before = f.entries.toSet()
        val out = mover(f).move(title)
        assertEquals("failed", out.state)
        assertTrue(out.error!!.contains("playing"), out.error)
        assertEquals(before, f.entries.toSet())
        assertTrue(f.calls.none { it.startsWith("rename:") || it.startsWith("notify:") })
    }

    @Test fun `a failure stops the title and puts back everything it had done`() = runBlocking {
        val f = fake().also { it.failRenameOf = "title_t02.mkv" }
        val before = f.entries.toSet()
        val out = mover(f).move(title)
        assertEquals("failed", out.state)
        assertEquals(before, f.entries.toSet(), "the first file is back, and the folders made for it are gone")
        assertTrue(f.calls.none { it.startsWith("notify:") }, "Jellyfin is told nothing about a move that did not happen")
        assertTrue(out.steps.last().detail.contains("put back"), out.steps.toString())
    }

    @Test fun `watch data reaches the extra's new id when Jellyfin has none there`() = runBlocking {
        val f = fake().also { it.jellyfinKnowsBoth() }
        f.oldIds["$dir/title_t01.mkv"] = "old-1"
        f.data["u1|old-1"] = ViewerData(played = true, positionTicks = 0, isFavorite = false, playCount = 2, lastPlayedDate = "2026-01-01")
        f.data["u2|old-1"] = ViewerData(false, 0, false, 0, null)
        val out = mover(f).move(title)
        assertEquals("moved", out.state, out.error)
        assertEquals(listOf("u1|new-Making of"), f.written, "the viewer with data gets it back, the one without nothing")
    }

    @Test fun `a file Jellyfin has not picked up yet leaves the title partial and never guessed`() = runBlocking {
        val f = fake()   // Jellyfin lists nothing
        val out = mover(f).move(title)
        assertEquals("partial", out.state)
        assertTrue(out.error!!.contains("hasn't found it in its new place yet"), out.error)
        assertTrue(f.entries.contains("$dir/extras/Making of.mkv"), "the files are in place")
        assertTrue(f.calls.count { it == "readExtras" } >= 3 && f.calls.contains("pause"), "it waited, then said so")
    }

    @Test fun `a kind or a name Jellyfin lists differently is reported as it is`() = runBlocking {
        val f = fake().also {
            it.jellyfinPicksUp = mapOf("$dir/extras/Making of.mkv" to ("featurette" to "Making of"), "$dir/behind the scenes/Outtakes.mkv" to ("behind_the_scenes" to "Outtakes"))
        }
        val out = mover(f).move(title)
        assertEquals("partial", out.state)
        assertTrue(out.error!!.contains("listed as featurette, not extra"), out.error)
    }

    @Test fun `check again reads once and moves nothing and tells Jellyfin nothing`() = runBlocking {
        val f = fake().also { it.jellyfinKnowsBoth(); it.told = true }
        f.entries.clear(); f.entries.addAll(listOf("$dir/title_t00.mkv", "$dir/extras/Making of.mkv", "$dir/behind the scenes/Outtakes.mkv"))
        val out = mover(f).check(title)
        assertEquals("moved", out.state, out.error)
        assertEquals(listOf("readExtras"), f.calls)
        assertTrue(out.files.isEmpty())
    }

    @Test fun `undo puts every path back and the watch data with it`() = runBlocking {
        val f = fake().also { it.jellyfinKnowsBoth() }
        val original = f.entries.toSet()
        f.oldIds["$dir/title_t01.mkv"] = "old-1"
        f.data["u1|old-1"] = ViewerData(true, 0, false, 1, null)
        val applied = mover(f).move(title)
        assertEquals("moved", applied.state, applied.error)
        f.calls.clear(); f.written.clear()
        f.oldIds["$dir/title_t01.mkv"] = "again-1"   // the item Jellyfin has for the file once it is back
        val out = mover(f).undo(applied.files, title, "title-id")
        assertEquals("moved", out.state, out.error)
        assertEquals(original, f.entries.toSet(), "every file and folder is where it was, and the folders made for the extras are gone")
        assertTrue(f.calls.any { it.startsWith("notify:") })
        assertTrue("u1|again-1" in f.written, "the viewer's data followed the file back: ${f.written}")
    }

    @Test fun `undo is refused with nothing changed when a new path moved or an old one is taken`() = runBlocking {
        val f = fake().also { it.jellyfinKnowsBoth() }
        val applied = mover(f).move(title)
        f.entries.remove("$dir/extras/Making of.mkv")            // someone moved it on
        val after = f.entries.toSet()
        assertEquals("failed", mover(f).undo(applied.files, title, "title-id").state)
        f.entries.add("$dir/extras/Making of.mkv"); f.entries.add("$dir/title_t02.mkv")   // …and now an old place is taken
        val after2 = f.entries.toSet()
        assertEquals("failed", mover(f).undo(applied.files, title, "title-id").state)
        assertTrue(after.size < after2.size && f.entries.toSet() == after2, "neither refusal renamed anything")
    }

    @Test fun `the sidecar plan keeps another video's files out of it`() {
        val entries = listOf("A.mkv", "A.eng.srt", "A.trickplay", "A-poster.jpg", "A.B.mkv", "A.B.eng.srt", "Other.mkv")
        val plan = planExtraFiles("A.mkv", "New Name.mkv", entries).toMap()
        assertEquals(setOf("A.mkv", "A.eng.srt", "A.trickplay", "A-poster.jpg"), plan.keys)
        assertEquals("New Name.eng.srt", plan["A.eng.srt"])
        assertEquals("New Name-poster.jpg", plan["A-poster.jpg"])
        assertEquals("New Name.trickplay", plan["A.trickplay"])
    }

    @Test fun `a main title's own-folder move is the phase-316 plan with no other title's video in it`() {
        val plan = planOwnFolderMove("Concert A.mkv", listOf("Concert A.mkv", "Concert A.nfo", "Concert A-poster.jpg", "Concert B.mkv", "Concert B.nfo", "Concert A - Soundcheck.mkv"))
        val byName = plan.associateBy { it.name }
        assertEquals(setOf("Concert A.mkv", "Concert A.nfo", "Concert A-poster.jpg"), byName.keys)
        assertEquals("poster.jpg", byName.getValue("Concert A-poster.jpg").target, "alone in its folder the film takes the folder names (FR-316-4 step 2)")
    }
}
