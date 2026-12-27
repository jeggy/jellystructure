package dev.jellystructure.ravilo.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-11070 (FR-2, FR-9, FR-10) — what counts as a link in a description, and its host. */
class DescriptionLinksTest {

    private fun one(text: String, run: String, url: String = run) {
        val links = descriptionLinks(text)
        assertEquals(1, links.size, text)
        assertEquals(run, text.substring(links[0].start, links[0].end))
        assertEquals(url, links[0].url)
    }

    private fun none(text: String) = assertTrue(descriptionLinks(text).isEmpty(), text)

    @Test fun `trailing full stop is left out`() =
        one("see https://example.com/a?b=1.", "https://example.com/a?b=1")

    @Test fun `surrounding brackets are left out`() = one("(https://example.com/x)", "https://example.com/x")

    @Test fun `balanced closer is kept`() =
        one("https://en.example.org/wiki/A_(b)", "https://en.example.org/wiki/A_(b)")

    @Test fun `unbalanced closer then full stop are both trimmed`() =
        one("(see www.example.com).", "www.example.com", "https://www.example.com")

    @Test fun `www run gets https`() = one("www.example.com", "www.example.com", "https://www.example.com")

    @Test fun `any letter case`() = one("HTTPS://EXAMPLE.COM", "HTTPS://EXAMPLE.COM")

    @Test fun `link on the last line`() = one("line one\n\nhttps://example.com/v?x=1", "https://example.com/v?x=1")

    @Test fun `quoted attribute`() = one("href=\"https://example.com\"", "https://example.com")

    @Test fun `two links in order`() {
        val text = "a https://example.com/1, then http://example.org/2!"
        val links = descriptionLinks(text)
        assertEquals(listOf("https://example.com/1", "http://example.org/2"), links.map { it.url })
        assertTrue(links[0].end <= links[1].start)
    }

    @Test fun `a letter straight before is not a link`() = none("æhttps://example.com")

    @Test fun `nothing after the scheme`() {
        none("https://")
        none("https:///x")
        none("www.")
    }

    @Test fun `other schemes and bare domains are not links`() {
        none("mailto:a@example.com")
        none("a@example.com")
        none("example.com")
        none("javascript:alert(1)")
        none("ftp://example.com")
    }

    @Test fun `length limit`() {
        val base = "https://example.com/"
        none(base + "a".repeat(2049 - base.length))
        assertEquals(1, descriptionLinks(base + "a".repeat(2048 - base.length)).size)
    }

    @Test fun `empty and plain text`() {
        none("")
        none("Just a plain sentence.")
    }

    @Test fun `host`() {
        assertEquals("youtube.com", descriptionLinkHost("https://www.youtube.com/watch?v=x"))
        assertEquals("example.com:8080", descriptionLinkHost("http://example.com:8080/a"))
        assertEquals("example.com", descriptionLinkHost("https://example.com#frag"))
        assertEquals("sub.example.org", descriptionLinkHost("https://sub.example.org?q=1"))
    }
}
