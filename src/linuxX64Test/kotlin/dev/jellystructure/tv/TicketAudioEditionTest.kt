package dev.jellystructure.tv

import dev.jellystructure.auth.JellyfinMediaStream
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.shared.tv.AudioEdition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-10765 (DEB-10754 FR-4) — an edition reaches the ticket only through R382's confident match of Jellyfin's tracks onto the file's. */
class TicketAudioEditionTest {
    private fun jf(index: Int, codec: String, lang: String, channels: Int, external: Boolean = false, title: String? = null) =
        JellyfinMediaStream(type = "Audio", index = index, codec = codec, language = lang, title = title, displayTitle = title, channels = channels, isExternal = external)

    private fun file(vararg audio: Triple<Int, String, String>) = listOf(Track(0, "0:v:0", TrackKind.VIDEO, "hevc", null, null, true, false)) +
        audio.mapIndexed { i, (stream, codec, lang) -> Track(stream, "0:a:$i", TrackKind.AUDIO, codec, lang, null, false, false, channels = 6) }

    // Jellyfin lists the sidecar first (index 1); the container's audio is 2 and 3 there, 1 and 2 in the file.
    private val streams = listOf(
        JellyfinMediaStream(type = "Video", index = 0, codec = "hevc"),
        jf(1, "aac", "dan", 2, external = true, title = "Stereo"),
        jf(2, "ac3", "dan", 6, title = "Dansk"),
        jf(3, "ac3", "dan", 6, title = "Dansk 1998"),
    )
    private val tracks = ticketAudioTracks(streams, includeExternal = true, externalUrls = mapOf(1 to "/x/sidecar.mka"))
    private val fileTracks = file(Triple(1, "ac3", "dan"), Triple(2, "ac3", "dan"))
    private val original = AudioEdition("original", 1962, null)
    private val new = AudioEdition("new", 1998, null)

    @Test fun `the edition goes on the Jellyfin track that is the file's stream - not on its index`() {
        val out = withEditions(tracks, fileTracks, emptySet(), mapOf(1 to original, 2 to new))
        assertEquals(listOf(2, 3, 1), out.map { it.index })
        assertEquals(listOf(original, new, null), out.map { it.edition }, "the sidecar copy carries none of its own")
    }

    @Test fun `a label on the second stream lands on the second Jellyfin track only`() {
        val out = withEditions(tracks, fileTracks, emptySet(), mapOf(2 to new))
        assertEquals(listOf(null, new, null), out.map { it.edition })
    }

    @Test fun `a track count mismatch puts no edition on any track`() {
        val extra = file(Triple(1, "ac3", "dan"), Triple(2, "ac3", "dan"), Triple(3, "ac3", "eng"))
        assertEquals(tracks, withEditions(tracks, extra, emptySet(), mapOf(1 to original, 2 to new)))
        assertEquals(listOf(null, null, null), withEditions(tracks, extra, emptySet(), mapOf(1 to original)).map { it.edition })
    }

    @Test fun `a codec mismatch puts no edition on any track`() {
        val other = file(Triple(1, "dts", "dan"), Triple(2, "ac3", "dan"))
        assertEquals(listOf(null, null, null), withEditions(tracks, other, emptySet(), mapOf(1 to original, 2 to new)).map { it.edition })
    }

    @Test fun `a language mismatch puts no edition on any track`() {
        val other = file(Triple(1, "ac3", "dan"), Triple(2, "ac3", "eng"))
        assertEquals(listOf(null, null, null), withEditions(tracks, other, emptySet(), mapOf(1 to original, 2 to new)).map { it.edition })
    }

    @Test fun `fre in the file and fra in Jellyfin is one language`() {
        val fr = ticketAudioTracks(listOf(jf(1, "ac3", "fra", 6), jf(2, "ac3", "fra", 6)), includeExternal = true, externalUrls = emptyMap())
        val out = withEditions(fr, file(Triple(1, "ac3", "fre"), Triple(2, "ac3", "fre")), emptySet(), mapOf(2 to new))
        assertEquals(listOf(null, new), out.map { it.edition })
    }

    @Test fun `a copy jellystructure added carries none of its own`() {
        // A 314b copy: an AAC stereo of the Danish AC-3, a real stream in the file named by its codec/channels.
        val s = listOf(
            jf(1, "ac3", "dan", 6, title = "Dansk"),
            jf(2, "aac", "dan", 2, title = "Stereo"),
        )
        val t = ticketAudioTracks(s, includeExternal = true, externalUrls = emptyMap())
        val f = file(Triple(1, "ac3", "dan"), Triple(2, "aac", "dan"))
        val out = withEditions(t, f, emptySet(), mapOf(1 to original, 2 to new))
        assertEquals(t.map { it.copyOf }, out.map { it.copyOf })
        t.zip(out).filter { (before, _) -> before.copyOf != null }.forEach { (_, after) -> assertNull(after.edition) }
        assertEquals(original, out.first { it.copyOf == null && it.index == 1 }.edition)
    }

    @Test fun `no labels leaves the list as it is`() {
        assertEquals(tracks, withEditions(tracks, fileTracks, emptySet(), emptyMap()))
    }

    @Test fun `a stream that holds no packet is out of both lists`() {
        val two = ticketAudioTracks(listOf(jf(1, "ac3", "dan", 6), jf(2, "ac3", "dan", 6)), includeExternal = true, externalUrls = emptyMap())
        val f = file(Triple(1, "ac3", "dan"), Triple(2, "ac3", "dan"))
        val out = withEditions(two, f, setOf(1), mapOf(2 to new))
        assertEquals(new, out.first { it.index == 2 }.edition)
        assertNull(out.first { it.index == 1 }.edition)
    }
}
