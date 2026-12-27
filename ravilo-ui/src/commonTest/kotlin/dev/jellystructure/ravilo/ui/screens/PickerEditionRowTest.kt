package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.seams.PlayerAudioTrack
import dev.jellystructure.shared.tv.AudioEdition
import dev.jellystructure.shared.tv.AudioTrack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-10754 (FR-7) — two Danish dubs in one file read apart by year, with the version as the first chip. */
class PickerEditionRowTest {
    private fun danish(vararg editions: AudioEdition?, extra: List<PickerEntryInput> = emptyList()): PickerLanguage =
        buildLanguageGroups(
            // Distinct titles, so R195's duplicate collapse (identical titles) never merges two of them.
            editions.mapIndexed { i, e -> PickerEntryInput("da", "Dansk take ${i + 1}", forced = false, isDefault = false, badges = emptyList(), edition = e) } + extra,
        ).first { it.language == "da" }

    private fun rows(group: PickerLanguage, lang: String) =
        group.versions.map { pickerVersionNameAndChip(group, it, groupDisplayName(group, lang), lang) }

    @Test
    fun `year and kind - the year is in the name and the kind is the chip`() {
        val g = danish(AudioEdition("original", 1962), AudioEdition("new", 1998))
        assertEquals(listOf("Dansk · 1962" to "Original dub", "Dansk · 1998" to "New dub"), rows(g, "en"))
        assertEquals(listOf("Dansk · 1962" to "Original tale", "Dansk · 1998" to "Ny tale"), rows(g, "da"))
    }

    @Test
    fun `a year with no kind has no chip`() {
        assertEquals(listOf("Dansk · 1962" to null, "Dansk · 1998" to null), rows(danish(AudioEdition(year = 1962), AudioEdition(year = 1998)), "en"))
    }

    @Test
    fun `a kind with no year puts the kind word in the name and has no chip`() {
        assertEquals(
            listOf("Dansk · Original dub" to null, "Dansk · Remastered" to null),
            rows(danish(AudioEdition("original"), AudioEdition("remastered")), "en"),
        )
        assertEquals(listOf("Dansk · Original tale" to null, "Dansk · Remastret" to null), rows(danish(AudioEdition("original"), AudioEdition("remastered")), "da"))
    }

    @Test
    fun `other draws its text as the chip beside a year and as the name without one`() {
        assertEquals(
            listOf("Dansk · 1962" to "Svend's dub", "Dansk · Director's cut" to null),
            rows(danish(AudioEdition("other", 1962, "Svend's dub"), AudioEdition("other", null, "Director's cut")), "en"),
        )
    }

    @Test
    fun `an unknown kind draws its year only, and with no year draws the ordinal`() {
        assertEquals(
            listOf("Dansk · 1962" to null, "Dansk · 2/2" to null),
            rows(danish(AudioEdition("from-a-later-server", 1962), AudioEdition("from-a-later-server")), "en"),
        )
    }

    @Test
    fun `an unlabelled member keeps the ordinal beside a labelled one`() {
        assertEquals(listOf("Dansk · 1962" to "Original dub", "Dansk · 2/2" to null), rows(danish(AudioEdition("original", 1962), null), "en"))
    }

    @Test
    fun `no edition at all is today's ordinal`() {
        assertEquals(listOf("Dansk · 1/2" to null, "Dansk · 2/2" to null), rows(danish(null, null), "en"))
    }

    @Test
    fun `two identical labels fall back to the ordinal and keep the chip`() {
        val same = AudioEdition("original", 1962)
        assertEquals(listOf("Dansk · 1/2" to "Original dub", "Dansk · 2/2" to "Original dub"), rows(danish(same, same), "en"))
        // Different years never collide.
        assertEquals(listOf("Dansk · 1962" to "Original dub", "Dansk · 1998" to "Original dub"), rows(danish(same, AudioEdition("original", 1998)), "en"))
    }

    @Test
    fun `a labelled track that is not in an ambiguous cluster is unchanged`() {
        val alone = buildLanguageGroups(listOf(PickerEntryInput("da", "Dansk", false, false, emptyList(), edition = AudioEdition("original", 1962)))).single()
        assertEquals(listOf("Dansk" to null), rows(alone, "en"))
        // A commentary beside one plain track is two clusters of one.
        val withCommentary = buildLanguageGroups(listOf(
            PickerEntryInput("da", "Dansk", false, false, emptyList(), edition = AudioEdition("original", 1962)),
            PickerEntryInput("da", "Commentary", false, false, emptyList()),
        )).single()
        assertEquals(listOf("Dansk" to null, "Dansk" to null), rows(withCommentary, "en"))
    }

    @Test
    fun `the signature carries the edition and an unlabelled track keeps three fields`() {
        val g = danish(AudioEdition("original", 1962), null)
        assertEquals("plain||0|original|1962", g.versions[0].signature())
        assertEquals("plain||1", g.versions[1].signature())
    }

    @Test
    fun `the ticket's editions go on the player's tracks by position, and on none when the lists differ in length`() {
        val tracks = listOf(PlayerAudioTrack(0, "Dansk", "da"), PlayerAudioTrack(1, "Dansk", "da"))
        val ticket = listOf(AudioTrack(index = 1, language = "da", label = "Dansk", edition = AudioEdition("original", 1962)), AudioTrack(index = 2, language = "da", label = "Dansk", edition = AudioEdition("new", 1998)))
        assertEquals(listOf(AudioEdition("original", 1962), AudioEdition("new", 1998)), withTicketEditions(tracks, ticket).map { it.edition })
        assertEquals(listOf(null, null), withTicketEditions(tracks, ticket.take(1)).map { it.edition })
        assertEquals(tracks, withTicketEditions(tracks, emptyList()))
        assertNull(withTicketEditions(tracks, ticket + AudioTrack(index = 3, language = "da", label = "Dansk")).first().edition)
    }
    // DEB-11039 (FR-9) — the pick follows the label: swapping the two labels moves the remembered pick with the 1998 dub, not with its position.
    @Test
    fun `a remembered 1998 dub follows its label when the owner swaps the two labels`() {
        fun tracks(first: AudioEdition, second: AudioEdition) = listOf(
            PlayerAudioTrack(0, "Dansk take 1", "da", edition = first), PlayerAudioTrack(1, "Dansk take 2", "da", edition = second),
        )
        val original = AudioEdition("original", 1962)
        val new = AudioEdition("new", 1998)
        val before = tracks(original, new)
        val picked = danish(original, new).versions[1].signature()
        assertEquals("plain||1|new|1998", picked)
        val choice = RememberedChoice(audioLanguage = "da", audioVariant = picked)
        assertEquals(1, resolveTrackChoice(choice, null, before, emptyList()).audioIndex)
        assertEquals(0, resolveTrackChoice(choice, null, tracks(new, original), emptyList()).audioIndex, "the labels swapped places: the pick goes with the 1998 label")
    }
}
