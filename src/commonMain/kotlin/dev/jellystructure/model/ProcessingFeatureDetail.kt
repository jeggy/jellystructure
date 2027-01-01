package dev.jellystructure.model

import kotlinx.serialization.Serializable

// DEB-11744 (DEB-11476, FR-12) — what a processing feature's own page reads: `GET /api/processing/{feature}/detail` seeds it and
// `processing_feature_detail` follows, pushed only to a socket that has that feature open. One type for both, so the seed and the push
// are the same shape (FR-12.2). Every name, count, sentence and reason is built on the server (features spec FR-12.1); the admin composes
// none of them. Additive: nothing here replaces a field Activity ▸ Now reads (FR-12.5).

/** The header's controls, with the reasons a disabled one gives (features spec FR-11). */
@Serializable
data class FeatureControls(
    val canRun: Boolean = true,
    val runReason: String? = null,
    /** *Run anyway* takes *Run now*'s place while the feature is holding for a TV; never both (spec FR-3.3). */
    val runAnyway: Boolean = false,
    /** The scan to tell `POST /api/pipeline/{jobId}/run-anyway` about; set with [runAnyway]. */
    val runAnywayJobId: String? = null,
    val canEmpty: Boolean = false,
    val emptyReason: String? = null,
    val emptyTitle: String? = null,
    val emptyBody: String? = null,
    val emptyKeep: String? = null,
    /** *Cancel run* is only on a feature that runs inside the scan, and says it stops the whole scan (spec FR-3.3). */
    val canCancelRun: Boolean = false,
    val cancelRunHint: String? = null,
    /** True when the feature is off: the header links *Off in Settings →* to its row. */
    val settingsLink: Boolean = false,
)

/** The item being read, its own bar, and what the server has measured about its pace (spec FR-4). Pace is never estimated by the page. */
@Serializable
data class FeatureNow(
    /** *{Series} · Season 2*, *album 212 of 640*'s subject. */
    val item: String? = null,
    /** *episode 4 of 10*; null when the server has no count. */
    val countText: String? = null,
    val current: Int? = null,
    val total: Int? = null,
    val pct: Int? = null,
    /** *about 2 min an episode* — only when measured. */
    val speedText: String? = null,
    /** *about 14 min left* — only when measured. */
    val etaText: String? = null,
    val etaSeconds: Long? = null,
    /** Up to four items being read at once (the pooled parts), each as a sentence. */
    val inFlight: List<String> = emptyList(),
    /** *and 3 more* when more than four are in flight; null otherwise. */
    val moreText: String? = null,
)

/** One part of a feature: `done` | `running` | `waiting` | `skipped` | `blocked` | `idle` (the spec's FR-5.1 rows). */
@Serializable
data class FeaturePart(
    val id: String,
    val name: String,
    val state: String = "idle",
    /** The closing sentence of a done part, *412 waiting*, or *n of m* with the item. */
    val text: String? = null,
    val current: Int? = null,
    val total: Int? = null,
    val item: String? = null,
    /** Why a part is skipped or blocked (the part's own reason). */
    val reason: String? = null,
    val waiting: Int? = null,
)

/** One failed item, newest first (spec FR-6). A job's Retry is `POST /api/jobs/{id}/retry`; anything else is `POST /api/processing/{feature}/retry` with [itemId]. */
@Serializable
data class FeatureFailedItem(
    val item: String,
    val error: String,
    val canRetry: Boolean = true,
    val retryReason: String? = null,
    /** The failed `media_job`'s id, when the failure is a job. */
    val jobId: String? = null,
    /** The title to run the part for again, when the failure is not a job. */
    val itemId: String? = null,
)

@Serializable
data class FeatureFailed(val items: List<FeatureFailedItem> = emptyList(), val total: Int = 0, val moreText: String? = null)

/** A group of waiting jobs: [key] is what `POST /api/processing/{feature}/waiting/cancel` takes. */
@Serializable
data class FeatureWaitingGroup(val key: String, val label: String, val count: Int, val countText: String)

@Serializable
data class FeatureWaiting(
    val groups: List<FeatureWaitingGroup> = emptyList(),
    /** Every waiting job of this feature, not only the groups drawn. */
    val total: Int = 0,
    val totalText: String? = null,
    val moreText: String? = null,
    /** True for the four features that queue work: each group has *Cancel*. Music's *Next to match* is not a queue and has none (spec FR-7.4). */
    val canCancel: Boolean = false,
    /** Set when each group's *Cancel* is shown but cannot act (the feature is off, spec FR-11.3); the page draws it disabled with this reason. */
    val cancelReason: String? = null,
)

@Serializable
data class FeatureLog(
    /** *Log · this run*, or *Log · the run 2 h ago* when the feature is idle (spec FR-8.3). */
    val title: String = "",
    val lines: List<ActivityLogLine> = emptyList(),
)

/** `GET /api/processing/{feature}/detail`, and the body of `processing_feature_detail`. */
@Serializable
data class FeatureDetail(
    val id: String,
    val name: String,
    /** `running` | `holding` | `waiting` | `idle` | `off` | `unavailable`. */
    val state: String = "idle",
    /** One sentence of what the feature does. */
    val about: String = "",
    val controls: FeatureControls = FeatureControls(),
    val now: FeatureNow? = null,
    /** *Living-room TV is playing* while the feature is holding for a TV (the Now block of a holding page); null otherwise. */
    val holdingText: String? = null,
    val parts: List<FeaturePart> = emptyList(),
    val failed: FeatureFailed = FeatureFailed(),
    val waiting: FeatureWaiting = FeatureWaiting(),
    val log: FeatureLog = FeatureLog(),
    /** What an idle or off feature shows in place of Now: when it last ran and the server's next (spec FR-11.2). */
    val lastRan: String = "",
    val next: String = "",
)

/** `POST /api/processing/{feature}/waiting/cancel`'s body. */
@Serializable
data class FeatureGroupRequest(val group: String = "")

/** `POST /api/processing/{feature}/retry`'s body: the title the part is run for again. */
@Serializable
data class FeatureRetryRequest(val item: String = "")

/** What *Cancel* on a waiting group did, in the server's words, and the page's new detail. */
@Serializable
data class FeatureGroupCancelled(val removed: Int = 0, val text: String = "", val detail: FeatureDetail? = null)
