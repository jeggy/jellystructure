package dev.jellystructure.autofetch

import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-8876 (DEB-8850, FR-17.6, FR-17.10) — what is scrubbed of what returns to the model: the session's cookie values, the header values a script run made
 * from them, tokens and e-mail addresses. Stand-in values only.
 */
class SessionScrubTest {
    private val cookie = "SENTINEL-cookie-Zk3Pq9xW7mTv"
    private val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJzZW50aW5lbCJ9.c2lnbmF0dXJl"
    private val mail = "sentinel.viewer@example.invalid"

    @Test
    fun `a session value a token and an e-mail address are each replaced`() {
        val s = SessionSecrets().also { it.add(cookie) }
        val out = s.scrub("cookie=$cookie token=$jwt mail=$mail and a plain 10.0.0.1 line")
        assertFalse(cookie in out); assertFalse(jwt in out); assertFalse(mail in out)
        assertTrue("[session value removed]" in out && "[token removed]" in out && "[e-mail removed]" in out, out)
        assertTrue("a plain 10.0.0.1 line" in out)
    }

    @Test
    fun `a value too short to tell from words is left alone and the percent-decoded form is known too`() {
        val s = SessionSecrets()
        s.add("1"); s.add("true"); s.add("ab%3Dcdefgh%2Bijkl")
        assertEquals("1 true here", s.scrub("1 true here"))
        assertEquals("[session value removed]", s.scrub("ab=cdefgh+ijkl"), "the decoded form of a cookie the script sent decoded")
        assertEquals("[session value removed]", s.scrub("ab%3Dcdefgh%2Bijkl"))
    }

    @Test
    fun `scrubValues keeps the page's own tokens and addresses which the model needs from a page it fetched`() {
        val s = SessionSecrets().also { it.add(cookie) }
        val page = "anonymous token $jwt, write to $mail, and $cookie"
        assertEquals("anonymous token $jwt, write to $mail, and [session value removed]", s.scrubValues(page))
    }

    @Test
    fun `a stored session is read for its values and nothing else`() {
        val s = SessionSecrets()
        s.addSession("# Netscape HTTP Cookie File\n.example.fo\tTRUE\t/\tTRUE\t0\tsid\t$cookie\n.example.fo\tTRUE\t/\tFALSE\t0\tlang\tfo\n")
        assertEquals(listOf(cookie), s.all(), "the cookie's name and the short value `fo` are not secrets")
    }

    @Test
    fun `the headers a session run produced are read and the plain ones are not`() {
        val found = ArrayList<String>()
        SessionHeaders.capture(
            listOf(
                "Authorization" to "Bearer abcdefghijklmnopqrstuvwxyz0123",
                "Cookie" to "sid=$cookie; lang=fo",
                "X-Signed" to "0123456789abcdef0123456789abcdef",
                "X-Short" to "tiny",
                "Accept" to "text/html,application/json;q=0.9,*/*;q=0.8,application/x-something-long",
                "Referer" to "https://varpid.example.fo/sendingar/royndin/1/with/a/long/path",
                "Sec-Fetch-Site" to "same-origin-with-a-long-enough-value-here",
            ),
        ) { found += it }
        assertEquals(listOf("abcdefghijklmnopqrstuvwxyz0123", cookie, "fo", "0123456789abcdef0123456789abcdef"), found)
    }

    // ---- the proxy reads a session run's headers, and only while one runs ----

    private fun proxy(upstream: SandboxUpstream = SandboxUpstream { _, deliver -> deliver(UpstreamHead(200, emptyList()), ByteReadChannel("ok".encodeToByteArray())) }) =
        SandboxProxy({ listOf("93.184.216.34") }, upstream)

    private fun access(h: Harness, found: MutableList<String>) = SandboxAccess(h.lanes, false, { true }, {}, onSecret = { found += it })

    private fun request(proxy: SandboxProxy, vararg headers: Pair<String, String>) = runBlocking {
        proxy.serve(ProxyRequest("GET", "https://api.example.fo/token", headers.toList(), null)) { _, _, body -> body?.cancel(null) }
    }

    @Test
    fun `the proxy tells the scrub a header value only while a script runs with the session`() {
        val h = Harness()
        try {
            val found = ArrayList<String>()
            val p = proxy()
            p.open(access(h, found))
            request(p, "Authorization" to "Bearer abcdefghijklmnopqrstuvwxyz0123")
            assertTrue(found.isEmpty(), "the model's own anonymous requests are not secrets")
            p.capture(true)
            request(p, "Authorization" to "Bearer abcdefghijklmnopqrstuvwxyz0123")
            assertEquals(listOf("abcdefghijklmnopqrstuvwxyz0123"), found)
            p.capture(false)
            request(p, "Authorization" to "Bearer zzzzzzzzzzzzzzzzzzzzzzzzzzzz")
            assertEquals(1, found.size)
        } finally { h.close() }
    }

    @Test
    fun `a run borrows the proxy only while it is free and gives it back`() {
        val h = Harness()
        try {
            val p = proxy()
            val a = access(h, ArrayList()); val b = access(h, ArrayList())
            assertTrue(p.lend(a))
            assertFalse(p.lend(b), "an investigation, or another run, holds it")
            p.release(b)
            assertFalse(p.lend(b), "releasing what is not yours changes nothing")
            p.release(a)
            assertTrue(p.lend(b))
        } finally { h.close() }
    }
}
