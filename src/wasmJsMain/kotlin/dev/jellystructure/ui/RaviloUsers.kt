package dev.jellystructure.ui

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement

// Phase 187 (FR-187-9) — read-only photo per user row, in place of the initials chip when Jellyfin
// has one. Same `.usr-av`/`.av-img` markup as `design/app/ravilo-users.html`'s mockup, and the same
// gradient presets (`.usr-g0`..`.usr-g5` in wf.css, DEB-7902 FR-6), so a viewer's photo appears
// identically whether it was set on the TV/phone (via Ravilo) or is missing and falling back to
// initials here — one stored fact (Jellyfin's own user Primary image), never two representations that
// can disagree.
private const val USR_GRADIENT_COUNT = 6
private fun usrInitials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.size >= 2 -> "${parts.first().first()}${parts.last().first()}".uppercase()
        parts.size == 1 -> parts.first().take(2).uppercase()
        else -> "?"
    }
}
/** DEB-7902 (FR-11) — the person card's larger chip (`usr-av-lg`). */
private fun usrAvatarChip(userId: String, username: String, avatarUrl: String?): String {
    if (avatarUrl != null) {
        return """<span class="usr-av usr-av-lg has-photo"><img class="av-img" src="${avatarUrl.esc()}" alt=""></span>"""
    }
    val g = (userId.hashCode().let { if (it < 0) -it else it }) % USR_GRADIENT_COUNT
    return """<span class="usr-av usr-av-lg usr-g$g">${usrInitials(username).esc()}</span>"""
}

// Phase 148 — "Users & devices" extracted out of the Settings tab rail into its own standalone
// page/route (design/app/ravilo-users.html), living under the sidebar's Ravilo section. Everything
// here (markup + the loadUsersCard/refreshUsersList/loadUserHistory trio) was moved verbatim from
// Settings.kt (Phase 143) — no behavior change, only where it renders.
fun renderRaviloUsers(container: Element, scope: CoroutineScope) {
    container.innerHTML = """
        ${raviloPageBar("Ravilo · Users &amp; devices", "from Jellyfin", """<span id="users-summary" class="tiny muted" style="margin-right:10px"></span><span id="users-version-chip" class="chip" style="font-size:.72rem;display:none;margin-right:8px" title="This server's own version, and the devices on an older release (a -g… development build is never counted)"></span><button id="users-refresh-btn" class="btn sm ghost">Refresh</button><button id="users-invite-btn" class="btn sm primary" style="margin-left:8px">Invite a viewer</button>""")}
        <div class="usr-intro"><p>Every Jellyfin user with their <b>Ravilo devices</b> and <b>admin web sessions</b> — created, last used, and whether it's connected now.<button class="usr-fold-btn" id="users-how-btn">How this page works ▾</button></p></div>
        <div class="usr-fold-body" id="users-how"><p class="usr-intro-rest"><b>Revoke</b> signs one device/browser out; <b>Sign out everywhere</b> clears all of a user's devices <i>and</i> web sessions. The <b>access</b> line mirrors each user's Jellyfin policy — Ravilo serves only what it permits. <b>Now watching</b> / <b>recently watched</b> come from Jellyfin. A device's <b>version history</b> is dated when this server first saw the version in a request — a TV that stays off updates on its first request after it wakes. Read-only against Jellyfin — edit accounts &amp; policies there.</p></div>
        ${playingNowHtml()}
        <div class="usr-sec"><h2>People</h2><span class="usr-sec-n" id="users-people-n"></span><span class="usr-rule"></span></div>
        <div id="users-list"><span class="usr-mt">Loading…</span></div>
        <div id="users-removed"></div>
    """.trimIndent()

    // DEB-7902 (FR-9) — closed on every load; nothing remembers it.
    document.getElementById("users-how-btn")?.addEventListener("click") {
        val body = document.getElementById("users-how") ?: return@addEventListener
        val open = body.classList.toggle("open")
        document.getElementById("users-how-btn")?.textContent = "How this page works ${if (open) "▴" else "▾"}"
    }
    scope.launch { loadUsersCard(scope) }
    loadPlayingNow(scope)   // 304a — every playback session, above People
}

private suspend fun loadUsersCard(scope: CoroutineScope) {
    refreshUsersList(scope)
    scope.launch { loadVersionChip() }
    document.getElementById("users-refresh-btn")?.addEventListener("click") {
        scope.launch { refreshUsersList(scope) }
    }
    document.getElementById("users-invite-btn")?.addEventListener("click") { openInviteSheet(scope) }   // DEB-5850 (FR-2)
}

/**
 * Phase 185 (FR-185-8) — "what this device can take", plain words. DEB-7902 (FR-13): the value of the
 * *Picture it can take* row, so the sentence no longer opens with that key's own words. Both ceilings null ⇒ the one unknown
 * state this admin card distinguishes (FR-185-2 also has a structurally-distinct "not measured" for a
 * client that can never report one, e.g. Ravilo Web — not surfaced separately here: stored state alone
 * can't tell the two apart, and "not measured yet" is honest either way — no Ravilo session on the R216
 * build has told us).
 */
private fun decodeCapabilityValue(d: dev.jellystructure.api.OverviewDevice): String {
    // 286 (FR-286-7) — a speaker takes no picture at all; what it takes is audio, and it counts as a session only
    // while the server converts for it (FR-286-8).
    if (d.platform == "cast-audio") return "audio only · MP3 · AAC · FLAC · Opus direct; WMA converted on the server · counts as a session only while converting"
    val hevc = d.decodeMaxBitrateHevc
    val h264 = d.decodeMaxBitrateH264
    if (hevc == null && h264 == null) return "not measured yet"
    fun mbps(bps: Long) = "${bps / 1_000_000} Mbps"
    // DEB-2205 (FR-2) — the decoder's own claim is shown as what it is: advertised, not a limit the server enforces.
    val parts = buildList {
        hevc?.let { add("advertised up to ${mbps(it)} HEVC") }
        h264?.let { add("advertised up to ${mbps(it)} H.264") }
    }
    val whenPart = d.decodeMeasuredAt?.let { " · measured ${usersAgo(it)}" } ?: ""
    return "${parts.joinToString(" · ")}$whenPart" + streamRecordWords(d.streamHoldsBps, d.streamStalledBps, d.streamStalledAt?.let { usersAgo(it * 1000L) }) +
        decodeFailedWords(d.streamDecodeFailed)
}

/** DEB-2205 (FR-3) — *· decode failed at 70 Mbps HEVC*: the learned ceiling, per codec family; nothing when none has been learned. */
internal fun decodeFailedWords(failed: Map<String, Long>): String =
    failed.entries.filter { it.value > 0 }.sortedBy { it.key }.joinToString("") { (family, bps) ->
        val name = when (family) { "hevc" -> "HEVC"; "h264" -> "H.264"; "av1" -> "AV1"; "vp9" -> "VP9"; else -> family }
        " · $name decode failed at ${bps / 1_000_000} Mbps"
    }

/** 309 (FR-309-11) — *· holds 8 Mbps · stalled at 24 Mbps yesterday*; nothing when the device has shown nothing. */
internal fun streamRecordWords(holdsBps: Long?, stalledBps: Long?, stalledAgo: String?): String {
    fun mbps(bps: Long): String {
        val m = bps / 1_000_000.0
        return if (m >= 10) "${kotlin.math.round(m).toLong()} Mbps" else "${kotlin.math.round(m * 10) / 10.0} Mbps".replace(".0 ", " ")
    }
    return listOfNotNull(
        holdsBps?.takeIf { it > 0 }?.let { "holds ${mbps(it)}" },
        stalledBps?.takeIf { it > 0 }?.let { "stalled at ${mbps(it)}" + (stalledAgo?.let { a -> " $a" } ?: "") },
    ).joinToString("") { " · $it" }
}

// Phase 224 (FR-224-5) — which build this device runs, from the headers R252 clients send on every
// request. "not reported yet" is the honest state for a client that predates R252 — same idiom as the
// decode line's "not measured yet" above. Phase 259 (FR-259-7) — "· since {first seen}" and the history
// toggle; [vhId] is the id of this device's timeline block (rendered by [versionHistoryBlock]).
private fun appVersionLine(d: dev.jellystructure.api.OverviewDevice, vhId: String): String {
    val platform = when (d.platform) {
        null -> null
        "tv" -> "TV"; "phone" -> "Phone"; "web" -> "Web"; "tizen" -> "Tizen"; "cast" -> "Chromecast"
        "cast-audio" -> "Chromecast · <span class=\"badge flat\">audio only</span>"   // 286 (FR-286-7)
        "mac" -> "Mac"; "linux" -> "Linux"   // R328 (FR-R328-6) — the desktop app; Linux is its development build
        else -> d.platform.esc()
    }
    val version = d.appVersion?.let { "Ravilo <b>${it.esc()}</b>" }
    if (version == null && platform == null) return "not reported yet"
    val since = d.versionSince?.let { "since ${usersAt(it)}" }
    val toggle = when {
        d.versions.isEmpty() -> ""
        d.versions.size == 1 -> """ <span class="usr-mt">· no update seen</span>"""
        else -> """ <button class="usr-fold-btn" data-vh="$vhId">${d.versions.size} versions ▾</button>"""
    }
    return listOfNotNull(version, platform, since).joinToString(" · ") + toggle
}

/** Phase 256 (FR-256-3) — *Unstable connection: 38 reconnects in the last hour*; nothing when the server
 *  did not send the count (the device is under the threshold). DEB-7902 (FR-2, FR-12): a strip on the row,
 *  never folded behind *Details*. */
private fun unstableLine(d: dev.jellystructure.api.OverviewDevice): String {
    val n = d.reconnectsLastHour ?: return ""
    return """<div class="usr-d-wide usr-flag warn"><span class="badge warn usr-lift">unstable</span><span class="usr-flag-t"><b>Unstable connection:</b> $n reconnects in the last hour</span></div>"""
}

/** Phase 256 (FR-256-5) — a device that stopped updating: more than one release behind this backend for
 *  more than seven days. Read-only; the Play-track hint is R293 FR-R293-8's. */
private fun behindLine(d: dev.jellystructure.api.OverviewDevice): String {
    val n = d.releasesBehind ?: return ""
    val since = d.behindSince?.let { " since ${usersAt(it)}" } ?: ""
    val version = d.appVersion?.esc() ?: "?"
    return """<div class="usr-d-wide usr-flag warn"><span class="badge warn usr-lift">behind</span><span class="usr-flag-t"><b>Ravilo $version — $n releases behind</b>$since.<span class="usr-flag-h">If this device installs from Google Play, check that its account is a tester on the track releases go to.</span></span></div>"""
}

/** Phase 259 (FR-259-7/8) — the timeline, newest first: version · first seen → next first seen (span) · one
 *  note (current / skipped … / dev build / already on it when history began). Closed until toggled. */
private fun versionHistoryBlock(d: dev.jellystructure.api.OverviewDevice, vhId: String): String {
    if (d.versions.size < 2) return ""
    val rows = d.versions.mapIndexed { i, v ->
        val next = d.versions.getOrNull(i - 1)          // newest first ⇒ the row before this one came after it
        val older = d.versions.getOrNull(i + 1)
        val end = next?.firstSeenAt
        val isDev = dev.jellystructure.shared.tv.isRaviloDevBuild(v.appVersion)
        val skipped = if (v.observed && !isDev) dev.jellystructure.shared.tv.raviloSkippedBetween(older?.appVersion, v.appVersion)?.let { "skipped $it" } else null
        val note = when {
            !v.observed -> "already on it when history began · ${usersAt(v.firstSeenAt)}"
            isDev -> "dev build"
            i == 0 -> listOfNotNull("current", skipped).joinToString(" · ")
            else -> skipped ?: ""
        }
        val whenText = when {
            !v.observed -> if (end != null) "→ ${usersAt(end)}" else ""
            end == null -> "${usersAt(v.firstSeenAt)} → now"
            else -> "${usersAt(v.firstSeenAt)} → ${usersAt(end)} <span class=\"muted\">· ${spanLabel(end - v.firstSeenAt)}</span>"
        }
        """<div class="vh-r${if (i == 0) " now" else ""}"><span class="vh-v">${v.appVersion.esc()}</span><span class="vh-when">$whenText</span><span class="vh-note">${note.esc()}</span></div>"""
    }.joinToString("")
    val devFoot = if (d.versions.any { dev.jellystructure.shared.tv.isRaviloDevBuild(it.appVersion) })
        """<div class="vh-foot">A version with a -g… suffix is a development build — never counted as behind.</div>""" else ""
    return """<div class="usr-vh-wrap" id="$vhId"><div class="usr-vh">$rows$devFoot</div></div>"""
}

private fun spanLabel(ms: Long): String {
    val min = ms / 60_000
    return when {
        min < 1 -> "moments"
        min < 60 -> "$min min"
        min < 60 * 48 -> "${min / 60} hours"
        else -> "${min / (60 * 24)} days"
    }
}

/** Phase 259 (FR-259-9) — `latest Ravilo 1.38 · N devices behind` / `· all up to date`; hidden while this
 *  server runs a dev build (no "latest" to compare against). */
private suspend fun loadVersionChip() {
    val chip = document.getElementById("users-version-chip") as? HTMLElement ?: return
    val v = runCatching { dev.jellystructure.api.RaviloApi.getRaviloVersionSummary() }.getOrNull()
    if (v == null || !v.release) { chip.style.display = "none"; return }
    val tail = if (v.behind == 0) "all up to date" else "${v.behind} device${if (v.behind == 1) "" else "s"} behind"
    chip.innerHTML = """latest Ravilo <b class="mono">${v.latest.esc()}</b> <span class="muted">· $tail</span>"""
    chip.style.display = ""
}

private fun usersAgo(epochMs: Long): String = if (epochMs <= 0) "never" else dev.jellystructure.formatRelativeAgo((epochMs / 1000).toString())
private fun usersAt(epochMs: Long): String = if (epochMs <= 0) "—" else dev.jellystructure.formatStoredTs((epochMs / 1000).toString())

// Phase 143 (design addendum) — "Recently watched" per-user lazy pagination. Note: history timestamps
// from the backend are already epoch SECONDS (Jellyfin ISO DatePlayed) — unlike usersAt/usersAgo above,
// which divide by 1000 because device/session timestamps are epoch millis. Do not mix the two helpers.
private val historyNextOffset = mutableMapOf<String, Int>()
private fun formatHistoryTs(epochSec: Long): String = if (epochSec <= 0) "—" else dev.jellystructure.formatStoredTs(epochSec.toString())

private suspend fun loadUserHistory(userId: String, reset: Boolean) {
    val bodyEl = document.getElementById("history-body-$userId") as? HTMLElement ?: return
    val moreBtn = document.getElementById("history-more-$userId") as? HTMLElement
    if (reset) { historyNextOffset[userId] = 0; bodyEl.innerHTML = "" }
    val offset = historyNextOffset[userId] ?: 0
    val page = runCatching { dev.jellystructure.api.RaviloApi.getHistory(userId, offset) }.getOrNull()
    if (page == null) {
        bodyEl.innerHTML = """<span class="usr-err">Couldn't load history.</span>"""
        moreBtn?.style?.display = "none"
        return
    }
    if (page.entries.isEmpty() && offset == 0) {
        bodyEl.innerHTML = """<span class="usr-mt">No watch history yet.</span>"""
        moreBtn?.style?.display = "none"
        return
    }
    val rowsHtml = page.entries.joinToString("") { e ->
        val range = if (e.firstPlayedAt == e.lastPlayedAt) formatHistoryTs(e.lastPlayedAt)
                    else "${formatHistoryTs(e.firstPlayedAt)} – ${formatHistoryTs(e.lastPlayedAt)}"
        val ep = e.episodeLabel?.let { """<span class="usr-hr-w">${it.esc()}</span>""" } ?: ""
        val (mark, part) = when {
            !e.finished -> "▶ stopped at ${e.progressPct ?: 0}%" to true
            e.episodeCount > 1 -> "✓ ${e.episodeCount} episodes" to false
            else -> "✓ finished" to false
        }
        """<div class="usr-hr"><span class="usr-hr-t">${e.title.esc()}</span>$ep<span class="usr-hr-w">$range</span><span class="usr-hr-m${if (part) " part" else ""}">$mark</span></div>"""
    }
    bodyEl.innerHTML += rowsHtml
    historyNextOffset[userId] = offset + page.entries.size
    moreBtn?.style?.display = if (page.hasMore) "inline-block" else "none"
}

/** Phase 269 (FR-269-9) — one viewer's list: when it was built and by what, then each title with its
 *  reason in words, and *Rebuild now*. */
private suspend fun loadRecommendations(scope: CoroutineScope, userId: String, rebuild: Boolean) {
    val bodyEl = document.getElementById("recs-body-$userId") as? HTMLElement ?: return
    val result = runCatching {
        if (rebuild) dev.jellystructure.api.RaviloApi.rebuildRecommendations(userId)
        else dev.jellystructure.api.RaviloApi.getRecommendations(userId)
    }
    val view = result.getOrNull()
    if (view == null) {
        val msg = result.exceptionOrNull()?.message ?: "Couldn't load recommendations."
        bodyEl.innerHTML = """<span class="usr-err">${msg.esc()}</span> <button class="btn sm ghost users-recs-rebuild" data-user="$userId">Rebuild now</button>"""
    } else {
        val head = if (view.builtAt == null) "Not built yet — a first visit shows the household's starter list."
            else "Built ${formatHistoryTs(view.builtAt)} · ${if (view.source == "ai") "re-ranked by AI" else "standard"} · ${view.items.size} titles"
        val rows = view.items.joinToString("") { e ->
            val year = e.year?.let { " ($it)" } ?: ""
            """<div class="usr-hr"><span class="usr-hr-w">${e.rank}.</span><span class="usr-hr-t">${e.title.esc()}$year</span><span class="usr-hr-w">${e.reason.esc()}</span></div>"""
        }
        // Phase 272 (FR-272-12) — *Rebuild now* is not finished while the AI re-rank is still out.
        val pending = view.aiPending?.let { p ->
            val at = dev.jellystructure.formatClock(p.since.toString())
            val what = if (p.state == "out") "AI re-rank waiting for Anthropic since $at" else "AI re-rank queued since $at — it goes when the batch out is read"
            """<div class="usr-flag warn">${what.esc()} — <a href="#/activity">Activity</a></div>"""
        } ?: ""
        bodyEl.innerHTML = """<div class="usr-recs-hd"><span>${head.esc()}</span><span class="spacer"></span><button class="btn sm ghost users-recs-rebuild" data-user="$userId">Rebuild now</button></div>$pending$rows"""
        // While it is out, look again every 30 s so the list turns into the AI's order by itself when it lands.
        if (view.aiPending != null) scope.launch {
            kotlinx.coroutines.delay(30_000)
            if (document.getElementById("recs-body-$userId") === bodyEl && bodyEl.isConnected) loadRecommendations(scope, userId, rebuild = false)
        }
    }
    (bodyEl.querySelector(".users-recs-rebuild") as? HTMLElement)?.addEventListener("click") {
        bodyEl.innerHTML = """<span class="usr-mt">Rebuilding…</span>"""
        scope.launch { loadRecommendations(scope, userId, rebuild = true) }
    }
}

// Phase 267 (FR-267-2/3/4) — a user's devices and web sessions show three at a time; the rest are in the
// page, only hidden, behind one line. Which lists are open is kept for the page's lifetime so *Refresh*
// and the re-render after a *Revoke* never fold a list away under the pointer (Activity's
// expandedJobGroups pattern). A new page load starts collapsed.
// DEB-7902 (FR-13, FR-14) — the same rule for a device's *Details* and for the *Admin web sessions* fold.
private const val USERS_SHOWN = 3
private val expandedDeviceUsers = mutableSetOf<String>()
private val expandedSessionUsers = mutableSetOf<String>()
private val openDetails = mutableSetOf<String>()
private val openSessionFolds = mutableSetOf<String>()

private fun domKey(vararg parts: String) = parts.joinToString("-") { p -> p.filter { it.isLetterOrDigit() } }

/** DEB-7902 (FR-4) — the eight line glyphs of `users-kit.js`: one stroke weight, `currentColor`, no id. */
private val USR_GLYPHS = mapOf(
    "tv" to """<rect x="2.5" y="4" width="19" height="13" rx="2"/><path d="M8.5 20.5l1.6-3.5M15.5 20.5l-1.6-3.5"/>""",
    "tizen" to """<rect x="2.5" y="4" width="19" height="12" rx="2"/><path d="M12 16v4M8 20h8"/>""",
    "phone" to """<rect x="6.5" y="2.5" width="11" height="19" rx="2.5"/><path d="M10.5 18.6h3"/>""",
    "web" to """<circle cx="12" cy="12" r="9"/><path d="M3 12h18"/><ellipse cx="12" cy="12" rx="4.2" ry="9"/>""",
    "cast" to """<rect x="2.5" y="3" width="19" height="15" rx="2"/><path d="M6.5 13a2.5 2.5 0 0 1 2.5 2.5"/><path d="M6.5 10a5.5 5.5 0 0 1 5.5 5.5"/><circle cx="6.5" cy="15.5" r=".95" fill="currentColor" stroke="none"/>""",
    "cast-audio" to """<rect x="3" y="3" width="11.5" height="18" rx="2.5"/><circle cx="8.75" cy="14.5" r="3.1"/><circle cx="8.75" cy="7.2" r="1.15"/><path d="M18 9.2a5.5 5.5 0 0 1 0 5.6"/><path d="M20.7 6.6a10 10 0 0 1 0 10.8"/>""",
    "mac" to """<rect x="4" y="3.5" width="16" height="12" rx="1.8"/><path d="M1.5 18.5h21"/>""",
    "linux" to """<rect x="2.5" y="4" width="19" height="16" rx="2"/><path d="M7 10.5l2.4 2.5L7 15.5"/><path d="M12.6 15.5h4.4"/>""",
)
private fun usrGlyph(platform: String?): String =
    """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${USR_GLYPHS[platform] ?: USR_GLYPHS.getValue("web")}</svg>"""

/** DEB-7902 (FR-4, FR-12) — the platform as a word, beside its glyph; a device that never said says so. */
private fun usrPlatformWord(platform: String?): String = when (platform) {
    null -> "platform not reported"
    "tv" -> "TV"; "phone" -> "Phone"; "web" -> "Web"; "tizen" -> "Tizen"; "cast" -> "Chromecast"
    "cast-audio" -> """Chromecast <span class="badge flat">audio only</span>"""
    "mac" -> "Mac"; "linux" -> "Linux"
    else -> platform.esc()
}

private fun hasWarning(d: dev.jellystructure.api.OverviewDevice) =
    d.reconnectsLastHour != null || d.releasesBehind != null || d.recentQuality?.hasIssue == true

/**
 * The rows after the first [USERS_SHOWN], wrapped so one toggle can show them, plus that toggle. [wrapRows]
 * draws a run of rows (the device list wraps them in `.usr-dl`); [toggleClass] is the button's look.
 */
private fun collapsible(
    kind: String, userId: String, rows: List<String>, noun: String, hiddenNote: String, open: Boolean,
    toggleClass: String, wrapRows: (List<String>) -> String,
): String {
    if (rows.size <= USERS_SHOWN) return wrapRows(rows)
    val hidden = rows.size - USERS_SHOWN
    val closedLabel = "+ $hidden $noun${if (hidden != 1) "s" else ""}$hiddenNote"
    return wrapRows(rows.take(USERS_SHOWN)) +
        """<button class="$toggleClass users-more-toggle" data-kind="$kind" data-user="$userId" data-closed="${closedLabel.esc()}">${if (open) "Show less" else closedLabel.esc()}</button>""" +
        """<div class="usr-rest${if (open) " open" else ""} users-more-rows" data-kind="$kind" data-user="$userId">${wrapRows(rows.drop(USERS_SHOWN))}</div>"""
}

/** DEB-2675 (FR-6, FR-9) — one line per user the server removed in the last seven days, as it sent them.
 *  DEB-7902 (FR-10) — under the shared section header, which is there only when the server sent one. */
private suspend fun refreshRemovedUsers() {
    val el = document.getElementById("users-removed") as? HTMLElement ?: return
    val removed = runCatching { dev.jellystructure.api.RaviloApi.getRemovedUsers() }.getOrNull().orEmpty()
    el.innerHTML = if (removed.isEmpty()) "" else
        """<div class="usr-sec"><h2>Removed in the last seven days</h2><span class="usr-rule"></span></div><div class="usr-rm">""" +
        removed.joinToString("") { r ->
            """<div>${r.username.esc()} was removed ${usersAgo(r.removedAt)}: no longer in Jellyfin (${r.deviceCount} device${if (r.deviceCount != 1) "s" else ""}).</div>"""
        } + "</div>"
}

/** DEB-7902 (FR-12, FR-13) — one device: two lines and its warnings, *Revoke* on the right, the technical lines behind *Details*. */
private fun deviceRow(u: dev.jellystructure.api.OverviewUser, d: dev.jellystructure.api.OverviewDevice): String {
    val vhId = "vh-" + domKey(u.userId, d.deviceId)   // Phase 259
    val detId = "det-" + domKey(u.userId, d.deviceId)
    val detOpen = detId in openDetails
    val iconState = when {
        d.nowPlaying != null -> " play"
        d.connected -> " on"
        hasWarning(d) -> " warn"
        else -> ""
    }
    val connBadge = if (d.connected) """<span class="badge ok usr-lift"><i class="usr-dot"></i>connected</span>""" else ""
    // FR-12 — the title only; the overview carries no position, and the position lives in *Playing now*.
    val playing = d.nowPlaying?.let { """<div class="usr-d-wide usr-play"><span class="usr-play-t">▶ ${it.esc()}</span></div>""" } ?: ""
    // Phase 177 §FR-177-5 — a clean session is never badged; only rebuffers/dropped frames are.
    val quality = d.recentQuality?.takeIf { it.hasIssue }?.let { q ->
        val bits = buildList {
            if (q.rebufferCount > 0) add("${q.rebufferCount} rebuffer${if (q.rebufferCount != 1) "s" else ""} (${q.rebufferMs / 1000}s)")
            if (q.frozenCount > 0) add("${q.frozenCount} frozen picture${if (q.frozenCount != 1) "s" else ""} (${q.frozenMs / 1000}s)")
            if (q.droppedFrames > 0) add("${q.droppedFrames} dropped frames")
        }.joinToString(", ")
        """<div class="usr-d-wide usr-flag warn"><span class="badge warn usr-lift">quality</span><span class="usr-flag-t">$bits · ${q.linkKind.esc()}${if (q.linkMbps > 0) " ${q.linkMbps} Mbps" else ""}${if (!q.directPlay) " · transcoding" else ""}</span></div>"""
    } ?: ""
    val kvs = """<dl class="usr-kvs"><dt>Picture it can take</dt><dd>${decodeCapabilityValue(d)}</dd><dt>Version</dt><dd>${appVersionLine(d, vhId)}</dd><dt>Created</dt><dd>${usersAt(d.createdAt)}</dd><dt>Last seen</dt><dd>${usersAgo(d.lastSeen)}</dd></dl>"""
    return """<div class="usr-d"><span class="usr-ic$iconState">${usrGlyph(d.platform)}</span>
      <div class="usr-d-main">
        <div class="usr-d-top"><span class="usr-dn">${d.name.esc()}</span>$connBadge</div>
        <div class="usr-mt"><span class="usr-pf">${usrPlatformWord(d.platform)}</span><span class="usr-sep">·</span>last seen ${usersAgo(d.lastSeen)}<span class="usr-sep">·</span><button class="usr-det-btn" data-det="$detId">Details ${if (detOpen) "▴" else "▾"}</button></div>
      </div>
      <div class="usr-d-act"><button class="btn sm ghost users-revoke-device" data-device="${d.deviceId}" data-user="${u.userId}">Revoke</button></div>
      $playing${unstableLine(d)}${behindLine(d)}$quality
      <div class="usr-d-wide usr-det${if (detOpen) " open" else ""}" id="$detId">$kvs${versionHistoryBlock(d, vhId)}</div>
    </div>"""
}

private fun sessionRow(s: dev.jellystructure.api.OverviewSession): String {
    val cur = if (s.isCurrent) """<span class="badge info usr-lift">this session</span>""" else ""
    return """<div class="usr-ses"><span class="usr-ic">${usrGlyph("web")}</span>
      <div class="usr-d-main"><div class="usr-d-top"><span class="usr-dn">Web session</span>$cur</div>
        <div class="usr-mt">created ${usersAt(s.createdAt)}<span class="usr-sep">·</span>last used ${usersAgo(s.lastUsedAt)}</div></div>
      <div class="usr-d-act"><button class="btn sm ghost users-revoke-session" data-id="${s.id}" data-current="${s.isCurrent}">Revoke</button></div>
    </div>"""
}

/** DEB-7902 (FR-11) — the access line, and whether it carries a warning clause (a pill, FR-2). */
private fun accessLineHtml(p: dev.jellystructure.api.OverviewPolicy): Pair<String, Boolean> {
    val access = if (p.allFolders) "All libraries" else "${p.libraryCount ?: 0} of ${p.totalLibraries} libraries"
    val tagBits = buildList {
        if (p.blockedTags.isNotEmpty()) add("blocked tags " + p.blockedTags.joinToString(", "))
        if (p.allowedTags.isNotEmpty()) add("allowed tags " + p.allowedTags.joinToString(", "))
        p.maxRating?.let { add("max rating $it") }
        // Phase 275 (FR-275-7) — so the admin can see why a phone shows no music switch.
        // DEB-7166 FR-6 — an account with an allowed list reads "Music: tagged only" (DEB-2518 FR-2 had "Music: no").
        musicAccessLabel(p.music, p.allowedTags)?.let { add(it) }
    }
    val normal = (listOf(access) + tagBits).joinToString(" · ").esc()
    fun pill(t: String) = """<span class="usr-acc-w">${t.esc()}</span>"""
    // Phase 258 — the line reads the LIVE policy, so it must say when it is not the policy a device
    // enforces (FR-258-6: one clause, no per-device detail), and must not claim "All libraries" when
    // Jellyfin simply did not answer (dev review item 2).
    return when {
        // DEB-2675 (FR-6) — Jellyfin answered, and the last complete answer lacked this user; the server removes them at the next check.
        p.absent -> pill("not in Jellyfin · removed at the next check if still absent") to true
        !p.known -> pill("policy unknown · Jellyfin did not answer") to true
        p.stale -> (normal + pill("a device is still on an older policy")) to true
        else -> normal to false
    }
}

private fun personCard(u: dev.jellystructure.api.OverviewUser): String {
    val p = u.policy
    // FR-15 — no `kids` badge: the product has no kids concept. The access line keeps *max rating …*.
    val badges = buildString {
        if (p.isAdmin) append("""<span class="badge info usr-lift">admin</span>""")
        if (!p.allFolders) append("""<span class="badge warn usr-lift">restricted</span>""")
    }
    val (accessHtml, accessWarn) = accessLineHtml(p)
    // FR-11 — counts and titles from the same devices the server sent. The separator lives inside the item it
    // precedes, so a "▶ title" that wraps takes its "·" with it.
    val nConnected = u.devices.count { it.connected }
    val playingNow = u.devices.mapNotNull { it.nowPlaying }.joinToString("") { """<span class="usr-on-now"><span class="usr-sep">·</span>▶ ${it.esc()}</span>""" }
    val summary = "<b>${u.devices.size}</b> device${if (u.devices.size == 1) "" else "s"}" +
        (if (u.devices.isNotEmpty()) """<span class="usr-sep">·</span><b>$nConnected</b> connected""" else "") + playingNow
    val rail = when {
        accessWarn || u.devices.any(::hasWarning) -> " has-warn"
        u.devices.any { it.nowPlaying != null } -> " has-play"
        else -> ""
    }

    // FR-267-5 — a connected device can only be hidden when more than three are connected; say so.
    val hiddenConnected = u.devices.drop(USERS_SHOWN).count { it.connected }
    val deviceList = if (u.devices.isEmpty()) """<div class="usr-none">No Ravilo devices.</div>"""
        else collapsible("dev", u.userId, u.devices.map { deviceRow(u, it) }, "device",
            if (hiddenConnected > 0) " · $hiddenConnected connected" else "", u.userId in expandedDeviceUsers,
            "usr-plusn") { """<div class="usr-dl">${it.joinToString("")}</div>""" }

    val uid = u.userId
    val sesOpen = uid in openSessionFolds
    val sessionBtn = if (u.sessions.isEmpty()) "" else
        """<button class="usr-fold-btn users-fold-toggle" data-fold="f-ses-$uid" data-label="Admin web sessions · ${u.sessions.size}">Admin web sessions · ${u.sessions.size} ${if (sesOpen) "▴" else "▾"}</button>"""
    val sessionBody = if (u.sessions.isEmpty()) "" else
        """<div class="usr-fold-body${if (sesOpen) " open" else ""}" id="f-ses-$uid">${collapsible("ses", uid, u.sessions.map(::sessionRow), "session", "", uid in expandedSessionUsers, "usr-fold-btn") { it.joinToString("") }}</div>"""

    return """<div class="card usr-p$rail">
      <div class="usr-p-hd">${usrAvatarChip(uid, u.username, u.avatarUrl)}
        <div class="usr-p-who">
          <div class="usr-p-top"><span class="usr-nm">${u.username.esc()}</span>$badges</div>
          <div class="usr-p-sum">$summary</div>
          <div class="usr-p-acc">$accessHtml</div>
        </div>
        <div class="usr-p-act"><button class="btn sm ghost usr-danger users-signout-all" data-user="$uid">Sign out everywhere</button></div>
      </div>
      $deviceList
      <div class="usr-foot">
        $sessionBtn
        <button class="usr-fold-btn users-history-toggle" data-user="$uid">Recently watched ▾</button>
        <button class="usr-fold-btn users-recs-toggle" data-user="$uid" data-name="${u.username.esc()}">Recommended for ${u.username.esc()} ▾</button>
      </div>
      <div class="usr-foot-body">
        $sessionBody
        <div class="usr-fold-body" id="f-hist-$uid"><div id="history-body-$uid"></div><button id="history-more-$uid" class="btn sm ghost users-history-more usr-hist-more" data-user="$uid" style="display:none">Show more</button><div id="history-footer-$uid" class="usr-hfoot">Full history lives in Jellyfin.</div></div>
        <div class="usr-fold-body" id="f-recs-$uid"><div id="recs-body-$uid"></div></div>
      </div>
    </div>"""
}

private suspend fun refreshUsersList(scope: CoroutineScope) {
    val listEl = document.getElementById("users-list") as? HTMLElement ?: return
    val users = runCatching { dev.jellystructure.api.RaviloApi.getOverview() }.getOrNull()
    if (users == null) {
        listEl.innerHTML = """<span class="usr-err">Couldn't load users & devices.</span>"""
        return
    }
    refreshRemovedUsers()
    val deviceCount = users.sumOf { it.devices.size }
    val connectedCount = users.sumOf { u -> u.devices.count { it.connected } }
    (document.getElementById("users-summary") as? HTMLElement)?.textContent =
        "${users.size} users · $deviceCount devices · $connectedCount connected now"
    (document.getElementById("users-people-n") as? HTMLElement)?.textContent = "${users.size} user${if (users.size == 1) "" else "s"}"

    if (users.isEmpty()) {
        listEl.innerHTML = """<span class="usr-mt">No users have signed in yet.</span>"""
        return
    }

    listEl.innerHTML = users.joinToString("") { personCard(it) }

    // Phase 267 (FR-267-2/3/4) — show the rest / show less, in place; the open set outlives re-renders.
    listEl.querySelectorAll(".users-more-toggle").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val kind = btn.getAttribute("data-kind") ?: return@addEventListener
                val userId = btn.getAttribute("data-user") ?: return@addEventListener
                val set = if (kind == "dev") expandedDeviceUsers else expandedSessionUsers
                val open = if (userId in set) { set.remove(userId); false } else { set.add(userId); true }
                (listEl.querySelector(""".users-more-rows[data-kind="$kind"][data-user="$userId"]""") as? HTMLElement)
                    ?.classList?.toggle("open", open)
                btn.textContent = if (open) "Show less" else (btn.getAttribute("data-closed") ?: "")
            }
        }
    }
    // Phase 259 (FR-259-7) — the history toggle; all rows start closed, nothing is remembered across loads.
    listEl.querySelectorAll("[data-vh]").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val id = btn.getAttribute("data-vh") ?: return@addEventListener
                val wrap = document.getElementById(id) as? HTMLElement ?: return@addEventListener
                val open = wrap.classList.toggle("open")
                btn.textContent = btn.textContent?.replace(if (open) "▾" else "▴", if (open) "▴" else "▾")
            }
        }
    }
    // DEB-7902 (FR-13) — *Details* per device; the open set lives for the page's lifetime.
    listEl.querySelectorAll(".usr-det-btn").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val id = btn.getAttribute("data-det") ?: return@addEventListener
                val panel = document.getElementById(id) as? HTMLElement ?: return@addEventListener
                val open = panel.classList.toggle("open")
                if (open) openDetails.add(id) else openDetails.remove(id)
                btn.textContent = "Details ${if (open) "▴" else "▾"}"
            }
        }
    }
    // DEB-7902 (FR-14) — the *Admin web sessions* fold; the open set outlives re-renders like the device list's.
    listEl.querySelectorAll(".users-fold-toggle").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val id = btn.getAttribute("data-fold") ?: return@addEventListener
                val userId = id.removePrefix("f-ses-")
                val open = document.getElementById(id)?.classList?.toggle("open") ?: return@addEventListener
                if (open) openSessionFolds.add(userId) else openSessionFolds.remove(userId)
                btn.textContent = "${btn.getAttribute("data-label")} ${if (open) "▴" else "▾"}"
            }
        }
    }
    listEl.querySelectorAll(".users-revoke-device").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val deviceId = btn.getAttribute("data-device") ?: return@addEventListener
                val userId = btn.getAttribute("data-user") ?: return@addEventListener
                if (!window.confirm("Revoke this device? It will need to sign in again.")) return@addEventListener
                scope.launch {
                    runCatching { dev.jellystructure.api.RaviloApi.revokeDevice(deviceId, userId) }
                    refreshUsersList(scope)
                }
            }
        }
    }
    listEl.querySelectorAll(".users-revoke-session").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val id = btn.getAttribute("data-id") ?: return@addEventListener
                val isCurrent = btn.getAttribute("data-current") == "true"
                val msg = if (isCurrent) "Revoke your OWN session? You will be signed out immediately."
                          else "Revoke this admin web session?"
                if (!window.confirm(msg)) return@addEventListener
                scope.launch {
                    runCatching { dev.jellystructure.api.RaviloApi.revokeSession(id) }
                    if (isCurrent) window.location.reload() else refreshUsersList(scope)
                }
            }
        }
    }
    listEl.querySelectorAll(".users-signout-all").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val userId = btn.getAttribute("data-user") ?: return@addEventListener
                if (!window.confirm("Sign this user out everywhere — every device AND every admin web session? This can't be undone.")) return@addEventListener
                scope.launch {
                    runCatching { dev.jellystructure.api.RaviloApi.signOutAll(userId) }
                    refreshUsersList(scope)
                }
            }
        }
    }
    // Phase 143 (design addendum) — "Recently watched" stays collapsed and unfetched until the admin
    // actually opens it: the one section that reads Jellyfin live, kept lazy per-user (never fanned
    // out across every user on this page's load).
    listEl.querySelectorAll(".users-history-toggle").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val userId = btn.getAttribute("data-user") ?: return@addEventListener
                val bodyEl = document.getElementById("history-body-$userId") as? HTMLElement ?: return@addEventListener
                val open = document.getElementById("f-hist-$userId")?.classList?.toggle("open") ?: return@addEventListener
                btn.textContent = "Recently watched ${if (open) "▴" else "▾"}"
                if (open && bodyEl.innerHTML.isBlank()) {
                    bodyEl.innerHTML = """<span class="usr-mt">Loading…</span>"""
                    scope.launch { loadUserHistory(userId, reset = true) }
                }
            }
        }
    }
    // Phase 269 (FR-269-9) — "Recommended for {name}": lazy like the history, one user at a time. Reads
    // the stored list (the database, never Jellyfin); *Rebuild now* is the one action.
    listEl.querySelectorAll(".users-recs-toggle").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val userId = btn.getAttribute("data-user") ?: return@addEventListener
                val name = btn.getAttribute("data-name") ?: ""
                val bodyEl = document.getElementById("recs-body-$userId") as? HTMLElement ?: return@addEventListener
                val open = document.getElementById("f-recs-$userId")?.classList?.toggle("open") ?: return@addEventListener
                btn.textContent = "Recommended for $name ${if (open) "▴" else "▾"}"
                if (open && bodyEl.innerHTML.isBlank()) {
                    bodyEl.innerHTML = """<span class="usr-mt">Loading…</span>"""
                    scope.launch { loadRecommendations(scope, userId, rebuild = false) }
                }
            }
        }
    }
    listEl.querySelectorAll(".users-history-more").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val userId = btn.getAttribute("data-user") ?: return@addEventListener
                scope.launch { loadUserHistory(userId, reset = false) }
            }
        }
    }
}
