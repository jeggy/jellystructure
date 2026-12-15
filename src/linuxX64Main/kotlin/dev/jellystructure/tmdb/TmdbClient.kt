package dev.jellystructure.tmdb

import dev.jellystructure.media.GenreCatalog
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.log.Logger
import dev.jellystructure.ops.SpinLock
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import dev.jellystructure.OutboundHttp
import kotlinx.coroutines.delay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.random.Random
import kotlin.time.TimeSource

/** Cap on [TmdbClient]'s internal 429 retry loop — see the `httpGet` doc comment. */
private const val MAX_429_RETRIES = 5

/**
 * Phase 183 (FR-183-1/FR-183-2) — TMDB publishes no current numeric rate limit (the historical
 * 40-requests-per-10-seconds figure was withdrawn in 2019; what remains is an undocumented per-IP
 * ceiling), so these are a conservative STARTING point, not a researched fact — [TmdbRateLimiter]
 * adjusts the real rate down on every 429 and back up on sustained success, so the effective ceiling is
 * discovered empirically rather than guessed once and left wrong. [OutboundHttp.withPermit] bounds
 * *concurrency* (how many requests may be in flight); this bounds *rate* (how many may START per
 * second) — the two are different things, and OutboundHttp's 64-permit concurrency cap alone allowed a
 * burst approaching 64 requests / (one round-trip latency), far above anything TMDB would tolerate.
 */
private const val TMDB_INITIAL_RATE_PER_SEC = 4.0
private const val TMDB_MIN_RATE_PER_SEC = 0.5
private const val TMDB_MAX_RATE_PER_SEC = 20.0
private const val TMDB_BURST = 10.0
private const val TMDB_SUCCESS_STREAK_TO_RECOVER = 50
private const val RETRY_BASE_BACKOFF_MS = 1_000L
private const val RETRY_MAX_BACKOFF_MS = 20_000L

/** Phase 183 (FR-183-5) — thrown instead of returning the raw 429 response once retries are exhausted,
 *  so a caller's `runCatching { … }.getOrNull()` (the established pattern at every httpGet call site in
 *  this file) can no longer accidentally succeed at deserializing an error body into a false "TMDB has
 *  no data for this" null. Every existing caller already treats a thrown exception as "this field is
 *  unavailable" — this only makes the CAUSE distinguishable in the log, not the caller-visible outcome. */
class TmdbRateLimitExhaustedException(url: String, attempts: Int) :
    Exception("TMDB rate-limited $attempts times, giving up: $url")

/** Phase 183 (FR-183-6) — the Activity page's "Outbound pacing" card. TMDB is the only host this phase
 *  paces (FR-183-1's own deviation note: scoped to `TmdbClient`, not generic inside `OutboundHttp`), so
 *  there is exactly one of these today, not a per-host list. */
@Serializable
data class TmdbPacingStats(
    @SerialName("rate_per_sec") val ratePerSec: Double,
    @SerialName("ceiling_per_sec") val ceilingPerSec: Double,
    @SerialName("floor_per_sec") val floorPerSec: Double,
    @SerialName("rate_limited_last_minute") val rateLimitedLastMinute: Int,
)

/**
 * Phase 183 (FR-183-5, the deferred DB-level half — built 2026-09-02) — a `CoroutineContext` element a
 * caller installs around one item's whole TMDB pull, so `httpGet` can record an exhaustion even though
 * every existing call site swallows the thrown exception via `runCatching { … }.getOrNull()` (confirmed
 * ~29 sites, none of which this phase touches). The same pattern `WorkerId` already uses for "which
 * worker" — this is "did THIS item's scan hit exhaustion", inherited by every child coroutine the item's
 * scan launches. Absent from the context (a caller that never installs one) is a silent no-op — existing
 * behavior for every call site outside the one that now wraps `PipelineStepOps.pullTmdb`.
 */
class TmdbExhaustionTracker : kotlin.coroutines.CoroutineContext.Element {
    companion object Key : kotlin.coroutines.CoroutineContext.Key<TmdbExhaustionTracker>
    override val key get() = Key
    private val count = kotlin.concurrent.AtomicInt(0)
    internal fun mark() { count.incrementAndGet() }
    val hitCount: Int get() = count.value
}

/**
 * Phase 183 (FR-183-1/FR-183-2) — a simple token bucket, AIMD-adjusted: halves its rate on a 429
 * (multiplicative decrease, floored) and nudges it back up after a run of consecutive successes
 * (additive increase, capped) — so a genuinely stricter or looser real-world ceiling than the seeded
 * default is found by observation instead of asserted. Guarded by [SpinLock] (not
 * `kotlinx.coroutines.sync.Mutex`) purely for consistency with this codebase's other low-level gates;
 * nothing here is called from a non-suspend context, a plain Mutex would have worked equally well.
 */
private class TmdbRateLimiter {
    private val lock = SpinLock()
    private var tokens = TMDB_BURST
    private var ratePerSec = TMDB_INITIAL_RATE_PER_SEC
    private var lastRefill = TimeSource.Monotonic.markNow()
    private var consecutiveSuccesses = 0
    // Phase 183 (FR-183-6) — a plain rolling window (prune-on-read, no timer): 429s are rare enough
    // relative to normal traffic that a list this small is cheaper than any fancier structure.
    private val recent429s = ArrayDeque<Long>()

    /** Blocks (via [delay], never busy-spins across the wait) until a token is available. */
    suspend fun acquire() {
        while (true) {
            val waitMs = lock.withLock {
                refillLocked()
                if (tokens >= 1.0) {
                    tokens -= 1.0
                    0L
                } else {
                    (((1.0 - tokens) / ratePerSec) * 1000).toLong().coerceAtLeast(10L)
                }
            }
            if (waitMs <= 0L) return
            delay(waitMs)
        }
    }

    fun onRateLimited() = lock.withLock {
        ratePerSec = (ratePerSec / 2).coerceAtLeast(TMDB_MIN_RATE_PER_SEC)
        consecutiveSuccesses = 0
        recent429s.addLast(dev.jellystructure.nowEpochSec())
        while (recent429s.isNotEmpty() && dev.jellystructure.nowEpochSec() - recent429s.first() > 60L) recent429s.removeFirst()
    }

    fun currentRate(): Double = lock.withLock { ratePerSec }

    /** Phase 183 (FR-183-6) — pruned on every read too, so a quiet period doesn't need its own timer to
     *  eventually reflect zero. */
    fun rateLimitedLastMinute(): Int = lock.withLock {
        val now = dev.jellystructure.nowEpochSec()
        while (recent429s.isNotEmpty() && now - recent429s.first() > 60L) recent429s.removeFirst()
        recent429s.size
    }

    fun onSuccess() = lock.withLock {
        consecutiveSuccesses++
        if (consecutiveSuccesses >= TMDB_SUCCESS_STREAK_TO_RECOVER) {
            consecutiveSuccesses = 0
            ratePerSec = (ratePerSec + 1.0).coerceAtMost(TMDB_MAX_RATE_PER_SEC)
        }
    }

    private fun refillLocked() {
        val now = TimeSource.Monotonic.markNow()
        val elapsedSec = (now - lastRefill).inWholeMilliseconds / 1000.0
        if (elapsedSec <= 0.0) return
        tokens = (tokens + elapsedSec * ratePerSec).coerceAtMost(TMDB_BURST)
        lastRefill = now
    }
}

@Serializable
data class TmdbSearchResponse(
    val results: List<TmdbSearchResult> = emptyList(),
)

@Serializable
data class TmdbSearchResult(
    val id: Int,
    val title: String = "",
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("original_language") val originalLanguage: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    val overview: String = "",
)

@Serializable
data class TmdbMovieDetails(
    val id: Int,
    val title: String,
    @SerialName("original_title") val originalTitle: String = "",
    @SerialName("original_language") val originalLanguage: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String = "",
    @SerialName("release_date") val releaseDate: String = "",
    val runtime: Int? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("production_companies") val productionCompanies: List<TmdbCompany> = emptyList(),
    @SerialName("production_countries") val productionCountries: List<TmdbCountry> = emptyList(),   // R325
)

/** R325 — `production_countries[]` on a film's details. */
@Serializable
data class TmdbCountry(@SerialName("iso_3166_1") val iso: String = "", val name: String = "")

/** R325 — `created_by[]` on a series' details. */
@Serializable
data class TmdbCreator(val id: Int = 0, val name: String = "")

/** DEB-8694 — TMDB's `/person/{id}`; the dates and the biography come back as `""` or null when TMDB has none. */
@Serializable
data class TmdbPerson(
    val id: Int,
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val biography: String? = null,
    val birthday: String? = null,
    val deathday: String? = null,
    @SerialName("place_of_birth") val placeOfBirth: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
)

@Serializable
data class TmdbGenre(val id: Int, val name: String)

/** Phase 271 (FR-271-2) — one entry of `/genre/{movie,tv}/list`. `name` is null where TMDB has no
 *  translation in the requested language (every Faroese genre, measured 2026-09-26). */
@Serializable
data class TmdbGenreListItem(val id: Int, val name: String? = null)

@Serializable
data class TmdbGenreListResponse(val genres: List<TmdbGenreListItem> = emptyList())

@Serializable
data class TmdbCompany(
    val id: Int,
    val name: String,
    @SerialName("logo_path") val logoPath: String? = null,
)

@Serializable
data class TmdbCompanySearchResponse(
    val results: List<TmdbCompany> = emptyList(),
)

@Serializable
data class TmdbTvSearchResponse(
    val results: List<TmdbTvSearchResult> = emptyList(),
)

@Serializable
data class TmdbTvSearchResult(
    val id: Int,
    val name: String = "",
    @SerialName("first_air_date") val firstAirDate: String = "",
)

@Serializable
data class TmdbTvDetails(
    val id: Int,
    val name: String = "",
    @SerialName("original_name") val originalName: String = "",
    @SerialName("original_language") val originalLanguage: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String = "",
    @SerialName("first_air_date") val firstAirDate: String = "",
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val genres: List<TmdbGenre> = emptyList(),
    val networks: List<TmdbNetwork> = emptyList(),
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),   // R325
    @SerialName("created_by") val createdBy: List<TmdbCreator> = emptyList(),       // R325
    // DEB-2476 (FR-4.2) — Auto-fetch's numbering check reads each season's episode list.
    val seasons: List<TmdbSeasonRef> = emptyList(),
    // DEB-8046 (DEB-8045, FR-4.2) — Auto-fetch's listing floor asks whether the series is still airing; read-only, so no wire change.
    val status: String = "",
    @SerialName("in_production") val inProduction: Boolean = false,
    @SerialName("next_episode_to_air") val nextEpisodeToAir: kotlinx.serialization.json.JsonElement? = null,
)

@Serializable
data class TmdbSeasonRef(@SerialName("season_number") val seasonNumber: Int = 0)

@Serializable
data class TmdbSeasonEpisode(
    val id: Int = 0,
    val name: String = "",
    @SerialName("episode_number") val episodeNumber: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("air_date") val airDate: String? = null,
    /** DEB-2479 — TMDB's season endpoint answers each episode's overview; mapped numbering shows it to the model. */
    val overview: String = "",
)

@Serializable
data class TmdbSeasonDetails(val episodes: List<TmdbSeasonEpisode> = emptyList())

@Serializable
data class TmdbCastMember(
    val id: Int,
    val name: String = "",
    val character: String = "",
    val order: Int = 0,
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
data class TmdbCrewMember(
    val id: Int,
    val name: String = "",
    val job: String = "",
    val department: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
data class TmdbCreditsResponse(
    val cast: List<TmdbCastMember> = emptyList(),
    val crew: List<TmdbCrewMember> = emptyList(),
)

@Serializable
data class TmdbPersonSearchResult(
    val id: Int,
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String = "",
)

@Serializable
data class TmdbPersonSearchResponse(
    val results: List<TmdbPersonSearchResult> = emptyList(),
)

@Serializable
data class TmdbNetwork(
    val id: Int,
    val name: String,
    @SerialName("logo_path") val logoPath: String? = null,
)

@Serializable
data class TmdbTranslationsResponse(
    val translations: List<TmdbTranslation> = emptyList(),
)

/**
 * Localized details together with the priority language that actually produced them — the entry from
 * the caller's priority list whose translation had content (e.g. "en"), or null when no translation
 * matched and TMDB's default/original details were used. Callers record this as resolvedLanguage so
 * the stored language reflects what metadata was really fetched in, not a guess.
 */
data class Localized<T>(val details: T, val language: String?)

@Serializable
data class TmdbTranslation(
    @SerialName("iso_639_1") val languageCode: String = "",
    @SerialName("iso_3166_1") val region: String = "",
    // Phase 184 — the language's own display names, straight from TMDB (not the title/overview content
    // in `data`): `name` is the language's name IN that language (e.g. "Français" for fr), `englishName`
    // is its English name (e.g. "French"). Used by the metadata-language picker's coverage list.
    @SerialName("english_name") val englishName: String = "",
    val name: String = "",
    val data: TmdbTranslationData = TmdbTranslationData(),
)

@Serializable
data class TmdbTranslationData(
    val overview: String = "",
    val title: String = "",
    val name: String = "",
)

/** Phase 184 (FR-184-4) — one row of the metadata-language picker's coverage list. [code] is ISO-639-1;
 *  [englishName]/[nativeName] are null only when TMDB's translations response happened to omit them
 *  (rare — the picker falls back to the bare code). */
@Serializable
data class TmdbLanguageCoverage(
    val code: String,
    val englishName: String? = null,
    val nativeName: String? = null,
    val hasTitle: Boolean = false,
    val hasOverview: Boolean = false,
    val posterCount: Int = 0,
)

@Serializable
data class TmdbEpisodeDetails(
    val id: Int,
    val name: String = "",
    val overview: String = "",
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    @SerialName("still_path") val stillPath: String? = null,
    val runtime: Int? = null,
    // R148: episode first-air date (ISO yyyy-MM-dd) — already returned by TMDB's episode endpoint.
    @SerialName("air_date") val airDate: String? = null,
)

// --- Phase 47: TMDB images API (candidate galleries) ---
@Serializable
data class TmdbImagesResponse(
    val posters: List<TmdbImage> = emptyList(),
    val backdrops: List<TmdbImage> = emptyList(),
    val logos: List<TmdbImage> = emptyList(),
    val stills: List<TmdbImage> = emptyList(),
)

@Serializable
data class TmdbImage(
    @SerialName("file_path") val filePath: String,
    @SerialName("iso_639_1") val languageCode: String? = null, // null = textless / no-language
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    val width: Int = 0,
    val height: Int = 0,
)

// --- Phase 76: aggregate_credits for TV series (returns total_episode_count per actor) ---
@Serializable
data class TmdbAggregateRole(
    val character: String = "",
    @SerialName("episode_count") val episodeCount: Int = 0,
)

@Serializable
data class TmdbAggregateCastMember(
    val id: Int,
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val order: Int = 0,
    @SerialName("total_episode_count") val totalEpisodeCount: Int = 0,
    val roles: List<TmdbAggregateRole> = emptyList(),
)

@Serializable
data class TmdbAggregateJob(
    val job: String = "",
    @SerialName("episode_count") val episodeCount: Int = 0,
)

@Serializable
data class TmdbAggregateCrewMember(
    val id: Int,
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val department: String = "",
    val jobs: List<TmdbAggregateJob> = emptyList(),
    @SerialName("total_episode_count") val totalEpisodeCount: Int = 0,
)

@Serializable
data class TmdbAggregateCreditsResponse(
    val cast: List<TmdbAggregateCastMember> = emptyList(),
    val crew: List<TmdbAggregateCrewMember> = emptyList(),
)

// --- Phase 76: per-episode credits (guest stars + crew from episode endpoint) ---
@Serializable
data class TmdbEpisodeCastMember(
    val id: Int,
    val name: String = "",
    val character: String = "",
    val order: Int = 0,
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
data class TmdbEpisodeCreditsResponse(
    @SerialName("guest_stars") val guestStars: List<TmdbEpisodeCastMember> = emptyList(),
    val crew: List<TmdbCrewMember> = emptyList(),
)

// --- Keywords (used as the non-JS tag source on TMDB re-pull). Movie and TV use different
// field names for the same shape: movies nest under `keywords`, TV under `results`. ---
@Serializable
data class TmdbKeyword(val id: Int, val name: String)

@Serializable
data class TmdbMovieKeywordsResponse(val keywords: List<TmdbKeyword> = emptyList())

@Serializable
data class TmdbTvKeywordsResponse(val results: List<TmdbKeyword> = emptyList())

/** Phase 269 (FR-269-3) — the recommendation signals, from one details request with
 *  `append_to_response=keywords,recommendations` (no language: none of it depends on one). A film's
 *  keywords arrive as `keywords.keywords`, a series' as `keywords.results`. */
@Serializable
data class TmdbSignalsResponse(
    @SerialName("vote_count") val voteCount: Int? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("belongs_to_collection") val collection: TmdbCollectionRef? = null,
    val keywords: TmdbKeywordsBlock? = null,
    val recommendations: TmdbRecommendationPage? = null,
)

@Serializable
data class TmdbCollectionRef(val id: Int, val name: String = "")

@Serializable
data class TmdbKeywordsBlock(val keywords: List<TmdbKeyword> = emptyList(), val results: List<TmdbKeyword> = emptyList())

@Serializable
data class TmdbRecommendationPage(
    val results: List<TmdbIdOnly> = emptyList(),
    @SerialName("total_pages") val totalPages: Int = 0,
)

@Serializable
data class TmdbIdOnly(val id: Int)

/** Phase 269 — what [TmdbClient.getRecommendationSignals] returns. */
data class TmdbSignals(
    val keywords: List<TmdbKeyword>,
    val recommendations: List<Int>,
    val collectionId: Int?,
    val collectionName: String?,
    val voteCount: Int?,
    val voteAverage: Double?,
)

@Serializable
data class TmdbExternalIds(
    @SerialName("tvdb_id") val tvdbId: Int? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
)

// --- R167: /find/{external_id} (tvdb -> tmdb resolution for not-held Upcoming series) ---
@Serializable
data class TmdbFindResult(val id: Int)

@Serializable
data class TmdbFindResponse(
    @SerialName("tv_results") val tvResults: List<TmdbFindResult> = emptyList(),
)

// --- Phase 130: /videos (trailer ingest) ---
@Serializable
data class TmdbVideosResponse(val results: List<TmdbVideo> = emptyList())

@Serializable
data class TmdbVideo(
    val site: String = "",
    val key: String = "",
    val name: String = "",
    val type: String = "",
    val official: Boolean = false,
    @SerialName("iso_639_1") val language: String = "",
    @SerialName("published_at") val publishedAt: String = "",
)

@Serializable
data class VimeoOembedResponse(
    @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
)

// --- Phase 106: age-rating certifications. Movies: /release_dates (per-country, several release
// `type`s can carry different certification strings — theatrical types preferred). TV: /content_ratings
// (flat, one rating per country, no type/date — TMDB has no episode-level ratings). ---
@Serializable
data class TmdbReleaseDateEntry(
    val certification: String = "",
    val type: Int = 0,
)

@Serializable
data class TmdbReleaseDatesCountry(
    @SerialName("iso_3166_1") val country: String,
    @SerialName("release_dates") val releaseDates: List<TmdbReleaseDateEntry> = emptyList(),
)

@Serializable
data class TmdbReleaseDatesResponse(val results: List<TmdbReleaseDatesCountry> = emptyList())

@Serializable
data class TmdbContentRatingEntry(
    @SerialName("iso_3166_1") val country: String,
    val rating: String = "",
)

@Serializable
data class TmdbContentRatingsResponse(val results: List<TmdbContentRatingEntry> = emptyList())

/** Phase 269 (FR-269-3) — TMDB recommendation pages kept per title (20 each; owner: "the more the better"). */
const val RECOMMENDATION_PAGES = 3

/** DEB-1681 — the ISO 639-1 two-letter form of a language tag (`pt-BR` → `pt`), or null when it has none. */
internal fun imageLanguageCode(tag: String?): String? =
    tag?.trim()?.substringBefore('-')?.substringBefore('_')?.lowercase()
        ?.takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }

/** DEB-1681 — the language an item's TMDB images are scoped to: `metadataLanguage ?: resolvedLanguage`. */
fun imageLanguageFor(metadataLanguage: String?, resolvedLanguage: String?): String? =
    imageLanguageCode(metadataLanguage) ?: imageLanguageCode(resolvedLanguage)

class TmdbClient(
    private val configStore: ConfigStore,
    private val baseUrl: String = "https://api.themoviedb.org/3",
) {
    // Phase 129 (FR-OPS1 §B.1) — shared client, one idle connection pool for all outbound callers.
    private val http = OutboundHttp.client

    /** Phase 183 (FR-183-6) — read by `GET /api/health` for the Activity page's pacing card. Plain
     *  spin-locked reads, cheap enough for a probe endpoint hit every few seconds. */
    fun pacingStats(): TmdbPacingStats = TmdbPacingStats(
        ratePerSec = rateLimiter.currentRate(),
        ceilingPerSec = TMDB_MAX_RATE_PER_SEC,
        floorPerSec = TMDB_MIN_RATE_PER_SEC,
        rateLimitedLastMinute = rateLimiter.rateLimitedLastMinute(),
    )

    // Phase 182 (FR-182-2): plain mutableMapOf, hit from hundreds of concurrent per-episode coroutines
    // across the real 4-thread scan pool with NO synchronization — the same unsynchronized-shared-
    // mutable-state shape MediaStore's caches had, and hotter here (a per-episode call site, not a
    // per-item one). Guarded by [cacheLock], a SpinLock so it works from both suspend call sites here.
    private val detailsCache = mutableMapOf<Int, TmdbMovieDetails>()

    // Bug fix: getRegionedLanguageTags returns series-level data (the show's /translations) but used
    // to be re-fetched from scratch for every episode that missed its primary language — for a
    // 300-episode series that's up to 300 redundant identical requests in one pull_tmdb run. Cached
    // per (tmdbId, isMovie), same idiom as [detailsCache].
    private val regionTagsCache = mutableMapOf<Pair<Int, Boolean>, Map<String, String>>()

    private val cacheLock = SpinLock()

    // Phase 183 (FR-183-1) — one bucket per TmdbClient instance (one TMDB host), acquired before every
    // outbound call below, in addition to (not instead of) OutboundHttp's concurrency permit.
    private val rateLimiter = TmdbRateLimiter()

    private fun apiKey(): String = configStore.current.apiKeys.tmdbV3Key

    /**
     * Bug fix: every one of the ~18 call sites below used to handle a 429 itself, via
     * `if (status == TooManyRequests) { delay(3000); return theSameFunction(sameArgs) }` — an
     * unbounded, silent, per-call-site recursive retry. A library with even a handful of
     * long-running TV series (300+ episodes each is common for reality shows/sitcoms) makes a
     * `pull_tmdb` "scope=all" run issue thousands of sequential episode-detail requests; once TMDB
     * starts rate-limiting under that volume, dozens of in-flight coroutines can end up retrying
     * this way *indefinitely* in lockstep, with zero log trace (the retry was silent) — from the
     * outside this looked exactly like the whole backend hanging. Centralizing the retry here (a)
     * caps it at [MAX_429_RETRIES] instead of forever, and (b) finally logs every occurrence, so a
     * future incident shows "TMDB rate-limited" in the activity log instead of just going quiet.
     *
     * Phase 183 (FR-183-1/FR-183-2) — three further fixes to the SAME bug, evidenced live by a supplied
     * log where 18 requests all hit 429 within one second, all retrying at an identical flat 3s delay
     * (converging, not scattering): (a) [rateLimiter] paces the request RATE, not just concurrency — the
     * actual mechanism the flat-3s retry alone could never fix, since every retry just re-entered the
     * same burst; (b) the retry honours the response's own `Retry-After` header when TMDB sends one,
     * falling back to exponential backoff (not flat) otherwise; (c) every wait carries FULL JITTER
     * (`Random.nextLong`), which is the direct fix for "18 requests retrying at the exact same instant."
     * Exhaustion now THROWS [TmdbRateLimitExhaustedException] instead of returning the raw error
     * response — see that class's own doc for why silently returning it was a real data-loss bug.
     */
    private suspend fun httpGet(url: String, block: HttpRequestBuilder.() -> Unit = {}): HttpResponse {
        var attempt = 0
        while (true) {
            rateLimiter.acquire()
            val response = OutboundHttp.withPermit { http.get(url, block) }
            if (response.status != HttpStatusCode.TooManyRequests) {
                rateLimiter.onSuccess()
                return response
            }
            rateLimiter.onRateLimited()
            attempt++
            if (attempt > MAX_429_RETRIES) {
                Logger.warn("TMDB rate-limited (429) $attempt times, giving up: $url", "tmdb")
                // Phase 183 (FR-183-5) — recorded even though every existing caller is about to swallow
                // the exception below via runCatching{}.getOrNull(); see TmdbExhaustionTracker's own doc.
                kotlin.coroutines.coroutineContext[TmdbExhaustionTracker.Key]?.mark()
                throw TmdbRateLimitExhaustedException(url, attempt)
            }
            val retryAfterMs = response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()?.times(1000L)
            val backoffMs = retryAfterMs
                ?: (RETRY_BASE_BACKOFF_MS * (1L shl (attempt - 1))).coerceAtMost(RETRY_MAX_BACKOFF_MS)
            // Full jitter (not "backoff ± a bit"): a wait uniformly random in [0, backoffMs) — the
            // specific fix for a batch that got 429'd together retrying together, which the log evidence
            // (18 identical timestamps) showed the old flat delay(3000) produced every time.
            val jitteredMs = Random.nextLong(backoffMs.coerceAtLeast(1L))
            Logger.warn(
                "TMDB rate-limited (429), retrying in ${jitteredMs}ms (attempt $attempt/$MAX_429_RETRIES, " +
                    "rate now ${rateLimiter.currentRate()}/s): $url",
                "tmdb",
            )
            delay(jitteredMs)
        }
    }

    suspend fun searchMovie(title: String, year: Int?): TmdbSearchResult? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/search/movie") {
                parameter("api_key", key)
                parameter("query", title)
                if (year != null) parameter("year", year)
            }
            response.body<TmdbSearchResponse>().results.firstOrNull()
        }
        if (result.isFailure) Logger.warn("TMDB search failed for '$title': ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    suspend fun getMovieDetails(tmdbId: Int, language: String? = null): TmdbMovieDetails? {
        if (language == null) cacheLock.withLock { detailsCache[tmdbId] }?.let { return it }
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/movie/$tmdbId") {
                parameter("api_key", key)
                if (!language.isNullOrBlank()) parameter("language", language)
            }
            val details = response.body<TmdbMovieDetails>()
            if (language == null) cacheLock.withLock { detailsCache[tmdbId] = details }
            GenreCatalog.observeIds(GenreCatalog.KIND_MOVIE, details.genres.map { it.id })  // Phase 271
            details
        }
        if (result.isFailure) Logger.warn("TMDB details failed for id=$tmdbId lang=$language: ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    /** DEB-8694 (DEB-8652 FR-3) — a person in [language]; null when TMDB fails, has no such person, or no key is set. Never cached here. */
    suspend fun getPerson(tmdbId: Int, language: String?): TmdbPerson? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/person/$tmdbId") {
                parameter("api_key", key)
                if (!language.isNullOrBlank()) parameter("language", language)
            }
            if (!response.status.isSuccess()) error("HTTP ${response.status.value}")
            response.body<TmdbPerson>()
        }
        if (result.isFailure) Logger.warn("TMDB person failed for id=$tmdbId lang=$language: ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    // Try each language in priority order; use the first that has a non-empty overview OR (for
    // the regional retry) a non-empty title. When a bare two-letter code yields an empty overview,
    // retry with the region-qualified tag from /translations (e.g. en → en-US, fo → fo-FO) so a
    // movie translated only under a regional variant is still found. The regional result is accepted
    // even with a blank overview as long as a localized title is present — some minority-language
    // translations supply only a title; the overview stays blank in the NFO rather than falling back
    // to English.
    //
    // [acceptTitleOnly]: when true, the FIRST language in the priority list is also accepted when it
    // returns a non-blank title even with a blank overview. Pass true when the caller has an explicit
    // user-chosen language override — the user chose that language knowing an overview might not exist.
    suspend fun getMovieDetailsLocalized(
        tmdbId: Int,
        languages: List<String>,
        acceptTitleOnly: Boolean = false,
    ): Localized<TmdbMovieDetails>? {
        var regionTags: Map<String, String>? = null
        for ((idx, lang) in languages.withIndex()) {
            val d = getMovieDetails(tmdbId, lang)
            val accepted = d != null && (d.overview.isNotBlank() ||
                (acceptTitleOnly && idx == 0 && d.title.isNotBlank()))
            if (d != null && accepted) return Localized(d, lang)
            if (regionTags == null) regionTags = getRegionedLanguageTags(tmdbId, isMovie = true)
            val regional = regionTags[lang.lowercase()]
            if (regional != null && !regional.equals(lang, ignoreCase = true)) {
                val dr = getMovieDetails(tmdbId, regional)
                if (dr != null && (dr.overview.isNotBlank() || dr.title.isNotBlank())) return Localized(dr, lang)
            }
        }
        return getMovieDetails(tmdbId)?.let { Localized(it, null) }
    }

    /**
     * Phase 271 (FR-271-2) — TMDB's genre list for [kind] (`movie` or `tv`) in [language]: every genre id
     * with its name in that language. Null on any failure, so a refresh never records a half answer.
     */
    suspend fun getGenreList(kind: String, language: String): List<TmdbGenreListItem>? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/genre/$kind/list") {
                parameter("api_key", key)
                parameter("language", language)
            }
            if (response.status != HttpStatusCode.OK) return null
            response.body<TmdbGenreListResponse>().genres
        }
        if (result.isFailure) Logger.warn("TMDB genre list failed kind=$kind lang=$language: ${result.exceptionOrNull()?.message}", "tmdb")
        return result.getOrNull()
    }

    suspend fun searchTv(title: String, year: Int?): TmdbTvSearchResult? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/search/tv") {
                parameter("api_key", key)
                parameter("query", title)
                if (year != null) parameter("first_air_date_year", year)
            }
            response.body<TmdbTvSearchResponse>().results.firstOrNull()
        }
        if (result.isFailure) Logger.warn("TMDB TV search failed for '$title': ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    suspend fun getTvDetails(tmdbId: Int, language: String? = null): TmdbTvDetails? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/tv/$tmdbId") {
                parameter("api_key", key)
                if (!language.isNullOrBlank()) parameter("language", language)
            }
            response.body<TmdbTvDetails>().also { d ->
                GenreCatalog.observeIds(GenreCatalog.KIND_TV, d.genres.map { it.id })  // Phase 271
            }
        }
        if (result.isFailure) Logger.warn("TMDB TV details failed for id=$tmdbId lang=$language: ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    /** Phase 76 — fetch all useful external ids (IMDb, TheTVDB) for a movie or TV series. */
    suspend fun getExternalIds(tmdbId: Int, isMovie: Boolean): TmdbExternalIds? {
        val key = apiKey(); if (key.isBlank()) return null
        val path = if (isMovie) "movie/$tmdbId/external_ids" else "tv/$tmdbId/external_ids"
        return runCatching {
            val response = httpGet("$baseUrl/$path") { parameter("api_key", key) }
            if (response.status != HttpStatusCode.OK) return null
            response.body<TmdbExternalIds>()
        }.getOrNull()
    }

    /** Phase 56 — bridge a TMDB tv id to its TheTVDB id (Sonarr is keyed by tvdbId, not tmdbId). */
    suspend fun getTvTvdbId(tmdbId: Int): Int? = getExternalIds(tmdbId, isMovie = false)?.tvdbId

    /** R167 — the reverse of [getTvTvdbId]: resolve a TheTVDB id (Sonarr calendar) to its TMDB id,
     *  via TMDB's `/find` endpoint, so a not-held series can still get a live TMDB enrichment. */
    suspend fun findTvByTvdbId(tvdbId: Int): Int? {
        val key = apiKey(); if (key.isBlank()) return null
        return runCatching {
            val response = httpGet("$baseUrl/find/$tvdbId") {
                parameter("api_key", key)
                parameter("external_source", "tvdb_id")
            }
            if (response.status != HttpStatusCode.OK) return null
            response.body<TmdbFindResponse>().tvResults.firstOrNull()?.id
        }.getOrNull()
    }

    /** R63 — top-5 cast members for a movie (by `order`). Returns emptyList on any failure. */
    suspend fun getMovieCredits(tmdbId: Int): List<TmdbCastMember> {
        val key = apiKey(); if (key.isBlank()) return emptyList()
        return runCatching {
            val r = httpGet("$baseUrl/movie/$tmdbId/credits") { parameter("api_key", key) }
            if (r.status != HttpStatusCode.OK) return emptyList()
            r.body<TmdbCreditsResponse>().cast.sortedBy { it.order }.take(5)
        }.getOrElse { Logger.warn("TMDB movie credits failed tmdbId=$tmdbId: ${it.message}"); emptyList() }
    }

    /** R63 — top-5 cast members for a TV series (by `order`). Returns emptyList on any failure. */
    suspend fun getTvCredits(tmdbId: Int): List<TmdbCastMember> {
        val key = apiKey(); if (key.isBlank()) return emptyList()
        return runCatching {
            val r = httpGet("$baseUrl/tv/$tmdbId/credits") { parameter("api_key", key) }
            if (r.status != HttpStatusCode.OK) return emptyList()
            r.body<TmdbCreditsResponse>().cast.sortedBy { it.order }.take(5)
        }.getOrElse { Logger.warn("TMDB tv credits failed tmdbId=$tmdbId: ${it.message}"); emptyList() }
    }

    /** Phase 75 — full cast + crew for a movie. */
    suspend fun getMovieFullCredits(tmdbId: Int): TmdbCreditsResponse {
        val key = apiKey(); if (key.isBlank()) return TmdbCreditsResponse()
        return runCatching {
            val r = httpGet("$baseUrl/movie/$tmdbId/credits") { parameter("api_key", key) }
            if (r.status != HttpStatusCode.OK) return TmdbCreditsResponse()
            r.body<TmdbCreditsResponse>()
        }.getOrElse { Logger.warn("TMDB movie full credits failed tmdbId=$tmdbId: ${it.message}"); TmdbCreditsResponse() }
    }

    /** Phase 76 — aggregate_credits for a TV series (includes total_episode_count per cast member). */
    suspend fun getTvAggregateCredits(tmdbId: Int): TmdbAggregateCreditsResponse {
        val key = apiKey(); if (key.isBlank()) return TmdbAggregateCreditsResponse()
        return runCatching {
            val r = httpGet("$baseUrl/tv/$tmdbId/aggregate_credits") { parameter("api_key", key) }
            if (r.status != HttpStatusCode.OK) return TmdbAggregateCreditsResponse()
            r.body<TmdbAggregateCreditsResponse>()
        }.getOrElse { Logger.warn("TMDB aggregate_credits failed tmdbId=$tmdbId: ${it.message}"); TmdbAggregateCreditsResponse() }
    }

    /**
     * Phase 80 — per-season aggregate_credits. Each cast member's `totalEpisodeCount` here is the
     * count of episodes they appear in **within this season** (TMDB scopes it to the season).
     * A cast member absent from the season is simply not in the response.
     */
    suspend fun getTvSeasonAggregateCredits(seriesId: Int, season: Int): TmdbAggregateCreditsResponse {
        val key = apiKey(); if (key.isBlank()) return TmdbAggregateCreditsResponse()
        return runCatching {
            val r = httpGet("$baseUrl/tv/$seriesId/season/$season/aggregate_credits") { parameter("api_key", key) }
            if (r.status != HttpStatusCode.OK) return TmdbAggregateCreditsResponse()
            r.body<TmdbAggregateCreditsResponse>()
        }.getOrElse { Logger.warn("TMDB season aggregate_credits failed s$season series=$seriesId: ${it.message}"); TmdbAggregateCreditsResponse() }
    }

    /** Phase 76 — per-episode credits (guest stars + crew). */
    suspend fun getEpisodeCredits(seriesId: Int, season: Int, episode: Int): TmdbEpisodeCreditsResponse {
        val key = apiKey(); if (key.isBlank()) return TmdbEpisodeCreditsResponse()
        return runCatching {
            val r = httpGet("$baseUrl/tv/$seriesId/season/$season/episode/$episode/credits") { parameter("api_key", key) }
            if (r.status != HttpStatusCode.OK) return TmdbEpisodeCreditsResponse()
            r.body<TmdbEpisodeCreditsResponse>()
        }.getOrElse { Logger.warn("TMDB episode credits failed s${season}e${episode} series=$seriesId: ${it.message}"); TmdbEpisodeCreditsResponse() }
    }

    /** Phase 75 — search TMDB for people by name. */
    suspend fun searchPeople(query: String): List<TmdbPersonSearchResult> {
        val key = apiKey(); if (key.isBlank()) return emptyList()
        return runCatching {
            val r = httpGet("$baseUrl/search/person") {
                parameter("api_key", key)
                parameter("query", query)
            }
            if (r.status != HttpStatusCode.OK) return emptyList()
            r.body<TmdbPersonSearchResponse>().results.take(10)
        }.getOrElse { Logger.warn("TMDB person search failed '$query': ${it.message}"); emptyList() }
    }

    suspend fun getTvDetailsLocalized(
        tmdbId: Int,
        languages: List<String>,
        acceptTitleOnly: Boolean = false,
    ): Localized<TmdbTvDetails>? {
        var regionTags: Map<String, String>? = null
        for ((idx, lang) in languages.withIndex()) {
            val d = getTvDetails(tmdbId, lang)
            // When acceptTitleOnly is set, the first language (the explicit user override) is
            // accepted even with a blank overview — a Faroese show may have no contributed
            // Faroese overview on TMDB; the overview stays null and the UI shows a warning.
            val accepted = d != null && (d.overview.isNotBlank() ||
                (acceptTitleOnly && idx == 0 && d.name.isNotBlank()))
            if (d != null && accepted) return Localized(d, lang)
            if (regionTags == null) regionTags = getRegionedLanguageTags(tmdbId, isMovie = false)
            val regional = regionTags[lang.lowercase()]
            if (regional != null && !regional.equals(lang, ignoreCase = true)) {
                val dr = getTvDetails(tmdbId, regional)
                // Accept regional result even with a blank overview if it has a localized title —
                // minority-language translations (e.g. fo-FO) often supply only the name/title.
                if (dr != null && (dr.overview.isNotBlank() || dr.name.isNotBlank())) return Localized(dr, lang)
            }
        }
        return getTvDetails(tmdbId)?.let { Localized(it, null) }
    }

    suspend fun getTranslationLanguages(tmdbId: Int, isMovie: Boolean): List<String> {
        val key = apiKey()
        if (key.isBlank()) return emptyList()
        // Fetch translations and details in parallel (coroutines run sequentially here but both are fast).
        // Details give us original_language — for original-language shows (e.g. a Faroese series) TMDB
        // does not list the original language as a "translation", so it would never appear in the
        // translations list; we must add it explicitly.
        val originalLang: String? = runCatching {
            if (isMovie) getMovieDetails(tmdbId)?.originalLanguage
            else getTvDetails(tmdbId)?.originalLanguage
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val path = if (isMovie) "movie/$tmdbId/translations" else "tv/$tmdbId/translations"
        val fromTranslations = runCatching {
            val response = httpGet("$baseUrl/$path") {
                parameter("api_key", key)
            }
            response.body<TmdbTranslationsResponse>().translations
                // Include a language when TMDB has ANY localized content (name/title or overview).
                // Some minority languages (e.g. fo-FO) only have a translated title with no overview;
                // excluding those left Faroese out of the picker entirely.
                .filter { t ->
                    t.languageCode.isNotBlank() &&
                        (t.data.overview.isNotBlank() || t.data.name.isNotBlank() || t.data.title.isNotBlank())
                }
                .map { it.languageCode }
        }.getOrElse { emptyList() }

        if (fromTranslations.isEmpty() && originalLang == null) {
            Logger.warn("TMDB translations empty for tmdbId=$tmdbId", "tmdb")
        }
        // original_language is always fetchable (TMDB returns it natively) — prepend it so the
        // resolver prefers the original over contributed translations when both are available.
        return (listOfNotNull(originalLang) + fromTranslations).distinct()
    }

    /**
     * Phase 184 (FR-184-4) — the picker's coverage list: every language TMDB actually holds something
     * for, each with enough to judge it (title? overview? how many posters?) rather than just the bare
     * code [getTranslationLanguages] returns. Two calls, same shape [getTranslationLanguages] already
     * makes (`/translations` + the original-language backfill) plus the images call the Artwork tab
     * already fetches for per-language poster counts — no third TMDB endpoint invented for this.
     */
    suspend fun getTranslationCoverage(tmdbId: Int, isMovie: Boolean, language: String? = null): List<TmdbLanguageCoverage> {
        val key = apiKey()
        if (key.isBlank()) return emptyList()
        val originalLang: String? = runCatching {
            if (isMovie) getMovieDetails(tmdbId)?.originalLanguage else getTvDetails(tmdbId)?.originalLanguage
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val path = if (isMovie) "movie/$tmdbId/translations" else "tv/$tmdbId/translations"
        val translations = runCatching {
            httpGet("$baseUrl/$path") { parameter("api_key", key) }
                .body<TmdbTranslationsResponse>().translations.filter { it.languageCode.isNotBlank() }
        }.getOrElse { emptyList() }

        // DEB-1681: scoped to the original language and the item's own, so a count survives an empty
        // unfiltered answer.
        val images = getTitleImages(if (isMovie) "movie/$tmdbId" else "tv/$tmdbId", listOfNotNull(originalLang, language))
        val posterCounts = images?.posters.orEmpty()
            .mapNotNull { it.languageCode }
            .groupingBy { it }.eachCount()

        val byCode = LinkedHashMap<String, TmdbLanguageCoverage>()
        // Original language first (may have no `translations` entry of its own — TMDB doesn't list it
        // as a translation of itself — but it's always a real, selectable language for the title).
        originalLang?.let { code ->
            byCode[code] = TmdbLanguageCoverage(code = code, posterCount = posterCounts[code] ?: 0)
        }
        for (t in translations) {
            val code = t.languageCode
            val hasTitle = t.data.title.isNotBlank() || t.data.name.isNotBlank()
            val hasOverview = t.data.overview.isNotBlank()
            if (!hasTitle && !hasOverview && code != originalLang) continue  // matches getTranslationLanguages' own filter
            val existing = byCode[code]
            byCode[code] = TmdbLanguageCoverage(
                code = code,
                englishName = t.englishName.takeIf { it.isNotBlank() } ?: existing?.englishName,
                nativeName = t.name.takeIf { it.isNotBlank() } ?: existing?.nativeName,
                hasTitle = hasTitle || existing?.hasTitle == true,
                hasOverview = hasOverview || existing?.hasOverview == true,
                posterCount = posterCounts[code] ?: existing?.posterCount ?: 0,
            )
        }
        return byCode.values.toList()
    }

    /** Returns a map of language code → localized title for all available languages. */
    suspend fun getTranslatedTitles(tmdbId: Int, isMovie: Boolean): Map<String, String> {
        val key = apiKey()
        if (key.isBlank()) return emptyMap()
        val path = if (isMovie) "movie/$tmdbId/translations" else "tv/$tmdbId/translations"
        val result = runCatching {
            val response = httpGet("$baseUrl/$path") {
                parameter("api_key", key)
            }
            response.body<TmdbTranslationsResponse>().translations
                .filter { it.languageCode.isNotBlank() }
                .mapNotNull { t ->
                    val localTitle = if (isMovie) t.data.title else t.data.name
                    if (localTitle.isNotBlank()) t.languageCode to localTitle else null
                }
                .toMap()
        }
        if (result.isFailure) Logger.warn("TMDB translated titles failed tmdbId=$tmdbId: ${result.exceptionOrNull()?.message}")
        return result.getOrElse { emptyMap() }
    }

    /**
     * Region-qualified language tags for every translation that actually carries an overview, keyed
     * by the lowercased ISO 639-1 code — e.g. {"en" -> "en-US", "pt" -> "pt-BR"}. TMDB's details
     * endpoint can return an empty overview for a bare two-letter `language` when the only translation
     * is a regional variant (e.g. en-US, not plain en); callers retry the details fetch with this
     * region-qualified tag. First translation (with an overview) wins per language.
     */
    suspend fun getRegionedLanguageTags(tmdbId: Int, isMovie: Boolean): Map<String, String> {
        val cacheKey = tmdbId to isMovie
        cacheLock.withLock { regionTagsCache[cacheKey] }?.let { return it }
        val key = apiKey()
        if (key.isBlank()) return emptyMap()
        val path = if (isMovie) "movie/$tmdbId/translations" else "tv/$tmdbId/translations"
        val result = runCatching {
            val response = httpGet("$baseUrl/$path") {
                parameter("api_key", key)
            }
            val map = LinkedHashMap<String, String>()
            for (t in response.body<TmdbTranslationsResponse>().translations) {
                val lang = t.languageCode.lowercase()
                val hasContent = t.data.overview.isNotBlank() || t.data.name.isNotBlank() || t.data.title.isNotBlank()
                if (lang.isBlank() || t.region.isBlank() || !hasContent) continue
                map.getOrPut(lang) { "$lang-${t.region.uppercase()}" }
            }
            map
        }
        if (result.isFailure) {
            Logger.warn("TMDB regioned tags failed tmdbId=$tmdbId: ${result.exceptionOrNull()?.message}")
            return emptyMap()
        }
        val tags = result.getOrThrow()
        cacheLock.withLock { regionTagsCache[cacheKey] = tags }
        return tags
    }

    suspend fun searchMovieAll(query: String, year: Int?): List<TmdbSearchResult> {
        val key = apiKey()
        if (key.isBlank()) return emptyList()
        val result = runCatching {
            val response = httpGet("$baseUrl/search/movie") {
                parameter("api_key", key)
                parameter("query", query)
                if (year != null) parameter("year", year)
            }
            response.body<TmdbSearchResponse>().results.take(10)
        }
        if (result.isFailure) Logger.warn("TMDB movie search failed for '$query': ${result.exceptionOrNull()?.message}")
        return result.getOrElse { emptyList() }
    }

    suspend fun searchTvAll(query: String, year: Int?): List<TmdbTvSearchResult> {
        val key = apiKey()
        if (key.isBlank()) return emptyList()
        val result = runCatching {
            val response = httpGet("$baseUrl/search/tv") {
                parameter("api_key", key)
                parameter("query", query)
                if (year != null) parameter("first_air_date_year", year)
            }
            response.body<TmdbTvSearchResponse>().results.take(10)
        }
        if (result.isFailure) Logger.warn("TMDB TV search failed for '$query': ${result.exceptionOrNull()?.message}")
        return result.getOrElse { emptyList() }
    }

    suspend fun searchCompany(name: String): TmdbCompany? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/search/company") {
                parameter("api_key", key)
                parameter("query", name)
            }
            response.body<TmdbCompanySearchResponse>().results.firstOrNull()
        }
        if (result.isFailure) Logger.warn("TMDB company search failed for '$name': ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    /** Phase 138 — full result list (vs. [searchCompany]'s first-match) for the admin Request-tab
     *  studio picker's live search. */
    suspend fun searchCompanies(query: String): List<TmdbCompany> {
        val key = apiKey()
        if (key.isBlank() || query.isBlank()) return emptyList()
        val result = runCatching {
            val response = httpGet("$baseUrl/search/company") {
                parameter("api_key", key)
                parameter("query", query)
            }
            response.body<TmdbCompanySearchResponse>().results.take(10)
        }
        if (result.isFailure) Logger.warn("TMDB company search failed for '$query': ${result.exceptionOrNull()?.message}")
        return result.getOrElse { emptyList() }
    }

    /** DEB-2476 (FR-4.2) — one season's episodes (number, name, air date), or null when TMDB has no such season. */
    suspend fun getSeasonDetails(seriesId: Int, season: Int): TmdbSeasonDetails? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/tv/$seriesId/season/$season") { parameter("api_key", key) }
            if (response.status.value == 404) return null
            response.body<TmdbSeasonDetails>()
        }
        if (result.isFailure) Logger.warn("TMDB season details failed for series=$seriesId s$season: ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    suspend fun getEpisodeDetails(seriesId: Int, season: Int, episode: Int, language: String? = null): TmdbEpisodeDetails? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/tv/$seriesId/season/$season/episode/$episode") {
                parameter("api_key", key)
                if (!language.isNullOrBlank()) parameter("language", language)
            }
            if (response.status.value == 404) return null
            response.body<TmdbEpisodeDetails>()
        }
        if (result.isFailure) Logger.warn("TMDB episode details failed for series=$seriesId s${season}e${episode} lang=$language: ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    /**
     * Like [getEpisodeDetails] but walks [languages] in priority order with the same regional-retry
     * logic as [getTvDetailsLocalized]: if bare `fo` returns no name/overview, look up `fo-FO` from
     * the series /translations and retry. Falls back to no-language (TMDB default) when exhausted.
     */
    suspend fun getEpisodeDetailsLocalized(
        seriesId: Int,
        season: Int,
        episode: Int,
        languages: List<String>,
    ): TmdbEpisodeDetails? {
        var regionTags: Map<String, String>? = null
        for (lang in languages) {
            val d = getEpisodeDetails(seriesId, season, episode, lang)
            if (d != null && (d.name.isNotBlank() || d.overview.isNotBlank())) return d
            if (regionTags == null) regionTags = getRegionedLanguageTags(seriesId, isMovie = false)
            val regional = regionTags[lang.lowercase()]
            if (regional != null && !regional.equals(lang, ignoreCase = true)) {
                val dr = getEpisodeDetails(seriesId, season, episode, regional)
                if (dr != null && (dr.name.isNotBlank() || dr.overview.isNotBlank())) return dr
            }
        }
        return getEpisodeDetails(seriesId, season, episode)
    }

    // --- Phase 47: image candidate galleries. No `language` param so TMDB returns every
    // available image across all languages, including textless (iso_639_1 = null). ---
    private suspend fun getImages(path: String, includeImageLanguage: String? = null): TmdbImagesResponse? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/$path/images") {
                parameter("api_key", key)
                if (includeImageLanguage != null) parameter("include_image_language", includeImageLanguage)
            }
            if (response.status.value == 404) return null
            response.body<TmdbImagesResponse>()
        }
        if (result.isFailure) Logger.warn("TMDB images failed for $path: ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    /**
     * DEB-1681 (FR-184-5, FR-192-4) — a title's image gallery: the unfiltered `/images` answer (every
     * language, so the gallery's chips stay as they were) UNIONED with a scoped one,
     * `include_image_language=<languages>,null`. TMDB's unfiltered answer is sometimes EMPTY for a small
     * title that answers every scoped request, which blinded the Artwork tab, the automatic clearlogo
     * pick and the picker's poster counts at once. Deduplicated by `file_path`, unfiltered entries first.
     * Null only when neither request produced a body.
     */
    private suspend fun getTitleImages(path: String, languages: List<String>): TmdbImagesResponse? {
        val unfiltered = getImages(path)
        val scoped = getImages(path, (languages.mapNotNull { imageLanguageCode(it) }.distinct() + "null").joinToString(","))
        if (unfiltered == null) return scoped
        if (scoped == null) return unfiltered
        return TmdbImagesResponse(
            posters = (unfiltered.posters + scoped.posters).distinctBy { it.filePath },
            backdrops = (unfiltered.backdrops + scoped.backdrops).distinctBy { it.filePath },
            logos = (unfiltered.logos + scoped.logos).distinctBy { it.filePath },
            stills = (unfiltered.stills + scoped.stills).distinctBy { it.filePath },
        )
    }

    /** The language a title's images are scoped to: the operator's choice, else the resolved one. */
    suspend fun getMovieImages(tmdbId: Int, language: String? = null): TmdbImagesResponse? =
        getTitleImages("movie/$tmdbId", listOfNotNull(language))
    suspend fun getTvImages(tmdbId: Int, language: String? = null): TmdbImagesResponse? =
        getTitleImages("tv/$tmdbId", listOfNotNull(language))

    // --- TMDB keywords → non-JS tags. Not language-localized; returns canonical names. ---
    /**
     * Phase 269 (FR-269-3) — keywords, TMDB's recommendations (pages 1–3), collection and vote count for
     * one title. Page 1 and everything else ride one details request (`append_to_response`); pages 2 and 3
     * are one request each, only when TMDB has them. This replaces the keywords request the re-pull paths
     * already made for tags, so the cost over before is the two extra pages. Null when the first request
     * fails, so a caller keeps what it had rather than storing "TMDB has none".
     */
    suspend fun getRecommendationSignals(tmdbId: Int, isMovie: Boolean): TmdbSignals? {
        val key = apiKey()
        if (key.isBlank()) return null
        val kind = if (isMovie) "movie" else "tv"
        val first = runCatching {
            val response = httpGet("$baseUrl/$kind/$tmdbId") {
                parameter("api_key", key)
                parameter("append_to_response", "keywords,recommendations")
            }
            if (response.status != HttpStatusCode.OK) return null
            response.body<TmdbSignalsResponse>()
        }.onFailure { Logger.warn("TMDB signals failed for $kind id=$tmdbId: ${it.message}", "tmdb") }.getOrNull() ?: return null
        val recs = first.recommendations?.results?.map { it.id }.orEmpty().toMutableList()
        val pages = (first.recommendations?.totalPages ?: 0).coerceAtMost(RECOMMENDATION_PAGES)
        for (page in 2..pages) {
            val more = runCatching {
                val response = httpGet("$baseUrl/$kind/$tmdbId/recommendations") {
                    parameter("api_key", key)
                    parameter("page", page)
                }
                if (response.status != HttpStatusCode.OK) null else response.body<TmdbRecommendationPage>().results.map { it.id }
            }.getOrNull() ?: break
            recs += more
        }
        val keywords = first.keywords?.let { it.keywords.ifEmpty { it.results } }.orEmpty()
        return TmdbSignals(
            keywords = keywords,
            recommendations = recs.distinct().filter { it != tmdbId },
            collectionId = first.collection?.id,
            collectionName = first.collection?.name?.takeIf { it.isNotBlank() },
            voteCount = first.voteCount,
            voteAverage = first.voteAverage,
        )
    }

    suspend fun getMovieKeywords(tmdbId: Int): List<String> {
        val key = apiKey()
        if (key.isBlank()) return emptyList()
        val result = runCatching {
            val response = httpGet("$baseUrl/movie/$tmdbId/keywords") { parameter("api_key", key) }
            if (response.status.value == 404) return emptyList()
            response.body<TmdbMovieKeywordsResponse>().keywords.map { it.name }
        }
        if (result.isFailure) Logger.warn("TMDB movie keywords failed for id=$tmdbId: ${result.exceptionOrNull()?.message}")
        return result.getOrDefault(emptyList())
    }

    suspend fun getTvKeywords(tmdbId: Int): List<String> {
        val key = apiKey()
        if (key.isBlank()) return emptyList()
        val result = runCatching {
            val response = httpGet("$baseUrl/tv/$tmdbId/keywords") { parameter("api_key", key) }
            if (response.status.value == 404) return emptyList()
            response.body<TmdbTvKeywordsResponse>().results.map { it.name }
        }
        if (result.isFailure) Logger.warn("TMDB tv keywords failed for id=$tmdbId: ${result.exceptionOrNull()?.message}")
        return result.getOrDefault(emptyList())
    }
    suspend fun getSeasonImages(seriesId: Int, season: Int): TmdbImagesResponse? =
        getImages("tv/$seriesId/season/$season")
    suspend fun getEpisodeImages(seriesId: Int, season: Int, episode: Int): TmdbImagesResponse? =
        getImages("tv/$seriesId/season/$season/episode/$episode")

    // Preference order for a movie's release `type` when several entries carry a certification for
    // the same country: theatrical (3) first, then digital/physical/limited-theatrical, TV, premiere.
    private val releaseTypePreference = listOf(3, 4, 5, 2, 6, 1)

    /** Phase 106: per-country certification map for a movie (uppercase ISO-3166-1 → code), picking the
     *  best release-type entry per country. Best-effort — empty map on any failure/missing key. */
    suspend fun getMovieCertifications(tmdbId: Int): Map<String, String> {
        val key = apiKey()
        if (key.isBlank()) return emptyMap()
        val result = runCatching {
            val response = httpGet("$baseUrl/movie/$tmdbId/release_dates") { parameter("api_key", key) }
            if (response.status.value == 404) return emptyMap()
            val map = LinkedHashMap<String, String>()
            for (c in response.body<TmdbReleaseDatesResponse>().results) {
                val byType = c.releaseDates.groupBy { it.type }
                val code = releaseTypePreference.firstNotNullOfOrNull { t ->
                    byType[t]?.firstOrNull { it.certification.isNotBlank() }?.certification
                } ?: c.releaseDates.firstOrNull { it.certification.isNotBlank() }?.certification
                if (!code.isNullOrBlank()) map[c.country.uppercase()] = code
            }
            map
        }
        if (result.isFailure) Logger.warn("TMDB movie release_dates failed for id=$tmdbId: ${result.exceptionOrNull()?.message}")
        return result.getOrDefault(emptyMap())
    }

    /** Phase 106: per-country certification map for a TV series (uppercase ISO-3166-1 → rating).
     *  Series-level only — TMDB has no episode-level ratings. Best-effort. */
    suspend fun getTvCertifications(tmdbId: Int): Map<String, String> {
        val key = apiKey()
        if (key.isBlank()) return emptyMap()
        val result = runCatching {
            val response = httpGet("$baseUrl/tv/$tmdbId/content_ratings") { parameter("api_key", key) }
            if (response.status.value == 404) return emptyMap()
            val map = LinkedHashMap<String, String>()
            for (e in response.body<TmdbContentRatingsResponse>().results) {
                if (e.rating.isNotBlank()) map[e.country.uppercase()] = e.rating
            }
            map
        }
        if (result.isFailure) Logger.warn("TMDB tv content_ratings failed for id=$tmdbId: ${result.exceptionOrNull()?.message}")
        return result.getOrDefault(emptyMap())
    }

    // --- Phase 130: one official trailer per title (YouTube/Vimeo). Deterministic selection —
    // Trailer preferred over Teaser, then official, then original-language/English, then newest.
    private fun selectTrailerVideo(videos: List<TmdbVideo>, originalLanguage: String): TmdbVideo? {
        val usable = videos.filter { it.site.equals("YouTube", ignoreCase = true) || it.site.equals("Vimeo", ignoreCase = true) }
        val byType = usable.filter { it.type == "Trailer" }.ifEmpty { usable.filter { it.type == "Teaser" } }
        if (byType.isEmpty()) return null
        return byType.sortedWith(
            compareByDescending<TmdbVideo> { it.official }
                .thenByDescending { it.language == originalLanguage }
                .thenByDescending { it.language == "en" }
                .thenByDescending { it.publishedAt }
        ).firstOrNull()
    }

    suspend fun getMovieVideos(tmdbId: Int, originalLanguage: String): TmdbVideo? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/movie/$tmdbId/videos") { parameter("api_key", key) }
            if (response.status.value == 404) return null
            selectTrailerVideo(response.body<TmdbVideosResponse>().results, originalLanguage)
        }
        if (result.isFailure) Logger.warn("TMDB movie videos failed for id=$tmdbId: ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    suspend fun getTvVideos(tmdbId: Int, originalLanguage: String): TmdbVideo? {
        val key = apiKey()
        if (key.isBlank()) return null
        val result = runCatching {
            val response = httpGet("$baseUrl/tv/$tmdbId/videos") { parameter("api_key", key) }
            if (response.status.value == 404) return null
            selectTrailerVideo(response.body<TmdbVideosResponse>().results, originalLanguage)
        }
        if (result.isFailure) Logger.warn("TMDB tv videos failed for id=$tmdbId: ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }

    /** Phase 130: Vimeo has no key-derivable thumbnail URL (unlike YouTube's `img.youtube.com/vi/{key}`),
     *  so resolve it once at ingest via Vimeo's public oEmbed endpoint. Best-effort — null on any failure,
     *  the admin card then falls back to a generic play-glyph tile. No render-time external calls. */
    suspend fun resolveVimeoThumb(videoKey: String): String? {
        val result = runCatching {
            val response = httpGet("https://vimeo.com/api/oembed.json") { parameter("url", "https://vimeo.com/$videoKey") }
            if (response.status.value != 200) return null
            response.body<VimeoOembedResponse>().thumbnailUrl
        }
        if (result.isFailure) Logger.warn("Vimeo oEmbed failed for key=$videoKey: ${result.exceptionOrNull()?.message}")
        return result.getOrNull()
    }
}
