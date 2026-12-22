package dev.jellystructure.tv

import dev.jellystructure.shared.tv.ClientCapabilities

/**
 * R379 (owner decision 2026-10-08) — a device with no platform AC-3/E-AC-3 decoder gets that audio re-encoded by the
 * server, never decoded by the app's FFmpeg extension.
 *
 * Why: Media3's FFmpeg audio decoder (`ffmpeg_jni.cc`, jellyfin's 1.8.0+1) builds its resampler once, from the first
 * frame's channel layout. An AC-3 stream that changes channel count mid-file (5.1 → 2.0 → 5.1 at an advert or an
 * ident, common in TV captures) makes it read and write past its buffers: a native crash that takes the app with it
 * (a phone, 2026-10-07, four crashes at 0:35). R379's platform-first renderers fix that wherever the device decodes
 * AC-3 itself; this covers the devices that don't.
 *
 * The rule, on a device that reports [ClientCapabilities.platformAudioDecoders] (an app with R379; null = unchanged):
 * - every AC-3 family codec it does not decode itself leaves the declared audio list, so Jellyfin neither direct-plays
 *   it nor copies it into a transcode, and converts it instead (R297's `transcodeAudio` already intersects with the
 *   declared list);
 *
 * DEB-10047 (R379's amendment of 2026-12-22) — that is all of it. Until then an AC-3 play on an app that takes HEVC in
 * fMP4 HLS ([ClientCapabilities.hlsHevcCapable]) was also offered fMP4 (`hls_hevc`), so an HEVC picture was copied.
 * Jellyfin's fMP4 with a re-encoded AAC track starts its audio at a decode time of −2048 (the encoder's priming, kept by
 * `-copyts`), and Media3's fragmented-MP4 extractor refuses the first segment of every such play from 0:00 (`Top bit not
 * zero: -2048`, found on the lab TV). The negotiation for these devices is MPEG-TS again: an H.264 picture is copied in
 * it, an HEVC one is re-encoded (by our encoder where it runs, which reads `hls_hevc_capable` itself).
 */
internal val AC3_FAMILY = listOf("ac3", "eac3")

/** The AC-3 family codecs [c]'s device lacks a platform decoder for; empty for an app that does not report it. */
internal fun missingPlatformAudio(c: ClientCapabilities): Set<String> {
    val platform = c.platformAudioDecoders?.map { it.lowercase() }?.toSet() ?: return emptySet()
    return AC3_FAMILY.filterTo(LinkedHashSet()) { it !in platform }
}

/** The capabilities a play is negotiated with: [c] without the AC-3 family codecs its device cannot decode itself. */
internal fun forPlatformAudio(c: ClientCapabilities): ClientCapabilities {
    val missing = missingPlatformAudio(c)
    if (missing.isEmpty()) return c
    // A device that declares nothing keeps "declares nothing" (Jellyfin's defaults) — but every app that reports
    // its platform decoders also declares its codecs, so this is only a guard.
    if (c.audioCodecs.isEmpty()) return c
    return c.copy(audioCodecs = c.audioCodecs.filterNot { it.lowercase() in missing })
}
