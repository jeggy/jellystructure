package dev.jellystructure.api

import io.ktor.client.call.body
import dev.jellystructure.encodeURIComponent
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class QBittorrentPathMapping(
    val local: String = "",
    val remote: String = "",
)

@Serializable
data class QBittorrentConfig(
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val enabled: Boolean = false,
    @SerialName("no_auth") val noAuth: Boolean = false,
    @SerialName("path_mappings") val pathMappings: List<QBittorrentPathMapping> = emptyList(),
    @SerialName("seeding_cache_ttl") val seedingCacheTtl: Long = 600L,
    // Phase 178 §FR-178-3
    @SerialName("throttle_while_playing") val throttleWhilePlaying: Boolean = false,
)

@Serializable
data class TrackerConfig(
    val name: String,
    @SerialName("private") val isPrivate: Boolean = false,
    val hosts: List<String> = emptyList(),
)

@Serializable
data class ArrConfig(
    val enabled: Boolean = false,
    val url: String = "",
    @SerialName("api_key") val apiKey: String = "",
    @SerialName("rescan_after_write") val rescanAfterWrite: Boolean = true,
)

// Phase 136 — Jellyseerr/Overseerr connection (replaces the retired DiscoverFeedConfig chart backend).
@Serializable
data class SeerrConfig(
    val enabled: Boolean = false,
    val url: String = "",
    @SerialName("api_key") val apiKey: String = "",
)

// Phase 157 — Bazarr subtitle connection.
// Phase 218 (FR-218-2) — mirrors the backend's ChromecastConfig.
@Serializable
data class ChromecastConfig(
    val enabled: Boolean = false,
    @SerialName("app_id") val appId: String = "",
    @SerialName("max_sessions") val maxSessions: Int = 2,
    /** Phase 227 — retired (moved to AppConfig.publicUrl); kept so an old response still decodes. Never sent. */
    @SerialName("public_url") val publicUrl: String = "",
)

/** Phase 218 (FR-218-5) — the backend's verdict after fetching its own /cast/ through the public URL. */
@Serializable
data class ReceiverCheck(val reachable: Boolean, val https: Boolean, val detail: String)

@Serializable
data class CastDeviceSummary(val name: String, @SerialName("last_seen") val lastSeen: Long)

/** Phase 218 (FR-218-7) — `verified` only once a real cast has enrolled a receiver. */
@Serializable
data class ChromecastStatus(
    val enabled: Boolean = false,
    @SerialName("app_id_set") val appIdSet: Boolean = false,
    @SerialName("receiver_url") val receiverUrl: String? = null,
    val verified: Boolean = false,
    val devices: List<CastDeviceSummary> = emptyList(),
    @SerialName("last_cast_at") val lastCastAt: Long? = null,
    @SerialName("max_sessions") val maxSessions: Int = 2,
    @SerialName("active_sessions") val activeSessions: Int = 0,
    // 286 (FR-286-2)
    @SerialName("speakers_confirmed_at") val speakersConfirmedAt: Long? = null,
    @SerialName("speaker_name") val speakerName: String? = null,
    // R266 (acceptance 8)
    @SerialName("tv_opens_ravilo_at") val tvOpensRaviloAt: Long? = null,
    @SerialName("tv_opens_ravilo_name") val tvOpensRaviloName: String? = null,
)

@Serializable
data class BazarrConfig(
    val enabled: Boolean = false,
    val url: String = "",
    @SerialName("api_key") val apiKey: String = "",
    @SerialName("auto_search_on_add") val autoSearchOnAdd: Boolean = false,
    @SerialName("show_history_on_title") val showHistoryOnTitle: Boolean = true,
)

@Serializable
data class PipelineStep(
    val step: String = "",
    val enabled: Boolean = true,
    @SerialName("recheck_unchanged") val recheckUnchanged: Boolean = false,
    @SerialName("refresh_this_year") val refreshThisYear: String = "weekly",
    @SerialName("refresh_1_5y") val refresh1To5y: String = "monthly",
    @SerialName("refresh_older") val refreshOlder: String = "6months",
    val scope: String = "missing",
    val overwrite: Boolean = false,
    val minutes: Int = 5,
    val on: String = "summary",
    // Phase 150 — detect_segments options.
    @SerialName("detect_fingerprint") val detectFingerprint: Boolean = false,
    @SerialName("trust_stinger_tags") val trustStingerTags: Boolean = true,
    @SerialName("chapter_keywords") val chapterKeywords: List<String> = emptyList(),
    // Phase 269 — build_recommendations: how often a run really rebuilds (`daily` | `weekly`).
    @SerialName("rebuild_every") val rebuildEvery: String = "weekly",
    // Phase 115 — detect_drift: silently fix "Jellyfin behind" items. Missing here, every Settings save turned it off (DEB-1664, FR-2.5).
    @SerialName("auto_reassert") val autoReassert: Boolean = false,
)

/**
 * DEB-1664 (FR-2.1, FR-2.5) — mirrors the backend's `ProcessingConfig` key for key, so a Settings save sends back every
 * `[processing]` key it was given. The Processing tab (a later slice) edits it; until then it only round-trips.
 */
@Serializable
data class ProcessingConfig(
    val find: FindProcessing = FindProcessing(),
    val metadata: MetadataProcessing = MetadataProcessing(),
    val segments: SegmentsProcessing = SegmentsProcessing(),
    val health: HealthProcessing = HealthProcessing(),
    val subtitles: SubtitlesProcessing = SubtitlesProcessing(),
    val suggestions: SuggestionsProcessing = SuggestionsProcessing(),
    val music: MusicProcessing = MusicProcessing(),
    val audiobooks: AudiobooksProcessing = AudiobooksProcessing(),
)

@Serializable
data class AgeTiers(
    @SerialName("recheck_unchanged") val recheckUnchanged: Boolean = false,
    @SerialName("this_year") val thisYear: String = "weekly",
    @SerialName("one_to_five_years") val oneToFiveYears: String = "monthly",
    val older: String = "6months",
)

@Serializable
data class FindProcessing(val schedule: String = "0 */1 * * *")

@Serializable
data class MetadataProcessing(
    val enabled: Boolean = true,
    val tiers: AgeTiers = AgeTiers(recheckUnchanged = true),
    val tmdb: Boolean = true,
    @SerialName("tmdb_scope") val tmdbScope: String = "all",
    val artwork: Boolean = true,
    @SerialName("artwork_scope") val artworkScope: String = "missing",
    val imdb: Boolean = true,
    val nfo: Boolean = true,
    @SerialName("nfo_overwrite") val nfoOverwrite: Boolean = false,
    val drift: Boolean = true,
    @SerialName("auto_reassert") val autoReassert: Boolean = false,
    @SerialName("rescan_arr") val rescanArr: Boolean = true,
)

@Serializable
data class SegmentsProcessing(
    val enabled: Boolean = false,
    val scope: String = "missing",
    @SerialName("detect_fingerprint") val detectFingerprint: Boolean = false,
    @SerialName("trust_stinger_tags") val trustStingerTags: Boolean = true,
    @SerialName("chapter_keywords") val chapterKeywords: List<String> = emptyList(),
)

@Serializable
data class HealthProcessing(
    val enabled: Boolean = true,
    val verify: Boolean = true,
    @SerialName("verify_tiers") val verifyTiers: AgeTiers = AgeTiers(true, "5years", "5years", "5years"),
    val lengths: Boolean = true,
    @SerialName("lengths_tiers") val lengthsTiers: AgeTiers = AgeTiers(true, "yearly", "2years", "5years"),
    @SerialName("av_sync") val avSync: Boolean = true,
    @SerialName("av_sync_tiers") val avSyncTiers: AgeTiers = AgeTiers(),
)

@Serializable
data class SubtitlesProcessing(
    val enabled: Boolean = true,
    val prewarm: Boolean = true,
    @SerialName("check_fit") val checkFit: Boolean = true,
    @SerialName("check_fit_tiers") val checkFitTiers: AgeTiers = AgeTiers(true, "weekly", "weekly", "weekly"),
)

@Serializable
data class SuggestionsProcessing(
    val enabled: Boolean = true,
    val recommendations: Boolean = true,
    @SerialName("recommendations_every") val recommendationsEvery: String = "weekly",
    val suggestions: Boolean = true,
    @SerialName("suggestions_every") val suggestionsEvery: String = "weekly",
    // DEB-4387 (FR-5) — carried so a save sends back what the server holds (null = not carried over yet on the server).
    @SerialName("recommendations_schedule") val recommendationsSchedule: String? = null,
    @SerialName("suggestions_schedule") val suggestionsSchedule: String? = null,
    // DEB-2827 (DEB-2823, FR-2.1) — carried so a save sends back what the server holds; absent reads as skip_ai there.
    @SerialName("recommendations_quiet") val recommendationsQuiet: String? = null,
    @SerialName("suggestions_quiet") val suggestionsQuiet: String? = null,
)

@Serializable
data class MusicProcessing(
    val enabled: Boolean = true,
    val interval: String = "daily",
    val schedule: String? = null,
    val read: Boolean = true,
    val match: Boolean = true,
    @SerialName("match_scope") val matchScope: String = "missing",
    val compare: Boolean = true,
    val artwork: Boolean = true,
    @SerialName("artwork_scope") val artworkScope: String = "missing",
    val lyrics: Boolean = true,
    @SerialName("lyrics_scope") val lyricsScope: String = "missing",
    val nfo: Boolean = true,
    val tags: Boolean = true,
)

@Serializable
data class AudiobooksProcessing(
    val enabled: Boolean = true,
    val interval: String = "daily",
    val schedule: String? = null,
)

@Serializable
data class ScanConfig(
    val pipeline: List<PipelineStep> = emptyList(),
    // Phase 178 §FR-178-2
    @SerialName("defer_while_playing") val deferWhilePlaying: Boolean = true,
)

// Phase 139 — request-language steering (Original vs Nordic/Danish etc.). Mirrors the backend
// dev.jellystructure.config.RequestLanguageIntent field-for-field, including the provisioned-state
// fields (*ProfileId/*FormatId) — those round-trip untouched since the Settings card only edits the
// admin-typed fields, never those.
@Serializable
data class RequestLanguageIntent(
    val id: String = "",
    val label: String = "",
    val flag: String = "",
    @SerialName("base_profile") val baseProfile: String = "",
    val match: String = "",
    val tags: List<String> = emptyList(),
    val strict: Boolean = false,
    val default: Boolean = false,
    @SerialName("radarr_profile_id") val radarrProfileId: Int? = null,
    @SerialName("sonarr_profile_id") val sonarrProfileId: Int? = null,
    @SerialName("radarr_format_id") val radarrFormatId: Int? = null,
    @SerialName("sonarr_format_id") val sonarrFormatId: Int? = null,
)

@Serializable
data class RequestLanguageConfig(
    val intents: List<RequestLanguageIntent> = emptyList(),
    @SerialName("kids_default") val kidsDefault: String? = null,
)

@Serializable
data class ProvisionPlanLine(val arrKind: String = "", val kind: String = "", val name: String = "", val action: String = "")

@Serializable
data class AppConfig(
    @SerialName("api_keys") val apiKeys: ApiKeys = ApiKeys(),
    @SerialName("language_rules") val languageRules: LanguageRules = LanguageRules(),
    val metadata: MetadataConfig = MetadataConfig(),
    val behavior: Behavior = Behavior(),
    val libraries: List<LibraryMapping> = emptyList(),
    val qbittorrent: QBittorrentConfig? = null,
    val radarr: ArrConfig? = null,
    val sonarr: ArrConfig? = null,
    val lidarr: ArrConfig? = null,   // Phase 284 (dev review 4) — read-only, like the other two
    val seerr: SeerrConfig? = null,
    val bazarr: BazarrConfig? = null,
    // Phase 218 (FR-218-2) — Chromecast; null = off, and off means the phone shows no cast button at all.
    val chromecast: ChromecastConfig? = null,
    /** Phase 227 — the installation's one public address (an https origin), at the root. */
    @SerialName("public_url") val publicUrl: String = "",
    /** DEB-1854 (FR-4) — where an account whose password Jellyfin does not keep changes it; empty = not set. */
    @SerialName("password_change_url") val passwordChangeUrl: String = "",
    /** DEB-2233 (FR-1) — where Ravilo Web is served; empty = not set. */
    @SerialName("ravilo_web_url") val raviloWebUrl: String = "",
    /** DEB-2233 (FR-1) — where jellystructure reaches Jellyfin without a host-routing proxy; empty = `jellyfin_url`. */
    @SerialName("jellyfin_internal_url") val jellyfinInternalUrl: String = "",
    /** DEB-6523 (FR-1) — only single sign-on signs in; the server refuses a password. */
    @SerialName("sign_in_sso_only") val signInSsoOnly: Boolean = false,
    @SerialName("scan_schedule") val scanSchedule: String = "",
    val scan: ScanConfig = ScanConfig(),
    // DEB-1664 (FR-2.5) — the nine processing features; the server carries it over once, the admin only sends back what it was given.
    val processing: ProcessingConfig? = null,
    val trackers: List<TrackerConfig> = emptyList(),
    @SerialName("request_language") val requestLanguage: RequestLanguageConfig = RequestLanguageConfig(),
    // Phase 270 — the AI tab. The key arrives as the `##KEEP##` sentinel when one is saved (never the key).
    val ai: AiConfig = AiConfig(),
    // Phase 317 (FR-317-13) — the A/V sync sidecar (Settings → Advanced), carried on the global Save.
    @SerialName("avsync") val avsync: AvSyncConfig = AvSyncConfig(),
    // Phase 314 (FR-314-15) — where a kind C Dolby Vision version lives (Settings → Advanced).
    @SerialName("file_fix") val fileFix: FileFixConfig = FileFixConfig(),
)

/** Phase 314 (FR-314-15, DEB-875) — mirrors the backend's `FileFixConfig`: the versions library's root. */
@Serializable
data class FileFixConfig(
    @SerialName("dv_versions_root") val dvVersionsRoot: String = "",
)

/** Phase 317 (FR-317-13) — mirrors the backend's `AvSyncConfig`. */
@Serializable
data class AvSyncConfig(
    val enabled: Boolean = false,
    val url: String = "http://avsync:8000",
    @SerialName("timeout_s") val timeoutS: Int = 180,
)

/** Phase 270 — mirrors the backend's `AiConfig` (FR-270-1/2). */
@Serializable
data class AiConfig(
    val enabled: Boolean = false,
    val provider: String = "anthropic",
    @SerialName("api_key") val apiKey: String = "",
    val rerank: AiJobConfig = AiJobConfig(effort = "medium"),
    val themes: AiJobConfig = AiJobConfig(effort = "low"),
    /** Phase 274 — carried on every save, so Settings never resets it. */
    val clusters: AiJobConfig = AiJobConfig(effort = "low"),
    /** Phase 321 — carried on every save. The backend keeps `max_input_chars` and the two per-day/per-ticket bounds. */
    val support: AiJobConfig = AiJobConfig(effort = "medium"),
    /** DEB-2478 — carried on every save, so Settings never resets it. */
    val autofetch: AiAutofetchConfig = AiAutofetchConfig(),
)

/** DEB-3737 (DEB-2474 FR-5.10) — `[ai.autofetch]`: the job's four fields and the investigation's step limit, 6 to 100. */
@Serializable
data class AiAutofetchConfig(
    val enabled: Boolean = false,
    val model: String = "claude-opus-5",
    val effort: String = "medium",
    @SerialName("monthly_limit_usd") val monthlyLimitUsd: Double = 5.0,
    @SerialName("max_turns") val maxTurns: Int = 40,
    /** DEB-8877 (FR-17.8) — carried on every save, so Settings never resets it. */
    val repair: Boolean = true,
) {
    fun job() = AiJobConfig(enabled, model, effort, monthlyLimitUsd)
}

@Serializable
data class AiJobConfig(
    val enabled: Boolean = false,
    val model: String = "claude-opus-5",
    val effort: String = "medium",
    @SerialName("monthly_limit_usd") val monthlyLimitUsd: Double = 5.0,
)

/** Phase 270 (dev review item 1) — `GET /api/ai/status`: everything the tab shows that is not config. */
@Serializable
data class AiModel(val id: String, val label: String, val inputPerMTok: Double, val outputPerMTok: Double, val effort: Boolean)

@Serializable
data class AiJobStatus(
    val spentThisMonthMicroUsd: Long = 0,
    val lastRun: String? = null,
    val lastRunAt: Long? = null,
    val pending: Boolean = false,
    val waiting: Long = 0,           // Phase 272
    val heldBack: String? = null,    // Phase 272 — why what waits was not sent (the monthly limit)
    val estimateMicroUsd: Map<String, Long> = emptyMap(),
    val estimateBasis: String = "",
    /** DEB-1500 (FR-5) — English, from the server: why the job would not run right now; null when it would. */
    val inactiveReason: String? = null,
)

@Serializable
data class AiStatus(
    val keyHint: String? = null,
    val pricesAsOf: String = "",
    val models: List<AiModel> = emptyList(),
    val rerank: AiJobStatus = AiJobStatus(),
    val themes: AiJobStatus = AiJobStatus(),
    val clusters: AiJobStatus = AiJobStatus(),  // Phase 274
    val support: AiJobStatus = AiJobStatus(),   // Phase 321
    val autofetch: AiJobStatus = AiJobStatus(), // DEB-2478
)

@Serializable
data class AiKeyTest(val result: String = "", val detail: String = "")

@Serializable
private data class AiKeyTestRequest(@SerialName("api_key") val apiKey: String)

/** Phase 272 — `GET /api/ai/jobs`: the queue, the batches out and the last five batches (Activity's AI card). */
@Serializable
data class AiQueued(val id: Long = 0, val label: String = "", val reason: String = "", val by: String = "", val queuedAt: Long = 0, val held: Boolean = false)

@Serializable
data class AiOut(val id: String = "", val sentAt: Long = 0, val requests: Long = 0, val counts: Map<String, Long> = emptyMap(), val cancelling: Boolean = false)

@Serializable
data class AiJobView(
    val job: String = "", val label: String = "", val on: Boolean = false, val model: String = "", val modelLabel: String = "",
    val spentMicroUsd: Long = 0, val limitMicroUsd: Long = 0,
    val waiting: List<AiQueued> = emptyList(), val heldBack: String? = null, val out: AiOut? = null,
    /** DEB-2830 (DEB-2823, FR-5.1) — the chip on a row the limit holds back, and *Remove all 37 waiting*, both worded by the server; null when there is none. */
    val heldChip: String? = null, val removeAll: String? = null,
)

@Serializable
data class AiHistory(
    val id: String = "", val job: String = "", val model: String = "", val modelLabel: String = "", val sentAt: Long = 0, val endedAt: Long? = null,
    val requests: Long = 0, val outcome: String? = null, val costMicroUsd: Long? = null, val hasTranscripts: Boolean = false,
)

@Serializable
data class AiJobsView(val enabled: Boolean = false, val jobs: List<AiJobView> = emptyList(), val history: List<AiHistory> = emptyList())

@Serializable
data class AiTranscript(
    val label: String = "", val model: String = "", val effort: String = "", val system: String = "", val sent: String = "",
    val answer: String? = null, val resultType: String? = null, val stopReason: String? = null, val verdict: String? = null,
    val readable: String? = null, val inputTokens: Long = 0, val outputTokens: Long = 0, val costMicroUsd: Long = 0,
)

@Serializable
data class AiBatchDetail(val batch: AiHistory = AiHistory(), val requests: List<AiTranscript> = emptyList())

/** DEB-2830 (DEB-2823, FR-1.1) — one row of `GET /api/ai/viewers`: a Jellyfin user and the AI re-rank switch, every sentence the server's. */
@Serializable
data class AiViewerRow(
    val userId: String = "", val name: String = "", val rerank: Boolean = false, val explicit: Boolean = false, val reason: String = "",
    val lastSeen: String = "", val aiOrder: String = "", val test: Boolean = false, val folded: Boolean = false, val said: String? = null,
)

/** `GET /api/ai/viewers/summary`: the list's count line, its three tabs, its fold, and why every switch is disabled while the installation's AI is off. */
@Serializable
data class AiViewersSummary(
    val line: String = "", val tabs: List<String> = emptyList(), val people: Int = 0, val testAccounts: Int = 0,
    val shownLine: String? = null, val foldedHead: String? = null, val foldedSub: String? = null, val aiOff: String? = null,
)

@Serializable
private data class AiRerankChoice(val rerank: Boolean)

object AiApi {
    suspend fun viewers(): List<AiViewerRow>? = runCatching {
        val r = httpClient.get("/api/ai/viewers")
        if (r.status == HttpStatusCode.OK) r.body<List<AiViewerRow>>() else null
    }.getOrNull()

    suspend fun viewersSummary(): AiViewersSummary? = runCatching {
        val r = httpClient.get("/api/ai/viewers/summary")
        if (r.status == HttpStatusCode.OK) r.body<AiViewersSummary>() else null
    }.getOrNull()

    /** The switch's answer: the row as the server now has it (with what a switch-off did, in [AiViewerRow.said]), or null when it was refused. */
    suspend fun setViewer(userId: String, rerank: Boolean): AiViewerRow? = runCatching {
        val r = httpClient.put("/api/ai/viewers/${encodeURIComponent(userId)}") {
            contentType(ContentType.Application.Json)
            setBody(AiRerankChoice(rerank))
        }
        if (r.status == HttpStatusCode.OK) r.body<AiViewerRow>() else null
    }.getOrNull()

    /** *Remove all waiting* on one job (FR-5.2): null = done, else the server's reason. */
    suspend fun removeAllWaiting(job: String): String? = runCatching {
        val r = httpClient.delete("/api/ai/queue?job=${encodeURIComponent(job)}")
        if (r.status == HttpStatusCode.OK) null else runCatching { r.body<Map<String, String>>()["error"] }.getOrNull() ?: "HTTP ${r.status.value}"
    }.getOrElse { it.message ?: "Couldn't reach the server" }

    suspend fun jobs(): AiJobsView? = runCatching {
        val r = httpClient.get("/api/ai/jobs")
        if (r.status == HttpStatusCode.OK) r.body<AiJobsView>() else null
    }.getOrNull()

    suspend fun batch(id: String): AiBatchDetail? = runCatching {
        val r = httpClient.get("/api/ai/batches/$id")
        if (r.status == HttpStatusCode.OK) r.body<AiBatchDetail>() else null
    }.getOrNull()

    /** null = done; else the server's reason. */
    suspend fun removeQueued(id: Long): String? = runCatching {
        val r = httpClient.delete("/api/ai/queue/$id")
        if (r.status == HttpStatusCode.OK) null else runCatching { r.body<Map<String, String>>()["error"] }.getOrNull() ?: "HTTP ${r.status.value}"
    }.getOrElse { it.message ?: "Couldn't reach the server" }

    suspend fun cancel(id: String): String? = runCatching {
        val r = httpClient.post("/api/ai/batches/$id/cancel")
        if (r.status == HttpStatusCode.OK) null else runCatching { r.body<Map<String, String>>()["error"] }.getOrNull() ?: "HTTP ${r.status.value}"
    }.getOrElse { it.message ?: "Couldn't reach the server" }

    suspend fun status(): AiStatus? = runCatching {
        val r = httpClient.get("/api/ai/status")
        if (r.status == HttpStatusCode.OK) r.body<AiStatus>() else null
    }.getOrNull()

    /** [typedKey] blank = test the saved key. */
    suspend fun testKey(typedKey: String): AiKeyTest? = runCatching {
        httpClient.post("/api/ai/test-key") {
            contentType(ContentType.Application.Json)
            setBody(AiKeyTestRequest(typedKey))
        }.body<AiKeyTest>()
    }.getOrNull()
}

@Serializable
data class ApiKeys(
    @SerialName("tmdb_v3_key") val tmdbV3Key: String = "",
    @SerialName("jellyfin_token") val jellyfinToken: String = "",
    @SerialName("jellyfin_url") val jellyfinUrl: String = "",
)

@Serializable
data class LanguageRules(
    @SerialName("fallback_language") val fallbackLanguage: String = "en",
)

// Phase 106 — age-rating region cascade: an ordered list of ISO-3166-1 country codes.
@Serializable
data class MetadataConfig(
    @SerialName("age_rating_cascade") val ageRatingCascade: List<String> = emptyList(),
)

@Serializable
data class Behavior(
    @SerialName("overwrite_nfo") val overwriteNfo: Boolean = false,
    @SerialName("fetch_images") val fetchImages: Boolean = true,
    @SerialName("tell_jellyfin") val tellJellyfin: Boolean = true,
    @SerialName("scan_workers") val scanWorkers: Int = 1,
    @SerialName("job_workers") val jobWorkers: Int = 2,
    @SerialName("verify_files") val verifyFiles: Boolean = true,
    @SerialName("scan_threads") val scanThreads: Int = 4,
    @SerialName("scan_interval_hours") val scanIntervalHours: Int = 0,
    @SerialName("scan_episode_cap") val scanEpisodeCap: Int = 0,
    @SerialName("tv_image_cache_mb") val tvImageCacheMb: Int = 2048,
    @SerialName("notifications_webhook") val notificationsWebhook: String = "",
    @SerialName("notify_on_scan_done") val notifyOnScanDone: Boolean = true,
    @SerialName("notify_on_no_match") val notifyOnNoMatch: Boolean = false,
    @SerialName("notify_on_write_failed") val notifyOnWriteFailed: Boolean = true,
    @SerialName("notify_on_drift") val notifyOnDrift: Boolean = false,
    @SerialName("notify_on_crash") val notifyOnCrash: Boolean = true,
)

@Serializable
data class LibraryMapping(
    @SerialName("jellyfin_id") val jellyfinId: String = "",
    val name: String = "",
    @SerialName("collection_type") val collectionType: String = "",
    @SerialName("jellyfin_path") val jellyfinPath: String = "",
    @SerialName("local_path") val localPath: String = "",
    val skip: Boolean = false,
    @SerialName("fallback_language") val fallbackLanguage: String? = null,
    // DEB-9433 (FR-1) — "No TMDB or Bazarr matching": every video in the library is indexed as a home video.
    @SerialName("no_match") val noMatch: Boolean = false,
)

/** DEB-9433 (FR-1) — a library is kept out of matching when its switch is on or it is a home-videos library (mirrors the backend's LibraryMatching). */
fun LibraryMapping.keptOutOfMatching(): Boolean = noMatch || collectionType.equals("homevideos", ignoreCase = true)

// Phase 212 — mirrors dev.jellystructure.advisor.{AdvisorFinding,LibraryAdvisorSection,AdvisorResponse}.
@Serializable
data class AdvisorFinding(
    val id: String,
    val summary: String,
    @SerialName("current_value") val currentValue: String,
    @SerialName("cost_here") val costHere: String,
    @SerialName("navigation_path") val navigationPath: String,
    @SerialName("field_label") val fieldLabel: String,
    val recommendation: String,
    val tradeoff: String,
    // Phase 246 FR-246-9/10 — "critical" | "warning" | "info". Defaulted so an older backend (or the
    // memory-budget calculator, which produces findings of its own) still deserialises unchanged.
    val severity: String = "warning",
    val action: String? = null,
)

@Serializable
data class LibraryAdvisorSection(
    @SerialName("library_name") val libraryName: String,
    val findings: List<AdvisorFinding> = emptyList(),
    // Phase 242 FR-242-7 — "Jellyfin returned no options for this library, so nothing was checked",
    // which an empty findings list would otherwise render as "this library is fine".
    @SerialName("options_unavailable") val optionsUnavailable: Boolean = false,
)

@Serializable
data class AdvisorResponse(
    val reachable: Boolean,
    @SerialName("computed_at") val computedAt: Long = 0,
    @SerialName("server_wide") val serverWide: List<AdvisorFinding> = emptyList(),
    @SerialName("per_library") val perLibrary: List<LibraryAdvisorSection> = emptyList(),
)

// Phase 215 — mirrors dev.jellystructure.advisor.{MemoryBudgetLine,MemoryBudgetResult}.
@Serializable
data class MemoryBudgetLine(val label: String, val value: String)

@Serializable
data class MemoryBudgetResult(
    val ok: Boolean,
    @SerialName("refusal_reason") val refusalReason: String? = null,
    val arithmetic: List<MemoryBudgetLine> = emptyList(),
    val findings: List<AdvisorFinding> = emptyList(),
    @SerialName("survival_note") val survivalNote: String = "",
)

@Serializable
data class ConnectionTestResult(val jellyfin: Boolean, val tmdb: Boolean)

@Serializable
data class ConfigResponse(
    val config: AppConfig,
    val effectiveScanThreads: Int,
)

@Serializable
data class LibraryPathDiag(
    val name: String,
    val jellyfinPath: String = "",
    val localPath: String = "",
    val matchPrefix: String,
    val localExists: Boolean,
)

// Phase 166 (FR-166-4/5) — save-path validation error + the Custom cron field's live-preview shape.
@Serializable
data class SaveConfigResult(val ok: Boolean, val field: String? = null, val error: String? = null)

@Serializable
private data class ScheduleCheckRequest(val schedule: String, val floorMinutes: Int? = null)

@Serializable
private data class ConfigErrorBody(val field: String? = null, val error: String? = null)

@Serializable
data class ScheduleCheckResponse(
    val valid: Boolean,
    val description: String? = null,
    val error: String? = null,
    val nextRuns: List<Long> = emptyList(),
    // DEB-4402 (FR-3.8, FR-6.1) — the picker's foot, in the server's words and the schedule zone; the admin works out no times itself.
    val sentence: String? = null,
    val zone: String? = null,
    val canonical: String? = null,
    val nextRunLabels: List<String> = emptyList(),
)

object ConfigApi {
    suspend fun get(): ConfigResponse? = runCatching {
        httpClient.get("/api/config").body<ConfigResponse>()
    }.getOrNull()

    suspend fun save(config: AppConfig): SaveConfigResult = runCatching {
        val response = httpClient.put("/api/config") {
            contentType(ContentType.Application.Json)
            setBody(config)
        }
        when (response.status) {
            HttpStatusCode.NoContent -> SaveConfigResult(ok = true)
            // 422 = Phase 166's schedule backstop; 400 = Phase 227's public-address rule. Same body shape.
            HttpStatusCode.UnprocessableEntity, HttpStatusCode.BadRequest -> {
                val body = runCatching { response.body<ConfigErrorBody>() }.getOrNull()
                SaveConfigResult(ok = false, field = body?.field, error = body?.error ?: "Invalid configuration.")
            }
            else -> SaveConfigResult(ok = false, error = "Save failed (${response.status.value}).")
        }
    }.getOrDefault(SaveConfigResult(ok = false, error = "Save failed — couldn't reach the server."))

    /** Live validation + next-5-runs preview for the Settings Custom cron field, computed by the exact
     *  backend code [save] itself will validate against — see ScheduleCheckResponse's doc. */
    suspend fun validateSchedule(schedule: String, floorMinutes: Int? = null): ScheduleCheckResponse? = runCatching {
        httpClient.post("/api/config/validate-schedule") {
            contentType(ContentType.Application.Json)
            setBody(ScheduleCheckRequest(schedule, floorMinutes))
        }.body<ScheduleCheckResponse>()
    }.getOrNull()

    suspend fun testConnections(): ConnectionTestResult? = runCatching {
        httpClient.post("/api/connections/test").body<ConnectionTestResult>()
    }.getOrNull()

    /** Phase 298 (FR-298-4) — the saved library mappings, reconciled with Jellyfin by the backend. */
    suspend fun getReconciledLibraries(): List<LibraryMapping>? = runCatching {
        httpClient.get("/api/jellyfin/libraries/reconcile").body<List<LibraryMapping>>()
    }.getOrNull()

    // DEB-9433 (FR-5) — per library kept out of matching, how many series the scan left out (the card says so).
    suspend fun getNoMatchSeries(): Map<String, Int> = runCatching {
        httpClient.get("/api/jellyfin/libraries/no-match-series").body<Map<String, Int>>()
    }.getOrDefault(emptyMap())

    // Phase 212 — Settings → Libraries' Jellyfin settings advisor.
    suspend fun getJellyfinAdvisor(): AdvisorResponse? = runCatching {
        httpClient.get("/api/jellyfin/advisor").body<AdvisorResponse>()
    }.getOrNull()

    // Phase 244 FR-244-4 — the Re-check action. A dedicated route, not a force flag on the advisor:
    // the advisor's 5-minute cache would otherwise answer a Re-check with a result from before the
    // change the operator just made.
    suspend fun recheckJellyfinExposure(): List<AdvisorFinding>? = runCatching {
        httpClient.get("/api/jellyfin/exposure-recheck").body<List<AdvisorFinding>>()
    }.getOrNull()

    // Phase 215 — the memory budget calculator.
    suspend fun calculateMemoryBudget(budgetGb: Double): MemoryBudgetResult? = runCatching {
        httpClient.post("/api/jellyfin/memory-budget") {
            contentType(ContentType.Application.Json)
            setBody("""{"budget_gb":$budgetGb}""")
        }.body<MemoryBudgetResult>()
    }.getOrNull()

    suspend fun pathCheck(): List<LibraryPathDiag>? = runCatching {
        httpClient.get("/api/config/path-check").body<List<LibraryPathDiag>>()
    }.getOrNull()

    suspend fun getHealthFull(): HealthReport? = runCatching {
        httpClient.get("/api/health/full").body<HealthReport>()
    }.getOrNull()

    suspend fun testQBittorrent(url: String, username: String, password: String): QBittorrentTestResult? = runCatching {
        httpClient.post("/api/config/test-qbittorrent") {
            contentType(ContentType.Application.Json)
            setBody("""{"url":"${url.replace("\"","\\\"")}","username":"${username.replace("\"","\\\"")}","password":"${password.replace("\"","\\\"")}"}""")
        }.body<QBittorrentTestResult>()
    }.getOrNull()

    suspend fun testRadarr(url: String, apiKey: String): ArrTestResult? = testArr("radarr", url, apiKey)
    suspend fun testSonarr(url: String, apiKey: String): ArrTestResult? = testArr("sonarr", url, apiKey)
    suspend fun testLidarr(url: String, apiKey: String): ArrTestResult? = testArr("lidarr", url, apiKey)   // Phase 284
    suspend fun testSeerr(url: String, apiKey: String): ArrTestResult? = testArr("seerr", url, apiKey)
    suspend fun testBazarr(url: String, apiKey: String): ArrTestResult? = testArr("bazarr", url, apiKey)

    // Phase 218 (FR-218-5/7) — the Chromecast card's reachability check and honest status list.
    suspend fun checkChromecast(url: String): ReceiverCheck? = runCatching {
        httpClient.post("/api/config/chromecast/check") {
            contentType(ContentType.Application.Json)
            setBody("""{"url":"${url.replace("\\", "\\\\").replace("\"", "\\\"")}"}""")
        }.body<ReceiverCheck>()
    }.getOrNull()

    suspend fun chromecastStatus(): ChromecastStatus? = runCatching {
        httpClient.get("/api/config/chromecast/status").body<ChromecastStatus>()
    }.getOrNull()

    // Phase 221 (FR-221-2/3/4) — a server-side test delivery, and the standing status + findings.
    suspend fun testWebhook(url: String): WebhookTestResult? = runCatching {
        httpClient.post("/api/config/test-webhook") {
            contentType(ContentType.Application.Json)
            setBody("""{"url":"${url.replace("\\", "\\\\").replace("\"", "\\\"")}"}""")
        }.body<WebhookTestResult>()
    }.getOrNull()

    suspend fun webhookStatus(): WebhookStatusResponse? = runCatching {
        httpClient.get("/api/config/webhook-status").body<WebhookStatusResponse>()
    }.getOrNull()

    // Phase 139 — "Set up profiles in Radarr/Sonarr": preview shows what would be created/updated
    // (read-only), provision actually does it (idempotent — safe to re-run).
    suspend fun previewRequestLanguage(): List<ProvisionPlanLine>? = runCatching {
        httpClient.get("/api/config/request-language/preview").body<List<ProvisionPlanLine>>()
    }.getOrNull()

    suspend fun provisionRequestLanguage(): List<ProvisionPlanLine>? = runCatching {
        httpClient.post("/api/config/request-language/provision").body<List<ProvisionPlanLine>>()
    }.getOrNull()
    private suspend fun testArr(kind: String, url: String, apiKey: String): ArrTestResult? = runCatching {
        httpClient.post("/api/config/test-$kind") {
            contentType(ContentType.Application.Json)
            setBody("""{"url":"${url.replace("\"","\\\"")}","apiKey":"${apiKey.replace("\"","\\\"")}"}""")
        }.body<ArrTestResult>()
    }.getOrNull()

    /** kind = "radarr" | "sonarr". Uses the saved creds on the server. */
    suspend fun getArrRootFolders(kind: String): List<String> = runCatching {
        httpClient.get("/api/config/$kind/root-folders").body<List<String>>()
    }.getOrDefault(emptyList())
}

@Serializable
data class HealthCheck(val name: String, val ok: Boolean, val detail: String)

@Serializable
data class HealthReport(val checks: List<HealthCheck>)

@Serializable
data class QBittorrentTestResult(val ok: Boolean, val detail: String, val torrentCount: Int? = null)

@Serializable
data class ArrTestResult(
    val ok: Boolean,
    val detail: String,
    val version: String? = null,
    val rootFolders: List<String>? = null,
)

// Phase 221 — mirrors the backend's WebhookTestResult / WebhookStatusResponse. `findings` reuse the
// phase-212 AdvisorFinding shape so advisorFindingHtml renders them unchanged.
@Serializable
data class WebhookTestResult(val ok: Boolean, val status: Int? = null, @SerialName("elapsed_ms") val elapsedMs: Long = 0, val detail: String = "")

@Serializable
data class WebhookTargetStatus(
    val url: String,
    @SerialName("consecutive_failures") val consecutiveFailures: Int = 0,
    @SerialName("last_attempt_at") val lastAttemptAt: Long? = null,
    @SerialName("last_success_at") val lastSuccessAt: Long? = null,
    @SerialName("last_failure_at") val lastFailureAt: Long? = null,
    @SerialName("last_failure_reason") val lastFailureReason: String? = null,
    @SerialName("last_elapsed_ms") val lastElapsedMs: Long? = null,
)

@Serializable
data class WebhookStatusResponse(
    val configured: Boolean = false,
    val target: WebhookTargetStatus? = null,
    val findings: List<AdvisorFinding> = emptyList(),
)
