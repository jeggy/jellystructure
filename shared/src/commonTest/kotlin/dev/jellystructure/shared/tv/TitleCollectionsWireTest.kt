package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-11800 (a-title-in-a-collection-shows-the-collection-on-a-tab, FR-2, Acceptance 2) — `collections` is only ever added, and optional. */
class TitleCollectionsWireTest {
    private val movie = """{"card":{"id":"jf-1","title":"Film One","year":2000,"genre":null,"rating":null,"poster_url":null,"backdrop_url":null},"synopsis":null,"runtime":90,"cast":[],"related":[]"""

    @Test
    fun an_older_servers_detail_decodes_to_no_collections() {
        assertEquals(emptyList(), RaviloWireJson.decodeFromString(MovieDetail.serializer(), "$movie}").collections)
    }

    @Test
    fun a_detail_with_collections_decodes_in_the_order_sent() {
        val body = "$movie,\"collections\":[{\"id\":\"box-a\",\"name\":\"Collection A\",\"items\":[{\"id\":\"jf-1\",\"title\":\"Film One\",\"year\":2000,\"genre\":null,\"rating\":null,\"poster_url\":null,\"backdrop_url\":null}]}," +
            "{\"id\":\"box-b\",\"name\":\"Collection B\"}]}"
        val d = RaviloWireJson.decodeFromString(MovieDetail.serializer(), body)
        assertEquals(listOf("Collection A", "Collection B"), d.collections.map { it.name })
        assertEquals(listOf("jf-1"), d.collections.first().items.map { it.id })
        assertTrue(d.collections.last().items.isEmpty())
    }

    @Test
    fun a_field_a_later_server_adds_to_a_collection_is_skipped() {
        val body = "$movie,\"collections\":[{\"id\":\"box-a\",\"name\":\"Collection A\",\"items\":[],\"some_later_field\":1}]}"
        assertEquals("box-a", RaviloWireJson.decodeFromString(MovieDetail.serializer(), body).collections.single().id)
    }

    @Test
    fun a_series_detail_without_the_field_decodes_to_none() {
        val series = """{"card":{"id":"jf-2","kind":"series","title":"Show One","year":2001,"genre":null,"rating":null,"poster_url":null,"backdrop_url":null},"synopsis":null,"seasons":[],"cast":[],"related":[]}"""
        assertEquals(emptyList(), RaviloWireJson.decodeFromString(SeriesDetail.serializer(), series).collections)
    }
}
