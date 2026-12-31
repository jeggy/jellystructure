package dev.jellystructure.ui

import dev.jellystructure.api.EmptyResult
import dev.jellystructure.api.MediaApi
import dev.jellystructure.api.ProcessingApi
import dev.jellystructure.api.RunNowResult
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.model.ActivityFeature
import dev.jellystructure.model.ActivityHistory
import dev.jellystructure.model.ActivityRun
import dev.jellystructure.model.ActivityRunLog
import dev.jellystructure.model.ActivitySubtitleFix
import dev.jellystructure.model.ActivityView
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent

private fun isPhoneNow(): Boolean = js("window.matchMedia('(max-width: 640px)').matches")
private fun clockNowMs(): Double = js("Date.now()")

private val liveJson = Json { ignoreUnknownKeys = true }

/**
 * DEB-2197 (DEB-1664, FR-7, FR-8, FR-12) — Activity ▸ Now · Schedule · History. Every value on it is the server's (FR-12.1): the nine features'
 * summaries and the run card arrive over `/ws` as `processing_feature` and `processing_run` when they change, a first `GET` seeds the page and a
 * reconnect seeds it again. Nothing here polls, and nothing here is arithmetic over a list.
 *
 * What the page keeps is only what is the page's own: which tab is open, whether the socket is up, when the last push arrived (the offline note says
 * how old it is), which reason is open, and which run's log is shown.
 */
internal class ActivityLive(private val container: Element, private val scope: CoroutineScope, private val gen: () -> Boolean) {
    private val features = LinkedHashMap<String, ActivityFeature>()
    private var run = ActivityRun()
    private var holdingText: String? = null
    /** DEB-6732 (FR-3) — the subtitle groups being fixed through Bazarr, as the server last said. */
    private var subtitleFixes: List<ActivitySubtitleFix> = emptyList()
    /** A fix event arrived while the seeding `GET` was in flight: that answer may be older than the event, so ask once more. */
    private var seedAgain = false
    private var seeded = false
    private var online = false
    private var lastPushMs = 0.0
    /** Features whose summary an event delivered since the seeding `GET` was asked for: the event is newer than what the `GET` answers. */
    private val fresh = HashSet<String>()
    private var runFresh = false
    private var seeding = false

    private var tab = "now"
    private var openWhy: String? = null
    private var history: ActivityHistory? = null
    private var openRunId: String? = null
    private var runLog: ActivityRunLog? = null
    private var errorsOnly = false
    private var phone = isPhoneNow()
    private var logReload: Job? = null
    private var staleTick: Job? = null
    private var emptyFor: String? = null

    private fun el(id: String) = container.querySelector("#$id") as? HTMLElement

    // ── start ───────────────────────────────────────────────────────────────────────────────────────────────────────

    fun start(initialTab: String) {
        tab = initialTab
        container.addEventListener("click") { e -> onClick(e) }
        container.addEventListener("mouseover") { e -> onHover(e, true) }
        container.addEventListener("mouseout") { e -> onHover(e, false) }
        container.addEventListener("focusin") { e -> onHover(e, true) }
        container.addEventListener("focusout") { e -> onHover(e, false) }
        container.addEventListener("keydown") { e ->
            val k = e as? KeyboardEvent ?: return@addEventListener
            val t = k.target as? HTMLElement ?: return@addEventListener
            if ((k.key == "Enter" || k.key == " ") && t.getAttribute("data-act") != null && t.tagName != "BUTTON" && t.tagName != "A") { k.preventDefault(); t.click() }
        }
        window.addEventListener("resize", { _: Event ->
            val now = isPhoneNow()
            if (now != phone) { phone = now; openWhy = null; render() }
        })
        render()
        if (initialTab == "history") loadHistory()
    }

    /** DEB-6732 (FR-6) — *Open log* on the Subtitles page lands on History with this run's log open. */
    /** DEB-6817 — a run picked by the URL (*Open log* on the Subtitles page): its log is under the whole History list, so the first draw of it scrolls it into view. */
    private var scrollToLog = false

    fun openRun(runId: String) { openRunId = runId; scrollToLog = true }

    fun showTab(next: String) {
        tab = next
        openWhy = null
        render()
        if (next == "history") loadHistory()
    }

    // ── what the server tells it ────────────────────────────────────────────────────────────────────────────────────

    /** The socket is up (FR-12.2): seed from the `GET`, then follow the pushes. Called on every (re)connect, so a reconnect re-seeds. */
    fun connected() {
        online = true
        staleTick?.cancel(); staleTick = null
        fresh.clear(); runFresh = false
        seed()
        render()
    }

    /** The socket is gone (FR-7.4): everything stays as it was, says how old it is, and every control is off. */
    fun disconnected() {
        online = false
        openWhy = null
        render()
        staleTick?.cancel()
        staleTick = scope.launch {
            while (gen() && !online) { delay(1_000); if (!online) renderOffline() }
        }
    }

    private fun seed() {
        if (seeding) return
        seeding = true
        scope.launch {
            val view = ProcessingApi.activity()
            seeding = false
            if (!gen()) return@launch
            if (view == null) { if (!seeded) render(); return@launch }
            apply(view)
            if (seedAgain) { seedAgain = false; seed() }
        }
    }

    /** The `GET`'s answer fills in what no event has already updated: an event that arrived while it was in flight is the newer. */
    private fun apply(view: ActivityView) {
        for (f in view.features) if (f.id !in fresh) features[f.id] = f
        if (!runFresh) run = view.run
        holdingText = view.holdingText
        subtitleFixes = view.subtitleFixes
        seeded = true
        lastPushMs = clockNowMs()
        render()
    }

    fun onMessage(raw: String) {
        val event = runCatching { liveJson.decodeFromString<JobEvent>(raw) }.getOrNull() ?: return
        when (event) {
            is JobEvent.ProcessingFeatureChanged -> {
                features[event.feature.id] = event.feature
                fresh += event.feature.id
                lastPushMs = clockNowMs()
                seeded = seeded || features.size >= 9
                render()
            }
            is JobEvent.ProcessingRunChanged -> {
                val before = run
                run = event.run
                runFresh = true
                lastPushMs = clockNowMs()
                render()
                if (tab == "history" && (before.jobId != run.jobId || before.state != run.state)) loadHistory(keepLog = true)
            }
            // DEB-6732 (FR-2, FR-3) — a subtitle was finished or the run ended: the card is read again, and so is History if it is the open tab.
            is JobEvent.SubtitleFixChanged -> {
                if (seeding) seedAgain = true else seed()
                if (tab == "history") loadHistory(keepLog = true)
            }
            is JobEvent.LogLine -> if (tab == "history" && event.runId != null && event.runId == openRunId) reloadLogSoon()
            else -> {}
        }
    }

    // ── History ─────────────────────────────────────────────────────────────────────────────────────────────────────

    private fun loadHistory(keepLog: Boolean = false) {
        scope.launch {
            val h = ProcessingApi.history() ?: return@launch
            if (!gen()) return@launch
            history = h
            if (openRunId == null || !keepLog) {
                if (openRunId == null) openRunId = h.entries.firstOrNull { it.kind == "run" }?.runId
            }
            render()
            openRunId?.let { loadLog(it) }
        }
    }

    private fun loadLog(runId: String) {
        scope.launch {
            val log = ProcessingApi.runLog(runId) ?: return@launch
            if (!gen() || openRunId != runId) return@launch
            runLog = log
            renderHistoryLog()
            val card = el("act-log-card")
            if (scrollToLog && card != null && card.style.display != "none" && tab == "history") { scrollToLog = false; dev.jellystructure.scrollIntoViewSmooth(card) }
        }
    }

    /** A line was logged for the run that is open: read its log again, no more than once a second. */
    private fun reloadLogSoon() {
        if (logReload?.isActive == true) return
        logReload = scope.launch { delay(1_000); openRunId?.let { loadLog(it) } }
    }

    // ── render ──────────────────────────────────────────────────────────────────────────────────────────────────────

    private fun render() {
        if (!gen()) return
        val sub = when (tab) {
            "schedule" -> "Every feature, when it last ran, when it runs next, and what is waiting. Nothing here is a guess: each value is the one the server sent."
            "history" -> "Past runs, and the log of the one you pick."
            else -> """What is running now, and what is waiting to be read. Every feature's schedule — including the ones that run inside the run and have nothing waiting — is on <a href="#/activity?view=schedule" data-act="tab" data-tab="schedule">Schedule</a>."""
        }
        el("act-sub")?.innerHTML = sub
        listOf("now", "schedule", "history").forEach { t -> el("view-$t")?.style?.display = if (t == tab) "" else "none" }
        when (tab) {
            "now" -> { renderOffline(); renderRun(); renderSubtitleFixes(); renderQueued() }
            "schedule" -> renderSchedule()
            "history" -> renderHistory()
        }
        reapplyWhy()
    }

    private val offlineWhy = "Reconnecting… nothing here can be started until this page is live again."

    private fun ageText(): String {
        val s = ((clockNowMs() - lastPushMs) / 1000).toLong().coerceAtLeast(0)
        return when { lastPushMs == 0.0 -> "the page opened"; s < 90 -> "$s s ago"; s < 5400 -> "${s / 60} min ago"; else -> "${s / 3600} h ago" }
    }

    private fun renderOffline() {
        val host = el("act-offline") ?: return
        if (online) { host.innerHTML = ""; return }
        host.innerHTML = """<div class="pf-offline"><span>◴</span><div>Reconnecting… Nothing below has changed since <b>${ageText()}</b>, so treat every count as that old. Nothing has stopped at the server — but nothing here can be started from this page until it is back, so the controls are off.</div></div>"""
        // The run card's own age line moves with the clock while the socket is down.
        el("act-run-age")?.textContent = "As of the last push, ${ageText()}. It may have finished since."
    }

    private fun badge(kind: String, text: String) = """<span class="badge $kind">${text.esc()}</span>"""

    /** A control that can act, or one that cannot — shown, disabled, with its reason (FR-11) on hover, focus and tap. Offline disables everything, with that reason. */
    private fun button(label: String, act: String, id: String, enabled: Boolean, why: String?, primary: Boolean = false, key: String = "$act:$id"): String {
        val live = online && enabled
        val reason = if (!online) offlineWhy else why
        if (live) return """<span class="btn sm${if (primary) " primary" else ""}" role="button" tabindex="0" data-act="$act" data-id="${id.esc()}">${label.esc()}</span>"""
        return """<span class="rr-wrap"><span class="btn sm dis${if (primary) " primary" else ""}" role="button" tabindex="0" aria-disabled="true" data-why="${key.esc()}" data-why-text="${(reason ?: "").esc()}">${label.esc()}</span></span>"""
    }

    /** DEB-11747 (DEB-11476, FR-1, FR-13.2) — the door to a feature's own page. A link, not a button: it navigates, and it adds no weight to Now. */
    private fun door(featureId: String) = """<a class="fpg-open" href="#/activity?feature=${featureId.esc()}" data-act="door">Open<span aria-hidden="true">&nbsp;›</span></a>"""

    private fun dotOf(state: String) = when (state) { "running" -> "busy"; "bad" -> "bad"; "idle", "ok", "done", "queued" -> "ok"; else -> "" }

    private fun renderRun() {
        val host = el("act-run") ?: return
        val stale = if (online) "" else " pf-stale"
        if (run.state == "none") {
            host.innerHTML = """<div class="card$stale" style="margin-bottom:16px"><div style="font-weight:600;font-size:1.02rem">No scan is running</div>
              <div class="tiny muted" style="margin-top:3px">A scan started from Scan library, or a feature's <i>Run now</i> on Schedule, shows here while it runs.</div></div>"""
            return
        }
        val badgeKind = when (run.state) { "running", "holding" -> "warn"; "cancelled" -> "flat"; else -> "ok" }
        val actions = when (run.state) {
            "running", "holding" -> button("Cancel run", "cancel-run", run.jobId ?: "", true, null) +
                (if (run.canRunAnyway) button("Run anyway", "run-anyway", run.jobId ?: "", true, null) else "")
            "cancelled" -> button("Continue scan", "resume", run.jobId ?: "", run.canResume, run.resumeReason, primary = true)
            else -> ""
        }
        val sub = if (online) run.sub else "As of the last push, ${ageText()}. It may have finished since."
        val lines = if (!online) "" else run.lines.joinToString("") { l ->
            val tail = when {
                l.state == "holding" -> "${badge("warn", l.chip ?: "Holding")} ${l.text.esc()}"
                l.chip != null -> "${l.text.esc()} · ${badge("info", l.chip!!)}"
                else -> l.text.esc()
            }
            """<div class="lane fpg-dl"><div class="dot ${dotOf(l.state)}"></div><div><div class="t">${l.name.esc()}</div><div class="s">$tail</div></div><div class="acts">${door(l.featureId)}</div></div>"""
        }
        val shownBadge = if (online) badge(badgeKind, run.badge) else badge("flat", "last seen ${run.badge.lowercase()}")
        val linesHtml = if (lines.isEmpty()) "" else "<div class=\"pf-queued\">$lines</div>"
        host.innerHTML = """<div class="card${if (run.state == "cancelled") " pf-warn" else ""}$stale" style="margin-bottom:16px">
            <div class="row center" style="margin-bottom:${if (lines.isEmpty()) "0" else "12px"}">
              <div class="fill"><div style="font-weight:600;font-size:1.02rem">${run.title.esc()}</div>
                <div class="tiny muted" id="act-run-age" style="margin-top:3px">${sub.esc()}</div></div>
              $shownBadge<span style="display:inline-flex;gap:8px;margin-left:10px">$actions</span>
            </div>
            $linesHtml
          </div>"""
    }

    /** DEB-6732 (FR-3) — Fixing subtitles through Bazarr, in the AI card's shape: one line per group, and no card at all with nothing running. */
    private fun renderSubtitleFixes() {
        val host = el("act-subfix") ?: return
        if (subtitleFixes.isEmpty()) { host.innerHTML = ""; return }
        val stale = if (online) "" else " pf-stale"
        val lanes = subtitleFixes.joinToString("") { f ->
            """<div class="lane"><div class="dot busy"></div><div><div class="t">${f.label.esc()} · ${f.action.esc()}</div>
              <div class="s">${f.done + f.notDone} of ${f.total} · ${f.done} done · ${f.notDone} not done · <a href="#/subtitles?fit=${f.group.esc()}">Open the group</a></div></div></div>"""
        }
        host.innerHTML = """<div class="card$stale" style="margin-bottom:16px"><div class="row center" style="gap:10px;flex-wrap:wrap"><h4 style="margin:0">Fixing subtitles through Bazarr</h4></div>
            <hr class="dash" style="margin:10px 0 4px"><div class="pf-queued" style="border-top:none;margin-top:0">$lanes</div></div>"""
    }

    private fun renderQueued() {
        val host = el("act-queued") ?: return
        val rows = features.values.filter { it.queuesWork }
        val stale = if (online) "" else " pf-stale"
        val body = if (!seeded) """<div class="tiny muted" style="padding:14px 0">Loading…</div>"""
        else rows.joinToString("") { f ->
            val sub = when (f.state) {
                "holding" -> "${badge("warn", "Holding")} ${f.line.esc()}"
                else -> f.line.esc()
            }
            val prog = if (f.state == "running" && f.pct != null) "<div class=\"prog\"><i style=\"width:${f.pct}%\"></i></div>" else ""
            val acts = button("Run now", "run", f.id, f.canRun, f.runReason) + button("Empty", "empty", f.id, f.canEmpty, f.emptyReason) + door(f.id)
            """<div class="lane"><div class="dot ${dotOf(f.state)}"></div><div><div class="t">${f.name.esc()}</div><div class="s">$sub</div>$prog</div><div class="acts">$acts</div></div>"""
        }
        host.innerHTML = """<div class="card" style="margin-bottom:16px"><h3 style="font-size:1.05rem">Queued work</h3>
            <div class="tiny muted" style="margin-bottom:6px">The four features that queue work, and what is waiting for each. <i>Empty</i> clears only that feature's waiting work. A feature that is holding is waiting for a TV, not stuck.</div>
            <div class="pf-queued$stale">$body</div></div>"""
    }

    private fun renderSchedule() {
        val host = el("act-sched") ?: return
        if (!seeded) { host.innerHTML = """<div class="card"><div class="tiny muted">Loading…</div></div>"""; return }
        val stale = if (online) "" else " pf-stale"
        val all = features.values.toList()
        val cards = if (phone) all.joinToString("") { schedCard(it) } else ""
        val rows = if (phone) "" else all.joinToString("") { schedRow(it) }
        val body = if (phone) "<div class=\"sched-cards$stale\">$cards</div>"
        else "<table class=\"sched$stale\"><thead><tr><th>Feature</th><th>Every</th><th>Last ran</th><th>Next</th><th>Waiting</th><th></th></tr></thead><tbody>$rows</tbody></table>"
        host.innerHTML = """<div class="card">$body</div>
            <div class="tiny muted" style="margin-top:14px"><i>Empty</i> removes that feature's waiting work and never stops what is running. It asks once and cannot be undone.</div>"""
    }

    private fun dash(s: String) = if (s.isBlank()) "—" else s.esc()

    private fun schedActions(f: ActivityFeature) =
        button("Run now", "run", f.id, f.canRun, f.runReason, key = "sched-run:${f.id}") +
            (if (f.queuesWork) button("Empty", "empty", f.id, f.canEmpty, f.emptyReason, key = "sched-empty:${f.id}") else "") + door(f.id)

    private fun schedRow(f: ActivityFeature): String {
        val off = f.state == "off"
        val sub = when {
            f.locked -> """<div class="sub">always on</div>"""
            off -> """<div class="sub"><a href="#/settings?tab=processing">Off in Settings →</a></div>"""
            f.state == "unavailable" -> """<div class="sub">${(f.runReason ?: "").esc()}</div>"""
            else -> ""
        }
        val note = f.everyNote?.takeIf { !f.locked && !off }?.let { "<div class=\"sub\">${it.esc()}</div>" } ?: ""
        return """<tr class="${if (off) "off" else ""}"><td><div class="f">${f.name.esc()}</div>$sub</td>
            <td>${if (off) "—" else dash(f.every)}$note</td>
            <td>${dash(f.lastRan)}</td><td>${dash(f.next)}</td><td class="num">${dash(f.waitingText)}</td>
            <td><div class="acts">${schedActions(f)}</div></td></tr>"""
    }

    private fun schedCard(f: ActivityFeature): String {
        val chip = when (f.state) {
            "running" -> badge("warn", "Running"); "holding" -> badge("warn", "Holding"); "off" -> badge("flat", "Off")
            "unavailable" -> badge("flat", "Unavailable"); else -> badge("ok", "On")
        }
        val off = f.state == "off"
        return """<div class="sched-card"><div class="r1"><span class="f">${f.name.esc()}</span>$chip</div>
            <dl class="kv"><dt>Every</dt><dd>${if (off) "—" else dash(f.every)}</dd><dt>Last ran</dt><dd>${dash(f.lastRan)}</dd>
            <dt>Next</dt><dd>${dash(f.next)}</dd><dt>Waiting</dt><dd>${dash(f.waitingText)}</dd></dl>
            <div class="acts">${schedActions(f)}</div></div>"""
    }

    private fun renderHistory() {
        val host = el("act-hist") ?: return
        val h = history
        if (h == null) { host.innerHTML = """<div class="card"><div class="tiny muted">Loading…</div></div>"""; return }
        val stale = if (online) "" else " pf-stale"
        val rows = if (h.entries.isEmpty()) "<div class=\"tiny muted\" style=\"padding:10px 0\">Nothing has run yet.</div>" else h.entries.joinToString("") { e ->
            val cls = if (e.runId == openRunId) "btn sm primary" else "btn sm"
            val open = if (e.kind == "run" && e.runId != null) "<span class=\"$cls\" role=\"button\" tabindex=\"0\" data-act=\"log\" data-id=\"${e.runId.esc()}\">Open log</span>" else ""
            "<div class=\"lane\"><div class=\"dot ${dotOf(e.state)}\"></div><div><div class=\"t\">${e.title.esc()}</div><div class=\"s\">${e.line.esc()}</div></div><div class=\"acts\">$open</div></div>"
        }
        host.innerHTML = """<div class="card$stale" style="margin-bottom:16px"><div class="pf-queued" style="border-top:none;margin-top:0">$rows</div></div>
            <div class="card" id="act-log-card"></div>"""
        renderHistoryLog()
    }

    private fun renderHistoryLog() {
        val card = el("act-log-card") ?: return
        val log = runLog
        if (log == null || openRunId == null) {
            card.style.display = "none"
            return
        }
        card.style.display = ""
        val lines = log.lines.filter { !errorsOnly || it.level == "error" || it.level == "warn" }
        val none = if (errorsOnly) "No warnings or errors in this run." else "This run logged nothing."
        val rows = lines.joinToString("") { l ->
            val who = l.who?.let { "<b>${it.esc()}</b> · " } ?: ""
            "<div><span class=\"run\">${dev.jellystructure.formatClock(l.ts.toString()).esc()}</span> $who${l.text.esc()}</div>"
        }
        val body = if (lines.isEmpty()) "<div class=\"tiny muted\">$none</div>" else "<div class=\"logbox\">$rows</div>"
        card.innerHTML = """<div class="row center" style="margin-bottom:12px;gap:10px;flex-wrap:wrap"><h3 style="font-size:1.02rem;margin:0">${log.title.esc()}</h3><span class="spacer"></span>
            <label style="display:flex;align-items:center;gap:7px;cursor:pointer;font-size:.82rem" data-act="errors-only"><span class="toggle${if (errorsOnly) " on" else ""}"></span> Errors only</label>
            ${button("Clear log", "clear-log", "", true, null)}</div>$body"""
    }

    // ── a reason, on hover, focus and tap (FR-11) ───────────────────────────────────────────────────────────────────

    private fun onHover(e: Event, over: Boolean) {
        val t = (e.target as? Element)?.closest("[data-why]") as? HTMLElement
        if (over) { if (t != null) showWhy(t, sticky = false) }
        else if (t != null && openWhy == t.getAttribute("data-why") && !stickyWhy) hideWhy()
    }

    private var stickyWhy = false

    private fun hideWhy() { openWhy = null; stickyWhy = false; container.querySelectorAll(".pf-pop, .pf-why-line").let { n -> (0 until n.length).forEach { (n.item(it) as? Element)?.remove() } } }

    /** On a wide screen a popover beside the control; at phone width (≤ 640 px) a line directly under its row, which a popover has nowhere to go for (FR-11). */
    private fun showWhy(btn: HTMLElement, sticky: Boolean) {
        val key = btn.getAttribute("data-why") ?: return
        val text = btn.getAttribute("data-why-text") ?: return
        container.querySelectorAll(".pf-pop, .pf-why-line").let { n -> (0 until n.length).forEach { (n.item(it) as? Element)?.remove() } }
        openWhy = key
        stickyWhy = sticky
        if (text.isBlank()) return
        if (phone) {
            val row = btn.closest(".lane, .sched-card, tr") ?: return
            val line = document.createElement("div") as HTMLElement
            line.className = "pf-why-line tiny muted"
            line.setAttribute("role", "status")
            line.setAttribute("style", "padding:6px 2px 0;grid-column:1 / -1")
            line.textContent = text
            row.appendChild(line)
        } else {
            val wrap = btn.closest(".rr-wrap") ?: return
            val pop = document.createElement("div") as HTMLElement
            pop.className = "pf-pop"
            pop.setAttribute("role", "status")
            pop.textContent = text
            wrap.appendChild(pop)
        }
    }

    private fun reapplyWhy() {
        val key = openWhy ?: return
        val btn = container.querySelectorAll("[data-why]").let { n -> (0 until n.length).mapNotNull { n.item(it) as? HTMLElement }.firstOrNull { it.getAttribute("data-why") == key } }
        if (btn == null) { openWhy = null; return }
        showWhy(btn, stickyWhy)
    }

    // ── what a click does ───────────────────────────────────────────────────────────────────────────────────────────

    private fun onClick(e: Event) {
        val target = e.target as? Element ?: return
        val why = target.closest("[data-why]") as? HTMLElement
        if (why != null) { if (openWhy == why.getAttribute("data-why") && stickyWhy) hideWhy() else showWhy(why, sticky = true); return }
        val el = target.closest("[data-act]") as? HTMLElement ?: return
        val id = el.getAttribute("data-id") ?: ""
        when (el.getAttribute("data-act")) {
            "tab" -> { e.preventDefault(); selectTab(el.getAttribute("data-tab") ?: "now") }
            // The link itself navigates; this only remembers which tab it was on, so *← Activity* returns there (FR-1.4).
            "door" -> ActivityNav.from = if (tab == "schedule") "schedule" else "now"
            "run" -> runNow(id)
            "empty" -> openEmpty(id)
            "empty-go" -> confirmEmpty()
            "empty-cancel" -> closeEmpty()
            "cancel-run" -> scope.launch { MediaApi.cancelScan().let { if (!it.ok) ScanToasts.problem("The run did not stop — try again.") } }
            "run-anyway" -> scope.launch { if (!MediaApi.runPipelineAnyway(id)) ScanToasts.problem("Run anyway did not go through — try again.") }
            "resume" -> scope.launch {
                val r = ScanToasts.resume(id.ifBlank { null })
                if (!r.ok) ScanToasts.problem(r.reason ?: "The scan didn't continue.")
            }
            "log" -> { openRunId = id; runLog = null; render(); loadLog(id) }
            "errors-only" -> { e.preventDefault(); errorsOnly = !errorsOnly; renderHistoryLog() }
            "clear-log" -> if (window.confirm("Clear the entire activity log?")) scope.launch {
                ProcessingApi.clearLog()
                openRunId = null; runLog = null
                loadHistory()
            }
        }
    }

    /** The tab control belongs to the page shell; this asks it to switch so the URL and the control follow. */
    var selectTab: (String) -> Unit = { showTab(it) }

    private fun runNow(id: String) {
        val f = features[id] ?: return
        if (!online || !f.canRun) return
        scope.launch {
            when (val r = ProcessingApi.runNow(id)) {
                is RunNowResult.Started -> ScanToasts.notice(r.text.ifBlank { "Started ${f.name}." })
                is RunNowResult.Refused -> ScanToasts.problem(r.reason)
                RunNowResult.Failed -> ScanToasts.problem("Couldn't start ${f.name} — nothing was started.")
            }
        }
    }

    // ── Empty's one confirmation (FR-8.3) ───────────────────────────────────────────────────────────────────────────

    private fun openEmpty(id: String) {
        val f = features[id] ?: return
        if (!online || !f.canEmpty || f.emptyTitle == null) return
        closeEmpty()
        emptyFor = id
        val scrim = document.createElement("div") as HTMLElement
        scrim.id = "act-empty-scrim"
        scrim.className = "pf-scrim pfx open"
        scrim.setAttribute("role", "dialog")
        scrim.setAttribute("aria-modal", "true")
        scrim.setAttribute("aria-label", f.emptyTitle!!)
        scrim.innerHTML = """<div class="pf-confirm"><h3>${f.emptyTitle!!.esc()}</h3>
            <p><b>${(f.emptyBody ?: "").esc()}</b></p><p>${(f.emptyKeep ?: "").esc()}</p>
            <div class="row center" style="margin-top:16px"><span class="spacer" style="flex:1"></span>
              <span class="btn sm ghost" role="button" tabindex="0" data-act="empty-cancel">Cancel</span>
              <span class="btn sm bad" role="button" tabindex="0" data-act="empty-go" style="margin-left:8px">Empty queue</span></div></div>"""
        scrim.addEventListener("click") { ev ->
            if (ev.target == scrim) { closeEmpty(); return@addEventListener }
            val a = (ev.target as? Element)?.closest("[data-act]") as? HTMLElement ?: return@addEventListener
            when (a.getAttribute("data-act")) { "empty-cancel" -> closeEmpty(); "empty-go" -> confirmEmpty() }
            ev.stopPropagation()
        }
        scrim.addEventListener("keydown") { ev ->
            val k = ev as? KeyboardEvent ?: return@addEventListener
            if (k.key == "Escape") closeEmpty()
            val t = k.target as? HTMLElement ?: return@addEventListener
            if ((k.key == "Enter" || k.key == " ") && t.getAttribute("data-act") != null) { k.preventDefault(); t.click() }
        }
        document.body?.appendChild(scrim)
        scrim.setAttribute("tabindex", "-1")
        scrim.focus()
    }

    private fun closeEmpty() {
        document.getElementById("act-empty-scrim")?.remove()
        emptyFor = null
    }

    private fun confirmEmpty() {
        val id = emptyFor ?: return
        closeEmpty()
        val f = features[id]
        scope.launch {
            when (val r = ProcessingApi.empty(id)) {
                is EmptyResult.Done -> {
                    r.emptied.feature?.let { features[it.id] = it; fresh += it.id }
                    lastPushMs = clockNowMs()
                    render()
                    ScanToasts.notice(r.emptied.text)
                    if (tab == "history") loadHistory(keepLog = true)
                }
                is EmptyResult.Refused -> ScanToasts.problem(r.reason)
                EmptyResult.Failed -> ScanToasts.problem("Couldn't empty ${f?.name ?: "the queue"} — nothing was removed.")
            }
        }
    }
}
