package dev.jellystructure.autofetch

import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.runBlocking
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-8874 (DEB-8850, FR-17.3; acceptance 28, *Sandbox reach* and *Pacing holds*) — the proxy's rules, on a clock the test advances. */
class SandboxProxyTest {
    private class MemStore : SiteStore {
        val rows = HashMap<String, SiteState>()
        override fun get(site: String) = rows[site] ?: SiteState(site)
        override fun put(state: SiteState) { rows[state.site] = state }
    }

    /** The lane's own transport: robots.txt, and nothing else is asked of it. */
    private class RobotsOnly(val robots: String) : Transport {
        override suspend fun get(url: String) = if (url.endsWith("/robots.txt")) HttpReply(200, emptyMap(), robots) else HttpReply(404, emptyMap(), "")
    }

    private class Got(val status: Int, val headers: List<Pair<String, String>>, val body: String) {
        fun header(n: String) = headers.firstOrNull { it.first.equals(n, true) }?.second
    }

    private class ProxyHarness(robots: String = "User-agent: *\nDisallow: /private\n") {
        val clock = FakeClock()
        val store = MemStore()
        val lanes = SiteLanes(store, RobotsOnly(robots), clock)
        val upstreamCalls = ArrayList<Pair<ProxyRequest, Long>>()
        var answer: (ProxyRequest) -> Triple<Int, List<Pair<String, String>>, String> = { Triple(200, listOf("Content-Type" to "text/plain"), "ok") }
        var resolved: (String) -> List<String> = { listOf("93.184.216.34") }
        val seen = LinkedHashSet<String>()
        var used = 0
        var cap = Investigator.MAX_TOOL_REQUESTS
        val proxy = SandboxProxy({ h -> resolved(h) }, { req, deliver ->
            upstreamCalls += req to clock.ms
            val (status, headers, body) = answer(req)
            deliver(UpstreamHead(status, headers), ByteReadChannel(body.encodeToByteArray()))
        })

        fun open() = proxy.open(SandboxAccess(lanes, false, { if (used >= cap) false else { used++; true } }, { seen += it }))

        fun call(url: String, method: String = "GET", headers: List<Pair<String, String>> = emptyList(), body: ByteArray? = null): Got = runBlocking {
            var got: Got? = null
            proxy.serve(ProxyRequest(method, url, headers, body)) { status, h, b -> got = Got(status, h, b?.readRemaining()?.readByteArray()?.decodeToString().orEmpty()) }
            got!!
        }
    }

    @Test
    fun `an address that is not the public internet is refused`() {
        val refused = listOf(
            "10.0.0.1", "10.255.255.255", "172.16.0.1", "172.31.255.254", "172.28.0.1", "192.168.0.1", "192.168.1.250", "100.64.0.1", "100.127.255.255",
            "127.0.0.1", "169.254.169.254", "0.0.0.0", "224.0.0.1", "255.255.255.255", "198.18.0.1",
            "::1", "::", "fe80::1", "fc00::1", "fd12:3456::1", "ff02::1", "::ffff:10.0.0.1", "::ffff:192.168.0.1", "::ffff:7f00:1", "64:ff9b::a00:1", "2002:c0a8:0101::1", "2001:db8::1", "not an address", "1.2.3", "300.1.1.1",
        )
        for (ip in refused) assertTrue(SandboxAddress.refused(ip), "$ip should be refused")
        val allowed = listOf("93.184.216.34", "8.8.8.8", "172.15.0.1", "172.32.0.1", "100.63.0.1", "100.128.0.1", "2606:4700::1111", "2a00:1450:4001::200e", "::ffff:8.8.8.8")
        for (ip in allowed) assertFalse(SandboxAddress.refused(ip), "$ip should be reachable")
    }

    @Test
    fun `the policy refuses a tunnel a method it does not know and a name that is not public`() {
        assertEquals(405, (SandboxProxyPolicy.decide("CONNECT", "example.org:443") as ProxyVerdict.Refuse).status)
        assertEquals(405, (SandboxProxyPolicy.decide("DELETE", "https://example.org/x") as ProxyVerdict.Refuse).status)
        for (u in listOf("http://10.0.0.1/", "http://localhost/", "http://jellyfin/", "http://nas.lan/", "http://backend:9505/api/health", "ftp://example.org/x")) {
            assertTrue(SandboxProxyPolicy.decide("GET", u) is ProxyVerdict.Refuse, u)
        }
        assertEquals(ProxyVerdict.Registry, SandboxProxyPolicy.decide("GET", "https://pypi.org/simple/requests/"))
        assertEquals(ProxyVerdict.Registry, SandboxProxyPolicy.decide("GET", "https://objects.githubusercontent.com/x"))
        assertEquals(ProxyVerdict.Lane("api.varpid.example.fo", "api.varpid.example.fo"), SandboxProxyPolicy.decide("GET", "https://api.varpid.example.fo/x"))
    }

    @Test
    fun `a name that resolves to the server the house network or Jellyfin is refused and nothing is requested`() {
        val h = ProxyHarness(); h.open()
        for (ip in listOf("10.20.30.40", "172.28.0.3", "192.168.0.1", "100.64.1.1", "169.254.1.1", "127.0.0.1", "fd00::5")) {
            h.resolved = { listOf(ip) }
            val got = h.call("https://www.varpid.example.fo/x")
            assertEquals(403, got.status, ip)
        }
        // One public record and one private record: refused whole, so a rebinding name cannot win by being listed first.
        h.resolved = { listOf("93.184.216.34", "10.0.0.2") }
        assertEquals(403, h.call("https://www.varpid.example.fo/x").status)
        h.resolved = { emptyList() }
        assertEquals(403, h.call("https://www.varpid.example.fo/x").status)
        assertTrue(h.upstreamCalls.isEmpty())
        assertEquals(0, h.used, "a refused request is not a read")
    }

    @Test
    fun `a registry is refused the private addresses too`() {
        val h = ProxyHarness(); h.open()
        h.resolved = { listOf("10.0.0.9") }
        assertEquals(403, h.call("https://pypi.org/simple/x/").status)
        assertTrue(h.upstreamCalls.isEmpty())
    }

    @Test
    fun `a script that asks for fifty pages gets them at the lanes pace up to the cap and no faster`() {
        val h = ProxyHarness(); h.open()
        val results = (1..50).map { h.call("https://www.varpid.example.fo/sendingar/page$it") }
        val served = results.count { it.status == 200 }
        assertEquals(Investigator.MAX_TOOL_REQUESTS, served)
        assertTrue(results.drop(served).all { it.status == 429 }, "the rest are told the budget is spent")
        val times = h.upstreamCalls.map { it.second }
        assertEquals(Investigator.MAX_TOOL_REQUESTS, times.size)
        assertTrue(times.zipWithNext().all { (a, b) -> b - a >= 10_000 }, "never closer than 10 s: $times")
    }

    @Test
    fun `a registry download is not a request to the site so it takes no lane time and no budget`() {
        val h = ProxyHarness(); h.open()
        h.cap = 0
        repeat(5) { assertEquals(200, h.call("https://files.pythonhosted.org/packages/x$it.whl").status) }
        assertEquals(0, h.clock.ms)
        assertEquals(5, h.upstreamCalls.size)
    }

    @Test
    fun `every host reached is recorded for the recipe and each site is paced on its own lane`() {
        val h = ProxyHarness(); h.open()
        h.call("https://www.varpid.example.fo/a")
        h.call("https://api.media.example.dk/token")
        assertEquals(listOf("www.varpid.example.fo", "api.media.example.dk"), h.seen.toList())
        // Two sites, two lanes: the second site's first request waits only for its own robots.txt, not for the first site's gap.
        assertTrue(h.upstreamCalls[1].second - h.upstreamCalls[0].second < 20_000)
    }

    @Test
    fun `robots txt binds a script too`() {
        val h = ProxyHarness(); h.open()
        val got = h.call("https://www.varpid.example.fo/private/x")
        assertEquals(403, got.status)
        assertTrue(got.body.contains("robots.txt"), got.body)
        assertTrue(h.upstreamCalls.isEmpty())
    }

    @Test
    fun `a 429 from the site slows the lane and the next request is refused until the back-off ends`() {
        val h = ProxyHarness(); h.open()
        h.answer = { Triple(429, listOf("Retry-After" to "120"), "slow down") }
        val first = h.call("https://www.varpid.example.fo/a")
        assertEquals(429, first.status)
        assertTrue(first.body.startsWith("The site asked us to slow down"), first.body)
        val calls = h.upstreamCalls.size
        assertEquals(429, h.call("https://www.varpid.example.fo/b").status)
        assertEquals(calls, h.upstreamCalls.size, "nothing was requested during the back-off")
    }

    @Test
    fun `a redirect goes back to the program which asks again through the proxy`() {
        val h = ProxyHarness(); h.open()
        h.answer = { Triple(302, listOf("Location" to "http://10.0.0.1/admin"), "") }
        val got = h.call("https://www.varpid.example.fo/a")
        assertEquals(302, got.status)
        assertEquals("http://10.0.0.1/admin", got.header("Location"))
        assertEquals(1, h.upstreamCalls.size, "the proxy did not follow it")
        // The program's next request is the one that is checked.
        assertEquals(403, h.call("http://10.0.0.1/admin").status)
        assertEquals(1, h.upstreamCalls.size)
    }

    @Test
    fun `no investigation no request`() {
        val h = ProxyHarness()
        assertEquals(403, h.call("https://www.varpid.example.fo/a").status)
        h.open(); assertEquals(200, h.call("https://www.varpid.example.fo/a").status)
        h.proxy.open(null)
        assertEquals(403, h.call("https://www.varpid.example.fo/a").status)
    }

    @Test
    fun `the request leaves with our User-Agent and the hops own headers stay behind`() {
        val h = ProxyHarness(); h.open()
        h.call(
            "https://www.varpid.example.fo/a", "POST",
            listOf("User-Agent" to "Mozilla/5.0 Chrome", "Host" to "backend:9505", "Proxy-Authorization" to "x", "Connection" to "keep-alive", "Cookie" to "a=b", "Content-Type" to "application/json", "Content-Length" to "2"),
            "{}".encodeToByteArray(),
        )
        val sent = h.upstreamCalls.single().first
        assertEquals(listOf(FetchIdentity.userAgent()), sent.headers.filter { it.first.equals("User-Agent", true) }.map { it.second })
        assertNull(sent.headers.firstOrNull { it.first.equals("Host", true) })
        assertNull(sent.headers.firstOrNull { it.first.equals("Proxy-Authorization", true) })
        assertEquals("a=b", sent.headers.first { it.first == "Cookie" }.second)
        assertEquals("{}", sent.body!!.decodeToString())
    }

    @Test
    fun `a CONNECT is refused whatever it names`() {
        val h = ProxyHarness(); h.open()
        assertEquals(405, h.call("example.org:443", "CONNECT").status)
        assertTrue(h.upstreamCalls.isEmpty())
    }
}
