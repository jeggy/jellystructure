package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.ui.desktop.DesktopEngines
import dev.jellystructure.ravilo.ui.desktop.DesktopPaths
import dev.jellystructure.ravilo.ui.desktop.MacNative
import java.net.NetworkInterface

/*
 * R329 (FR-R329-3) — what this Mac really decodes, asked of AVFoundation (`isPlayableExtendedMIMEType`) through the
 * Swift library: the Mac tells the server the truth (the R284/R302 rule). Without the library (Linux) nothing plays,
 * and the answers are the conservative ones.
 */

private fun playable(mime: String): Boolean = MacNative.lib?.ravilo_caps_playable(mime) == 1

private val hevc: Boolean by lazy { playable("video/mp4; codecs=\"hvc1.1.6.L150.90\"") }

/** R335 (FR-R335-7, D6) — mpv on Linux plays everything the household has, direct. */
private val mpv: Boolean by lazy { DesktopEngines.isMpv }

/** AAC and MP3 everywhere AVFoundation is; AC-3 and E-AC-3 where the probe says yes; never DTS or TrueHD. mpv: all of them. */
actual fun supportedAudioCodecs(): List<String> = audioCodecs

private val audioCodecs: List<String> by lazy {
    if (mpv) listOf("aac", "mp3", "ac3", "eac3", "dts", "truehd", "flac", "opus", "vorbis", "pcm_s16le", "pcm_s24le", "alac")
    else if (MacNative.lib == null) listOf("aac", "mp3")
    else listOfNotNull(
        "aac", "mp3",
        "ac3".takeIf { playable("audio/mp4; codecs=\"ac-3\"") },
        "eac3".takeIf { playable("audio/mp4; codecs=\"ec-3\"") },
    )
}

actual fun supportsHevcOverHls(): Boolean = mpv || hevc

actual fun supportedVideoCodecs(): List<String> = when {
    mpv -> listOf("h264", "hevc", "av1", "vp9", "mpeg4", "mpeg2video")
    hevc -> listOf("h264", "hevc")
    else -> listOf("h264")
}

/** AVPlayer plays no MKV: every film arrives as HLS (the Chromecast receiver's negotiation, unchanged). mpv direct-plays. */
actual fun playsOnlyHls(): Boolean = !mpv && MacNative.lib != null

actual fun playsHlsForAirPlay(): Boolean = false

/** FR-R329-4 — AVPlayer switches the composed master's audio renditions in place (R291). */
actual fun switchesHlsAudioRenditions(): Boolean = MacNative.lib != null

/** 308 — AVPlayer switches HLS variants on its own (it starts on the first listed one: the server lists its first
 *  guess first). mpv plays one variant and never switches, so it keeps one stream sized to the measurements. */
actual fun playsAdaptiveHls(): Boolean = !mpv && MacNative.lib != null

/** R335 (FR-R335-5) — mpv renders the container's own text and PGS tracks. */
actual fun supportsEmbeddedTextSubtitles(): Boolean = mpv

/** DEB-11353 — libavformat demuxes both Matroska WebVTT ids, so mpv lists the container's own track. */
actual fun supportsEmbeddedWebvttSubtitles(): Boolean = mpv
actual fun warmAudioRendition(index: Int) {}

/** AirPlay from the Mac is out of scope (R329 §Out of scope). */
actual val platformAirPlay: AirPlay? = null

/**
 * R329 — HDR is withheld by default on the AVPlayer path (FR-R329-14 "If it fails", DEB-7955): the claim made 313's
 * encoder serve a PQ HEVC master that AVPlayer refused with -1002 on an eligible XDR screen 4 of 4, so the viewer waited
 * ~25 s and got Jellyfin's 1080p. With no claim the server tone-maps to H.264 SDR. `-Dravilo.hdr=true` claims it again
 * (where the Mac decodes HEVC Main 10 and the screen is eligible) for a measurement. mpv always claims.
 * Earlier history: found live 2026-10-09 (M5 Mac): no HDR was ever
 * claimed (an 8-bit-frame caution from before the spike), so an HDR film always came as H.264 SDR. The frame path still
 * hands Skia 8-bit BGRA: `Player.swift` asks AVFoundation for Rec. 709 frames, so AVFoundation (not the server) maps the
 * HDR picture to the window — a 10-bit HEVC stream at the same bitrate, not a re-encoded 8-bit one. Dolby Vision stays
 * unclaimed (a profile 8 file rides its HDR10 base).
 */
actual fun detectHdrSupport(): HdrSupport = macHdrSupport(
    mpv = mpv,
    hevc = hevc,
    main10 = MacNative.lib != null && playable("video/mp4; codecs=\"hvc1.2.4.L150.B0\""),
    eligible = hdrEligible(),
    optIn = System.getProperty("ravilo.hdr") == "true",
)

/** R329 (found live 2026-10-09) — asked at every start: the screen the window is on can change. No answer ⇒ not eligible. */
private fun hdrEligible(): Boolean = runCatching { MacNative.lib?.ravilo_caps_hdr_eligible() == 1 }.getOrDefault(false)

/**
 * R335 (D5) — mpv tone-maps HDR10 and HLG to the window itself, so the file direct-plays and looks right.
 * R329 (found live 2026-10-09, evening) — AVPlayer drops every HDR variant of a master when it is not
 * [eligible] for HDR on this screen (an SDR monitor), so an HDR-only master would have nothing to play: claim HDR only
 * while it is.
 */
internal fun macHdrSupport(mpv: Boolean, hevc: Boolean, main10: Boolean, eligible: Boolean, optIn: Boolean): HdrSupport = when {
    mpv -> HdrSupport(hdr10 = true, hlg = true)
    optIn && hevc && main10 && eligible -> HdrSupport(hdr10 = true, hlg = true)
    else -> HdrSupport.NONE
}

/** Phase 185's honest *not measured yet*: the desktop never guesses a decoder ceiling (R329 dev review 10). */
actual fun detectDecoderLimits(): DecoderLimits = DecoderLimits.UNKNOWN

/**
 * FR-R328-3 — wired or Wi-Fi, from the interfaces that are up and carry an address. macOS names Wi-Fi `en0` on a
 * MacBook, so the name alone cannot tell; an interface whose display name says Wi-Fi/wireless/AirPort is Wi-Fi, any
 * other `en*`/`eth*` is wired. No speed is ever claimed (0 = unknown, the "never guess" rule).
 */
actual fun detectLinkState(): LinkState = runCatching {
    val up = NetworkInterface.getNetworkInterfaces().toList().filter { nif ->
        nif.isUp && !nif.isLoopback && !nif.isVirtual && nif.inetAddresses.toList().any { !it.isLinkLocalAddress && !it.isLoopbackAddress }
    }
    fun isWifi(nif: NetworkInterface): Boolean {
        val label = "${nif.name} ${nif.displayName}".lowercase()
        return listOf("wi-fi", "wifi", "wlan", "wireless", "airport", "wlp").any { it in label }
    }
    when {
        up.any(::isWifi) && up.none { !isWifi(it) && (it.name.startsWith("en") || it.name.startsWith("eth")) } -> LinkState("wifi", 0)
        up.any { it.name.startsWith("eth") || (it.name.startsWith("en") && !isWifi(it)) } -> LinkState("ethernet", 0)
        else -> LinkState.UNKNOWN
    }
}.getOrDefault(LinkState.UNKNOWN)

/** R379 — mpv and the Mac's AVPlayer decode AC-3 with their own libavcodec/CoreAudio; never Media3's FFmpeg extension. */
actual fun platformAudioDecoders(): List<String>? = null

/** R376 (FR-R376-5) — unchanged: the list every platform declared before. */
actual fun supportedContainers(): List<String> = BASE_CONTAINERS

/** R376 (FR-R376-3) — the player selects a direct-played file's own audio tracks. */
actual fun switchesAudioInFile(): Boolean = true

/** Phase 314b — not built for mpv or AVPlayer yet: the sidecar comes through Jellyfin's stream there. */
actual fun mergesExternalAudio(): Boolean = false

/** DEB-2205 — mpv and AVPlayer give no dropped-frame or frozen-picture signal that this app reads. */
actual fun reportsDecodeHealth(): Boolean = false

/**
 * DEB-3214 / DEB-3215 (FR-6, FR-9) — the Mac, and Linux on mpv's software renderer: the surface keeps the last frame it drew until the new
 * source draws one, so a replacement can run behind the picture. mpv in a native window of its own (`-Dravilo.video=gpu`) draws and clears
 * that window itself, so it holds nothing and a replacement there is shown as a start.
 */
actual fun holdsLastFrameAcrossSource(): Boolean = holdsLastFrame(DesktopPaths.isMac, DesktopEngines.isMpv, System.getProperty("ravilo.video"))

internal fun holdsLastFrame(isMac: Boolean, isMpv: Boolean, videoPath: String?): Boolean = isMac || (isMpv && videoPath != "gpu")

actual fun deviceMemoryClassMb(): Int = 0
