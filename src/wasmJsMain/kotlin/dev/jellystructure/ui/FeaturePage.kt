package dev.jellystructure.ui

import dev.jellystructure.Router
import dev.jellystructure.api.FeatureActionResult
import dev.jellystructure.api.FeatureDetailRead
import dev.jellystructure.api.MediaApi
import dev.jellystructure.api.ProcessingApi
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.model.FeatureDetail
import dev.jellystructure.model.FeatureFailedItem
import dev.jellystructure.model.FeaturePart
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.WebSocket
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent

private fun clockMs(): Double = js("Date.now()")
private val featureJson = Json { ignoreUnknownKeys = true; classDiscriminator = "type" }

private var featureSocket: WebSocket? = null

/** Which render of the page a socket or a clock belongs to: Activity draws over it, or another route does, and the old one must stop by itself. */
private var featureGen = 0

/** DEB-11747 (DEB-11476, FR-1.4) — the tab a door was pressed on, so *← Activity* returns to it. A dock door or a direct URL leaves it at Now. */
internal object ActivityNav {
    var from = "now"
}

/** Closes the feature page's socket, which is also its unsubscribe: the server forgets a socket's feature when it goes (FR-12.2). */
internal fun closeFeaturePage() {
    featureGen++
    featureSocket?.let { ws ->
        featureSocket = null
        runCatching { ws.send("""{"type":"unsubscribe_feature_detail"}""") }
        ws.close()
    }
}

/**
 * DEB-11747 (DEB-11476, FR-2 to FR-11) — one processing feature's own page, `#/activity?feature={id}`. One template for all nine: Header · Now · Parts · Failed ·
 * Waiting · Log, a block with nothing to say is not drawn.
 *
 * Every value on it is the server's (FR-2.3, FR-12.1): a `GET /api/processing/{feature}/detail` seeds it, the page subscribes to that feature over `/ws` and
 * `processing_feature_detail` follows, and a reconnect seeds it again. Nothing here polls, estimates or does arithmetic over a list, and a press on *Retry* or *Cancel* moves
 * nothing by itself: the row moves when the server pushes the result.
 *
 * What the page keeps is only its own: whether the socket is up, when the last detail arrived (the offline note says how old it is), which reason is open and the
 * *Errors only* switch.
 *
 * [onUnknown] is called when [featureId] is no feature, so Activity can show Now with one line saying so (FR-1.5); nothing of the page is drawn.
 */
internal fun renderFeaturePage(container: Element, scope: CoroutineScope, featureId: String, onUnknown: () -> Unit) {
    closeFeaturePage()
    val gen = featureGen
    container.innerHTML = """<div class="pfx fpg" id="act-pfx"><div class="tiny muted" style="padding:14px 0">Loading…</div></div>"""
    scope.launch {
        when (val read = ProcessingApi.featureDetail(featureId)) {
            is FeatureDetailRead.Unknown -> if (gen == featureGen) onUnknown()
            is FeatureDetailRead.Found -> if (gen == featureGen) FeaturePage(container, scope, featureId, gen).start(read.detail)
            FeatureDetailRead.Failed -> if (gen == featureGen) FeaturePage(container, scope, featureId, gen).start(null)
        }
    }
}

private class FeaturePage(private val container: Element, private val scope: CoroutineScope, private val featureId: String, private val gen: Int) {
    private var detail: FeatureDetail? = null
    private var online = false
    private var lastPushMs = 0.0
    private var openWhy: String? = null
    private var errorsOnly = false
    private var emptyOpen = false
    private var seeding = false
    /** A push arrived while the seeding `GET` was in flight: the push is newer than the answer. */
    private var pushedSince = false
    private var staleTick: Job? = null
    private var lastHtml = ""
    private val offlineWhy = "Reconnecting… nothing here can be started until this page is live again."

    private fun showing() = gen == featureGen && container.querySelector("#act-pfx") != null

    fun start(first: FeatureDetail?) {
        detail = first
        if (first != null) lastPushMs = clockMs()
        // `container` outlives this render, so an older render's listeners are still on it: they do nothing, and this page's attributes are its own (`data-fp-*`)
        // so no other page's handler reads them.
        container.addEventListener("click") { e -> if (showing()) onClick(e) }
        container.addEventListener("keydown") { e ->
            if (!showing()) return@addEventListener
            val k = e as? KeyboardEvent ?: return@addEventListener
            val t = k.target as? HTMLElement ?: return@addEventListener
            if ((k.key == "Enter" || k.key == " ") && t.getAttribute("data-fp") != null && t.tagName != "BUTTON" && t.tagName != "A") { k.preventDefault(); t.click() }
        }
        // The page ends when the route no longer names this feature: the socket closes, which unsubscribes. A listener of an older render does nothing.
        window.addEventListener("hashchange", { _: Event ->
            if (gen == featureGen && !(Router.currentPath() == "/activity" && Router.currentQuery()["feature"] == featureId)) closeFeaturePage()
        })
        render()
        connect(0)
    }

    // ── the socket ──────────────────────────────────────────────────────────────────────────────────────────────────

    /** One socket for the page. `onopen` subscribes and seeds, so a reconnect re-seeds (FR-12.2); `onclose` turns every value old and every control off and opens it again after a growing pause. */
    private fun connect(attempt: Int) {
        if (!showing()) return
        val proto = if (window.location.protocol == "https:") "wss" else "ws"
        val ws = WebSocket("$proto://${window.location.host}/ws")
        featureSocket = ws
        var opened = false
        ws.onopen = { _: Event ->
            opened = true
            ws.send("""{"type":"subscribe_feature_detail","feature":"${featureId.esc()}"}""")
            connected()
        }
        ws.onmessage = { ev -> onMessage(ev.data.toString()) }
        ws.onclose = { _: Event ->
            if (showing() && featureSocket == ws) {
                disconnected()
                scope.launch {
                    delay(((if (opened) 0 else attempt) + 1).coerceAtMost(5) * 1_000L)
                    if (showing()) connect(if (opened) 0 else attempt + 1)
                }
            }
        }
        ws.onerror = { _: Event -> }
    }

    private fun connected() {
        online = true
        staleTick?.cancel(); staleTick = null
        pushedSince = false
        seed()
        render()
    }

    private fun disconnected() {
        online = false
        openWhy = null
        render()
        staleTick?.cancel()
        staleTick = scope.launch { while (showing() && !online) { delay(1_000); if (!online) render() } }
    }

    private fun seed() {
        if (seeding) return
        seeding = true
        scope.launch {
            val read = ProcessingApi.featureDetail(featureId)
            seeding = false
            if (!showing()) return@launch
            if (read is FeatureDetailRead.Found && !pushedSince) take(read.detail)
        }
    }

    private fun onMessage(raw: String) {
        val event = runCatching { featureJson.decodeFromString<JobEvent>(raw) }.getOrNull() ?: return
        if (event is JobEvent.ProcessingFeatureDetailChanged && event.detail.id == featureId) { pushedSince = true; take(event.detail) }
    }

    private fun take(d: FeatureDetail) {
        detail = d
        lastPushMs = clockMs()
        render()
    }

    // ── draw ────────────────────────────────────────────────────────────────────────────────────────────────────────

    private fun ageText(): String {
        val s = ((clockMs() - lastPushMs) / 1000).toLong().coerceAtLeast(0)
        return when { lastPushMs == 0.0 -> "the page opened"; s < 90 -> "$s s ago"; s < 5400 -> "${s / 60} min ago"; else -> "${s / 3600} h ago" }
    }

    private fun badge(kind: String, text: String) = """<span class="badge $kind">${text.esc()}</span>"""

    /** FR-3.2 — the one state chip. */
    private fun chip(d: FeatureDetail): String {
        val (kind, text) = when (d.state) {
            "running" -> "warn" to "Running"
            "holding" -> "warn" to "Holding for a TV"
            "waiting" -> "info" to "Waiting"
            "off" -> "flat" to "Off"
            "unavailable" -> "flat" to "Unavailable"
            else -> "ok" to "Idle"
        }
        return if (online) badge(kind, text) else badge("flat", "last seen ${text.lowercase()}")
    }

    /** A control that can act, or one that cannot — shown, disabled, with its reason on press (FR-3.3). Offline disables every one, with that reason. */
    private fun button(label: String, act: String, data: String, enabled: Boolean, why: String?, key: String, primary: Boolean = false, ghost: Boolean = false): String {
        val cls = "btn sm${if (primary) " primary" else ""}${if (ghost) " ghost" else ""}"
        if (online && enabled) return """<span class="$cls" role="button" tabindex="0" data-fp="$act" data-fp-id="${data.esc()}">${label.esc()}</span>"""
        val reason = if (!online) offlineWhy else why.orEmpty()
        return """<span class="rr-wrap"><span class="$cls dis" role="button" tabindex="0" aria-disabled="true" data-fp-why="${key.esc()}" data-fp-why-text="${reason.esc()}">${label.esc()}</span></span>"""
    }

    private fun header(d: FeatureDetail): String {
        val c = d.controls
        val run = if (c.runAnyway) button("Run anyway", "run-anyway", c.runAnywayJobId ?: "", true, null, "run")
        else button("Run now", "run", d.id, c.canRun, c.runReason, "run")
        val empty = if (d.waiting.canCancel) button("Empty", "empty", d.id, c.canEmpty, c.emptyReason, "empty") else ""
        val cancelRun = if (c.canCancelRun) button("Cancel run", "cancel-run", "", true, null, "cancel-run") else ""
        val settings = if (c.settingsLink) """<a class="fpg-set" href="#/settings?tab=processing">Off in Settings →</a>""" else ""
        val hint = if (c.canCancelRun && c.cancelRunHint != null) """<div class="pf-why-line tiny muted fpg-why">${c.cancelRunHint!!.esc()}</div>""" else ""
        val sub = d.about.esc() + if (!online) """ <span class="fpg-inrun">As of the last push, ${ageText()}. It may have changed since.</span>""" else ""
        return """<a class="fpg-back" href="#/activity${if (ActivityNav.from == "now") "" else "?view=${ActivityNav.from}"}" data-fp="back">← Activity</a>
            <div class="pagebar fpg-bar"><h1>${d.name.esc()}</h1>${chip(d)}<span class="spacer"></span>
              <span class="fpg-acts">$run$empty$cancelRun$settings</span></div>$hint
            <p class="page-sub fpg-sub">$sub</p>"""
    }

    private fun stale() = if (online) "" else " pf-stale"

    private fun nowBlock(d: FeatureDetail): String {
        d.now?.let { n ->
            val meta = listOfNotNull(n.countText?.let { "<span>${it.esc()}</span>" }, n.speedText?.let { "<span>${it.esc()}</span>" }, n.etaText?.let { "<span class=\"fpg-eta\">${it.esc()}</span>" }).joinToString("")
            val bar = n.pct?.let { """<div class="prog fpg-prog"><i style="width:$it%"></i></div>""" } ?: ""
            val held = n.inFlight.joinToString("") { """<div class="fpg-say">${it.esc()}</div>""" } + (n.moreText?.let { """<div class="fpg-say">${it.esc()}</div>""" } ?: "")
            return """<section class="card fpg-now${stale()}" data-block="now"><div class="fpg-k">Now</div>
                <div class="fpg-item">${(n.item ?: "").esc()}</div>$held$bar${if (meta.isEmpty()) "" else "<div class=\"fpg-meta\">$meta</div>"}</section>"""
        }
        if (d.state == "holding") {
            val say = d.holdingText ?: ""
            return """<section class="card fpg-now fpg-hold${stale()}" data-block="now"><div class="fpg-k">Now</div>
                <div class="fpg-item">${say.esc()}</div></section>"""
        }
        if (d.state == "idle" || d.state == "off" || d.state == "waiting") {
            val facts = listOf("Last ran" to d.lastRan, "Next" to d.next).filter { it.second.isNotBlank() }
            if (facts.isEmpty()) return ""
            return """<section class="card fpg-now fpg-quiet${stale()}" data-block="now"><dl class="fpg-kv">${facts.joinToString("") { "<div><dt>${it.first}</dt><dd>${it.second.esc()}</dd></div>" }}</dl></section>"""
        }
        return ""
    }

    private fun mark(state: String) = when (state) { "done" -> "✓"; "skipped" -> "–"; "blocked" -> "!"; else -> "" }

    private fun partRow(p: FeaturePart): String {
        val say = when (p.state) {
            "skipped", "blocked" -> p.reason
            "running" -> p.item
            "waiting" -> p.text ?: "Waiting"
            else -> p.text
        }
        val right = if (p.state == "running") p.text else if (p.state == "done" || p.state == "waiting") null else p.text
        val bar = if (p.state == "running" && p.current != null && p.total != null && p.total!! > 0) """<div class="prog"><i style="width:${(p.current!! * 100 / p.total!!).coerceIn(0, 100)}%"></i></div>""" else ""
        return """<div class="fpg-part st-${p.state}"><span class="fpg-mk" aria-hidden="true">${mark(p.state)}</span>
            <div class="fpg-pn"><div class="n">${p.name.esc()}</div>${if (say.isNullOrBlank()) "" else "<div class=\"s\">${say.esc()}</div>"}$bar</div>
            <div class="fpg-pc">${(right ?: "").esc()}</div></div>"""
    }

    private fun partsBlock(d: FeatureDetail): String {
        if (d.parts.isEmpty()) return ""
        return """<section class="card fpg-card${stale()}" data-block="parts"><div class="fpg-h"><h3>Parts</h3></div><div class="fpg-parts">${d.parts.joinToString("") { partRow(it) }}</div></section>"""
    }

    private fun failedRow(it: FeatureFailedItem, i: Int): String {
        val can = it.canRetry && (it.jobId != null || it.itemId != null)
        val data = it.jobId?.let { j -> "job:$j" } ?: "item:${it.itemId.orEmpty()}"
        val retry = button("Retry", "retry", data, can, it.retryReason, "retry:$i")
        return """<div class="fpg-row fpg-fail"><div class="fpg-rt"><div class="fpg-it">${it.item.esc()}</div><div class="fpg-err">${it.error.esc()}</div></div><div class="fpg-ra">$retry</div></div>"""
    }

    private fun failedBlock(d: FeatureDetail): String {
        val f = d.failed
        if (f.items.isEmpty()) return ""
        return """<section class="card fpg-card${stale()}" data-block="failed"><div class="fpg-h"><h3>Failed</h3></div>
            <div class="fpg-list">${f.items.mapIndexed { i, it -> failedRow(it, i) }.joinToString("")}</div>${f.moreText?.let { """<div class="fpg-more">${it.esc()}</div>""" } ?: ""}</section>"""
    }

    private fun waitingBlock(d: FeatureDetail): String {
        val w = d.waiting
        if (w.groups.isEmpty()) return ""
        val rows = w.groups.joinToString("") { g ->
            val cancel = if (w.canCancel) button("Cancel", "cancel-group", g.key, w.cancelReason == null, w.cancelReason, "cancel:${g.key}", ghost = true) else ""
            """<div class="fpg-row${if (w.canCancel) "" else " no-act"}"><div class="fpg-rt"><div class="fpg-it">${g.label.esc()}</div></div><div class="fpg-rn">${g.countText.esc()}</div><div class="fpg-ra">$cancel</div></div>"""
        }
        val total = w.totalText?.let { """<span class="fpg-hn">${it.esc()}</span>""" } ?: ""
        return """<section class="card fpg-card${stale()}" data-block="waiting"><div class="fpg-h"><h3>Waiting</h3>$total</div>
            <div class="fpg-list">$rows</div>${w.moreText?.let { """<div class="fpg-more">${it.esc()}</div>""" } ?: ""}</section>"""
    }

    private fun logBlock(d: FeatureDetail): String {
        val log = d.log
        if (log.lines.isEmpty()) return ""
        val lines = log.lines.filter { !errorsOnly || it.level == "error" || it.level == "warn" }
        val rows = lines.joinToString("") { l ->
            val who = l.who?.let { "<b>${it.esc()}</b> · " } ?: ""
            "<div${if (l.level == "warn") " class=\"fpg-lw\"" else ""}><span class=\"run\">${dev.jellystructure.formatClock(l.ts.toString()).esc()}</span> $who${l.text.esc()}</div>"
        }
        val body = if (lines.isEmpty()) """<div class="tiny muted">No warnings or errors in this run.</div>""" else """<div class="logbox">$rows</div>"""
        return """<section class="card fpg-card${stale()}" data-block="log"><div class="row center fpg-logh"><h3>${log.title.ifBlank { "Log" }.esc()}</h3><span class="spacer"></span>
            <label class="fpg-eo" data-fp="errors-only"><span class="toggle${if (errorsOnly) " on" else ""}"></span> Errors only</label></div>$body</section>"""
    }

    /** FR-9 — two panes for a feature with a Parts block that is neither idle nor off; one column for the rest. The DOM order is Now → Parts → Failed → Waiting → Log either way. */
    private fun body(d: FeatureDetail): String {
        val now = nowBlock(d); val parts = partsBlock(d); val failed = failedBlock(d); val waiting = waitingBlock(d); val log = logBlock(d)
        return if (parts.isNotEmpty() && d.state != "idle" && d.state != "off") """<div class="fpg-panes"><div class="fpg-pl">$now$parts</div><div class="fpg-pr">$failed$waiting$log</div></div>"""
        else """<div class="fpg-col">$now$parts$failed$waiting$log</div>"""
    }

    private fun render() {
        if (!showing()) return
        val d = detail
        val host = container.querySelector("#act-pfx") as? HTMLElement ?: return
        if (d == null) {
            host.innerHTML = """<a class="fpg-back" href="#/activity" data-fp="back">← Activity</a><div class="card"><div class="tiny muted">Couldn't read this feature. Reload the page to try again.</div></div>"""
            return
        }
        val offline = if (online) "" else """<div class="pf-offline"><span>◴</span><div>Reconnecting… Nothing below has changed since <b>${ageText()}</b>, so treat every value as that old. Nothing has stopped at the server — but nothing here can be started from this page until it is back, so the controls are off.</div></div>"""
        val html = """$offline${header(d)}${body(d)}"""
        host.classList.toggle("fpg-isoff", d.state == "off")
        if (html == lastHtml) return
        lastHtml = html
        // A redraw keeps the keyboard where it was: the control that had focus is found again by what it does.
        val focus = (document.activeElement as? HTMLElement)?.let { it.getAttribute("data-fp")?.let { a -> a + "|" + (it.getAttribute("data-fp-id") ?: "") } }
        host.innerHTML = html
        if (focus != null) {
            val all = host.querySelectorAll("[data-fp]")
            for (i in 0 until all.length) {
                val el = all.item(i) as? HTMLElement ?: continue
                if (el.getAttribute("data-fp") + "|" + (el.getAttribute("data-fp-id") ?: "") == focus) { el.focus(); break }
            }
        }
        reapplyWhy()
    }

    // ── a reason, as a line under its row (FR-9.4) ──────────────────────────────────────────────────────────────────

    private fun clearWhy() {
        val n = container.querySelectorAll(".pf-why-line[data-fp-why-line]")
        for (i in 0 until n.length) (n.item(i) as? Element)?.remove()
    }

    private fun showWhy(btn: HTMLElement) {
        val key = btn.getAttribute("data-fp-why") ?: return
        val text = btn.getAttribute("data-fp-why-text") ?: return
        clearWhy()
        openWhy = key
        if (text.isBlank()) return
        val line = document.createElement("div") as HTMLElement
        line.className = "pf-why-line tiny muted"
        line.setAttribute("data-fp-why-line", "1")
        line.setAttribute("role", "status")
        line.textContent = text
        val row = btn.closest(".fpg-row")
        if (row != null) row.appendChild(line)
        else btn.closest(".fpg-bar")?.let { bar -> line.classList.add("fpg-why"); bar.parentElement?.insertBefore(line, bar.nextSibling) }
    }

    private fun reapplyWhy() {
        val key = openWhy ?: return
        val n = container.querySelectorAll("[data-fp-why]")
        val btn = (0 until n.length).mapNotNull { n.item(it) as? HTMLElement }.firstOrNull { it.getAttribute("data-fp-why") == key }
        if (btn == null) { openWhy = null; return }
        showWhy(btn)
    }

    // ── what a press does ───────────────────────────────────────────────────────────────────────────────────────────

    private fun onClick(e: Event) {
        val target = e.target as? Element ?: return
        val why = target.closest("[data-fp-why]") as? HTMLElement
        if (why != null) { if (openWhy == why.getAttribute("data-fp-why")) { clearWhy(); openWhy = null } else showWhy(why); return }
        val el = target.closest("[data-fp]") as? HTMLElement ?: return
        val id = el.getAttribute("data-fp-id") ?: ""
        when (el.getAttribute("data-fp")) {
            "back" -> {}   // a plain link to the tab the person came from
            "run" -> runNow()
            "run-anyway" -> scope.launch { if (!MediaApi.runPipelineAnyway(id)) ScanToasts.problem("Run anyway did not go through — try again.") }
            "cancel-run" -> scope.launch { MediaApi.cancelScan().let { if (!it.ok) ScanToasts.problem("The run did not stop — try again.") } }
            "empty" -> openEmpty()
            "empty-go" -> confirmEmpty()
            "empty-cancel" -> closeEmpty()
            "retry" -> retry(id)
            "cancel-group" -> cancelGroup(id)
            "errors-only" -> { e.preventDefault(); errorsOnly = !errorsOnly; lastHtml = ""; render() }
        }
    }

    private fun runNow() {
        val d = detail ?: return
        if (!online || !d.controls.canRun) return
        scope.launch {
            when (val r = ProcessingApi.runNow(featureId)) {
                is dev.jellystructure.api.RunNowResult.Started -> ScanToasts.notice(r.text.ifBlank { "Started ${d.name}." })
                is dev.jellystructure.api.RunNowResult.Refused -> ScanToasts.problem(r.reason)
                dev.jellystructure.api.RunNowResult.Failed -> ScanToasts.problem("Couldn't start ${d.name} — nothing was started.")
            }
        }
    }

    /** FR-6.2 — a job's Retry is the existing job route; anything else runs that feature's part again for the one title. The row moves on the push. */
    private fun retry(data: String) {
        if (!online) return
        scope.launch {
            val r = if (data.startsWith("job:")) ProcessingApi.retryJob(data.removePrefix("job:")) else ProcessingApi.retryItem(featureId, data.removePrefix("item:"))
            when (r) {
                is FeatureActionResult.Done -> {}
                is FeatureActionResult.Refused -> ScanToasts.problem(r.reason.ifBlank { "That could not be run again." })
                FeatureActionResult.Failed -> ScanToasts.problem("Couldn't run that again — nothing was started.")
            }
        }
    }

    /** FR-7.2 — one click, no confirmation: it drops one group, where *Empty* drops everything and asks. */
    private fun cancelGroup(group: String) {
        if (!online) return
        scope.launch {
            when (val r = ProcessingApi.cancelWaiting(featureId, group)) {
                is FeatureActionResult.Done -> { r.detail?.let { take(it) }; if (r.text.isNotBlank()) ScanToasts.notice(r.text) }
                is FeatureActionResult.Refused -> ScanToasts.problem(r.reason.ifBlank { "That group could not be cancelled." })
                FeatureActionResult.Failed -> ScanToasts.problem("Couldn't cancel that group — nothing was removed.")
            }
        }
    }

    // ── Empty's one confirmation (the features spec's FR-8.3) ───────────────────────────────────────────────────────

    private fun openEmpty() {
        val d = detail ?: return
        val c = d.controls
        if (!online || !c.canEmpty || c.emptyTitle == null) return
        closeEmpty()
        emptyOpen = true
        val scrim = document.createElement("div") as HTMLElement
        scrim.id = "act-empty-scrim"
        scrim.className = "pf-scrim pfx open"
        scrim.setAttribute("role", "dialog")
        scrim.setAttribute("aria-modal", "true")
        scrim.setAttribute("aria-label", c.emptyTitle!!)
        scrim.innerHTML = """<div class="pf-confirm"><h3>${c.emptyTitle!!.esc()}</h3>
            <p><b>${(c.emptyBody ?: "").esc()}</b></p><p>${(c.emptyKeep ?: "").esc()}</p>
            <div class="row center" style="margin-top:16px"><span class="spacer" style="flex:1"></span>
              <span class="btn sm ghost" role="button" tabindex="0" data-fp="empty-cancel">Cancel</span>
              <span class="btn sm bad" role="button" tabindex="0" data-fp="empty-go" style="margin-left:8px">Empty queue</span></div></div>"""
        scrim.addEventListener("click") { ev ->
            if (ev.target == scrim) { closeEmpty(); return@addEventListener }
            val a = (ev.target as? Element)?.closest("[data-fp]") as? HTMLElement ?: return@addEventListener
            when (a.getAttribute("data-fp")) { "empty-cancel" -> closeEmpty(); "empty-go" -> confirmEmpty() }
            ev.stopPropagation()
        }
        scrim.addEventListener("keydown") { ev ->
            val k = ev as? KeyboardEvent ?: return@addEventListener
            if (k.key == "Escape") closeEmpty()
            val t = k.target as? HTMLElement ?: return@addEventListener
            if ((k.key == "Enter" || k.key == " ") && t.getAttribute("data-fp") != null) { k.preventDefault(); t.click() }
        }
        document.body?.appendChild(scrim)
        scrim.setAttribute("tabindex", "-1")
        scrim.focus()
    }

    private fun closeEmpty() {
        document.getElementById("act-empty-scrim")?.remove()
        emptyOpen = false
    }

    private fun confirmEmpty() {
        if (!emptyOpen) return
        closeEmpty()
        scope.launch {
            when (val r = ProcessingApi.empty(featureId)) {
                is dev.jellystructure.api.EmptyResult.Done -> ScanToasts.notice(r.emptied.text)
                is dev.jellystructure.api.EmptyResult.Refused -> ScanToasts.problem(r.reason)
                dev.jellystructure.api.EmptyResult.Failed -> ScanToasts.problem("Couldn't empty the queue — nothing was removed.")
            }
        }
    }
}
