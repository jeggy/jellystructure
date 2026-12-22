package dev.jellystructure.tv

import kotlin.math.roundToLong

/**
 * 308 — the picture adapts to the connection, and never stops to buffer.
 *
 * A transcode used to be one rendition at one bitrate, and Jellyfin set that bitrate to the SOURCE's (meidam's 4K DV7
 * REMUX became a 1080p H.264 stream at `-b:v 80889815` over a path his phone had measured at ~19 Mbps; it advanced at
 * 0.29× realtime). Jellyfin's own adaptive streaming cannot help (Build notes): it is off for any request from the
 * local network — and every request through this server is one — and where it is on, its "variants" are the same
 * job 2–4 Mbps apart under one play session.
 *
 * So the composed master (R291's `AudioRenditions`) lists a **ladder**: the best variant this device decodes, then the
 * rungs of [LADDER] beneath it. Each variant is Jellyfin's own transcode URL with its `VideoBitrate`, `MaxWidth` /
 * `MaxHeight` and its **own `PlaySessionId`** (Jellyfin keys a job's output on media · user agent · device · play
 * session, so two variants under one session would share — and serve — each other's segments). Jellyfin starts a
 * variant's ffmpeg only when a segment of it is asked for, at that segment (`-ss` to the segment's start, the same
 * path a seek takes), and kills a job nobody has read for 60 s; so only the variant the player reads encodes, plus
 * briefly the one it switched away from. The player chooses between them on its own, continuously (FR-308-2).
 *
 * Every number the decisions use is one this device measured itself (owner, 2026-10-05: *"whatever is between the
 * server and the client doesn't matter … only the real live test on the client"*): no address, no inside or outside,
 * no setting, no limit.
 */

/** One rung below the top: a picture height and a video bitrate (bits/s). */
internal data class LadderRung(val height: Int, val videoBps: Long)

/** 308 (FR-308-1) — the one ladder table. The top variant is the transcode Jellyfin negotiated, at [topVideoBps]. */
internal val LADDER: List<LadderRung> = listOf(
    LadderRung(1080, 12_000_000L),
    LadderRung(1080, 8_000_000L),
    LadderRung(720, 4_000_000L),
    LadderRung(480, 1_500_000L),
)

/** The top variant never asks for more than this (a 1080p H.264 at 80 Mbps looks like one at 20; it only costs). */
internal const val LADDER_TOP_CAP_BPS = 40_000_000L

/** A rung must sit clearly below the one above it to be worth a variant (and a job) of its own. */
private const val RUNG_GAP = 0.8

/**
 * 308 (FR-308-3/-4) — the share of the measured throughput a stream may use: the same headroom Media3's adaptive
 * selection keeps (its `bandwidthFraction`), so the first guess and the player's own choices agree.
 */
internal const val THROUGHPUT_HEADROOM = 0.7

/** How many of the device's latest HLS measurements count, and how old one may be. */
private const val MEASUREMENTS = 3
private const val MEASUREMENT_MAX_AGE_SEC = 30L * 86_400L

/** The variant planned for one rung: its Jellyfin URL, its own play session, its picture height and bitrate. */
internal data class LadderVariant(val url: String, val playSessionId: String, val height: Int, val videoBps: Long)

/**
 * The reasons Jellyfin gives for re-encoding the **picture** (`TranscodeReasons` in its URL). A transcode for the
 * audio or the container alone copies the video — its segments follow the source's keyframes, and a lower variant
 * would be a different encode cut at different boundaries — so it keeps today's single stream. A burned-in subtitle
 * re-encodes the picture too.
 */
private val VIDEO_REASONS = setOf(
    "ContainerBitrateExceedsLimit", "VideoCodecNotSupported", "VideoProfileNotSupported", "VideoLevelNotSupported",
    "VideoResolutionNotSupported", "VideoBitDepthNotSupported", "VideoFramerateNotSupported", "RefFramesNotSupported",
    "AnamorphicVideoNotSupported", "InterlacedVideoNotSupported", "VideoBitrateNotSupported", "UnknownVideoStreamInfo",
    "VideoRangeTypeNotSupported", "VideoCodecTagNotSupported", "SubtitleCodecNotSupported",
)

/**
 * 308 (FR-308-1) — does this Jellyfin transcode URL re-encode the picture (so a ladder of encodes is possible)?
 *
 * DEB-10253 — [sourceHasVideoBitrate] says whether Jellyfin knows the source picture's bitrate (a matroska file often has no
 * per-stream figure). Jellyfin's stream copy requires it under a `VideoBitrate` bound (`CanStreamCopyVideo`: no source bitrate
 * is a no, whatever the file's real bitrate), so a URL that bounds the picture of such a source is an encode, whatever
 * `TranscodeReasons` says. Found on a 515 kbps QA clip: `h264 -> h264_nvenc` at the take's 42 Mbps under a "copy kept" log.
 */
internal fun reencodesVideo(
    transcodingUrl: String, sourceCodec: String? = null, sourceRangeType: String? = null,
    sourceWidth: Int? = null, sourceHeight: Int? = null, sourceHasVideoBitrate: Boolean = true,
): Boolean {
    if (exceedsSizeCap(transcodingUrl, sourceWidth, sourceHeight)) return true
    if (!sourceHasVideoBitrate && queryParam(transcodingUrl, "VideoBitrate")?.toLongOrNull()?.let { it > 0 } == true) return true
    val reasons = queryParam(transcodingUrl, "TranscodeReasons")?.replace("%2C", ",", ignoreCase = true)?.split(',')?.map { it.trim() }.orEmpty()
    if (reasons.any { it in VIDEO_REASONS }) return true
    if (queryParam(transcodingUrl, "SubtitleMethod").equals("Encode", ignoreCase = true)) return true
    // Found on a Chromecast (2026-10-06): a Dolby Vision 7 film's reasons read only `AudioCodecNotSupported,
    // DirectPlayError`, yet Jellyfin re-encoded the picture to H.264 at the source's 80.9 Mbps — the receiver asked
    // for a codec the file is not in. A target codec list without the source's own codec means the picture is encoded.
    val targets = queryParam(transcodingUrl, "VideoCodec")?.replace("%2C", ",", ignoreCase = true)?.split(',')?.map { it.trim().lowercase() }.orEmpty()
    val src = sourceCodec?.lowercase()?.let { if (it == "h265") "hevc" else it }
    if (src != null && targets.isNotEmpty() && src !in targets) return true
    // Found on the same Chromecast with Saltwater Hall (2026-10-06): Dolby Vision 7 with an enhancement layer
    // (`DOVIWithEL`) under `VideoCodec=hevc,h264` — the source's codec is allowed, its range is not, and Jellyfin
    // tone-maps the picture to H.264 SDR. A source range missing from that codec's `{codec}-rangetype` list re-encodes.
    val ranges = src?.let { queryParam(transcodingUrl, "$it-rangetype") }?.replace("%2C", ",", ignoreCase = true)
        ?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }.orEmpty()
    return sourceRangeType != null && ranges.isNotEmpty() && sourceRangeType.lowercase() !in ranges
}

/** DEB-4541 (FR-1) — a path is proven for a video copy when its take is at least this many times the copy's stream bitrate. */
internal const val COPY_PROOF_FACTOR = 2

/** DEB-4541 (FR-1) — where a transcode that copies the picture goes: [toLadder] says our encoder, [text] is the decision's log words. */
internal data class VideoCopyRoute(val toLadder: Boolean, val text: String)

/**
 * DEB-4541 (FR-1) — a video copy to a player that adapts goes to our ladder unless the path is proven: the device's [takeBps] (309,
 * under any stall cap) is at least [COPY_PROOF_FACTOR] × [copyBps] (the source's video plus the negotiated audio) and no stall hold is
 * live ([stallHold]). Unproven means no record, a take under twice the copy, or a hold. An unknown [copyBps] proves nothing.
 *
 * DEB-5024 (FR-32) — a restream that asks for a bound ([belowBandwidthBps]: the stream that froze) never keeps the copy, whatever the
 * take says: the copy is the stream that froze, and the player has just shown the path cannot be trusted with it.
 */
internal fun videoCopyRoute(takeBps: Long?, copyBps: Long?, stallHold: Boolean, belowBandwidthBps: Long? = null): VideoCopyRoute {
    if (belowBandwidthBps != null) return VideoCopyRoute(true, "video copy → our ladder (a freeze recovery under ${belowBandwidthBps / 1000}k)")
    val copy = copyBps?.takeIf { it > 0 }
    val proven = !stallHold && takeBps != null && copy != null && takeBps >= COPY_PROOF_FACTOR * copy
    if (proven) return VideoCopyRoute(false, "video copy kept (take ${takeBps / 1000}k ≥ $COPY_PROOF_FACTOR × copy ${copy / 1000}k)")
    val why = when {
        stallHold -> "stall hold"
        takeBps == null -> "no record"
        copy == null -> "take ${takeBps / 1000}k, copy bitrate unknown"
        else -> "take ${takeBps / 1000}k < $COPY_PROOF_FACTOR × copy ${copy / 1000}k"
    }
    return VideoCopyRoute(true, "video copy → our ladder ($why)")
}

/**
 * DEB-3338 (FR-313-18) — is the source larger than the URL's own size cap? Found on a Mac (2026-11-01): a 3840×2160 HEVC
 * film under `MaxWidth=1920&MaxHeight=1080` with only audio and container reasons, which Jellyfin re-encodes (`h264_nvenc`,
 * `scale_cuda=w=1920:h=1080`) while `TranscodeReasons` reads as a copy. An unknown source size, or no cap, is false.
 */
internal fun exceedsSizeCap(transcodingUrl: String, sourceWidth: Int?, sourceHeight: Int?): Boolean {
    val maxW = queryParam(transcodingUrl, "MaxWidth")?.toIntOrNull()?.takeIf { it > 0 }
    val maxH = queryParam(transcodingUrl, "MaxHeight")?.toIntOrNull()?.takeIf { it > 0 }
    return (maxW != null && sourceWidth != null && sourceWidth > maxW) || (maxH != null && sourceHeight != null && sourceHeight > maxH)
}

/**
 * DEB-3338 (FR-313-18) — the tallest rung box a play may get when it reaches our encoder **only** through the size-cap
 * rule and the device declared a picture ceiling (`max_h264_width/height`): that ceiling is the only size it answered
 * for. Null for a device that declared none (its family's own rungs) and for a play that re-encodes for any other reason.
 */
internal fun sizeCapRungBox(
    transcodingUrl: String, sourceCodec: String?, sourceRangeType: String?, sourceWidth: Int?, sourceHeight: Int?,
    declaredWidth: Int, declaredHeight: Int,
): Int? {
    if (declaredWidth <= 0 || declaredHeight <= 0) return null
    if (!exceedsSizeCap(transcodingUrl, sourceWidth, sourceHeight)) return null
    if (reencodesVideo(transcodingUrl, sourceCodec, sourceRangeType)) return null
    return listOf(2160, 1440, 1080, 720).firstOrNull { it <= declaredHeight && boxWidth(it) <= declaredWidth } ?: 480
}

/**
 * 308 (FR-308-1) — the top variant's video bitrate: the source's own (Jellyfin never encodes above it), else what
 * Jellyfin negotiated, never above [LADDER_TOP_CAP_BPS] nor above the device's decode ceiling × 0.9 (Phase 177's
 * margin). Null when nothing is known — then there is no ladder.
 */
internal fun topVideoBps(negotiatedBps: Long?, sourceBps: Long?, ceilingBps: Long?): Long? {
    val base = sourceBps?.takeIf { it > 0 } ?: negotiatedBps?.takeIf { it > 0 } ?: return null
    var top = minOf(base, LADDER_TOP_CAP_BPS)
    ceilingBps?.takeIf { it > 0 }?.let { top = minOf(top, (it * 0.9).roundToLong()) }
    return top
}

/** 308 (FR-308-1) — the rungs under a top of [topBps] at [topHeight]: lower, no taller, and decodable. */
internal fun lowerRungs(topBps: Long, topHeight: Int, ceilingBps: Long?): List<LadderRung> =
    LADDER.filter { r ->
        r.videoBps < topBps * RUNG_GAP && r.height <= topHeight && (ceilingBps == null || ceilingBps <= 0 || r.videoBps <= ceilingBps * 0.9)
    }.fold(mutableListOf()) { acc, r -> if (acc.isEmpty() || r.videoBps < acc.last().videoBps * RUNG_GAP) acc.add(r); acc }

/** One query parameter of [url] (case-insensitive name), or null. */
internal fun queryParam(url: String, name: String): String? =
    url.substringAfter('?', "").split('&').firstOrNull { it.substringBefore('=').equals(name, ignoreCase = true) }
        ?.substringAfter('=', "")

/** [url] with each of [params] set (replacing a parameter of the same name, case-insensitively, or appended). */
internal fun withQuery(url: String, params: Map<String, String>): String {
    val path = url.substringBefore('?')
    val parts = url.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.toMutableList()
    for ((k, v) in params) {
        val i = parts.indexOfFirst { it.substringBefore('=').equals(k, ignoreCase = true) }
        if (i >= 0) parts[i] = "$k=$v" else parts.add("$k=$v")
    }
    return if (parts.isEmpty()) path else path + "?" + parts.joinToString("&")
}

/**
 * 308 (FR-308-1) — one variant's Jellyfin URL: the negotiated [template] with its own bitrate, play session and — for
 * a rung below the top — its picture box (16:9 around [LadderRung.height]; Jellyfin keeps the aspect inside it).
 */
internal fun variantUrl(template: String, playSessionId: String, videoBps: Long, height: Int?): String =
    withQuery(template, buildMap {
        put("VideoBitrate", videoBps.toString())
        put("PlaySessionId", playSessionId)
        if (height != null) {
            put("MaxHeight", height.toString())
            put("MaxWidth", ((height * 16 + 8) / 9).let { it + (it and 1) }.toString())
        }
    })

/** The play session of a ladder's [index]th variant (0 = the top) under Jellyfin's own [jellyfinPlaySessionId]. */
internal fun variantSession(jellyfinPlaySessionId: String, index: Int): String = "${jellyfinPlaySessionId}v$index"

/** One QoE row as the throughput rule reads it. [samples]: the transfers the estimate rests on (null: the player
 *  doesn't count them, i.e. an older app). */
internal data class ThroughputSample(val bandwidthBps: Long?, val directPlay: Boolean, val updatedAtSec: Long, val samples: Int? = null)

/**
 * 309 (FR-309-13) — the numbers a player reports before it has measured anything: Media3 1.8.0's
 * `DefaultBandwidthMeter` initial estimates (its Wi-Fi, 2G, 3G, 4G, 5G-NSA and 5G-SA tables, `DEFAULT_INITIAL_BITRATE_ESTIMATE`
 * 1 Mbps, which is also Shaka's default) and hls.js's `abrEwmaDefaultEstimate` (500 kbps). A Pixel on a 680 Mbps Wi-Fi
 * link was capped at 2.37 Mbps on 2026-10-07 because 4 300 000, Media3's Wi-Fi guess, had been stored as its
 * measurement. A real estimate equal to one of these to the bit is practically impossible. Same list as 72.sqm.
 */
internal val KNOWN_BANDWIDTH_GUESSES: Set<Long> = setOf(
    4_300_000, 3_200_000, 2_400_000, 1_700_000, 860_000,
    1_500_000, 980_000, 750_000, 520_000, 290_000,
    2_000_000, 1_300_000, 1_000_000, 610_000,
    2_500_000, 1_200_000, 970_000, 680_000,
    4_700_000, 2_800_000, 2_100_000,
    2_700_000, 1_600_000,
    500_000,
)

/** 309 (FR-309-13) — fewer transfers than this and the estimate is still the meter's guess. */
internal const val MIN_BANDWIDTH_SAMPLES = 3

/** 309 (FR-309-13) — a sample that is a measurement: HLS, positive, not a known guess, resting on enough transfers. */
internal fun isRealMeasurement(s: ThroughputSample): Boolean {
    val bps = s.bandwidthBps ?: return false
    if (s.directPlay || bps <= 0L) return false
    if (s.samples != null) return s.samples >= MIN_BANDWIDTH_SAMPLES
    return bps !in KNOWN_BANDWIDTH_GUESSES
}

/**
 * 308 (FR-308-3) — what this device has measured the path to carry: the median of its latest [MEASUREMENTS] bandwidth
 * estimates from **HLS** plays (R216's `bandwidth_estimate_bps`), at most 30 days old; null with none. A direct play's
 * estimate is left out: the player reads a file progressively and its meter reports the reading pace, not the path
 * (the household's LAN direct plays report 4–8 Mbps on a link its HLS plays measure at 200+).
 */
internal fun measuredThroughput(samples: List<ThroughputSample>, nowSec: Long): Long? {
    val real = samples.filter { isRealMeasurement(it) && nowSec - it.updatedAtSec <= MEASUREMENT_MAX_AGE_SEC }
        .sortedByDescending { it.updatedAtSec }
    if (real.isEmpty()) return null
    // 309 (FR-309-13) — a newer measurement from a player that counts its transfers replaces the older samples instead
    // of being averaged with them (an older app's samples may still hold a short play's warm-up figure).
    real.firstOrNull()?.takeIf { it.samples != null }?.let { return it.bandwidthBps }
    val recent = real.take(MEASUREMENTS).map { it.bandwidthBps!! }.sorted()
    return if (recent.size % 2 == 1) recent[recent.size / 2] else (recent[recent.size / 2 - 1] + recent[recent.size / 2]) / 2
}

/** 308 (FR-308-3/-4) — the bitrate a stream may use on that path: [THROUGHPUT_HEADROOM] of [measuredBps]. */
internal fun throughputBudget(measuredBps: Long?): Long? = measuredBps?.takeIf { it > 0 }?.let { (it * THROUGHPUT_HEADROOM).roundToLong() }

/**
 * 308 (FR-308-3) — the order the variants are listed in, as indexes into [bandwidths] (each variant's `BANDWIDTH`):
 * the first guess first — the best one inside [budget], else the lowest — then the rest from the top down. A player
 * that starts on the first listed variant (Safari/AVPlayer, hls.js) starts on the guess; one that starts from its own
 * estimate (Media3, Shaka) is seeded with the measurement itself. With no budget the top stays first, as today.
 */
internal fun startOrder(bandwidths: List<Long>, budget: Long?): List<Int> {
    val byBandwidth = bandwidths.indices.sortedByDescending { bandwidths[it] }
    if (budget == null || byBandwidth.isEmpty()) return byBandwidth
    val first = byBandwidth.firstOrNull { bandwidths[it] <= budget } ?: byBandwidth.last()
    return listOf(first) + byBandwidth.filter { it != first }
}

/** A variant line of a Jellyfin master: its `#EXT-X-STREAM-INF` tag and its URI as written. */
internal data class MasterVariant(val streamInf: String, val uri: String) {
    val bandwidth: Long get() = Regex("(?:^|[:,])BANDWIDTH=(\\d+)").find(streamInf)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    val height: Int? get() = Regex("RESOLUTION=\\d+x(\\d+)").find(streamInf)?.groupValues?.get(1)?.toIntOrNull()
}

/** The first variant of a Jellyfin master (Jellyfin may add a second line for the same stream with another level). */
internal fun firstVariant(master: String): MasterVariant? {
    val lines = master.lines()
    val i = lines.indexOfFirst { it.startsWith("#EXT-X-STREAM-INF:") }
    if (i < 0) return null
    val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: return null
    return MasterVariant(lines[i], uri.trim())
}

/** 308 (FR-308-5) — the variant a player last reported playing: its `BANDWIDTH`, picture height and switch counts. */
data class VariantNow(val bandwidthBps: Long, val height: Int?, val stepsDown: Int, val stepsUp: Int,
    /** 309 (FR-309-11) — the variant the play started on (its `BANDWIDTH`), so *Playing now* can say *→ … · climbing*. */
    val startBps: Long? = null)
