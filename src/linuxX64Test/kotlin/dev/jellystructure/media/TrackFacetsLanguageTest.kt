package dev.jellystructure.media

import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-8872 (DEB-8848, FR-2a; Phase 140) — the audio value list holds one row per language. */
class TrackFacetsLanguageTest {
    private val tmp = "/tmp/jellystructure-test-trackfacets-${getpid()}"
    @AfterTest fun tearDown() { for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$tmp.db$s") } }

    private fun audio(lang: String?) = Track(
        streamIndex = 1, specifier = "0:a:0", kind = TrackKind.AUDIO, codec = "ac3", language = lang, title = null, default = false, forced = false,
    )

    private fun item(id: String, kind: MediaKind, tracks: List<Track>, episodes: List<Episode> = emptyList()) = MediaItem(
        id = id, title = id, year = null, kind = kind, path = "/x/$id", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = tracks, episodes = episodes, issueCount = 0, scannedAt = 0L,
    )

    @Test
    fun oneDaRowCountsTitlesUnderBothCodes() = runBlocking {
        val store = MediaStore(createDatabase("$tmp.db"), JsTagStore("$tmp-tags.json"), ConfigStore("$tmp.toml"))
        val ep = Episode(filename = "E3.mkv", path = "/x/s/E3.mkv", seasonNumber = 1, episodeNumber = 3, tracks = listOf(audio("dan")), issueCount = 0)
        val items = listOf(
            item("a", MediaKind.MOVIE, listOf(audio("dan"))),
            item("b", MediaKind.MOVIE, listOf(audio("da"), audio(null))),
            item("s", MediaKind.TV_SHOW, emptyList(), listOf(ep)),
        )
        val da = store.buildTrackFacetsFrom(items).audioLanguages
        assertEquals(listOf("da"), da.map { it.value })
        assertEquals(3, da.single().count)
    }
}
