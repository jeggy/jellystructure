package dev.jellystructure.api

import dev.jellystructure.encodeURIComponent
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import dev.jellystructure.model.ActivityEmptied
import dev.jellystructure.model.ActivityHistory
import dev.jellystructure.model.ActivityRefusal
import dev.jellystructure.model.ActivityRunLog
import dev.jellystructure.model.ActivityRunStarted
import dev.jellystructure.model.ActivityView
import dev.jellystructure.model.FeatureDetail
import dev.jellystructure.model.FeatureGroupCancelled
import dev.jellystructure.model.FeatureGroupRequest
import dev.jellystructure.model.FeatureRetryRequest
import io.ktor.client.request.delete
import kotlinx.serialization.Serializable

// DEB-1664 (FR-12) — `GET /api/processing`: the nine features with every value and every sentence built on the server.
// Mirrors `media/ProcessingState.kt`'s views field for field; the defaults match the server's, because the server leaves a
// default-valued field out of the body.

@Serializable
data class ProcessingPartView(
    val id: String, val name: String, val on: Boolean = false, val canRun: Boolean = true, val reason: String? = null,
    /** DEB-2830 (DEB-2823, FR-2.1) — *when nobody has watched anything new*: the label, the three choices with the server's sentence for each, and the note under both. */
    val quietLabel: String? = null,
    val quiet: List<QuietOptionView> = emptyList(),
    val quietNote: String? = null,
)

@Serializable
data class QuietOptionView(val value: String = "", val label: String = "", val said: String = "")

@Serializable
data class ProcessingFeatureView(
    val id: String,
    val name: String,
    val queuesWork: Boolean = false,
    val enabled: Boolean = false,
    /** Shown on and disabled (Find new & changed). */
    val locked: Boolean = false,
    val canRun: Boolean = true,
    /** `on` | `off` | `unavailable` | `running` | `waiting` (held for a TV). */
    val state: String = "on",
    val reason: String? = null,
    val interval: String = "",
    val lastRanAt: Long? = null,
    val lastRan: String = "",
    val nextAt: Long? = null,
    val next: String = "",
    val waiting: Int = 0,
    val waitingText: String = "",
    val parts: List<ProcessingPartView> = emptyList(),
)

@Serializable
data class ProcessingView(
    val features: List<ProcessingFeatureView> = emptyList(),
    val holdingForPlayback: Boolean = false,
    /** FR-4.2 — which device is playing while the household switch holds; null when nothing is being held. */
    val holdingText: String? = null,
)

// DEB-1664 (FR-5, FR-6, FR-9.1) — `GET /api/processing/scan`: the Scan dialog, every sentence built on the server; `POST /api/processing/scan`
// starts the run. Mirrors `media/ScanDialog.kt` field for field, with the server's defaults.

@Serializable
data class ScanPartView(
    val id: String,
    val name: String,
    val queuesWork: Boolean = false,
    val canRun: Boolean = true,
    val reason: String? = null,
    val settingsLink: Boolean = false,
    /** DEB-2830 (DEB-2823, FR-4.1, FR-4.2) — what the part does in this scan while ticked, the line in the same slot while it is not, and the dependent *and ask AI* tick. */
    val does: String? = null,
    val notIn: String? = null,
    val ai: ScanAiTick? = null,
)

@Serializable
data class ScanAiTick(
    val label: String = "and ask AI",
    val line: String = "",
    val short: String = "",
    val canAsk: Boolean = true,
    val reason: String? = null,
    val notInScan: String = "",
)

@Serializable
data class ScanFeatureView(
    val id: String,
    val name: String,
    val queuesWork: Boolean = false,
    val locked: Boolean = false,
    val applies: Boolean = true,
    val canRun: Boolean = true,
    val tickId: String? = null,
    val lede: String = "",
    val short: String? = null,
    val reasonHead: String? = null,
    val reason: String? = null,
    val settingsLink: Boolean = false,
    val parts: List<ScanPartView> = emptyList(),
    val does: String? = null,
    val notIn: String? = null,
)

@Serializable
data class ScanDialogView(
    val title: String = "Scan library",
    val lede: String = "",
    val ledePhone: String = "",
    val scopeName: String? = null,
    val scopeLibraryId: String? = null,
    val recheckOff: String = "",
    val recheckOn: String = "",
    val recheckNote: String = "",
    val legendHead: String = "",
    val legend: String = "",
    val features: List<ScanFeatureView> = emptyList(),
)

@Serializable
data class ScanRunRequest(val library: String? = null, val skip: List<String> = emptyList(), val recheckAll: Boolean = false, val ai: List<String> = emptyList())

@Serializable
data class ScanRunStarted(
    val status: String = "started",
    val jobId: String = "",
    val library: String = "all",
    val skipped: List<String> = emptyList(),
    val skippedText: String = "",
    val skippedNote: String = "",
    /** DEB-2830 (FR-4.4) — *AI: none* or *AI: re-rank 4 viewers*, for the toast. */
    val aiText: String = "AI: none",
)

/** The feature ids a door can ask the dialog to open on (the server's ids, `ProcessingFeatures`). */
object ScanFeatureIds {
    const val MUSIC = "music"
    const val AUDIOBOOKS = "audiobooks"
}

/** What starting a scan came to: the run, a scan already going, or nothing at all. */
sealed class ScanStart {
    data class Started(val run: ScanRunStarted) : ScanStart()
    data object Busy : ScanStart()
    data object Failed : ScanStart()
}

/** What a *Run now* came to (FR-8.2): started, refused with the server's reason (FR-11), or not answered at all. */
sealed class RunNowResult {
    data class Started(val text: String) : RunNowResult()
    data class Refused(val reason: String) : RunNowResult()
    data object Failed : RunNowResult()
}

/** What an *Empty* came to (FR-8.3): done, with the server's sentence and the feature's new summary, refused with a reason, or not answered at all. */
sealed class EmptyResult {
    data class Done(val emptied: ActivityEmptied) : EmptyResult()
    data class Refused(val reason: String) : EmptyResult()
    data object Failed : EmptyResult()
}

/** DEB-11747 (DEB-11476, FR-6, FR-7) — what *Retry* or *Cancel* on a feature's page came to: the server's sentence on a refusal, or nothing at all. */
sealed class FeatureActionResult {
    data class Done(val text: String, val detail: FeatureDetail? = null) : FeatureActionResult()
    data class Refused(val reason: String) : FeatureActionResult()
    data object Failed : FeatureActionResult()
}

object ProcessingApi {
    suspend fun get(): ProcessingView? = runCatching { httpClient.get("/api/processing").body<ProcessingView>() }.getOrNull()

    /** The dialog for everything, or for one library (`library` = its Jellyfin id); null when it cannot be read. */
    suspend fun scanDialog(library: String? = null): ScanDialogView? = runCatching {
        val response = httpClient.get(if (library == null) "/api/processing/scan" else "/api/processing/scan?library=${encodeURIComponent(library)}")
        if (response.status == HttpStatusCode.OK) response.body<ScanDialogView>() else null
    }.getOrNull()

    suspend fun startScan(request: ScanRunRequest): ScanStart = runCatching {
        val response = httpClient.post("/api/processing/scan") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        when (response.status) {
            HttpStatusCode.Accepted -> ScanStart.Started(response.body<ScanRunStarted>())
            HttpStatusCode.Conflict -> ScanStart.Busy
            else -> ScanStart.Failed
        }
    }.getOrDefault(ScanStart.Failed)

    // DEB-2197 (FR-7, FR-8, FR-12.2) — Activity. A first `GET` seeds the page and a reconnect asks again; after that the server pushes.

    suspend fun activity(): ActivityView? = runCatching {
        val response = httpClient.get("/api/processing/activity")
        if (response.status == HttpStatusCode.OK) response.body<ActivityView>() else null
    }.getOrNull()

    suspend fun history(): ActivityHistory? = runCatching {
        val response = httpClient.get("/api/processing/history")
        if (response.status == HttpStatusCode.OK) response.body<ActivityHistory>() else null
    }.getOrNull()

    suspend fun runLog(runId: String): ActivityRunLog? = runCatching {
        val response = httpClient.get("/api/processing/history/${encodeURIComponent(runId)}")
        if (response.status == HttpStatusCode.OK) response.body<ActivityRunLog>() else null
    }.getOrNull()

    suspend fun runNow(feature: String): RunNowResult = runCatching {
        val response = httpClient.post("/api/processing/${encodeURIComponent(feature)}/run")
        when (response.status) {
            HttpStatusCode.Accepted -> RunNowResult.Started(response.body<ActivityRunStarted>().text)
            HttpStatusCode.Conflict -> RunNowResult.Refused(response.body<ActivityRefusal>().reason)
            else -> RunNowResult.Failed
        }
    }.getOrDefault(RunNowResult.Failed)

    suspend fun empty(feature: String): EmptyResult = runCatching {
        val response = httpClient.post("/api/processing/${encodeURIComponent(feature)}/empty")
        when (response.status) {
            HttpStatusCode.OK -> EmptyResult.Done(response.body<ActivityEmptied>())
            HttpStatusCode.Conflict -> EmptyResult.Refused(response.body<ActivityRefusal>().reason)
            else -> EmptyResult.Failed
        }
    }.getOrDefault(EmptyResult.Failed)

    /** *Clear log* (the log's own control, unchanged): empties the retained activity entries and the runs index. */
    suspend fun clearLog(): Boolean = runCatching { httpClient.delete("/api/activity/log").status.value in 200..299 }.getOrDefault(false)

    // DEB-11747 (DEB-11476, FR-12) — a feature's own page. `null` for an id that is no feature (404), which Activity answers with Now and one line.

    suspend fun featureDetail(feature: String): FeatureDetailRead = runCatching {
        val response = httpClient.get("/api/processing/${encodeURIComponent(feature)}/detail")
        when (response.status) {
            HttpStatusCode.OK -> FeatureDetailRead.Found(response.body<FeatureDetail>())
            HttpStatusCode.NotFound -> FeatureDetailRead.Unknown
            else -> FeatureDetailRead.Failed
        }
    }.getOrDefault(FeatureDetailRead.Failed)

    /** *Retry* on a failed job (FR-6.2): the existing `POST /api/jobs/{id}/retry`. */
    suspend fun retryJob(jobId: String): FeatureActionResult = runCatching {
        val response = httpClient.post("/api/jobs/${encodeURIComponent(jobId)}/retry")
        if (response.status.value in 200..299) FeatureActionResult.Done("") else FeatureActionResult.Refused(refusalOf(response))
    }.getOrDefault(FeatureActionResult.Failed)

    /** *Retry* on a failure that is no job (FR-6.2): that feature's part runs again for the one title. */
    suspend fun retryItem(feature: String, item: String): FeatureActionResult = runCatching {
        val response = httpClient.post("/api/processing/${encodeURIComponent(feature)}/retry") {
            contentType(ContentType.Application.Json)
            setBody(FeatureRetryRequest(item))
        }
        if (response.status.value in 200..299) FeatureActionResult.Done("") else FeatureActionResult.Refused(refusalOf(response))
    }.getOrDefault(FeatureActionResult.Failed)

    /** *Cancel* on one waiting group (FR-7.2): one click, the server's sentence and the page's new detail come back. */
    suspend fun cancelWaiting(feature: String, group: String): FeatureActionResult = runCatching {
        val response = httpClient.post("/api/processing/${encodeURIComponent(feature)}/waiting/cancel") {
            contentType(ContentType.Application.Json)
            setBody(FeatureGroupRequest(group))
        }
        if (response.status == HttpStatusCode.OK) response.body<FeatureGroupCancelled>().let { FeatureActionResult.Done(it.text, it.detail) }
        else FeatureActionResult.Refused(refusalOf(response))
    }.getOrDefault(FeatureActionResult.Failed)

    private suspend fun refusalOf(response: io.ktor.client.statement.HttpResponse): String =
        runCatching { response.body<ActivityRefusal>().reason }.getOrNull()?.takeIf { it.isNotBlank() } ?: ""
}

/** What reading a feature's detail came to. */
sealed class FeatureDetailRead {
    data class Found(val detail: FeatureDetail) : FeatureDetailRead()
    data object Unknown : FeatureDetailRead()
    data object Failed : FeatureDetailRead()
}
