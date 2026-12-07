package dev.jellystructure.server.routes

import dev.jellystructure.arr.ArrClient
import dev.jellystructure.bazarr.BazarrClient
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.QBittorrentConfig
import dev.jellystructure.seerr.SeerrClient
import dev.jellystructure.torrent.QBittorrentClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.Serializable

@Serializable
data class ConfigResponse(
    val config: AppConfig,
    val effectiveScanThreads: Int,
)

// Phase 166 (FR-166-5) — request/response shape for the Settings Custom cron field's live validation. DEB-4387 (FR-6.1):
// the request takes `schedule` (cron or `every:`) and `floorMinutes`; `cron` is still read, for a client that sends it. The
// response only gains fields: `sentence` (plain words, in the schedule zone), `zone`, and `canonical` (the string to store).
@Serializable
data class ScheduleCheckRequest(val cron: String = "", val schedule: String? = null, val floorMinutes: Int? = null)

@Serializable
data class ScheduleCheckResponse(
    val valid: Boolean,
    val description: String? = null,
    val error: String? = null,
    val nextRuns: List<Long> = emptyList(),
    val sentence: String? = null,
    val zone: String? = null,
    val canonical: String? = null,
    /** DEB-4402 — [nextRuns] worded in the schedule zone (`Mon 16 Nov 2026 · 04:00`), for the picker's *Next five runs*. Additive. */
    val nextRunLabels: List<String> = emptyList(),
)

@Serializable
data class LibraryPathDiag(
    val name: String,
    val jellyfinPath: String,
    val localPath: String,
    val matchPrefix: String,
    val localExists: Boolean,
)

@Serializable
private data class TestQBittorrentRequest(
    val url: String,
    val username: String,
    val password: String,
)

@Serializable
data class TestQBittorrentResult(
    val ok: Boolean,
    val detail: String,
    val torrentCount: Int? = null,
)

@Serializable
private data class TestArrRequest(
    val url: String,
    val apiKey: String,
)

@Serializable
data class ArrTestResult(
    val ok: Boolean,
    val detail: String,
    val version: String? = null,
    val rootFolders: List<String>? = null,
)

// Security fix (2026-08-02 review, finding H3) — GET /config used to return AppConfig verbatim,
// including every stored secret in plaintext (Jellyfin admin token, TMDB key, qBittorrent password,
// Radarr/Sonarr/Seerr API keys, the *arr webhook secret). One XSS, one leaked browser profile, or one
// stolen js_session cookie was enough to walk off with the entire credential set. The write path
// already had a "##KEEP##" sentinel so a Settings save can preserve an unedited secret without the
// browser ever needing to see it (used by qbittorrent/radarr/sonarr/seerr below) — this masks every
// non-blank secret with that same sentinel on read, and PUT restores jellyfinToken/tmdbV3Key from it
// too now (the other four already did). A blank secret stays blank so the UI can still tell
// "not configured" apart from "configured, value withheld".
private fun maskSecrets(config: AppConfig): AppConfig {
    fun mask(s: String) = if (s.isBlank()) s else "##KEEP##"
    return config.copy(
        apiKeys = config.apiKeys.copy(
            jellyfinToken = mask(config.apiKeys.jellyfinToken),
            tmdbV3Key = mask(config.apiKeys.tmdbV3Key),
            acoustidClientKey = mask(config.apiKeys.acoustidClientKey),   // Phase 276
            fanartTvKey = mask(config.apiKeys.fanartTvKey),               // Phase 277
            googleBooksKey = mask(config.apiKeys.googleBooksKey),         // Phase 281
            discogsToken = mask(config.apiKeys.discogsToken),             // DEB-7916
        ),
        qbittorrent = config.qbittorrent?.copy(password = mask(config.qbittorrent.password)),
        radarr = config.radarr?.copy(apiKey = mask(config.radarr.apiKey)),
        sonarr = config.sonarr?.copy(apiKey = mask(config.sonarr.apiKey)),
        lidarr = config.lidarr?.copy(apiKey = mask(config.lidarr.apiKey)),   // Phase 284
        seerr = config.seerr?.copy(apiKey = mask(config.seerr.apiKey)),
        bazarr = config.bazarr?.copy(apiKey = mask(config.bazarr.apiKey)),
        ingest = config.ingest.copy(webhookSecret = mask(config.ingest.webhookSecret)),
        ai = config.ai.copy(apiKey = mask(config.ai.apiKey)),   // Phase 270 (dev review item 1)
    )
}

fun Route.configureConfigRoutes(
    configStore: ConfigStore,
    effectiveScanThreads: Int,
    qbClient: QBittorrentClient? = null,
    arrClient: ArrClient? = null,
    seerrClient: SeerrClient? = null,
    bazarrClient: BazarrClient? = null,
    tmdbClient: dev.jellystructure.tmdb.TmdbClient? = null,
    requestLanguageService: dev.jellystructure.arr.RequestLanguageService? = null,
    // Phase 218 — the Chromecast card's reachability check (FR-218-5) and honest status (FR-218-7);
    // tvEventBus so a change to the chromecast block reaches every client's config snapshot (FR-218-3).
    castService: dev.jellystructure.tv.CastService? = null,
    lidarrClient: dev.jellystructure.arr.LidarrClient? = null,   // Phase 284
    tvEventBus: dev.jellystructure.tv.TvEventBus? = null,
    // Phase 221 — the Jellyfin webhook's own last delivery, for the deprecated-*arr finding's wording.
    realtimeIngest: dev.jellystructure.media.RealtimeIngestService? = null,
    /**
     * FR-314-20 (DEB-1009) — `POST /Library/Refresh`: Jellyfin validates its libraries once. A library Jellyfin has
     * never scanned has no `BaseItem` anywhere along its path, so it cannot resolve its own first file from
     * `Library/Media/Updated` — a property of the library, not of the file, which is why this belongs to configuring
     * it and to nothing else. Measured (DEB-1009): no per-library call exists, in any refresh mode.
     */
    validateJellyfinLibraries: (suspend () -> Boolean)? = null,
    // DEB-6523 (FR-1) — the single sign-on provider names, asked once per save that turns `sign_in_sso_only` on. The default is "none".
    ssoProviders: suspend () -> List<String> = { emptyList() },
) {
    // Phase 221 (FR-221-2) — a server-side test delivery: status code or connect error, elapsed ms.
    // Recorded like any delivery, so the status line under the field updates at once.
    post("/config/test-webhook") {
        val req = runCatching { call.receive<WebhookTestRequest>() }.getOrElse { WebhookTestRequest() }
        val url = req.url.trim()
        if (url.isBlank()) { call.respond(WebhookTestResult(false, null, 0, "No URL set")); return@post }
        val started = kotlin.time.TimeSource.Monotonic.markNow()
        val result = runCatching {
            dev.jellystructure.OutboundHttp.withPermit {
                dev.jellystructure.OutboundHttp.client.post(url) {
                    contentType(ContentType.Application.Json)
                    setBody("""{"event":"test","source":"jellystructure","note":"A test notification sent from Settings → Notifications"}""")
                }
            }
        }
        val elapsed = started.elapsedNow().inWholeMilliseconds
        val response = result.getOrNull()
        val ok = response != null && response.status.value in 200..299
        val detail = when {
            response == null -> result.exceptionOrNull()?.message?.substringBefore("CurlRequestData")?.trim()?.trimEnd(':', ' ') ?: "connection failed"
            ok -> "HTTP ${response.status.value}"
            else -> "HTTP ${response.status.value}"
        }
        dev.jellystructure.ops.WebhookStatus.recordDelivery(url, ok, if (ok) null else detail, elapsed)
        call.respond(WebhookTestResult(ok, response?.status?.value, elapsed, detail))
    }
    // Phase 221 (FR-221-2/3/4) — the standing status line and the findings (empty = silent).
    get("/config/webhook-status") {
        val url = configStore.current.behavior.notificationsWebhook.trim()
        // lastWebhookReceivedAt is epoch SECONDS; findings() takes ms (it was passed raw until 2026-09-25,
        // which dated a working Jellyfin webhook to January 1970).
        val since = realtimeIngest?.lastWebhookReceivedAt?.let { it * 1000 }
        call.respond(WebhookStatusResponse(
            configured = url.isNotBlank(),
            target = if (url.isNotBlank()) dev.jellystructure.ops.WebhookStatus.target(url) else null,
            findings = dev.jellystructure.ops.WebhookStatus.findings(url, since),
        ))
    }
    // Phase 218 (FR-218-5) — the BACKEND fetches its own /cast/ through the public address the admin
    // typed; never a verdict off local config or the browser's address bar. Two outcomes only.
    post("/config/chromecast/check") {
        val svc = castService ?: return@post call.respond(HttpStatusCode.NotFound)
        val req = runCatching { call.receive<ChromecastCheckRequest>() }.getOrElse { ChromecastCheckRequest() }
        call.respond(svc.checkReceiver(req.url))
    }
    // Phase 218 (FR-218-7) — `verified` is true only once a real cast has enrolled a receiver.
    get("/config/chromecast/status") {
        val svc = castService ?: return@get call.respond(HttpStatusCode.NotFound)
        call.respond(svc.status(dev.jellystructure.tv.activePlaybackDevices()))
    }
    // Phase 317 (FR-317-13) — the A/V sync card's one status line: the sidecar's `/health`, then one
    // `/stat` per library root. Every word comes from here; the page prints it.
    get("/config/avsync/status") {
        val svc = dev.jellystructure.media.AvSyncFlags.service ?: return@get call.respond(HttpStatusCode.NotFound)
        call.respond(svc.settings(configStore.current))
    }
    get("/config") {
        call.respond(ConfigResponse(maskSecrets(configStore.current), effectiveScanThreads))
    }

    // Phase 139 — Settings ▸ Download tools ▸ Request languages ▸ "Set up profiles". Preview shows what
    // would be created/updated (read-only *arr GETs); apply actually provisions, idempotently, and
    // persists the resulting profile/format ids back into config.requestLanguage.intents.
    get("/config/request-language/preview") {
        val svc = requestLanguageService
            ?: return@get call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "request-language service not available"))
        call.respond(svc.preview())
    }
    post("/config/request-language/provision") {
        val svc = requestLanguageService
            ?: return@post call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "request-language service not available"))
        call.respond(svc.provision())
    }
    put("/config") {
        val received = call.receive<AppConfig>()
        val stored = configStore.current
        // Blank secrets arrive as the "##KEEP##" sentinel — preserve the stored value rather than wipe it.
        // Phase 261 — the file-check seed marker is server-owned; the Settings model does not carry it.
        // Phase 317 — `avSyncStepSeeded` is server-owned too: without it here, every Settings save would
        // forget the seed and the next boot would put a step the operator removed straight back.
        // Phase 274 (FR-274-17, amendment 2026-10-13 — DEB-936) — `suggestionsStepSeeded` was the one marker
        // missing from this list, so every save cleared it. Every seed marker in ScanConfig belongs here:
        // the admin's ScanConfig carries `pipeline` and `defer_while_playing` and nothing else.
        var config = received.copy(scan = received.scan.copy(fileCheckStepsSeeded = stored.scan.fileCheckStepsSeeded, recommendationsStepSeeded = stored.scan.recommendationsStepSeeded, suggestionsStepSeeded = stored.scan.suggestionsStepSeeded, subtitleCheckSeeded = stored.scan.subtitleCheckSeeded, musicStepsSeeded = stored.scan.musicStepsSeeded, avSyncStepSeeded = stored.scan.avSyncStepSeeded))
        if (received.apiKeys.jellyfinToken == "##KEEP##") {
            config = config.copy(apiKeys = config.apiKeys.copy(jellyfinToken = stored.apiKeys.jellyfinToken))
        }
        if (received.apiKeys.tmdbV3Key == "##KEEP##") {
            config = config.copy(apiKeys = config.apiKeys.copy(tmdbV3Key = stored.apiKeys.tmdbV3Key))
        }
        if (received.qbittorrent?.password == "##KEEP##") {
            config = config.copy(qbittorrent = received.qbittorrent.copy(password = stored.qbittorrent?.password ?: ""))
        }
        if (received.radarr?.apiKey == "##KEEP##") {
            config = config.copy(radarr = received.radarr.copy(apiKey = stored.radarr?.apiKey ?: ""))
        }
        if (received.sonarr?.apiKey == "##KEEP##") {
            config = config.copy(sonarr = received.sonarr.copy(apiKey = stored.sonarr?.apiKey ?: ""))
        }
        if (received.lidarr?.apiKey == "##KEEP##") {   // Phase 284
            config = config.copy(lidarr = received.lidarr.copy(apiKey = stored.lidarr?.apiKey ?: ""))
        }
        if (received.seerr?.apiKey == "##KEEP##") {
            config = config.copy(seerr = received.seerr.copy(apiKey = stored.seerr?.apiKey ?: ""))
        }
        if (received.bazarr?.apiKey == "##KEEP##") {
            config = config.copy(bazarr = received.bazarr.copy(apiKey = stored.bazarr?.apiKey ?: ""))
        }
        if (received.ai.apiKey == "##KEEP##") {
            config = config.copy(ai = config.ai.copy(apiKey = stored.ai.apiKey))
        }
        // The frontend AppConfig model omits acquisition (config-file-only, not exposed in the Settings
        // UI). Preserve the stored value so a Settings save never wipes it.
        if (config.acquisition == null) config = config.copy(acquisition = stored.acquisition)
        // Trackers are managed on Metadata ▸ Trackers via their own CRUD endpoints, and ingest is
        // config-file-only — the Settings form (readForm) sends neither, so without this a Settings save
        // would wipe the operator's tracker registry and reset the ingest webhook secret/realtime flag.
        config = config.copy(trackers = stored.trackers, ingest = stored.ingest)
        // Phase 313 (FR-313-15, amendment 2026-10-12 — DEB-729) — `[encoder]` is config-file-only: container
        // paths, a tmpfs, a disk cap and `cast_receivers`, never a Settings field. The frontend model has no
        // `encoder` at all, so without this line every save from every tab wrote EncoderConfig()'s defaults
        // over the operator's work_dir / max_disk_mb / cast_receivers — silently, since `enabled` defaults to
        // true, so nothing switched off and only tuned values reverted.
        config = config.copy(encoder = stored.encoder)
        // Phase 304b (FR-304-7, amendment 2026-10-12 — DEB-731) — the household switch lives in the Sessions card's
        // header and has its own route (PUT /api/tv/admin/playback/household-control), never a Settings field. The
        // frontend model has no `ravilo` at all, so without this line every save from every tab wrote
        // RaviloHouseholdConfig()'s `household_control = false` over an enabled switch — viewer-visible, since
        // SessionCommands.controllableBy reads it live, and silent: no log line and nothing on screen.
        config = config.copy(ravilo = stored.ravilo)
        // Phase 273 — the subtitle check's switch has its own route (PUT /api/subtitles/settings), so a Settings save
        // from any page, including one loaded before the switch existed, never resets it.
        config = config.copy(subtitleCheck = stored.subtitleCheck)
        // Phase 320 — `[support]` is not part of the Settings form: the frontend model has no `support` at all, so without
        // this line every save from every tab wrote SupportConfig()'s `enabled = false` over the owner's switch — and, with
        // a key set, quietly took the lane away from viewers. DEB-1500 (FR-3): the lane's switch is POST /api/support/enabled
        // on the AI page's Support tab, and this line is why a Settings save in between can never flip it.
        config = config.copy(support = stored.support)
        // DEB-2476 (FR-13) — `[autofetch]` is config-file-only: the frontend model has no `autofetch`, so without this line every
        // Settings save wrote AutofetchConfig()'s `enabled = false` over the owner's switch and stopped every fetcher, silently.
        config = config.copy(autofetch = stored.autofetch)
        // DEB-4387 (FR-4) — `[general]` is config-file-only until the Settings zone field lands; the frontend model has no `general`.
        config = config.copy(general = stored.general)
        // Phase 321 (FR-321-1/4/8) — the Support card on the AI tab carries the job's four fields; the three bounds
        // (`max_input_chars`, `requests_per_viewer_per_day`, `turns_per_ticket`) are config-file-only, so a save keeps them.
        config = config.copy(ai = config.ai.copy(support = config.ai.support.copy(
            maxInputChars = stored.ai.support.maxInputChars,
            requestsPerViewerPerDay = stored.ai.support.requestsPerViewerPerDay,
            turnsPerTicket = stored.ai.support.turnsPerTicket,
        )))
        // Phase 276 — the Metadata providers card saves through PUT /api/music/providers, so a Settings save (whose
        // form model has no such fields) never resets the MusicBrainz contact or wipes the AcoustID/fanart.tv keys.
        config = config.copy(
            musicbrainz = stored.musicbrainz,
            music = stored.music,
            audiobooks = stored.audiobooks,   // Phase 281 — saved through PUT /api/audiobooks/providers
            apiKeys = config.apiKeys.copy(acoustidClientKey = stored.apiKeys.acoustidClientKey, fanartTvKey = stored.apiKeys.fanartTvKey, googleBooksKey = stored.apiKeys.googleBooksKey, discogsToken = stored.apiKeys.discogsToken),
        )
        // Bug fix (live report, 2026-09-04) — same class of bug: age_rating_map is managed on Metadata ▸
        // Age ratings via its own write-through POST /api/metadata/age-ratings, not on this form.
        // readForm() sends MetadataConfig(ageRatingCascade = ...) with ageRatingMap defaulting to empty,
        // so every plain Settings save (e.g. just reordering the cascade on this same page) was silently
        // wiping every mapped certification back to Unmapped — the map's contents never actually appeared
        // deleted from the library (item counts stayed put), just reset, which read as "the page doesn't
        // work" rather than an obvious data loss.
        config = config.copy(metadata = config.metadata.copy(ageRatingMap = stored.metadata.ageRatingMap))

        // Phase 227 (FR-227-1) — validated on WRITE only (never on load): an origin, https, no path. Stored
        // normalised; the retired nested key is never written back (FR-227-2).
        dev.jellystructure.model.PublicUrl.problem(config.publicUrl)?.let { reason ->
            call.respond(HttpStatusCode.BadRequest, mapOf("field" to "public_url", "error" to reason))
            return@put
        }
        // DEB-3737 (FR-5.10) — the Auto-fetch investigation's step limit: refused on write with the bounds, never on load.
        dev.jellystructure.config.AiAutofetchConfig.problem(config.ai.autofetch.maxTurns)?.let { reason ->
            call.respond(HttpStatusCode.BadRequest, mapOf("field" to "ai.autofetch.max_turns", "error" to reason))
            return@put
        }
        // DEB-1854 (FR-4) — same rule for the password page: refused on write, never on load.
        dev.jellystructure.model.PasswordChangeUrl.problem(config.passwordChangeUrl)?.let { reason ->
            call.respond(HttpStatusCode.BadRequest, mapOf("field" to "password_change_url", "error" to reason))
            return@put
        }
        config = config.copy(passwordChangeUrl = dev.jellystructure.model.PasswordChangeUrl.normalize(config.passwordChangeUrl))
        // DEB-2233 (FR-1) — the Ravilo Web address and Jellyfin's internal address: refused field by field, on write only.
        dev.jellystructure.model.ServiceAddress.problem(config.raviloWebUrl, "Ravilo Web address")?.let { reason ->
            call.respond(HttpStatusCode.BadRequest, mapOf("field" to "ravilo_web_url", "error" to reason))
            return@put
        }
        dev.jellystructure.model.ServiceAddress.problem(config.jellyfinInternalUrl, "Jellyfin internal address")?.let { reason ->
            call.respond(HttpStatusCode.BadRequest, mapOf("field" to "jellyfin_internal_url", "error" to reason))
            return@put
        }
        // DEB-6523 (FR-1) — a save that turns single-sign-on-only on while nothing could sign in is refused. Only the turning-on save: one
        // that leaves it on (the provider is down for a minute) must still be able to change anything else, and turning it off is never refused.
        if (config.signInSsoOnly && !stored.signInSsoOnly && ssoProviders().isEmpty()) {
            call.respond(HttpStatusCode.BadRequest, mapOf("field" to "sign_in_sso_only", "error" to "No single sign-on is set up on this server, so nobody could sign in."))
            return@put
        }
        config = config.copy(
            raviloWebUrl = dev.jellystructure.model.ServiceAddress.normalize(config.raviloWebUrl),
            jellyfinInternalUrl = dev.jellystructure.model.ServiceAddress.normalize(config.jellyfinInternalUrl),
        )
        @Suppress("DEPRECATION")
        config = config.copy(
            publicUrl = dev.jellystructure.model.PublicUrl.normalize(config.publicUrl),
            chromecast = config.chromecast?.copy(publicUrl = ""),
        )

        // Phase 166 (FR-166-4) — the save-path backstop: a blank schedule means "scheduling off" and is
        // always valid; anything else must parse, actually fire within the search horizon, and not fire
        // more often than every 15 minutes. Rejects with 422 rather than silently persisting a schedule
        // that leaves the scheduler idle with nothing but a repeating log warning (the bug this closes).
        // DEB-1664 (FR-2.5, FR-3.2) — `[processing]` and the legacy pipeline/schedule it is derived to are one thing: whichever side the
        // sender moved wins (see ProcessingCarryOver.reconcile), and Find new & changed's schedule is what is validated.
        config = dev.jellystructure.config.ProcessingCarryOver.reconcile(stored, config)
        val findSchedule = config.processing?.find?.schedule ?: config.scanSchedule
        if (findSchedule.isNotBlank()) {
            val check = dev.jellystructure.cron.validateSchedule(findSchedule, dev.jellystructure.nowEpochSec(), dev.jellystructure.cron.ScheduleZone.resolve(config.general.timezone))
            if (check is dev.jellystructure.cron.ScheduleCheck.Invalid) {
                call.respond(HttpStatusCode.UnprocessableEntity, mapOf("field" to "scan_schedule", "error" to check.message))
                return@put
            }
        }
        // DEB-4387 (FR-5, FR-6.2) — the four other settings that run on the shared schedule take both forms and are refused by the
        // same rule (parses, fires within 100 years, never closer than 15 minutes). Blank is *only by hand*; absent is carried over at load.
        config.processing?.let { p ->
            val zone = dev.jellystructure.cron.ScheduleZone.resolve(config.general.timezone)
            val now = dev.jellystructure.nowEpochSec()
            val keyed = listOf(
                "processing.music.schedule" to p.music.schedule,
                "processing.audiobooks.schedule" to p.audiobooks.schedule,
                "processing.suggestions.recommendations_schedule" to p.suggestions.recommendationsSchedule,
                "processing.suggestions.suggestions_schedule" to p.suggestions.suggestionsSchedule,
            )
            for ((field, text) in keyed) {
                if (text.isNullOrBlank()) continue
                val check = dev.jellystructure.cron.validateSchedule(text, now, zone)
                if (check is dev.jellystructure.cron.ScheduleCheck.Invalid) {
                    call.respond(HttpStatusCode.UnprocessableEntity, mapOf("field" to field, "error" to check.message))
                    return@put
                }
            }
        }

        // DEB-2827 (DEB-2823, FR-2.1) — a quiet-viewer choice is one of three words; blank or absent reads as skip_ai.
        config.processing?.let { p ->
            for ((field, word) in listOf(
                "processing.suggestions.recommendations_quiet" to p.suggestions.recommendationsQuiet,
                "processing.suggestions.suggestions_quiet" to p.suggestions.suggestionsQuiet,
            )) {
                if (word.isNullOrBlank() || word.trim() in dev.jellystructure.config.QuietChoice.ALL) continue
                call.respond(HttpStatusCode.UnprocessableEntity, mapOf("field" to field, "error" to "Choose one of: ${dev.jellystructure.config.QuietChoice.ALL.joinToString(", ")}."))
                return@put
            }
        }

        // Bug fix (live report, 2026-08-14) — configStore.update()'s write-to-disk result is now
        // checked; a failed persist used to still respond 204, so a Settings "Saved ✓" could be a lie
        // (the ktoml age_rating_map decode bug produced exactly this — see ConfigStore.fixAgeRatingMapKeys).
        val ok = configStore.update(config)
        // Phase 321 (FR-321-9) — AI, the key or the support job may have just gone off: the runner looks now, so a ticket
        // `AI Agent` holds is with an admin within the poll rather than at the next minute.
        if (ok) dev.jellystructure.ai.AiJobs.current?.configChanged()
        // Phase 218 (FR-218-3) — a changed chromecast block changes every client's resolved `cast`
        // capability, so push the same global-config event a layout save does; clients re-fetch /tv/config.
        if (ok && (config.chromecast != stored.chromecast || config.publicUrl != stored.publicUrl || config.passwordChangeUrl != stored.passwordChangeUrl || config.signInSsoOnly != stored.signInSsoOnly)) tvEventBus?.notifyGlobalConfigChanged()
        // Phase 274 (FR-274-7) — the first save that connects Seerr builds the suggestions once, in the background.
        val seerrOn = { c: dev.jellystructure.config.SeerrConfig? -> c != null && c.enabled && c.url.isNotBlank() && c.apiKey.isNotBlank() }
        if (ok && seerrOn(config.seerr) && !seerrOn(stored.seerr) && dev.jellystructure.suggestions.SuggestionService.current?.lastBuiltAt() == null) {
            dev.jellystructure.suggestions.SuggestionService.current?.queueBuild(dev.jellystructure.suggestions.SuggestionService.REASON_FIRST, dev.jellystructure.ai.AiJobs.BY_SYSTEM)
        }
        // FR-314-20 (DEB-1009) — the one scan this phase performs, on the press that configures the versions
        // library and on nothing else: no job, no schedule, no retry, and never while a version is being written
        // (candidate 2 is refused — eleventh amendment). Two presses can be the one that completes the
        // configuration, because the owner's steps are ordered the way they are: step 3 sets the root and step 4
        // types the library's `local_path`, and the library itself may be created after either. So it fires when a
        // save leaves a root set **and** either the root or the mapping that names that root to Jellyfin changed.
        // A save that edits an unrelated library changes neither and fires nothing.
        val versionsRoot = config.fileFix.versionsRoot()
        val rootChanged = versionsRoot != null && versionsRoot != stored.fileFix.versionsRoot()
        val mappingChanged = versionsRoot != null &&
            dev.jellystructure.filefix.jellyfinViewOrNull(versionsRoot, config.libraries) !=
            dev.jellystructure.filefix.jellyfinViewOrNull(versionsRoot, stored.libraries)
        if (ok && (rootChanged || mappingChanged)) {
            // Never fails the save: the configuration is written either way, and FR-314-21's retry is what makes an
            // unreachable Jellyfin cost minutes instead of a lost version.
            val done = runCatching { validateJellyfinLibraries?.invoke() }.getOrNull()
            dev.jellystructure.log.Logger.info(
                "file fix: versions root configured ($versionsRoot) — asked Jellyfin to validate its libraries once so the " +
                    "library can resolve its first version: ${if (done == true) "accepted" else "not done"} (314, FR-314-20)",
                "jobs",
            )
        }
        if (ok) call.respond(HttpStatusCode.NoContent)
        else call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "Couldn't save — check the server log"))
    }

    // Phase 166 (FR-166-5) — live validation + next-5-runs preview for the Settings Custom cron field,
    // computed by the exact same dev.jellystructure.cron code the save path (above) and the scheduler
    // (Main.kt) use, so the frontend can never disagree with the server about what a schedule means or
    // whether it's acceptable. Cookie-gated like every other /api/config route (not open).
    post("/config/validate-schedule") {
        val body = runCatching { call.receive<ScheduleCheckRequest>() }.getOrNull()
            ?: return@post call.respond(HttpStatusCode.BadRequest)
        val text = body.schedule ?: body.cron
        val zone = dev.jellystructure.cron.ScheduleZone.resolve(configStore.current.general.timezone)
        if (text.isBlank()) {
            call.respond(ScheduleCheckResponse(valid = true, description = "Scheduling is off.", sentence = dev.jellystructure.cron.ScheduleWords.OFF, zone = zone.id, canonical = ""))
            return@post
        }
        val floor = body.floorMinutes ?: dev.jellystructure.cron.SCHEDULE_FLOOR_MINUTES
        when (val check = dev.jellystructure.cron.validateSchedule(text, dev.jellystructure.nowEpochSec(), zone, floor)) {
            is dev.jellystructure.cron.ScheduleCheck.Ok ->
                call.respond(ScheduleCheckResponse(valid = true, description = check.sentence, nextRuns = check.nextRuns, sentence = check.sentence, zone = zone.id, canonical = check.canonical, nextRunLabels = check.nextRuns.map { dev.jellystructure.cron.runLabel(it, zone) }))
            is dev.jellystructure.cron.ScheduleCheck.Invalid ->
                call.respond(ScheduleCheckResponse(valid = false, error = check.message, zone = zone.id))
        }
    }
    post("/config/test-qbittorrent") {
        if (qbClient == null) {
            call.respond(HttpStatusCode.ServiceUnavailable, TestQBittorrentResult(false, "qBittorrent client not available"))
            return@post
        }
        val req = call.receive<TestQBittorrentRequest>()
        val tmpConfig = QBittorrentConfig(url = req.url, username = req.username, password = req.password, enabled = true)
        val result = runCatching {
            val sid = qbClient.login(tmpConfig)
            val torrents = qbClient.getTorrents(tmpConfig, sid)
            TestQBittorrentResult(true, "Connected successfully", torrents.size)
        }.getOrElse { e ->
            TestQBittorrentResult(false, e.message ?: "Unknown error")
        }
        call.respond(result)
    }
    // Phase 54 — Radarr/Sonarr connection test (temporary creds, never persisted). The v3 API is
    // identical, so both endpoints share one handler.
    suspend fun testArr(req: TestArrRequest): ArrTestResult {
        if (arrClient == null) return ArrTestResult(false, "*arr client not available")
        if (req.url.isBlank()) return ArrTestResult(false, "URL not configured")
        val ping = arrClient.ping(req.url, req.apiKey)
        if (!ping.ok) return ArrTestResult(false, ping.detail)
        val roots = runCatching { arrClient.rootFolders(req.url, req.apiKey) }.getOrDefault(emptyList())
        return ArrTestResult(true, "Connected" + (ping.version?.let { " · v$it" } ?: ""), ping.version, roots)
    }
    post("/config/test-radarr") { call.respond(testArr(call.receive())) }
    post("/config/test-sonarr") { call.respond(testArr(call.receive())) }
    // Phase 284 (dev review 4) — Lidarr speaks /api/v1; the test is its own, the result shape the same.
    post("/config/test-lidarr") {
        val req = call.receive<TestArrRequest>()
        val c = lidarrClient ?: return@post call.respond(ArrTestResult(false, "Lidarr client not available"))
        if (req.url.isBlank()) return@post call.respond(ArrTestResult(false, "URL not configured"))
        val ping = c.ping(req.url, req.apiKey)
        if (!ping.ok) return@post call.respond(ArrTestResult(false, ping.detail))
        val roots = c.rootFolders(req.url, req.apiKey)
        call.respond(ArrTestResult(true, "Connected" + (ping.version?.let { " · v$it" } ?: ""), ping.version, roots))
    }
    get("/config/lidarr/root-folders") {
        val l = configStore.current.lidarr
        val c = lidarrClient
        if (l == null || !l.enabled || l.url.isBlank() || c == null) return@get call.respond(emptyList<String>())
        call.respond(c.rootFolders(l.url, l.apiKey))
    }
    // Phase 136 — Jellyseerr/Overseerr connection test (temporary creds, never persisted). Reuses
    // TestArrRequest/ArrTestResult (identical url+apiKey shape) rather than a redundant pair of DTOs.
    post("/config/test-seerr") {
        val req = call.receive<TestArrRequest>()
        if (seerrClient == null) { call.respond(ArrTestResult(false, "Seerr client not available")); return@post }
        if (req.url.isBlank()) { call.respond(ArrTestResult(false, "URL not configured")); return@post }
        val ping = seerrClient.ping(req.url, req.apiKey)
        call.respond(ArrTestResult(ping.ok, if (ping.ok) "Connected" + (ping.version?.let { " · v$it" } ?: "") else ping.detail, ping.version))
    }
    // Phase 157 — Bazarr connection test (temporary creds, never persisted). Reuses TestArrRequest/
    // ArrTestResult, same as Seerr's test route.
    post("/config/test-bazarr") {
        val req = call.receive<TestArrRequest>()
        if (bazarrClient == null) { call.respond(ArrTestResult(false, "Bazarr client not available")); return@post }
        if (req.url.isBlank()) { call.respond(ArrTestResult(false, "URL not configured")); return@post }
        val ping = bazarrClient.ping(req.url, req.apiKey)
        call.respond(ArrTestResult(ping.ok, if (ping.ok) "Connected" + (ping.version?.let { " · v$it" } ?: "") else ping.detail, ping.version))
    }
    // Import root folders → pre-fill [[libraries]] local paths (uses the stored, saved creds).
    get("/config/radarr/root-folders") {
        val r = configStore.current.radarr
        if (arrClient == null || r == null || r.url.isBlank()) { call.respond(emptyList<String>()); return@get }
        call.respond(runCatching { arrClient.rootFolders(r.url, r.apiKey) }.getOrDefault(emptyList()))
    }
    get("/config/sonarr/root-folders") {
        val s = configStore.current.sonarr
        if (arrClient == null || s == null || s.url.isBlank()) { call.respond(emptyList<String>()); return@get }
        call.respond(runCatching { arrClient.rootFolders(s.url, s.apiKey) }.getOrDefault(emptyList()))
    }
    get("/config/path-check") {
        val diags = configStore.current.libraries.filter { !it.skip }.map { lib ->
            val prefix = lib.jellyfinPath.ifBlank { lib.localPath }
            LibraryPathDiag(
                name = lib.name,
                jellyfinPath = lib.jellyfinPath,
                localPath = lib.localPath,
                matchPrefix = prefix,
                localExists = lib.localPath.isNotBlank() && SystemFileSystem.exists(Path(lib.localPath)),
            )
        }
        call.respond(diags)
    }

    // Phase 138 — Request tab add-row pickers (genre/studio/network dropdowns instead of raw TMDB ids).
    get("/config/seerr/genres") {
        call.respond(dev.jellystructure.seerr.seerrGenreOptions(call.request.queryParameters["kind"] ?: "movie"))
    }
    get("/config/seerr/studios") {
        val q = call.request.queryParameters["q"]?.trim().orEmpty()
        if (q.isBlank()) { call.respond(dev.jellystructure.seerr.CURATED_STUDIOS); return@get }
        val results = tmdbClient?.let { runCatching { it.searchCompanies(q) }.getOrDefault(emptyList()) }.orEmpty()
        call.respond(results.map { dev.jellystructure.shared.tv.PickerOption(it.id, it.name, it.logoPath) })
    }
    get("/config/seerr/networks") {
        // No live catalogue search for networks — TMDB has no /search/network endpoint; the operator
        // types into a fixed curated list, filtered client-side.
        call.respond(dev.jellystructure.seerr.CURATED_NETWORKS)
    }
}

/** Phase 218 (FR-218-5) — the public address the admin typed; the backend fetches `<url>/cast/` itself. */
@Serializable
data class ChromecastCheckRequest(val url: String = "")

// Phase 221 — DTOs for the webhook test + status routes.
@Serializable
data class WebhookTestRequest(val url: String = "")

@Serializable
data class WebhookTestResult(val ok: Boolean, val status: Int?, @kotlinx.serialization.SerialName("elapsed_ms") val elapsedMs: Long, val detail: String)

@Serializable
data class WebhookStatusResponse(
    val configured: Boolean,
    val target: dev.jellystructure.ops.WebhookTargetStatus?,
    val findings: List<dev.jellystructure.ops.OperatorFinding>,
)
