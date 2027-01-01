package dev.jellystructure.autofetch

import dev.jellystructure.ai.AiPricing
import dev.jellystructure.log.Logger
import dev.jellystructure.ops.GateClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** `POST /api/autofetch/investigate`. [fetcherId] is *Re-investigate page*: the url, TMDB id and mode are the fetcher's own. */
@Serializable
data class InvestigateRequest(
    val url: String = "", val tmdbId: Int? = null, val pageOnly: Boolean = false, val fetcherId: String? = null,
    /** DEB-3592 (FR-2.8) — the form's tick. A *Re-investigate page* ignores this and takes the fetcher's own setting. */
    val ignoreRobots: Boolean = false,
)

/** What the review screen sends with *Save auto-fetcher* (FR-10.1). The recipe is never sent back: the server holds the one it proved. */
@Serializable
data class InvestigationSave(
    val name: String? = null,
    val libraryPath: String? = null,
    val schedule: String? = null,
    val retention: RetentionSpec? = null,
    val runFirst: Boolean = true,
    /** `mapped` numbering (FR-4.3): the ids of the review's rows the admin ticked. Only those are given a number. */
    val accept: List<String> = emptyList(),
)

sealed class StartResult {
    data class Started(val view: InvestigationView) : StartResult()
    data class Refused(val status: Int, val reason: String) : StartResult()
}

sealed class InvestigationSaveResult {
    data class Saved(val fetcher: Fetcher, val proof: ProofResult, val runFirst: Boolean) : InvestigationSaveResult()
    data class Refused(val status: Int, val reason: String, val proof: ProofResult? = null) : InvestigationSaveResult()
}

/**
 * DEB-2478 (DEB-2474, FR-5.5, FR-12) — the one investigation the server runs at a time, and what it holds afterwards: the proved recipe
 * of a finished one, until the admin saves or discards it. *Stop* ends it, discards what it found and writes nothing. It lives in memory:
 * a restart ends an investigation and costs what its ledger rows already say.
 */
class Investigations(
    private val ai: InvestigationAi,
    private val investigator: Investigator,
    private val service: AutofetchService,
    private val store: AutofetchStore,
    private val world: AutofetchWorld,
    private val scope: CoroutineScope,
    /** DEB-8877 (FR-17.8) — the engine whose run a saved repair tries again. Null in a test that has none. */
    private val engine: AutofetchEngine? = null,
    private val newId: () -> String,
) : RepairHook {
    val current = MutableStateFlow<InvestigationView?>(null)
    private var job: Job? = null
    private var held: Held? = null
    private var retry: Job? = null

    /** A test's way to wait for the investigation's job, and for the run a saved repair tries again, to end. */
    internal suspend fun settled() { job?.join(); retry?.join() }

    private companion object { const val REPAIR_EVERY_SEC = 24 * 3600L; const val REPAIR_NEEDS_SIGN_IN = "needs_sign_in" }

    fun view(): InvestigationView? = current.value

    /** FR-1.2 — whether *Investigate* is on, and if not, the reason it is shown disabled with. */
    fun gate(): InvestigateGate {
        if (!world.enabled()) return InvestigateGate(false, "Auto-fetch is switched off ([autofetch] enabled in config.toml)")
        val s = ai.settings() ?: return InvestigateGate(false, ai.offReason())
        val spent = ai.spentMicroUsd()
        if (spent >= s.limitMicroUsd) return InvestigateGate(false, "This month's Auto-fetch limit is spent (${AiPricing.usd(spent)} of ${AiPricing.usd(s.limitMicroUsd)})")
        if (current.value?.state == "running") return InvestigateGate(false, "An investigation is already running")
        return InvestigateGate(true)
    }

    suspend fun start(req: InvestigateRequest): StartResult {
        if (!world.enabled()) return StartResult.Refused(409, "Auto-fetch is switched off ([autofetch] enabled in config.toml)")
        ai.settings() ?: return StartResult.Refused(409, ai.offReason())
        if (current.value?.state == "running") return StartResult.Refused(409, "an investigation is already running; Auto-fetch does one at a time")
        val fetcher = req.fetcherId?.let { store.fetcher(it) ?: return StartResult.Refused(404, "no such fetcher") }
        val url = fetcher?.pageUrl ?: req.url.trim()
        val tmdbId = if (fetcher != null) fetcher.tmdbId else req.tmdbId
        val pageOnly = fetcher?.pageOnly ?: req.pageOnly
        val ignoreRobots = fetcher?.ignoreRobots ?: req.ignoreRobots
        if (Urls.siteOf(url) == null) return StartResult.Refused(400, "the page URL is not an http or https address")
        // FR-15.1 — a page-only fetcher is chosen, never inferred.
        if (tmdbId == null && !pageOnly) return StartResult.Refused(400, RecipeRefusal.NO_TMDB_ID)
        if (tmdbId != null && pageOnly) return StartResult.Refused(400, "A page-only fetcher has no TMDB id")
        // FR-3.1 — a series only; checked before a cent is spent.
        if (tmdbId != null) when (world.tmdbKind(tmdbId)) {
            TmdbKind.FILM -> return StartResult.Refused(422, "this id is a film — Auto-fetch needs a series")
            TmdbKind.UNKNOWN -> return StartResult.Refused(422, "TMDB has no series with this id")
            TmdbKind.UNREACHABLE -> return StartResult.Refused(503, "TMDB could not be reached to check the id")
            TmdbKind.SERIES -> {}
        }
        val id = newId()
        held = null
        val first = InvestigationView(
            id = id, state = "running", url = url, host = Urls.host(url).orEmpty(), tmdbId = tmdbId, pageOnly = pageOnly, fetcherId = fetcher?.id, ignoreRobots = ignoreRobots,
            steps = Investigator.STEP_LABELS.map { (k, l) -> StepView(k, l) }, startedAt = world.nowSec(),
        )
        current.value = first
        launch(first, fetcher, null)
        return StartResult.Started(first)
    }

    /** What an unattended repair is for: the run that broke, how it was started (the retry starts the same way), and the repair's own record. */
    /** [signInWarned]: the fetcher's previous repair already ended *Needs a sign-in* on a site whose sign-in auto-fetch cannot take, so its warning is not written again (DEB-10145, FR-17.16). */
    private class Repair(val failure: RunFailure, val trigger: RunTrigger, val recordId: Long, val signInWarned: Boolean = false)

    private fun launch(first: InvestigationView, fetcher: Fetcher?, repair: Repair?) {
        val id = first.id
        job = scope.launch(GateClass.BACKGROUND) {
            val outcome = try {
                investigator.run(id, first.url, first.tmdbId, first.pageOnly, fetcher?.id, first.ignoreRobots, fetcher?.recipeJson, repair?.failure?.words) { v -> if (current.value?.id == id && current.value?.state == "running") current.value = v }
            } catch (e: Throwable) {
                if (e is CancellationException && !currentCoroutineContext().isActive) throw e
                Logger.warn("auto-fetch: the investigation failed: ${e.message}", "autofetch")
                null
            }
            val now = current.value
            if (now?.id != id || now.state != "running") return@launch   // stopped, or replaced
            if (repair != null && fetcher != null) { settleRepair(fetcher, repair, outcome); return@launch }
            if (outcome == null) {
                val reason = "the investigation failed unexpectedly; nothing was written"
                current.value = now.copy(
                    state = "failed", reason = reason,
                    report = BugReport.build(ReportInput(
                        id = now.id, host = now.host, pageOnly = now.pageOnly, ended = "failed", reason = reason,
                        reasonIsModelWords = false, model = null, effort = "", turns = now.turns, requests = now.requests,
                        spentMicroUsd = now.spentMicroUsd, steps = now.steps, recipe = null, proof = null, refusals = emptyList(),
                        ignoreRobots = now.ignoreRobots,
                    )),
                )
                return@launch
            }
            held = outcome.held
            current.value = outcome.view
        }
    }

    /**
     * DEB-8877 (FR-17.8) — a run that failed asks for its repair. It starts only when `[ai.autofetch] repair` is on, the job can run and is under its
     * limit, the fetcher has had no repair in the last 24 hours (whatever came of it), the investigation slot is free and the fetcher has a recipe to
     * start from. Every one of those that is not so ends it quietly: the run's failure stands as it was.
     */
    override suspend fun failed(fetcher: Fetcher, trigger: RunTrigger, failure: RunFailure) {
        if (!world.enabled() || !ai.repairEnabled()) return
        if (fetcher.recipe == null || Urls.siteOf(fetcher.pageUrl) == null) return
        // DEB-11810 (FR-3.6) — a fetcher that has stopped its own schedule starts no repair; *Try again* is the admin's.
        if (fetcher.state == AutofetchEngine.STATE_SIGN_IN) return
        // DEB-11810 (FR-17.8, FR-17.16) — the team's reader costs nothing, so a site that has one is repaired whether or not AI is on and the month is spent; the investigation then runs the reader alone and stops where the model would begin.
        val settings = ai.settings()
        if ((settings == null || ai.spentMicroUsd() >= settings.limitMicroUsd) && !investigator.hasReader(fetcher.site)) return
        if (current.value != null) return
        val now = world.nowSec()
        // DEB-8850 (FR-17.16) — a repair that ended *Needs a sign-in* waits for a session saved after it began; one saved since repairs at once, whatever is left of the 24 hours.
        val last = store.lastRepair(fetcher.id)
        // DEB-10145 (FR-17.16) — on a site whose sign-in auto-fetch cannot take, no session will ever be saved: the hold does not apply, and the repair keeps its one try a day.
        val noSession = SiteSessions.takesNoSession(fetcher.site)
        val waitingForSession = !noSession && last != null && last.second == REPAIR_NEEDS_SIGN_IN
        if (waitingForSession) { if ((store.session(fetcher.site)?.savedAt ?: Long.MIN_VALUE) <= last!!.first) return }
        else if (last?.let { now - it.first < REPAIR_EVERY_SEC } == true) return
        val fresh = store.fetcher(fetcher.id) ?: return
        val id = newId()
        held = null
        val first = InvestigationView(
            id = id, state = "running", url = fresh.pageUrl, host = Urls.host(fresh.pageUrl).orEmpty(), tmdbId = fresh.tmdbId, pageOnly = fresh.pageOnly, fetcherId = fresh.id,
            ignoreRobots = fresh.ignoreRobots, steps = Investigator.STEP_LABELS.map { (k, l) -> StepView(k, l) }, startedAt = now,
        )
        current.value = first
        launch(first, fresh, Repair(failure, trigger, store.startRepair(fresh.id, now), signInWarned = noSession && last?.second == REPAIR_NEEDS_SIGN_IN))
    }

    /**
     * What a finished repair does. A recipe that proves and numbers every episode already placed as it is numbered now is saved, and the run is tried again
     * at once. One that would move a placed episode waits as the fetcher's review, saving nothing. Anything else leaves the failure standing.
     */
    private suspend fun settleRepair(f: Fetcher, repair: Repair, outcome: Outcome?) {
        val now = world.nowSec()
        val h = outcome?.held
        fun end(status: String, summary: String) { store.finishRun(repair.recordId, now, status, summary, emptyList()) }
        if (outcome == null || h == null) {
            // Failed, out of steps, at the limit: the in-memory view goes; the AI job's own last-run line already says why.
            current.value = null
            // DEB-8850 (FR-17.16) — the site plays it only to someone signed in: say so once, and wait for a session saved after this repair began.
            if (outcome?.view?.needsSignIn == true) {
                val stored = store.session(f.site) != null
                end(REPAIR_NEEDS_SIGN_IN, outcome.view.reason ?: "needs a sign-in")
                // DEB-10145 (FR-17.16) — a site whose sign-in auto-fetch cannot take: no session to wait for, and the warning is written once, again only after a repair that ended some other way.
                if (SiteSessions.takesNoSession(f.site)) {
                    // DEB-11810 (FR-3.6) — the fetcher stops its own schedule; the strikes its run gave come back. FR-17.16's warning below is the Activity line for it.
                    engine?.enterSignIn(f, SignIn.stateReason(outcome.view.reason ?: SignIn.runSentence(f.site)), repair.failure.struck, warn = false)
                    if (!repair.signInWarned) world.activity("warn", "Auto-fetch could not repair ${f.name}: ${f.site} plays it only to someone signed in, and auto-fetch can't sign in to ${f.site}.")
                    return
                }
                world.activity("warn", if (stored) "Auto-fetch could not repair ${f.name}: the session stored for ${f.site} did not open it. Paste a new one on AI ▸ Fetchers." else "Auto-fetch could not repair ${f.name}: ${f.site} plays it only to someone signed in. Paste a session for ${f.site} on AI ▸ Fetchers.")
                return
            }
            end("failed", outcome?.view?.reason ?: "the repair failed unexpectedly")
            return
        }
        val moved = RepairNumbering.moved(store.items(f.id), h.proof)
        if (h.recipe.numbering.kind == "mapped" || moved.isNotEmpty()) {
            // The proposal stays where *Re-investigate page* leaves its own: Keep saves it (FR-10), and nothing was written.
            held = h
            current.value = outcome.view
            end("review", if (moved.isNotEmpty()) "would renumber ${moved.size} placed ${if (moved.size == 1) "episode" else "episodes"}" else "numbers its items by a mapping")
            world.activity("warn", "Auto-fetch found a repair for ${f.name} that changes its numbering. It waits for you on AI ▸ Fetchers.")
            return
        }
        val saved = service.replaceRecipe(f.id, h.recipe, h.mapping)
        current.value = null
        if (saved is SaveResult.Refused) { end("failed", saved.reason); return }
        end("repaired", "${repair.failure.step} changed on ${f.site}")
        // DEB-9662 (FR-17.15) — on a site with a reader the team wrote, a saved recipe whose files are no longer that reader's own is the agent's mend of it: the engineer is told to update the seed.
        val seed = SiteSeeds.forSite(f.site)
        if (seed != null && h.recipe.script != null && !seed.isOwn(h.recipe.script)) world.activity("info", "Auto-fetch repaired the team's reader for ${f.site}.")
        else world.activity("info", "Auto-fetch repaired ${f.name}: ${repair.failure.step} changed on ${f.site}.")
        // The run is tried again at once; one that fails again is not repaired again today.
        engine?.let { e -> retry = scope.launch(GateClass.BACKGROUND) { e.run(f.id, repair.trigger) } }
    }

    /** *Stop* (FR-5.5): ends it, discards what it found, writes nothing. */
    fun stop(id: String): Boolean {
        val v = current.value ?: return false
        if (v.id != id || v.state != "running") return false
        job?.cancel()
        held = null
        current.value = v.copy(state = "stopped", reason = "stopped; nothing was written")
        ai.noteRun("stopped · nothing was written · ${AiPricing.usd(v.spentMicroUsd)}")
        return true
    }

    /** *Discard*, or dismissing a failed state: the finished investigation, and the recipe it held, go. */
    fun discard(id: String): Boolean {
        val v = current.value ?: return false
        if (v.id != id || v.state == "running") return false
        held = null
        current.value = null
        return true
    }

    /** FR-16.1 on the review: what Keep would do. Nothing has been placed, so nothing is deleted; the counts are the server's own. */
    fun preview(id: String, retention: RetentionSpec): RetentionPreview? {
        val v = current.value?.takeIf { it.id == id && it.state == "review" } ?: return null
        val onPage = v.review?.found ?: return null
        return RetentionPreview(0, if (retention.keepsAll) onPage else minOf(retention.keep, onPage), onPage)
    }

    suspend fun save(id: String, c: InvestigationSave): InvestigationSaveResult {
        val v = current.value
        val h = held
        if (v == null || v.id != id || v.state != "review" || h == null) return InvestigationSaveResult.Refused(404, "there is no investigation waiting to be saved")
        val result: SaveResult = if (v.fetcherId != null) service.replaceRecipe(v.fetcherId, h.recipe, h.mapping, c.accept)
        else service.save(SaveRequest(
            url = v.url, tmdbId = v.tmdbId, pageOnly = v.pageOnly, recipe = h.recipe, libraryPath = c.libraryPath ?: h.libraryPath.ifBlank { null },
            name = c.name?.takeIf { it.isNotBlank() } ?: h.name, schedule = c.schedule, retention = c.retention, mapping = h.mapping, accept = c.accept,
        ), ignoreRobots = v.ignoreRobots)
        return when (result) {
            is SaveResult.Saved -> {
                if (current.value?.id == id) { held = null; current.value = null }
                InvestigationSaveResult.Saved(result.fetcher, result.proof, c.runFirst)
            }
            is SaveResult.Refused -> InvestigationSaveResult.Refused(result.status, result.reason, result.proof)
        }
    }
}
