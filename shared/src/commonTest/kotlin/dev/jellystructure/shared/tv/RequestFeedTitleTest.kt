package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-10701 (R171 amendment) — `requestFeedTitle`: an unrenamed system rail follows the app language; nothing else changes. */
class RequestFeedTitleTest {
    private val da = mapOf("request.feed.movies_popular" to "Populære film", "request.feed.tv_popular" to "Populære serier",
        "request.feed.trending" to "Populært lige nu")
    private val str: AboutStr = { key, _ -> da[key] ?: key }   // the lookup answers the key itself for a missing one

    @Test fun `the two Discover rails are told apart by their endpoint`() {
        assertEquals("Populære film", requestFeedTitle("Discover (popular)", "MOVIES_POPULAR", str))
        assertEquals("Populære serier", requestFeedTitle("Discover (popular)", "TV_POPULAR", str))
        assertEquals("Populært lige nu", requestFeedTitle("Trending", "TRENDING", str))
    }

    @Test fun `a renamed rail and a parameterised rail and an unknown endpoint show the name as sent`() {
        assertEquals("Netflix", requestFeedTitle("Netflix", "TV_NETWORK", str))
        assertEquals("Top picks", requestFeedTitle("Top picks", "MOVIES_POPULAR", str))
        assertEquals("By genre · 18", requestFeedTitle("By genre · 18", "MOVIES_GENRE", str))
        assertEquals("Trending", requestFeedTitle("Trending", "FROM_A_NEWER_SERVER", str))
    }

    @Test fun `no endpoint from an older server or a language without the key shows the name as sent`() {
        assertEquals("Discover (popular)", requestFeedTitle("Discover (popular)", null, str))
        assertEquals("Upcoming", requestFeedTitle("Upcoming", "MOVIES_UPCOMING", str))
    }
}
