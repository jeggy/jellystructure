package dev.jellystructure.autofetch

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.TimeSource

/**
 * DEB-2476 (DEB-2474, FR-2) — one lane per site. Every fetcher pointed at a site shares it: page and listing requests are
 * paced (10 s, or the site's `Crawl-delay`), downloads run one at a time with 60 s between two episodes, `robots.txt` is
 * read for a general crawler, a `429`/`503` slows the lane, and a real block **stops** it until the admin presses *Resume
 * site*. The pacing numbers are constants, not settings (FR-13): a household that wants to fetch faster than a site
 * allows is not a case to support.
 */
object LaneRules {
    const val PAGE_INTERVAL_SEC = 10L
    const val EPISODE_GAP_SEC = 60L
    const val ROBOTS_TTL_SEC = 24 * 3600L
    const val MAX_PER_RUN = 20
    const val RUN_FLOOR_SEC = 6 * 3600L
    val BACKOFF_SEC = longArrayOf(3600L, 4 * 3600L, 24 * 3600L)
    const val STOP_AFTER_429S_PER_DAY = 3
    const val MAX_BODY_BYTES = 5_000_000
}

/** Time for the lane, so a test advances it instead of waiting. */
interface LaneClock {
    fun nowSec(): Long
    /** A monotonic reading in milliseconds. */
    fun monoMs(): Long
    suspend fun sleepMs(ms: Long)
}

object SystemLaneClock : LaneClock {
    private val origin = TimeSource.Monotonic.markNow()
    override fun nowSec(): Long = dev.jellystructure.nowEpochSec()
    override fun monoMs(): Long = origin.elapsedNow().inWholeMilliseconds
    override suspend fun sleepMs(ms: Long) = delay(ms)
}

/** A site's persistent state (the `autofetch_site` row). */
data class SiteState(
    val site: String,
    val stoppedReason: String? = null,
    val stoppedAt: Long? = null,
    val robotsText: String? = null,
    val robotsFetchedAt: Long? = null,
    val backoffUntil: Long? = null,
    val backoffLevel: Int = 0,
    val rateLimitedDay: String? = null,
    val rateLimitedCount: Int = 0,
    /** True once any request to this site has been answered `2xx` (FR-2.5: a `401`/`403` on a URL that worked). */
    val everOk: Boolean = false,
) {
    val stopped: Boolean get() = stoppedReason != null
}

interface SiteStore {
    fun get(site: String): SiteState
    fun put(state: SiteState)
}

/**
 * A reply the lane can judge. [body] is text; a binary answer is never read through the lane. [finalUrl] is where the answer
 * came from after any redirects (FR-2.7); null when the transport did not follow one, which means the requested URL.
 */
data class HttpReply(val status: Int, val headers: Map<String, String>, val body: String, val finalUrl: String? = null)

fun interface Transport {
    suspend fun get(url: String): HttpReply

    /**
     * DEB-3613 (FR-3.6) — as [get], with the admin's session: [cookieFor] gives the `Cookie:` header for a URL, or null. A transport that follows a
     * redirect asks it again for each hop and sends the header only where it answers, so a session never follows a redirect to a host the recipe does
     * not record. A transport without sessions sends none.
     */
    suspend fun get(url: String, cookieFor: (String) -> String?): HttpReply = get(url)
}

/** What a page request is expected to answer: a challenge page is an HTML answer where something else was expected. */
enum class Expect { HTML, JSON, MANIFEST, ANY }

/** [SiteLane.pacedProgram]'s answer: the lane refused, or the program ran and this is what it gave. */
sealed class Gated<out T> {
    data class Refused(val outcome: LaneOutcome) : Gated<Nothing>()
    data class Through<T>(val value: T) : Gated<T>()
}

/** FR-10.4 (DEB-3569) — where the HTTP client's own message starts in a [LaneOutcome.Failed] reason: the bug report leaves everything after it out. */
const val REQUEST_FAILED_LEAD = "the request failed: "

sealed class LaneOutcome {
    data class Ok(val reply: HttpReply) : LaneOutcome()
    /** The site is stopped (FR-2.5): nothing was requested. */
    data class Stopped(val reason: String) : LaneOutcome()
    /** A `429`/`503` slowed the lane (FR-2.4): nothing more until [untilSec]. */
    data class BackOff(val untilSec: Long, val reason: String) : LaneOutcome()
    /** `robots.txt` forbids the path: never requested (FR-2.2). */
    data class Forbidden(val reason: String) : LaneOutcome()
    /** Any other failure: the request was made and refused or did not answer. The lane carries on. */
    data class Failed(
        val reason: String, val status: Int? = null, val needsLogin: Boolean = false,
        /** DEB-9474 (FR-17.13) — a script part of the recipe failed: what it wrote to stderr, scrubbed, last 4 kB (empty when it wrote none). The model reads it; the screen never does. */
        val scriptStderr: String? = null,
    ) : LaneOutcome()

    /** DEB-3839 (FR-3.6) — the read was refused for want of a sign-in: a `401`/`403`, or yt-dlp saying it needs a login or cookies. */
    val refusedForSignIn: Boolean get() = this is Failed && (status == 401 || status == 403 || needsLogin)

    /** DEB-8876 (FR-17.7) — an anonymous read the site answered with a `4xx` (a `429` is a [BackOff], not this): what a sign-in wall looks like from outside. */
    val refusedWithClientError: Boolean get() = this is Failed && status != null && status in 400..499
}

/** `robots.txt` for a general crawler (FR-2.2): the `User-agent: *` group only. A rule naming only AI agents does not bind. */
class Robots private constructor(private val rules: List<Pair<Boolean, String>>, val crawlDelaySec: Long?) {
    fun allows(path: String): Boolean {
        var best: Pair<Boolean, String>? = null
        for (r in rules) {
            if (r.second.isEmpty()) continue
            if (matches(r.second, path) && (best == null || r.second.length > best.second.length ||
                    (r.second.length == best.second.length && r.first))) best = r
        }
        return best?.first ?: true
    }

    private fun matches(pattern: String, path: String): Boolean {
        val anchored = pattern.endsWith("$")
        val p = if (anchored) pattern.dropLast(1) else pattern
        val parts = p.split('*')
        if (!path.startsWith(parts[0])) return false
        var pos = parts[0].length
        for (i in 1 until parts.size) {
            val part = parts[i]
            if (i == parts.size - 1 && anchored) return part.isEmpty() || (path.length - part.length >= pos && path.endsWith(part))
            val at = path.indexOf(part, pos)
            if (at < 0) return false
            pos = at + part.length
        }
        return !anchored || pos == path.length
    }

    companion object {
        val ALLOW_ALL = Robots(emptyList(), null)

        fun parse(text: String): Robots {
            var inStar = false
            var seenAgentLine = false
            val rules = ArrayList<Pair<Boolean, String>>()
            var delay: Long? = null
            var groupHasStar = false
            for (raw in text.lineSequence()) {
                val line = raw.substringBefore('#').trim()
                if (line.isEmpty()) continue
                val k = line.substringBefore(':', "").trim().lowercase()
                val v = line.substringAfter(':', "").trim()
                when (k) {
                    "user-agent" -> {
                        // A new group starts after a rule line; consecutive agent lines share one group.
                        if (!seenAgentLine) { inStar = false; groupHasStar = false }
                        seenAgentLine = true
                        if (v == "*") { inStar = true; groupHasStar = true }
                    }
                    "allow", "disallow" -> { seenAgentLine = false; if (inStar) rules += (k == "allow") to v }
                    "crawl-delay" -> { seenAgentLine = false; if (inStar) delay = v.toDoubleOrNull()?.let { kotlin.math.ceil(it).toLong() } }
                    else -> seenAgentLine = false
                }
            }
            return Robots(rules, delay)
        }
    }
}

/** What every view of one site's lane shares: the two gates and the clock readings that pace them (FR-2.3). */
internal class LaneGates {
    val pageGate = Mutex()
    val downloadGate = Mutex()
    var lastPageAtMs: Long? = null
    var lastDownloadEndMs: Long? = null
}

class SiteLane private constructor(
    val site: String,
    private val store: SiteStore,
    private val transport: Transport,
    private val clock: LaneClock,
    private val gates: LaneGates,
    /** DEB-3592 (FR-2.8) — this view is a fetcher that ignores `robots.txt`'s Disallow rules. Pacing, `Crawl-delay`, back-off and the stop on a block are the lane's, whatever this says. */
    val ignoreRobots: Boolean,
    private val sessions: SessionStore?,
    /** DEB-3613 (FR-3.6) — this view is the engine's own: it sends the site's session to the hosts the recipe records. The model's view never does. */
    val signedIn: Boolean,
    /**
     * DEB-3613 (FR-3.6) — this view is a recipe's proof. A `401`/`403` it gets when it sent no session is the finding that the site plays only to a signed-in
     * viewer, so it does not stop the site (FR-2.5): the caller reads the status and ends the investigation as *Needs a sign-in*.
     */
    val proving: Boolean,
) {
    constructor(site: String, store: SiteStore, transport: Transport, clock: LaneClock = SystemLaneClock, sessions: SessionStore? = null) :
        this(site, store, transport, clock, LaneGates(), false, sessions, false, false)

    private val pageGate get() = gates.pageGate
    private val downloadGate get() = gates.downloadGate
    private var lastPageAtMs: Long?
        get() = gates.lastPageAtMs
        set(v) { gates.lastPageAtMs = v }
    private var lastDownloadEndMs: Long?
        get() = gates.lastDownloadEndMs
        set(v) { gates.lastDownloadEndMs = v }

    /** The same lane, seen by a fetcher whose tick is [ignore] (FR-2.8): one site, one set of gates, one stop. */
    fun forFetcher(ignore: Boolean, signedIn: Boolean = this.signedIn, proving: Boolean = this.proving): SiteLane =
        if (ignore == ignoreRobots && signedIn == this.signedIn && proving == this.proving) this else SiteLane(site, store, transport, clock, gates, ignore, sessions, signedIn, proving)

    /** The site's stored cookies as a jar, when this view is signed in and a session is stored. */
    private fun jar(): SessionJar? {
        if (!signedIn) return null
        val stored = sessions?.session(site) ?: return null
        return SessionJar(SiteSessions.fromStored(stored.cookiesTxt)) { clock.nowSec() }
    }

    /** The hosts a session may go to: the ones the recipe records, and the site itself (FR-2.7). */
    private fun sessionHosts(hosts: Set<String>): Set<String> = hosts + site + "www.$site"

    /**
     * DEB-3613 (FR-3.6) — the `cookies.txt` for a program that makes its own requests (yt-dlp), holding only the cookies that match a host in [hosts];
     * null when this view is not signed in, no session is stored, or none matches. The caller writes it for one call and removes it.
     */
    fun cookiesFile(hosts: Set<String>): String? = jar()?.fileFor(sessionHosts(hosts))

    /** ffmpeg's `-cookies` value for the same hosts as [cookiesFile]; null when there is none. */
    fun ffmpegCookies(hosts: Set<String>): String? = jar()?.ffmpegFor(sessionHosts(hosts))

    /** DEB-9293 (FR-17.12) — in words, whether this view attaches the session to a read of [url], and why not. */
    private fun sessionNote(url: String, hosts: Set<String>): String {
        if (!signedIn) return "not attached (this view sends none)"
        val stored = sessions?.session(site) ?: return "not attached (no session is stored for $site)"
        return SessionJar(SiteSessions.fromStored(stored.cookiesTxt)) { clock.nowSec() }.describeFor(url, sessionHosts(hosts))
    }

    /** DEB-9293 (FR-17.12) — in words, whether a script run of this view is given the session for [hosts], and why not. */
    fun fileNote(hosts: Set<String>): String {
        if (!signedIn) return "no session placed (this view sends none)"
        val stored = sessions?.session(site) ?: return "no session placed (none is stored for $site)"
        return SessionJar(SiteSessions.fromStored(stored.cookiesTxt)) { clock.nowSec() }.describeFile(sessionHosts(hosts))
    }

    /** DEB-8876 (FR-17.6) — every cookie value of the stored session, whatever the view and whatever the host: what the scrub must know. Never printed, never answered. */
    fun sessionValues(): List<String> = sessions?.session(site)?.let { st -> SiteSessions.fromStored(st.cookiesTxt).map { it.value } }.orEmpty()

    /** Whether a session is stored for this site, whatever the view. The model is told only this (FR-5.2). */
    fun hasSession(): Boolean = sessions?.session(site) != null

    fun state(): SiteState = store.get(site)

    /** A stop is never retried automatically (FR-2.5); the admin's *Resume site* clears it, and the next request is the one probe. */
    fun resume() {
        store.put(store.get(site).copy(stoppedReason = null, stoppedAt = null, backoffUntil = null, backoffLevel = 0))
    }

    fun stop(reason: String) {
        val s = store.get(site)
        if (!s.stopped) store.put(s.copy(stoppedReason = reason, stoppedAt = clock.nowSec()))
    }

    /**
     * One page, listing or API request, in the lane. [listing] marks the recipe's listing (a `robots.txt` that newly forbids
     * it stops the site, FR-2.5); [expect] says what a good answer looks like.
     */
    suspend fun page(url: String, expect: Expect, listing: Boolean = false, player: Boolean = false, hosts: Set<String> = emptySet()): LaneOutcome {
        preflight()?.let { return it }
        // A manifest is a player's traffic and is not checked against robots.txt (FR-2.2), though it is still paced.
        if (player) return paced(Robots.ALLOW_ALL) { requestAndJudge(url, expect, hosts) }
        val robots = robotsFor(url, listing).let { it.refusal?.let { r -> return r }; it.robots!! }
        return paced(robots) { requestAndJudge(url, expect, hosts) }
    }

    private class RobotsCheck(val robots: Robots? = null, val refusal: LaneOutcome? = null)

    /** `robots.txt` for [url]'s site and whether it allows [url]'s path to a general crawler (FR-2.2); [listing] is the recipe's listing (FR-2.5). */
    private suspend fun robotsFor(url: String, listing: Boolean): RobotsCheck {
        val path = Urls.path(url)
        // FR-2.8 — robots.txt is still read (its Crawl-delay still paces), but its Disallow rules, and a file that cannot be read, refuse nothing.
        if (ignoreRobots) return RobotsCheck(robots(Urls.origin(url)) ?: Robots.ALLOW_ALL)
        val robots = robots(Urls.origin(url)) ?: return RobotsCheck(refusal = LaneOutcome.Failed("robots.txt could not be read, so nothing was requested"))
        if (!robots.allows(path)) {
            val s = store.get(site)
            if (listing && s.everOk) {
                val reason = "robots.txt now forbids the listing ($path)"
                stop(reason)
                return RobotsCheck(refusal = LaneOutcome.Stopped(reason))
            }
            return RobotsCheck(refusal = LaneOutcome.Forbidden("this site's robots.txt does not allow $path"))
        }
        return RobotsCheck(robots)
    }

    /**
     * DEB-2480 (FR-6.3) — may a program that makes its own requests (yt-dlp) open [url]? The same answer [page] would give before it asked: the site
     * is stopped, backed off, or `robots.txt` forbids the path. Null when it may. Nothing is paced and nothing is requested.
     */
    suspend fun admit(url: String, listing: Boolean = false): LaneOutcome? {
        preflight()?.let { return it }
        return robotsFor(url, listing).refusal
    }

    /** What a finished program run means for the lane: the HTTP status it named is judged as an answer would be (FR-2.4, FR-2.5); no status is no news. */
    fun judgeProgram(status: Int?): LaneOutcome? = if (status == null) null else judge(HttpReply(status, emptyMap(), ""), Expect.ANY)

    /**
     * The outcome of a program run that failed with [message]: the lane's own verdict when the status it named slows or stops the site, else a plain failure.
     * DEB-3613 (FR-3.6): [needsLogin] is yt-dlp saying it needs a login or cookies; when the run was given the session ([cookiesUsed]) that, or a `401`/`403`,
     * means the session has run out and the site stops (FR-2.5).
     */
    fun programFailure(message: String, status: Int?, needsLogin: Boolean = false, cookiesUsed: Boolean = false): LaneOutcome {
        if (cookiesUsed && (needsLogin || status == 401 || status == 403)) return sessionRanOut(status)
        // A run (not a proof) that is told to log in has lost its session, or never had one it needs: the site stops until a new one is pasted.
        if (needsLogin && !proving) return sessionRanOut(status)
        return judgeProgram(status).let { if (it == null || it is LaneOutcome.Failed) LaneOutcome.Failed(message, status, needsLogin) else it }
    }

    /** FR-3.6 — the session that was sent is no longer taken: the site stops until a new one is pasted. */
    private fun sessionRanOut(status: Int? = null): LaneOutcome {
        // DEB-10145 (FR-3.6) — a site whose sign-in auto-fetch cannot take: this run fails with the sentence, the site is not stopped (its other fetchers may read pages that play to anyone).
        if (SiteSessions.takesNoSession(site)) return LaneOutcome.Failed(SignIn.runSentence(site), status, needsLogin = true)
        val reason = SiteSessions.expiredReason(site)
        stop(reason)
        return LaneOutcome.Stopped(store.get(site).stoppedReason ?: reason)
    }

    /** A program's successful run counts as an answer the site gave: the site worked, the back-off level resets. */
    fun programSucceeded() { judge(HttpReply(200, emptyMap(), ""), Expect.ANY) }

    /** [admit], then [block] in the page gate: one paced page-sized request by a program, like [page]. [Gated.Refused] when it was not admitted. */
    suspend fun <T> pacedProgram(url: String, listing: Boolean, block: suspend () -> T): Gated<T> {
        preflight()?.let { return Gated.Refused(it) }
        val check = robotsFor(url, listing)
        check.refusal?.let { return Gated.Refused(it) }
        return Gated.Through(paced(check.robots!!, block))
    }

    private fun preflight(): LaneOutcome? {
        val s = store.get(site)
        if (s.stopped) return LaneOutcome.Stopped(s.stoppedReason!!)
        val until = s.backoffUntil
        if (until != null && clock.nowSec() < until) return LaneOutcome.BackOff(until, "the site asked us to slow down")
        return null
    }

    private suspend fun <T> paced(robots: Robots, block: suspend () -> T): T = pageGate.withLock {
        val gap = maxOf(LaneRules.PAGE_INTERVAL_SEC, robots.crawlDelaySec ?: 0L) * 1000
        lastPageAtMs?.let { last ->
            val wait = last + gap - clock.monoMs()
            if (wait > 0) clock.sleepMs(wait)
        }
        try { block() } finally { lastPageAtMs = clock.monoMs() }
    }

    /** `robots.txt`, read once a day and cached. Null when it can be neither read nor taken from the cache. */
    private suspend fun robots(origin: String): Robots? {
        val s = store.get(site)
        val fresh = s.robotsFetchedAt?.let { clock.nowSec() - it < LaneRules.ROBOTS_TTL_SEC } == true
        if (fresh && s.robotsText != null) return Robots.parse(s.robotsText)
        val reply = pageGate.withLock {
            val gap = LaneRules.PAGE_INTERVAL_SEC * 1000
            lastPageAtMs?.let { last -> val wait = last + gap - clock.monoMs(); if (wait > 0) clock.sleepMs(wait) }
            try { runCatching { transport.get("$origin/robots.txt") }.getOrNull() } finally { lastPageAtMs = clock.monoMs() }
        }
        return when {
            reply == null -> s.robotsText?.let { Robots.parse(it) }
            reply.status in 200..299 -> {
                store.put(store.get(site).copy(robotsText = reply.body.take(500_000), robotsFetchedAt = clock.nowSec()))
                Robots.parse(reply.body)
            }
            reply.status in 400..499 -> {
                store.put(store.get(site).copy(robotsText = "", robotsFetchedAt = clock.nowSec()))
                Robots.ALLOW_ALL
            }
            else -> s.robotsText?.let { Robots.parse(it) }
        }
    }

    private suspend fun requestAndJudge(url: String, expect: Expect, hosts: Set<String>): LaneOutcome {
        val jar = jar()
        val allowed = sessionHosts(hosts)
        var attached = false
        // FR-17.12 — one note per request the read makes (a redirect is another), so the log says where the session went.
        val notes = LinkedHashSet<String>()
        val reply = try {
            if (jar == null) { notes += sessionNote(url, hosts); transport.get(url) }
            else transport.get(url) { u -> notes += jar.describeFor(u, allowed); jar.headerFor(u, allowed)?.also { attached = true } }
        } catch (e: Throwable) {
            // Phase 310 — only the caller's own cancellation ends the request; a foreign one is a failed call like any other.
            if (e is kotlinx.coroutines.CancellationException && !currentCoroutineContext().isActive) throw e
            SessionLog.line("read ${SessionLog.where(url)} · session ${notes.joinToString(", then ")} · no answer")
            return LaneOutcome.Failed("$REQUEST_FAILED_LEAD${e.message ?: e::class.simpleName}")
        }
        if (notes.isEmpty() && jar != null) notes += jar.describeFor(url, allowed)
        SessionLog.line("read ${SessionLog.where(url)} · session ${notes.joinToString(", then ")} · status ${reply.status}")
        // FR-3.6 — a request that carried the session and was sent to a sign-in page: the session no longer works.
        if (attached && sentToSignIn(url, reply)) return sessionRanOut()
        return judge(trustRedirect(url, reply, hosts), expect, sessionSent = attached)
    }

    /** The answer came from a sign-in page: the final address differs from the one asked for and looks like a login. */
    private fun sentToSignIn(requested: String, reply: HttpReply): Boolean {
        val final = reply.finalUrl ?: return false
        if (final == requested) return false
        if (Urls.host(final) == Urls.host(requested) && Urls.path(final) == Urls.path(requested)) return false
        return SIGN_IN.containsMatchIn(Urls.host(final).orEmpty() + Urls.path(final))
    }

    /**
     * FR-2.7 — an answer that came from another host is the lane's own only when the recipe records that host; otherwise it is
     * discarded as a `310` with no body. DEB-3643: a final host under the same registrable domain as the *requested* host is trusted too, since a
     * media host that redirects to a rotating edge of its own site is the usual shape. The final URL travels on a trusted reply, so a caller resolves against it.
     */
    internal fun trustRedirect(requested: String, reply: HttpReply, hosts: Set<String>): HttpReply {
        val final = reply.finalUrl ?: return reply
        val fh = Urls.host(final) ?: return HttpReply(310, emptyMap(), "")
        if (fh == Urls.host(requested) || fh in hosts) return reply
        val asked = Urls.host(requested)?.let { Urls.registrableDomain(it) }
        if (asked != null && Urls.registrableDomain(fh) == asked) return reply
        return HttpReply(310, emptyMap(), "")
    }

    /** FR-2.4/2.5 — what an answer means for the lane. */
    internal fun judge(reply: HttpReply, expect: Expect, sessionSent: Boolean = false): LaneOutcome {
        val s = store.get(site)
        val st = reply.status
        if (st == 429 || st == 503) return slow(s, reply)
        if (st == 401 || st == 403) {
            // FR-3.6 — the session was sent and the site still refuses: the session has run out, whether or not this page ever worked.
            if (sessionSent) return sessionRanOut(st)
            // DEB-11810 (FR-3.6) — a run's media read (or a program's) refused on a site whose sign-in auto-fetch cannot take is that sign-in, not a block: the run fails with its sentence and the site is not stopped.
            if (!proving && (expect == Expect.MANIFEST || expect == Expect.ANY) && SiteSessions.takesNoSession(site)) return sessionRanOut(st)
            if (s.everOk && !proving) {
                val reason = "the site answered $st on a page that worked before"
                stop(reason)
                return LaneOutcome.Stopped(reason)
            }
            return LaneOutcome.Failed("the site answered $st", st)
        }
        if (st !in 200..299) return LaneOutcome.Failed("the site answered $st", st)
        if (isChallenge(reply, expect)) {
            val reason = "the site answered with a challenge page instead of ${expect.name.lowercase()}"
            stop(reason)
            return LaneOutcome.Stopped(reason)
        }
        if (!s.everOk || s.backoffLevel != 0) store.put(store.get(site).copy(everOk = true, backoffLevel = 0))
        return LaneOutcome.Ok(reply)
    }

    private fun slow(s0: SiteState, reply: HttpReply): LaneOutcome {
        val now = clock.nowSec()
        val day = (now / 86400).toString()
        val count = if (s0.rateLimitedDay == day) s0.rateLimitedCount + 1 else 1
        val retryAfter = reply.headers.entries.firstOrNull { it.key.equals("Retry-After", true) }?.value?.trim()?.toLongOrNull()
        val level = s0.backoffLevel
        val wait = retryAfter ?: LaneRules.BACKOFF_SEC[level.coerceAtMost(LaneRules.BACKOFF_SEC.size - 1)]
        val until = now + wait
        store.put(s0.copy(backoffUntil = until, backoffLevel = if (retryAfter != null) level else level + 1, rateLimitedDay = day, rateLimitedCount = count))
        if (reply.status == 429 && count >= LaneRules.STOP_AFTER_429S_PER_DAY) {
            val reason = "the site answered 429 for the third time today"
            stop(reason)
            return LaneOutcome.Stopped(reason)
        }
        return LaneOutcome.BackOff(until, "the site answered ${reply.status}${if (retryAfter != null) " with Retry-After $retryAfter" else ""}")
    }

    private val SIGN_IN = Regex("(?i)(^|[/.\\-_])(log-?in|sign-?in|signin|logon|sso|auth(entication)?)([/.\\-_?]|$)")

    private fun isChallenge(reply: HttpReply, expect: Expect): Boolean {
        if (reply.headers.keys.any { it.equals("cf-mitigated", true) }) return true
        val body = reply.body.trimStart()
        val looksHtml = body.startsWith("<!doctype html", true) || body.startsWith("<html", true)
        if (expect == Expect.JSON || expect == Expect.MANIFEST) {
            if (looksHtml) return true
        }
        if (looksHtml && Regex("""(?i)(just a moment|attention required|cf-chl|challenge-platform|captcha)""").containsMatchIn(body.take(4000))) return true
        return false
    }

    /** A paced request that is not a text page (the programme's image): the same stop, back-off and `robots.txt` rules, the same 10 s. Null when it may not be made. */
    suspend fun <T> pacedRaw(url: String, block: suspend () -> T): T? {
        if (preflight() != null) return null
        val robots = if (ignoreRobots) robots(Urls.origin(url)) ?: Robots.ALLOW_ALL else (robots(Urls.origin(url)) ?: return null)
        if (!ignoreRobots && !robots.allows(Urls.path(url))) return null
        return paced(robots, block)
    }

    /** FR-2.3: one download at a time per site, 60 s between two episodes. */
    suspend fun <T> download(block: suspend () -> T): T = downloadGate.withLock {
        lastDownloadEndMs?.let { last ->
            val wait = last + LaneRules.EPISODE_GAP_SEC * 1000 - clock.monoMs()
            if (wait > 0) clock.sleepMs(wait)
        }
        try { block() } finally { lastDownloadEndMs = clock.monoMs() }
    }

    /** The pause a run would add before its first download, for tests. */
    internal fun lastDownloadEnd(): Long? = lastDownloadEndMs
}

/** The lanes of this process, one per site. */
class SiteLanes(
    private val store: SiteStore,
    private val transport: Transport,
    private val clock: LaneClock = SystemLaneClock,
    private val sessions: SessionStore? = null,
) {
    private val lanes = HashMap<String, SiteLane>()
    private val lock = Mutex()
    /** [ignoreRobots] is the fetcher's tick (FR-2.8); the lane behind it is the site's one. */
    /** [signedIn] is the engine's own view (DEB-3613, FR-3.6): it sends the site's session to the hosts the recipe records. The default view, the model's, never does. */
    suspend fun forSite(site: String, ignoreRobots: Boolean = false, signedIn: Boolean = false, proving: Boolean = false): SiteLane =
        lock.withLock { lanes.getOrPut(site) { SiteLane(site, store, transport, clock, sessions) } }.forFetcher(ignoreRobots, signedIn, proving)
}
