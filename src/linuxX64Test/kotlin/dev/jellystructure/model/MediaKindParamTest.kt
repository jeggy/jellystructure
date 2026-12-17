package dev.jellystructure.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MediaKindParamTest {
    @Test
    fun movieSpellings() {
        listOf("movie", "MOVIE", "Movie").forEach { assertEquals(MediaKind.MOVIE, mediaKindFromParam(it)) }
    }

    @Test
    fun seriesSpellings() {
        listOf("series", "TV_SHOW", "tv_show").forEach { assertEquals(MediaKind.TV_SHOW, mediaKindFromParam(it)) }
    }

    @Test
    fun musicVideo() {
        assertEquals(MediaKind.MUSIC_VIDEO, mediaKindFromParam("MUSIC_VIDEO"))
    }

    @Test
    fun otherValuesAreNull() {
        listOf("music", "audiobooks", "", "film").forEach { assertNull(mediaKindFromParam(it)) }
    }
}
