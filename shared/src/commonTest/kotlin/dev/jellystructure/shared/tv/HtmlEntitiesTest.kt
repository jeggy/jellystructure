package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-8406 (FR-17) — one decoder for the phone and the admin. */
class HtmlEntitiesTest {
    @Test fun namedEntitiesAreDecoded() {
        assertEquals("& < > \" '  ", decodeHtmlEntities("&amp; &lt; &gt; &quot; &apos; &nbsp;"))
    }

    @Test fun numericReferencesAreDecoded() {
        assertEquals("' '", decodeHtmlEntities("&#39; &#x27;"))
        assertEquals("a😀", decodeHtmlEntities("a&#128512;"))
    }

    @Test fun decodesInOnePassOnly() = assertEquals("&lt;", decodeHtmlEntities("&amp;lt;"))

    @Test fun unknownOrOutOfRangeStaysAsWritten() {
        assertEquals("&bogus; &#0; &#xD800;", decodeHtmlEntities("&bogus; &#0; &#xD800;"))
    }

    @Test fun aPlainStringIsUnchanged() = assertEquals("plain", decodeHtmlEntities("plain"))

    @Test fun aRealNameDecodes() = assertEquals("[TV] Someone's TV", decodeHtmlEntities("[TV] Someone&apos;s TV"))
}
