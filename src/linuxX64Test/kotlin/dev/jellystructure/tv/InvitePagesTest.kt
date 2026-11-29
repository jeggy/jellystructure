package dev.jellystructure.tv

import dev.jellystructure.config.ConfigStore
import dev.jellystructure.io.FileIo
import dev.jellystructure.server.routes.invitePageRoute
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-5850 (FR-3) — the invite landing page: four parts in the picked order, three languages, no server software, one file, a 404 with no address, a query that decides nothing. */
class InvitePagesTest {
    private val path = "/tmp/jellystructure-test-invite-page-${getpid()}.toml"
    private val origin = "https://media.example.org"
    private val web = "https://ravilo.example.org"

    @AfterTest fun tearDown() { listOf(path, "$path.tmp").forEach { runCatching { platform.posix.remove(it) } } }

    private val forbidden = Regex("jellyfin|jellystructure|ldap|quick ?connect|plugin|\\b(400|401|403|404|500|503)\\b|/sso/|oidc", RegexOption.IGNORE_CASE)
    private fun visible(html: String) = html.substringAfter("<body>").replace(Regex("<[^>]*>"), " ")

    @Test fun `the four parts come in the picked order with Open in Ravilo first`() {
        val html = InvitePages.render("en", origin, web)
        val at = listOf("Open in Ravilo", "Get the app", "Use Ravilo in the browser", "On a TV, open Ravilo and type").map { html.indexOf(it).also { i -> assertTrue(i > 0, it) } }
        assertEquals(at.sorted(), at)
        assertTrue("media.example.org" in visible(html))
        assertEquals(1, Regex("""class="btn"""").findAll(html).count(), "one primary button")
    }

    @Test fun `Open in Ravilo is the private scheme with the origin from configuration`() {
        assertEquals("dev.jellystructure.ravilo:/join?s=https://media.example.org", InvitePages.openLink(origin))
        assertTrue("""href="dev.jellystructure.ravilo:/join?s=https://media.example.org"""" in InvitePages.render("en", origin, web))
        assertEquals("dev.jellystructure.ravilo:/join?s=https://h.example.org:8443", InvitePages.openLink("https://h.example.org:8443"))
        assertTrue("%26" in InvitePages.openLink("https://a&b.example.org"), "a character a query cannot carry is escaped")
    }

    @Test fun `the Android button is the Ravilo Web join with s and absent with no Ravilo Web address`() {
        assertEquals("https://ravilo.example.org/join?s=https://media.example.org", InvitePages.androidLink(origin, "$web/"))
        val with = InvitePages.render("en", origin, web)
        assertTrue("""href="https://ravilo.example.org/join?s=https://media.example.org"""" in with)
        assertTrue("Android" in with)
        val without = InvitePages.render("en", origin, null)
        assertFalse("Android" in without)
        assertFalse("Use Ravilo in the browser" in without, "the browser part is absent with no Ravilo Web address")
        assertTrue("Open in Ravilo" in without && "macOS" in without && "On a TV" in without)
    }

    @Test fun `the browser part links to the Ravilo Web address`() {
        assertTrue("""href="https://ravilo.example.org"""" in InvitePages.render("en", origin, web))
    }

    @Test fun `no page names the server software or a version or a status code in any language`() {
        for (lang in InvitePages.LANGUAGES) for (html in listOf(InvitePages.render(lang, origin, web), InvitePages.render(lang, origin, null), InvitePages.renderNotSetUp(lang))) {
            assertNull(forbidden.find(visible(html)), "$lang: ${forbidden.find(visible(html))?.value}")
            assertNull(forbidden.find(html.replace(Regex("""(href|content|url)="[^"]*""""), "")), "$lang attributes")
            assertTrue("noindex" in html && """content="no-referrer"""" in html, lang)
            assertFalse(html.contains("http://") || html.contains("src=") || html.contains("@import") || html.contains("<script"), "$lang is one self-contained file")
        }
    }

    @Test fun `Danish and Faroese are rendered and not English`() {
        assertTrue("Åbn i Ravilo" in InvitePages.render("da", origin, web))
        assertTrue("Lat upp í Ravilo" in InvitePages.render("fo", origin, web))
        assertTrue("""lang="da"""" in InvitePages.render("da", origin, web))
        assertTrue("Dette invitationslink er ikke sat op" in InvitePages.renderNotSetUp("da"))
    }

    @Test fun `the host is escaped`() {
        val html = InvitePages.render("en", "https://<b>.example.org", web)
        assertFalse("<b>.example" in html)
    }

    // ── the route ──────────────────────────────────────────────────────────────

    private fun join(publicUrl: String?, ravilo: String? = null, check: suspend (io.ktor.client.HttpClient) -> Unit) = testApplication {
        runCatching { platform.posix.remove(path) }
        val toml = buildString {
            if (publicUrl != null) appendLine("public_url = \"$publicUrl\"")
            if (ravilo != null) appendLine("ravilo_web_url = \"$ravilo\"")
        }
        FileIo.writeText(Path(path), toml)
        val store = ConfigStore(path).also { runBlocking { it.load() } }
        application { routing { invitePageRoute(store) } }
        check(client)
    }

    private fun HttpResponse.assertHeaders() {
        assertEquals("no-referrer", headers["Referrer-Policy"])
        assertEquals("no-store", headers[HttpHeaders.CacheControl])
    }

    @Test fun `GET join answers the page with no-referrer and no-store`() = join(origin, web) { c ->
        val r = c.get("/join")
        assertEquals(HttpStatusCode.OK, r.status)
        r.assertHeaders()
        assertTrue("text/html" in r.headers[HttpHeaders.ContentType].orEmpty())
        assertTrue("media.example.org" in r.bodyAsText())
    }

    @Test fun `with public_url unset it answers 404 with the one-line page and no address`() = join(null) { c ->
        val r = c.get("/join?s=https://other.example")
        assertEquals(HttpStatusCode.NotFound, r.status)
        r.assertHeaders()
        val text = r.bodyAsText()
        assertTrue("This invite link isn’t set up" in text)
        assertFalse("other.example" in text)
        assertNull(forbidden.find(visible(text)))
    }

    @Test fun `a query and a forged Host decide nothing`() = join(origin, web) { c ->
        val plain = c.get("/join").bodyAsText()
        val forged = c.get("/join?s=https://other.example&host=evil.example.net") { header(HttpHeaders.Host, "evil.example.net"); header("X-Forwarded-Host", "evil.example.net") }.bodyAsText()
        assertEquals(plain, forged)
        assertFalse("other.example" in forged || "evil.example" in forged)
    }

    @Test fun `the language follows Accept-Language`() = join(origin, web) { c ->
        assertTrue("Åbn i Ravilo" in c.get("/join") { header(HttpHeaders.AcceptLanguage, "da-DK,da;q=0.9") }.bodyAsText())
        assertTrue("Lat upp í Ravilo" in c.get("/join") { header(HttpHeaders.AcceptLanguage, "fo") }.bodyAsText())
        assertTrue("Open in Ravilo" in c.get("/join") { header(HttpHeaders.AcceptLanguage, "de") }.bodyAsText())
    }

    @Test fun `with no Ravilo Web address the backend's own origin is the web base`() = join(origin) { c ->
        val text = c.get("/join").bodyAsText()
        assertTrue("""href="https://media.example.org/join?s=https://media.example.org"""" in text)
        assertNotNull(Regex("Use Ravilo in the browser").find(text))
    }
}
