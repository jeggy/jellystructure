package dev.jellystructure.auth

import dev.jellystructure.OutboundHttp
import dev.jellystructure.log.Logger
import dev.jellystructure.shared.tv.ClientCapabilities
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

// R219 (FR-R219-2) — page size for the "page to completion" fetches Continue Watching's canonical list
// needs. Not a cap: every paged fetch below loops until TotalRecordCount is reached.
private const val JF_PAGE_SIZE = 200

// DEB-6661 (Phase 175 §5) — with "group movies into collections" on, Jellyfin answers a recursive /Items read with a collection's BoxSet in
// place of its member films, and the scan then reads the members as gone. Every recursive library read sends this, so the list is never collapsed.
internal const val NO_BOXSET_COLLAPSE = "CollapseBoxSetItems=false"

// DEB-5541 — how many pages of the finished history are in flight at once (page 1 first, then the rest).
private const val JF_PARALLEL_PAGES = 4

// FR-314-21 (DEB-1009) — how many item ids go into one `?Ids=` read. A bound on the URL, not on the answer: the
// caller chunks and merges, so a library with more kind C versions than this costs another request and nothing else.
private const val JF_IDS_PER_READ = 50

private const val DEVICE_ID = "jellystructure-server-v01"
// Phase 224 (FR-224-1) — the server's own identity carries its real version (was a literal "0.1.0").
private val AUTH_HEADER: String by lazy {
    """MediaBrowser Client="Jellystructure", Device="Server", DeviceId="$DEVICE_ID", Version="${headerSafe(dev.jellystructure.ServerVersion.current)}""""
}

// R56 — DeviceProfile sent to Jellyfin PlaybackInfo. Declares broad direct-play support (so most
// items stream the raw container) and per-format subtitle delivery: text subs External, image subs
// Embed where the player can render them, PGS via Encode (server burn-in). Permissive on purpose —
// the Ravilo player + :ravilo-player FFmpeg decoder handle the codecs the library actually holds.
//
// Bug fix: this used to be a single hardcoded constant with no CodecProfiles entry at all, so it
// never told Jellyfin anything about HDR — an HDR10/HDR10+/HLG (PQ) source always matched the plain
// DirectPlayProfile and streamed byte-for-byte, whatever the actual device's display could handle.
// Verified live against a real HDR10+ file ("Overcast"): with no CodecProfiles, PlaybackInfo reports
// SupportsDirectPlay=true; adding a CodecProfile with a VideoRangeType condition correctly flips it to
// SupportsDirectPlay=false / TranscodeReasons=VideoRangeTypeNotSupported, and Jellyfin's transcode
// correctly tone-maps to SDR (h264-rangetype=SDR in the resulting TranscodingUrl). [capabilities]'s
// supportsHdr10/supportsHlg (default false — conservative) widen the allowed VideoRangeType list only
// when the client has verified real HDR display/decode support.
//
// R183 splits the two moving parts out into [allowedVideoRangeTypes] (which Dolby Vision variants may
// direct-play) and [h264TargetConditions] (an honest, decodable transcode target) — see their docs.
// Phase 177 adds [videoBitrateConditions] (a per-codec direct-play REQUIREMENT — different from
// h264TargetConditions' declarative, non-required target, see that function's doc for why a blanket
// version of this was previously rejected), folds [capabilities.audioCodecs]/[maxAudioChannels] into
// AudioCodec/a new audio CodecProfile (previously always discarded), and replaces the fixed
// MaxStreamingBitrate with [maxStreamingBitrate] (device decode ceiling + link-derived cap).
/**
 * Phase 279 (dev review 1) — the phone's **audio** profile: direct play for what it declares it can demux, else one
 * HLS/AAC stereo transcode (the shape measured in the research: MP3 direct, WMA → `/audio/{id}/master.m3u8`).
 * A client that declares nothing gets the list a phone's Media3 plays.
 */
internal fun audioDeviceProfile(capabilities: ClientCapabilities, maxBps: Long? = null): String {
    val containers = capabilities.containers.ifEmpty { listOf("mp3", "flac", "ogg", "oga", "opus", "m4a", "mp4", "aac", "wav", "mka", "webm") }
    val codecs = capabilities.audioCodecs.ifEmpty { listOf("mp3", "flac", "vorbis", "opus", "aac", "alac", "pcm_s16le", "pcm_s24le") }
    return """{"MaxStreamingBitrate":${maxBps ?: 140000000},"MusicStreamingTranscodingBitrate":256000,""" +
        """"DirectPlayProfiles":[{"Container":"${containers.joinToString(",")}","Type":"Audio","AudioCodec":"${codecs.joinToString(",")}"}],""" +
        """"TranscodingProfiles":[{"Container":"ts","Type":"Audio","AudioCodec":"aac","Protocol":"hls","Context":"Streaming","MaxAudioChannels":"2","BreakOnNonKeyFrames":true}],""" +
        // R351 (FR-R351-10) — a player that takes fewer channels than a file has converts it (a speaker says 2).
        """"CodecProfiles":[${audioChannelCondition(capabilities, "Audio") ?: ""}],"SubtitleProfiles":[]}"""
}

internal fun deviceProfile(capabilities: ClientCapabilities, throughputCapBps: Long? = null, decodeFailed: Map<String, Long> = emptyMap()): String {
    val audioCodecs = capabilities.audioCodecs.takeIf { it.isNotEmpty() }
        ?.joinToString(",") ?: "aac,ac3,eac3,mp3,flac,vorbis,opus,dts,truehd,pcm,mp2,alac"
    val codecProfiles = buildList {
        add("""{"Type":"Video","Codec":"hevc,h264,vp9,av1","Conditions":[{"Condition":"EqualsAny","Property":"VideoRangeType","Value":"${allowedVideoRangeTypes(capabilities).joinToString("|")}","IsRequired":true}]}""")
        add("""{"Type":"Video","Codec":"h264","Conditions":${h264TargetConditions(capabilities)}}""")
        addAll(videoBitrateConditions(capabilities, decodeFailed))
        // R351 (FR-R351-10) — a film's audio is a `VideoAudio` profile in Jellyfin; an `Audio` one is read only for a
        // song. 177 wrote `Audio` here, so no film negotiation ever saw the channel limit.
        audioChannelCondition(capabilities, "VideoAudio")?.let { add(it) }
    }.joinToString(",")
    // 218/R245 amendment (2026-09-18) — `hls_only` and `containers` were declared by the Chromecast
    // receiver (FR-R245-13) and never read here: this list said "mkv direct-plays" for every client, so
    // the receiver was handed a raw MKV URL labelled as HLS and the TV's player process died on it (the
    // first real cast). A client that can only take HLS gets NO direct-play profile — Jellyfin then always
    // answers with a TranscodingUrl (a codec-copy remux when the codecs fit, a transcode otherwise). A
    // client that names its containers direct-plays only those. A client that says nothing keeps today's list.
    val directPlayProfiles = when {
        capabilities.hlsOnly -> ""
        capabilities.containers.isNotEmpty() ->
            """{"Container":"${capabilities.containers.joinToString(",")}","Type":"Video","VideoCodec":"h264,hevc,vp8,vp9,av1,mpeg4,mpeg2video,vc1","AudioCodec":"$audioCodecs"}"""
        else ->
            """{"Container":"mkv,mp4,webm,mov,avi,ts,m2ts,flv,3gp,mpegts","Type":"Video","VideoCodec":"h264,hevc,vp8,vp9,av1,mpeg4,mpeg2video,vc1","AudioCodec":"$audioCodecs"}"""
    }
    // Phase 253 (FR-253-3) — h264 in TS unless the client says it takes HEVC over HLS, in which case
    // fMP4 segments (the only HLS shape Jellyfin emits HEVC in) with hevc FIRST so a fitting HEVC
    // source is copied rather than re-encoded. Measured on 12.1.0 ("Honeyman", 4K HEVC): this removes
    // `VideoCodecNotSupported` from TranscodeReasons and the URL comes back `SegmentContainer=mp4`.
    // R297 (FR-R297-4) — a transcode carries only audio the client declared: the segment type's own
    // list intersected with capabilities.audioCodecs, AAC if nothing is left. This list used to be
    // fixed, so an AC-3 source was copied into the stream for a Chromecast that had just said it
    // cannot play AC-3, and every cast failed (Shaka 4032). A client that declares nothing keeps it all.
    fun transcodeAudio(segmentCodecs: List<String>): String {
        val declared = capabilities.audioCodecs
        val allowed = if (declared.isEmpty()) segmentCodecs else segmentCodecs.filter { it in declared }
        return allowed.ifEmpty { listOf("aac") }.joinToString(",")
    }
    // R351 (FR-R351-10) — the conversion's own channel limit: Jellyfin otherwise keeps the source's six channels when it
    // converts E-AC-3 5.1 to AAC, and a Nest Hub's renderer refuses six (Shaka 3016, AUDIO_RENDERER_ERROR).
    val transcodeChannels = channelLimit(capabilities)?.let { ""","MaxAudioChannels":"$it"""" } ?: ""
    val transcodingProfile = if (capabilities.hlsHevc)
        """{"Container":"mp4","Type":"Video","VideoCodec":"hevc,h264","AudioCodec":"${transcodeAudio(listOf("aac", "ac3", "eac3", "mp3"))}","Protocol":"hls","Context":"Streaming"$transcodeChannels}"""
    else
        """{"Container":"ts","Type":"Video","VideoCodec":"h264","AudioCodec":"${transcodeAudio(listOf("aac", "ac3", "mp3"))}","Protocol":"hls","Context":"Streaming"$transcodeChannels}"""
    // R265 (FR-R265-8) — a client that shows in-manifest HLS subtitles (Safari, whose AirPlay hand-over
    // takes the stream and not the page's <track>s) gets its text subtitles as HLS renditions; everyone
    // else keeps them sideloaded. Image subtitles are unchanged either way.
    val textSubMethod = if (capabilities.hlsOnly && capabilities.hlsSubtitles) "Hls" else "External"
    return """{"MaxStreamingBitrate":${maxStreamingBitrate(capabilities, throughputCapBps)},"DirectPlayProfiles":[$directPlayProfiles],"CodecProfiles":[$codecProfiles],"TranscodingProfiles":[$transcodingProfile],"SubtitleProfiles":[{"Format":"vtt","Method":"$textSubMethod"},{"Format":"srt","Method":"$textSubMethod"},{"Format":"subrip","Method":"$textSubMethod"},{"Format":"ass","Method":"$textSubMethod"},{"Format":"ssa","Method":"$textSubMethod"},{"Format":"vobsub","Method":"Embed"},{"Format":"dvdsub","Method":"Embed"},{"Format":"dvbsub","Method":"Embed"},{"Format":"pgssub","Method":"Encode"},{"Format":"pgs","Method":"Encode"}]}"""
}

/** The PlaybackInfo request body; [noDirect] adds Jellyfin's own `EnableDirectPlay` / `EnableDirectStream` = false (DEB-3642 FR-4). */
internal fun playbackInfoBody(deviceProfile: String, extra: String, noDirect: Boolean = false): String =
    """{"DeviceProfile":$deviceProfile$extra${if (noDirect) ""","EnableDirectPlay":false,"EnableDirectStream":false""" else ""}}"""

/**
 * Phase 177 §FR-177-2 — a per-codec `VideoBitrate` **requirement**, unlike [h264TargetConditions]'
 * declarative `IsRequired:false` target: above the device's own reported decode ceiling, the device
 * cannot be trusted to decode, so this makes Jellyfin transcode instead of direct-playing into a wall
 * the investigation found (stue TV's decoders cap at 60 Mbps on both the Dolby Vision and plain-HEVC
 * paths — Jellyfin still keys a DV profile-8 file's Codec as "hevc", so one hevc condition covers both).
 *
 * Only ever emitted when [capabilities] actually reported a ceiling — a client that sends nothing
 * negotiates exactly as before (never invent a number, per `JellyfinClient.kt`'s existing live finding
 * against a *blanket* bitrate condition, see [h264TargetConditions]'s doc). [BITRATE_SAFETY_MARGIN]
 * leaves headroom for container/audio overhead `VideoBitrate` doesn't account for, and for short peaks a
 * rolling average hides (Offboarding averages 24 Mbps but peaks at 88.9 Mbps over 1s).
 */
private fun videoBitrateConditions(capabilities: ClientCapabilities, decodeFailed: Map<String, Long> = emptyMap()): List<String> = buildList {
    // DEB-2205 (FR-2, FR-3) — a client that reports decode health is not held to the decoder bitrate it *advertises*: only to what it
    // has *shown* it cannot decode. Per codec family, a file above 0.9 × the bitrate its decode failed at goes to the ladder
    // ([decodeFailed]: family → the failed video bits/s). Nothing learned means no condition at all. An installed client that does
    // not report decode health keeps the advertised ceilings below, exactly as before: it cannot hand over, so it must not be sent
    // into a decoder it never measured.
    if (capabilities.reportsDecodeHealth) {
        for ((family, failedBps) in decodeFailed.entries.sortedBy { it.key }) {
            if (failedBps <= 0) continue
            add(videoBitrateCondition(family, (failedBps * BITRATE_SAFETY_MARGIN).toLong()))
        }
        return@buildList
    }
    capabilities.maxHevcBitrate.takeIf { it > 0 }?.let { ceiling ->
        add(videoBitrateCondition("hevc", (ceiling * BITRATE_SAFETY_MARGIN).toLong()))
    }
    capabilities.maxH264Bitrate.takeIf { it > 0 }?.let { ceiling ->
        add(videoBitrateCondition("h264", (ceiling * BITRATE_SAFETY_MARGIN).toLong()))
    }
}

private fun videoBitrateCondition(codec: String, safe: Long) =
    """{"Type":"Video","Codec":"$codec","Conditions":[{"Condition":"LessThanEqual","Property":"VideoBitrate","Value":"$safe","IsRequired":true}]}"""

/** Phase 177 §FR-177-3 / R351 (FR-R351-10) — the client's channel limit, or null when it takes everything (8, the
 *  default, or nonsense), so a client that never set it keeps today's negotiation byte for byte. */
internal fun channelLimit(capabilities: ClientCapabilities): Int? = capabilities.maxAudioChannels.takeIf { it in 1 until 8 }

/** Phase 177 §FR-177-3 — the channel limit as a codec profile. [type] is `VideoAudio` for a film's audio and `Audio`
 *  for a song: Jellyfin reads an `Audio` profile only for audio items (R351 found 177's film profile said `Audio`). */
private fun audioChannelCondition(capabilities: ClientCapabilities, type: String): String? =
    channelLimit(capabilities)?.let {
        """{"Type":"$type","Conditions":[{"Condition":"LessThanEqual","Property":"AudioChannels","Value":"$it","IsRequired":true}]}"""
    }

/**
 * R351 (FR-R351-10) — a conversion URL that carries the client's channel limit. Jellyfin writes one into its own
 * `TranscodingUrl` from the profile; this adds `TranscodingMaxAudioChannels` only when the URL has no channel limit of
 * its own (a Jellyfin that ignored the profile, the hand-built burn-in fallback). A direct-play (`Static=true`) URL
 * and a client without a limit are returned unchanged. Nothing else in the URL is touched (FR-239-5).
 */
internal fun withChannelLimit(url: String, capabilities: ClientCapabilities?): String {
    val limit = capabilities?.let { channelLimit(it) } ?: return url
    if (Regex("[?&]Static=true", RegexOption.IGNORE_CASE).containsMatchIn(url)) return url
    if (Regex("[?&](Transcoding)?MaxAudioChannels=", RegexOption.IGNORE_CASE).containsMatchIn(url)) return url
    return url + (if ('?' in url) "&" else "?") + "TranscodingMaxAudioChannels=$limit"
}

/**
 * Phase 177 §FR-177-4 — `MaxStreamingBitrate` as the minimum of the fixed 120 Mbps ceiling, the device's
 * own decode ceiling (so this can never disagree with [videoBitrateConditions]), and a link-derived
 * allowance when the client reported one: Wi-Fi's PHY rate runs roughly double real achievable TCP
 * throughput under good conditions (worse under load), so it gets a conservative 50%; Ethernet is
 * deterministic and gets 90%. A client reporting no link info is unaffected — this only ever narrows the
 * cap, and doing so makes Jellyfin choose a transcode rather than a direct play the link can't feed,
 * which is strictly better than today's outcome (see the phase's own invariant).
 *
 * DEB-2205 (FR-2) — for a client that reports decode health ([ClientCapabilities.reportsDecodeHealth]) `maxVideoBitrate` is an
 * explicit cap (a freeze recovery's ceiling, a stepping restream's), never the advertised decoder bitrate: such a client does not
 * send the advertised value there, so this term drops out of its direct-play decision. An installed client keeps it, as before.
 */
internal fun maxStreamingBitrate(capabilities: ClientCapabilities, throughputCapBps: Long? = null): Long {
    var cap = 120_000_000L
    // 308 (FR-308-4) — what this device measured its path to carry (with headroom): a file above it is not
    // direct-played into a stall but transcoded, and an adaptive player then gets the ladder. Only ever narrows.
    throughputCapBps?.takeIf { it > 0 }?.let { cap = minOf(cap, it) }
    capabilities.maxVideoBitrate.takeIf { it > 0 }?.let { cap = minOf(cap, it.toLong()) }
    capabilities.linkMbps.takeIf { it > 0 }?.let { mbps ->
        val fraction = when (capabilities.linkKind) {
            "ethernet" -> 0.9
            "wifi" -> 0.5
            else -> null
        } ?: return@let
        cap = minOf(cap, (mbps.toLong() * 1_000_000L * fraction).toLong())
    }
    return cap
}

private const val BITRATE_SAFETY_MARGIN = 0.9

/**
 * R183 — the `VideoRangeType`s this client may direct-play, mirroring how Jellyfin's own Android TV
 * client decides it (`util/profile/deviceProfile.kt`, which builds the inverse — an *unsupported* set —
 * from the same signals):
 * - **Dolby Vision profile 8** (`DOVIWith…`) is single-layer DV whose base layer *is* a conformant
 *   HDR10 / HDR10+ / HLG / SDR stream, with the DV metadata in RPU NAL units every decoder ignores.
 *   So it direct-plays correctly on any device that handles the base range — no DV decoder needed.
 *   This is the bug this phase fixes: `DOVIWithHDR10Plus` (13 of the library's DV titles, e.g.
 *   "Contact Week") was never in the allowed list, so every DV title was permanently forced into a
 *   transcode no matter how capable the client was.
 * - **Profile 5** (`DOVI`) is DV-only (IPT-PQ-C2) — garbage colours without a real DV decoder, so it
 *   stays gated behind [ClientCapabilities.supportsDolbyVision].
 * - **Profile 7** (`DOVIWithEL`, `DOVIWithELHDR10Plus`) is dual-layer; the enhancement layer needs DV
 *   *and* multi-instance HEVC decode → gated behind [ClientCapabilities.supportsDolbyVisionEl].
 * - `DOVIInvalid` is never allowed (the list is an allow-list, so it's excluded by construction).
 */
internal fun allowedVideoRangeTypes(capabilities: ClientCapabilities): List<String> = buildList {
    add("SDR")
    // DV profile 8.2 — SDR base layer, so plain SDR decode is enough (Jellyfin's Android TV client
    // likewise never marks this one unsupported).
    add("DOVIWithSDR")
    if (capabilities.supportsHdr10) {
        add("HDR10"); add("HDR10Plus")
        add("DOVIWithHDR10"); add("DOVIWithHDR10Plus")
    }
    if (capabilities.supportsHlg) {
        add("HLG")
        add("DOVIWithHLG") // DV profile 8.4 — HLG base layer.
    }
    if (capabilities.supportsDolbyVision) add("DOVI")
    if (capabilities.supportsDolbyVisionEl) {
        add("DOVIWithEL")
        if (capabilities.supportsHdr10) add("DOVIWithELHDR10Plus")
    }
}

/**
 * R183 — declares the H.264 **transcode target** so Jellyfin advertises an HLS variant the client can
 * actually decode. Jellyfin derives the master playlist's `CODECS`/`RESOLUTION` from what the profile
 * claims: with nothing declared it fell back to `avc1.424029` (Baseline, level 4.1) while still
 * targeting the source's native 4K, and ExoPlayer drops any variant whose declared profile/level can't
 * carry its resolution — with a single variant on offer, preparation failed before the first frame.
 *
 * Verified live (Jellyfin 10.11.11): these conditions turn the 3840x1606 `avc1.424029` variant into
 * `avc1.640033` (High, level 5.1) at 1920x803, and they also cap the PGS burn-in re-stream the same way.
 * `IsRequired=false` — a *declaration* of the encoder target, not a direct-play requirement.
 *
 * Deliberately **no `VideoBitrate` condition**: verified live that one blocks direct play of any source
 * above it (a high-bitrate H.264 remux would start transcoding for no reason).
 */
private fun h264TargetConditions(capabilities: ClientCapabilities): String {
    // 0 = the client didn't report its decoder ceiling (web, older builds) → 1080p High/L5.1, which
    // every H.264 decoder in the fleet handles.
    val maxWidth = capabilities.maxH264Width.takeIf { it > 0 } ?: 1920
    val maxHeight = capabilities.maxH264Height.takeIf { it > 0 } ?: 1080
    val maxLevel = capabilities.maxH264Level.takeIf { it > 0 } ?: 51
    return """[{"Condition":"EqualsAny","Property":"VideoProfile","Value":"high|main|baseline|constrained baseline","IsRequired":false},{"Condition":"LessThanEqual","Property":"VideoLevel","Value":"$maxLevel","IsRequired":false},{"Condition":"LessThanEqual","Property":"Width","Value":"$maxWidth","IsRequired":false},{"Condition":"LessThanEqual","Property":"Height","Value":"$maxHeight","IsRequired":false}]"""
}

/** Phase 187 (FR-187-3) — the three outcomes `POST /Users/Password` can produce, as distinguished by
 *  the caller: [OK], [WRONG_CURRENT] (403, verified live 2026-09-05 — not the 401 the spec first
 *  guessed), and [FAILED] (network/other — never guessed to be a wrong password). */
enum class PasswordChangeOutcome { OK, WRONG_CURRENT, FAILED }

/**
 * Phase 194 (FR-194-1) — the three outcomes a token check can have, which the old `Boolean` fused
 * into one. [REJECTED] is the *only* one that means the credential is bad; [UNKNOWN] means the
 * question was never answered — the call threw, or Jellyfin replied with something that is a
 * statement about the server's health, not about the token.
 *
 * The fusion was not academic: on 2026-09-06 a single connect-layer blip after a 20-minute idle
 * window was recorded as a rejected token, negative-cached for ten minutes, and took out playback on
 * every device belonging to that user while browsing carried on looking perfectly healthy. The
 * exception was swallowed by `getOrDefault(false)`, so the incident left no evidence behind at all.
 */
enum class TokenCheck { VALID, REJECTED, UNKNOWN }

/**
 * A [TokenCheck] plus the evidence for it, so the caller can log what actually happened instead of
 * asserting a status code nobody read (Phase 194, FR-194-4 — the old log line claimed "(401)" on a
 * code path that only ever saw a `Boolean`).
 */
data class TokenCheckResult(
    val outcome: TokenCheck,
    val httpStatus: Int? = null,
    val error: String? = null,
)

/**
 * DEB-7166 — what [JellyfinClient.updateItemTags] did: sent the new tags, found them already there, or could not.
 * DEB-7316 — [NOT_FOUND] is the read's 404: Jellyfin has no such item *for that account* (gone, or hidden by its tag lists). It is not a
 * failure to log item by item; the caller counts it and says so once.
 */
enum class ItemTagsResult { UPDATED, UNCHANGED, FAILED, NOT_FOUND }

class JellyfinClient(
    /** DEB-5540 (FR-3) — how long after the last request the coalesced library refresh fires. Tests shorten it. */
    libraryRefreshDebounce: kotlin.time.Duration = 60.seconds,
    libraryRefreshScanPoll: kotlin.time.Duration = 15.seconds,
) {
    // Phase 310 — a GET is idempotent: one retry when a foreign cancellation (Ktor's Curl engine) failed it.
    private suspend fun httpGet(url: String, block: HttpRequestBuilder.() -> Unit = {}): HttpResponse =
        OutboundHttp.withPermit(retryForeignCancellation = true) { http.get(url, block) }
    private suspend fun httpPost(url: String, block: HttpRequestBuilder.() -> Unit = {}): HttpResponse =
        OutboundHttp.withPermit { http.post(url, block) }
    private suspend fun httpDelete(url: String, block: HttpRequestBuilder.() -> Unit = {}): HttpResponse =
        OutboundHttp.withPermit { http.delete(url, block) }

    // Phase 129 (FR-OPS1 §B.1) — shared client, one idle connection pool for all outbound callers.
    private val http = OutboundHttp.client

    /**
     * R291 (FR-R291-2) — the text of one of Jellyfin's own HLS playlists, for [dev.jellystructure.tv.AudioRenditions]
     * to rewrite. [url] carries its own credential (Jellyfin templates `ApiKey=` into a TranscodingUrl), so
     * no header is sent. A master playlist starts no encode (measured 2026-09-24). Null on any failure.
     */
    suspend fun fetchPlaylist(url: String): String? = runCatching {
        val r = httpGet(url)
        if (r.status.isSuccess()) r.bodyAsText() else null
    }.getOrNull()

    suspend fun authenticateByName(
        baseUrl: String,
        username: String,
        password: String,
        // Phase 110: TV pairing mints the token under the TV's own DeviceId (see JellyfinDeviceIdentity)
        // so the resulting Jellyfin session is per-device; admin login (no identity) keeps the server one.
        identity: JellyfinDeviceIdentity? = null,
    ): JellyfinAuthResponse {
        val url = baseUrl.trimEnd('/') + "/Users/AuthenticateByName"
        val authHeader = jellyfinIdentityHeader(identity, versionRequired = true)
        val response = httpPost(url) {
            header("Authorization", authHeader)
            contentType(ContentType.Application.Json)
            setBody("""{"Username":${username.jsonEscape()},"Pw":${password.jsonEscape()}}""")
        }
        if (response.status == HttpStatusCode.Unauthorized) {
            throw IllegalArgumentException("Invalid Jellyfin credentials")
        }
        if (!response.status.value.toString().startsWith("2")) {
            throw IllegalStateException("Jellyfin returned ${response.status.value}")
        }
        return response.body()
    }

    /** DEB-2233 (FR-2) — `GET /QuickConnect/Enabled` (anonymous). Null when Jellyfin cannot be reached or answers nonsense. */
    suspend fun quickConnectEnabled(baseUrl: String): Boolean? = runCatching {
        val response = httpGet(baseUrl.trimEnd('/') + "/QuickConnect/Enabled")
        if (!response.status.isSuccess()) return@runCatching null
        when (response.bodyAsText().trim().lowercase()) { "true" -> true; "false" -> false; else -> null }
    }.getOrNull()

    /** DEB-2233 (FR-3 step 1) — `POST /QuickConnect/Initiate` under the TV's own [identity], so the token step 3 returns is that device's. */
    suspend fun quickConnectInitiate(baseUrl: String, identity: JellyfinDeviceIdentity): JellyfinQuickConnectState? = runCatching {
        val response = httpPost(baseUrl.trimEnd('/') + "/QuickConnect/Initiate") {
            header("Authorization", jellyfinIdentityHeader(identity, versionRequired = true))
        }
        if (response.status.isSuccess()) response.body<JellyfinQuickConnectState>() else null
    }.getOrNull()

    /**
     * DEB-2233 (FR-3 step 2) — `POST /QuickConnect/Authorize?code=` with [userToken]: the approving viewer's OWN Jellyfin token.
     * Jellyfin lets the machine token approve a code for any user (measured), so a caller must never pass it here; the approve
     * route only ever passes the calling device row's `jellyfin_user_token`. False on any refusal or failure.
     */
    suspend fun quickConnectAuthorize(baseUrl: String, userToken: String, code: String, identity: JellyfinDeviceIdentity? = null): Boolean = runCatching {
        val response = httpPost(baseUrl.trimEnd('/') + "/QuickConnect/Authorize") {
            jellyfinAuth(userToken, identity)
            parameter("code", code)
        }
        response.status.isSuccess() && response.bodyAsText().trim().lowercase() != "false"
    }.getOrDefault(false)

    /** DEB-2233 (FR-3 step 3) — `POST /Users/AuthenticateWithQuickConnect`, under the same [identity] as the Initiate. */
    suspend fun authenticateWithQuickConnect(baseUrl: String, secret: String, identity: JellyfinDeviceIdentity): JellyfinAuthResponse? = runCatching {
        val response = httpPost(baseUrl.trimEnd('/') + "/Users/AuthenticateWithQuickConnect") {
            header("Authorization", jellyfinIdentityHeader(identity, versionRequired = true))
            contentType(ContentType.Application.Json)
            setBody("""{"Secret":${secret.jsonEscape()}}""")
        }
        if (response.status.isSuccess()) response.body<JellyfinAuthResponse>() else null
    }.getOrNull()

    /**
     * DEB-2233 (FR-3 steps 1–3, FR-10 step 3) — one Quick Connect cycle in which [userToken]'s own account approves the code, so
     * the token that comes back is [identity]'s and belongs to the same user: initiate under [identity], authorise with
     * [userToken] (under [userIdentity]), exchange the secret. Null on any refusal or failure. [userToken] is a viewer's own;
     * Jellyfin lets the machine token approve for anyone (measured), so a caller must never pass it.
     */
    suspend fun quickConnectSelfApprove(
        baseUrl: String, userToken: String, userIdentity: JellyfinDeviceIdentity, identity: JellyfinDeviceIdentity,
    ): JellyfinAuthResponse? {
        val started = quickConnectInitiate(baseUrl, identity) ?: return null
        if (!quickConnectAuthorize(baseUrl, userToken, started.code, userIdentity)) return null
        return authenticateWithQuickConnect(baseUrl, started.secret, identity)
    }

    /** DEB-2233 (FR-10 step 3) — `POST /Sessions/Logout` with [token]: ends the bootstrap session the plugin's `Auth` opened. */
    suspend fun logoutSession(baseUrl: String, token: String, identity: JellyfinDeviceIdentity? = null): Boolean = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/Sessions/Logout") { jellyfinAuth(token, identity) }.status.isSuccess()
    }.getOrDefault(false)

    // ── DEB-2233 (FR-8 to FR-10) — the server's single-sign-on plugin: four routes, and a redirect that is read, never followed ──

    /** One reply of the plugin: its HTTP [status] (null = unreachable) and, when asked for one, the [location] it redirected to. */
    class SsoReply(val status: Int?, val location: String? = null)

    /** A client that does not follow a redirect: `start`'s `Location` is the answer, not a page to fetch. Shares [http]'s engine. */
    private val noRedirectHttp by lazy { http.config { followRedirects = false } }

    /** [retry] only for a read that changes nothing: the return's replay spends a one-time code, so it is never sent twice. */
    private suspend fun ssoGet(url: String, host: String?, retry: Boolean = true): HttpResponse =
        OutboundHttp.withPermit(retryForeignCancellation = retry) {
            noRedirectHttp.get(url) { host?.let { header(io.ktor.http.HttpHeaders.Host, it) } }
        }

    /** FR-8 — `GET /SSO/OID/GetNames`: the provider names, in the plugin's order. Null when the plugin is absent, errors or answers nonsense. */
    suspend fun ssoProviderNames(baseUrl: String): List<String>? = runCatching {
        val response = ssoGet(baseUrl.trimEnd('/') + "/SSO/OID/GetNames", host = null)
        if (!response.status.isSuccess()) return@runCatching null
        kotlinx.serialization.json.Json.parseToJsonElement(response.bodyAsText()).let { it as? kotlinx.serialization.json.JsonArray }
            ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { p -> p.isString }?.content?.takeIf { n -> n.isNotBlank() } }
    }.getOrNull()

    /** FR-9 — `GET /SSO/OID/start/{provider}` with `Host: [host]` and the redirect NOT followed: the plugin builds its `redirect_uri` from the Host. */
    suspend fun ssoStart(baseUrl: String, host: String, provider: String): SsoReply = runCatching {
        val response = ssoGet(baseUrl.trimEnd('/') + "/SSO/OID/start/" + provider.encodeURLPathPart(), host)
        SsoReply(response.status.value, response.headers[io.ktor.http.HttpHeaders.Location])
    }.getOrElse { SsoReply(null) }

    /** FR-10 step 1 — replays the identity provider's return, [rawQuery] verbatim, with the same `Host`. Only the status is read: the plugin's page is discarded. */
    suspend fun ssoRedirect(baseUrl: String, host: String, provider: String, rawQuery: String): SsoReply = runCatching {
        val query = if (rawQuery.isEmpty()) "" else "?$rawQuery"
        SsoReply(ssoGet(baseUrl.trimEnd('/') + "/sso/OID/redirect/" + provider.encodeURLPathPart() + query, host, retry = false).status.value)
    }.getOrElse { SsoReply(null) }

    /** FR-10 step 2 — `POST /sso/OID/Auth/{provider}`: the account's `AuthenticationResult`, its token bound to the DeviceID we chose. Null unless 200. */
    suspend fun ssoAuth(
        baseUrl: String, host: String, provider: String, deviceId: String, deviceName: String, appVersion: String, state: String,
    ): Pair<Int?, JellyfinAuthResponse?> = runCatching {
        val response = httpPost(baseUrl.trimEnd('/') + "/sso/OID/Auth/" + provider.encodeURLPathPart()) {
            header(io.ktor.http.HttpHeaders.Host, host)
            contentType(ContentType.Application.Json)
            setBody("""{"DeviceID":${deviceId.jsonEscape()},"DeviceName":${deviceName.jsonEscape()},"AppName":"Ravilo","AppVersion":${appVersion.jsonEscape()},"Data":${state.jsonEscape()}}""")
        }
        response.status.value to (if (response.status.isSuccess()) response.body<JellyfinAuthResponse>() else null)
    }.getOrElse { null to null }

    /**
     * Phase 187 (FR-187-6/7) — set the caller's own Jellyfin user image. [imageBytes] must already be
     * server-side validated + centre-cropped + bounded ([FfmpegRunner.centerCropSquareJpeg]) before this
     * is called; this method only speaks the wire format. [contentType] should be `image/jpeg`.
     *
     * FR-187-1's probe found the documented request shape (a raw `image` MIME binary body) is **wrong** — it
     * 500s. Jellyfin actually wants **base64 text of the image bytes**, with the real MIME type still in
     * `Content-Type` (verified live 2026-09-05: a raw-binary POST 500'd, the identical bytes base64-
     * encoded returned 204 and moved `PrimaryImageTag`). Returns the new `PrimaryImageTag`
     * (`GET /Users/{userId}` re-fetched after a successful write) so the caller can build a change-keyed
     * avatar URL (FR-187-7) without a second round trip elsewhere in the call chain.
     */
    suspend fun setUserImage(baseUrl: String, token: String, userId: String, imageBytes: ByteArray, contentType: String = "image/jpeg"): String? = runCatching {
        @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
        val b64 = kotlin.io.encoding.Base64.Default.encode(imageBytes)
        val url = baseUrl.trimEnd('/') + "/UserImage?userId=${userId.encodeURLParameter()}"
        val resp = httpPost(url) { jellyfinAuth(token); header("Content-Type", contentType); setBody(b64) }
        if (!resp.status.isSuccess()) { Logger.warn("Jellyfin setUserImage failed: ${resp.status.value}", "auth"); return@runCatching null }
        getUserImageTag(baseUrl, token, userId)
    }.getOrNull()

    /** Phase 187 (FR-187-3) — remove the caller's own Jellyfin user image, back to initials. */
    suspend fun deleteUserImage(baseUrl: String, token: String, userId: String): Boolean = runCatching {
        val url = baseUrl.trimEnd('/') + "/UserImage?userId=${userId.encodeURLParameter()}"
        httpDelete(url) { jellyfinAuth(token) }.status.isSuccess()
    }.getOrDefault(false)

    private suspend fun getUserImageTag(baseUrl: String, token: String, userId: String): String? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/Users/$userId") { jellyfinAuth(token) }
            .bodyOrNull<JellyfinUser>("getUserImageTag")?.primaryImageTag
    }.getOrNull()

    /**
     * Phase 187 (FR-187-3/8) — change the caller's own Jellyfin password. Jellyfin validates
     * [currentPw]; jellystructure never does (never compares/hashes/stores it). [tokenSurvives] is
     * measured, not assumed: probed live 2026-09-05 that on this house's Jellyfin (10.11.11) a token
     * minted before the change still authorises afterwards — only `AuthenticateByName` is affected —
     * but that isn't a documented guarantee, so the caller re-validates with [JellyfinClient.isTokenValid]
     * using the very token this call was made with, rather than the route hard-coding "always survives".
     */
    suspend fun updateUserPassword(baseUrl: String, token: String, userId: String, currentPw: String, newPw: String): PasswordChangeOutcome = runCatching {
        val url = baseUrl.trimEnd('/') + "/Users/Password?userId=${userId.encodeURLParameter()}"
        val resp = httpPost(url) {
            jellyfinAuth(token)
            contentType(ContentType.Application.Json)
            setBody("""{"CurrentPw":${currentPw.jsonEscape()},"NewPw":${newPw.jsonEscape()}}""")
        }
        when {
            resp.status.isSuccess() -> PasswordChangeOutcome.OK
            // FR-187-1's probe: a wrong CurrentPw is 403 on this Jellyfin version, not the 401 an
            // earlier pass at the spec guessed from the declared response list.
            resp.status == HttpStatusCode.Forbidden -> PasswordChangeOutcome.WRONG_CURRENT
            else -> { Logger.warn("Jellyfin updateUserPassword failed: ${resp.status.value}", "auth"); PasswordChangeOutcome.FAILED }
        }
    }.getOrElse { PasswordChangeOutcome.FAILED }

    suspend fun testConnection(baseUrl: String, token: String): Boolean = runCatching {
        val url = baseUrl.trimEnd('/') + "/System/Info/Public"
        val response = httpGet(url) { jellyfinAuth(token) }
        val ok = response.status.value in 200..299
        // Phase 243 (FR-243-2) — this body used to be thrown away, keeping only the status. It carries
        // `Version`, needs no credential, and is the one read that still answers when the credential
        // form has changed underneath us (which is exactly when the version explains everything).
        // Parsing it is free: the response is already here. A parse failure records nothing and never
        // affects the returned Boolean, which is the only thing any existing caller reads.
        if (ok) {
            runCatching { response.body<JellyfinSystemInfoPublic>().version }
                .getOrNull()
                ?.let { JellyfinServerVersion.record(it) }
        }
        ok
    }.getOrDefault(false)

    /**
     * Can [token] still act as [userId]? Used to detect a stale **paired** TV user token so the TV
     * can fall back to the long-lived server token. `/Users/{userId}` is an authenticated endpoint —
     * public `/System/Info/Public` would 200 even for an invalid token, so it can't be used here.
     *
     * Phase 194 (FR-194-1): this used to be `runCatching { … }.getOrDefault(false)`, which reported
     * "the token is bad" for a 5xx, a connect timeout, a TLS failure and a stale pooled connection
     * alike — and threw the exception away unlogged. Only 401/403 is a rejection now; everything
     * else is [TokenCheck.UNKNOWN] and carries its own evidence, which the caller must log.
     */
    suspend fun checkToken(baseUrl: String, token: String, userId: String): TokenCheckResult {
        if (token.isBlank()) return TokenCheckResult(TokenCheck.REJECTED, error = "no token stored for this device")
        return try {
            val status = httpGet(baseUrl.trimEnd('/') + "/Users/$userId") { jellyfinAuth(token) }.status.value
            when {
                status in 200..299 -> TokenCheckResult(TokenCheck.VALID, httpStatus = status)
                // The only answer that is about the credential rather than the server.
                status == 401 || status == 403 -> TokenCheckResult(TokenCheck.REJECTED, httpStatus = status)
                // 5xx, 429, an unexpected 4xx — Jellyfin declined to answer the question we asked.
                else -> TokenCheckResult(TokenCheck.UNKNOWN, httpStatus = status)
            }
        } catch (e: CancellationException) {
            // Phase 205 (FR-205-5) — a bare `catch (e: Throwable)` here swallowed cancellation the same
            // way runCatching does elsewhere in this file: the caller's own withTimeoutOrNull cancels
            // this call, and catching+returning UNKNOWN instead of rethrowing means the coroutine keeps
            // running past its deadline rather than actually stopping.
            throw e
        } catch (e: Throwable) {
            TokenCheckResult(TokenCheck.UNKNOWN, error = e.message ?: e::class.simpleName ?: "unknown error")
        }
    }

    /**
     * DEB-1854 (FR-8) — one account as Jellyfin has it now (`GET /Users/{id}`): `null` when Jellyfin was unreachable,
     * answered non-2xx, or sent a body that is not a user — the password route then falls through to today's behaviour.
     * Cancellation is rethrown (Phase 205's rule for this file).
     */
    suspend fun getUserOrNull(baseUrl: String, token: String, userId: String): JellyfinUser? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/Users/${userId.encodeURLParameter()}") { jellyfinAuth(token) }
            .bodyOrNull<JellyfinUser>("getUserOrNull")
    }.let { r ->
        r.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        r.getOrNull()
    }

    suspend fun getUsers(baseUrl: String, token: String): List<JellyfinUser> =
        getUsersOrNull(baseUrl, token).orEmpty()

    /**
     * Phase 258 (dev review item 2) — `/Users` with a way to say it failed: `null` when Jellyfin was
     * unreachable, answered non-2xx, or sent a body that is not a user list; a real (possibly empty)
     * list otherwise. R231's shape (`buildCanonicalContinueList`), for the same reason: the policy
     * reconciler must leave every row alone on a failure (FR-258-3), and a failure that looks like
     * "no users" would be told apart from a quiet pass by nothing. Cancellation is rethrown, never
     * defaulted (Phase 205's rule for this file).
     */
    suspend fun getUsersOrNull(baseUrl: String, token: String): List<JellyfinUser>? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/Users") { jellyfinAuth(token) }
            .bodyOrNull<List<JellyfinUser>>("getUsers")
    }.let { r ->
        r.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        r.getOrNull()
    }

    suspend fun getLibraries(baseUrl: String, token: String): List<JellyfinLibrary> = runCatching {
        val url = baseUrl.trimEnd('/') + "/Library/VirtualFolders"
        httpGet(url) { jellyfinAuth(token) }
            .bodyOrNull<List<JellyfinLibrary>>("getLibraries").orEmpty()
    }.getOrDefault(emptyList())

    /**
     * DEB-5709 (FR-1) — every film, series and music video Jellyfin lists, or `null` when the read failed: a non-2xx answer, a request
     * that threw (timeout, refused connection, TLS) or a body that does not parse. `null` is a failed read, never "no titles": the scan
     * flags what Jellyfin no longer lists, and an empty answer from a Jellyfin that was restarting would read as every title gone.
     * A successful read that lists nothing is still an empty list. Cancellation is rethrown.
     */
    suspend fun getItems(baseUrl: String, token: String): List<JellyfinItem>? = runCatching {
        val url = baseUrl.trimEnd('/') +
            "/Items?IncludeItemTypes=Movie,Series,MusicVideo,Video&Recursive=true&$NO_BOXSET_COLLAPSE&Fields=Path,ProviderIds,ProductionYear,LockData,LockedFields,Tags,DateCreated,DateLastSaved,SortName,Overview,Genres"
        httpGet(url) { jellyfinAuth(token) }
            .bodyOrNull<JellyfinItemsResponse>("getItems")?.items
            ?.filter { it.type == "Movie" || it.type == "Series" || it.type == "MusicVideo" || it.type == "Video" }
    }.let { result ->
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        if (result.isFailure) Logger.warn("Jellyfin getItems failed: ${result.exceptionOrNull()?.message}")
        result.getOrNull()
    }

    /**
     * DEB-2518 (FR-7) — the Jellyfin ids of every film, series and music video that carries [tag], all pages or null.
     * `null` is a failed read, never "none carry it": the caller compares against it, and an empty answer from an
     * unreachable server would read as every title missing the tag.
     */
    suspend fun getItemIdsByTag(baseUrl: String, token: String, tag: String, types: String = "Movie,Series,MusicVideo,Video"): Set<String>? {
        val base = baseUrl.trimEnd('/')
        val out = HashSet<String>()
        var start = 0
        while (true) {
            val page = runCatching {
                httpGet("$base/Items?Tags=${tag.encodeURLParameter()}&Recursive=true&$NO_BOXSET_COLLAPSE&IncludeItemTypes=$types" +
                    "&EnableUserData=false&Limit=$JF_PAGE_SIZE&StartIndex=$start") { jellyfinAuth(token) }
                    .bodyOrNull<JellyfinItemsResponse>("itemIdsByTag")
            }.getOrElse { e -> if (e is CancellationException) throw e; Logger.warn("Jellyfin itemIdsByTag failed: ${e.message}"); null } ?: return null
            page.items.mapTo(out) { it.id }
            start += page.items.size
            if (page.items.isEmpty() || start >= page.totalRecordCount) break
        }
        return out
    }

    /**
     * Phase 275 (FR-275-2) — one music library, every page of artists, albums and tracks. **All or nothing**: any
     * failed page returns null, because the caller marks what is absent as missing, and a half-fetched library
     * would mark the other half missing. Artists are the library's folder-backed ones (`/Artists?ParentId=`);
     * an artist Jellyfin knows only as a track credit arrives on the tracks' `ArtistItems` instead.
     */
    /**
     * Phase 280 (FR-280-2) — a books library: every `AudioBook` file (grouped into books by our scan, by `ParentId`),
     * and the count of `Book` items (ebooks), which are ignored. All pages or nothing, like [getMusicLibrary].
     */
    suspend fun getAudiobooksLibrary(baseUrl: String, token: String, libraryId: String): JellyfinAudiobooksLibrary? {
        val base = baseUrl.trimEnd('/')
        val id = libraryId.encodeURLParameter()
        val acc = mutableListOf<JellyfinMusicItem>()
        var start = 0
        while (true) {
            val page = runCatching {
                httpGet("$base/Items?ParentId=$id&IncludeItemTypes=AudioBook&Recursive=true" +
                    "&Fields=ProviderIds,SortName,Genres,Path,DateCreated,ParentId,MediaStreams,MediaSources,Overview,People" +
                    "&EnableUserData=false&Limit=$JF_PAGE_SIZE&StartIndex=$start") { jellyfinAuth(token) }
                    .bodyOrNull<JellyfinMusicItemsResponse>("books")
            }.getOrElse { e -> if (e is CancellationException) throw e; Logger.warn("Jellyfin books failed: ${e.message}"); null } ?: return null
            acc += page.items
            start += page.items.size
            if (page.items.isEmpty() || start >= page.totalRecordCount) break
        }
        val ebooks = runCatching {
            httpGet("$base/Items?ParentId=$id&IncludeItemTypes=Book&Recursive=true&Limit=0") { jellyfinAuth(token) }
                .bodyOrNull<JellyfinMusicItemsResponse>("ebooks")?.totalRecordCount
        }.getOrNull() ?: 0
        return JellyfinAudiobooksLibrary(acc, ebooks)
    }

    suspend fun getMusicLibrary(baseUrl: String, token: String, libraryId: String): JellyfinMusicLibrary? {
        val base = baseUrl.trimEnd('/')
        suspend fun paged(query: String, context: String): List<JellyfinMusicItem>? {
            val acc = mutableListOf<JellyfinMusicItem>()
            var start = 0
            while (true) {
                val page = runCatching {
                    httpGet("$base$query&EnableUserData=false&Limit=$JF_PAGE_SIZE&StartIndex=$start") { jellyfinAuth(token) }
                        .bodyOrNull<JellyfinMusicItemsResponse>(context)
                }.getOrElse { e ->
                    if (e is CancellationException) throw e
                    Logger.warn("Jellyfin $context failed: ${e.message}")
                    null
                } ?: return null
                acc += page.items
                start += page.items.size
                if (page.items.isEmpty() || start >= page.totalRecordCount) break
            }
            return acc
        }
        val id = libraryId.encodeURLParameter()
        val artists = paged("/Artists?ParentId=$id&Fields=ProviderIds,SortName,Genres,Path,DateCreated", "music artists") ?: return null
        val albums = paged(
            "/Items?ParentId=$id&IncludeItemTypes=MusicAlbum&Recursive=true&Fields=ProviderIds,SortName,Genres,Path,DateCreated,ParentId,LockData,LockedFields",
            "music albums",
        ) ?: return null
        val tracks = paged(
            "/Items?ParentId=$id&IncludeItemTypes=Audio&Recursive=true" +
                "&Fields=ProviderIds,SortName,Genres,Path,DateCreated,ParentId,MediaStreams",
            "music tracks",
        ) ?: return null
        return JellyfinMusicLibrary(artists, albums, tracks)
    }

    /**
     * DEB-8860 (DEB-8849 FR-8) — how many playable titles (films, episodes, music videos) under [parentId] have no preview sheets,
     * read from `Fields=Trickplay` on the `/Items` list, all pages. `null` is a failed read, never "none": the advisor leaves the
     * count out rather than say zero.
     */
    suspend fun countTitlesWithoutTrickplay(baseUrl: String, token: String, parentId: String): Int? = runCatching {
        var missing = 0
        var startIndex = 0
        while (true) {
            val url = baseUrl.trimEnd('/') +
                "/Items?ParentId=$parentId&IncludeItemTypes=Movie,Episode,MusicVideo&Recursive=true&$NO_BOXSET_COLLAPSE" +
                "&EnableImages=false&EnableUserData=false&Fields=Trickplay&Limit=$JF_PAGE_SIZE&StartIndex=$startIndex"
            val resp = httpGet(url) { jellyfinAuth(token) }.bodyOrNull<JellyfinTrickplayProbeResponse>("countTitlesWithoutTrickplay")
                ?: return@runCatching null
            if (resp.items.isEmpty()) break
            missing += resp.items.count { it.trickplay.isNullOrEmpty() }
            startIndex += resp.items.size
            if (startIndex >= resp.totalRecordCount) break
        }
        missing
    }.let { r ->
        r.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        r.getOrNull()
    }

    suspend fun getItemsByParent(baseUrl: String, token: String, parentId: String): List<JellyfinItem> = runCatching {
        val url = baseUrl.trimEnd('/') +
            "/Items?ParentId=$parentId&IncludeItemTypes=Movie,Series,MusicVideo,Video&Recursive=true&$NO_BOXSET_COLLAPSE&Fields=Path,ProviderIds,ProductionYear,LockData,LockedFields,Tags,DateCreated,DateLastSaved,SortName,Overview,Genres"
        httpGet(url) { jellyfinAuth(token) }
            .bodyOrNull<JellyfinItemsResponse>("getItemsByParent")?.items.orEmpty()
            .filter { it.type == "Movie" || it.type == "Series" || it.type == "MusicVideo" || it.type == "Video" }
    }.let { result ->
        if (result.isFailure) Logger.warn("Jellyfin getItemsByParent failed: ${result.exceptionOrNull()?.message}")
        result.getOrDefault(emptyList())
    }

    /**
     * Phase 181 (FR-181-1) — every Movie/Series/Episode id Jellyfin holds, for the set-difference sweep
     * that converges jellystructure's catalog onto Jellyfin's actual state instead of predicting what
     * needs attention. Deliberately **not** filtered by `MinDateCreated`/`MinDateLastSaved` — both were
     * verified live to be silently ignored (return the full unfiltered library, no error) — and
     * deliberately not sorted or windowed by `DateCreated`, which is the file's on-disk mtime, not
     * Jellyfin's ingest time, and unusable as a watermark on this library (spec §2.4: 50% of files carry
     * an mtime unrelated to when they were actually added). A full, unfiltered id enumeration is the only
     * sound basis here. Paged to `TotalRecordCount` per this codebase's own rule (see
     * `getResumeItemsAll`/`getRecentlyPlayedAll` — a bare `Limit` is never trusted as a cap), even though
     * this server returns the whole 8k-item library in one unpaged response today.
     */
    suspend fun getAllLibraryItemIds(baseUrl: String, token: String): List<JellyfinItem> = runCatching {
        val acc = mutableListOf<JellyfinItem>()
        var startIndex = 0
        while (true) {
            val url = baseUrl.trimEnd('/') +
                "/Items?Recursive=true&$NO_BOXSET_COLLAPSE&IncludeItemTypes=Movie,Series,Episode,MusicVideo,Video&EnableImages=false&EnableUserData=false" +
                "&Fields=Path,SeriesId&Limit=$JF_PAGE_SIZE&StartIndex=$startIndex"
            val resp = httpGet(url) { jellyfinAuth(token) }.bodyOrNull<JellyfinItemsResponse>("getAllLibraryItemIds") ?: break
            if (resp.items.isEmpty()) break
            acc += resp.items
            startIndex += resp.items.size
            if (startIndex >= resp.totalRecordCount) break
        }
        acc
    }.let { result ->
        if (result.isFailure) Logger.warn("Jellyfin getAllLibraryItemIds failed: ${result.exceptionOrNull()?.message}")
        result.getOrDefault(emptyList())
    }

    /**
     * Phase 251 (FR-251-1) — Jellyfin's lock state for one item, from the shape that actually carries
     * it.
     *
     * [getItem] uses the list shape (`/Items?Ids=…&Fields=…`), and **Jellyfin 12.1 does not send
     * `LockData`/`LockedFields` there at all**, even when asked for them by name — measured
     * 2026-09-20 against a fresh 12.1.0 with the lock deliberately set (accepted with 204) and then
     * read back absent. `GET /Items/{id}?userId=…` returns both unconditionally, with or without a
     * `Fields` parameter.
     *
     * That route needs a user context — it 400s without one (phase 207's finding) — so the caller
     * passes the server's own admin [userId]. A lock is a property of the item, not of a viewer, so
     * which user asks does not change the answer.
     *
     * Returns null when the call fails, which the caller must treat as **unknown** rather than
     * "nothing is locked": writing a guessed `false` over a real lock is the defect this phase exists
     * to fix, and doing it from the error path instead would be the same bug wearing a different hat.
     */
    suspend fun getItemLocks(baseUrl: String, token: String, jellyfinId: String, userId: String): JellyfinItem? = runCatching {
        val url = baseUrl.trimEnd('/') + "/Items/$jellyfinId?userId=${userId.encodeURLParameter()}"
        httpGet(url) { jellyfinAuth(token) }.bodyOrNull<JellyfinItem>("getItemLocks")
    }.let { result ->
        if (result.isFailure) Logger.warn("Jellyfin getItemLocks failed: ${result.exceptionOrNull()?.message}")
        result.getOrNull()
    }

    suspend fun getItem(baseUrl: String, token: String, jellyfinId: String): JellyfinItem? =
        (lookupItem(baseUrl, token, jellyfinId) as? ItemLookup.Found)?.item

    /**
     * DEB-7046 (FR-195-8) — [getItem] with the two kinds of "null" told apart. [ItemLookup.Gone] is Jellyfin answering
     * (200, an empty list) that it does not have the id: nothing a retry can fix. [ItemLookup.Unavailable] is no answer
     * (a timeout, a refused connection, a 401, a 5xx): the id may well exist, so a caller keeps it for a retry.
     */
    suspend fun lookupItem(baseUrl: String, token: String, jellyfinId: String): ItemLookup {
        val result = runCatching {
            // Fetch via the same list-endpoint shape getItems uses, filtered to one id.
            // Phase 207/208 correction (2026-09-13, verified live against this server's Jellyfin): the
            // non-user-scoped single-item route `/Items/{id}` 400s not because of the server token but
            // because it has no user context — `GET /Items/{id}?userId={uid}` returns 200 with this exact
            // admin token. `/Users/{userId}/Items/{id}` is NOT what it "expects" either: it isn't declared
            // in this server's own OpenAPI document (Phase 208's undocumented-routes finding) — it merely
            // also happens to work. The `Ids=` filter used here needs no user context at all and is the
            // pattern this file now also uses in getItemMediaStreams for the same reason.
            val url = baseUrl.trimEnd('/') +
                "/Items?Ids=$jellyfinId&Recursive=true&Fields=Path,ProviderIds,ProductionYear,LockData,LockedFields,Tags,DateCreated,DateLastSaved,SortName,SeriesId,Overview,Genres"
            httpGet(url) { jellyfinAuth(token) }.bodyOrNull<JellyfinItemsResponse>("getItem")
        }
        result.exceptionOrNull()?.let {
            if (it is CancellationException) throw it
            Logger.warn("Jellyfin getItem failed: ${it.message}")
        }
        val body = result.getOrNull() ?: return ItemLookup.Unavailable
        return body.items.firstOrNull()?.let { ItemLookup.Found(it) } ?: ItemLookup.Gone
    }

    /**
     * DEB-11501 (a-title-shows-its-extras FR-1) — the extras Jellyfin resolved for [jellyfinId]: `/Items/{id}/SpecialFeatures` (extras,
     * featurettes, behind the scenes, deleted scenes, interviews, scenes, shorts, clips, other) and `/Items/{id}/LocalTrailers`. Both need a
     * user (a 400 without one) and answer 404 for an item the user cannot see. Null when either read fails: the caller keeps what it stored.
     * An empty list is Jellyfin saying there are none. Each item comes back with `trailer` set for the second route.
     */
    suspend fun getExtras(baseUrl: String, token: String, jellyfinId: String, userId: String): List<JellyfinExtraRead>? = runCatching {
        val base = baseUrl.trimEnd('/') + "/Items/$jellyfinId"
        val q = "?userId=${userId.encodeURLParameter()}&Fields=Path"
        val features = httpGet("$base/SpecialFeatures$q") { jellyfinAuth(token) }
            .bodyOrNull<List<JellyfinExtraItem>>("getExtras") ?: return@runCatching null
        val trailers = httpGet("$base/LocalTrailers$q") { jellyfinAuth(token) }
            .bodyOrNull<List<JellyfinExtraItem>>("getExtras") ?: return@runCatching null
        features.map { JellyfinExtraRead(it, trailer = false) } + trailers.map { JellyfinExtraRead(it, trailer = true) }
    }.let { r ->
        r.exceptionOrNull()?.let { if (it is CancellationException) throw it; Logger.warn("Jellyfin getExtras failed: ${it.message}") }
        r.getOrNull()
    }

    /** DEB-11501 (FR-1) — a series' seasons (`/Shows/{id}/Seasons`), for each season's own extras. Null when the read fails. */
    suspend fun getSeasons(baseUrl: String, token: String, seriesId: String, userId: String): List<JellyfinSeasonItem>? = runCatching {
        val url = baseUrl.trimEnd('/') + "/Shows/$seriesId/Seasons?userId=${userId.encodeURLParameter()}"
        httpGet(url) { jellyfinAuth(token) }.bodyOrNull<JellyfinSeasonsResponse>("getSeasons")?.items
    }.let { r ->
        r.exceptionOrNull()?.let { if (it is CancellationException) throw it; Logger.warn("Jellyfin getSeasons failed: ${it.message}") }
        r.getOrNull()
    }

    // `getItemByPath` (Phase 114) is gone: it took `Items[0]` of `GET /Items?Path=…`, and Jellyfin 12.1 ignores that
    // filter and answers with the whole library, so it handed back an arbitrary item — which phase 316's Move then
    // bound three films to (DEB-1252). The one path lookup is [findRecentItemByPath], which matches the path itself.

    /** Phase 163 (step 6) — Jellyfin's own MediaSegments API (`GetItemSegments`), confirmed live against
     *  this server's OpenAPI: no provider field, `Type` one of Unknown/Intro/Outro/Recap/Preview/
     *  Commercial. Read-only — the caller offers these as `source=jellyfin` candidates, never applies
     *  them automatically. Expect this to come back empty on a server with no segment-provider plugin
     *  installed (confirmed live 2026-08); that's normal, not an error. */
    suspend fun getMediaSegments(baseUrl: String, token: String, jellyfinId: String): List<JellyfinMediaSegment> = runCatching {
        val url = baseUrl.trimEnd('/') + "/MediaSegments/$jellyfinId"
        httpGet(url) { jellyfinAuth(token) }.bodyOrNull<JellyfinMediaSegmentsResponse>("getMediaSegments")?.items ?: emptyList()
    }.getOrElse { Logger.warn("Jellyfin getMediaSegments failed: ${it.message}"); emptyList() }

    // ── Phase 165 — plugin management for the Webhook-plugin ingest path ───────

    /** Every INSTALLED plugin (`GET /Plugins`), used to check whether the Webhook plugin is present and
     *  which version, and to find its live `Id` (needed for the Configuration calls below — never
     *  assume it equals the catalog GUID; Jellyfin mints its own plugin instance id). Phase 212
     *  (FR-212-7) also reads each entry's `status` for a pending-restart finding. */
    suspend fun getPlugins(baseUrl: String, token: String): List<JellyfinPluginInfo>? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/Plugins") { jellyfinAuth(token) }.bodyOrNull<List<JellyfinPluginInfo>>("getPlugins")
    }.getOrElse { Logger.warn("Jellyfin getPlugins failed: ${it.message}"); null }

    // ── Phase 212 — Jellyfin settings advisor ───────────────────────────────────

    /** `GET /System/Configuration/encoding` — the source for FR-212-5's server-wide findings. */
    suspend fun getEncodingConfiguration(baseUrl: String, token: String): JellyfinEncodingConfig? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/System/Configuration/encoding") { jellyfinAuth(token) }
            .bodyOrNull<JellyfinEncodingConfig>("getEncodingConfiguration")
    }.getOrElse { Logger.warn("Jellyfin getEncodingConfiguration failed: ${it.message}"); null }

    /** `GET /System/Info` (authenticated — distinct from [testConnection]'s public probe, which doesn't
     *  carry `HasPendingRestart`). Source for FR-212-7. */
    suspend fun getSystemInfoAuth(baseUrl: String, token: String): JellyfinSystemInfoAuth? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/System/Info") { jellyfinAuth(token) }
            .bodyOrNull<JellyfinSystemInfoAuth>("getSystemInfoAuth")
    }.getOrElse { Logger.warn("Jellyfin getSystemInfoAuth failed: ${it.message}"); null }

    // ── Phase 244 — exposure advisor (read-only; FR-244-7 forbids any lifecycle route) ──────────

    /** `GET /System/Configuration/network` — `KnownProxies` and `EnableRemoteAccess`, the two facts
     *  FR-244-1 and FR-244-2 read. */
    suspend fun getNetworkConfiguration(baseUrl: String, token: String): JellyfinNetworkConfig? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/System/Configuration/network") { jellyfinAuth(token) }
            .bodyOrNull<JellyfinNetworkConfig>("getNetworkConfiguration")
    }.getOrElse { Logger.warn("Jellyfin getNetworkConfiguration failed: ${it.message}"); null }

    /** Phase 297 FR-297-6 — the sessions active in the last [activeWithinSeconds], for the address Jellyfin
     *  attributes to each caller. Replaces 244's `/System/Endpoint` probe: a probe sent from inside the
     *  network is always in-network, fixed or not, while a session's `RemoteEndPoint` shows whether
     *  Jellyfin sees callers or only the proxy in front of them. Read-only. */
    suspend fun getSessions(baseUrl: String, token: String, activeWithinSeconds: Int): List<JellyfinSessionInfo>? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/Sessions?activeWithinSeconds=$activeWithinSeconds") { jellyfinAuth(token) }
            .bodyOrNull<List<JellyfinSessionInfo>>("getSessions")
    }.getOrElse { Logger.warn("Jellyfin getSessions failed: ${it.message}"); null }

    /** Phase 297 FR-297-2 — `GET /System/Configuration`, for the trickplay settings. */
    suspend fun getServerConfiguration(baseUrl: String, token: String): JellyfinServerConfiguration? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/System/Configuration") { jellyfinAuth(token) }
            .bodyOrNull<JellyfinServerConfiguration>("getServerConfiguration")
    }.getOrElse { Logger.warn("Jellyfin getServerConfiguration failed: ${it.message}"); null }

    /** The default repository's plugin catalog (`GET /Packages`) — used to find the Webhook plugin's
     *  latest installable version when it isn't installed yet. */
    suspend fun getAvailablePackages(baseUrl: String, token: String): List<JellyfinPackageInfo>? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/Packages") { jellyfinAuth(token) }.bodyOrNull<List<JellyfinPackageInfo>>("getAvailablePackages")
    }.getOrElse { Logger.warn("Jellyfin getAvailablePackages failed: ${it.message}"); null }

    /** `POST /Packages/Installed/{name}` — installs a plugin from the catalog by name + assembly GUID.
     *  Takes effect after Jellyfin's next restart (never triggered automatically — see [restartServer]'s
     *  own doc on why this stays a separate, explicit, user-initiated action). */
    suspend fun installPlugin(baseUrl: String, token: String, name: String, assemblyGuid: String, version: String? = null): Boolean = runCatching {
        val url = buildString {
            append(baseUrl.trimEnd('/')); append("/Packages/Installed/"); append(name.encodeURLParameter())
            append("?assemblyGuid=").append(assemblyGuid)
            if (version != null) append("&version=").append(version.encodeURLParameter())
        }
        httpPost(url) { jellyfinAuth(token) }.status.isSuccess()
    }.getOrElse { Logger.warn("Jellyfin installPlugin failed: ${it.message}"); false }

    /** `POST /System/Restart` — restarts the whole Jellyfin server (every household stream drops).
     *  Callers must treat this as its own explicit, separately-confirmed action, never a side effect of
     *  installing/configuring a plugin (Phase 165 spec FR-165-3). */
    suspend fun restartServer(baseUrl: String, token: String): Boolean = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/System/Restart") { jellyfinAuth(token) }.status.isSuccess()
    }.getOrElse { Logger.warn("Jellyfin restartServer failed: ${it.message}"); false }

    /** Raw JSON passthrough (`GET /Plugins/{pluginId}/Configuration`) — deliberately NOT a typed DTO.
     *  The Webhook plugin's configuration shape is confirmed from its C# source (`ServerUrl`,
     *  `GenericOptions[]` among 9 destination-type arrays, each `WebhookName`/`WebhookUri`/
     *  `NotificationTypes[]`/`EnableMovies`/`EnableEpisodes`/`EnableSeries`/`Template`/...) but its exact
     *  runtime JSON casing has NOT been verified live (the plugin isn't installed on this deployment as
     *  of this writing) — a generic [kotlinx.serialization.json.JsonObject] read-modify-write survives a
     *  casing/shape mismatch far better than a strict typed decode would (which could silently drop
     *  fields this code doesn't know about on re-serialize). Callers MUST treat any parse/shape failure
     *  as "fall back to manual setup instructions," never as a reason to guess. */
    suspend fun getPluginConfiguration(baseUrl: String, token: String, pluginId: String): kotlinx.serialization.json.JsonObject? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/Plugins/$pluginId/Configuration") { jellyfinAuth(token) }
            .bodyOrNull<kotlinx.serialization.json.JsonObject>("getPluginConfiguration")
    }.getOrElse { Logger.warn("Jellyfin getPluginConfiguration failed: ${it.message}"); null }

    /** `POST /Plugins/{pluginId}/Configuration` — writes back the WHOLE configuration document. Callers
     *  must read-modify-write (never construct one from scratch) so an admin's other destinations
     *  (Discord, Slack, ...) survive untouched. */
    suspend fun updatePluginConfiguration(baseUrl: String, token: String, pluginId: String, config: kotlinx.serialization.json.JsonObject): Boolean = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/Plugins/$pluginId/Configuration") {
            jellyfinAuth(token)
            contentType(ContentType.Application.Json)
            setBody(config)
        }.status.isSuccess()
    }.getOrElse { Logger.warn("Jellyfin updatePluginConfiguration failed: ${it.message}"); false }

    // Phase 165 amendment (2026-08-14, FR-165-8) — `GET /ScheduledTasks` + `POST
    // /ScheduledTasks/Running/{id}`, used by the live delivery probe to trigger the Webhook plugin's own
    // "Webhook Item Added Notifier" task on demand (a cheap, harmless task that always completes).

    suspend fun getScheduledTasks(baseUrl: String, token: String): List<JellyfinTaskInfo>? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/ScheduledTasks") { jellyfinAuth(token) }.bodyOrNull<List<JellyfinTaskInfo>>("getScheduledTasks")
    }.getOrElse { Logger.warn("Jellyfin getScheduledTasks failed: ${it.message}"); null }

    suspend fun runScheduledTask(baseUrl: String, token: String, taskId: String): Boolean = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/ScheduledTasks/Running/$taskId") { jellyfinAuth(token) }.status.isSuccess()
    }.getOrElse { Logger.warn("Jellyfin runScheduledTask failed: ${it.message}"); false }

    /** Phase 145 — reliable path→item resolution. This Jellyfin **ignores** the `?Path=` filter (it answers with the
     *  whole library, 55 951 items on 2026-10-15, the first an album), so instead pull the most-recently-added
     *  Movie/Episode items and match the path **ourselves**. Bounded (last [limit] additions) and safe to
     *  poll after a `notifyLibraryMediaUpdated` nudge. Returns **only** the item whose `Path` equals [path], or null
     *  if it is not there yet — never another item (phase 316 FR-316-4 step 5, DEB-1252). */
    suspend fun findRecentItemByPath(baseUrl: String, token: String, path: String, limit: Int = 200): JellyfinItem? = runCatching {
        val url = baseUrl.trimEnd('/') +
            "/Items?Recursive=true&$NO_BOXSET_COLLAPSE&IncludeItemTypes=Movie,Episode&SortBy=DateCreated&SortOrder=Descending&Limit=$limit" +
            "&Fields=Path,ProviderIds,ProductionYear,LockData,LockedFields,Tags,DateCreated,DateLastSaved,SortName,SeriesId"
        httpGet(url) { jellyfinAuth(token) }.bodyOrNull<JellyfinItemsResponse>("findRecentItemByPath")
            ?.items?.firstOrNull { it.path == path }
    }.getOrElse { Logger.warn("Jellyfin findRecentItemByPath failed: ${it.message}"); null }

    /** Phase 114 — batch form of [getItem] for the LibraryChanged listener (chunked by the caller to
     *  keep URLs reasonable; Jellyfin has no documented Ids= count limit but a few hundred is prudent). */
    suspend fun getItemsByIds(baseUrl: String, token: String, jellyfinIds: List<String>): List<JellyfinItem> {
        if (jellyfinIds.isEmpty()) return emptyList()
        val url = baseUrl.trimEnd('/') +
            "/Items?Ids=${jellyfinIds.joinToString(",")}&Recursive=true&Fields=Path,ProviderIds,ProductionYear,LockData,LockedFields,Tags,DateCreated,DateLastSaved,SortName,SeriesId,Overview,Genres"
        return runCatching {
            httpGet(url) { jellyfinAuth(token) }.bodyOrNull<JellyfinItemsResponse>("getItemsByIds")?.items ?: emptyList()
        }.getOrElse { Logger.warn("Jellyfin getItemsByIds failed: ${it.message}"); emptyList() }
    }

    /** Phase 114 (FR A.2) — asks Jellyfin to examine one path right now, instead of waiting for its own
     *  library monitor (unreliable on network mounts — the usual reason ingest "takes forever"). */
    suspend fun notifyLibraryMediaUpdated(baseUrl: String, token: String, path: String, updateType: String = "Created"): Boolean = runCatching {
        val body = """{"Updates":[{"Path":${path.jsonEscape()},"UpdateType":${updateType.jsonEscape()}}]}"""
        val r = httpPost(baseUrl.trimEnd('/') + "/Library/Media/Updated") {
            jellyfinAuth(token)
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        r.status.isSuccess()
    }.getOrElse { Logger.warn("Jellyfin notifyLibraryMediaUpdated failed: ${it.message}"); false }

    /** Phase 278 — an item's primary image as Jellyfin serves it (an album's embedded art, when no cover file
     *  exists). Null on anything but an image. The admin's music pages only; the credential is a header. */
    suspend fun getItemPrimaryImage(baseUrl: String, token: String, itemId: String, maxWidth: Int = 600): Pair<ByteArray, String>? = runCatching {
        val resp = httpGet(baseUrl.trimEnd('/') + "/Items/${itemId.encodeURLParameter()}/Images/Primary?maxWidth=$maxWidth&quality=90") { jellyfinAuth(token) }
        val ct = resp.contentType()?.toString() ?: ""
        if (!resp.status.isSuccess() || !ct.startsWith("image/")) return@runCatching null
        resp.readRawBytes().takeIf { it.isNotEmpty() }?.let { it to ct }
    }.getOrNull()

    suspend fun refreshItem(baseUrl: String, token: String, jellyfinId: String, full: Boolean = false, recursive: Boolean = false, replaceAll: Boolean = full): Boolean = runCatching {
        // FullRefresh forces Jellyfin to actually re-read all providers (including our NFO) regardless
        // of DateLastRefreshed. Default mode skips the re-read if the item was recently refreshed.
        // ReplaceAllMetadata=true replaces all Jellyfin-cached fields with what providers return so our
        // NFO values win over any stale TMDB values Jellyfin had cached.
        // Recursive=false (not added) — we only want to refresh this one item.
        // Important: Jellyfin's NFO Metadata Saver must be OFF for this library, otherwise Jellyfin
        // writes its own NFO back after reading ours (overwriting our metadata). The /health/full
        // endpoint checks and warns about this.
        val mode = if (full) "FullRefresh" else "ValidationOnly"
        // Phase 277 (dev review item 4) — an album refresh must re-read its tracks too (a new `.lrc` sidecar
        // beside a track only reaches Jellyfin when the track itself is refreshed). Films never pass it.
        val extra = (if (replaceAll) "&ReplaceAllMetadata=true" else "") + (if (recursive) "&Recursive=true" else "")
        val url = baseUrl.trimEnd('/') +
            "/Items/$jellyfinId/Refresh?MetadataRefreshMode=$mode&ImageRefreshMode=$mode$extra"
        val response = httpPost(url) { jellyfinAuth(token) }
        Logger.info("Jellyfin item refresh $jellyfinId (${if (full) "full/nfo-sync" else "validation"}): ${response.status.value}")
        response.status.value in 200..299
    }.getOrDefault(false)

    /**
     * DEB-7166 (FR-2) — set one item's `Tags` through Jellyfin's item update, for a song (Jellyfin has no NFO for one) and for an
     * album whose `album.nfo` is not ours to write. A **read-modify-write**: the whole item is read (`GET /Items/{id}?userId=`: the
     * route answers 400 without a user, so [userId] is any account), only `Tags` is replaced by what [change] answers for the tags
     * it holds, and the whole item goes back to `POST /Items/{id}`, because Jellyfin replaces the item with the body it is given
     * (see [renameCollection]). No field is locked and no other field is touched. When the answer is the tags the item has, nothing
     * is posted. A 404 on the read answers [ItemTagsResult.NOT_FOUND] and logs nothing (DEB-7316). Verified against Jellyfin 12.1.0, 2026-12-03 (DEB-7166): the tags set this way survive a scan and *Replace all
     * metadata* on a song.
     */
    suspend fun updateItemTags(baseUrl: String, token: String, userId: String, itemId: String, change: (List<String>) -> List<String>): ItemTagsResult {
        val base = baseUrl.trimEnd('/')
        val item = try {
            val read = httpGet("$base/Items/${itemId.encodeURLParameter()}?userId=${userId.encodeURLParameter()}") { jellyfinAuth(token) }
            if (read.status.value == 404) return ItemTagsResult.NOT_FOUND   // DEB-7316: one line per pass from the caller, not one per item here
            read.bodyOrNull<kotlinx.serialization.json.JsonObject>("updateItemTags")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Logger.warn("Jellyfin updateItemTags read failed: ${e.message}")
            null
        } ?: return ItemTagsResult.FAILED
        val had = (item["Tags"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { e -> (e as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content } ?: emptyList()
        val now = change(had).distinct()
        if (now.toSet() == had.toSet()) return ItemTagsResult.UNCHANGED
        val updated = kotlinx.serialization.json.JsonObject(item + ("Tags" to kotlinx.serialization.json.JsonArray(now.map { kotlinx.serialization.json.JsonPrimitive(it) })))
        val status = statusOf("updateItemTags") {
            httpPost("$base/Items/${itemId.encodeURLParameter()}") { jellyfinAuth(token); contentType(ContentType.Application.Json); setBody(updated.toString()) }
        }
        return if (status in 200..299) ItemTagsResult.UPDATED else ItemTagsResult.FAILED
    }

    /**
     * Phase 316 (dev review 6) — tell Jellyfin exactly which paths changed (`POST /Library/Media/Updated`), instead of a
     * whole-library scan. [updates] are (path in Jellyfin's view, `Created` | `Modified` | `Deleted`).
     */
    suspend fun notifyMediaUpdated(baseUrl: String, token: String, updates: List<Pair<String, String>>): Boolean = runCatching {
        val body = updates.joinToString(",", "{\"Updates\":[", "]}") { (path, type) -> "{\"Path\":${path.jsonEscape()},\"UpdateType\":\"$type\"}" }
        val r = httpPost(baseUrl.trimEnd('/') + "/Library/Media/Updated") {
            jellyfinAuth(token)
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        r.status.value in 200..299
    }.getOrDefault(false)

    /**
     * Phase 314 (FR-314-15, DEB-875) — keep the versions library off one viewer's home screen: add [libraryId] to
     * their `MyMediaExcludes` and `LatestItemsExcludes`. Returns true when the account already said this or now does.
     *
     * **The whole `Configuration` object is read and put back with only those two lists changed.** Posting a typed
     * model would silently reset every display preference this build does not model — subtitle mode, audio language,
     * the home-screen layout — on somebody else's account. A permission is never touched: `EnableAllFolders` and
     * `EnabledFolders` are the owner's, and a viewer who cannot see the library is reported instead (FR-314-15).
     */
    suspend fun addUserDisplayExcludes(baseUrl: String, token: String, userId: String, libraryId: String): Boolean = runCatching {
        val base = baseUrl.trimEnd('/')
        val user = httpGet("$base/Users/${userId.encodeURLParameter()}") { jellyfinAuth(token) }
            .bodyOrNull<kotlinx.serialization.json.JsonObject>("addUserDisplayExcludes") ?: return@runCatching false
        val config = user["Configuration"] as? kotlinx.serialization.json.JsonObject ?: return@runCatching false
        fun strings(key: String): List<String> =
            (config[key] as? kotlinx.serialization.json.JsonArray)
                ?.mapNotNull { e -> (e as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content } ?: emptyList()
        val my = strings("MyMediaExcludes")
        val latest = strings("LatestItemsExcludes")
        if (libraryId in my && libraryId in latest) return@runCatching true   // already said; no write
        val updated = kotlinx.serialization.json.JsonObject(
            config + mapOf(
                "MyMediaExcludes" to kotlinx.serialization.json.JsonArray((my + libraryId).distinct().map { kotlinx.serialization.json.JsonPrimitive(it) }),
                "LatestItemsExcludes" to kotlinx.serialization.json.JsonArray((latest + libraryId).distinct().map { kotlinx.serialization.json.JsonPrimitive(it) }),
            )
        )
        val r = httpPost("$base/Users/${userId.encodeURLParameter()}/Configuration") {
            jellyfinAuth(token)
            contentType(ContentType.Application.Json)
            setBody(updated.toString())
        }
        r.status.value in 200..299
    }.getOrElse { Logger.warn("Jellyfin addUserDisplayExcludes failed: ${it.message}"); false }

    /**
     * Phase 314 (FR-314-15, DEB-875) — every item of one library, with its path. Unlike [findRecentItemByPath] this
     * is not bounded to the most recent additions, so it resolves a version written months ago — which is what makes
     * the merge assertable on any later pass rather than only just after the write.
     */
    suspend fun itemsOfLibrary(baseUrl: String, token: String, parentId: String, includeItemTypes: String = "Movie"): List<JellyfinItem> = runCatching {
        val url = baseUrl.trimEnd('/') +
            "/Items?ParentId=${parentId.encodeURLParameter()}&Recursive=true&$NO_BOXSET_COLLAPSE&IncludeItemTypes=$includeItemTypes&Fields=Path"
        httpGet(url) { jellyfinAuth(token) }.bodyOrNull<JellyfinItemsResponse>("itemsOfLibrary")?.items ?: emptyList()
    }.getOrElse { Logger.warn("Jellyfin itemsOfLibrary failed: ${it.message}"); emptyList() }

    /**
     * FR-314-21 (DEB-1009) — which files Jellyfin already shows as each film's sources, for every film in one read:
     * `GET /Items?Ids=…&Fields=MediaSources`, keyed by item id, each value the source paths in Jellyfin's own view.
     *
     * This is the *read* half of FR-314-15's **asserted, never remembered**: the retry has to know which versions are
     * already grouped, and merging blind every pass would write to Jellyfin once per film per tick for nothing. An id
     * that answers nothing is absent from the map rather than present and empty — "Jellyfin does not know this film"
     * and "this film has no sources" are different facts, and only the second one means *merge*. A chunk whose read
     * fails is absent for that same reason, so an unreachable Jellyfin makes the retry skip rather than merge blind.
     *
     * Measured on 12.1 (DEB-1009): the list shape carries a merged alternate's `Path` and its `Type: "Grouping"` with
     * no `/Users/{id}` context, so this needs the admin token and no viewer.
     */
    suspend fun sourcePathsOfItems(baseUrl: String, token: String, jellyfinIds: List<String>): Map<String, Set<String>> {
        if (jellyfinIds.isEmpty()) return emptyMap()
        val out = HashMap<String, Set<String>>()
        for (chunk in jellyfinIds.chunked(JF_IDS_PER_READ)) {
            val url = baseUrl.trimEnd('/') + "/Items?Ids=" + chunk.joinToString(",") { it.encodeURLParameter() } + "&Fields=MediaSources"
            val items = runCatching {
                httpGet(url) { jellyfinAuth(token) }.bodyOrNull<JellyfinItemDetailsResponse>("sourcePathsOfItems")?.items
            }.getOrElse { e ->
                if (e is CancellationException) throw e
                Logger.warn("Jellyfin sourcePathsOfItems failed: ${e.message}"); null
            } ?: continue
            for (i in items) out[i.id] = i.mediaSources.mapNotNull { it.path }.toSet()
        }
        return out
    }

    /**
     * Phase 314 (FR-314-15, DEB-875) — group a kind C version with its film: Jellyfin's own
     * `POST /Videos/MergeVersions?Ids=<primary>,<alternate>`. The first id stays the film the library shows; the
     * others become its alternate versions, whatever library they live in.
     *
     * Measured on 12.1 (DEB-875): the link lives in the DB and survives `/Library/Refresh`, the `RefreshLibrary`
     * task, a `FullRefresh` with `ReplaceAllMetadata` on either item, a recursive refresh of both library roots and a
     * restart. It is **asserted, never remembered** — a merge that is missing is simply made again, and since
     * Jellyfin derives an item id from the path, that is idempotent with nothing stored.
     */
    suspend fun mergeVersions(baseUrl: String, token: String, itemIds: List<String>): Boolean = runCatching {
        if (itemIds.size < 2) return@runCatching false
        val url = baseUrl.trimEnd('/') + "/Videos/MergeVersions?Ids=" + itemIds.joinToString(",") { it.encodeURLParameter() }
        httpPost(url) { jellyfinAuth(token) }.status.value in 200..299
    }.getOrElse { Logger.warn("Jellyfin mergeVersions failed: ${it.message}"); false }

    /**
     * `POST /Library/Refresh` **now**. On this Jellyfin it cancels a running library scan and starts a new one, so
     * only the closing refresh of a `RunTarget.Library` run may call it directly (DEB-5540, FR-145-7). Everything
     * else goes through [requestLibraryRefresh].
     */
    suspend fun triggerLibraryRefresh(baseUrl: String, token: String): Boolean = runCatching {
        val url = baseUrl.trimEnd('/') + "/Library/Refresh"
        val response = httpPost(url) { jellyfinAuth(token) }
        response.status.value in 200..299
    }.getOrDefault(false)

    /** DEB-5540 (FR-3) — is Jellyfin's `RefreshLibrary` task running (or cancelling) right now? A failed read is "no". */
    suspend fun isLibraryScanRunning(baseUrl: String, token: String): Boolean =
        getScheduledTasks(baseUrl, token).orEmpty().any { it.key == "RefreshLibrary" && (it.state == "Running" || it.state == "Cancelling") }

    private val clockStart = TimeSource.Monotonic.markNow()
    private val libraryRefresh = CoalescedLibraryRefresh(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        scanRunning = ::isLibraryScanRunning,
        fire = ::triggerLibraryRefresh,
        debounce = libraryRefreshDebounce,
        scanPoll = libraryRefreshScanPoll,
        nowMs = { clockStart.elapsedNow().inWholeMilliseconds },
    )

    /**
     * DEB-5540 (FR-3) — a library refresh a caller wants but no `RunTarget.Library` run is closing: a title Jellyfin
     * has no id for, a batch push, the versions library's validate. Fires once, 60 s after the last request and never
     * while a scan runs. Returns true: the request is owed, not yet made.
     */
    suspend fun requestLibraryRefresh(baseUrl: String, token: String): Boolean {
        libraryRefresh.request(baseUrl, token)
        return true
    }

    /**
     * DEB-5540 (FR-1) — the ONE refresh a title gets: its own item, full metadata and image modes, a series with
     * `Recursive=true` so its seasons and episodes re-read their NFOs (FR-145-7). Never a `/Library/Refresh`.
     */
    suspend fun refreshTitle(baseUrl: String, token: String, jellyfinId: String, isSeries: Boolean, replaceAll: Boolean = true): Boolean =
        refreshItem(baseUrl, token, jellyfinId, full = true, recursive = isSeries, replaceAll = replaceAll)

    /** R186: [limit] is the CANDIDATE pool the Continue row filters from (per-channel membership, dedup),
     *  not how many cards are shown — keep it well above a realistic in-flight count or a channel row
     *  silently truncates to "whichever of the global top-N happen to be in it". `IsPlayed=false` excludes
     *  finished items server-side, so an R185-style played/position desync can't consume the window. */
    suspend fun getResumeItems(
        baseUrl: String,
        userToken: String,
        userId: String,
        limit: Int = 200,
    ): List<JellyfinPlayItem> = runCatching {
        // Phase 208 — migrated off /Users/{userId}/Items (undocumented in 10.11.11, [Obsolete("Kept for
        // backwards compatibility")] in Jellyfin's own source) to the documented /Items?userId= form.
        // Verified live 2026-09-13: byte-identical response, same filter, on this exact query shape.
        val url = baseUrl.trimEnd('/') +
            "/Items?userId=$userId&Filters=IsResumable&Recursive=true&IsPlayed=false" +
            "&IncludeItemTypes=Movie,Episode,Video&Limit=$limit" +
            "&SortBy=DatePlayed&SortOrder=Descending" +
            "&Fields=UserData,SeriesId,SeriesName,SeasonId,IndexNumber,ParentIndexNumber"
        httpGet(url) { jellyfinAuth(userToken) }
            .bodyOrNull<JellyfinPlayItemsResponse>("getResumeItems")?.items.orEmpty()
    }.warnOnFailureOrDefault("getResumeItems", emptyList())

    /**
     * Phase 143 — the target user's fully-watched items, newest-played first, for the Users & Devices
     * "Recently watched" history. Scope note: only `Filters=IsPlayed` (finished) items — an in-progress
     * ("stopped at N%") item would need a second, differently-filtered call; skipped to keep this to one
     * request. [adminToken] (not the target user's own token) — the same elevated token [getUsers] uses.
     */
    suspend fun getRecentlyPlayed(
        baseUrl: String,
        adminToken: String,
        userId: String,
        limit: Int = 20,
        startIndex: Int = 0,
    ): List<JellyfinPlayItem> = runCatching {
        // Phase 208 — see getResumeItems' comment; same migration, verified the same way.
        val url = baseUrl.trimEnd('/') +
            "/Items?userId=$userId&Filters=IsPlayed&Recursive=true" +
            "&IncludeItemTypes=Movie,Episode,Video&Limit=$limit&StartIndex=$startIndex" +
            "&SortBy=DatePlayed&SortOrder=Descending" +
            "&Fields=UserData,SeriesId,SeriesName,SeasonId,IndexNumber,ParentIndexNumber"
        httpGet(url) { jellyfinAuth(adminToken) }
            .bodyOrNull<JellyfinPlayItemsResponse>("getRecentlyPlayed")?.items.orEmpty()
    }.warnOnFailureOrDefault("getRecentlyPlayed", emptyList())

    /**
     * R219 (FR-R219-2) — [getResumeItems] in FULL, not the bounded preview Phase 143's device-history
     * card uses. Continue Watching's canonical list must never truncate this pre-merge (see the rule at
     * the top of phase-R219's spec) — pages until the collected count reaches `TotalRecordCount`.
     * `EnableImages=false` halves the payload; these images are never shown (jellystructure's own
     * catalog artwork is used instead).
     */
    suspend fun getResumeItemsAllRead(baseUrl: String, userToken: String, userId: String): JellyfinRead<List<JellyfinPlayItem>> {
        var status: Int? = null
        return runCatching {
            val acc = mutableListOf<JellyfinPlayItem>()
            var startIndex = 0
            while (true) {
                // Phase 208 — migrated off /Users/{userId}/Items; see getResumeItems' comment.
                val url = baseUrl.trimEnd('/') +
                    "/Items?userId=$userId&Filters=IsResumable&Recursive=true&IsPlayed=false" +
                    "&IncludeItemTypes=Movie,Episode,Video&Limit=$JF_PAGE_SIZE&StartIndex=$startIndex" +
                    "&SortBy=DatePlayed&SortOrder=Descending&EnableImages=false" +
                    "&Fields=UserData,SeriesId,SeriesName,SeasonId,IndexNumber,ParentIndexNumber"
                val resp = httpGet(url) { jellyfinAuth(userToken) }.bodyOrNull<JellyfinPlayItemsResponse>("getResumeItemsAll") { status = it } ?: break
                if (resp.items.isEmpty()) break
                acc += resp.items
                startIndex += resp.items.size
                if (startIndex >= resp.totalRecordCount) break
            }
            acc
        }.toRead("getResumeItemsAll", emptyList(), status)
    }

    suspend fun getResumeItemsAll(baseUrl: String, userToken: String, userId: String): List<JellyfinPlayItem> =
        getResumeItemsAllRead(baseUrl, userToken, userId).value

    /**
     * R219 (FR-R219-2) — [getRecentlyPlayed] in FULL, not one bounded history page. Continue Watching's
     * conflict rule (§3, "most recent activity wins") needs the true last-finished instant for every
     * series, not just the ones within an arbitrary pool — see the rule at the top of phase-R219's spec
     * (this replaced the `CONTINUE_RECENCY_POOL` constant that violated it). `EnableImages=false` halves
     * the payload (measured live: 1.89 MB → 0.97 MB for 1104 episodes).
     */
    suspend fun getRecentlyPlayedAllRead(baseUrl: String, userToken: String, userId: String): JellyfinRead<List<JellyfinPlayItem>> {
        var status: Int? = null
        return runCatching {
            // DEB-5541 (FR-R219-2, R231) — page 1 names TotalRecordCount, the rest are read at most
            // [JF_PARALLEL_PAGES] at a time and joined in StartIndex order. One viewer's 1,944 finished items took
            // ten sequential 0.6–0.9 s pages and blew CONTINUE_TIMEOUT_MS's 6 s every refresh.
            suspend fun page(startIndex: Int): Pair<JellyfinPlayItemsResponse?, Int?> {
                var pageStatus: Int? = null
                // Phase 208 — migrated off /Users/{userId}/Items; see getResumeItems' comment.
                val url = baseUrl.trimEnd('/') +
                    "/Items?userId=$userId&Filters=IsPlayed&Recursive=true" +
                    "&IncludeItemTypes=Movie,Episode,Video&Limit=$JF_PAGE_SIZE&StartIndex=$startIndex" +
                    "&SortBy=DatePlayed&SortOrder=Descending&EnableImages=false" +
                    "&Fields=UserData,SeriesId,SeriesName,SeasonId,IndexNumber,ParentIndexNumber"
                val resp = httpGet(url) { jellyfinAuth(userToken) }.bodyOrNull<JellyfinPlayItemsResponse>("getRecentlyPlayedAll") { pageStatus = it }
                return resp to pageStatus
            }
            val (first, firstStatus) = page(0)
            if (first == null) {
                status = firstStatus
                return@runCatching emptyList<JellyfinPlayItem>()
            }
            val acc = first.items.toMutableList()
            if (first.items.isEmpty() || first.items.size >= first.totalRecordCount) return@runCatching acc
            // A short page that is not the last would leave a hole at the next fixed StartIndex: fail, never skip.
            check(first.items.size == JF_PAGE_SIZE) { "getRecentlyPlayedAll page 1 returned ${first.items.size} of $JF_PAGE_SIZE" }
            val gate = kotlinx.coroutines.sync.Semaphore(JF_PARALLEL_PAGES)
            val failed = kotlin.concurrent.AtomicInt(0)
            val rest = kotlinx.coroutines.coroutineScope {
                (JF_PAGE_SIZE until first.totalRecordCount step JF_PAGE_SIZE).map { start ->
                    async {
                        gate.withPermit {
                            if (failed.value != 0) return@withPermit null
                            page(start).also { if (it.first == null) failed.value = 1 }
                        }
                    }
                }.awaitAll()
            }
            for ((i, r) in rest.withIndex()) {
                val resp = r?.first
                if (resp == null) {
                    status = r?.second
                    break
                }
                val start = JF_PAGE_SIZE * (i + 1)
                val last = start + JF_PAGE_SIZE >= first.totalRecordCount
                check(resp.items.size == JF_PAGE_SIZE || (last && resp.items.isNotEmpty())) {
                    "getRecentlyPlayedAll page at $start returned ${resp.items.size} of $JF_PAGE_SIZE"
                }
                acc += resp.items
            }
            acc
        }.toRead("getRecentlyPlayedAll", emptyList(), status)
    }

    suspend fun getRecentlyPlayedAll(baseUrl: String, userToken: String, userId: String): List<JellyfinPlayItem> =
        getRecentlyPlayedAllRead(baseUrl, userToken, userId).value

    /**
     * R219 (FR-R219-3) — membership rule §2(c): an item touched (played at least once) within
     * [sinceEpochSeconds], even with no saved position and no finish. No Jellyfin filter expresses "has
     * been played" directly (verified against the live OpenAPI: `minDateLastSaved` exists,
     * `minDateLastPlayed` does not), so this reads `SortBy=DatePlayed&SortOrder=Descending` with NO
     * played filter and stops as soon as a page's DatePlayed crosses the window edge (or is null/absent,
     * meaning everything with real playback data has already been seen) — bounded by the window, not by
     * a row-count guess, per the rule at the top of phase-R219's spec.
     */
    suspend fun getRecentlyTouchedRead(baseUrl: String, userToken: String, userId: String, sinceEpochSeconds: Long): JellyfinRead<List<JellyfinPlayItem>> {
        var status: Int? = null
        return runCatching {
            val acc = mutableListOf<JellyfinPlayItem>()
            var startIndex = 0
            outer@ while (true) {
                // Phase 208 — migrated off /Users/{userId}/Items; see getResumeItems' comment.
                val url = baseUrl.trimEnd('/') +
                    "/Items?userId=$userId&Recursive=true&$NO_BOXSET_COLLAPSE&IncludeItemTypes=Movie,Episode,Video" +
                    "&Limit=$JF_PAGE_SIZE&StartIndex=$startIndex&SortBy=DatePlayed&SortOrder=Descending" +
                    "&EnableImages=false&Fields=UserData,SeriesId,SeriesName,SeasonId,IndexNumber,ParentIndexNumber"
                val resp = httpGet(url) { jellyfinAuth(userToken) }.bodyOrNull<JellyfinPlayItemsResponse>("getRecentlyTouched") { status = it } ?: break
                if (resp.items.isEmpty()) break
                for (item in resp.items) {
                    val ts = item.userData?.lastPlayedDate?.let { dev.jellystructure.util.isoToEpochSeconds(it) }
                    if (ts == null || ts < sinceEpochSeconds) break@outer
                    acc += item
                }
                startIndex += resp.items.size
                if (startIndex >= resp.totalRecordCount) break
            }
            acc
        }.toRead("getRecentlyTouched", emptyList(), status)
    }

    suspend fun getRecentlyTouched(baseUrl: String, userToken: String, userId: String, sinceEpochSeconds: Long): List<JellyfinPlayItem> =
        getRecentlyTouchedRead(baseUrl, userToken, userId, sinceEpochSeconds).value

    suspend fun startPlaybackSession(
        baseUrl: String,
        userToken: String,
        jellyfinId: String,
        positionTicks: Long,
        mediaSourceId: String,
        identity: JellyfinDeviceIdentity? = null,
        playSessionId: String? = null,
    ) = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/Sessions/Playing") {
            jellyfinAuth(userToken, identity)
            contentType(ContentType.Application.Json)
            setBody(jellyfinStartBody(jellyfinId, positionTicks, mediaSourceId, playSessionId))
        }
    }.let { if (it.isFailure) Logger.warn("Jellyfin startPlaybackSession failed: ${it.exceptionOrNull()?.message}") }

    /**
     * R56 — negotiate delivery with Jellyfin. POSTs a [deviceProfile] to PlaybackInfo; Jellyfin replies
     * per MediaSource whether it can direct-play, else returns a TranscodingUrl (e.g. for a burned-in
     * image subtitle). [subtitleStreamIndex] asks Jellyfin to Encode-burn that sub into the video.
     * [mediaSourceId] defaults to [itemId] (correct for VOD, where the item's own id is its default
     * media source) — pass null for Live TV channels, whose tuner/provider mints its own MediaSource
     * ids+OpenTokens that never match the channel id (R177: sending it made Jellyfin return no sources).
     */
    suspend fun getPlaybackInfo(
        baseUrl: String,
        userToken: String,
        userId: String,
        itemId: String,
        capabilities: ClientCapabilities = ClientCapabilities(),
        subtitleStreamIndex: Int? = null,
        identity: JellyfinDeviceIdentity? = null,
        mediaSourceId: String? = itemId,
        /** Phase 253 (FR-253-1) — the audio track a transcode must carry; null = Jellyfin's default. */
        audioStreamIndex: Int? = null,
        /** Phase 279 — a song: [audioDeviceProfile] instead of the video one. */
        audio: Boolean = false,
        /** 308 (FR-308-4) — the bitrate this device's own measurements say its path carries with headroom; null = none. */
        throughputCapBps: Long? = null,
        /** DEB-2205 (FR-3) — a client that reports decode health: per codec family, the video bits/s its decode failed at. */
        decodeFailed: Map<String, Long> = emptyMap(),
        /** DEB-3642 (FR-4) — the file's header is broken: direct play AND direct stream off for this negotiation (per file, never stored on the device). */
        noDirect: Boolean = false,
        /** DEB-5531 (FR-279-12) — a song: the line's cap (0.8 × its figure); null = today's profile. */
        audioMaxBps: Long? = null,
    ): JellyfinPlaybackInfoResponse? = runCatching {
        val subBody = (subtitleStreamIndex?.let { ""","SubtitleStreamIndex":$it""" } ?: "") +
            (audioStreamIndex?.let { ""","AudioStreamIndex":$it""" } ?: "")
        val mediaSourceBody = (mediaSourceId?.let { ""","MediaSourceId":"$it"""" } ?: "") +
            // R351 (FR-R351-10) — the request's own channel limit too (PlaybackInfoDto.MaxAudioChannels), which
            // Jellyfin writes into the stream URL as `MaxAudioChannels`.
            (channelLimit(capabilities)?.let { ""","MaxAudioChannels":$it""" } ?: "")
        httpPost(baseUrl.trimEnd('/') + "/Items/$itemId/PlaybackInfo?UserId=$userId") {
            jellyfinAuth(userToken, identity)
            contentType(ContentType.Application.Json)
            setBody(playbackInfoBody(if (audio) audioDeviceProfile(capabilities, audioMaxBps) else deviceProfile(capabilities, throughputCapBps, decodeFailed), mediaSourceBody + subBody, noDirect))
        }.bodyOrNull<JellyfinPlaybackInfoResponse>("getPlaybackInfo")
    }.getOrElse { Logger.warn("Jellyfin getPlaybackInfo failed: ${it.message}"); null }

    suspend fun reportPlaybackProgress(
        baseUrl: String,
        userToken: String,
        jellyfinId: String,
        positionTicks: Long,
        isPaused: Boolean,
        mediaSourceId: String,
        identity: JellyfinDeviceIdentity? = null,
        playSessionId: String? = null,
        /** R357 (FR-R357-2) — the player's level (0–100) and mute, when its report carried them. */
        volumePercent: Int? = null,
        muted: Boolean? = null,
    ) = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/Sessions/Playing/Progress") {
            jellyfinAuth(userToken, identity)
            contentType(ContentType.Application.Json)
            setBody(jellyfinProgressBody(jellyfinId, positionTicks, isPaused, mediaSourceId, playSessionId, volumePercent, muted))
        }
    }.let {
        // Phase 219 (FR-219-1) — 210's rule: never swallow the caller's own cancellation as a "failure".
        it.exceptionOrNull()?.let { e -> if (e is kotlinx.coroutines.CancellationException) throw e }
        if (it.isFailure) Logger.warn("Jellyfin reportPlaybackProgress failed: ${it.exceptionOrNull()?.message}")
    }

    /** Phase 219 (FR-219-2) — the acknowledging form the PlaybackWriter retries on: true on a 2xx, false
     *  on any other answer, and every exception (including cancellation) propagates to the writer. */
    suspend fun postPlaybackProgress(
        baseUrl: String, userToken: String, jellyfinId: String, positionTicks: Long, isPaused: Boolean,
        mediaSourceId: String, identity: JellyfinDeviceIdentity? = null, playSessionId: String? = null,
        volumePercent: Int? = null, muted: Boolean? = null,   // R357 (FR-R357-2) — a queued report keeps them
    ): Boolean {
        val r = httpPost(baseUrl.trimEnd('/') + "/Sessions/Playing/Progress") {
            jellyfinAuth(userToken, identity)
            contentType(ContentType.Application.Json)
            setBody(jellyfinProgressBody(jellyfinId, positionTicks, isPaused, mediaSourceId, playSessionId, volumePercent, muted))
        }
        if (r.status.value !in 200..299) throw IllegalStateException("Jellyfin answered ${r.status.value} to a progress report")
        return true
    }

    /** Phase 219 (FR-219-2) — see [postPlaybackProgress]; the stop is the write that must land. */
    suspend fun postPlaybackStopped(
        baseUrl: String, userToken: String, jellyfinId: String, positionTicks: Long,
        mediaSourceId: String, identity: JellyfinDeviceIdentity? = null, playSessionId: String? = null,
    ): Boolean {
        val r = httpPost(baseUrl.trimEnd('/') + "/Sessions/Playing/Stopped") {
            jellyfinAuth(userToken, identity)
            contentType(ContentType.Application.Json)
            val psid = playSessionId?.let { ""","PlaySessionId":"$it"""" } ?: ""
            setBody("""{"ItemId":"$jellyfinId","PositionTicks":$positionTicks,"MediaSourceId":"$mediaSourceId"$psid}""")
        }
        if (r.status.value !in 200..299) throw IllegalStateException("Jellyfin answered ${r.status.value} to a stop report")
        return true
    }

    suspend fun stopPlaybackSession(
        baseUrl: String,
        userToken: String,
        jellyfinId: String,
        positionTicks: Long,
        mediaSourceId: String,
        identity: JellyfinDeviceIdentity? = null,
        playSessionId: String? = null,
    ) = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/Sessions/Playing/Stopped") {
            jellyfinAuth(userToken, identity)
            contentType(ContentType.Application.Json)
            val psid = playSessionId?.let { ""","PlaySessionId":"$it"""" } ?: ""
            setBody("""{"ItemId":"$jellyfinId","PositionTicks":$positionTicks,"MediaSourceId":"$mediaSourceId"$psid}""")
        }
    }.let {
        it.exceptionOrNull()?.let { e -> if (e is kotlinx.coroutines.CancellationException) throw e }   // Phase 219 (FR-219-1)
        if (it.isFailure) Logger.warn("Jellyfin stopPlaybackSession failed: ${it.exceptionOrNull()?.message}")
    }

    /**
     * Phase 180 (FR-180-2) — releases an in-flight transcode for [playSessionId], which must be
     * Jellyfin's OWN play-session id (the top-level `PlaySessionId` [getPlaybackInfo] returns,
     * carried through from [JellyfinPlaybackInfoResponse.playSessionId]) — NOT jellystructure's
     * deterministic bookkeeping id ([dev.jellystructure.tv.playSessionIdFor]), which is a different
     * namespace Jellyfin's transcode manager never sees. [deviceId] must likewise be the
     * `identity.deviceId` used for the stream/PlaybackInfo request that produced this play session, not
     * the raw jellystructure device id.
     *
     * Confirmed against the live 10.11.11 OpenAPI document (2026-08-28): `DELETE
     * /Videos/ActiveEncodings` (operationId `StopEncodingProcess`) takes exactly these two query params,
     * both required, and returns 204 with no body — including, per its own C# implementation, when no
     * matching encode is found (a direct-play session, or one already torn down), so this is safe to call
     * unconditionally and needs no "was this actually transcoding" check upstream. Failure is logged and
     * swallowed, never surfaced to the caller — see this function's callers for why (a release must never
     * block or fail the user-visible stop).
     *
     * Takes [identity] rather than a bare device-id string: the query param must be byte-identical to
     * the `identity.deviceId` the original stream/PlaybackInfo request used, so deriving it here (instead
     * of trusting a second caller-supplied copy) removes an entire class of mismatch bug.
     */
    suspend fun stopActiveEncoding(
        baseUrl: String,
        userToken: String,
        identity: JellyfinDeviceIdentity,
        playSessionId: String,
    ) = runCatching {
        httpDelete(
            baseUrl.trimEnd('/') +
                "/Videos/ActiveEncodings?deviceId=${identity.deviceId.encodeURLParameter()}" +
                "&playSessionId=${playSessionId.encodeURLParameter()}",
        ) {
            jellyfinAuth(userToken, identity)
        }
    }.let { if (it.isFailure) Logger.warn("Jellyfin stopActiveEncoding failed: ${it.exceptionOrNull()?.message}") }

    /** Phase 110 (FR C.2) — registers this device as a remote-control target: makes the dashboard
     *  message button and cast/remote-control menu appear for its session, and Home Assistant's
     *  Jellyfin integration list it as a controllable media_player. Only takes effect while paired
     *  with an open session WebSocket (SupportsMediaControl + a live socket = an addressable session). */
    /** Phase 299 (FR-299-2) — [body] is `capabilitiesBody(declared)`: phase 110's registration for a device that
     *  declares nothing, its own list otherwise. */
    suspend fun postCapabilities(baseUrl: String, userToken: String, identity: JellyfinDeviceIdentity, body: String = dev.jellystructure.tv.LEGACY_CAPABILITIES) = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/Sessions/Capabilities/Full") {
            jellyfinAuth(userToken, identity)
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }.let { if (it.isFailure) Logger.warn("Jellyfin postCapabilities failed: ${it.exceptionOrNull()?.message}") }

    /** Phase 299 (FR-299-6) — `/Sessions`' raw body (the server token sees every session), or null on any failure. */
    suspend fun getSessionsBody(baseUrl: String, token: String, activeWithinSeconds: Int? = null): String? = runCatching {
        // DEB-8533 (FR-8) — the monitor's fallback poll asks for the sessions seen in the last 10 minutes only.
        val query = activeWithinSeconds?.let { "?ActiveWithinSeconds=$it" }.orEmpty()
        val r = httpGet(baseUrl.trimEnd('/') + "/Sessions" + query) { jellyfinAuth(token) }
        if (r.status.value in 200..299) r.bodyAsText() else null
    }.getOrNull()

    // Phase 208 (FR-208-3) — migrated off /Users/{userId}/PlayedItems/{itemId}. Jellyfin's own source
    // (Jellyfin.Api/Controllers/PlaystateController.cs) shows the legacy route's handler
    // (`MarkPlayedItemLegacy`) does nothing but call this exact modern handler with the same
    // parameters — same internal code path, not just a similar one — which is why this is trusted
    // without a live write test: firing a live write against the household to "verify" it would mutate
    // real watch-history data for a route this source reading already proves is identical, and no
    // jellyfin-demo credentials were available this session to test it there instead (FR-208-3's own
    // preferred target). Whoever verifies this live should use jellyfin-demo, never the household.
    suspend fun markPlayed(baseUrl: String, userToken: String, userId: String, jellyfinId: String) = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/UserPlayedItems/$jellyfinId?userId=$userId") {
            jellyfinAuth(userToken)
        }
    }.let { if (it.isFailure) Logger.warn("Jellyfin markPlayed failed: ${it.exceptionOrNull()?.message}") }

    /**
     * R343 (FR-R343-4) — set one item's watched flag and resume position in a single write. Needed after a
     * *Start over* clear: Jellyfin's playback session keeps the user data it read at start (the episode was
     * watched) and writes it back on the session's progress and stop reports, so the clear's unmark is undone
     * by the stop. Sent after the stop has landed, this is the last word. Verified live on 12.1 (2026-10-02).
     */
    // R375 (FR-R375-6) — [lastPlayedDate] too, optional: Jellyfin's SaveUserData applies only the fields a request
    // carries, so a date-only write (played and position null) moves nothing else. Absent ⇒ today's body, byte for byte.
    // Phase 316 (dev review 6) — [isFavorite]/[playCount] too, optional, for carrying a moved film's data over.
    suspend fun setUserData(baseUrl: String, userToken: String, userId: String, jellyfinId: String, played: Boolean?, positionTicks: Long?, lastPlayedDate: String? = null,
                            isFavorite: Boolean? = null, playCount: Int? = null): Boolean {
        val r = httpPost(baseUrl.trimEnd('/') + "/UserItems/$jellyfinId/UserData?userId=$userId") {
            jellyfinAuth(userToken)
            contentType(ContentType.Application.Json)
            setBody(userDataBody(played, positionTicks, lastPlayedDate, isFavorite, playCount))
        }
        if (r.status.value !in 200..299) throw IllegalStateException("Jellyfin answered ${r.status.value} to a user-data write")
        return true
    }

    suspend fun markUnplayed(baseUrl: String, userToken: String, userId: String, jellyfinId: String) = runCatching {
        httpDelete(baseUrl.trimEnd('/') + "/UserPlayedItems/$jellyfinId?userId=$userId") {
            jellyfinAuth(userToken)
        }
    }.let { if (it.isFailure) Logger.warn("Jellyfin markUnplayed failed: ${it.exceptionOrNull()?.message}") }

    // Bug fix — Ravilo's "My List": mirrors markPlayed/markUnplayed exactly, same REST shape
    // (`/Users/{id}/FavoriteItems/{itemId}`), for a feature whose write-through call never existed.
    // Phase 208 (FR-208-3) — migrated off /Users/{userId}/FavoriteItems/{itemId}; same reasoning and same
    // same-handler proof as markPlayed/markUnplayed above (UserLibraryController.cs's
    // `MarkFavoriteItemLegacy`/`UnmarkFavoriteItemLegacy` call the modern handlers directly).
    // ── Phase 279: a viewer's own music ──

    /** Every song (or album) this viewer has played, or marked a favourite ([filter] `IsPlayed` / `IsFavorite`),
     *  newest play first. Null when Jellyfin did not answer. */
    suspend fun getAudioUserItems(baseUrl: String, userToken: String, userId: String, filter: String, types: String = "Audio", limit: Int = 2000): List<JellyfinAudioUserItem>? = runCatching {
        val url = baseUrl.trimEnd('/') + "/Items?userId=$userId&Filters=$filter&Recursive=true&IncludeItemTypes=$types" +
            "&SortBy=DatePlayed&SortOrder=Descending&Limit=$limit&EnableImages=false&Fields=UserData"
        httpGet(url) { jellyfinAuth(userToken) }.bodyOrNull<JellyfinAudioUserItems>("getAudioUserItems")?.items
    }.getOrNull()

    /** FR-279-8 (dev review 6) — a song's lyrics as Jellyfin serves them (an embedded tag or a sidecar it read). */
    suspend fun getLyrics(baseUrl: String, userToken: String, itemId: String): JellyfinLyricDto? = runCatching {
        val resp = httpGet(baseUrl.trimEnd('/') + "/Audio/${itemId.encodeURLParameter()}/Lyrics") { jellyfinAuth(userToken) }
        if (!resp.status.isSuccess()) null else resp.bodyOrNull<JellyfinLyricDto>("getLyrics")
    }.getOrNull()

    /** FR-279-2 — Jellyfin's InstantMix around one song; the ids only, in Jellyfin's order. */
    suspend fun getInstantMix(baseUrl: String, userToken: String, userId: String, itemId: String, limit: Int = 25): List<String>? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/Items/${itemId.encodeURLParameter()}/InstantMix?userId=$userId&Limit=$limit&EnableImages=false") { jellyfinAuth(userToken) }
            .bodyOrNull<JellyfinAudioUserItems>("getInstantMix")?.items?.map { it.id }
    }.getOrNull()

    /** FR-279-3 — this viewer's playlists that hold music. */
    suspend fun getMusicPlaylists(baseUrl: String, userToken: String, userId: String): List<JellyfinPlaylistItem>? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/Items?userId=$userId&IncludeItemTypes=Playlist&Recursive=true&Fields=ChildCount&EnableImages=false&SortBy=SortName") { jellyfinAuth(userToken) }
            .bodyOrNull<JellyfinPlaylistItems>("getMusicPlaylists")?.items?.filter { it.mediaType == null || it.mediaType.equals("Audio", true) }
    }.getOrNull()

    /** The first [limit] entries of a playlist (their album ids make its cover mosaic). */
    suspend fun getPlaylistEntries(baseUrl: String, userToken: String, userId: String, playlistId: String, limit: Int = 12): List<JellyfinAudioUserItem>? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/Playlists/${playlistId.encodeURLParameter()}/Items?userId=$userId&Limit=$limit&EnableImages=false") { jellyfinAuth(userToken) }
            .bodyOrNull<JellyfinAudioUserItems>("getPlaylistEntries")?.items
    }.getOrNull()

    // ── DEB-2279: a viewer's playlist writes. Every call takes the VIEWER's token (callers pass `tvTokenForClient`, never
    //    the server key), so Jellyfin's own owner / CanEdit rules are what let a write through. ──

    private suspend fun statusOf(what: String, block: suspend () -> HttpResponse): Int? = try {
        block().status.value
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Logger.warn("Jellyfin $what failed: ${e.message}")
        null
    }

    /** FR-2 — `GET /Playlists/{id}/Users`: 200 means [userToken] is the playlist's owner, 403 means it is not. The status,
     *  or null when Jellyfin did not answer. */
    suspend fun playlistOwnerStatus(baseUrl: String, userToken: String, playlistId: String): Int? =
        statusOf("playlistOwnerStatus") { httpGet(baseUrl.trimEnd('/') + "/Playlists/${playlistId.encodeURLParameter()}/Users") { jellyfinAuth(userToken) } }

    /** FR-3 — `POST /Playlists`. The new playlist's id, or null on any failure. */
    suspend fun createPlaylist(baseUrl: String, userToken: String, userId: String, name: String, ids: List<String>): String? = try {
        val body = """{"Name":${name.jsonEscape()},"Ids":[${ids.joinToString(",") { it.jsonEscape() }}],"UserId":${userId.jsonEscape()},"MediaType":"Audio"}"""
        val r = httpPost(baseUrl.trimEnd('/') + "/Playlists") { jellyfinAuth(userToken); contentType(ContentType.Application.Json); setBody(body) }
        if (r.status.isSuccess()) r.bodyOrNull<JellyfinPlaylistCreated>("createPlaylist")?.id?.takeIf { it.isNotBlank() } else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Logger.warn("Jellyfin createPlaylist failed: ${e.message}")
        null
    }

    /** FR-11 — `POST /Playlists/{id}` with `Name` only. */
    suspend fun renamePlaylist(baseUrl: String, userToken: String, playlistId: String, name: String): Boolean =
        statusOf("renamePlaylist") {
            httpPost(baseUrl.trimEnd('/') + "/Playlists/${playlistId.encodeURLParameter()}") {
                jellyfinAuth(userToken); contentType(ContentType.Application.Json); setBody("""{"Name":${name.jsonEscape()}}""")
            }
        } in 200..299

    /** FR-5 — `POST /Playlists/{id}/Items?ids=`, appended with no de-duplication (the caller has done it). Sent in
     *  batches so a long queue never makes a request line Jellyfin refuses. False when any batch failed. */
    suspend fun addToPlaylist(baseUrl: String, userToken: String, userId: String, playlistId: String, ids: List<String>): Boolean {
        for (batch in ids.chunked(PLAYLIST_ADD_BATCH)) {
            val status = statusOf("addToPlaylist") {
                httpPost(baseUrl.trimEnd('/') + "/Playlists/${playlistId.encodeURLParameter()}/Items?userId=${userId.encodeURLParameter()}&ids=${batch.joinToString(",") { it.encodeURLParameter() }}") { jellyfinAuth(userToken) }
            }
            if (status !in 200..299) return false
        }
        return true
    }

    /** FR-9 — `DELETE /Playlists/{id}/Items?entryIds=`. */
    suspend fun removeFromPlaylist(baseUrl: String, userToken: String, playlistId: String, entryId: String): Boolean =
        statusOf("removeFromPlaylist") {
            httpDelete(baseUrl.trimEnd('/') + "/Playlists/${playlistId.encodeURLParameter()}/Items?entryIds=${entryId.encodeURLParameter()}") { jellyfinAuth(userToken) }
        } in 200..299

    /** FR-10 — `POST /Playlists/{id}/Items/{entryId}/Move/{newIndex}`. */
    suspend fun movePlaylistEntry(baseUrl: String, userToken: String, playlistId: String, entryId: String, newIndex: Int): Boolean =
        statusOf("movePlaylistEntry") {
            httpPost(baseUrl.trimEnd('/') + "/Playlists/${playlistId.encodeURLParameter()}/Items/${entryId.encodeURLParameter()}/Move/$newIndex") { jellyfinAuth(userToken) }
        } in 200..299

    /** FR-12 — `DELETE /Items/{id}`: Jellyfin lets the playlist's owner (or an administrator) delete it. */
    suspend fun deleteItem(baseUrl: String, userToken: String, itemId: String): Boolean =
        statusOf("deleteItem") { httpDelete(baseUrl.trimEnd('/') + "/Items/${itemId.encodeURLParameter()}") { jellyfinAuth(userToken) } } in 200..299

    // ── DEB-4074 (DEB-4032, FR-1/FR-2): Jellyfin collections (`BoxSet`). Unlike the playlist writes above, every call here
    //    takes the SERVER key, never a viewer's token. Each call was run against a throwaway jellyfin/jellyfin:12.1 (12.1.0). ──

    /** One page loop over `GET {query}`: every page, or null when any page failed (a half list would read as "the rest are gone"). */
    private suspend fun collectionItemPages(baseUrl: String, token: String, query: String, context: String): List<JellyfinItem>? {
        val base = baseUrl.trimEnd('/')
        val out = ArrayList<JellyfinItem>()
        var start = 0
        while (true) {
            val page = runCatching {
                httpGet("$base$query&EnableUserData=false&Limit=$JF_PAGE_SIZE&StartIndex=$start") { jellyfinAuth(token) }
                    .bodyOrNull<JellyfinItemsResponse>(context)
            }.getOrElse { e -> if (e is CancellationException) throw e; Logger.warn("Jellyfin $context failed: ${e.message}"); null } ?: return null
            out += page.items
            start += page.items.size
            if (page.items.isEmpty() || start >= page.totalRecordCount) break
        }
        return out
    }

    /** FR-1 list — `GET /Items?IncludeItemTypes=BoxSet&Recursive=true`: each collection's `Id` and `Name`; null on a failed read.
     *  Verified against Jellyfin 12.1.0, 2026-11-25. */
    suspend fun getCollections(baseUrl: String, token: String): List<JellyfinItem>? =
        collectionItemPages(baseUrl, token, "/Items?IncludeItemTypes=BoxSet&Recursive=true", "getCollections")?.filter { it.type == "BoxSet" }

    /**
     * FR-1 members — the films, series and music videos a collection holds; null on a failed read.
     * Verified against Jellyfin 12.1.0, 2026-11-25, and **not the spec's first wording**: with a server key (no user behind it)
     * `GET /Items?ParentId={id}` answers an empty list, so `Recursive=true` is required; and `Recursive` then also walks into a
     * member series' seasons and episodes, so the types are named. A member of any other type is not listed.
     */
    suspend fun getCollectionMembers(baseUrl: String, token: String, collectionId: String): List<JellyfinItem>? =
        collectionItemPages(baseUrl, token, "/Items?ParentId=${collectionId.encodeURLParameter()}&Recursive=true&IncludeItemTypes=Movie,Series,MusicVideo,Video", "getCollectionMembers")

    /**
     * FR-1 create — `POST /Collections?Name=…&Ids=…`: the new collection's id, or null on any failure. [ids] are sent in batches of
     * [PLAYLIST_ADD_BATCH]: the first with the create, the rest through [addToCollection]; a null after the first batch landed leaves
     * a collection behind, which the caller's next cache refresh shows. Verified against Jellyfin 12.1.0, 2026-11-25 (answers 200 `{"Id":…}`).
     */
    suspend fun createCollection(baseUrl: String, token: String, name: String, ids: List<String>): String? {
        val batches = ids.chunked(PLAYLIST_ADD_BATCH).ifEmpty { listOf(emptyList()) }
        val id = try {
            val r = httpPost(baseUrl.trimEnd('/') + "/Collections?Name=${name.encodeURLParameter()}" +
                (if (batches[0].isEmpty()) "" else "&Ids=${batches[0].joinToString(",") { it.encodeURLParameter() }}")) { jellyfinAuth(token) }
            if (r.status.isSuccess()) r.bodyOrNull<JellyfinPlaylistCreated>("createCollection")?.id?.takeIf { it.isNotBlank() } else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Logger.warn("Jellyfin createCollection failed: ${e.message}")
            null
        } ?: return null
        val rest = batches.drop(1).flatten()
        return if (rest.isEmpty() || addToCollection(baseUrl, token, id, rest)) id else null
    }

    /** FR-1 add — `POST /Collections/{id}/Items?Ids=…`, in batches like [addToPlaylist]; false when any batch failed.
     *  Verified against Jellyfin 12.1.0, 2026-11-25 (204). */
    suspend fun addToCollection(baseUrl: String, token: String, collectionId: String, ids: List<String>): Boolean {
        for (batch in ids.chunked(PLAYLIST_ADD_BATCH)) {
            val status = statusOf("addToCollection") {
                httpPost(baseUrl.trimEnd('/') + "/Collections/${collectionId.encodeURLParameter()}/Items?Ids=${batch.joinToString(",") { it.encodeURLParameter() }}") { jellyfinAuth(token) }
            }
            if (status !in 200..299) return false
        }
        return true
    }

    /** FR-1 remove — `DELETE /Collections/{id}/Items?Ids=…`, in batches; false when any batch failed. Only the link goes: the
     *  titles are untouched. Verified against Jellyfin 12.1.0, 2026-11-25 (204). */
    suspend fun removeFromCollection(baseUrl: String, token: String, collectionId: String, ids: List<String>): Boolean {
        for (batch in ids.chunked(PLAYLIST_ADD_BATCH)) {
            val status = statusOf("removeFromCollection") {
                httpDelete(baseUrl.trimEnd('/') + "/Collections/${collectionId.encodeURLParameter()}/Items?Ids=${batch.joinToString(",") { it.encodeURLParameter() }}") { jellyfinAuth(token) }
            }
            if (status !in 200..299) return false
        }
        return true
    }

    /**
     * FR-1 rename — reads the collection's FULL item (`GET /Items/{id}?userId=`), changes `Name`, and sends the whole item back to
     * `POST /Items/{id}`: Jellyfin replaces the item with whatever it is given, so a partial body would blank the rest. False on any
     * failure, and when the item is not a `BoxSet` (a rename never touches a title). Verified against Jellyfin 12.1.0, 2026-11-25:
     * `GET /Items/{id}` with no `userId` answers 400, and the rename answers 204 with the members kept.
     * [userId] is any Jellyfin user: the read needs a user context, the server key has none.
     */
    suspend fun renameCollection(baseUrl: String, token: String, userId: String, collectionId: String, name: String): Boolean {
        val base = baseUrl.trimEnd('/')
        val item = try {
            httpGet("$base/Items/${collectionId.encodeURLParameter()}?userId=${userId.encodeURLParameter()}") { jellyfinAuth(token) }
                .bodyOrNull<kotlinx.serialization.json.JsonObject>("renameCollection")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Logger.warn("Jellyfin renameCollection failed: ${e.message}")
            null
        } ?: return false
        if ((item["Type"] as? kotlinx.serialization.json.JsonPrimitive)?.content != "BoxSet") return false
        val renamed = kotlinx.serialization.json.JsonObject(item + ("Name" to kotlinx.serialization.json.JsonPrimitive(name)))
        return statusOf("renameCollection") {
            httpPost("$base/Items/${collectionId.encodeURLParameter()}") { jellyfinAuth(token); contentType(ContentType.Application.Json); setBody(renamed.toString()) }
        } in 200..299
    }

    /**
     * FR-2 — the one way a collection is deleted. `DELETE /Items/{id}` deletes a film's or series' FILES when the id is a title's, so
     * this reads the item first and sends the `DELETE` only when it is there and its `Type` is `BoxSet`. A film's id, a series' id
     * and an unknown id send none. [deleteItem] is a viewer's playlist call and is never used for a collection. Verified against
     * Jellyfin 12.1.0, 2026-11-25: deleting a `BoxSet` answers 204 and leaves its films and their files.
     */
    suspend fun deleteCollection(baseUrl: String, token: String, collectionId: String): CollectionDeleteResult {
        val wanted = collectionId.replace("-", "")
        if (wanted.isBlank()) return CollectionDeleteResult.NOT_FOUND
        val read = try {
            httpGet(baseUrl.trimEnd('/') + "/Items?Ids=${collectionId.encodeURLParameter()}&EnableUserData=false") { jellyfinAuth(token) }
                .bodyOrNull<JellyfinItemsResponse>("deleteCollection")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Logger.warn("Jellyfin deleteCollection failed: ${e.message}")
            null
        } ?: return CollectionDeleteResult.FAILED
        // The id is matched, not trusted: 12.1 ignores some filters and answers with the whole library (the `Path` one did, DEB-1252).
        val item = read.items.firstOrNull { it.id.replace("-", "").equals(wanted, ignoreCase = true) } ?: return CollectionDeleteResult.NOT_FOUND
        if (item.type != "BoxSet") {
            Logger.warn("Jellyfin deleteCollection refused: ${item.id} is a ${item.type}, not a collection")
            return CollectionDeleteResult.NOT_A_COLLECTION
        }
        val status = statusOf("deleteCollection") { httpDelete(baseUrl.trimEnd('/') + "/Items/${item.id.encodeURLParameter()}") { jellyfinAuth(token) } }
        return if (status in 200..299) CollectionDeleteResult.DELETED else CollectionDeleteResult.FAILED
    }

    suspend fun markFavorite(baseUrl: String, userToken: String, userId: String, jellyfinId: String) = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/UserFavoriteItems/$jellyfinId?userId=$userId") {
            jellyfinAuth(userToken)
        }
    }.let { if (it.isFailure) Logger.warn("Jellyfin markFavorite failed: ${it.exceptionOrNull()?.message}") }

    suspend fun unmarkFavorite(baseUrl: String, userToken: String, userId: String, jellyfinId: String) = runCatching {
        httpDelete(baseUrl.trimEnd('/') + "/UserFavoriteItems/$jellyfinId?userId=$userId") {
            jellyfinAuth(userToken)
        }
    }.let { if (it.isFailure) Logger.warn("Jellyfin unmarkFavorite failed: ${it.exceptionOrNull()?.message}") }

    suspend fun getItemDetail(
        baseUrl: String,
        userToken: String,
        userId: String,
        jellyfinId: String,
    ): JellyfinItemDetail? = runCatching {
        // Phase 208 — migrated off /Users/{userId}/Items/{itemId}; verified live 2026-09-13,
        // byte-identical response on this exact query shape.
        val url = baseUrl.trimEnd('/') +
            "/Items/$jellyfinId?userId=$userId&Fields=UserData,RunTimeTicks,MediaStreams,MediaSources"
        httpGet(url) { jellyfinAuth(userToken) }
            .bodyOrNull<JellyfinItemDetail>("getItemDetail")
    }.let { result ->
        if (result.isFailure) Logger.warn("Jellyfin getItemDetail failed: ${result.exceptionOrNull()?.message}")
        result.getOrNull()
    }

    /**
     * Phase 179 (FR-179-1) — like [getItemDetail], but no `/Users/{userId}` context: only `MediaStreams`
     * is needed to find text-subtitle streams to pre-warm, and the pipeline has no per-device user to
     * scope the call to (it runs once for the library, not once per viewer).
     *
     * Phase 207 correction: this used to call `/Items/{id}?Fields=MediaStreams` with the admin token,
     * which 400s — a route needing a user context answers 400, not 401/403, when none is named (see
     * [getItem]'s comment). It ran unnoticed since Phase 179 shipped: 285 failing calls/run, all logged,
     * none read as a bug because "0 subtitle stream(s) warmed" looks identical to "nothing needed
     * warming." Now uses the same `Ids=` list-endpoint shape [getItem] uses, which needs no user
     * context at all — verified live, 2026-09-13.
     */
    suspend fun getItemMediaStreams(
        baseUrl: String,
        token: String,
        jellyfinId: String,
    ): JellyfinItemDetail? = runCatching {
        val url = baseUrl.trimEnd('/') + "/Items?Ids=$jellyfinId&Fields=MediaStreams"
        httpGet(url) { jellyfinAuth(token) }
            .bodyOrNull<JellyfinItemDetailsResponse>("getItemMediaStreams")?.items?.firstOrNull()
    }.let { result ->
        if (result.isFailure) Logger.warn("Jellyfin getItemMediaStreams failed: ${result.exceptionOrNull()?.message}")
        result.getOrNull()
    }

    /**
     * Phase 207 (FR-207-2) — the per-series sibling of [getItemMediaStreams]: one request returns
     * `MediaStreams` for every episode Jellyfin knows about, rather than one sequential call per episode
     * (285 calls / 14s for one series, observed in production before this phase). No user context
     * needed, same reasoning as [getSeriesEpisodesMeta]'s `/Shows/{seriesId}/Episodes` shape. Returns
     * `null` only when the Jellyfin call itself failed — distinct from a successful call whose series
     * genuinely has zero episodes — so the caller can tell "nothing to warm" from "could not tell"
     * (FR-207-3), which is the exact distinction this phase exists to draw.
     */
    suspend fun getSeriesEpisodesMediaStreams(
        baseUrl: String,
        token: String,
        seriesId: String,
    ): List<JellyfinEpisodeItem>? {
        val url = baseUrl.trimEnd('/') + "/Shows/$seriesId/Episodes?Fields=MediaStreams"
        val response = runCatching { httpGet(url) { jellyfinAuth(token) } }.getOrElse {
            Logger.warn("Jellyfin getSeriesEpisodesMediaStreams failed: ${it.message}")
            return null
        }
        return response.bodyOrNull<JellyfinEpisodesResponse>("getSeriesEpisodesMediaStreams")?.items
    }

    /** Phase 213 (FR-213-4) — [warmSubtitleExtraction]'s outcome, split so a caller can tell "Jellyfin
     *  is still busy on this file" (abandon the rest of this item's stream list — retrying immediately
     *  just queues another request behind the one still running) from an ordinary per-stream failure
     *  (safe to move on to the next stream). Collapsing both into one `Boolean` is the exact shape of
     *  the 2026-09-15 incident's §2.2 defect: a timeout advanced to the next index instead of stopping. */
    sealed interface WarmResult {
        data object Success : WarmResult
        data object TimedOut : WarmResult
        data class Failed(val reason: String?) : WarmResult
    }

    /**
     * Phase 179 (FR-179-1) — hits the exact URL [dev.jellystructure.tv.PlaybackService.buildSubtracks]
     * builds for a real sideloaded text-subtitle track (`.../Subtitles/{index}/0/Stream.vtt`), ahead of
     * any real playback, so Jellyfin's own ffmpeg extraction (R183: measured 4m37s cold on a 26 GB file)
     * has already run and cached by the time a client actually asks — see the phase's Root cause §4 for
     * why a live client request can lose the race against Jellyfin extracting the same file a real
     * transcode is concurrently reading. The response body is discarded; only the side effect (Jellyfin's
     * own cache getting warmed) matters here.
     *
     * Phase 210 (FR-210-1) — returns whether the request actually succeeded, and does not catch
     * [CancellationException]: this call runs inside [PipelineStepPool]'s per-item [kotlinx.coroutines.withTimeout],
     * and a plain `runCatching` here used to swallow that timeout's cancellation exactly like the bug
     * [PipelineStepPool] itself already documents fixing at its own layer (Phase 182, FR-182-5) — silently
     * absorbing the cancellation instead of letting the deadline actually abandon the item, while every
     * remaining loop iteration in [PipelineStepOps.warmedCountOf] threw and was logged as an independent
     * "timeout" the instant it was reached.
     *
     * Phase 213 (FR-213-4) — [WarmResult.TimedOut] is reported distinctly from an ordinary
     * [WarmResult.Failed]: `OutboundHttp`'s shared client times out this call at 120 s
     * ([io.ktor.client.plugins.HttpRequestTimeoutException]), and a timeout means Jellyfin's own ffmpeg
     * is still running against this same file — the caller must stop issuing more requests against it,
     * not move on to the next stream index (the behaviour that built the 2026-09-15 backlog).
     */
    suspend fun warmSubtitleExtraction(baseUrl: String, token: String, jellyfinId: String, streamIndex: Int): WarmResult {
        // FR-239-1 — an ordinary outbound fetch with no reason to put a credential in a URL. The
        // token used to ride here as `api_key`, which 12.1 does not honour at all.
        val url = baseUrl.trimEnd('/') + "/Videos/$jellyfinId/$jellyfinId/Subtitles/$streamIndex/0/Stream.vtt"
        return try {
            httpGet(url) { jellyfinAuth(token) }
            WarmResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: io.ktor.client.plugins.HttpRequestTimeoutException) {
            Logger.warn("Jellyfin subtitle pre-warm timed out (item=$jellyfinId index=$streamIndex) — Jellyfin is still busy on this file")
            WarmResult.TimedOut
        } catch (e: Throwable) {
            Logger.warn("Jellyfin subtitle pre-warm failed (item=$jellyfinId index=$streamIndex): ${e.message}")
            WarmResult.Failed(e.message)
        }
    }

    /** Phase 273 (FR-273-6) — [warmSubtitleExtraction]'s request, keeping the body: the extracted subtitle's text,
     *  which becomes the file's timing reference. The same three outcomes, for the same reason (a timeout means
     *  Jellyfin is still reading this file; stop asking about it). */
    sealed interface SubtitleText {
        data class Text(val body: String) : SubtitleText
        data object TimedOut : SubtitleText
        data class Failed(val reason: String?) : SubtitleText
    }

    suspend fun fetchSubtitleText(baseUrl: String, token: String, jellyfinId: String, streamIndex: Int): SubtitleText {
        val url = baseUrl.trimEnd('/') + "/Videos/$jellyfinId/$jellyfinId/Subtitles/$streamIndex/0/Stream.vtt"
        return try {
            val r = httpGet(url) { jellyfinAuth(token) }
            if (r.status.isSuccess()) SubtitleText.Text(r.bodyAsText()) else SubtitleText.Failed("HTTP ${r.status.value}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: io.ktor.client.plugins.HttpRequestTimeoutException) {
            Logger.warn("Jellyfin subtitle fetch timed out (item=$jellyfinId index=$streamIndex) — Jellyfin is still busy on this file")
            SubtitleText.TimedOut
        } catch (e: Throwable) {
            SubtitleText.Failed(e.message)
        }
    }

    /**
     * R82: Fetch per-episode static metadata (id, runtime, season name) without a user context —
     * uses the admin token so this can be called at scan time without a paired user session.
     */
    suspend fun getSeriesEpisodesMeta(
        baseUrl: String,
        token: String,
        seriesId: String,
    ): List<JellyfinEpisodeItem> = runCatching {
        val url = baseUrl.trimEnd('/') +
            "/Shows/$seriesId/Episodes?Fields=RunTimeTicks,SeasonName,DateCreated,Path"
        httpGet(url) { jellyfinAuth(token) }
            .bodyOrNull<JellyfinEpisodesResponse>("getSeriesEpisodesMeta")?.items.orEmpty()
    }.let { result ->
        if (result.isFailure) Logger.warn("Jellyfin getSeriesEpisodesMeta failed: ${result.exceptionOrNull()?.message}")
        result.getOrDefault(emptyList())
    }

    /**
     * R83: Fetch per-user UserData for a batch of Jellyfin IDs in a single round-trip.
     * Caller must chunk large id lists (≤100) before calling; chunking is the caller's responsibility
     * so the Semaphore lives at the call site alongside other fan-out controls.
     */
    suspend fun getUserDataBulkRead(
        baseUrl: String,
        userToken: String,
        userId: String,
        jellyfinIds: List<String>,
        // DEB-7047 (FR-2) — false when the caller reads the ids in chunks and logs the whole read itself, once.
        logFailure: Boolean = true,
    ): JellyfinRead<List<JellyfinUserDataItem>> {
        var status: Int? = null
        return runCatching {
            if (jellyfinIds.isEmpty()) return@runCatching emptyList()
            val ids = jellyfinIds.joinToString(",")
            // Phase 208 — migrated off /Users/{userId}/Items; see getResumeItems' comment.
            val url = baseUrl.trimEnd('/') +
                "/Items?userId=$userId&Ids=$ids&Fields=UserData,RecursiveItemCount&Limit=${jellyfinIds.size}"
            val response = httpGet(url) { jellyfinAuth(userToken) }
            if (!logFailure && !response.status.isSuccess()) {
                status = response.status.value
                return@runCatching emptyList()
            }
            response.bodyOrNull<JellyfinUserDataItemsResponse>("getUserDataBulk") { status = it }?.items.orEmpty()
        }.toRead("getUserDataBulk", emptyList(), status, logFailure)
    }

    suspend fun getUserDataBulk(
        baseUrl: String,
        userToken: String,
        userId: String,
        jellyfinIds: List<String>,
    ): List<JellyfinUserDataItem> =
        getUserDataBulkRead(baseUrl, userToken, userId, jellyfinIds).value

    suspend fun getFavoriteItemIds(
        baseUrl: String,
        userToken: String,
        userId: String,
    ): Set<String> = runCatching {
        // Phase 208 — migrated off /Users/{userId}/Items; see getResumeItems' comment.
        val url = baseUrl.trimEnd('/') +
            "/Items?userId=$userId&Filters=IsFavorite&Recursive=true" +
            "&IncludeItemTypes=Movie,Series&Fields=Id&Limit=500"
        httpGet(url) { jellyfinAuth(userToken) }
            .bodyOrNull<JellyfinItemsResponse>("getFavoriteItemIds")?.items?.map { it.id }?.toSet().orEmpty()
    }.let { result ->
        if (result.isFailure) Logger.warn("Jellyfin getFavoriteItemIds failed: ${result.exceptionOrNull()?.message}")
        result.getOrDefault(emptySet())
    }

    // ── Phase 147 — Live TV ────────────────────────────────────────────────────────

    /** Dev-review addendum A: gate "Live TV available" on channel count > 0, NOT on this — an
     *  M3U/HLS-provider setup reports `Tuners:[]` yet serves channels fine. Kept for the raw
     *  IsEnabled flag only (Jellyfin's own Live TV kill switch). */
    suspend fun getLiveTvInfo(baseUrl: String, token: String): JellyfinLiveTvInfo? = runCatching {
        httpGet(baseUrl.trimEnd('/') + "/LiveTv/Info") { jellyfinAuth(token) }
            .bodyOrNull<JellyfinLiveTvInfo>("getLiveTvInfo")
    }.getOrElse { Logger.warn("Jellyfin getLiveTvInfo failed: ${it.message}"); null }

    suspend fun getLiveTvChannels(baseUrl: String, token: String): List<JellyfinLiveTvChannel> =
        getLiveTvChannelsOrNull(baseUrl, token, null).orEmpty()

    /**
     * DEB-2520 — the channels Jellyfin lists for [userId] (`?userId=`, which applies that account's tag and channel
     * policy), or all of them when [userId] is null. `null` when Jellyfin was unreachable or did not answer, so a caller
     * that filters by the answer can tell "the viewer has none" from "could not ask" and never caches the latter.
     */
    suspend fun getLiveTvChannelsOrNull(baseUrl: String, token: String, userId: String?): List<JellyfinLiveTvChannel>? = runCatching {
        val url = baseUrl.trimEnd('/') + "/LiveTv/Channels?EnableImages=true" + (userId?.let { "&userId=${it.encodeURLParameter()}" } ?: "")
        httpGet(url) { jellyfinAuth(token) }
            .bodyOrNull<JellyfinLiveTvChannelsResponse>("getLiveTvChannels")?.items
    }.let { result ->
        if (result.isFailure) Logger.warn("Jellyfin getLiveTvChannels failed: ${result.exceptionOrNull()?.message}")
        result.getOrNull()
    }

    /** Full-schedule guide fetch for the R177 EPG grid (addendum C — "On now"/channel bar don't need
     *  this; only the full guide grid does). [minStartUtc]/[maxStartUtc] are Jellyfin's expected
     *  ISO-8601 UTC bounds (e.g. `2026-07-10T00:00:00.000Z`). */
    suspend fun getLiveTvPrograms(
        baseUrl: String,
        token: String,
        channelIds: List<String>,
        minStartUtc: String,
        maxStartUtc: String,
    ): List<JellyfinLiveTvProgram> =
        getLiveTvProgramsOrNull(baseUrl, token, channelIds, minStartUtc, maxStartUtc).orEmpty()

    /** DEB-3066 — [getLiveTvPrograms] with `null` for "could not ask", so a caller can tell *none listed* from a Jellyfin that did not answer. */
    suspend fun getLiveTvProgramsOrNull(
        baseUrl: String,
        token: String,
        channelIds: List<String>,
        minStartUtc: String,
        maxStartUtc: String,
    ): List<JellyfinLiveTvProgram>? = runCatching {
        if (channelIds.isEmpty()) return@runCatching emptyList()
        val url = baseUrl.trimEnd('/') +
            "/LiveTv/Programs?ChannelIds=${channelIds.joinToString(",")}" +
            "&MinStartDate=${minStartUtc.encodeURLParameter()}&MaxStartDate=${maxStartUtc.encodeURLParameter()}"
        httpGet(url) { jellyfinAuth(token) }
            .bodyOrNull<JellyfinLiveTvProgramsResponse>("getLiveTvPrograms")?.items
    }.let { result ->
        if (result.isFailure) Logger.warn("Jellyfin getLiveTvPrograms failed: ${result.exceptionOrNull()?.message}")
        result.getOrNull()
    }

    /**
     * Dev-review addendum D — the live tuning handshake, a SIBLING to [getPlaybackInfo]/startPlayback,
     * not a branch of it: negotiate via the same `/Items/{id}/PlaybackInfo` (Live TV channels are
     * Items too) to get an `OpenToken`, then activate the tuner/provider stream via
     * `POST /LiveStreams/Open` — a MediaInfoController route, NOT under `/LiveTv/`. The returned
     * MediaSource's `Path` is the definitive playable
     * URL; its `LiveStreamId` (or the response's top-level `Id`) must be passed to [closeLiveStream].
     */
    suspend fun openLiveStream(
        baseUrl: String,
        userToken: String,
        userId: String,
        openToken: String,
        itemId: String,
        playSessionId: String? = null,
        capabilities: ClientCapabilities = ClientCapabilities(),
        identity: JellyfinDeviceIdentity? = null,
    ): JellyfinLiveStreamOpenResponse? = runCatching {
        // Bug fix: this is a MediaInfoController route, NOT under /LiveTv/ — Jellyfin 404s
        // "/LiveTv/LiveStreams/Open" (verified against server source). Real path is "/LiveStreams/Open".
        //
        // Bug fix: the server's OpenLiveStream action defaults ItemId to Guid.Empty when it's absent
        // from both the query string and this body — without a real channel id it can't resolve the
        // tuner/provider source and throws server-side, surfacing here as a generic
        // "400 Error processing request." (verified against server source: `ItemId = itemId ??
        // openLiveStreamDto?.ItemId ?? Guid.Empty`). PlaySessionId is carried over from the PlaybackInfo
        // call it followed, matching official clients' behavior.
        val psidBody = playSessionId?.let { ""","PlaySessionId":"$it"""" } ?: ""
        httpPost(baseUrl.trimEnd('/') + "/LiveStreams/Open") {
            jellyfinAuth(userToken, identity)
            contentType(ContentType.Application.Json)
            setBody("""{"OpenToken":"$openToken","UserId":"$userId","ItemId":"$itemId"$psidBody,"DeviceProfile":${deviceProfile(capabilities)}}""")
        }.bodyOrNull<JellyfinLiveStreamOpenResponse>("openLiveStream")
    }.getOrElse { Logger.warn("Jellyfin openLiveStream failed: ${it.message}"); null }

    suspend fun closeLiveStream(baseUrl: String, userToken: String, liveStreamId: String, identity: JellyfinDeviceIdentity? = null): Boolean = runCatching {
        httpPost(baseUrl.trimEnd('/') + "/LiveStreams/Close") {
            jellyfinAuth(userToken, identity)
            contentType(ContentType.Application.Json)
            setBody("""{"LiveStreamId":"$liveStreamId"}""")
        }.status.isSuccess()
    }.getOrElse { Logger.warn("Jellyfin closeLiveStream failed: ${it.message}"); false }

    /** R219 (FR-R219-2, was R186): pages to `TotalRecordCount` — a bounded `Limit` here is a pre-merge
     *  truncation (see the rule at the top of phase-R219's spec). Live example that motivated the
     *  original R186 fix: this user's NextUp TotalRecordCount was 54 while a `Limit=20` fetch returned
     *  20, so a series at position 41 was invisible on Home and in every channel row.
     *  `EnableImages=false` halves the payload; these images are never shown. */
    suspend fun getNextUpRead(baseUrl: String, userToken: String, userId: String): JellyfinRead<List<JellyfinPlayItem>> {
        var status: Int? = null
        return runCatching {
            val acc = mutableListOf<JellyfinPlayItem>()
            var startIndex = 0
            while (true) {
                val url = baseUrl.trimEnd('/') +
                    "/Shows/NextUp?UserId=$userId&Limit=$JF_PAGE_SIZE&StartIndex=$startIndex&EnableImages=false" +
                    "&Fields=UserData,SeriesId,SeriesName,SeasonId,IndexNumber,ParentIndexNumber"
                val resp = httpGet(url) { jellyfinAuth(userToken) }.bodyOrNull<JellyfinPlayItemsResponse>("getNextUp") { status = it } ?: break
                if (resp.items.isEmpty()) break
                acc += resp.items
                startIndex += resp.items.size
                if (startIndex >= resp.totalRecordCount) break
            }
            acc
        }.toRead("getNextUp", emptyList(), status)
    }

    suspend fun getNextUp(baseUrl: String, userToken: String, userId: String): List<JellyfinPlayItem> =
        getNextUpRead(baseUrl, userToken, userId).value
}

/**
 * Phase 110 — a per-device identity for the Jellyfin session bridge. Every Ravilo TV authenticating
 * under its OWN DeviceId (instead of the one shared `jellystructure-server-v01` every TV + the admin
 * server used before) is the root-cause fix for the paired-token 401 storm: Jellyfin prunes a
 * DeviceId's older tokens on every new login under that same id, so with one shared id, pairing a
 * second TV could invalidate the first TV's token. It also makes each TV show up as its own named
 * session in the Jellyfin dashboard instead of one anonymous "Jellystructure" session for all of them.
 *
 * Phase 141: [forDevice] folds in [DeviceData.jellyfinUserId] as well, so the identity is unique per
 * **(device, user)** rather than per physical device. Without this, two profiles signed in on the same
 * shared TV (R175 multi-user) would share one DeviceId, and the same pruning behaviour that motivated
 * this class in the first place would invalidate the first profile's token the moment the second one
 * signs in. The initial `POST /api/tv/login` auth call (before a `DeviceData` row exists) builds an
 * equivalent identity directly from `deviceId` + `username`.
 */
data class JellyfinDeviceIdentity(
    val deviceId: String,
    val deviceName: String,
    // Phase 224 (FR-224-3): the build the device last reported (R252). Null ⇒ the header carries no
    // Version at all, and Jellyfin keeps whatever it last learned for that device.
    val appVersion: String? = null,
) {
    companion object {
        fun forDevice(device: DeviceData): JellyfinDeviceIdentity =
            JellyfinDeviceIdentity("ravilo-${device.deviceId}-${device.jellyfinUserId}", device.displayName.ifBlank { "Ravilo TV" }, device.appVersion)
    }
}

/** What Jellyfin is told when a Ravilo client signs in without saying which build it is. */
internal const val UNKNOWN_CLIENT_VERSION = "0.0.0"

/** DEB-2279 — ids per `POST /Playlists/{id}/Items`: 100 × 32 hex stays far under Kestrel's 8 KB request line. */
private const val PLAYLIST_ADD_BATCH = 100

/**
 * Phase 310 (dev review item 6) — the body of Jellyfin's `POST /Sessions/Playing`. Jellyfin's `PlaybackStartInfo`
 * reads **`PositionTicks`** (inherited from `PlaybackProgressInfo`) into the session's last check-in position; it has no
 * `StartPositionTicks`, which is all this body used to send. So every Ravilo play was at an *unknown* position until its
 * first progress report landed, and Jellyfin's 5-minute idle stop then assumed *watched* (310's 13 items). Both are
 * sent: `PositionTicks` is the one Jellyfin reads; `StartPositionTicks` is kept, byte-compatible with what was there.
 */
internal fun jellyfinStartBody(jellyfinId: String, positionTicks: Long, mediaSourceId: String, playSessionId: String?): String {
    val psid = playSessionId?.let { ""","PlaySessionId":"$it"""" } ?: ""
    return """{"ItemId":"$jellyfinId","PositionTicks":$positionTicks,"StartPositionTicks":$positionTicks,"MediaSourceId":"$mediaSourceId","CanSeek":true$psid}"""
}

/**
 * The body of Jellyfin's `POST /Sessions/Playing/Progress`, for both the inline report and the 219 writer's. R357
 * (FR-R357-2): a report that carried the player's volume adds `VolumeLevel` (clamped 0–100) and `IsMuted`, which
 * Jellyfin shows as the session's `PlayState`; without them the body is byte for byte the pre-R357 one.
 */
internal fun jellyfinProgressBody(
    jellyfinId: String, positionTicks: Long, isPaused: Boolean, mediaSourceId: String, playSessionId: String?,
    volumePercent: Int? = null, muted: Boolean? = null,
): String {
    val psid = playSessionId?.let { ""","PlaySessionId":"$it"""" } ?: ""
    val volume = (volumePercent?.let { ""","VolumeLevel":${it.coerceIn(0, 100)}""" } ?: "") +
        (muted?.let { ""","IsMuted":$it""" } ?: "")
    return """{"ItemId":"$jellyfinId","PositionTicks":$positionTicks,"IsPaused":$isPaused,"MediaSourceId":"$mediaSourceId","EventName":"timeupdate"$psid$volume}"""
}

internal fun headerSafe(s: String): String = s.replace("\"", "'").replace("\n", " ").take(64)

/**
 * Phase 224 (FR-224-3) — the one place a Jellyfin identity becomes header text. A device identity emits
 * `Version` only when the device has reported one (10.11.11 `AuthorizationContext.cs:167-176`: a blank
 * Version leaves the stored value alone, a differing one updates it); no identity ⇒ the server's own.
 */
internal fun jellyfinIdentityHeader(identity: JellyfinDeviceIdentity?, versionRequired: Boolean = false): String {
    if (identity == null) return AUTH_HEADER
    // Phase 224 amendment (2026-09-17) — `AuthenticateByName` is the one call where Version is NOT
    // optional: it opens a NEW session, and 10.11.11 answers **400** to a header without one. A client
    // that sends no X-Ravilo-Version (every build before R252, any script) therefore could not sign in
    // at all, and the route reported the 400 as "Could not reach Jellyfin" (503). Found on production by
    // a dummy-credential probe. An authenticated call may still omit it (FR-224-3 stands).
    val reported = identity.appVersion?.trim()?.ifBlank { null } ?: if (versionRequired) UNKNOWN_CLIENT_VERSION else null
    val version = reported?.let { """, Version="${headerSafe(it)}"""" } ?: ""
    return """MediaBrowser Client="Ravilo", Device="${headerSafe(identity.deviceName)}", DeviceId="${headerSafe(identity.deviceId)}"$version"""
}

/** Canonical authenticated Jellyfin header — one place so no call site can drift (Phase 50). Phase 110:
 *  an [identity] swaps in a per-device Client/Device/DeviceId instead of the shared server identity.
 *  Phase 224 (FR-224-4): a call site that passes no identity still gets the device's own when the token
 *  is a device's — [DeviceIdentityRegistry] — so a device token never travels under `Device="Server"`. */
/**
 * Phase 239 (FR-239-3) — the ONE place a Jellyfin token becomes a query parameter.
 *
 * Only for URLs handed to a **player** — a Ravilo client's ExoPlayer/AVPlay, an admin `<video>`
 * element — which cannot attach a header. Everything the backend fetches on its own behalf uses
 * [jellyfinAuth] instead. This is a short list and it should stay short; `scripts/check-jellyfin-query-token.sh`
 * keeps it that way.
 *
 * The helper owns the **separator** as well as the name (dev review item 5): five call sites each
 * writing their own `?` or `&` is the half of the problem that actually breaks — one of them was a
 * multi-line string concatenation whose first character was `&`.
 *
 * ## The spelling, measured
 *
 * Jellyfin 12.1 no longer honours `api_key`. Measured live against jellyfin.example.net (12.1.0) on
 * 2026-09-20, on `/Users`, which is genuinely enforcing (401 with no credential):
 *
 * | query form | result |
 * |---|---|
 * | `api_key=<valid>`  | **401** |
 * | `apikey=<valid>`   | 200 |
 * | `ApiKey=<valid>`   | 200 |
 * | `apikey=<bogus>`   | 401 |
 *
 * So the name is `apikey`, matched case-insensitively — which is also what Jellyfin templates into its
 * own `TranscodingUrl` (`ApiKey=`, measured from a real `PlaybackInfo` on the same server, same day).
 * That settles a worry the dev review raised: Jellyfin is **not** handing out URLs its own server
 * refuses to authenticate.
 *
 * ## What a query parameter cannot carry
 *
 * The token and nothing else. `Client`, `Device`, `DeviceId` and `Version` live only in the
 * `Authorization` header. The URLs using this helper pass `DeviceId=` separately, which those
 * endpoints do read, but `Client`/`Device`/`Version` do not travel at all. So if Jellyfin ever
 * enforces on these routes, the request authenticates while giving the session **no client identity**
 * — and phase 110's dashboard name and R216's QoE attribution both depend on that identity. There is
 * no alternative for a `<video>` element, but nobody should later read "it authenticates now" as
 * "we're fine".
 */
internal fun withJellyfinToken(url: String, token: String): String {
    val sep = if (url.contains('?')) "&" else "?"
    return "$url${sep}apikey=$token"
}

// Phase 238 (dev review item 2) — widened from `private` to `internal` so [JellyfinSessionBridge],
// which owns its own HttpClient, can use it for the WebSocket upgrade. FR-238-1's justification —
// "exactly one place in the codebase where a Jellyfin credential becomes wire format" — is only true
// if the bridge calls this rather than hand-rolling the same header. Phase 239 needs it too.
internal fun HttpRequestBuilder.jellyfinAuth(token: String, identity: JellyfinDeviceIdentity? = null) {
    val resolved = identity ?: DeviceIdentityRegistry.identityFor(token)
    header("Authorization", """${jellyfinIdentityHeader(resolved)}, Token="$token"""")
}

/**
 * Deserialize the body only on a 2xx response. A non-2xx Jellyfin reply is often `text/plain`, which
 * `.body<T>()` can't parse as JSON — it throws `NoTransformationFoundException` (Phase 50). Log the
 * status + a snippet of the error body and return null so callers degrade gracefully instead.
 */
private suspend inline fun <reified T> HttpResponse.bodyOrNull(context: String): T? = bodyOrNull(context) { }

/** DEB-2675 (FR-7) — [bodyOrNull] that also hands the HTTP status of a non-2xx answer to [onFailure], so a caller can tell a 404 from a 500. */
private suspend inline fun <reified T> HttpResponse.bodyOrNull(context: String, onFailure: (Int) -> Unit): T? {
    if (!status.isSuccess()) {
        onFailure(status.value)
        val detail = runCatching { bodyAsText() }.getOrDefault("")
        Logger.warn("Jellyfin $context failed: ${status.value} ${detail.take(180)}")
        return null
    }
    return body()
}

/**
 * Phase 205 (FR-205-5) — the `runCatching { … }.let { if (isFailure) Logger.warn(…); getOrDefault(…) }`
 * idiom used across this file catches `CancellationException` the same as any other `Throwable` and
 * defaults instead of rethrowing it. That is not just a misleading log line: when an enclosing
 * `withTimeoutOrNull` cancels the caller (e.g. `buildCanonicalContinueList`'s shared 6s budget across
 * four concurrent fetches), a call using this idiom logged itself as a plain failure — "39 getNextUp
 * failures" in production for a call that measures 1.0s standalone — because the *other* three fetches
 * were slow and the group deadline fired. Swallowing cancellation also means this coroutine keeps
 * running to completion instead of actually stopping, which is what let a "6s budget" cost more than 6s
 * in practice whenever a sibling ignored its own cancellation this way.
 *
 * Scoped here to the four methods [buildCanonicalContinueList] uses concurrently — the ones the
 * investigation actually named — not applied file-wide; the other ~20 methods sharing this same idiom
 * have the identical latent issue and are a generalization candidate for whichever phase next touches
 * this file's error handling (Phase 208's route migration is the nearest candidate).
 */
private suspend fun <T> Result<T>.warnOnFailureOrDefault(context: String, default: T): T {
    exceptionOrNull()?.let { if (it is CancellationException) throw it }
    if (isFailure) Logger.warn("Jellyfin $context failed: ${exceptionOrNull()?.message}")
    return getOrDefault(default)
}

/**
 * DEB-2675 (FR-7) — what a user-scoped read the refreshers use answered: [value] is what the old signature returns (the pages read
 * so far, or the default after a throw), [failed] says it did not come back whole, and [status] is the HTTP status of a non-2xx
 * answer (`null` for a transport error). A failure is logged once, as before.
 */
class JellyfinRead<out T>(val value: T, val failed: Boolean = false, val status: Int? = null) {
    val notFound: Boolean get() = status == 404
}

private suspend fun <T> Result<T>.toRead(context: String, default: T, status: Int?, logFailure: Boolean = true): JellyfinRead<T> {
    exceptionOrNull()?.let { if (it is CancellationException) throw it }
    if (isFailure && logFailure) Logger.warn("Jellyfin $context failed: ${exceptionOrNull()?.message}")
    return JellyfinRead(getOrDefault(default), failed = isFailure || status != null, status = status)
}

private fun String.jsonEscape(): String =
    "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

/** R343 / R375 — the `POST /UserItems/{id}/UserData` body: only the fields given, in this order. Two non-null values
 *  and no date give exactly R343's `{"Played":…,"PlaybackPositionTicks":…}`. */
internal fun userDataBody(played: Boolean?, positionTicks: Long?, lastPlayedDate: String? = null, isFavorite: Boolean? = null, playCount: Int? = null): String =
    listOfNotNull(
        played?.let { "\"Played\":$it" },
        positionTicks?.let { "\"PlaybackPositionTicks\":$it" },
        lastPlayedDate?.let { "\"LastPlayedDate\":" + it.jsonEscape() },
        isFavorite?.let { "\"IsFavorite\":$it" },
        playCount?.let { "\"PlayCount\":$it" },
    ).joinToString(",", "{", "}")

/** DEB-4074 (FR-2) — what [JellyfinClient.deleteCollection] did. Only [DELETED] sent a `DELETE`. */
enum class CollectionDeleteResult { DELETED, NOT_A_COLLECTION, NOT_FOUND, FAILED }

/** DEB-7046 (FR-195-8) — what [JellyfinClient.lookupItem] learned: the item, "Jellyfin does not have it", or no answer. */
sealed interface ItemLookup {
    data class Found(val item: JellyfinItem) : ItemLookup
    data object Gone : ItemLookup
    data object Unavailable : ItemLookup
}

/** DEB-11501 — an extra read from Jellyfin, and whether it came from the `LocalTrailers` route (it is a `trailer` whatever its `ExtraType`). */
data class JellyfinExtraRead(val item: JellyfinExtraItem, val trailer: Boolean)
