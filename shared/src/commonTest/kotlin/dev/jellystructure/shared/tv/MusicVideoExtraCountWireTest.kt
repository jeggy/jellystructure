package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-11677 (DEB-11501, a-title-shows-its-extras FR-6) — the artist's video card gains `extra_count`, additive, and an older backend's card reads 0. */
class MusicVideoExtraCountWireTest {
    @Test
    fun an_older_backends_card_decodes_with_no_extras() {
        val card = RaviloWireJson.decodeFromString(MusicVideoCard.serializer(), """{"id":"v1","title":"Live","year":2010,"duration_ms":5820000}""")
        assertEquals(0, card.extraCount)
    }

    @Test
    fun the_count_is_sent_as_extra_count_and_an_app_that_predates_it_is_not_asked_to_know_it() {
        val card = RaviloWireJson.decodeFromString(MusicVideoCard.serializer(), """{"id":"v1","title":"Live","extra_count":2}""")
        assertEquals(2, card.extraCount)
        assertEquals(true, RaviloWireJson.encodeToString(MusicVideoCard.serializer(), card).contains(""""extra_count":2"""))
    }
}
