package dev.jellystructure.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
    /** Phase 284 (dev review 4) — Lidarr, read-only: what it writes, which release it chose, a rescan after ours. */
    val lidarr: ArrConfig? = null,
    val acquisition: AcquisitionConfig? = null,
    // Phase 136 — Jellyseerr/Overseerr connection (replaces the retired chart/Discover-charts subsystem)
    val seerr: SeerrConfig? = null,
    // Phase 157 — Bazarr subtitle integration
    val bazarr: BazarrConfig? = null,
    // Phase 218 (FR-218-2) — Chromecast. Null or enabled=false is "off", and off means ABSENT on every
    // client (FR-218-3): the config snapshot carries no cast capability and nothing draws a button.
    val chromecast: ChromecastConfig? = null,
    /** Phase 227 (FR-227-1) — the installation's one public address (an https origin), at the ROOT: an
     *  installation with Chromecast off still has one. Never validated on load (a load that refuses one
     *  string is an outage); `PublicUrl.effective` is what consumers read. */
    @SerialName("public_url") val publicUrl: String = "",
    /** DEB-1854 (FR-4) — where an account whose password Jellyfin does not keep changes it. Empty = not set; no default,
     *  no example. Validated on a Settings save only; a client receives it through `PasswordChangeUrl.effective`. */
    @SerialName("password_change_url") val passwordChangeUrl: String = "",
    /** DEB-2233 (FR-1) — where Ravilo Web is served (the TV's QR link, the web sign-in's return address, the phone app's App
     *  Link host). Blank = not set. Validated on a Settings save only; `ServiceAddress.effective` is what consumers read. */
    @SerialName("ravilo_web_url") val raviloWebUrl: String = "",
    /** DEB-2233 (FR-1) — the address jellystructure reaches Jellyfin at without a host-routing proxy. Blank = `jellyfin_url`. */
    @SerialName("jellyfin_internal_url") val jellyfinInternalUrl: String = "",
    /** DEB-6523 (FR-1) — nobody signs in with a password while this is on: the server refuses one (FR-3) and the clients draw only
     *  single sign-on (FR-2). Default off. A Settings save may not turn it on while the provider list is empty; a load never refuses it. */
    @SerialName("sign_in_sso_only") val signInSsoOnly: Boolean = false,
    // Phase 91 — scan pipeline
    @SerialName("scan_schedule") val scanSchedule: String = "",
    val scan: ScanConfig = ScanConfig(),
    /** DEB-1664 (FR-2.1) — the nine processing features: switches, intervals, per-part options. Null only before the one-time
     *  carry-over from `[[scan.pipeline]]` ([ProcessingCarryOver.settle]); after a load or a save it is always set. */
    val processing: ProcessingConfig? = null,
    // Phase 98 — tracker registry (announce-host → name mapping)
    val trackers: List<TrackerEntry> = emptyList(),
    // Phase 114 — realtime ingest (arr webhooks + Jellyfin LibraryChanged)
    val ingest: IngestConfig = IngestConfig(),
    // Phase 139 — request-language steering (Original vs Nordic/Danish etc.)
    @SerialName("request_language") val requestLanguage: RequestLanguageConfig = RequestLanguageConfig(),
    // Phase 270 — the AI tab. Off by default; off means no request leaves the server.
    val ai: AiConfig = AiConfig(),
    // DEB-2476 (DEB-2474, FR-13) — Auto-fetch. Config-file-only; a Settings save keeps it (ConfigRoutes).
    val autofetch: AutofetchConfig = AutofetchConfig(),
    // Phase 273 — what jellystructure does about a subtitle that does not fit its video (Bazarr card).
    @SerialName("subtitle_check") val subtitleCheck: SubtitleCheckConfig = SubtitleCheckConfig(),
    // Phase 276 (FR-276-9) — the music library's provider. Keys for AcoustID/fanart.tv live in [apiKeys].
    val musicbrainz: MusicBrainzConfig = MusicBrainzConfig(),
    // Phase 277 — music behaviour that is not MusicBrainz's.
    val music: MusicConfig = MusicConfig(),
    // Phase 281 (dev review 2) — the audiobook suggestion providers' pickers and the tag-writing switch.
    val audiobooks: AudiobooksConfig = AudiobooksConfig(),
    // 304b (FR-304-4, dev review item 6) — Ravilo's household settings that live on the server, not in a viewer's layout.
    val ravilo: RaviloHouseholdConfig = RaviloHouseholdConfig(),
    // Phase 313 — our own encoder (every quality from one ffmpeg per play); Jellyfin's transcode is the fallback.
    val encoder: EncoderConfig = EncoderConfig(),
    // Phase 317 — the A/V sync measurer. Off by default; off means the check stores nothing and counts nothing.
    @SerialName("avsync") val avsync: AvSyncConfig = AvSyncConfig(),
    // Phase 314 (FR-314-15) — where a kind C Dolby Vision version lives. Blank means nowhere, and nowhere keeps the
    // kind's switch shut: the only other placement is beside the original, which is the DEB-868 defect.
    @SerialName("file_fix") val fileFix: FileFixConfig = FileFixConfig(),
    // Phase 320 — the support lane. Off by default; available only while it is on AND an AI key is set (FR-320-1).
    val support: SupportConfig = SupportConfig(),
    /** DEB-4387 (FR-4) — `[general]`: the one zone every schedule fires in. Config-file-only until the Settings picker lands
     *  (DEB-4387 piece 4); a Settings save keeps it (ConfigRoutes). */
    val general: GeneralConfig = GeneralConfig(),
)

/** DEB-4387 (FR-4.1) — an IANA zone name (`Atlantic/Faroe`). Blank = the server's `TZ`, else UTC. See `ScheduleZone.resolve`. */
@Serializable
data class GeneralConfig(
    val timezone: String = "",
)

/**
 * Phase 314 (FR-314-15, DEB-875) — the one piece of kind C that is config rather than a switch: the root of the
 * **versions library**, a path Jellyfin scans and no Radarr/Sonarr root folder holds. A kind C version is written to
 * `<root>/<film folder>/<film folder> - Dolby Vision.mkv` and merged onto the film with Jellyfin's own
 * `POST /Videos/MergeVersions`, so Radarr never sees a file to import.
 *
 * Blank is the default and means the kind cannot run: beside-the-original is the placement that cost DEB-868 (Radarr
 * adopts the version as the movie's file, and *Remove* then leaves the film in Wanted/Missing with no API to re-link
 * it). The owner creates the Jellyfin library and sets this; neither half alone turns kind C on.
 *
 * This is **not** a mapped library: it stays `skip = true` in [AppConfig.libraries], because mapped, its files would
 * be titles of their own to the sweep, loose films, the advisor and the webhook path.
 */
@Serializable
data class FileFixConfig(
    @SerialName("dv_versions_root") val dvVersionsRoot: String = "",
) {
    /** The configured root, or null when there is none — null is what every FR-314-15 rule branches on. */
    fun versionsRoot(): String? = dvVersionsRoot.trim().trimEnd('/').takeIf { it.isNotEmpty() }
}

/**
 * Phase 317 (FR-317-13) — the A/V sync sidecar's connection. Off by default, and off means ABSENT: no lane
 * worker, no rows, no Triage counts, the Checks card reads *off* (FR-317-13).
 *
 * [url] is the sidecar on the compose network ([docker-compose.avsync.yml]); [timeoutS] is per `POST /measure`,
 * which measures three 45 s windows of one file — ~8 s when the card is free, minutes behind a cold CUDA
 * context and a spinning disk, so the default is generous rather than tight. Calls go through
 * `OutboundHttp.withPermit` in the BACKGROUND class.
 */
@Serializable
data class AvSyncConfig(
    val enabled: Boolean = false,
    val url: String = "http://avsync:8000",
    @SerialName("timeout_s") val timeoutS: Int = 180,
) {
    fun baseUrl(): String = url.trim().trimEnd('/')
    fun effectiveTimeoutMs(): Long = (if (timeoutS in 5..3600) timeoutS else 180) * 1000L
}

/**
 * Phase 313 — our own encoder. [enabled] makes it serve every transcode it can (FR-313-12 falls back to Jellyfin
 * otherwise, and always without a GPU or without [ffmpegDir]'s binary). [ffmpegDir] holds jellyfin-ffmpeg's portable
 * build, downloaded and checksum-verified there on first start when [downloadFfmpeg] (it is not shipped in the public
 * image: the build includes libfdk_aac). [workDir] should be a tmpfs; [cudaCacheDir] keeps the GPU kernels compiled
 * once (313a: without it every ffmpeg start spends 7–10 s compiling them).
 *
 * 313e — on by default: every transcode it can serve is ours, Jellyfin's is the fallback. Without a GPU in the container
 * (the public compose file alone) nothing changes: the decision falls back with *no GPU in the container*, and the
 * ffmpeg build is not even downloaded.
 */
@Serializable
data class EncoderConfig(
    val enabled: Boolean = true,
    @SerialName("ffmpeg_dir") val ffmpegDir: String = "/config/encoder/jellyfin-ffmpeg",
    @SerialName("download_ffmpeg") val downloadFfmpeg: Boolean = true,
    @SerialName("work_dir") val workDir: String = "/transcode/js",
    @SerialName("cuda_cache_dir") val cudaCacheDir: String = "/config/encoder/cuda-cache",
    @SerialName("max_disk_mb") val maxDiskMb: Int = 4096,
    /** 313 (owner, 2026-10-09 evening) — our encoder serves the Chromecast web receiver too: the cast stall was ours
     *  (no segment was ever deleted, 996bfe0f) and casts then ran 21 min and 16 min with 0 rebuffers. On by default;
     *  `false` sends casts back to Jellyfin ([CAST_RECEIVER_FALLBACK]). */
    @SerialName("cast_receivers") val castReceivers: Boolean = true,
    // R291 (FR-R291-13, 2026-10-12) — `receiver_renditions` is gone: a cast receiver is offered audio renditions on
    // our own encoder's stream and never on Jellyfin's, which is a rule, not a switch. An old line is ignored.
)

/** 304b (FR-304-4) — *Household members can control each other's playing*: off by default; the admin is never limited. */
@Serializable
data class RaviloHouseholdConfig(
    @SerialName("household_control") val householdControl: Boolean = false,
    /** DEB-5506 (DEB-5503, FR-46) — the Samsung (`platform = tizen`) may direct-play a file that fits. On by default; `false`
     *  negotiates its start, prepare, prewarm and restream as `hls_only` again. The rollback lever, read at each request. */
    @SerialName("samsung_direct_play") val samsungDirectPlay: Boolean = true,
)

/** Phase 281 (FR-281-4/8) — iTunes' store, Audnexus' region, and *Write tags into audiobook files* (M6·1: off). */
@Serializable
data class AudiobooksConfig(
    @SerialName("itunes_store") val itunesStore: String = "dk",
    @SerialName("audnexus_region") val audnexusRegion: String = "uk",
    @SerialName("write_tags") val writeTags: Boolean = false,
)

/**
 * DEB-2476 (DEB-2474, FR-13) — `[autofetch]`. Off by default: off means no fetcher runs and no investigation starts. The pacing
 * numbers of FR-2.3 are constants in code, not settings: a household that wants to fetch faster than a site allows is not a
 * case to support. Fetchers, recipes, sites' state and the queue live in the database.
 */
@Serializable
data class AutofetchConfig(
    val enabled: Boolean = false,
    /**
     * DEB-8874 (DEB-8850, FR-17.1) — the directory the backend and the investigation's sandbox container share: `exec.sock` (the sandbox's) and
     * `proxy.sock` (the backend's). Blank, the default, means there is no sandbox and an investigation has no `shell` or `write_file`. Read when the
     * process starts; set it in the config file, like `[encoder]`.
     */
    @SerialName("sandbox_dir") val sandboxDir: String = "",
)

/** Phase 277 (FR-277-8, H6's lean) — `fetch_lyrics`: LRCLIB lyrics as `.lrc` sidecars, on by default. */
@Serializable
data class MusicConfig(
    @SerialName("fetch_lyrics") val fetchLyrics: Boolean = true,
    // Phase 284 (FR-284-8, Q1/Q2/Q4) — *Write tags into music files*, on by default; keep the files' ID3 version; leave
    // frames we do not manage.
    @SerialName("write_tags") val writeTags: Boolean = true,
    @SerialName("keep_id3_version") val keepId3Version: Boolean = true,
    @SerialName("keep_unmanaged_frames") val keepUnmanagedFrames: Boolean = true,
)

/**
 * Phase 276 (FR-276-9) — MusicBrainz asks every client for a `User-Agent` naming the application, its version and a
 * contact (an e-mail or a URL). [contact] is that contact; blank uses the project's own page, which MusicBrainz
 * accepts as an application URL. [ratePerSec] is shown, never raised: MusicBrainz answers 503 above one a second.
 */
@Serializable
data class MusicBrainzConfig(
    val enabled: Boolean = true,
    val contact: String = "",
    @SerialName("rate_per_sec") val ratePerSec: Double = 1.0,
) {
    val effectiveContact: String get() = contact.trim().ifBlank { "https://github.com/jeggy/jellystructure" }
}

/**
 * Phase 273 (FR-273-16) — one switch for what happens to a bad subtitle: `fix` (Bazarr is steered on its own for
 * verdicts from a subtitle reference; a speech-only doubt waits for the admin), `ask` (every action waits for the
 * admin) or `report` (verdicts and advice only, nothing hidden). A new install starts on `fix`; an existing one is
 * seeded to `report` once (dev review item 8), so the first run on it changes nothing. [dailyDownloadBudget] caps
 * the provider downloads jellystructure causes in a day. [bazarrReachUrl] is where Bazarr reaches this server for
 * its post-processing hook; blank = the address Jellyfin uses (165's `jellyfin_reach_url`).
 */
@Serializable
data class SubtitleCheckConfig(
    val action: String = "fix",
    @SerialName("daily_download_budget") val dailyDownloadBudget: Int = 100,
    @SerialName("bazarr_reach_url") val bazarrReachUrl: String = "",
) {
    val reportOnly: Boolean get() = action == "report"
    val actsAlone: Boolean get() = action == "fix"
}

/**
 * Phase 270 (FR-270-1/2, dev review item 1) — one provider (Anthropic) for now, drawn as a choice; one
 * block per job, each with its own model, effort and monthly limit in USD. [apiKey] is a secret: masked
 * with the `##KEEP##` sentinel on read like every other key, never sent to a Ravilo client, never logged.
 */
@Serializable
data class AiConfig(
    val enabled: Boolean = false,
    val provider: String = "anthropic",
    @SerialName("api_key") val apiKey: String = "",
    val rerank: AiJobConfig = AiJobConfig(effort = "medium"),
    val themes: AiJobConfig = AiJobConfig(effort = "low"),
    /** Phase 274 (FR-274-5, Q7) — names the groups of the household's suggestions on every build. */
    val clusters: AiJobConfig = AiJobConfig(effort = "low"),
    /** Phase 321 (FR-321-1) — `AI Agent` answers a support ticket. Off by default, like every job. */
    val support: AiSupportConfig = AiSupportConfig(),
    /** DEB-2478 (DEB-2474, FR-5.4) — `[ai.autofetch]`: the investigation that writes a fetcher's recipe. Off by default, like every job. */
    val autofetch: AiAutofetchConfig = AiAutofetchConfig(),
) {
    /** Phase 321 (FR-321-1) — the job is active when AI is on, there is a key, the job is on, and phase 320's lane is on. */
    fun supportActive(lane: SupportConfig): Boolean = enabled && apiKey.isNotBlank() && support.enabled && lane.enabled

    /** FR-270's `jobOn` for re-rank: AI on, a key, the job on. DEB-1667 (FR-1) — the support job's suggestion block rides on it. */
    fun rerankActive(): Boolean = enabled && apiKey.isNotBlank() && rerank.enabled
}

/**
 * Phase 320 (FR-320-1/11/13/17) — the support lane's switch and limits. [enabled] is false by default: turning an inbox
 * on for viewers beyond the household is the owner's call, not a deploy's side effect. The lane is [availableWith] only
 * while an AI key is set as well — deliberately that test and nothing else (not `ai.enabled`, not the key's validity,
 * not the monthly limit), because the key's presence is what decides whether the admin's AI page exists.
 */
@Serializable
data class SupportConfig(
    val enabled: Boolean = false,
    @SerialName("tickets_per_day") val ticketsPerDay: Int = 5,
    @SerialName("messages_per_day") val messagesPerDay: Int = 50,
    @SerialName("max_body_chars") val maxBodyChars: Int = 4_000,
    @SerialName("owed_reply_hours") val owedReplyHours: Int = 24,
    @SerialName("retention_days") val retentionDays: Int = 365,
    /**
     * Hervør's switch. DEB-1508 (FR-8): what every reader acts on is the *effective* value — this and a live seat token —
     * and the admin writes it on AI ▸ Support (`POST /api/support/hervor`); `PUT /api/config` still restores `[support]`.
     */
    @SerialName("hervor_enabled") val hervorEnabled: Boolean = false,
    /** DEB-1508 (FR-11 rule 6) — what bounds a seat stuck in a loop: replies across all tickets in an hour, and on one ticket in a rolling day. */
    @SerialName("hervor_messages_per_hour") val hervorMessagesPerHour: Int = 30,
    @SerialName("hervor_messages_per_ticket_per_day") val hervorMessagesPerTicketPerDay: Int = 6,
) {
    fun availableWith(ai: AiConfig): Boolean = enabled && ai.apiKey.isNotBlank()
}

/**
 * Phase 321 (FR-321-1/4/8) — `[ai.support]`: an [AiJobConfig] and the three bounds FR-321-4 and FR-321-8 name. The
 * three extras are config-file-only (the Settings form carries the four job fields), so a Settings save keeps them.
 */
@Serializable
data class AiSupportConfig(
    val enabled: Boolean = false,
    val model: String = "claude-opus-5",
    val effort: String = "medium",
    @SerialName("monthly_limit_usd") val monthlyLimitUsd: Double = 5.0,
    @SerialName("max_input_chars") val maxInputChars: Int = 24_000,
    @SerialName("requests_per_viewer_per_day") val requestsPerViewerPerDay: Int = 10,
    @SerialName("turns_per_ticket") val turnsPerTicket: Int = 6,
) {
    fun job() = AiJobConfig(enabled, model, effort, monthlyLimitUsd)
}

/**
 * DEB-3737 (DEB-2474 FR-5.10, FR-13) — `[ai.autofetch]`: an [AiJobConfig] and the investigation's step limit, [maxTurns]
 * (40 by default, [MIN_TURNS]..[MAX_TURNS]; a save outside that is refused with `400`, and a file value outside it is clamped).
 */
@Serializable
data class AiAutofetchConfig(
    val enabled: Boolean = false,
    val model: String = "claude-opus-5",
    val effort: String = "medium",
    @SerialName("monthly_limit_usd") val monthlyLimitUsd: Double = 5.0,
    @SerialName("max_turns") val maxTurns: Int = DEFAULT_TURNS,
    /** DEB-8877 (FR-17.8) — a run that breaks repairs itself, for every fetcher; off here and nothing but the admin's *Re-investigate page* mends one. */
    val repair: Boolean = true,
) {
    fun job() = AiJobConfig(enabled, model, effort, monthlyLimitUsd)

    /** The limit an investigation starts with: [maxTurns], held inside the bounds. */
    fun turns(): Int = maxTurns.coerceIn(MIN_TURNS, MAX_TURNS)

    companion object {
        const val DEFAULT_TURNS = 40
        const val MIN_TURNS = 6
        const val MAX_TURNS = 100
        fun problem(turns: Int): String? =
            if (turns in MIN_TURNS..MAX_TURNS) null else "Steps per investigation must be a whole number from $MIN_TURNS to $MAX_TURNS"
    }
}

@Serializable
data class AiJobConfig(
    val enabled: Boolean = false,
    val model: String = "claude-opus-5",
    val effort: String = "medium",
    @SerialName("monthly_limit_usd") val monthlyLimitUsd: Double = 5.0,
)

// Phase 114 — realtime ingest. `realtime` defaults on when a Jellyfin token is configured (checked at
// call sites, not here — this class has no access to the rest of AppConfig). `webhookSecret` gates
// POST /api/webhooks/{sonarr,radarr,jellyfin} (Phase 165 adds the third); generated once and shown in
// Settings ▸ Download tools.
@Serializable
data class IngestConfig(
    val realtime: Boolean = true,
    @SerialName("webhook_secret") val webhookSecret: String = "",
    // Phase 165 (FR-165-3, open question 2) — where JELLYFIN should reach THIS jellystructure install
    // to deliver its webhook (e.g. "http://192.0.2.10:9505") — cannot be inferred (the value a browser
    // sees as this page's own address is not necessarily reachable from Jellyfin's own network
    // position). Blank until the admin sets it; the one-click setup refuses to proceed without it
    // rather than guessing wrong and silently never delivering. Same "explicit override, not derived"
    // shape as the retired phase 162's "where runners connect" URL had (removed by 217); 218's
    // receiver address is the pattern's next home.
    @SerialName("jellyfin_reach_url") val jellyfinReachUrl: String = "",
)

// Phase 91 — scan pipeline config: [[scan.pipeline]] array of steps
@Serializable
data class ScanConfig(
    val pipeline: List<PipelineStep> = emptyList(),
    // Phase 178 §FR-178-2 — defer scan_files' probe-heavy work and fetch_artwork (plus detect_segments'
    // own queue, gated the same way) while a TV is playing, for SCHEDULED and event-driven (realtime
    // ingest) runs only — an operator's own manual "Scan library"/"Run pipeline now" click always
    // proceeds (FR-178-4). Default true: a single-user household and a many-viewer one want opposite
    // answers, but "don't compete with the TV for disk" is the safer default either way.
    @SerialName("defer_while_playing") val deferWhilePlaying: Boolean = true,
    // Phase 261 (FR-261-4, dev review item 8) — the two file-check steps are added to an existing pipeline
    // ONCE, on the first boot after this lands (`behavior.verify_files = false` adds them disabled). Server-
    // owned: a step the operator later removes must not come back on the next boot, and a Settings save
    // never carries this (ConfigRoutes keeps the stored value).
    @SerialName("file_check_steps_seeded") val fileCheckStepsSeeded: Boolean = false,
    // Phase 269 (FR-269-8) — `build_recommendations` is added to an existing pipeline ONCE, the same way
    // and for the same reason as the file checks above. Server-owned; a Settings save keeps the stored value.
    @SerialName("recommendations_step_seeded") val recommendationsStepSeeded: Boolean = false,
    /** Phase 274 — `build_suggestions` was added to this install's pipeline once; a step the operator removes stays removed. */
    @SerialName("suggestions_step_seeded") val suggestionsStepSeeded: Boolean = false,
    // Phase 273 (dev review item 8) — `check_subtitles` joins an existing pipeline ONCE, and an existing install's
    // subtitle check starts on `report`. Server-owned like the two flags above.
    @SerialName("subtitle_check_seeded") val subtitleCheckSeeded: Boolean = false,
    // Phase 275 — WHICH music steps have been added to an existing pipeline (not a boolean: 276/277 add steps
    // of their own later, and each must be seeded exactly once). Server-owned like the flags above.
    @SerialName("music_steps_seeded") val musicStepsSeeded: List<String> = emptyList(),
    // Phase 317 (FR-317-8) — `check_av_sync` joins an existing pipeline ONCE; a step the operator removes
    // stays removed. Server-owned like the flags above.
    @SerialName("avsync_step_seeded") val avSyncStepSeeded: Boolean = false,
)

/**
 * Phase 275 — the music library's pipeline steps. They are **whole-library** steps: a Library run executes them
 * even when no film or series changed (the film working set can be empty), and a single-item run (a webhook for
 * one film) never does. `scan_music` runs right after `scan_files` (FR-275-2); later phases add their steps to
 * [ALL] and [seed] adds each once.
 */
object MusicSteps {
    const val SCAN = "scan_music"
    /** Phase 280 (FR-280-2) — the audiobook libraries: files grouped into books, flagged, never guessed. */
    const val AUDIOBOOKS = "scan_audiobooks"
    /** Phase 276 — the MusicBrainz ladder. */
    const val MATCH = "match_musicbrainz"
    /** Phase 305 (dev review 7) — fingerprints and comparisons of same-titled songs (no network); its own step so
     *  154's pre-run dialog can untick the heavy half. */
    const val COMPARE = "compare_songs"
    /** Phase 277 — covers, artist pictures and biographies; lyrics (only while *Fetch lyrics* is on); the NFOs last,
     *  so Jellyfin's one refresh per album picks up all three. */
    const val ARTWORK = "fetch_music_artwork"
    const val LYRICS = "fetch_lyrics"
    const val NFO = "write_music_nfo"
    /** Phase 284 (FR-284-11) — moment A's automatic half: tags into the files of albums matched since their last write. */
    const val TAGS = "write_tags"
    val ALL: List<String> = listOf(SCAN, AUDIOBOOKS, MATCH, COMPARE, ARTWORK, LYRICS, NFO, TAGS)

    fun isMusic(step: String): Boolean = step in ALL

    /** [SCAN] directly after `scan_files`; any other music step ahead of the trailing wait/notify steps. Only steps
     *  not in [alreadySeeded] are considered, so a step the operator removed stays removed. An empty pipeline
     *  means the built-in default, which carries them itself. */
    fun seed(pipeline: List<PipelineStep>, alreadySeeded: List<String>): List<PipelineStep> {
        if (pipeline.isEmpty()) return pipeline
        var out = pipeline
        for (step in ALL) {
            if (step in alreadySeeded || out.any { it.step == step }) continue
            val match = out.indexOfFirst { it.step == MATCH }
            val at = if (step == SCAN || step == AUDIOBOOKS) {
                // The audiobooks scan sits straight after the music scan when there is one, else after scan_files.
                val after = if (step == AUDIOBOOKS) out.indexOfFirst { it.step == SCAN }.takeIf { it >= 0 } else null
                (after ?: out.indexOfFirst { it.step == "scan_files" }).let { if (it >= 0) it + 1 else 0 }
            } else if (step == COMPARE && match >= 0) {
                // Phase 305 — straight after the MusicBrainz match it reads the recordings from.
                match + 1
            } else {
                var i = out.size
                while (i > 1 && out[i - 1].step in setOf("wait", "notify")) i--
                i
            }
            out = out.subList(0, at) + PipelineStep(step = step) + out.subList(at, out.size)
        }
        return out
    }
}

/** Phase 303 (dev review 3) — the steps that run over a whole library, never for one film, series or music video:
 *  every music step, 269's recommendations and 274's suggestions. One list, read by the engine (no SingleItem run)
 *  and by a title's Checks card (not listed). A new whole-library step joins here, and both follow it. */
object WholeLibrarySteps {
    fun contains(step: String): Boolean =
        MusicSteps.isMusic(step) || step == RecommendationsStep.STEP || step == SuggestionsStep.STEP
}

/** Phase 269 (FR-269-8) — the whole-library step that rebuilds every viewer's Recommended list. */
object RecommendationsStep {
    const val STEP = "build_recommendations"
    /** How often a run actually rebuilds; between times the step reports "not due". */
    val CADENCES = mapOf("daily" to 86_400L, "weekly" to 7 * 86_400L)

    /** The step's cadence rule: built less than [every] ago (an hour's slack, so a weekly run at the same time
     *  each week is not "not due" by minutes). A run started by hand is always due (Phase 272, FR-272-7). */
    fun notDue(last: Long?, now: Long, every: Long, byHand: Boolean): Boolean = !byHand && last != null && now - last < every - 3600
    const val DEFAULT_CADENCE = "weekly"

    /** The one-time seed: added (enabled) ahead of any trailing wait/notify steps. An empty pipeline
     *  means the built-in default, which carries it itself. */
    fun seed(pipeline: List<PipelineStep>): List<PipelineStep> {
        if (pipeline.isEmpty() || pipeline.any { it.step == STEP }) return pipeline
        var at = pipeline.size
        while (at > 1 && pipeline[at - 1].step in setOf("wait", "notify")) at--
        return pipeline.subList(0, at) + PipelineStep(step = STEP) + pipeline.subList(at, pipeline.size)
    }
}

/** Phase 274 (FR-274-7) — the household's suggestions from Seerr, rebuilt beside 269's recommendations: weekly by
 *  default (`rebuild_every`), and present in a pipeline only while Seerr is connected (FR-274-1). */
object SuggestionsStep {
    const val STEP = "build_suggestions"
    val CADENCES = RecommendationsStep.CADENCES
    const val DEFAULT_CADENCE = "weekly"

    fun notDue(last: Long?, now: Long, every: Long, byHand: Boolean): Boolean = RecommendationsStep.notDue(last, now, every, byHand)

    /** The one-time seed: right after `build_recommendations`, or where that one would go. */
    fun seed(pipeline: List<PipelineStep>): List<PipelineStep> {
        if (pipeline.isEmpty() || pipeline.any { it.step == STEP }) return pipeline
        val after = pipeline.indexOfFirst { it.step == RecommendationsStep.STEP }
        var at = if (after >= 0) after + 1 else pipeline.size
        if (after < 0) while (at > 1 && pipeline[at - 1].step in setOf("wait", "notify")) at--
        return pipeline.subList(0, at) + PipelineStep(step = STEP) + pipeline.subList(at, pipeline.size)
    }
}

/** Phase 261 (FR-261-4/6) — the two file checks as pipeline steps, and the defaults that respect the disk:
 *  a whole-file read of the library is 200–300 GB, a tail probe ~15–60 MB per file. [PipelineStep]'s own
 *  defaults (weekly/monthly/6months) are scan_files'; a file step never takes them. */
object FileCheckSteps {
    const val VERIFY = "verify_files"
    const val LENGTHS = "check_track_lengths"
    /** Phase 273 — does each sidecar subtitle belong to its video (FR-273-8). Not in [ALL]: that list is 261's
     *  one-time seed; this step has its own ([seedSubtitles]). */
    const val SUBTITLES = "check_subtitles"
    /** Phase 317 — is the sound in step with the picture (FR-317-8). Not in [ALL], like [SUBTITLES]: it has
     *  its own seed ([seedAvSync]) and its own lane. */
    const val AVSYNC = "check_av_sync"
    val ALL = listOf(VERIFY, LENGTHS)

    fun defaultStep(step: String, enabled: Boolean = true): PipelineStep = when (step) {
        VERIFY -> PipelineStep(step = VERIFY, enabled = enabled, recheckUnchanged = true,
            refreshThisYear = "5years", refresh1To5y = "5years", refreshOlder = "5years")
        // FR-273-8: weekly for everything. Cheap: references are stored per video size and mtime, so an unchanged
        // file is re-judged from two stored cue tracks and never decoded again.
        SUBTITLES -> PipelineStep(step = SUBTITLES, enabled = enabled, recheckUnchanged = true,
            refreshThisYear = "weekly", refresh1To5y = "weekly", refreshOlder = "weekly")
        // FR-317-8: `recheckUnchanged = false` — a result stands until the file changes or the sidecar's
        // model changes. There is nothing a cadence could find in an unchanged file that ~8 s of a GPU
        // did not find the first time, and a 9 600-file sweep is not a thing to repeat on a timer.
        AVSYNC -> PipelineStep(step = AVSYNC, enabled = enabled, recheckUnchanged = false)
        else -> PipelineStep(step = LENGTHS, enabled = enabled, recheckUnchanged = true,
            refreshThisYear = "yearly", refresh1To5y = "2years", refreshOlder = "5years")
    }

    /** Phase 273 — `check_subtitles` placed after `prewarm_subtitles` (whose fetch it keeps as a reference) when that
     *  step is there, else ahead of the trailing wait/notify steps. An empty pipeline stays empty (built-in default). */
    fun seedSubtitles(pipeline: List<PipelineStep>): List<PipelineStep> {
        if (pipeline.isEmpty() || pipeline.any { it.step == SUBTITLES }) return pipeline
        val prewarm = pipeline.indexOfFirst { it.step == "prewarm_subtitles" }
        var at = if (prewarm >= 0) prewarm + 1 else pipeline.size
        if (prewarm < 0) while (at > 1 && pipeline[at - 1].step in setOf("wait", "notify")) at--
        return pipeline.subList(0, at) + defaultStep(SUBTITLES) + pipeline.subList(at, pipeline.size)
    }

    /** Phase 317 (FR-317-8) — `check_av_sync` placed after `check_subtitles` where that step is there, else
     *  ahead of the trailing wait/notify steps. [seedSubtitles]' shape; an empty pipeline stays empty
     *  (the built-in default carries the step itself). */
    fun seedAvSync(pipeline: List<PipelineStep>): List<PipelineStep> {
        if (pipeline.isEmpty() || pipeline.any { it.step == AVSYNC }) return pipeline
        val subs = pipeline.indexOfFirst { it.step == SUBTITLES }
        var at = if (subs >= 0) subs + 1 else pipeline.size
        if (subs < 0) while (at > 1 && pipeline[at - 1].step in setOf("wait", "notify")) at--
        return pipeline.subList(0, at) + defaultStep(AVSYNC) + pipeline.subList(at, pipeline.size)
    }

    /** The one-time seed: both steps added (enabled per the retired `behavior.verify_files`) ahead of any
     *  trailing wait/notify steps, which belong at a run's end. An empty pipeline is left empty — it means
     *  "use the built-in default", which carries the file steps itself ([dev.jellystructure.media.effectivePipeline]). */
    fun seed(pipeline: List<PipelineStep>, enabled: Boolean): List<PipelineStep> {
        if (pipeline.isEmpty()) return pipeline
        val missing = ALL.filter { s -> pipeline.none { it.step == s } }.map { defaultStep(it, enabled) }
        if (missing.isEmpty()) return pipeline
        var at = pipeline.size
        while (at > 1 && pipeline[at - 1].step in setOf("wait", "notify")) at--
        return pipeline.subList(0, at) + missing + pipeline.subList(at, pipeline.size)
    }
}

@Serializable
data class PipelineStep(
    val step: String = "",
    val enabled: Boolean = true,
    // scan_files options
    @SerialName("recheck_unchanged") val recheckUnchanged: Boolean = false,
    @SerialName("refresh_this_year") val refreshThisYear: String = "weekly",
    @SerialName("refresh_1_5y") val refresh1To5y: String = "monthly",
    @SerialName("refresh_older") val refreshOlder: String = "6months",
    // pull_tmdb / download_artwork options
    val scope: String = "missing",  // missing|all
    // write_nfo options
    val overwrite: Boolean = false,
    // wait options
    val minutes: Int = 5,
    // notify options
    val on: String = "summary",  // summary|changes|errors
    // Phase 115 — detect_drift option: silently fix "Jellyfin behind" items (write NFO if needed + full
    // refresh) and only report real external drift, instead of just reporting every non-converged item.
    @SerialName("auto_reassert") val autoReassert: Boolean = false,
    // Phase 150 — detect_segments options. detectFingerprint (FR-SEG1-4) gates the heavier
    // cross-episode Chromaprint intro-fingerprinting tier, on top of detect_segments itself.
    @SerialName("detect_fingerprint") val detectFingerprint: Boolean = false,
    @SerialName("trust_stinger_tags") val trustStingerTags: Boolean = true,
    @SerialName("chapter_keywords") val chapterKeywords: List<String> = emptyList(),
    // Phase 269 — build_recommendations (and 274's build_suggestions): how often a run really rebuilds (`daily` | `weekly`).
    @SerialName("rebuild_every") val rebuildEvery: String = RecommendationsStep.DEFAULT_CADENCE,
)

// Phase 136 — Jellyseerr/Overseerr connection. Mirrors ArrConfig's shape (Phase 54) so the Settings UI,
// ##KEEP##-masked-key save path, and test-connection route all follow the same established pattern.
// Absent or enabled=false ⇒ integration completely inert; per-user Request rows (Phase 137) and the TV
// Request tab (R171) both require this to be connected.
@Serializable
data class SeerrConfig(
    val enabled: Boolean = false,
    val url: String = "",
    @SerialName("api_key") val apiKey: String = "",
)

// Phase 157 — Bazarr subtitle connection. Mirrors SeerrConfig's shape (no root-folder/rescan concept,
// same as Seerr — Bazarr isn't a library-mapping source either): enabled/url/api_key, plus
// auto_search_on_add. Absent or enabled=false ⇒ every subtitle surface in the admin UI disappears.
@Serializable
data class BazarrConfig(
    val enabled: Boolean = false,
    val url: String = "",
    @SerialName("api_key") val apiKey: String = "",
    @SerialName("auto_search_on_add") val autoSearchOnAdd: Boolean = false,
    @SerialName("show_history_on_title") val showHistoryOnTitle: Boolean = true,
)

/**
 * Phase 218 (FR-218-2) — the Chromecast block. Each installation registers its own Cast application
 * with Google (the one paid, external step — US$5, once), pastes the application id here, and
 * jellystructure serves the receiver itself at `<public_url>/cast/` (FR-218-1/5).
 *
 * [maxSessions] is the concurrent-cast ceiling (FR-218-8), 1–5, default 2; junk reads back as 2 via
 * [effectiveMaxSessions] rather than failing the load. [publicUrl] is the address a Chromecast will
 * load the receiver from — an explicit override, never derived from a request (the same shape phase
 * 165's Jellyfin reach URL uses), because the backend performs the reachability check by fetching its
 * own `/cast/` through it.
 */
@Serializable
data class ChromecastConfig(
    val enabled: Boolean = false,
    @SerialName("app_id") val appId: String = "",
    @SerialName("max_sessions") val maxSessions: Int = 2,
    /** Phase 227 (FR-227-2) — RETIRED: kept deserialisable only so an existing `[chromecast] public_url`
     *  still parses and can be adopted into the root `public_url` by ConfigStore.load; never read otherwise
     *  and blanked on the next write. */
    @Deprecated("Phase 227 — use AppConfig.publicUrl") @SerialName("public_url") val publicUrl: String = "",
) {
    fun effectiveMaxSessions(): Int = if (maxSessions in 1..5) maxSessions else 2
    /** A Cast application id is 8 hex characters; anything else is "not set yet". */
    fun hasAppId(): Boolean = APP_ID.matches(appId.trim())
    companion object { val APP_ID = Regex("[0-9A-Fa-f]{8}") }
}

/** Phase 227 (FR-227-4) — the one place the receiver address is derived. */
fun AppConfig.receiverUrl(): String? = dev.jellystructure.model.PublicUrl.receiverUrl(publicUrl)

// Phase 56 — acquisition engine settings. Absent or enabled=false ⇒ no requests/polling.
// Flat keys (not [acquisition.radarr] sub-tables) to keep ktoml serialization trivial.
@Serializable
data class AcquisitionConfig(
    val enabled: Boolean = false,
    @SerialName("poll_seconds") val pollSeconds: Int = 10,
    @SerialName("radarr_root_folder") val radarrRootFolder: String = "",
    @SerialName("radarr_quality_profile") val radarrQualityProfile: String = "",
    @SerialName("sonarr_root_folder") val sonarrRootFolder: String = "",
    @SerialName("sonarr_quality_profile") val sonarrQualityProfile: String = "",
    @SerialName("sonarr_monitor") val sonarrMonitor: String = "all", // all|future|firstSeason|latestSeason|pilot
    @SerialName("sonarr_season_folder") val sonarrSeasonFolder: Boolean = true,
    // Phase 186 — the request-lifecycle reconciliation sweep's own tunables. Own independent timer
    // (FR-186-1 open question 1's resolution) rather than folded into poll() or a pipeline run: it
    // reconciles against Seerr/*arr ground truth, not the *arr queue poll() already watches, and
    // doesn't need to entangle with scan/pipeline concurrency (Phase 182's Gate classes) at all.
    @SerialName("lifecycle_sweep_hours") val lifecycleSweepHours: Int = 1,
    // FR-186-2's "N consecutive sweeps" before a row is ever retired — never on a single observation.
    @SerialName("dead_sweep_threshold") val deadSweepThreshold: Int = 3,
    // FR-186-2 rule 4 / FR-186-5's retention window for a FAILED/dead row, in days.
    @SerialName("request_retention_days") val requestRetentionDays: Int = 14,
)

// Phase 54 — Radarr/Sonarr connection (movies / series). Opt-in, read + rescan only.
// Absent or enabled=false ⇒ that integration is completely inert.
@Serializable
data class ArrConfig(
    val enabled: Boolean = false,
    val url: String = "",
    @SerialName("api_key") val apiKey: String = "",
    @SerialName("rescan_after_write") val rescanAfterWrite: Boolean = true,
)

/**
 * Phase 139 — the request-language intent catalog. [intents] is what Settings ▸ Download tools ▸
 * Request languages edits; [kidsDefault], if set, is an intent [RequestLanguageIntent.id] that wins
 * over the catalog's own `default`-flagged intent whenever the requesting device is a Kids profile
 * (`device.isKids`). Empty/absent `intents` ⇒ the feature is fully inert — requests behave exactly as
 * before (no `profileId`/`tags` added to the Seerr call).
 */
@Serializable
data class RequestLanguageConfig(
    val intents: List<RequestLanguageIntent> = emptyList(),
    @SerialName("kids_default") val kidsDefault: String? = null,
)

/**
 * Phase 139 — one request-language intent (e.g. "Original" or "Dansk / Nordic"). [match] blank ⇒ no
 * custom format is provisioned; the request just uses [baseProfile] as-is (this is `original`'s shape —
 * nothing to clone, nothing to score). [match] non-blank ⇒ Settings' "Set up profiles" action
 * provisions a release-title custom format + a clone of [baseProfile] scoring it, and fills the
 * `*ProfileId`/`*FormatId` fields below — those are **derived state**, not admin-typed, refreshed on
 * every provisioning run (never hand-edit them in config.toml).
 */
@Serializable
data class RequestLanguageIntent(
    val id: String,
    val label: String,
    val flag: String = "",                                     // ISO-639-1 language code (e.g. "da") — matches AudioFlagStrip's flag lookup; blank = original-language flag / globe
    @SerialName("base_profile") val baseProfile: String = "",   // an existing Radarr/Sonarr quality-profile name
    val match: String = "",                                     // release-title regex; blank = use baseProfile as-is
    val tags: List<String> = emptyList(),                       // optional *arr indexer tag names (traffic hygiene, not required for correctness)
    val strict: Boolean = false,                                // true = only a matching release ever qualifies (minFormatScore gate)
    val default: Boolean = false,                               // the non-kids fallback when no per-viewer override exists
    @SerialName("radarr_profile_id") val radarrProfileId: Int? = null,
    @SerialName("sonarr_profile_id") val sonarrProfileId: Int? = null,
    @SerialName("radarr_format_id") val radarrFormatId: Int? = null,
    @SerialName("sonarr_format_id") val sonarrFormatId: Int? = null,
)

@Serializable
data class ApiKeys(
    @SerialName("tmdb_v3_key") val tmdbV3Key: String = "",
    @SerialName("jellyfin_token") val jellyfinToken: String = "",
    @SerialName("jellyfin_url") val jellyfinUrl: String = "",
    // Phase 276 (FR-276-9) — optional; absent ⇒ identify-by-sound is not offered (never a disabled button).
    @SerialName("acoustid_client_key") val acoustidClientKey: String = "",
    // Phase 277 — optional; absent ⇒ artist pictures come from Wikimedia Commons only.
    @SerialName("fanart_tv_key") val fanartTvKey: String = "",
    // Phase 281 (FR-281-4, dev review 2) — optional; without a key Google Books' shared quota is always spent, so the
    // provider is skipped and the card says so.
    @SerialName("google_books_key") val googleBooksKey: String = "",
    // DEB-7916 (FR-277-1d) — optional personal access token; absent ⇒ Discogs is never asked for a cover or an artist picture.
    @SerialName("discogs_token") val discogsToken: String = "",
)

@Serializable
data class LanguageRules(
    @SerialName("fallback_language") val fallbackLanguage: String = "en",
)

// Phase 106 — age-rating region cascade: an ordered list of ISO-3166-1 country codes. Empty = feature
// off (each title's own primary certification is used, unresolved). Global only (no per-library override).
@Serializable
data class MetadataConfig(
    @SerialName("age_rating_cascade") val ageRatingCascade: List<String> = emptyList(),
    // Phase 155 — cascade-resolved certification code (CertificationResolver.resolve()'s .code, e.g.
    // "PG-13") -> normalized age 0-18. Keyed on the RESOLVED code, not the raw per-country map — see
    // the spec's Backend review addendum for why (~22 rows for a real library vs. 200+ raw, ambiguous
    // per-country strings). Empty until first seeded (CertificationResolver.AGE_SEED) or until an
    // operator maps something; CertificationResolver.normalizedAge() treats any code missing from this
    // map (including "no cascade match at all") as 18.
    @SerialName("age_rating_map") val ageRatingMap: Map<String, Int> = emptyMap(),
)

@Serializable
data class Behavior(
    @SerialName("overwrite_nfo") val overwriteNfo: Boolean = false,
    @SerialName("fetch_images") val fetchImages: Boolean = true,
    @SerialName("tell_jellyfin") val tellJellyfin: Boolean = true,
    @SerialName("scan_workers") val scanWorkers: Int = 1,
    // Phase 164 introduced this as `segment_workers`, sizing the detect_segments job queue's own worker
    // lane independently of scan_workers. Phase 213 retired that field and replaced it with this one:
    // MediaJobQueue now runs three FIFO queues (media/segments/subtitles) off ONE shared pool, with the
    // rule that a queue may never have more than one worker drawing from it at once (see MediaJobQueue.kt
    // and the phase-213 spec's FR-213-1) — so one number governs how much background job-queue work may
    // run at a time, same as before, just no longer split into per-lane knobs that duplicated each other.
    // Coerced 1..3 wherever read: a 4th worker could never find a 4th queue to occupy.
    @SerialName("job_workers") val jobWorkers: Int = 2,
    // Phase 254 (FR-254-5) — read every video file end to end once (and again whenever it changes), in
    // the background, playback-deferred, so damage past the first Cluster is found without being asked.
    // Phase 261 (FR-261-4) — RETIRED: read once, at the first boot after 261, to decide whether the two
    // seeded file-check pipeline steps start enabled ([FileCheckSteps.seed]); ignored after that.
    @SerialName("verify_files") val verifyFiles: Boolean = true,
    @SerialName("scan_threads") val scanThreads: Int = 4,
    @SerialName("scan_interval_hours") val scanIntervalHours: Int = 0,
    @SerialName("scan_episode_cap") val scanEpisodeCap: Int = 0, // 0 = unlimited (probe every episode); Phase 49
    @SerialName("tv_image_cache_mb") val tvImageCacheMb: Int = 2048, // R129: TV image-proxy disk-cache cap (0 = unlimited)
    @SerialName("notifications_webhook") val notificationsWebhook: String = "",
    @SerialName("notify_on_scan_done") val notifyOnScanDone: Boolean = true,
    @SerialName("notify_on_no_match") val notifyOnNoMatch: Boolean = false,
    @SerialName("notify_on_write_failed") val notifyOnWriteFailed: Boolean = true,
    @SerialName("notify_on_drift") val notifyOnDrift: Boolean = false,
    // Phase 118 — fires server_recovered_from_crash on the next boot after an unhandled fatal
    // exception (the crash webhook itself is always attempted, best-effort, synchronously, from the
    // crash hook — this toggle only gates the *recovery* notification).
    @SerialName("notify_on_crash") val notifyOnCrash: Boolean = true,
)

@Serializable
data class QBittorrentConfig(
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val enabled: Boolean = false,
    @SerialName("no_auth") val noAuth: Boolean = false,
    @SerialName("path_mappings") val pathMappings: List<QBittorrentPathMapping> = emptyList(),
    // Phase 99 — snapshot TTL in seconds (default 10 min)
    @SerialName("seeding_cache_ttl") val seedingCacheTtl: Long = 600L,
    // Phase 178 §FR-178-3 — apply qBittorrent's own alternative speed limits while a TV is playing.
    // Default false: unlike deferring our OWN pipeline work, this reaches into a service the operator
    // owns and mutates its live state, so it must be opted into, not assumed.
    @SerialName("throttle_while_playing") val throttleWhilePlaying: Boolean = false,
)

// Phase 98 — tracker registry entry
@Serializable
data class TrackerEntry(
    val name: String,
    @SerialName("private") val isPrivate: Boolean = false,
    val hosts: List<String> = emptyList(),
)

@Serializable
data class QBittorrentPathMapping(
    val local: String,
    val remote: String,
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
    // DEB-9433 (FR-1) — "No TMDB or Bazarr matching": every video here is indexed as a home video. See LibraryMatching.keptOut.
    @SerialName("no_match") val noMatch: Boolean = false,
)
