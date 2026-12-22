package dev.jellystructure.shared.tv

import dev.jellystructure.shared.RaviloHeaders
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * DEB-9863 (DEB-4654, FR-68) — what every request says about who is asking. An app with a language of its own (the Samsung app) names
 * it; every other app sends R252's two headers and nothing more, so the server words its answer in the viewer's language as before.
 */
class IdentityHeadersTest {

    @Test fun `an app with its own language names it beside its version and platform`() {
        val h = identityHeaders(version = "1.83-70", platform = "tizen", language = "da")
        assertEquals(mapOf(RaviloHeaders.VERSION to "1.83-70", RaviloHeaders.PLATFORM to "tizen", RaviloHeaders.LANGUAGE to "da"), h)
        assertEquals("X-Ravilo-Language", RaviloHeaders.LANGUAGE)
    }

    @Test fun `an app that draws the viewer's language sends no language header`() {
        for (none in listOf(null, "", "  ")) {
            val h = identityHeaders("1.83-70", "tv", none)
            assertEquals(mapOf(RaviloHeaders.VERSION to "1.83-70", RaviloHeaders.PLATFORM to "tv"), h)
            assertFalse(RaviloHeaders.LANGUAGE in h)
        }
    }
}
