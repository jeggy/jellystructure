package dev.jellystructure.autofetch

import dev.jellystructure.config.ConfigStore
import dev.jellystructure.server.routes.autofetchRoutes
import dev.jellystructure.ui.AfSessionDraft
import dev.jellystructure.ui.afSessionPaste
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-9752 (DEB-9751, FR-3.6, FR-10.8, FR-12, FR-17.15) — Acceptance 29: a site's reader names the host that signs a viewer in and the cookies that carry it,
 * and a paste without them is refused at save. The stand-in reader is for `varpid.example.fo` and names `login.varpid.example.fo`, `session` and `session.sig`;
 * every value is a sentinel.
 */
class SignInCookieTest {
    private val h = Harness()
    private val site = "varpid.example.fo"
    private val host = "login.$site"
    private val plain = "plain.example.fo"
    private val before = SiteSeeds.all

    private val seed = SiteSeed(
        site,
        SeedSpec(files = listOf("reader.py"), hosts = listOf(host), list = "python3 reader.py list {url}", media = "python3 reader.py media", tools = listOf("python3"),
            signIn = SeedSignIn(host, listOf("session", "session.sig"))),
        mapOf("reader.py" to "print('x')\n", "seed.json" to "{}"),
    )
    private val nothingNamed = SiteSeed(plain, SeedSpec(files = listOf("reader.py"), list = "python3 reader.py list {url}", media = "python3 reader.py media"), mapOf("reader.py" to "print('x')\n", "seed.json" to "{}"))

    @BeforeTest
    fun install() { SiteSeeds.all = mapOf(site to seed, plain to nothingNamed) }

    @AfterTest
    fun tearDown() { SiteSeeds.all = before; h.close() }

    private val header = "Cookie: " + (1..12).joinToString("; ") { "c$it=SENTINEL-$it" }
    private val future = 1_893_456_000L
    private fun line(domain: String, name: String, exp: Long = future, httpOnly: Boolean = false, flag: String = "FALSE") =
        "${if (httpOnly) "#HttpOnly_" else ""}$domain\t$flag\t/\tTRUE\t$exp\t$name\tSENTINEL-$name\n"
    private fun file(vararg lines: String) = "# Netscape HTTP Cookie File\n" + lines.joinToString("")
    private val twelveOnFront = (1..12).joinToString("") { line("www.$site", "c$it") }

    private fun set(text: String, forSite: String = site) = h.service.setSession(forSite, text)
    private fun refused(r: SessionResult) = assertIs<SessionResult.Refused>(r)
    private val sentence get() = "That holds no sign-in cookie for $host. Export cookies.txt from a browser signed in to $site."

    @Test
    fun `a Cookie header with twelve cookies and none of them named is refused - and the session stored before is unchanged`() {
        assertIs<SessionResult.Saved>(set(file(line(".$site", "session"), line(".$site", "session.sig"))))
        val stored = assertNotNull(h.store.session(site)).cookiesTxt
        val r = refused(set(header))
        assertEquals(422, r.status)
        assertEquals(sentence, r.reason)
        assertEquals(stored, h.store.session(site)?.cookiesTxt, "the old session stays")
    }

    @Test
    fun `a cookies txt with twelve on the front host and only session on the sign-in host is refused - so is one whose sig expired`() {
        val onlyOne = file(twelveOnFront, line(host, "session"))
        assertEquals(sentence, refused(set(onlyOne)).reason)
        val expired = file(line(host, "session", httpOnly = true), line(host, "session.sig", exp = 1_000L, httpOnly = true))
        assertEquals(sentence, refused(set(expired)).reason)
        assertNull(h.store.session(site), "nothing was stored")
    }

    @Test
    fun `a cookies txt with both on the sign-in host - host-only and HttpOnly - or on the parent domain saves - so does a header from a request to the sign-in host`() {
        assertIs<SessionResult.Saved>(set(file(line(host, "session", httpOnly = true), line(host, "session.sig", httpOnly = true))))
        h.store.deleteSession(site)
        assertIs<SessionResult.Saved>(set(file(line(".$site", "session"), line(".$site", "session.sig", flag = "TRUE"))))
        h.store.deleteSession(site)
        assertIs<SessionResult.Saved>(set("Cookie: session=SENTINEL-a; session.sig=SENTINEL-b; other=SENTINEL-c"))
    }

    @Test
    fun `a cookie on a sibling host does not carry the sign-in`() {
        assertEquals(sentence, refused(set(file(line("other.$site", "session"), line("other.$site", "session.sig")))).reason)
    }

    @Test
    fun `a site with no reader or a reader that names nothing still takes the twelve-cookie header`() {
        assertIs<SessionResult.Saved>(set(header, plain))
        assertIs<SessionResult.Saved>(set(header, "noreader.example.fo"))
    }

    @Test
    fun `a session stored before the check keeps being read`() {
        h.store.putSession(site, file(line(".$site", "c1")), 1L, null)
        assertEquals(1, SiteSessions.fromStored(assertNotNull(h.store.session(site)).cookiesTxt).size, "the stored session is read as before")
        assertIs<SessionResult.Refused>(set(header))
        assertNotNull(h.store.session(site), "a refused paste does not forget the older one")
    }

    @Test
    fun `the refusal holds no cookie name or value`() {
        val r = refused(set(file(line(host, "session-NAMED-SENTINEL"))))
        assertFalse("SENTINEL" in r.reason || "session.sig" in r.reason, "the refusal names the host only")
    }

    @Test
    fun `the dr_dk reader this build carries names login_dr_dk with session and session_sig`() {
        val dr = assertNotNull(before["dr.dk"]?.signIn, "the dr.dk seed names a sign-in")
        assertEquals("login.dr.dk", dr.host)
        assertEquals(listOf("session", "session.sig"), dr.cookies)
    }

    // ---- the routes ----

    private fun app(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        val cfg = ConfigStore("${h.dir}/config.toml").also { it.load() }
        runBlocking { cfg.update(cfg.current.copy(autofetch = dev.jellystructure.config.AutofetchConfig(enabled = true))) }
        val runtime = AutofetchRuntime(h.store, h.engine, h.service, h.lanes, h.world, CoroutineScope(Dispatchers.Default))
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults = true }) }
            routing { route("/api") { autofetchRoutes(cfg, runtime) } }
        }
        block()
    }

    private fun body(text: String) = Json.encodeToString(JsonObject.serializer(), buildJsonObject { put("cookies", JsonPrimitive(text)) })

    @Test
    fun `PUT answers 422 with the sentence and GET gives the reader's site its signInHost and the other null`() = app {
        val no = client.put("/api/autofetch/sites/$site/session") { contentType(ContentType.Application.Json); setBody(body(header)) }
        assertEquals(HttpStatusCode.UnprocessableEntity, no.status)
        assertTrue(sentence in no.bodyAsText().replace("\\u0027", "'"), no.bodyAsText())
        assertFalse("SENTINEL" in no.bodyAsText())
        val yes = client.put("/api/autofetch/sites/$site/session") { contentType(ContentType.Application.Json); setBody(body(file(line(host, "session"), line(host, "session.sig")))) }
        assertEquals(HttpStatusCode.OK, yes.status)
        assertEquals(HttpStatusCode.OK, client.put("/api/autofetch/sites/$plain/session") { contentType(ContentType.Application.Json); setBody(body(header)) }.status)
        val list = Json.parseToJsonElement(client.get("/api/autofetch").bodyAsText()).let { it as JsonObject }["sites"]!!.let { it as kotlinx.serialization.json.JsonArray }
        val by = list.associate { (it as JsonObject)["site"]!!.let { s -> (s as JsonPrimitive).content } to (it["signInHost"]) }
        assertEquals(JsonPrimitive(host), by[site])
        assertEquals(kotlinx.serialization.json.JsonNull, by[plain], "a site with no reader says null")
        assertFalse("SENTINEL" in client.get("/api/autofetch").bodyAsText())
    }

    // ---- the screen ----

    @Test
    fun `the hint offers no Cookie header and names the sign-in host when the site names one - and is unchanged when it does not`() {
        val named = afSessionPaste(AfSessionDraft("i1", site, signInHost = host), investigateAgain = true)
        assertTrue("A copied Cookie header cannot carry $host's sign-in" in named, named)
        assertFalse("copy the Cookie header" in named)
        assertFalse("name=value; name=value" in named)
        assertTrue("# Netscape HTTP Cookie File …" in named)
        val plainHtml = afSessionPaste(AfSessionDraft("i1", plain), investigateAgain = true)
        assertTrue("copy the Cookie header" in plainHtml && "name=value; name=value" in plainHtml)
        assertFalse("cannot carry" in plainHtml)
    }
}
