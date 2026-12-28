package dev.jellystructure.music

import dev.jellystructure.OutboundHttp
import dev.jellystructure.ServerVersion
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.nowEpochSec
import dev.jellystructure.log.Logger
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// ─── MusicBrainz web service v2 (JSON), only the fields jellystructure reads ─────────────────────────────────
// Shapes measured against musicbrainz.org on 2026-09-27/28 (research §3.2, the 276 dry run).

@Serializable data class MbArtistRef(val id: String = "", val name: String = "", @SerialName("sort-name") val sortName: String? = null)
@Serializable data class MbArtistCredit(val name: String = "", val joinphrase: String = "", val artist: MbArtistRef? = null)
@Serializable data class MbGenre(val name: String = "", val count: Int = 0)
@Serializable data class MbUrl(val resource: String = "")
/** Phase 292 (dev review 1) — a relationship as MusicBrainz sends it: the type, which way it points from the entity
 *  asked about (`forward` = that entity is the first one in the type's phrase), its attributes, and the target. */
@Serializable data class MbRelation(
    val type: String = "",
    val url: MbUrl? = null,
    val direction: String? = null,
    @SerialName("target-type") val targetType: String? = null,
    val attributes: List<String> = emptyList(),
    val work: MbWork? = null,
    val recording: MbRecordingRef? = null,
    val artist: MbArtistRef? = null,
    /** Phase 305 (dev review 4) — a release-group relationship's target (*single from*). */
    @SerialName("release_group") val releaseGroup: MbReleaseGroup? = null,
)
/** A work as a relationship carries it; `language` is ISO 639-3 (`zxx` = no words), `languages` when several. */
@Serializable data class MbWork(val id: String = "", val title: String = "", val language: String? = null, val languages: List<String> = emptyList())
/** The other recording of a recording–recording relationship (no artist credit in that answer). */
@Serializable data class MbRecordingRef(
    val id: String = "",
    val title: String = "",
    @SerialName("artist-credit") val artistCredit: List<MbArtistCredit> = emptyList(),
)
@Serializable data class MbLifeSpan(val begin: String? = null, val end: String? = null, val ended: Boolean? = null)
@Serializable data class MbAlias(val name: String = "")
@Serializable data class MbLabel(val name: String = "")
@Serializable data class MbLabelInfo(val label: MbLabel? = null)
@Serializable data class MbCaa(val front: Boolean = false, val count: Int = 0)

@Serializable
data class MbRecording(
    val id: String = "",
    val title: String = "",
    val length: Long? = null,
    val score: Int? = null,
    @SerialName("artist-credit") val artistCredit: List<MbArtistCredit> = emptyList(),
    val releases: List<MbRelease> = emptyList(),
    /** Phase 292 — MusicBrainz's note (*instrumental demo*) and the recording's relationships, when asked for. */
    val disambiguation: String? = null,
    val relations: List<MbRelation> = emptyList(),
    /** Phase 305 (dev review 4) — a music video, never an official song. */
    val video: Boolean = false,
)

@Serializable
data class MbTrack(
    val id: String = "",
    val position: Int = 0,
    val title: String = "",
    val length: Long? = null,
    val recording: MbRecording? = null,
    @SerialName("artist-credit") val artistCredit: List<MbArtistCredit> = emptyList(),
)

@Serializable
data class MbMedium(
    val position: Int = 1,
    val format: String? = null,
    @SerialName("track-count") val trackCount: Int = 0,
    val tracks: List<MbTrack> = emptyList(),
)

@Serializable
data class MbReleaseGroup(
    val id: String = "",
    val title: String = "",
    val score: Int? = null,
    @SerialName("primary-type") val primaryType: String? = null,
    @SerialName("secondary-types") val secondaryTypes: List<String> = emptyList(),
    @SerialName("first-release-date") val firstReleaseDate: String? = null,
    @SerialName("artist-credit") val artistCredit: List<MbArtistCredit> = emptyList(),
    val genres: List<MbGenre> = emptyList(),
    val relations: List<MbRelation> = emptyList(),
)

@Serializable
data class MbRelease(
    val id: String = "",
    val title: String = "",
    val country: String? = null,
    val date: String? = null,
    val status: String? = null,
    val disambiguation: String? = null,
    @SerialName("label-info") val labelInfo: List<MbLabelInfo> = emptyList(),
    val media: List<MbMedium> = emptyList(),
    @SerialName("artist-credit") val artistCredit: List<MbArtistCredit> = emptyList(),
    @SerialName("release-group") val releaseGroup: MbReleaseGroup? = null,
    @SerialName("cover-art-archive") val coverArtArchive: MbCaa? = null,
    /** DEB-7916 — the release's own URL relationships (a Discogs release link), only when asked for with `url-rels`. */
    val relations: List<MbRelation> = emptyList(),
)

@Serializable
data class MbArtist(
    val id: String = "",
    val name: String = "",
    @SerialName("sort-name") val sortName: String? = null,
    val type: String? = null,
    val country: String? = null,
    val disambiguation: String? = null,
    @SerialName("life-span") val lifeSpan: MbLifeSpan? = null,
    val aliases: List<MbAlias> = emptyList(),
    val genres: List<MbGenre> = emptyList(),
    val relations: List<MbRelation> = emptyList(),
)

@Serializable private data class MbReleaseGroupSearch(@SerialName("release-groups") val releaseGroups: List<MbReleaseGroup> = emptyList())
@Serializable private data class MbReleaseBrowse(
    val releases: List<MbRelease> = emptyList(),
    /** Phase 305 (dev review 4) — the whole browse's size and this page's offset. */
    @SerialName("release-count") val releaseCount: Int? = null,
    @SerialName("release-offset") val releaseOffset: Int? = null,
)
@Serializable private data class MbRecordingSearch(val recordings: List<MbRecording> = emptyList())

/**
 * Phase 276 (FR-276-2) — the MusicBrainz client. **One request a second** (MusicBrainz's published rule, 503 beyond
 * it), a `User-Agent` naming jellystructure, its version and the configured contact, a 503/429 backed off and
 * retried, and every answer cached in a small LRU for at most [CACHE_TTL_SEC] (a run asks for the same release-group
 * and artist many times; MusicBrainz is edited, so a day-old answer is read again — FR-276-A1). One release-group's
 * answers can be dropped on their own with [evictReleaseGroup] (FR-276-A2). Every call returns null/empty on failure —
 * a failed lookup never blanks a good match.
 */
open class MusicBrainzClient(
    private val configStore: ConfigStore,
    val limiter: FixedRateLimiter = FixedRateLimiter(1.0),
    private val base: String = "https://musicbrainz.org/ws/2",
    /** Seconds since the epoch; a test moves it. */
    private val clock: () -> Long = ::nowEpochSec,
    /** The shortest wait between two tries of one request; a test shrinks it. */
    private val minWaitMs: Long = 1_000L,
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val cacheLock = Mutex()
    private class Cached(val body: String, val readAt: Long)
    private val cache = LinkedHashMap<String, Cached>()
    private val http get() = OutboundHttp.client

    val userAgent: String get() = "jellystructure/${ServerVersion.current.ifBlank { "dev" }} ( ${configStore.current.musicbrainz.effectiveContact} )"

    /** The last call's outcome, for the providers card's status line. */
    @kotlin.concurrent.Volatile var lastOutcome: String? = null
        private set

    private suspend fun getText(pathAndQuery: String): String? {
        val url = "$base$pathAndQuery${if ('?' in pathAndQuery) "&" else "?"}fmt=json"
        cacheLock.withLock {
            cache[url]?.let { hit ->
                cache.remove(url)
                if (clock() - hit.readAt <= CACHE_TTL_SEC) { cache[url] = hit; return hit.body }
            }
        }
        var backoff = minWaitMs
        repeat(MAX_TRIES) { attempt ->
            val last = attempt == MAX_TRIES - 1
            limiter.acquire()
            val result = runCatching {
                OutboundHttp.withPermit {
                    val resp = http.get(url) { header(HttpHeaders.UserAgent, userAgent); header(HttpHeaders.Accept, "application/json") }
                    Triple(resp.status, resp.bodyAsText(), resp.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull())
                }
            }
            result.exceptionOrNull()?.let { e ->
                if (e is CancellationException) throw e
                lastOutcome = "failed — ${e.message?.take(80)}"
                Logger.warn("MusicBrainz $pathAndQuery failed: ${e.message}", "music")
                if (!last) delay(backoff)
                backoff = (backoff * 2).coerceAtMost(MAX_WAIT_MS)
                return@repeat
            }
            val (status, body, retryAfterSec) = result.getOrThrow()
            when {
                status == HttpStatusCode.OK -> {
                    lastOutcome = "ok"
                    cacheLock.withLock { cache[url] = Cached(body, clock()); while (cache.size > 600) cache.remove(cache.keys.first()) }
                    return body
                }
                status == HttpStatusCode.ServiceUnavailable || status == HttpStatusCode.TooManyRequests -> {
                    limiter.onRefused()
                    lastOutcome = "slowed down by MusicBrainz (${status.value})"
                    // MusicBrainz sheds search load with a 503 and `Retry-After: 1–2`; ask again when it says, not at 2-4-8-16 s.
                    val wait = retryAfterSec?.let { (it * 1000).coerceIn(minWaitMs, MAX_WAIT_MS) } ?: backoff
                    if (!last) delay(wait)
                    backoff = (backoff * 2).coerceAtMost(MAX_WAIT_MS)
                }
                status == HttpStatusCode.NotFound || status == HttpStatusCode.BadRequest -> { lastOutcome = "ok"; return null }
                else -> { lastOutcome = "answered ${status.value}"; return null }
            }
        }
        return null
    }

    /**
     * FR-276-A2 — drop every cached answer about one release-group and nothing else: the group, every page of its
     * release browse (the unfiltered fallback too) and each of its releases read singly, whatever the `inc`. The cache
     * is keyed by URL, so the release ids come from the cached browse answers, and from the release-group a singly-read
     * release's own answer names (a release reached from a pasted `/release/…` URL).
     */
    open suspend fun evictReleaseGroup(releaseGroupMbid: String) {
        if (releaseGroupMbid.isBlank()) return
        cacheLock.withLock {
            val groupPrefix = "$base/release-group/$releaseGroupMbid?"
            val browsePrefix = "$base/release?release-group=$releaseGroupMbid&"
            val releasePrefix = "$base/release/"
            val ids = HashSet<String>()
            for ((k, v) in cache) {
                if (k.startsWith(browsePrefix)) runCatching { json.decodeFromString(MbReleaseBrowse.serializer(), v.body) }.getOrNull()?.releases?.forEach { ids += it.id }
                else if (k.startsWith(releasePrefix) && runCatching { json.decodeFromString(MbRelease.serializer(), v.body) }.getOrNull()?.releaseGroup?.id == releaseGroupMbid)
                    ids += k.removePrefix(releasePrefix).substringBefore('?')
            }
            cache.keys.removeAll { k ->
                k.startsWith(groupPrefix) || k.startsWith(browsePrefix) ||
                    (k.startsWith(releasePrefix) && k.removePrefix(releasePrefix).substringBefore('?') in ids)
            }
        }
    }

    private suspend fun <T> get(pathAndQuery: String, serializer: KSerializer<T>): T? =
        getText(pathAndQuery)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }

    // Lists: null = MusicBrainz did not answer (keep whatever was known), empty = it answered and found nothing.

    /** Rung 2 — release-groups by album title and album artist (Lucene, both quoted). */
    open suspend fun searchReleaseGroups(artist: String, album: String, limit: Int = 5): List<MbReleaseGroup>? {
        val q = buildString {
            append("releasegroup:\"").append(lucene(album)).append('"')
            if (artist.isNotBlank()) append(" AND artist:\"").append(lucene(artist)).append('"')
        }
        return get("/release-group?limit=$limit&query=${q.encodeURLParameter()}", MbReleaseGroupSearch.serializer())?.releaseGroups
    }

    /** The admin's own query in Find match… — free text, MusicBrainz's own relevance. */
    open suspend fun searchReleaseGroupsFree(query: String, limit: Int = 8): List<MbReleaseGroup>? =
        get("/release-group?limit=$limit&query=${query.encodeURLParameter()}", MbReleaseGroupSearch.serializer())?.releaseGroups

    /** Phase 305 (dev review 4) — with `release-group-rels`, so a single says which album it is *single from*. */
    open suspend fun releaseGroup(mbid: String): MbReleaseGroup? =
        get("/release-group/$mbid?inc=genres+artist-credits+url-rels+release-group-rels", MbReleaseGroup.serializer())

    /**
     * Phase 305 (dev review 2d/4) — **every** official pressing of a release-group, each with its track list, paged
     * until `release-count` (the shipped one-page browse stopped at 25: Find match… and the vote lost the rest).
     * MusicBrainz may answer fewer than the limit when recordings are included, so the offset advances by what came
     * back. An empty page stops; a failed later page answers null (a partial set would vote wrong). A group with no
     * official pressing at all (a bootleg-only group) falls back to one unfiltered page, as before.
     */
    open suspend fun releasesOf(releaseGroupMbid: String): List<MbRelease>? {
        val out = ArrayList<MbRelease>()
        var offset = 0
        var pages = 0
        while (pages < 40) {
            val page = get("/release?release-group=$releaseGroupMbid&status=official&inc=recordings+media+labels+artist-credits&limit=100&offset=$offset", MbReleaseBrowse.serializer())
                ?: return null
            pages++
            if (page.releases.isEmpty()) break
            out += page.releases
            offset += page.releases.size
            val count = page.releaseCount ?: break
            if (offset >= count) break
        }
        if (out.isEmpty()) {
            return get("/release?release-group=$releaseGroupMbid&inc=recordings+media+labels+artist-credits&limit=25", MbReleaseBrowse.serializer())?.releases
        }
        return out
    }

    open suspend fun release(mbid: String): MbRelease? =
        get("/release/$mbid?inc=recordings+media+labels+artist-credits+release-groups", MbRelease.serializer())

    /** DEB-7916 (FR-277-1c) — only the release's URL relationships: MusicBrainz files a Discogs *release* link here, not on the release-group. */
    open suspend fun releaseUrlRels(mbid: String): MbRelease? =
        get("/release/$mbid?inc=url-rels", MbRelease.serializer())

    /** Phase 292 (dev review 1) — the release with every recording's relationships: performances of works (with the
     *  work's language), remix/edit/instrumental links and remixer credits. One request, and only ever for one release
     *  — never added to [releasesOf], a browse of up to 25 pressings. */
    open suspend fun releaseWithRels(mbid: String): MbRelease? =
        get("/release/$mbid?inc=recordings+media+labels+artist-credits+release-groups+recording-level-rels+work-rels+artist-rels+recording-rels", MbRelease.serializer())

    /** Phase 292 — one recording's relationships: a recording chosen by hand is not on the album's release. */
    open suspend fun recordingRels(mbid: String): MbRecording? =
        get("/recording/$mbid?inc=work-rels+artist-rels+recording-rels", MbRecording.serializer())

    /** Phase 292 (dev review 14) — who a recording is by, for *Instrumental version of {song}* outside the library. */
    open suspend fun recordingCredit(mbid: String): MbRecording? =
        get("/recording/$mbid?inc=artist-credits", MbRecording.serializer())

    /** FR-276-5 — an artist's recordings of a title, for *Match this track…*. */
    open suspend fun searchRecordings(artist: String, title: String, limit: Int = 10): List<MbRecording>? {
        val q = "recording:\"${lucene(title)}\"" + if (artist.isNotBlank()) " AND artist:\"${lucene(artist)}\"" else ""
        return get("/recording?limit=$limit&query=${q.encodeURLParameter()}", MbRecordingSearch.serializer())?.recordings
    }

    /** AcoustID answers recordings; this says which release-groups they are on. */
    open suspend fun recording(mbid: String): MbRecording? =
        get("/recording/$mbid?inc=releases+release-groups+artist-credits", MbRecording.serializer())

    open suspend fun artist(mbid: String): MbArtist? =
        get("/artist/$mbid?inc=genres+url-rels+aliases", MbArtist.serializer())

    companion object {
        /** FR-276-A1 — a cached answer is served for at most a day after it was read. */
        const val CACHE_TTL_SEC = 24L * 60 * 60

        /** FR-276-A7 — one request is tried up to six times, waiting what MusicBrainz's `Retry-After` says (1–8 s). */
        const val MAX_TRIES = 6
        const val MAX_WAIT_MS = 8_000L

        /** Lucene-escape a phrase for MusicBrainz's search syntax. */
        fun lucene(s: String): String = buildString {
            for (c in s) { if (c in "+-&|!(){}[]^\"~*?:\\/") append('\\'); append(c) }
        }

        private val MBID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

        /** A pasted `musicbrainz.org/release-group/…` or `/release/…` URL (open question 2: a release resolves to its group). */
        fun parseUrl(s: String): Pair<String, String>? {
            val id = MBID.find(s)?.value ?: return null
            return when {
                "/release-group/" in s -> "release-group" to id
                "/release/" in s -> "release" to id
                else -> null
            }
        }
    }
}
