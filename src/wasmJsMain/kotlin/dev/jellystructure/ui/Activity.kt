package dev.jellystructure.ui

import dev.jellystructure.Router
import dev.jellystructure.api.httpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.WebSocket
import org.w3c.dom.events.Event

private fun nowMs(): Double = js("Date.now()")

private var activitySocket: WebSocket? = null
private var activityScope: CoroutineScope? = null

/** Phase 272 — which render of the page a poll belongs to. The admin runs every page in one app-wide scope that
 *  is never cancelled, so a poll must stop by itself once its render is gone (another page drew over it, or
 *  Activity was drawn again): otherwise every visit leaves one more loop polling in the background. */
private var activityGen = 0

private fun activityShowing(container: Element, gen: Int): Boolean = gen == activityGen && container.querySelector("#act-pfx") != null
private var healthPollActive = false // Phase 182/183: true while the Activity page is open at all

// Phase 182 (FR-182-9) / Phase 183 (FR-183-6) — mirrors dev.jellystructure.ops.GateStats /
// dev.jellystructure.tmdb.TmdbPacingStats, read off the existing lightweight GET /api/health probe (not
// a new endpoint — that route already computes these on every hit, plain atomic/spin-locked reads).
@Serializable
private data class GateStatsDto(
    @SerialName("total_permits") val totalPermits: Int = 0,
    @SerialName("interactive_reserved") val interactiveReserved: Int = 0,
    @SerialName("shared_capacity") val sharedCapacity: Int = 0,
    @SerialName("reserved_in_flight") val reservedInFlight: Int = 0,
    @SerialName("shared_in_flight") val sharedInFlight: Int = 0,
    @SerialName("interactive_waiting") val interactiveWaiting: Int = 0,
    @SerialName("background_waiting") val backgroundWaiting: Int = 0,
    @SerialName("interactive_timeouts") val interactiveTimeouts: Int = 0,
    @SerialName("background_timeouts") val backgroundTimeouts: Int = 0,
)

@Serializable
private data class TmdbPacingDto(
    @SerialName("rate_per_sec") val ratePerSec: Double = 0.0,
    @SerialName("ceiling_per_sec") val ceilingPerSec: Double = 0.0,
    @SerialName("floor_per_sec") val floorPerSec: Double = 0.0,
    @SerialName("rate_limited_last_minute") val rateLimitedLastMinute: Int = 0,
)

@Serializable
private data class HealthProbeDto(
    @SerialName("outbound_http_gate") val outboundHttpGate: GateStatsDto = GateStatsDto(),
    @SerialName("process_gate") val processGate: GateStatsDto = GateStatsDto(),
    @SerialName("tmdb_pacing") val tmdbPacing: TmdbPacingDto = TmdbPacingDto(),
    // Phase 276 (FR-276-2) / 278 (FR-278-10) — the two fixed-rate music hosts; null when music is not wired.
    @SerialName("musicbrainz_pacing") val musicbrainzPacing: dev.jellystructure.model.PacingStats? = null,
    @SerialName("acoustid_pacing") val acoustidPacing: dev.jellystructure.model.PacingStats? = null,
)



/**
 * DEB-2197 (DEB-1664, FR-7, FR-8, FR-12) — Activity is three tabs, *Now · Schedule · History*, and a fourth, *Support log*, while the AI page lists Support
 * (DEB-1500, FR-12). The three are [ActivityLive]: pushed over `/ws`, seeded by one `GET`, re-seeded on a reconnect. This file is the page around them: its
 * shell and tab control, the socket and its reconnect, and the three cards Activity keeps as they were — Pacing, AI and Playback quality (FR-7.5).
 * `#/activity?view=jobs`, which the AI links use, opens Now, where the AI card lives.
 */
fun renderActivity(container: Element, scope: CoroutineScope, query: Map<String, String> = emptyMap(), unknownFeature: Boolean = false) {
    activityScope = scope
    // DEB-11747 (DEB-11476, FR-1.4, FR-1.5) — `?feature={id}` is one feature's own page; an id that is none shows Now with one line saying so, never an empty page.
    val feature = query["feature"]
    if (feature != null && !unknownFeature) {
        activityGen++
        activitySocket?.close(); activitySocket = null
        healthPollActive = false
        renderFeaturePage(container, scope, feature) {
            Router.updateQuery(mapOf("feature" to null), replace = true)
            renderActivity(container, scope, query - "feature", unknownFeature = true)
        }
        return
    }
    closeFeaturePage()
    activityGen++
    val gen = activityGen
    aiJobsSig = ""; aiHistorySig = ""; aiOpenBatch = null
    activitySocket?.close()
    activitySocket = null
    healthPollActive = true
    val initial = when (query["view"]) { "schedule" -> "schedule"; "history" -> "history"; "support" -> "support"; else -> "now" }

    container.innerHTML = """
        <div class="pfx" id="act-pfx">
        <div class="pagebar">
          <h1>Activity</h1>
          <span class="spacer"></span>
          <span class="seg viewseg" id="viewseg"><span data-view="now" class="on">Now</span><span data-view="schedule">Schedule</span><span data-view="history">History</span><span data-view="support" id="viewseg-support" style="display:none;">Support log</span></span>
        </div>
        <p class="page-sub" id="act-sub"></p>
        ${if (unknownFeature) """<div class="note warn" id="act-unknown-feature" role="status" style="margin-bottom:14px;">That feature does not exist, so Now is showing instead.</div>""" else ""}

        <div id="gate-saturation-banner" class="note warn" style="display:none;margin-bottom:14px;align-items:flex-start;gap:11px;">
          <span style="flex:none;">⚠</span>
          <div class="tiny" style="line-height:1.6;">Ravilo requests are queuing behind background work.</div>
        </div>

        <!-- DEB-1500 (FR-12) — history only: what every author did to every ticket. Present only while the AI page lists Support. -->
        <div id="view-support" class="tksup" style="display:none;"></div>

        <div id="view-now">
          <div id="act-offline"></div>
          <div id="act-run"></div>
          <div id="act-subfix"></div>
          <div id="act-queued"></div>
          <div class="card" style="margin-bottom:14px;">
            <div class="row center"><h4 style="margin:0;">Outbound pacing</h4></div>
            <div class="tiny muted" style="margin-top:4px">TMDB is the only host paced today — its own token bucket, adjusted down on every 429 and back up on sustained success.</div>
            <hr class="dash" style="margin:10px 0 4px;">
            <div id="pacing-card-body"><span class="muted tiny">Loading…</span></div>
          </div>
          <!-- Phase 272 (FR-272-8..15) — AI work: what waits, what is out at Anthropic, and the last five batches. -->
          <div class="card" id="ai-card" style="margin-bottom:14px;display:none;">
            <div class="row center" style="gap:10px;flex-wrap:wrap;"><h4 style="margin:0;">AI · sent to Anthropic</h4><span class="spacer"></span><span class="muted tiny">runs at Anthropic — no worker here is busy</span></div>
            <hr class="dash" style="margin:10px 0;">
            <div id="ai-jobs-body"></div>
            <div id="ai-history"></div>
            <div id="ai-conv" style="display:none;margin-top:12px;"></div>
          </div>
          <div class="card">
            <div class="row center"><h4 style="margin:0;">Playback quality</h4></div>
            <div class="tiny muted" style="margin-top:4px">Recent Ravilo sessions across every device. Only sessions with a rebuffer or dropped frame are badged — a clean session isn't flagged at all.</div>
            <hr class="dash" style="margin:10px 0 4px;">
            <div id="qoe-recent"><span class="muted tiny">Loading…</span></div>
          </div>
        </div>
        <div id="view-schedule" style="display:none;"><div id="act-sched"></div></div>
        <div id="view-history" style="display:none;"><div id="act-hist"></div></div>
        </div>
    """.trimIndent()

    val live = ActivityLive(container, scope) { activityShowing(container, gen) }

    fun select(view: String) {
        val segOpts = container.querySelectorAll("#viewseg [data-view]")
        for (i in 0 until segOpts.length) {
            val opt = segOpts.item(i) as? HTMLElement ?: continue
            if (opt.getAttribute("data-view") == view) opt.classList.add("on") else opt.classList.remove("on")
        }
        val support = view == "support"
        (container.querySelector("#view-support") as? HTMLElement)?.let { host ->
            host.style.display = if (support) "" else "none"
            if (support) mountSupportLog(host, scope)
        }
        listOf("now", "schedule", "history").forEach { v -> (container.querySelector("#view-$v") as? HTMLElement)?.style?.display = if (!support && v == view) "" else "none" }
        (container.querySelector("#act-sub") as? HTMLElement)?.style?.display = if (support) "none" else ""
        Router.updateQuery(mapOf("view" to if (view == "now") null else view), replace = true)
        live.showTab(view)   // also for Support log: ActivityLive must know no feature view is the open one, or a push would show Now again
    }
    live.selectTab = { select(it) }

    container.querySelector("#viewseg")?.addEventListener("click") { e ->
        val target = (e.target as? HTMLElement)?.closest("[data-view]") as? HTMLElement ?: return@addEventListener
        select(target.getAttribute("data-view") ?: "now")
    }

    query["run"]?.let { live.openRun(it) }
    live.start("now")
    // Support log is only selected once the AI page says it is offered (below); until then, and without a key, the page stays on Now.
    if (initial != "now" && initial != "support") select(initial)

    // DEB-1500 (FR-12) — *Support log* is a view of its own, shown only while the AI page lists Support.
    scope.launch {
        val tabs = dev.jellystructure.api.AiPageApi.tabs()
        if (!activityShowing(container, gen) || tabs?.contains("support") != true) return@launch
        (container.querySelector("#viewseg-support") as? HTMLElement)?.style?.display = ""
        if (initial == "support") select("support")
    }

    connectActivitySocket(container, scope, gen, live, 0)
    scope.launch { pollHealthCard(container) }  // Phase 182/183: saturation banner + pacing card; the AI card rides the same loop
    scope.launch { loadRecentPlaybackQuality(container) }
}

/**
 * The page's one socket (FR-12.2). `onopen` seeds [ActivityLive] from its `GET`, so a reconnect re-seeds it; `onclose` turns every value stale and every control
 * off, and the socket is opened again after a growing pause (that is a connection being re-made, not a read being repeated) for as long as the page is showing.
 */
private fun connectActivitySocket(container: Element, scope: CoroutineScope, gen: Int, live: ActivityLive, attempt: Int) {
    if (!activityShowing(container, gen)) return
    val proto = if (window.location.protocol == "https:") "wss" else "ws"
    val ws = WebSocket("$proto://${window.location.host}/ws")
    activitySocket = ws
    var opened = false
    ws.onopen = { _: Event -> opened = true; live.connected() }
    ws.onmessage = { ev -> live.onMessage(ev.data.toString()) }
    ws.onclose = { _: Event ->
        if (activityShowing(container, gen)) {
            live.disconnected()
            scope.launch {
                delay(((if (opened) 0 else attempt) + 1).coerceAtMost(5) * 1_000L)
                connectActivitySocket(container, scope, gen, live, if (opened) 0 else attempt + 1)
            }
        }
    }
    ws.onerror = { _: Event -> }
}

/** The AI card's own read, on the Pacing card's cadence (FR-7.5: both unchanged). */
private suspend fun refreshAi(container: Element) {
    dev.jellystructure.api.AiApi.jobs()?.let { renderAiCard(container, it) }
}

/** Phase 177 §FR-177-5 — "Playback quality" card (Jobs & workers view). Loaded once when that view is
 *  first shown, same as [pollJobsPanel]'s own one-shot load — this isn't a live-ticking surface. */
private suspend fun loadRecentPlaybackQuality(container: Element) {
    val el = container.querySelector("#qoe-recent") as? HTMLElement ?: return
    val rows = dev.jellystructure.api.RaviloApi.getRecentPlaybackQuality()
    if (rows == null) {
        el.innerHTML = """<span class="tiny" style="color:var(--bad)">Couldn't load playback quality.</span>"""
        return
    }
    if (rows.isEmpty()) {
        el.innerHTML = """<span class="muted tiny">No playback reported yet.</span>"""
        return
    }
    el.innerHTML = rows.joinToString("") { q ->
        val bits = buildList {
            if (q.rebufferCount > 0) add("${q.rebufferCount} rebuffer${if (q.rebufferCount != 1) "s" else ""} (${q.rebufferMs / 1000}s)")
            if (q.frozenCount > 0) add("${q.frozenCount} frozen picture${if (q.frozenCount != 1) "s" else ""} (${q.frozenMs / 1000}s)")
            if (q.droppedFrames > 0) add("${q.droppedFrames} dropped frames")
            q.playError?.let { add("ended on a player error (${it.esc()})") }   // DEB-9201 (FR-7)
        }
        // A clean session is never badged — only a rebuffer or dropped frame is (FR-177-5's own wording).
        val badge = if (bits.isEmpty()) "" else """<span class="badge warn" style="margin-left:6px">${bits.joinToString(", ")}</span>"""
        val link = "${q.linkKind}${if (q.linkMbps > 0) " ${q.linkMbps} Mbps" else ""}"
        val mode = if (q.directPlay) "direct play" else "transcoding"
        """<div class="row center" style="padding:7px 0;border-top:1px solid var(--line)">
             <div style="flex:1;min-width:0">
               <b class="tiny">${q.deviceName.esc()}</b> · <span class="tiny">${q.title.esc()}</span>$badge
               <div class="tiny muted">$link · $mode · ${dev.jellystructure.formatRelativeAgo(q.updatedAt.toString())}</div>
             </div>
           </div>"""
    }
}

/** Phase 182 (FR-182-9) / Phase 183 (FR-183-6) — polls the existing GET /api/health probe (no new
 *  endpoint) for the gate-saturation banner and the Outbound pacing card. 5s cadence: this is ambient
 *  health, not a running job's own progress, so it unchanged by DEB-2197 (FR-7.5). */
private suspend fun pollHealthCard(container: Element) {
    val gen = activityGen
    while (healthPollActive && activityShowing(container, gen)) {
        refreshHealthCard(container)
        refreshAi(container)
        delay(5000)
    }
}

private suspend fun refreshHealthCard(container: Element) {
    val health = runCatching { httpClient.get("/api/health").body<HealthProbeDto>() }.getOrNull() ?: return

    // FR-182-9 — "queuing" means an INTERACTIVE request (a live Ravilo/admin request, not a background
    // scan step) is waiting on the gate right now: that's the concrete, observable fact this banner
    // exists to surface, not a saturation percentage that needs interpreting.
    val queuing = health.outboundHttpGate.interactiveWaiting > 0 || health.processGate.interactiveWaiting > 0
    (container.querySelector("#gate-saturation-banner") as? HTMLElement)?.style?.display = if (queuing) "flex" else "none"

    val pacing = health.tmdbPacing
    val music = listOfNotNull(health.musicbrainzPacing?.let { "MusicBrainz" to it }, health.acoustidPacing?.let { "AcoustID" to it })
    val pacingHtml = buildString {
        append("""<div class="row center" style="gap:14px;flex-wrap:wrap;">""")
        if (music.isNotEmpty()) append("""<span class="tiny" style="min-width:92px;font-weight:600;">TMDB</span>""")
        append("""<span class="tiny"><b>${pacing.ratePerSec.formatRate()}</b>/s now</span>""")
        append("""<span class="tiny muted">ceiling ${pacing.ceilingPerSec.formatRate()}/s · floor ${pacing.floorPerSec.formatRate()}/s</span>""")
        if (pacing.rateLimitedLastMinute > 0) {
            append("""<span class="badge warn" style="font-size:.7rem;">${pacing.rateLimitedLastMinute} rate-limited in the last minute</span>""")
        } else {
            append("""<span class="tiny muted">no rate limiting in the last minute</span>""")
        }
        append("</div>")
        // Phase 278 — fixed rate by design (MusicBrainz asks for one request a second): a ceiling, no floor.
        for ((name, p) in music) {
            append("""<div class="row center" style="gap:14px;flex-wrap:wrap;margin-top:6px;">""")
            append("""<span class="tiny" style="min-width:92px;font-weight:600;">♪ $name</span>""")
            append("""<span class="tiny"><b>${p.ratePerSec.formatRate()}</b>/s now</span>""")
            append("""<span class="tiny muted">fixed at ${p.ceilingPerSec.formatRate()}/s — slow by design</span>""")
            if (p.refusedLastMinute > 0) append("""<span class="badge warn" style="font-size:.7rem;">${p.refusedLastMinute} refused in the last minute</span>""")
            append("</div>")
        }
    }
    (container.querySelector("#pacing-card-body") as? HTMLElement)?.innerHTML = pacingHtml
}

private fun Double.formatRate(): String {
    val rounded = (this * 10).let { kotlin.math.round(it) } / 10
    return if (rounded == rounded.toInt().toDouble()) rounded.toInt().toString() else rounded.toString()
}

private fun jobsToast(msg: String) {
    val t = document.createElement("div") as HTMLElement
    t.className = "toast"; t.textContent = msg
    document.body?.appendChild(t)
    activityScope?.launch { delay(2400); t.remove() }
}

// ─── Phase 272 — the AI card ──────────────────────────────────────────────────

/** Waiting AI requests plus batches out, for the tab badge (FR-272-11). */
private var aiInFlight = 0
/** What the card last drew, so a two-second poll that changed nothing redraws nothing (the minute is part of
 *  it, for the "4m ago"). The conversations panel is never redrawn by the poll at all: it is filled on a click. */
private var aiJobsSig = ""
private var aiHistorySig = ""
/** Which batch the conversations panel shows. */
private var aiOpenBatch: String? = null

private fun usdOf(micro: Long): String {
    val cents = (micro + 5_000) / 10_000
    return "$" + (cents / 100) + "." + (cents % 100).toString().padStart(2, '0')
}

private fun clockOf(epochSec: Long): String = dev.jellystructure.formatClock(epochSec.toString())

private fun jobNoun(job: String, n: Long): String = (when (job) { "rerank" -> "viewer"; "support" -> "ticket"; else -> "title" }) + if (n == 1L) "" else "s"

private fun aiJobName(job: String): String = when (job) { "rerank" -> "Re-rank"; "clusters" -> "Suggestion clusters"; "support" -> "Support"; else -> "Theme tags" }

private fun renderAiCard(container: Element, v: dev.jellystructure.api.AiJobsView) {
    val card = container.querySelector("#ai-card") as? HTMLElement ?: return
    wireAiCard(container, card)
    aiInFlight = v.jobs.sumOf { it.waiting.size + (if (it.out != null) 1 else 0) }
    val anything = v.enabled || v.history.isNotEmpty() || aiInFlight > 0
    card.style.display = if (anything) "" else "none"
    if (!anything) return

    val minute = (nowMs() / 60_000).toLong()
    val jobsSig = v.jobs.toString() + minute
    if (jobsSig != aiJobsSig) {
        aiJobsSig = jobsSig
        (card.querySelector("#ai-jobs-body") as? HTMLElement)?.innerHTML = v.jobs.joinToString("""<hr class="dash" style="margin:10px 0;">""") { aiJobHtml(it) }
    }
    val historySig = v.history.toString()
    if (historySig != aiHistorySig) {
        aiHistorySig = historySig
        (card.querySelector("#ai-history") as? HTMLElement)?.innerHTML = if (v.history.isEmpty()) "" else """
            <hr class="dash" style="margin:12px 0 8px;">
            <div class="row center" style="gap:10px;"><b>History</b><span class="tiny muted">the last five batches — what was sent, and what came back</span></div>
            ${v.history.joinToString("") { aiHistoryHtml(it) }}"""
    }
}

private fun aiJobHtml(j: dev.jellystructure.api.AiJobView): String = buildString {
    val out = j.out
    val state = when {
        !j.on -> """<span class="badge">off</span>"""
        out != null -> """<span class="badge warn">waiting on Anthropic</span>"""
        else -> """<span class="badge">idle</span>"""
    }
    append("""<div class="row center" style="gap:10px;flex-wrap:wrap;">
        <span class="wk-dot ${if (out != null) "busy" else "idle"}"></span><b>${j.label.esc()}</b> $state
        <span class="muted tiny">${j.modelLabel.esc()}</span>
        <span class="spacer"></span>
        <span class="chip"><b>${j.waiting.size}</b> waiting</span>
        <span class="chip"><b>${if (out != null) 1 else 0}</b> batch out</span>
        <span class="chip">${usdOf(j.spentMicroUsd)} of ${usdOf(j.limitMicroUsd)} this month</span>
      </div>""")
    // DEB-2830 (DEB-2823, FR-5.1) — the held-back sentence in a class with a light twin, and *Remove all waiting*: one control, its count the server's.
    j.heldBack?.let { append("""<div class="aiq-held">${it.esc()}</div>""") }
    j.removeAll?.let {
        append("""<div class="aiq-acts"><button type="button" class="btn sm ai-remove-all" data-job="${j.job.esc()}">${it.esc()}</button>
            <span class="tiny muted">A batch already out is not touched — stop that with <b>Cancel at Anthropic</b>.</span></div>""")
    }
    if (out != null) {
        val counts = listOf("processing", "succeeded", "errored", "canceled", "expired")
            .mapNotNull { k -> out.counts[k]?.takeIf { it > 0 || k == "processing" }?.let { "$it ${if (k == "canceled") "cancelled" else k}" } }
            .joinToString(" · ").ifEmpty { "no word from Anthropic yet" }
        val action = if (out.cancelling) """<span class="tiny muted">cancelling — Anthropic finishes what it started</span>"""
            else """<span class="btn sm bad ai-cancel" data-batch="${out.id.esc()}">Cancel at Anthropic</span>"""
        append("""<div class="jobrow" style="margin-top:8px;">
            <span class="jq-ic" style="color:var(--warn);">⧗</span>
            <div class="jq-main"><div class="jq-title">${out.requests} ${jobNoun(j.job, out.requests)} · sent ${clockOf(out.sentAt)} (${dev.jellystructure.formatRelativeAgo(out.sentAt.toString())})</div>
              <div class="jq-sub">Anthropic: $counts · looked at every minute</div></div>
            <span class="btn sm ghost ai-open" data-batch="${out.id.esc()}">What was sent</span>
            $action
          </div>""")
    }
    val shown = j.waiting.take(AI_WAITING_SHOWN)
    shown.forEachIndexed { i, q ->
        append("""<div class="jobrow">
            <span class="jq-pos">${i + 1}</span>
            <div class="jq-main"><div class="jq-title">${q.label.esc()}</div><div class="jq-sub">${q.reason.esc()} · queued by ${q.by.esc()} · ${clockOf(q.queuedAt)}${if (out != null) " · goes when the batch out is read" else ""}</div></div>
            ${if (q.held && j.heldChip != null) """<span class="chip">${j.heldChip.esc()}</span>""" else """<span class="badge">waiting</span>"""}
            <span class="btn sm ghost ai-remove" data-id="${q.id}">Remove</span>
          </div>""")
    }
    if (j.waiting.size > shown.size) append("""<div class="tiny muted" style="padding:6px 0 0 34px;">and ${j.waiting.size - shown.size} more</div>""")
}

private fun aiHistoryHtml(h: dev.jellystructure.api.AiHistory): String {
    val ok = h.outcome?.startsWith("ran") == true
    // A batch read before Phase 272 has no stored outcome: not a failure, just not recorded.
    val ic = when {
        h.outcome == null -> """<span class="jq-ic" style="color:var(--ink-soft);">·</span>"""
        ok -> """<span class="jq-ic ok">✓</span>"""
        else -> """<span class="jq-ic bad">✗</span>"""
    }
    val took = h.endedAt?.let { e -> " · read ${clockOf(e)} · took ${formatRemaining((e - h.sentAt).coerceAtLeast(0) * 1000.0)}" } ?: ""
    val open = if (h.hasTranscripts) """<span class="btn sm ghost ai-open" data-batch="${h.id.esc()}">Conversations</span>"""
        else """<span class="tiny muted">no conversation kept</span>"""   // read before Phase 272
    val jobName = aiJobName(h.job)
    return """<div class="jobrow">
        $ic
        <div class="jq-main"><div class="jq-title">$jobName · ${h.requests} ${jobNoun(h.job, h.requests)} · ${h.modelLabel.esc()}</div>
          <div class="jq-sub">sent ${clockOf(h.sentAt)}$took · ${(h.outcome ?: "read before conversations were kept").esc()}</div></div>
        $open
      </div>"""
}

private const val AI_WAITING_SHOWN = 5

/** One click listener on the card for every button the poll redraws (Remove · Cancel · Conversations). */
private fun wireAiCard(container: Element, card: HTMLElement) {
    if (card.getAttribute("data-wired") == "1") return
    card.setAttribute("data-wired", "1")
    card.addEventListener("click") { ev ->
        val target = ev.target as? Element ?: return@addEventListener
        val btn = target.closest(".ai-remove, .ai-remove-all, .ai-cancel, .ai-open, .ai-conv-close") as? HTMLElement ?: return@addEventListener
        val scope = activityScope ?: return@addEventListener
        when {
            btn.classList.contains("ai-remove") -> {
                val id = btn.getAttribute("data-id")?.toLongOrNull() ?: return@addEventListener
                btn.textContent = "Removing…"
                scope.launch {
                    dev.jellystructure.api.AiApi.removeQueued(id)?.let { jobsToast(it) }
                    aiJobsSig = ""; refreshAi(container)
                }
            }
            btn.classList.contains("ai-remove-all") -> {
                val job = btn.getAttribute("data-job") ?: return@addEventListener
                btn.textContent = "Removing…"
                scope.launch {
                    dev.jellystructure.api.AiApi.removeAllWaiting(job)?.let { jobsToast(it) }
                    aiJobsSig = ""; refreshAi(container)
                }
            }
            btn.classList.contains("ai-cancel") -> {
                val id = btn.getAttribute("data-batch") ?: return@addEventListener
                btn.textContent = "Cancelling…"
                scope.launch {
                    dev.jellystructure.api.AiApi.cancel(id)?.let { jobsToast(it) }
                    aiJobsSig = ""; refreshAi(container)
                }
            }
            btn.classList.contains("ai-conv-close") -> {
                aiOpenBatch = null
                (card.querySelector("#ai-conv") as? HTMLElement)?.style?.display = "none"
            }
            else -> {
                val id = btn.getAttribute("data-batch") ?: return@addEventListener
                scope.launch { openAiConversation(card, id) }
            }
        }
    }
}

/** FR-272-15 — one batch's requests; each opens to System · Sent · Answer and what was applied. */
private suspend fun openAiConversation(card: HTMLElement, batchId: String) {
    val panel = card.querySelector("#ai-conv") as? HTMLElement ?: return
    aiOpenBatch = batchId
    panel.style.display = ""
    panel.innerHTML = """<span class="tiny muted">Loading…</span>"""
    val d = dev.jellystructure.api.AiApi.batch(batchId)
    if (aiOpenBatch != batchId) return
    if (d == null) {
        panel.innerHTML = """<span class="tiny" style="color:var(--bad)">This batch is no longer kept — only the last five are.</span>"""
        return
    }
    val b = d.batch
    val jobName = aiJobName(b.job)
    val pre = "white-space:pre-wrap;word-break:break-word;max-height:320px;overflow:auto;background:var(--fill-2);padding:10px;border-radius:8px;margin:4px 0 10px;font-size:.74rem;"
    val rows = d.requests.joinToString("") { r ->
        val used = r.verdict?.startsWith("used") == true
        val verdict = r.verdict ?: "waiting for the answer"
        val meta = if (r.answer == null && r.resultType == null) "" else " · ${r.inputTokens} in / ${r.outputTokens} out · ${usdOf(r.costMicroUsd)}"
        """<details style="border-top:1px solid var(--line);padding:6px 0;">
            <summary style="cursor:pointer;"><b>${r.label.esc()}</b> · <span style="color:${if (used) "var(--ok)" else if (r.verdict == null) "var(--ink-soft)" else "var(--warn)"}">${verdict.esc()}</span><span class="tiny muted">$meta</span></summary>
            <div class="tiny muted" style="margin-top:6px;">${r.model.esc()}${if (r.effort.isNotEmpty()) " · effort " + r.effort.esc() else ""}${r.stopReason?.let { " · stop: " + it.esc() } ?: ""}</div>
            ${r.readable?.let { """<div class="tiny" style="margin-top:6px;"><b>What was applied</b></div><pre class="mono" style="$pre">${it.esc()}</pre>""" } ?: ""}
            <div class="tiny" style="margin-top:6px;"><b>System</b></div><pre class="mono" style="$pre">${r.system.esc()}</pre>
            <div class="tiny"><b>Sent</b></div><pre class="mono" style="$pre">${r.sent.esc()}</pre>
            <div class="tiny"><b>Answer</b></div><pre class="mono" style="$pre">${r.answer?.let { dev.jellystructure.prettyJson(it).esc() } ?: "waiting for the answer"}</pre>
          </details>"""
    }
    panel.innerHTML = """<div class="row center" style="gap:10px;flex-wrap:wrap;">
        <b>$jobName · sent ${clockOf(b.sentAt)} · ${b.requests} ${jobNoun(b.job, b.requests)}</b>
        <span class="tiny muted">${b.modelLabel.esc()}${b.outcome?.let { " · " + it.esc() } ?: " · still out"}</span>
        <span class="spacer"></span><span class="btn sm ghost ai-conv-close">Close</span>
      </div>
      <div class="tiny muted" style="margin:4px 0 6px;">Exactly what left the house and exactly what came back. The names here are for you — a request carries no name, no user id and no device.</div>
      ${rows.ifEmpty { """<span class="tiny muted">No conversation was kept for this batch.</span>""" }}"""
}


private fun formatRemaining(ms: Double): String {
    val totalSec = (ms / 1000).toInt().coerceAtLeast(0)
    return when {
        totalSec < 60 -> "${totalSec}s"
        totalSec < 3600 -> "${totalSec / 60}m"
        else -> "${totalSec / 3600}h ${(totalSec % 3600) / 60}m"
    }
}

