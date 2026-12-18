package dev.jellystructure.autofetch

/**
 * DEB-8874 (DEB-8850, FR-17.1, FR-17.3) — what the sandbox's outbound proxy refuses before it connects anywhere: an address that is not the
 * public internet, and a name that is not a name. Pure functions, so the reach tests read them without a socket.
 */
object SandboxAddress {
    /** Whether [ip] (a literal, v4 or v6) is somewhere a sandbox must never reach. An unparseable literal is refused. */
    fun refused(ip: String): Boolean {
        val bytes = parse(ip) ?: return true
        return if (bytes.size == 4) refusedV4(bytes) else refusedV6(bytes)
    }

    private fun refusedV4(b: IntArray): Boolean {
        val a = b[0]; val c = b[1]
        return when {
            a == 0 || a == 10 || a == 127 -> true                       // this network, private, loopback
            a == 100 && c in 64..127 -> true                            // carrier-grade NAT, 100.64.0.0/10
            a == 169 && c == 254 -> true                                // link-local, and the cloud metadata address
            a == 172 && c in 16..31 -> true                             // private, 172.16.0.0/12 (and Docker's default pools)
            a == 192 && c == 168 -> true                                // private
            a == 192 && c == 0 && b[2] == 0 -> true                     // IETF protocol assignments
            a == 192 && c == 0 && b[2] == 2 -> true                     // documentation
            a == 198 && (c == 18 || c == 19) -> true                    // benchmarking
            a == 198 && c == 51 && b[2] == 100 -> true                  // documentation
            a == 203 && c == 0 && b[2] == 113 -> true                   // documentation
            a >= 224 -> true                                            // multicast, reserved, broadcast
            else -> false
        }
    }

    private fun refusedV6(b: IntArray): Boolean {
        if (b.all { it == 0 }) return true                              // ::
        if (b.take(15).all { it == 0 } && b[15] == 1) return true       // ::1
        if (b.take(10).all { it == 0 } && b[10] == 0xff && b[11] == 0xff) return refusedV4(intArrayOf(b[12], b[13], b[14], b[15])) // ::ffff:a.b.c.d
        if (b.take(12).all { it == 0 }) return true                     // ::a.b.c.d, the deprecated v4-compatible form
        // 64:ff9b::/96 (NAT64) carries a v4 address in its last four bytes; judge that one.
        if (b[0] == 0x00 && b[1] == 0x64 && b[2] == 0xff && b[3] == 0x9b && b.slice(4..11).all { it == 0 }) return refusedV4(intArrayOf(b[12], b[13], b[14], b[15]))
        if ((b[0] and 0xfe) == 0xfc) return true                        // fc00::/7, unique local
        if (b[0] == 0xfe && (b[1] and 0xc0) == 0x80) return true        // fe80::/10, link-local
        if (b[0] == 0xfe && (b[1] and 0xc0) == 0xc0) return true        // fec0::/10, site-local (deprecated)
        if (b[0] == 0xff) return true                                   // ff00::/8, multicast
        if (b[0] == 0x20 && b[1] == 0x01 && b[2] == 0x0d && b[3] == 0xb8) return true // 2001:db8::/32, documentation
        if (b[0] == 0x20 && b[1] == 0x02) return refusedV4(intArrayOf(b[2], b[3], b[4], b[5])) // 6to4 embeds a v4 address after 2002:
        return false
    }

    /** [ip] as 4 or 16 bytes (as ints, 0..255); null when it is neither a dotted quad nor an IPv6 literal. */
    internal fun parse(ip: String): IntArray? {
        val s = ip.trim().removePrefix("[").removeSuffix("]").substringBefore('%')
        return if (s.contains(':')) parseV6(s) else parseV4(s)
    }

    private fun parseV4(s: String): IntArray? {
        val parts = s.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0..3) {
            val p = parts[i]
            if (p.isEmpty() || p.length > 3 || !p.all { it in '0'..'9' }) return null
            val v = p.toInt()
            if (v > 255) return null
            out[i] = v
        }
        return out
    }

    private fun parseV6(s: String): IntArray? {
        if (s.count { it == ':' } < 2) return null
        val dbl = s.indexOf("::")
        if (dbl >= 0 && s.indexOf("::", dbl + 1) >= 0) return null
        fun groups(part: String): List<Int>? {
            if (part.isEmpty()) return emptyList()
            val out = ArrayList<Int>()
            val items = part.split(':')
            for ((i, g) in items.withIndex()) {
                if (i == items.lastIndex && g.contains('.')) {
                    val v4 = parseV4(g) ?: return null
                    out += (v4[0] shl 8) or v4[1]; out += (v4[2] shl 8) or v4[3]
                } else {
                    if (g.isEmpty() || g.length > 4 || !g.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
                    out += g.toInt(16)
                }
            }
            return out
        }
        val words: List<Int> = if (dbl < 0) {
            groups(s)?.takeIf { it.size == 8 } ?: return null
        } else {
            val head = groups(s.substring(0, dbl)) ?: return null
            val tail = groups(s.substring(dbl + 2)) ?: return null
            if (head.size + tail.size > 7) return null
            head + List(8 - head.size - tail.size) { 0 } + tail
        }
        val out = IntArray(16)
        for (i in 0..7) { out[2 * i] = words[i] shr 8; out[2 * i + 1] = words[i] and 0xff }
        return out
    }
}

object SandboxHosts {
    /** Package registries and release downloads the sandbox may install from (FR-17.3). They are not requests to the site, so no lane and no cap. */
    val REGISTRIES: Set<String> = setOf(
        "pypi.org", "files.pythonhosted.org",
        "registry.npmjs.org",
        "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com",
    )

    fun isRegistry(host: String): Boolean = host.lowercase().trimEnd('.') in REGISTRIES
}

/** What the proxy does with one request, decided before anything is requested. */
sealed class ProxyVerdict {
    /** A registry or release download: served with no lane and no count. */
    data object Registry : ProxyVerdict()
    /** A request to [host], paced on the lane of [site]. */
    data class Lane(val host: String, val site: String) : ProxyVerdict()
    data class Refuse(val status: Int, val reason: String) : ProxyVerdict()
}

object SandboxProxyPolicy {
    /** The methods a script may use. `CONNECT` is deliberately not one: a tunnel hides the requests the lane has to see. */
    val METHODS = setOf("GET", "HEAD", "POST")

    fun decide(method: String, url: String): ProxyVerdict {
        if (method.uppercase() == "CONNECT") return ProxyVerdict.Refuse(405, "CONNECT is not allowed: send the request itself, as an absolute http(s) address, to the proxy")
        if (method.uppercase() !in METHODS) return ProxyVerdict.Refuse(405, "$method is not allowed here; only GET, HEAD and POST")
        val host = Urls.host(url) ?: return ProxyVerdict.Refuse(400, "That is not an http or https address")
        if (SandboxHosts.isRegistry(host)) return ProxyVerdict.Registry
        if (!Urls.publicName(host)) return ProxyVerdict.Refuse(403, "$host is not a public host name")
        val site = Urls.siteOf(url) ?: return ProxyVerdict.Refuse(400, "That is not an http or https address")
        return ProxyVerdict.Lane(host, site)
    }
}

/**
 * DEB-8874 (FR-17.10) — what the sandbox printed, before it goes to the model: a token-shaped string and an e-mail address are replaced. A token is three
 * base64url parts joined by dots whose first part opens like a JSON header (`eyJ`), so a host name of three long labels is left alone. The session's own
 * cookie values are scrubbed too once a script runs with the session (FR-17.6); until then the sandbox holds none.
 */
object SandboxScrub {
    private val TOKEN = Regex("""\beyJ[A-Za-z0-9_-]{4,}\.[A-Za-z0-9_-]{4,}\.[A-Za-z0-9_-]*""")
    private val DOMAIN = Regex("""^[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}""")
    private fun local(c: Char) = c.isLetterOrDigit() && c.code < 128 || c == '.' || c == '_' || c == '%' || c == '+' || c == '-'

    /**
     * DEB-8875 — every e-mail address replaced, found from each `@` outward. A single regex that starts at every word character is quadratic on a 30 kB run of
     * them (a base64 blob), which is what a script's output can be; this reads each `@` once, with a domain looked at 255 characters at most.
     */
    private fun emails(text: String): String {
        if ('@' !in text) return text
        val out = StringBuilder()
        var copied = 0
        var from = 0
        while (true) {
            val at = text.indexOf('@', from)
            if (at < 0) break
            var start = at
            while (start > copied && local(text[start - 1])) start--
            val m = if (start < at) DOMAIN.find(text.substring(at + 1, minOf(text.length, at + 256))) else null
            if (m == null) { from = at + 1; continue }
            out.append(text, copied, start).append("[e-mail removed]")
            copied = at + 1 + m.value.length
            from = copied
        }
        return out.append(text, copied, text.length).toString()
    }

    /** DEB-8876 (FR-17.6) — a session value shorter than this cannot be told from the words around it (`1`, `true`), so it is not looked for. */
    const val MIN_SECRET = 6

    /** [secrets] are the session's own values: every cookie value, and each 24-character header value a script run produced from it. They go first, whole. */
    fun scrub(text: String, secrets: Collection<String> = emptyList()): String {
        var t = text
        for (s in secrets.filter { it.length >= MIN_SECRET }.sortedByDescending { it.length }) if (t.contains(s)) t = t.replace(s, "[session value removed]")
        return emails(t.replace(TOKEN, "[token removed]"))
    }

    /** Only the session's values, nothing else: for text that the model reads whole (a page it fetched) and that must keep its tokens and addresses. */
    fun scrubValues(text: String, secrets: Collection<String>): String {
        var t = text
        for (s in secrets.filter { it.length >= MIN_SECRET }.sortedByDescending { it.length }) if (t.contains(s)) t = t.replace(s, "[session value removed]")
        return t
    }
}

/**
 * DEB-8876 (FR-17.6) — what must never reach the model for one investigation or one run: the stored session's cookie values, and the 24-character header
 * values a script run produced from it (the proxy records those). A value is kept in two forms, as stored and percent-decoded. Safe to add to from the
 * proxy's socket handler while the investigation reads it.
 */
class SessionSecrets {
    private val values = kotlin.concurrent.AtomicReference<List<String>>(emptyList())

    fun all(): List<String> = values.value

    fun add(value: String) {
        val v = value.trim().trim('"')
        if (v.length < SandboxScrub.MIN_SECRET) return
        while (true) {
            val cur = values.value
            val add = listOf(v, percentDecoded(v)).filter { it.length >= SandboxScrub.MIN_SECRET && it !in cur }.distinct()
            if (add.isEmpty() || values.compareAndSet(cur, cur + add)) return
        }
    }

    fun addAll(vs: Collection<String>) = vs.forEach { add(it) }

    /** Everything the stored session holds: each cookie's value. */
    fun addSession(cookiesTxt: String) = SiteSessions.fromStored(cookiesTxt).forEach { add(it.value) }

    fun scrub(text: String): String = SandboxScrub.scrub(text, all())
    fun scrubValues(text: String): String = SandboxScrub.scrubValues(text, all())

    private fun percentDecoded(v: String): String {
        if ('%' !in v) return v
        val out = StringBuilder()
        var i = 0
        while (i < v.length) {
            val h = if (v[i] == '%' && i + 2 < v.length) v.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (h != null) { out.append(h.toChar()); i += 3 } else { out.append(v[i]); i++ }
        }
        return out.toString()
    }
}
