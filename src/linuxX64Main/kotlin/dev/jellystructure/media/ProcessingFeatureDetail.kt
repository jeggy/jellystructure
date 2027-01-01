package dev.jellystructure.media

import dev.jellystructure.config.ProcessingFeature
import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.jobs.MediaJobSnapshot
import dev.jellystructure.model.ActivityFeature
import dev.jellystructure.model.ActivityLogLine
import dev.jellystructure.model.ActivityRun
import dev.jellystructure.model.ActivityRunLine
import dev.jellystructure.model.FeatureControls
import dev.jellystructure.model.FeatureFailed
import dev.jellystructure.model.FeatureFailedItem
import dev.jellystructure.model.FeatureLog
import dev.jellystructure.model.FeatureNow
import dev.jellystructure.model.FeaturePart
import dev.jellystructure.model.FeatureWaiting
import dev.jellystructure.model.FeatureWaitingGroup
import dev.jellystructure.model.MediaKind

// DEB-11744 (DEB-11476, FR-12) — what a processing feature's own page reads, built from what the server already knows. Every function here is pure: the service gathers
// the inputs (job rows, the run's steps, the log) and these build the sentences, so the caps and the wording are tested rather than eyeballed (features spec FR-12.1).

object FeatureDetailViews {
    const val GROUPS_MAX = 20
    const val FAILED_MAX = 20
    const val IN_FLIGHT_MAX = 4
    const val LOG_MAX = 200

    /** What a job's failure starts with when its title has left the library (`MediaJobQueue`). */
    const val ITEM_GONE = "Media item no longer exists"

    /** FR-3.1 — one sentence of what each feature does, the page's header line. */
    private val ABOUT = mapOf(
        ProcessingFeatures.FIND to "Looks for new and changed files and reads what is in them.",
        ProcessingFeatures.METADATA to "Pulls titles' details and artwork, writes the NFO files and tells Jellyfin.",
        ProcessingFeatures.SEGMENTS to "Finds where each intro and the credits start and end.",
        ProcessingFeatures.HEALTH to "Reads files end to end and checks their tracks for damage.",
        ProcessingFeatures.SUBTITLES to "Gets subtitles ready and checks that they fit the picture.",
        ProcessingFeatures.SUGGESTIONS to "Builds each viewer's recommendations and the household's suggestions.",
        ProcessingFeatures.MUSIC to "Reads the music library, matches it on the music database and fills in covers, lyrics and tags.",
        ProcessingFeatures.AUDIOBOOKS to "Reads the audiobook library.",
        ProcessingFeatures.DIRECT_PLAY to "Repairs files so every device can play them directly.",
    )

    fun about(featureId: String): String = ABOUT[featureId].orEmpty()

    /** What one thing the feature reads is called, for *album 212 of 640*. */
    private fun noun(featureId: String): String = when (featureId) {
        ProcessingFeatures.MUSIC -> "album"
        ProcessingFeatures.AUDIOBOOKS -> "book"
        ProcessingFeatures.SEGMENTS -> "episode"
        ProcessingFeatures.HEALTH, ProcessingFeatures.DIRECT_PLAY -> "file"
        else -> "title"
    }

    /** *about 14 min left*; only for a measured value (spec FR-4.2). */
    fun etaText(seconds: Long?): String? = seconds?.let {
        when {
            it < 60 -> "less than a minute left"
            it < 90 * 60 -> "about ${(it + 30) / 60} min left"
            else -> "about ${(it + 1800) / 3600} h left"
        }
    }

    /** *about 2 min an episode*, from a measured seconds-per-unit. */
    private fun paceText(secondsPerUnit: Long?, noun: String): String? = secondsPerUnit?.let {
        val a = if (noun.first() in "aeiou") "an" else "a"
        if (it < 90) "about $it s $a $noun" else "about ${(it + 30) / 60} min $a $noun"
    }

    // ── Now ──────────────────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * FR-4 — the item being read. A queue feature reads its running jobs (the first is the item, any others are in flight); a feature that runs in the scan reads the
     * part that is running and the items the workers hold. Speed and time left are drawn only when measured (a [paceSeconds] or an `etaSeconds` on a job).
     */
    fun now(
        feature: ProcessingFeature, running: List<MediaJobSnapshot>, paceSeconds: (String) -> Long?,
        step: RunProgress.StepState?, activeItems: List<String>,
    ): FeatureNow? {
        val noun = noun(feature.id)
        if (running.isNotEmpty()) {
            val job = running.first()
            // Intro & credits' fingerprint passes name the episode they are on (3/10) in the job's live detail; every other job counts its files.
            val pos = if (feature.id == ProcessingFeatures.SEGMENTS) SegmentDetail.position(job.speed) else null
            val current = pos?.first ?: (job.filesDone + 1).takeIf { job.fileCount > 1 }?.coerceAtMost(job.fileCount)
            val total = pos?.second ?: job.fileCount.takeIf { it > 1 }
            val eta = running.mapNotNull { it.etaSeconds }.takeIf { it.isNotEmpty() }?.sum()
            val others = running.drop(1).map { it.label }
            return FeatureNow(
                item = job.label,
                countText = if (current != null && total != null) "$noun $current of $total" else null,
                current = current, total = total,
                pct = job.pct.toInt().coerceIn(0, 100).takeIf { job.fileCount > 1 || job.pct > 0.0 },
                speedText = if (feature.id == ProcessingFeatures.SEGMENTS) paceText(paceSeconds(job.id), noun) else null,
                etaText = etaText(eta), etaSeconds = eta,
                inFlight = others.take(IN_FLIGHT_MAX), moreText = moreText(others.size - IN_FLIGHT_MAX),
            )
        }
        if (step == null || !step.running) return null
        val held = activeItems
        return FeatureNow(
            item = step.item,
            countText = if (step.total > 0) "$noun ${(step.current + 1).coerceAtMost(step.total)} of ${step.total}" else null,
            current = if (step.total > 0) step.current else null, total = step.total.takeIf { it > 0 },
            pct = if (step.total > 0) (step.current * 100 / step.total).coerceIn(0, 100) else null,
            inFlight = held.take(IN_FLIGHT_MAX), moreText = moreText(held.size - IN_FLIGHT_MAX),
        )
    }

    private fun moreText(n: Int): String? = if (n > 0) "and $n more" else null

    // ── Parts ────────────────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * FR-5 — one row per part, in the features spec's order. A feature with one part (or none) has no Parts block. [steps] is the run the page follows (the current one, or the
     * last); [runActive] says whether that run is still going, which is what makes a part with no state of its own *waiting* rather than *idle*.
     */
    fun parts(
        feature: ProcessingFeature, view: ProcessingFeatureView, steps: Map<String, RunProgress.StepState>, plan: Set<String>, runActive: Boolean, queuedByType: Map<String, Int>,
    ): List<FeaturePart> {
        if (feature.parts.size < 2) return emptyList()
        return view.parts.map { p ->
            val st = steps[p.id]
            val waiting = (FileCheckSchedule.jobTypeFor(p.id) ?: p.id.takeIf { it == "prewarm_subtitles" })?.let { queuedByType[it] ?: 0 }
            val state = when {
                !p.on -> "skipped"
                !p.canRun -> "blocked"
                st?.running == true -> "running"
                st != null -> "done"
                runActive && p.id in plan -> "waiting"
                else -> "idle"
            }
            FeaturePart(
                id = p.id, name = p.name, state = state,
                text = when (state) {
                    "done" -> st?.summary?.takeIf { it.isNotBlank() }
                    "running" -> st?.takeIf { it.total > 0 }?.let { "${(it.current + 1).coerceAtMost(it.total)} of ${it.total}" }
                    else -> null
                } ?: waiting?.takeIf { it > 0 && state != "skipped" && state != "blocked" }?.let { "${spaced(it)} waiting" },
                current = st?.takeIf { state == "running" && it.total > 0 }?.current, total = st?.takeIf { state == "running" && it.total > 0 }?.total,
                item = st?.takeIf { state == "running" }?.item,
                reason = p.reason.takeIf { state == "skipped" || state == "blocked" },
                waiting = waiting,
            )
        }
    }

    // ── Controls ─────────────────────────────────────────────────────────────────────────────────────────────────────

    /** FR-3.3 — the controls Activity already has for the feature, with the same reasons, and the two the page adds a rule for (*Run anyway*, *Cancel run*). */
    fun controls(af: ActivityFeature, run: ActivityRun): FeatureControls {
        val onRunCard = run.lines.firstOrNull { it.featureId == af.id }
        val holdingRun = run.state == "holding" && onRunCard?.state == "holding"
        val inScan = !af.queuesWork && run.canCancel && (af.state == "running" || af.state == "holding" || onRunCard?.state == "running" || onRunCard?.state == "holding")
        val off = af.state == "off"
        return FeatureControls(
            canRun = af.canRun, runReason = af.runReason,
            runAnyway = holdingRun && run.canRunAnyway, runAnywayJobId = run.jobId.takeIf { holdingRun && run.canRunAnyway },
            // FR-11.3 — Off disables every action, not only Run now: Empty keeps its button and says why.
            canEmpty = af.canEmpty && !off, emptyReason = if (off && af.queuesWork) OFF_ACTION else af.emptyReason,
            emptyTitle = af.emptyTitle.takeIf { !off }, emptyBody = af.emptyBody.takeIf { !off }, emptyKeep = af.emptyKeep.takeIf { !off },
            canCancelRun = inScan, cancelRunHint = if (inScan) "This stops the whole scan, not only ${af.name}." else null,
            settingsLink = af.settingsLink,
        )
    }

    /** FR-11.3 — the reason every disabled action of an Off feature gives (Run now has the longer sentence of Activity). */
    const val OFF_ACTION = "Off in Settings."

    /** FR-11.3 — an Off feature's failed rows keep their Retry, disabled with [OFF_ACTION]. */
    fun failedOff(f: FeatureFailed): FeatureFailed = f.copy(items = f.items.map { it.copy(canRetry = false, retryReason = OFF_ACTION) })

    /** FR-11.3 — an Off feature's waiting groups keep their Cancel, disabled with [OFF_ACTION]. */
    fun waitingOff(w: FeatureWaiting): FeatureWaiting = if (w.canCancel) w.copy(cancelReason = OFF_ACTION) else w

    /** FR-11 — the header's chip: *waiting* is queued work with nothing being read. */
    fun state(af: ActivityFeature, run: ActivityRun = ActivityRun()): String = when {
        af.state != "off" && holdingLine(af, run) != null -> "holding"
        af.state == "idle" && af.queuesWork && af.waiting > 0 -> "waiting"
        else -> af.state
    }

    /** FR-11.1 — the run card's line for this feature while the scan holds for a TV: the feature is holding even when its own summary reads running. */
    fun holdingLine(af: ActivityFeature, run: ActivityRun): ActivityRunLine? =
        if (run.state == "holding") run.lines.firstOrNull { it.featureId == af.id && it.state == "holding" } else null

    /** FR-12.7 — which TV is playing, in the server's words: the queue's own hold, or the held scan's line. */
    fun holdingText(af: ActivityFeature, run: ActivityRun): String? =
        af.holdingText.takeIf { af.state == "holding" } ?: holdingLine(af, run)?.text?.takeIf { it.isNotBlank() }

    // ── Waiting ──────────────────────────────────────────────────────────────────────────────────────────────────────

    private val SEASON_TAG = Regex("""(?:^|[\s·])S(\d{1,3})(?:E\d{1,4})?\s*$""")

    /** One waiting job's group: *{Series} · Season 2*, *Films*; by title for Make files play directly (spec FR-7.1). The key is what *Cancel* sends back, so it is the same function. */
    fun groupOf(featureId: String, ref: MediaJobQueue.QueuedRef, kinds: Map<String, Pair<MediaKind, String>>): Pair<String, String> {
        val known = kinds[ref.mediaId]
        val title = known?.second ?: ref.label.removePrefix("Make file play directly · ").replace(SEASON_TAG, "").trim()
        if (featureId == ProcessingFeatures.DIRECT_PLAY) return ref.mediaId to title
        val season = SEASON_TAG.find(ref.label)?.groupValues?.get(1)?.toInt()
        return when {
            season != null -> "${ref.mediaId}:s$season" to "$title · ${if (season == 0) "Specials" else "Season $season"}"
            known?.first == MediaKind.TV_SHOW -> "${ref.mediaId}:all" to "$title · all seasons"
            else -> FILMS_KEY to "Films"
        }
    }

    const val FILMS_KEY = "films"

    /** FR-7.1 — up to 20 groups in the order the queue will reach them, each with its count; [total] is every waiting job of the feature, not only the ones drawn. */
    fun waiting(featureId: String, refs: List<MediaJobQueue.QueuedRef>, kinds: Map<String, Pair<MediaKind, String>>, total: Int, canCancel: Boolean): FeatureWaiting {
        if (total == 0 && refs.isEmpty()) return FeatureWaiting(canCancel = canCancel)
        val order = LinkedHashMap<String, Pair<String, Int>>()
        for (r in refs) {
            val (key, label) = groupOf(featureId, r, kinds)
            val cur = order[key]
            order[key] = label to ((cur?.second ?: 0) + 1)
        }
        val groups = order.entries.take(GROUPS_MAX).map { (key, v) -> FeatureWaitingGroup(key, v.first, v.second, "${spaced(v.second)} ${nounOf(featureId, v.second)}") }
        return FeatureWaiting(
            groups = groups, total = total, totalText = "${spaced(total)} waiting",
            moreText = moreText(order.size - GROUPS_MAX), canCancel = canCancel,
        )
    }

    // ── Failed ───────────────────────────────────────────────────────────────────────────────────────────────────────

    /** FR-6.1 — failed jobs, newest first (the query's order), up to 20 and *and N more*. A job's Retry is `POST /api/jobs/{id}/retry`. */
    fun failedJobs(jobs: List<MediaJobSnapshot>, total: Int): FeatureFailed = FeatureFailed(
        items = jobs.take(FAILED_MAX).map { j ->
            // FR-6.3: a title that has left the library cannot be read again, whatever the button does (the job only fails the same way).
            val gone = j.error?.trim()?.startsWith(ITEM_GONE) == true
            FeatureFailedItem(
                item = j.label, error = failureSentence(j.error), jobId = j.id,
                canRetry = !gone, retryReason = if (gone) "This title is no longer in the library." else null,
            )
        },
        total = total, moreText = moreText(total - FAILED_MAX),
    )

    private fun failureSentence(error: String?): String = error?.trim()?.takeIf { it.isNotEmpty() }?.let { if (it.last() in ".!?") it else "$it." } ?: "It did not finish."

    private val POOLED_FAILURE = Regex("""^(?:\[W#\d+] )?(\S+) failed for '(.*)': (.*)$""")

    /**
     * FR-6.1 — a failure that is not a job (a pooled metadata part, a Music album) is a WARN or ERROR line the run wrote for one of this feature's parts, newest first. It can be
     * run again for one title only when the line names the title (its `mediaId`) and the feature is one a single-title run covers (features spec FR-10.2).
     */
    fun failedLines(featureId: String, lines: List<ActivityEntry>): FeatureFailed {
        val failures = lines.filter { it.level == "WARN" || it.level == "ERROR" }.mapNotNull { l ->
            val m = POOLED_FAILURE.find(l.message)
            when {
                m != null -> Triple(l, m.groupValues[2], failureSentence(m.groupValues[3]))
                l.level == "ERROR" -> Triple(l, ProcessingFeatures.partName(l.step.orEmpty()) ?: ProcessingFeatures.feature(featureId)?.name.orEmpty(), failureSentence(l.message))
                else -> null
            }
        }.sortedByDescending { it.first.id }
        val retryable = featureId in TitleRefresh.MENU_ORDER
        val items = failures.take(FAILED_MAX).map { (l, item, error) ->
            val title = l.mediaId?.takeIf { retryable }
            FeatureFailedItem(
                item = item, error = error, canRetry = title != null, itemId = title,
                retryReason = if (title != null) null else if (!retryable) "This runs for the whole library. Run it again with Run now." else "This line does not say which title it was.",
            )
        }
        return FeatureFailed(items = items, total = failures.size, moreText = moreText(failures.size - FAILED_MAX))
    }

    // ── Log ──────────────────────────────────────────────────────────────────────────────────────────────────────────

    /** FR-8 — this run's lines for this feature only, oldest first so the newest is at the bottom; the page filters *Errors only* by `level`. */
    fun log(title: String, lines: List<ActivityEntry>): FeatureLog = FeatureLog(
        title = title,
        lines = lines.sortedBy { it.id }.takeLast(LOG_MAX).map { e ->
            ActivityLogLine(ts = e.ts, level = e.level.lowercase(), who = e.step?.let { ProcessingFeatures.partName(it) }, text = e.message)
        },
    )
}
