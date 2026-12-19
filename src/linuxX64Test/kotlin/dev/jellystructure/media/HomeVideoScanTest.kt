package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinItem
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.model.MediaKind
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * DEB-9243 (FR-1, FR-4) — a Jellyfin `Video` in a home-videos or mixed library is indexed as a home video, with what Jellyfin has and no
 * TMDB id; a `Video` anywhere else is skipped. Stand-in names only (the repository is public).
 */
class HomeVideoScanTest {
    private val dir = Path(SystemTemporaryDirectory, "home-video-scan-${kotlin.random.Random.nextLong().toString(16)}")
    init { SystemFileSystem.createDirectories(dir) }

    @AfterTest
    fun cleanUp() { runCatching { SystemFileSystem.list(dir).forEach { SystemFileSystem.delete(it) }; SystemFileSystem.delete(dir) } }

    private fun scanner(collectionType: String): Scanner = runBlocking {
        val configStore = ConfigStore("$dir/config.toml")
        configStore.update(AppConfig(libraries = listOf(LibraryMapping("lib-hv", "Library H", collectionType, "$dir", "$dir"))))
        Scanner(configStore, TmdbClient(configStore), JellyfinClient(), JsTagStore("$dir/tags.json"))
    }

    private fun file(name: String): String {
        val p = "$dir/$name"
        SystemFileSystem.sink(Path(p)).buffered().use { it.writeString("not a real video") }
        return p
    }

    private fun jf(type: String, path: String, overview: String? = null, tags: List<String> = emptyList()) =
        JellyfinItem(id = "id-v1", name = "Video V1", year = 2020, path = path, type = type, tags = tags, overview = overview, genres = listOf("G1"))

    @Test
    fun `a Video in a home videos library is indexed as a home video with what Jellyfin has`() = runBlocking<Unit> {
        val item = assertNotNull(scanner("homevideos").scanItem(jf("Video", file("v1.mkv"), overview = "Official words", tags = listOf("a"))))
        assertEquals(MediaKind.HOME_VIDEO, item.kind)
        assertEquals("lib-hv", item.libraryId)
        assertEquals("id-v1", item.jellyfinId)
        assertNull(item.tmdbId)
        assertNull(item.posterPath)
        assertEquals("Official words", item.overview)
        assertEquals(listOf("G1"), item.genres)
        assertEquals(listOf("a"), item.tags)   // exactly Jellyfin's; nothing is added
    }

    @Test
    fun `an empty overview stays empty and an untagged video stays untagged`() = runBlocking<Unit> {
        val item = assertNotNull(scanner("homevideos").scanItem(jf("Video", file("v1.mkv"), overview = "")))
        assertNull(item.overview)
        assertEquals(emptyList(), item.tags)
    }

    @Test
    fun `a Video in a mixed library is a home video too`() = runBlocking<Unit> {
        assertEquals(MediaKind.HOME_VIDEO, assertNotNull(scanner("mixed").scanItem(jf("Video", file("v1.mkv")))).kind)
    }

    @Test
    fun `a Video anywhere else is skipped`() = runBlocking<Unit> {
        assertNull(scanner("movies").scanItem(jf("Video", file("v1.mkv"))))
        assertNull(scanner("tvshows").scanItem(jf("Video", file("v1.mkv"))))
    }
}
