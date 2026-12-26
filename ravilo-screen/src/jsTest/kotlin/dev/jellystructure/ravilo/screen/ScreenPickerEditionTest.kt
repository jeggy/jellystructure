package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.AudioEdition
import dev.jellystructure.shared.tv.AudioTrack
import dev.jellystructure.shared.tv.StreamTicket
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-10754 (FR-11) — the TV-drawn picker names a labelled version of an ambiguous cluster with FR-7's words. */
class ScreenPickerEditionTest {
    private val words = mapOf("audio.edition.original" to "Original dub", "audio.edition.new" to "New dub", "player.variant_plain" to "The full version.")
    private val t: (String) -> String = { words[it] ?: it }
    private val tn: (String, Int) -> String = { k, n -> "$k:$n" }

    private fun ticket(vararg tracks: AudioTrack) = StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "i", container = "mkv", directPlay = true, hlsUrl = null, expiresAt = 0, audio = tracks.toList(),
    )

    private fun dansk(i: Int, label: String, edition: AudioEdition?) = AudioTrack(index = i, language = "da", label = label, edition = edition)

    @Test fun twoLabelledDanishTracksReadApartByYearWithTheKindFirst() {
        val rows = pickerRows(
            ticket(dansk(1, "Dansk - Stereo", AudioEdition("original", 1962)), dansk(2, "Dansk - Surround 5.1", AudioEdition("new", 1998))),
            PickerTab.AUDIO, group = 0, selectedText = -1, t = t, tn = tn,
        )
        assertEquals(listOf("Dansk · 1962", "Dansk · 1998"), rows.map { it.label })
        assertEquals(listOf("Original dub · The full version.", "New dub · The full version."), rows.map { it.line })
    }

    @Test fun anUnlabelledAmbiguousVersionKeepsTheTrackDetail() {
        val rows = pickerRows(
            ticket(dansk(1, "Dansk - Stereo", AudioEdition("original", 1962)), dansk(2, "Dansk - Surround 5.1", null)),
            PickerTab.AUDIO, group = 0, selectedText = -1, t = t, tn = tn,
        )
        assertEquals(listOf("Dansk · 1962", "Surround 5.1"), rows.map { it.label })
    }

    @Test fun withNoEditionAtAllTheRowsAreWhatTheyWere() {
        val rows = pickerRows(
            ticket(dansk(1, "Dansk - Stereo", null), dansk(2, "Dansk - Surround 5.1", null)),
            PickerTab.AUDIO, group = 0, selectedText = -1, t = t, tn = tn,
        )
        assertEquals(listOf("Stereo", "Surround 5.1"), rows.map { it.label })
        assertEquals(listOf("The full version.", "The full version."), rows.map { it.line })
    }
}
