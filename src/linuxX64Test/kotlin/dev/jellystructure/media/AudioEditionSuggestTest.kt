package dev.jellystructure.media

import dev.jellystructure.media.AudioEditionSuggest.In
import dev.jellystructure.shared.tv.AudioEdition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-10766 (DEB-10754 FR-8) — suggestions read the file's own track title; invented titles only, never a library's. */
class AudioEditionSuggestTest {
    private val latest = 2027

    private fun one(title: String?) = AudioEditionSuggest.suggest(listOf(In(title, "dan")), latest).single()

    @Test fun `a re-recording year and kind`() {
        assertEquals(AudioEdition("new", 1998), one("Danish re-dub 1998 DD 5.1"))
        assertEquals(AudioEdition("new", 2004), one("Ny tale, 2004"))
        assertEquals(AudioEdition("new", null), one("new dub"))
        assertEquals(AudioEdition("new", null), one("Nyindspilning"))
    }

    @Test fun `the first matching kind rule wins and original theatrical from a year is original`() {
        assertEquals(AudioEdition("original", 1962), one("Original theatrical mix from 1962"))
        assertEquals(AudioEdition("new", 1998), one("Original re-recorded 1998"), "the new-dub rule comes first")
        assertEquals(AudioEdition("theatrical", null), one("Biograf"))
        assertEquals(AudioEdition("tv", null), one("TV version"))
        assertEquals(AudioEdition("tv", null), one("tv-mix"))
        assertEquals(AudioEdition("restored", null), one("Restaureret"))
        assertEquals(AudioEdition("remastered", 2012), one("Remaster 2012"))
    }

    @Test fun `a year may follow a tilde and ca and c and from or fra`() {
        assertEquals(1955, one("~1955")?.year)
        assertEquals(1955, one("ca. 1955")?.year)
        assertEquals(1955, one("c. 1955")?.year)
        assertEquals(1955, one("fra 1955")?.year)
        assertEquals(1955, one("frá 1955")?.year)
    }

    @Test fun `a resolution and a bitrate or a sample rate is not a year`() {
        assertNull(one("1920x1080"))
        assertNull(one("x1920"))
        assertNull(one("2160p HDR"))
        assertNull(one("1080i"))
        assertNull(one("1920 kbps"))
        assertNull(one("1920 kb/s"))
        assertNull(one("2000 Hz"))
        assertNull(one("1920 kHz"))
        assertEquals(1962, one("1920x1080 from 1962")?.year, "a later number is still read")
        assertNull(one("Dansk 12345 and 19620"), "a longer number is not a year")
    }

    @Test fun `a year outside 1900 to next year is not one`() {
        assertNull(one("1899"))
        assertEquals(2027, one("2027")?.year)
        assertNull(one("2028"))
    }

    @Test fun `VHS and DVD and Blu-ray and LaserDisc suggest nothing by themselves`() {
        assertNull(one("VHS"))
        assertNull(one("DVD / Blu-ray / LaserDisc"))
        assertEquals(AudioEdition(null, 1991), one("VHS 1991"), "the year still counts")
    }

    @Test fun `nothing is invented from the codec or the channels`() {
        assertNull(one("DTS-HD MA 5.1"))
        assertNull(one("Dolby Digital 2.0"))
        assertNull(one(null))
        assertNull(one(""))
    }

    @Test fun `in a cluster where only years are known the earliest is the original`() {
        val s = AudioEditionSuggest.suggest(listOf(In("Danish 1998", "dan"), In("Danish 1962", "dan")), latest)
        assertEquals(AudioEdition("new", 1998), s[0])
        assertEquals(AudioEdition("original", 1962), s[1])
    }

    @Test fun `a member the kind rules matched keeps its kind in an all-dated cluster`() {
        val s = AudioEditionSuggest.suggest(listOf(In("Danish 1962 theatrical", "dan"), In("Danish 1998", "dan")), latest)
        assertEquals(AudioEdition("theatrical", 1962), s[0])
        assertEquals(AudioEdition("new", 1998), s[1])
    }

    @Test fun `an undated member stops the earliest rule`() {
        val s = AudioEditionSuggest.suggest(listOf(In("Danish 1962", "dan"), In("Danish stereo", "dan")), latest)
        assertEquals(AudioEdition(null, 1962), s[0])
        assertNull(s[1])
    }

    @Test fun `a lone dated track is not called original`() {
        assertEquals(AudioEdition(null, 1962), AudioEditionSuggest.suggest(listOf(In("Danish 1962", "dan"), In("English 1999", "eng")), latest)[0])
    }

    @Test fun `a track with a live edition gets no suggestion`() {
        val s = AudioEditionSuggest.suggest(listOf(In("Danish 1998", "dan", edition = AudioEdition("new", 1998)), In("Danish 1962", "dan")), latest)
        assertNull(s[0])
        assertEquals(1962, s[1]?.year)
    }
}
