package dev.jellystructure.media

import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.AudioEditionStore.SaveResult
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.shared.tv.AudioEdition
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10765 (DEB-10754 FR-2, FR-3) — an audio edition is tied to its track by a fingerprint, and is never served on another track. */
class AudioEditionStoreTest {
    private val dbPath = "/tmp/jellystructure-test-10765-editions-${getpid()}.db"
    private val db = createDatabase(dbPath)
    private var now = 1_000L
    private val store = AudioEditionStore(db) { now++ }

    @AfterTest fun cleanup() { platform.posix.unlink(dbPath) }

    private fun video(i: Int = 0) = Track(i, "0:v:0", TrackKind.VIDEO, "hevc", null, null, default = true, forced = false)
    private fun audio(i: Int, lang: String? = "dan", codec: String = "ac3", channels: Int? = 6, external: Boolean = false) =
        Track(i, "0:a:${i - 1}", TrackKind.AUDIO, codec, lang, "t$i", default = false, forced = false, channels = channels, external = external)

    private val file = listOf(video(), audio(1, channels = 2), audio(2, channels = 6), audio(3, "eng", channels = 6))
    private val year = 2027

    private fun save(streamIndex: Int, kind: String?, y: Int?, text: String? = null, tracks: List<Track> = file, episode: String = "") =
        store.save("m1", episode, tracks, streamIndex, kind, y, text, year)

    // ── saving ────────────────────────────────────────────────────────────

    @Test fun `a saved edition is served on its track`() {
        assertIs<SaveResult.Saved>(save(1, "original", 1962))
        assertIs<SaveResult.Saved>(save(2, "new", 1998))
        assertEquals(mapOf(1 to AudioEdition("original", 1962, null), 2 to AudioEdition("new", 1998, null)), store.served("m1", "", file))
    }

    @Test fun `an edition with a year and no kind and an Other text are kept as typed`() {
        save(1, null, 1962)
        save(2, "other", null, "  Kino 70  ")
        assertEquals(AudioEdition(null, 1962, null), store.served("m1", "", file)[1])
        assertEquals(AudioEdition("other", null, "Kino 70"), store.served("m1", "", file)[2])
    }

    @Test fun `FR-1 limits are enforced by the store`() {
        assertIs<SaveResult.Invalid>(save(1, "other", null, "x".repeat(31)))
        assertIs<SaveResult.Invalid>(save(1, "original", 1899))
        assertIs<SaveResult.Invalid>(save(1, "original", null, "no text without other"))
        assertIs<SaveResult.Invalid>(save(1, "nonsense", null))
        assertTrue(store.served("m1", "", file).isEmpty())
    }

    @Test fun `all three empty clears the track's edition`() {
        save(1, "original", 1962)
        assertEquals(SaveResult.Cleared, save(1, null, null))
        assertTrue(store.served("m1", "", file).isEmpty())
    }

    @Test fun `a track that is not an embedded audio track cannot be labelled`() {
        assertEquals(SaveResult.NoSuchTrack, save(0, "original", 1962), "video")
        assertEquals(SaveResult.NoSuchTrack, save(9, "original", 1962), "missing")
        val withSidecar = file + audio(7, external = true)
        assertEquals(SaveResult.NoSuchTrack, save(7, "original", 1962, tracks = withSidecar), "a sidecar")
    }

    @Test fun `a track whose channel count is not scanned yet asks the caller to probe first`() {
        val unprobed = listOf(video(), audio(1, channels = null))
        assertEquals(SaveResult.NeedsChannels, save(1, "original", 1962, tracks = unprobed))
        assertTrue(store.all("m1", "", unprobed).isEmpty(), "nothing stored without a full fingerprint")
    }

    @Test fun `a film and an episode file of the same item keep their own editions`() {
        save(1, "original", 1962, episode = "")
        save(1, "new", 1998, episode = "s01e01.mkv")
        assertEquals("original", store.served("m1", "", file)[1]?.kind)
        assertEquals("new", store.served("m1", "s01e01.mkv", file)[1]?.kind)
        assertTrue(store.served("m1", "s01e02.mkv", file).isEmpty())
    }

    // ── the fingerprint ───────────────────────────────────────────────────

    @Test fun `fre and fra are one language and eac3 spellings one codec`() {
        save(2, "new", 1998, tracks = listOf(video(), audio(2, lang = "fre", codec = "eac3")))
        val rescanned = listOf(video(), audio(2, lang = "fra", codec = "ec-3"))
        assertEquals(1, store.served("m1", "", rescanned).size)
        assertFalse(store.all("m1", "", rescanned).single().stale)
    }

    @Test fun `a changed channel count marks the edition stale and it is never served again`() {
        save(2, "new", 1998)
        val replaced = listOf(video(), audio(1, channels = 2), audio(2, channels = 2), audio(3, "eng"))
        assertTrue(store.served("m1", "", replaced).isEmpty())
        assertTrue(store.all("m1", "", replaced).single().stale)
        // The old file is back (or the scan matches again) — stale stays stale until the owner saves or clears.
        assertTrue(store.served("m1", "", file).isEmpty())
        assertTrue(store.all("m1", "", file).single().stale)
    }

    @Test fun `a changed codec or language marks it stale`() {
        save(1, "original", 1962); save(2, "new", 1998)
        val replaced = listOf(video(), audio(1, codec = "dts", channels = 2), audio(2, lang = "eng"))
        assertTrue(store.served("m1", "", replaced).isEmpty())
        assertEquals(listOf(true, true), store.all("m1", "", replaced).map { it.stale })
    }

    @Test fun `a track that is gone marks it stale`() {
        save(3, "other", null, "x")
        assertTrue(store.served("m1", "", listOf(video(), audio(1))).isEmpty())
        assertTrue(store.all("m1", "", listOf(video(), audio(1))).single().stale)
    }

    @Test fun `saving or clearing a stale track replaces the stale row`() {
        save(2, "new", 1998)
        val replaced = listOf(video(), audio(1, channels = 2), audio(2, channels = 2))
        store.served("m1", "", replaced)
        assertIs<SaveResult.Saved>(save(2, "new", 1998, tracks = replaced))
        assertEquals(1, store.served("m1", "", replaced).size)
        assertFalse(store.all("m1", "", replaced).single().stale)
        store.served("m1", "", file)   // 6 channels now: the new row is stale
        assertEquals(SaveResult.Cleared, save(2, null, null))
        assertTrue(store.all("m1", "", file).isEmpty())
    }

    @Test fun `an unexamined scan cannot disprove a fingerprint`() {
        save(2, "new", 1998)
        val noChannels = listOf(video(), audio(1, channels = null), audio(2, channels = null))
        assertEquals(1, store.served("m1", "", noChannels).size)
    }

    // ── the editor's rewrites carry editions (FR-3) ───────────────────────

    @Test fun `a reorder moves editions to the tracks' new stream indexes`() {
        save(1, "original", 1962); save(2, "new", 1998)
        // Audio reordered: old 2 first, then 1 and 3. Streams stay 1, 2, 3.
        val after = listOf(video(), audio(1, channels = 6), audio(2, channels = 2), audio(3, "eng"))
        store.rewrite("m1", "", listOf(2, 1, 3), after)
        assertEquals(mapOf(1 to "new", 2 to "original"), store.served("m1", "", after).mapValues { it.value.kind })
    }

    @Test fun `a removed track loses its edition and the later ones shift`() {
        save(1, "original", 1962); save(2, "new", 1998); save(3, "other", null, "Eng cut")
        val after = listOf(video(), audio(1, channels = 6), audio(2, "eng"))
        store.rewrite("m1", "", AudioEditionStore.audioOrderOf(file).filter { it != 1 }, after)
        assertEquals(mapOf(1 to AudioEdition("new", 1998, null), 2 to AudioEdition("other", null, "Eng cut")), store.served("m1", "", after))
    }

    @Test fun `a language change rewrites the fingerprint and keeps the edition`() {
        save(2, "new", 1998)
        val after = listOf(video(), audio(1, channels = 2), audio(2, lang = "nor", channels = 6), audio(3, "eng"))
        store.languageChanged("m1", "", file, after, 2)
        assertEquals("new", store.served("m1", "", after)[2]?.kind)
        assertFalse(store.all("m1", "", after).single().stale)
    }

    @Test fun `without the language change being declared the edition goes stale`() {
        save(2, "new", 1998)
        val after = listOf(video(), audio(1, channels = 2), audio(2, lang = "nor", channels = 6), audio(3, "eng"))
        store.rewrite("m1", "", AudioEditionStore.audioOrderOf(file), after)
        assertTrue(store.served("m1", "", after).isEmpty())
        assertTrue(store.all("m1", "", after).single().stale)
    }

    @Test fun `when the new place is unknown every edition goes stale - never guessed`() {
        save(1, "original", 1962); save(2, "new", 1998)
        val after = listOf(video(), audio(1, channels = 6), audio(2, channels = 2))   // two tracks, a list of three
        store.rewrite("m1", "", listOf(2, 1, 3), after)
        assertTrue(store.served("m1", "", after).isEmpty())
        assertEquals(listOf(true, true), store.all("m1", "", after).map { it.stale })
    }

    @Test fun `a moved edition is checked against the track it landed on`() {
        save(1, "original", 1962)   // stereo ac3 Danish
        // The claimed order puts old track 1 at position 2, but the track there is 5.1.
        val after = listOf(video(), audio(1, channels = 6), audio(2, channels = 6), audio(3, "eng"))
        store.rewrite("m1", "", listOf(2, 3, 1), after)
        assertTrue(store.served("m1", "", after).isEmpty())
        assertNull(store.served("m1", "", after)[3])
    }

    @Test fun `an edit that leaves audio where it was keeps every edition`() {
        save(1, "original", 1962); save(2, "new", 1998)
        store.rewrite("m1", "", AudioEditionStore.audioOrderOf(file), file)
        assertEquals(2, store.served("m1", "", file).size)
    }

    @Test fun `hasAny sees only a live edition`() {
        assertFalse(store.hasAny())
        save(2, "new", 1998)
        assertTrue(store.hasAny())
        store.served("m1", "", listOf(video(), audio(2, channels = 1)))
        assertFalse(store.hasAny())
    }
}
