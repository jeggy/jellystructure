package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinEpisodeItem
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * R346 (FR-R346-7, DEB-6831) — the 2-minute loop fills in the Jellyfin id of an episode on disk by the scan's own rules, changes
 * nothing else, asks nothing while every episode is matched, and says its two things once.
 */
class EpisodeIdMatcherTest {
    private var now = 10_000L
    private val stored = mutableMapOf<String, MediaItem>()
    private var requests = 0
    private var jellyfin: List<JellyfinEpisodeItem> = emptyList()
    private val notified = mutableListOf<String>()
    private var tellOk = true
    private val said = mutableListOf<String>()
    private val warnings = mutableListOf<String>()
    private val onDisk = mutableSetOf<String>()
    private val saves = mutableListOf<MediaItem>()

    private fun matcher() = EpisodeIdMatcher(
        series = { stored.values.toList() },
        reread = { stored[it] },
        jellyfinEpisodes = { requests++; jellyfin },
        jellyfinView = { it.replaceFirst("/mnt/series/", "/media/series/") },
        onDisk = { it in onDisk },
        save = { saves += it; stored[it.id] = it },
        tellJellyfin = { p -> if (tellOk) notified += p; tellOk },
        history = { said.toList() },
        record = { _, t -> said += t },
        warn = { _, t -> warnings += t },
        nowSec = { now },
    )

    private fun ep(season: Int?, n: Int?, path: String, id: String? = null, createdAt: Long? = null, part: Int = 0, parts: Int = 1) = Episode(
        filename = path.substringAfterLast('/'), path = path, seasonNumber = season, episodeNumber = n, tracks = emptyList(), issueCount = 0,
        jellyfinId = id, title = "T$n", overview = "kept", runtime = 21, createdAt = createdAt, partIndex = part, partCount = parts,
    ).also { onDisk += path }

    private fun jf(id: String, season: Int?, n: Int?, path: String?) =
        JellyfinEpisodeItem(id = id, name = "x", indexNumber = n, parentIndexNumber = season, path = path)

    private fun put(vararg eps: Episode) {
        stored["s"] = MediaItem(
            id = "s", title = "Show", year = 2000, kind = MediaKind.TV_SHOW, path = "/mnt/series/Show", tmdbId = null,
            originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
            scannedAt = 0L, episodes = eps.toList(), jellyfinId = "series-jf",
        )
    }

    @Test
    fun `an id is filled in by season and episode`() = runBlocking {
        put(ep(1, 1, "/mnt/series/Show/a.mkv", "jf-1"), ep(1, 2, "/mnt/series/Show/b.mkv"))
        jellyfin = listOf(jf("jf-1", 1, 1, "/media/series/Show/a.mkv"), jf("jf-2", 1, 2, "/media/series/Show/other-name.mkv"))
        assertEquals(1, matcher().tick())
        assertEquals(listOf("jf-1", "jf-2"), stored["s"]!!.episodes.map { it.jellyfinId })
    }

    @Test
    fun `an id is filled in by path when Jellyfin never numbered the file`() = runBlocking {
        put(ep(1, 2, "/mnt/series/Show/b.mkv"))
        jellyfin = listOf(jf("jf-2", null, null, "/media/series/Show/b.mkv"))
        assertEquals(1, matcher().tick())
        assertEquals("jf-2", stored["s"]!!.episodes.single().jellyfinId)
    }

    @Test
    fun `a multi-episode file takes the file's item for every part`() = runBlocking {
        val f = "/mnt/series/Show/ab.mkv"
        put(ep(1, 1, f, part = 0, parts = 2), ep(1, 2, f, part = 1, parts = 2))
        jellyfin = listOf(jf("jf-ab", 1, 1, "/media/series/Show/ab.mkv"))
        assertEquals(2, matcher().tick())
        assertEquals(listOf("jf-ab", "jf-ab"), stored["s"]!!.episodes.map { it.jellyfinId })
    }

    @Test
    fun `nothing but the id changes`() = runBlocking {
        put(ep(1, 2, "/mnt/series/Show/b.mkv"))
        val before = stored["s"]!!
        jellyfin = listOf(jf("jf-2", 1, 2, "/media/series/Show/b.mkv"))
        matcher().tick()
        assertEquals(before.copy(episodes = before.episodes.map { it.copy(jellyfinId = "jf-2") }), stored["s"])
    }

    @Test
    fun `no request while every episode is matched`() = runBlocking {
        put(ep(1, 1, "/mnt/series/Show/a.mkv", "jf-1"))
        assertEquals(0, matcher().tick())
        assertEquals(0, requests)
        assertEquals(0, saves.size)
    }

    @Test
    fun `a file Jellyfin does not list yet is asked about again and written nowhere`() = runBlocking {
        put(ep(1, 2, "/mnt/series/Show/b.mkv"))
        assertEquals(0, matcher().tick())
        assertEquals(1, requests)
        assertEquals(0, saves.size)
        assertEquals(null, stored["s"]!!.episodes.single().jellyfinId)
    }

    @Test
    fun `a file not on disk and one with no numbering are not asked about`() = runBlocking {
        put(ep(1, 2, "/mnt/series/Show/gone.mkv"), ep(null, null, "/mnt/series/Show/Extras/x.mkv"))
        onDisk -= "/mnt/series/Show/gone.mkv"
        matcher().tick()
        assertEquals(0, requests)
    }

    @Test
    fun `the redundant copy of a duplicate never takes the primary's id`() = runBlocking {
        put(ep(1, 2, "/mnt/series/Show/a/b.mkv", "jf-2"), ep(1, 2, "/mnt/series/Show/z/b.mkv"))
        assertEquals(0, matcher().tick())
        assertEquals(0, requests)
        assertEquals(listOf("jf-2", null), stored["s"]!!.episodes.map { it.jellyfinId })
    }

    @Test
    fun `Jellyfin is told again once at 15 minutes and not before`() = runBlocking {
        put(ep(1, 2, "/mnt/series/Show/b.mkv", createdAt = now - 14 * 60))
        val m = matcher()
        m.tick()
        assertEquals(emptyList(), notified)
        now += 2 * 60
        m.tick(); m.tick()
        assertEquals(listOf("/media/series/Show/b.mkv"), notified)
        assertEquals(emptyList(), warnings)
    }

    @Test
    fun `a notice Jellyfin refused is tried again on the next tick`() = runBlocking {
        put(ep(1, 2, "/mnt/series/Show/b.mkv", createdAt = now - 20 * 60))
        tellOk = false
        val m = matcher()
        m.tick()
        assertEquals(emptyList(), said)
        tellOk = true
        m.tick(); m.tick()
        assertEquals(1, notified.size)
    }

    @Test
    fun `one warning at an hour and once per file`() = runBlocking {
        put(ep(1, 2, "/mnt/series/Show/b.mkv", createdAt = now - 61 * 60))
        val m = matcher()
        m.tick(); m.tick(); m.tick()
        assertEquals(1, warnings.size)
        assertTrue("b.mkv" in warnings.single() && "Show" in warnings.single(), warnings.single())
        assertEquals(1, notified.size)
    }

    @Test
    fun `a matched file is neither told nor warned about`() = runBlocking {
        put(ep(1, 2, "/mnt/series/Show/b.mkv", createdAt = now - 3 * 3600))
        jellyfin = listOf(jf("jf-2", 1, 2, "/media/series/Show/b.mkv"))
        matcher().tick()
        assertEquals(emptyList(), notified)
        assertEquals(emptyList(), warnings)
    }
}
