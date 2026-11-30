package dev.jellystructure.config

import com.akuleshov7.ktoml.Toml
import com.akuleshov7.ktoml.TomlInputConfig
import dev.jellystructure.io.FileIo
import dev.jellystructure.log.Logger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

class ConfigStore(private val filePath: String) {
    private val mutex = Mutex()
    private var _config: AppConfig = AppConfig()
        set(value) {
            field = value
            // Phase 316 (FR-316-1) — artwork paths need the library roots; one place keeps them current.
            dev.jellystructure.media.LibraryRootsRegistry.roots = dev.jellystructure.torrent.libraryRoots(value)
        }

    // Phase 132: tolerant of unknown TOML keys — otherwise removing any config field (e.g. RapidAPI's
    // streaming_availability_key) throws UnknownNameException on an existing config that still has it,
    // and the runCatching below silently reverts the operator's entire live config to defaults.
    private val toml = Toml(inputConfig = TomlInputConfig(ignoreUnknownNames = true))

    val current: AppConfig get() = _config

    suspend fun load() {
        val path = Path(filePath)
        if (!SystemFileSystem.exists(path)) {
            // Phase 273 — a new install starts on `fix` and needs no seeding. DEB-1664 (FR-2.6) — and on the fresh-install features.
            _config = ProcessingCarryOver.settle(_config.copy(scan = _config.scan.copy(subtitleCheckSeeded = true), processing = ProcessingConfig()))
            persist()
            Logger.info("Created default config at $filePath")
            return
        }
        val result = runCatching {
            val content = FileIo.readText(path)
            _config = toml.decodeFromString(AppConfig.serializer(), content)
        }
        if (result.isFailure) Logger.warn("Failed to parse config, using defaults: ${result.exceptionOrNull()?.message}")
        else {
            fixAgeRatingMapKeys(); adoptNestedPublicUrl()
            // DEB-1664 (FR-2.3) — carry-over, once: with no `[processing]` the legacy seeds still run first (they complete the
            // pipeline the features are derived from), then the features are derived from it and written back.
            if (_config.processing == null) {
                seedFileCheckSteps(); seedRecommendationsStep(); seedSubtitleCheck(); seedMusicSteps(); seedSuggestionsStep(); seedAvSyncStep()
                ProcessingCarryOver.unknownSteps(_config).forEach { Logger.warn("Config: pipeline step '$it' is not one of the processing features — dropped", "config") }
                _config = ProcessingCarryOver.settle(_config)
                persist()
                Logger.info("Config: [processing] carried over from the saved pipeline and schedule", "config")
            } else {
                _config = ProcessingCarryOver.settle(_config)   // the derived [[scan.pipeline]] follows the features, in memory
            }
        }
    }

    /** Phase 275 — each music step joins the operator's pipeline once (see [MusicSteps.seed]). */
    private suspend fun seedMusicSteps() {
        val scan = _config.scan
        val todo = MusicSteps.ALL - scan.musicStepsSeeded.toSet()
        if (todo.isEmpty()) return
        val seeded = MusicSteps.seed(scan.pipeline, scan.musicStepsSeeded)
        _config = _config.copy(scan = scan.copy(pipeline = seeded, musicStepsSeeded = MusicSteps.ALL))
        persist()
        Logger.info(
            "Config: music steps ${todo.joinToString()} " +
                if (seeded.size == scan.pipeline.size) "(already in the pipeline, or the built-in default)" else "added",
            "config",
        )
    }

    /** Phase 261 (FR-261-4, dev review item 8) — once: add `verify_files` / `check_track_lengths` to the
     *  operator's pipeline with their own defaults, enabled unless `behavior.verify_files = false`, then
     *  remember it was done so a step the operator removes stays removed. Persisted at once, so the file
     *  on disk shows what the scheduler will do. */
    private suspend fun seedFileCheckSteps() {
        val scan = _config.scan
        if (scan.fileCheckStepsSeeded) return
        val seeded = FileCheckSteps.seed(scan.pipeline, enabled = _config.behavior.verifyFiles)
        _config = _config.copy(scan = scan.copy(pipeline = seeded, fileCheckStepsSeeded = true))
        persist()
        Logger.info(
            "Config: file checks are pipeline steps now — ${FileCheckSteps.ALL.joinToString()} " +
                when {
                    scan.pipeline.isEmpty() -> "(the built-in default pipeline carries them)"
                    seeded.size == scan.pipeline.size -> "(already in the pipeline)"
                    _config.behavior.verifyFiles -> "added"
                    else -> "added, disabled (verify_files = false)"
                },
            "config",
        )
    }

    /** Phase 269 (FR-269-8) — once: add `build_recommendations` to the operator's pipeline, then remember
     *  it was done so a step the operator removes stays removed. Same shape as [seedFileCheckSteps]. */
    private suspend fun seedRecommendationsStep() {
        val scan = _config.scan
        if (scan.recommendationsStepSeeded) return
        val seeded = RecommendationsStep.seed(scan.pipeline)
        _config = _config.copy(scan = scan.copy(pipeline = seeded, recommendationsStepSeeded = true))
        persist()
        Logger.info(
            "Config: recommendations are built by a pipeline step now — ${RecommendationsStep.STEP} " +
                if (seeded.size == scan.pipeline.size) "(already in the pipeline, or the built-in default)" else "added",
            "config",
        )
    }

    /** Phase 274 — once: add `build_suggestions` beside `build_recommendations`. It runs only while Seerr is connected
     *  (FR-274-1 leaves it out of the effective pipeline otherwise), so seeding it on an install without Seerr is quiet. */
    private suspend fun seedSuggestionsStep() {
        val scan = _config.scan
        if (scan.suggestionsStepSeeded) return
        val seeded = SuggestionsStep.seed(scan.pipeline)
        _config = _config.copy(scan = scan.copy(pipeline = seeded, suggestionsStepSeeded = true))
        persist()
        Logger.info("Config: suggestions from Seerr are built by a pipeline step now — ${SuggestionsStep.STEP} " +
            if (seeded.size == scan.pipeline.size) "(already in the pipeline, or the built-in default)" else "added", "config")
    }

    /** Phase 273 (dev review item 8) — once: add `check_subtitles` to the operator's pipeline and start this
     *  existing install's subtitle check on `report`, so its first run on production changes nothing a viewer sees
     *  and the admin switches to *Fix it* from the Bazarr card. */
    private suspend fun seedSubtitleCheck() {
        val scan = _config.scan
        if (scan.subtitleCheckSeeded) return
        val seeded = FileCheckSteps.seedSubtitles(scan.pipeline)
        _config = _config.copy(
            scan = scan.copy(pipeline = seeded, subtitleCheckSeeded = true),
            subtitleCheck = _config.subtitleCheck.copy(action = "report"),
        )
        persist()
        Logger.info("Config: subtitles are checked against their video now — ${FileCheckSteps.SUBTITLES} " +
            (if (seeded.size == scan.pipeline.size) "(already in the pipeline, or the built-in default)" else "added") +
            ", starting on Only report", "config")
    }

    /** Phase 317 (FR-317-8) — `check_av_sync` joins an existing pipeline once. The step is inert until
     *  `[avsync] enabled`, so seeding it changes nothing on an install that never switches the sidecar on. */
    private suspend fun seedAvSyncStep() {
        val scan = _config.scan
        if (scan.avSyncStepSeeded) return
        val seeded = FileCheckSteps.seedAvSync(scan.pipeline)
        _config = _config.copy(scan = scan.copy(pipeline = seeded, avSyncStepSeeded = true))
        persist()
        Logger.info("Config: the sound is checked against the picture now — ${FileCheckSteps.AVSYNC} " +
            (if (seeded.size == scan.pipeline.size) "(already in the pipeline, or the built-in default)" else "added") +
            ", inert until [avsync] enabled", "config")
    }

    /** Phase 227 (FR-227-2) — 218's dev review had put `public_url` inside `[chromecast]`. Carry the
     *  admin's value to the root (it is theirs, so it is carried, not dropped like 213's retired key):
     *  root blank → adopt the nested one; both set and different → the root wins, logged once. In memory
     *  only — the nested key disappears from the file on the next ordinary write. Silent, no prompt. */
    @Suppress("DEPRECATION")
    private suspend fun adoptNestedPublicUrl() {
        val cc = _config.chromecast ?: return
        val nested = cc.publicUrl.trim()
        if (nested.isEmpty()) return
        val root = _config.publicUrl.trim()
        if (root.isNotEmpty() && dev.jellystructure.model.PublicUrl.normalize(root) != dev.jellystructure.model.PublicUrl.normalize(nested)) {
            Logger.warn("Config: root public_url ($root) wins over the retired chromecast.public_url ($nested)", "config")
        }
        _config = _config.copy(
            publicUrl = dev.jellystructure.model.PublicUrl.normalize(root.ifEmpty { nested }),
            chromecast = cc.copy(publicUrl = ""),
        )
        if (root.isEmpty()) Logger.info("Config: adopted chromecast.public_url as the root public_url", "config")
    }

    /** Bug fix (live report, 2026-08-14) — ktoml 0.7.1 has a genuine decode bug for a QUOTED TOML table
     *  key (needed whenever a certification string contains a space, e.g. Swedish `"Från 7 år"`): it
     *  retains the surrounding `"` characters as part of the resulting Kotlin string instead of
     *  stripping them (confirmed via a direct decode test — `map["Från 7 år"]` came back null while the
     *  map actually held the 11-character key `"Från 7 år"`, quotes included). Two visible symptoms from
     *  one root cause: (1) Metadata ▸ Age ratings looked completely unmapped, because every lookup by
     *  the real (unquoted) certification string failed; (2) every `configStore.update()` afterward threw
     *  on re-encode ("Not able to parse the key"), since ktoml's encoder can't figure out how to
     *  (re-)quote a string that already contains embedded quote characters — silently, since
     *  [persist]'s failure is logged, never surfaced to the API caller (a `PUT /api/config` still 204s).
     *
     *  This is deterministic and reproduces on EVERY decode of a quoted key, not a one-time corruption —
     *  verified: re-encoding a cleaned map and decoding it back reproduces the exact same corruption. So
     *  this must run after every [load], not just once. `ageRatingMap` is the only `Map<String, _>`
     *  field in [AppConfig] (verified), so no other field needs the same treatment. */
    private suspend fun fixAgeRatingMapKeys() {
        val map = _config.metadata.ageRatingMap
        fun isMangled(k: String) = k.length >= 2 && k.first() == '"' && k.last() == '"'
        val mangledCount = map.keys.count(::isMangled)
        if (mangledCount == 0) return
        val fixed = map.mapKeys { (k, _) -> if (isMangled(k)) k.substring(1, k.length - 1) else k }
        Logger.info("Config: repaired $mangledCount ktoml-mangled age_rating_map key(s)", "config")
        _config = _config.copy(metadata = _config.metadata.copy(ageRatingMap = fixed))
    }

    /** Bug fix (live report, 2026-08-14) — now returns whether the write to disk actually succeeded.
     *  Previously `Unit`: every caller (including `PUT /api/config`) treated the in-memory assignment as
     *  the whole story and responded success regardless of whether [persist] failed — [persist]'s own
     *  failure was logged but never propagated. The ktoml age_rating_map bug above is exactly what
     *  surfaced this: a real "Saved ✓" in the Settings UI whose write had silently never happened.
     *  Existing callers that don't check the return value are unaffected (Kotlin doesn't require using
     *  a return value) — this is purely additive; see `ConfigRoutes.kt`/`WebhookRoutes.kt`/
     *  `MetadataRoutes.kt` for the call sites now surfacing it. */
    suspend fun update(config: AppConfig): Boolean = mutex.withLock {
        val supportWas = supportAvailable
        _config = ProcessingCarryOver.settle(config)   // DEB-1664 (FR-2.4) — the derived pipeline follows the features, in memory only
        val ok = persist()
        // Phase 320 (FR-320-1) — saving or removing the AI key, and changing `[support] enabled`, both change what
        // `supportEnabled` reports. Here rather than in the one route that happens to carry the key today: every writer
        // goes through update(), including the admin phase's own toggle when it arrives.
        if (supportAvailable != supportWas) onSupportAvailabilityChanged?.invoke()
        ok
    }

    /** Phase 320 (FR-320-1) — `[support] enabled` and a non-blank `[ai] api_key`; nothing else decides it. */
    val supportAvailable: Boolean get() = _config.support.availableWith(_config.ai)

    /** DEB-1854 (FR-4/FR-5) — what a client may be sent: the stored page when it parses as `https://`, else null. */
    val passwordChangeUrl: String? get() = dev.jellystructure.model.PasswordChangeUrl.effective(_config.passwordChangeUrl)

    /** DEB-2233 (FR-1) — where Ravilo Web is served, or null when not set (or a hand-edited value that fails validation). */
    val raviloWebUrl: String? get() = dev.jellystructure.model.ServiceAddress.effective(_config.raviloWebUrl, "Ravilo Web address")

    /** DEB-2233 (FR-1) — the address to reach Jellyfin at without a host-routing proxy; `jellyfin_url` when this is blank. */
    val jellyfinInternalUrl: String get() =
        dev.jellystructure.model.ServiceAddress.effective(_config.jellyfinInternalUrl, "Jellyfin internal address") ?: _config.apiKeys.jellyfinUrl

    /** DEB-6523 (FR-1) — read live on every sign-in answer, so a change needs no restart and no cache to expire. */
    val signInSsoOnly: Boolean get() = _config.signInSsoOnly

    /** Phase 320 (FR-320-1) — called after an update that flipped [supportAvailable]; wired to `config_changed`. */
    @kotlin.concurrent.Volatile var onSupportAvailabilityChanged: (() -> Unit)? = null

    private suspend fun persist(): Boolean {
        val tmp = "$filePath.tmp"
        val result = runCatching {
            // DEB-1664 (FR-2.4) — the pipeline the engine reads is derived from `[processing]` in memory; it is not written back.
            val content = toml.encodeToString(AppConfig.serializer(), _config.copy(scan = _config.scan.copy(pipeline = emptyList())))
            FileIo.writeText(Path(tmp), content)   // Phase 134: use{}-scoped
            // Security fix (2026-08-02 review, finding M7) — config.toml holds every secret this
            // instance knows (Jellyfin admin token, TMDB/*arr/Seerr keys, qBittorrent password, the
            // webhook secret) and was created at the platform-default mode (0644/0664 depending on
            // umask — confirmed world-readable on the live host during the audit). kotlinx-io's
            // SystemFileSystem.sink() has no way to pass an explicit mode, so set it explicitly after
            // writing, before the rename makes this the live file — owner read/write only.
            platform.posix.chmod(tmp, "384".toUInt())  // 0600 octal = 384 decimal (Kotlin has no octal literal)
            // Atomic rename — POSIX guarantees this is atomic on the same filesystem
            platform.posix.rename(tmp, filePath)
        }
        if (result.isFailure) Logger.error("Failed to persist config: ${result.exceptionOrNull()?.message}")
        return result.isSuccess
    }
}
