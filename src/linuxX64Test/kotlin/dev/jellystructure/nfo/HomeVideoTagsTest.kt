package dev.jellystructure.nfo

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.media.preserveJsTags
import dev.jellystructure.media.visibleTo
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.TagScope
import dev.jellystructure.model.isFilmOnTheWire
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-9243 (FR-6) — a home video's tags are the owner's: *Save to Jellyfin* rewrites only the `<tag>` lines of the video's own NFO and keeps
 * every other byte, and nothing in the product adds a tag by itself. Stand-in names only (the repository is public).
 */
class HomeVideoTagsTest {
    private val dir = Path(SystemTemporaryDirectory, "home-video-tags-${kotlin.random.Random.nextLong().toString(16)}")

    init { SystemFileSystem.createDirectories(dir) }

    @AfterTest
    fun cleanUp() {
        runCatching { SystemFileSystem.list(dir).forEach { SystemFileSystem.delete(it) }; SystemFileSystem.delete(dir) }
    }

    private fun put(name: String, content: String = "") {
        SystemFileSystem.sink(Path(dir, name)).buffered().use { it.writeString(content) }
    }

    private fun read(name: String): String? =
        Path(dir, name).takeIf { SystemFileSystem.exists(it) }?.let { p -> SystemFileSystem.source(p).buffered().use { it.readString() } }

    private fun video(name: String = "video-v1.mkv", tags: List<String> = emptyList(), library: String? = "lib-hv") = MediaItem(
        id = "video-v1", title = "Video V1", year = null, kind = MediaKind.HOME_VIDEO, path = "$dir/$name", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0,
        tags = tags, libraryId = library,
    )

    private val official = """<?xml version="1.0" encoding="utf-8" standalone="yes"?>
<movie>
  <!-- the owner's own file; <tag>in a comment</tag> is not a tag -->
  <title>Official V1</title>
  <plot />
  <customthing a="1">kept</customthing>
  <tag>a</tag>
  <year>2020</year>
</movie>
"""

    @Test
    fun `saving replaces only the tag lines and keeps every other byte`() = runBlocking<Unit> {
        put("video-v1.nfo", official)
        NfoWriter.writeTracked(video(tags = listOf("a", "b"))).getOrThrow()
        assertEquals(official.replace("  <tag>a</tag>\n", "  <tag>a</tag>\n  <tag>b</tag>\n"), read("video-v1.nfo"))
    }

    @Test
    fun `saving no tags removes the tag lines and changes nothing else`() = runBlocking<Unit> {
        put("video-v1.nfo", official)
        NfoWriter.writeTracked(video(tags = emptyList())).getOrThrow()
        assertEquals(official.replace("  <tag>a</tag>\n", ""), read("video-v1.nfo"))
    }

    @Test
    fun `with no tag in the file the new tags go before the root closes and nothing else moves`() {
        val xml = "<movie>\n  <title>T</title>\n</movie>\n"
        assertEquals("<movie>\n  <title>T</title>\n  <tag>a</tag>\n</movie>\n", HomeVideoNfo.withTags(xml, listOf("a")))
        assertEquals(xml, HomeVideoNfo.withTags(xml, emptyList()))
    }

    @Test
    fun `a tag is escaped and a nested tag element is not the root's`() {
        val xml = "<movie>\n  <actor><tag>x</tag></actor>\n</movie>\n"
        assertEquals(listOf("a&b"), HomeVideoNfo.tagsOf(HomeVideoNfo.withTags(xml, listOf("a&b"))!!))
        assertTrue(HomeVideoNfo.withTags(xml, listOf("a&b"))!!.contains("<actor><tag>x</tag></actor>"))
    }

    @Test
    fun `a file with no root element to edit is left as it is`() = runBlocking<Unit> {
        put("video-v1.nfo", "<movie/>")
        assertTrue(NfoWriter.writeTracked(video(tags = listOf("a"))).isFailure)
        assertEquals("<movie/>", read("video-v1.nfo"))
    }

    @Test
    fun `with no NFO a new one holds only the root and the tags`() = runBlocking<Unit> {
        val result = NfoWriter.writeTracked(video(tags = listOf("a"))).getOrThrow()
        assertEquals("$dir/video-v1.nfo", result.path)
        assertEquals("""<?xml version="1.0" encoding="utf-8" standalone="yes"?>
<movie>
  <tag>a</tag>
</movie>
""", read("video-v1.nfo"))
    }

    @Test
    fun `a movie nfo that holds the only video is the one written`() = runBlocking<Unit> {
        put("movie.nfo", "<movie>\n  <title>Official</title>\n</movie>\n")
        NfoWriter.writeTracked(video(tags = listOf("a"))).getOrThrow()
        assertEquals("<movie>\n  <title>Official</title>\n  <tag>a</tag>\n</movie>\n", read("movie.nfo"))
        assertNull(read("video-v1.nfo"))
    }

    @Test
    fun `a movie nfo shared by two videos is never written`() = runBlocking<Unit> {
        val shared = "<movie>\n  <title>Official</title>\n</movie>\n"
        put("movie.nfo", shared); put("video-v1.mkv"); put("video-v2.mkv")
        NfoWriter.writeTracked(video(tags = listOf("a"))).getOrThrow()
        assertEquals(shared, read("movie.nfo"))
        assertNotNull(read("video-v1.nfo"))
    }

    @Test
    fun `the write names no title or overview or provider id or artwork or lock`() = runBlocking<Unit> {
        NfoWriter.writeTracked(video(tags = listOf("a", "b"))).getOrThrow()
        val xml = read("video-v1.nfo")!!
        for (word in listOf("title", "plot", "tmdbid", "uniqueid", "thumb", "lockdata", "year")) assertFalse(xml.contains("<$word"), word)
        assertTrue(NfoWriter.buildXml(video()).isEmpty())   // the film writer never describes a home video
    }

    @Test
    fun `a full scan keeps a jellystructure tag Jellyfin no longer reports and drops any other`() {
        val held = video(tags = listOf("a", "jf-only"))
        val scanned = video(tags = emptyList())
        assertEquals(listOf("a"), preserveJsTags(scanned, held, setOf("a")).tags)
        assertEquals(emptyList(), preserveJsTags(scanned, held, emptySet()).tags)
    }

    @Test
    fun `nothing adds a tag on a scan result`() {
        assertEquals(emptyList(), video(tags = emptyList()).tags)
        assertEquals("MOVIE", TagScope.groupOf(MediaKind.HOME_VIDEO))   // the films' scope group; TagScope.KEYS gains nothing
        assertFalse("HOME_VIDEO" in TagScope.KEYS)
    }

    private fun device(allowed: Set<String> = emptySet(), blocked: Set<String> = emptySet()) =
        DeviceData("d", "tok", "u1", "viewer", "", isAdmin = false, allowedLibraries = null, allowedTags = allowed, blockedTags = blocked, kind = "phone")

    @Test
    fun `access follows the item's tags and library grant`() {
        assertFalse(video(tags = emptyList()).visibleTo(device(allowed = setOf("a"))))   // untagged: only a viewer with no allow-list
        assertTrue(video(tags = emptyList()).visibleTo(device()))
        assertTrue(video(tags = listOf("a")).visibleTo(device(allowed = setOf("a"))))
        assertFalse(video(tags = listOf("c")).visibleTo(device(blocked = setOf("c"))))
        assertFalse(video(library = null).visibleTo(DeviceData("d", "tok", "u1", "viewer", "", isAdmin = false, allowedLibraries = setOf("lib-hv"), kind = "phone")))
    }

    @Test
    fun `a home video is a film on the wire`() {
        assertTrue(MediaKind.HOME_VIDEO.isFilmOnTheWire())
        assertFalse(MediaKind.MUSIC_VIDEO.isFilmOnTheWire())
    }
}
