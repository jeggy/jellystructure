package dev.jellystructure.media

import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.shared.tv.AudioEdition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10766 (DEB-10754 FR-5, FR-6) — which tracks need a version, and which files the Audio versions list holds. */
class AudioEditionViewTest {
    private val latest = 2027
    private fun video() = Track(0, "0:v:0", TrackKind.VIDEO, "hevc", null, null, default = true, forced = false)
    private fun audio(i: Int, lang: String? = "dan", title: String? = null, channels: Int? = 6) =
        Track(i, "0:a:${i - 1}", TrackKind.AUDIO, "ac3", lang, title, default = false, forced = false, channels = channels)
    private fun stored(index: Int, e: AudioEdition?, stale: Boolean = false) =
        AudioEditionStore.Stored(index, e ?: AudioEdition(), stale, AudioEditionStore.Fingerprint("dan", "ac3", 6), 1L)

    private val twoDanish = listOf(video(), audio(1, title = "Danish 1962"), audio(2, title = "Danish 1998"), audio(3, "eng", title = "English"))

    @Test fun `two titled same-language tracks are ambiguous and need a version`() {
        val v = AudioEditionView.tracksOf(twoDanish, emptyList(), latest)
        assertEquals(listOf(1, 2, 3), v.map { it.streamIndex })
        assertEquals(listOf(true, true, false), v.map { it.needsVersion })
        assertEquals(1962, v[0].suggestion?.year)
        assertEquals("original", v[0].suggestion?.kind)
        assertEquals("new", v[1].suggestion?.kind)
    }

    @Test fun `a labelled track serves its edition and no suggestion and the other still needs one`() {
        val v = AudioEditionView.tracksOf(twoDanish, listOf(stored(1, AudioEdition("original", 1962))), latest)
        assertEquals(AudioEdition("original", 1962), v[0].edition)
        assertNull(v[0].suggestion)
        assertEquals(false, v[0].needsVersion)
        assertEquals(true, v[1].needsVersion)
    }

    @Test fun `a stale edition is offered back and is not an edition`() {
        val v = AudioEditionView.tracksOf(twoDanish, listOf(stored(1, AudioEdition("original", 1962), stale = true)), latest)
        assertNull(v[0].edition)
        assertEquals(AudioEdition("original", 1962), v[0].stale)
        assertEquals(true, v[0].needsVersion)
    }

    @Test fun `untitled twins are the picker's Unnamed group and not ambiguous`() {
        val twins = listOf(video(), audio(1), audio(2))
        assertTrue(AudioEditionView.tracksOf(twins, emptyList(), latest).none { it.needsVersion })
    }

    @Test fun `a one-track language is never ambiguous`() {
        val v = AudioEditionView.tracksOf(listOf(video(), audio(1, title = "Danish"), audio(2, "eng", title = "English")), emptyList(), latest)
        assertTrue(v.none { it.needsVersion })
    }

    @Test fun `a file whose clusters are fully labelled has no entry`() {
        val both = listOf(stored(1, AudioEdition("original", 1962)), stored(2, AudioEdition("new", 1998)))
        assertNull(AudioEditionView.fileEntry("m", "", "Film", null, twoDanish, both, latest))
    }

    @Test fun `an entry lists only the ambiguous tracks and with the raw title and the channel count`() {
        val e = AudioEditionView.fileEntry("m", "", "Film", null, twoDanish, emptyList(), latest)!!
        assertEquals(listOf(1, 2), e.tracks.map { it.streamIndex })
        assertEquals("Danish 1962", e.tracks[0].title)
        assertEquals(6, e.tracks[0].channels)
        assertEquals(true, e.fullySuggested)
        assertEquals(false, e.stale)
    }

    @Test fun `a file with a track nothing could be suggested for is not fully suggested`() {
        val tracks = listOf(video(), audio(1, title = "Danish 1962"), audio(2, title = "Danish stereo"))
        assertEquals(false, AudioEditionView.fileEntry("m", "", "Film", null, tracks, emptyList(), latest)!!.fullySuggested)
    }

    @Test fun `the list is stale first and then fully suggested and then the rest and each by title`() {
        fun item(id: String, title: String, tracks: List<Track>) = MediaItem(
            id = id, title = title, year = 2000, kind = MediaKind.MOVIE, path = "/x/$id.mkv", tmdbId = null,
            originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = tracks,
        )
        val rest = listOf(video(), audio(1, title = "Danish stereo"), audio(2, title = "Danish surround"))
        val items = listOf(item("a", "Zeta", rest), item("b", "Beta", twoDanish), item("c", "Alpha", twoDanish), item("d", "Mid", twoDanish), item("e", "Single", listOf(video(), audio(1))))
        val list = AudioEditionView.list(items, { id, _, _ -> if (id == "d") listOf(stored(1, AudioEdition("original", 1962), stale = true)) else emptyList() }, latestYear = latest)
        assertEquals(4, list.count)
        assertEquals(listOf("Mid", "Alpha", "Beta", "Zeta"), list.files.map { it.title })
        assertEquals(listOf(true, false, false, false), list.files.map { it.stale })
        assertEquals(0, AudioEditionView.list(items, { _, _, _ -> emptyList() }, includeFiles = false, latestYear = latest).files.size)
    }

    @Test fun `an episode file is its own entry with its code`() {
        fun ep(name: String, s: Int, n: Int, tracks: List<Track>) = Episode(filename = name, path = "/x/$name", seasonNumber = s, episodeNumber = n, tracks = tracks, issueCount = 0)
        val show = MediaItem(
            id = "s", title = "Show", year = 2000, kind = MediaKind.TV_SHOW, path = "/x", tmdbId = null, originalLanguage = "en",
            posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(),
            episodes = listOf(ep("e1.mkv", 1, 2, twoDanish), ep("e2.mkv", 1, 3, listOf(video(), audio(1)))),
        )
        val list = AudioEditionView.list(listOf(show), { _, _, _ -> emptyList() }, latestYear = latest)
        assertEquals(1, list.count)
        assertEquals("S01E02", list.files.single().code)
        assertEquals("e1.mkv", list.files.single().episode)
    }
}
