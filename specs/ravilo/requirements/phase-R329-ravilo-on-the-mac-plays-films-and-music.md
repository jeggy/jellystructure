# Phase R329 — Ravilo on the Mac plays films and music

> Owner, 2026-09-29: a Ravilo app for the Mac, its `.dmg` on every release (R331).

## Scope

Written 2026-09-29 (dev-authored) from `research-reports/ravilo-macos-desktop-app-2026-09-29.md` §3; **dev-reviewed
2026-09-29** against `main` `4c67e49f` (§Dev review). **Second of four** (R328 → **R329** → R330 → R331). **Builds on**
R328's native library, the receiver's `hls_only` negotiation (the Chromecast path, `2b19966f`), R218 (waiting states),
R180/R195 (the picker), R282/R285 (burn-in by restream), R322/R323 (the music and book engine), phase 180 (the stop).

## Decisions (leans)

| # | Question | Lean |
|---|---|---|
| D1 | Engine | **AVPlayer**, driven from R328's Swift library. libVLC would direct-play MKV, but macOS gives it no surface to draw into, so every frame would be a CPU copy, and it adds ~100 MB. Chosen by FR-R329-1's spike |
| D2 | What the server sends | **Everything as HLS** — the Chromecast receiver's `hls_only` negotiation, unchanged: H.264/HEVC video copied, audio re-encoded only where the Mac cannot decode it, picture subtitles burned in |
| D3 | Subtitles | **Drawn by Compose**, one path for every text subtitle (WebVTT from the ticket, `shared`'s parser), so they look like the TV's |
| D4 | Player chrome | **The TV's chrome with a pointer** (not R244's handset chrome) |
| D5 | AirPlay | **Not in this phase** (§Out of scope) |

## Requirements

**FR-R329-1 — The spike comes first, and has a bar.** Before any other requirement is built: a Compose Desktop window
on an Apple-Silicon Mac plays the household's Jellyfin HLS through AVPlayer with Compose chrome drawn over the picture.
Two ways to hand frames to Compose are tried in this order:

- (a) `AVPlayerItemVideoOutput` pixel buffers (IOSurface-backed) wrapped as images in Compose's own Metal context —
  no copy;
- (b) the same buffers copied into a Skia bitmap.

The build notes record, for 1080p H.264 and 4K HEVC: dropped frames over five minutes, CPU, and whether an HLS
audio-rendition switch works. **The bar:** 1080p with no visible stutter and under 1 % dropped frames; 4K playable.
If neither path meets it, the phase stops and says so — the Mac's answer is then the web player (research road 1).

**FR-R329-2 — The player behind the seam.** `RaviloPlayer`'s desktop actual drives AVPlayer through the native library:

- load at a start position, play, pause, seek;
- `hasRenderedFirstFrame` — the first frame reached the output;
- `isBuffering` — `timeControlStatus` is waiting to play at the requested rate;
- release, which reports the stop (phase 180) and tears the item down.

R218's cold start, stall and seek moments and R237's failure copy work as on the TV.

**FR-R329-3 — The Mac tells the server the truth** (the R284/R302 rule):

- `hlsOnly = true` — AVPlayer plays no MKV.
- Video codecs from runtime probes: `AVURLAsset.isPlayableExtendedMIMEType` on `avc1…`, `hvc1…` and `dvh1…`, which
  also sets `hlsHevc`.
- HDR10/HLG/Dolby Vision from the same probes together with the screen's extended dynamic range
  (`NSScreen.maximumPotentialExtendedDynamicRangeColorComponentValue > 1`).
- Audio: AAC, AC-3 and E-AC-3 where the probe says yes; never DTS or TrueHD.

The backend negotiates exactly as it does for the Chromecast receiver. **No backend change.**

**FR-R329-4 — Audio tracks.** When the HLS master carries several audio renditions, the picker switches between them
through AVPlayer's audible media-selection group (`switchesHlsAudioRenditions = true`). Otherwise the pick is R285's
restream, as on the receiver.

**FR-R329-5 — Subtitles.**

- Text subtitles: the ticket's WebVTT, parsed with `shared`'s `parseVtt`/`activeCueText` and drawn in Compose at
  R180's positions, with the Subtitle size row (S/M/L).
- Picture subtitles (PGS): R282's burn-in by restream.
- AVPlayer's own legible group is never shown, so there is one look.

**FR-R329-6 — The chrome with a pointer.**

- Moving the mouse shows the TV chrome; it hides after 3 s, taking the cursor with it.
- **Space** play/pause · **←/→** −10 s/+30 s (the TV's steps) · **F** full screen · **Esc** leaves full screen, then
  Back.
- Clicking the picture toggles the chrome; double-clicking toggles full screen.
- Skip intro, next-up and the picker work by keyboard and mouse.

**FR-R329-7 — Full screen** is macOS's own (its own Space). The player may enter it; leaving the player leaves it only
if the player entered it.

**FR-R329-8 — The display stays awake** while a film plays (an `IOPMAssertion` that prevents display sleep), released
on pause and on leaving.

**FR-R329-9 — Music and audiobooks.** `MusicEngine`'s desktop actual is R322/R323's engine on an audio-only AVPlayer:

- one Jellyfin session per song, the queue in `MusicQueue`, progress and stop reported per song;
- a book's parts, speed, sleep timer and chapters as on Android;
- the Android behaviour carried over: gaps between songs accepted (R322), the next part fetched early on direct play
  (R323).

`MusicEngine.supported = true` makes the listening mode available on the Mac (R321/R326), and a film taking the
screen stops the song (FR-R322-12).

**FR-R329-10 — Now Playing and the media keys.** While a song, a book or a film plays:

- `MPNowPlayingInfoCenter` carries the title, the artist or series, the album or book, the artwork, the position and
  the rate.
- `MPRemoteCommandCenter` answers play, pause, toggle, next, previous and seek; a book gets ±30 s (R323).
- So Control Center, the keyboard's media keys and AirPods drive Ravilo, and the Now Playing card follows R322's rules.

**FR-R329-11 — Trailers** open in the default browser.

## Out of scope

- **AirPlay from the Mac** (an Apple TV or AirPlay speaker). AVPlayer supports it, but macOS has no public API to open
  the route picker except its own view; a later phase.
- Picture-in-Picture · offline downloads · local files.

## Acceptance

1. The spike's numbers are in the build notes and meet the bar.
2. A 1080p H.264 film and a 4K HEVC HDR film play from Home with the chrome over them; the Users & devices quality line
   shows direct video with copied streams.
3. An MKV with DTS audio plays, the audio converted by the server; the picker switches between two audio languages.
4. A film with PGS subtitles shows them burned in; a film with SRT subtitles shows them drawn by Compose at S, M and L.
5. An album plays in the listening mode; the keyboard's media keys pause and skip; Control Center shows the song.
6. Leaving a film stops its Jellyfin session within a second (phase 180).

## Open questions

1. ~~Does AVPlayer need the server to package HEVC as fMP4 HLS?~~ **Answered (dev review 2): yes, and the backend
   already does — `hlsHevc` selects the transcoding profile whose URL comes back `SegmentContainer=mp4`.**
2. Should a film play windowed first (lean) or go straight to full screen?

## Dev notes

- `ClientCapabilities` already has `hlsOnly`, `hlsHevc`, `supportsHdr10`, `supportsHlg` and `supportsDolbyVision`
  (`shared/.../Models.kt`).
- The Chromecast receiver's `capabilities()` (`ravilo-cast/.../Receiver.kt`) is the model for probe → capabilities.

## Dev review (2026-09-29, against `main` `4c67e49f`)

The spike is the phase; the rest is known. Twelve items.

1. **FR-R329-1's two frame paths are the wrong way round.** (a) — handing AVPlayer's IOSurface-backed pixel buffers to
   Compose without a copy — has **no public API in Skiko** (its `Image` constructors are `makeFromBitmap`,
   `makeFromPixmap`, `makeRaster`, `makeFromEncoded`; nothing imports a Metal texture). (b) — copy each
   `CVPixelBuffer` into a Skia bitmap — is the path every shipped Compose Desktop player uses: ComposeMediaPlayer's
   macOS backend and JetBrains' own vlcj sample. **Build (b) first, with a pool of two bitmaps** (no allocation per
   frame); 1080p60 is ~500 MB/s of copies and 4K24 ~800 MB/s, which Apple Silicon does. Try (a) only if (b) misses the
   bar, and then it is Skiko work, not ours. A third fallback exists and is worse: an `AVPlayerLayer` in a child
   `NSWindow` ordered beneath a transparent, undecorated Compose window — it loses the title bar and native full
   screen. The bar in the FR stands.
2. **HEVC over HLS is already fMP4.** `JellyfinClient.kt:104` — `capabilities.hlsHevc` picks the transcoding profile
   whose URL comes back `SegmentContainer=mp4`, the form AVPlayer requires for HEVC. Open question 1 answered.
3. **FR-R329-4 is R291's feature, not R285's.** For a client that says `hlsAudioRenditions = true`, `withRenditions`
   (`PlaybackService.kt:371`) points a transcode's ticket at a **composed master carrying every audio track**; AVPlayer
   switches those through its audible `AVMediaSelectionGroup`. The Mac never direct-plays a film (`hlsOnly`), so every
   film is a transcode and every audio pick is a rendition switch. R285's restream stays only for burn-in.
4. **Subtitles reuse the receiver's split.** With `hlsSubtitles = false` the ticket lists text tracks with a WebVTT
   `url` and burn-in candidates with `deliveryMethod = "encode"`; `receiverSubtitles()` and `receiverSubPick()` in
   `shared` already tell the two apart for the Chromecast — reuse both, fetch the same URL CAF loads, parse with
   `parseVtt`, draw with `activeCueText`. One subtitle look, as D3 wants.
5. **Music should direct-play, not go through HLS.** AVPlayer plays MP3, AAC, ALAC and FLAC files natively (FLAC since
   macOS 10.13); `startMusicPlayback` negotiates with `audio = true` and only converts what the client cannot decode,
   so the music engine's capabilities say `mp3, aac, flac, alac` (not Opus — AVPlayer takes Opus only inside CAF/MP4)
   and WMA is converted by the server, exactly as for the phone (286 FR-286-7's line).
6. **`MusicEngine`'s desktop actual is ~700 lines of new code**, the size of the Android one, because the Android
   engine is ExoPlayer/Media3-shaped throughout. What it reuses unchanged: `MusicQueue`, `BookMath`/`BookPlayback`,
   `MusicQueueStore` and every screen (they call `MusicPlayback`, R324). Same rule as Android: one Jellyfin session per
   song, progress every 10 s, stop on leaving.
7. **Now Playing needs the main thread.** `MPNowPlayingInfoCenter` and `MPRemoteCommandCenter` must be touched on the
   main thread and deliver their commands there; the Swift library hops with `DispatchQueue.main` on the way in and
   the JNI callback posts to Compose's main dispatcher on the way out. Same shape as the Android engine's
   `Dispatchers.Main.immediate`.
8. **Full screen:** Compose Desktop's `WindowPlacement.Fullscreen` uses macOS's own full screen (its own Space) —
   FR-R329-7 needs no native code. **Display sleep** (FR-R329-8) does: `IOPMAssertionCreateWithName(NoDisplaySleep)` in
   the Swift library, released on pause.
9. **The Swift library arrives with this phase** (R328 dev review 1): player, Now Playing, the assertion. Built with
   `xcrun swiftc -emit-library -target arm64-apple-macos14.0`, loaded once with `System.load`, absent on Linux with
   `RaviloPlayer` reporting *not supported* and `MusicEngine.supported = false` — the Linux build browses, the Mac
   plays.
10. **Capabilities honesty (FR-R329-3):** `ClientCapabilities` already carries `hlsOnly`, `hlsHevc`, `hlsSubtitles`,
    `hlsAudioRenditions`, `supportsHdr10/Hlg/DolbyVision`; the Chromecast receiver's `capabilities()` is the model.
    `detectDecoderLimits` answers nulls (phase 185's *not measured yet* is the honest line in Users & devices).
11. **Trailers:** `Desktop.browse(url)` — no embed, as the FR says.
12. **Wire:** none. The ad-hoc signing decision (R331) does not touch this phase beyond signing the dylib.

## Build notes (2026-09-29)

Built from the dev review on Linux. **Nothing here has played**: the Swift library has never been compiled and no Mac
has run it, so FR-R329-1's numbers are owed and the phase is `⚠ Partial` until they are in and meet the bar.

1. **The Swift library** (`ravilo-desktop/native/`, ABI 2): `Player.swift` (AVPlayer behind a handle),
   `NowPlaying.swift` (`MPNowPlayingInfoCenter`/`MPRemoteCommandCenter`, every call hopped to the main queue, the
   commands back through one C callback), `Power.swift` (a `PreventUserIdleDisplaySleep` assertion). The player
   never calls into the JVM: AVFoundation's threads only set flags under the handle's lock, and Kotlin drives the
   rest — the start seek, AVPlayer's own subtitles off, a queued audio pick, starting — from one `ravilo_player_tick`
   on Compose's thread every 50 ms. So every AVPlayer mutation happens on one thread. A seek before the item is
   ready is kept and made once it is (AVFoundation cancels a seek outside the seekable range), and playing waits for
   it, so frame 0 never flashes.
2. **FR-R329-1 path (b), as the review ordered.** `AVPlayerItemVideoOutput` asks for 32BGRA;
   `ravilo_player_copy_frame` copies the newest `CVPixelBuffer` row by row into memory Kotlin owns (a ring of
   **three** JNA buffers, not two: a frame is written while the screen may still draw either of the two before it),
   and Skia wraps that memory without a second copy (`Data.makeWithoutCopy` → `Image.makeRaster`). The surface
   pulls once per display frame on Compose's thread. `qoeSnapshot` carries the access log's dropped frames, stalls
   and observed bitrate, which is what the spike's numbers come from. **Not measured.**
3. **FR-R329-3 — capabilities.** `isPlayableExtendedMIMEType` probes `hvc1` (→ `hevc` and `hls_hevc`), `ac-3` and
   `ec-3`; AAC and MP3 always; never DTS or TrueHD. A new common seam, `playsOnlyHls()`, makes PlayerStore send
   `hls_only` for the Mac (Android and the web negotiate exactly as before; `hls_hevc` stays false for them).
   **HDR is not claimed**, a deliberate deviation: the frame path is 8-bit BGRA, so an HDR stream would reach the
   screen as whatever AVFoundation's 8-bit conversion makes of it; the server's tone-mapped SDR is the honest answer
   until the spike shows otherwise. `-Dravilo.hdr=true` claims what the probes allow, for that measurement.
   `detectDecoderLimits` answers *unknown* (phase 185's line).
4. **FR-R329-4.** `hls_audio_renditions = true`; an audio pick selects the audible option named `a{position}` (the
   backend's composed master, R291 — as Android finds it), else by position. The player lists the ticket's audio
   once AVPlayer is ready.
5. **FR-R329-5.** The ticket's text tracks (a `url`, not `encode`) are the player's subtitle tracks; picking one
   fetches its WebVTT (a path is resolved against the stream's own server), `parseVtt` parses it, and the surface
   draws `activeCueText` at the bottom above R251's inset, in R110's look (white, a soft ~80 % black outline) at
   Android's size — 0.0533 × 0.9 of the **picture's** height (R300) × the Subtitle size row. Burn-in stays the
   common player's R282 restream. AVPlayer's legible group is switched off.
6. **FR-R329-6/7.** Space, Return and clicks were already the player's (FocusModifiers maps Space to play/pause;
   `playerTapTogglesChrome`). A new constant, `playerArrowsSeek` (true only on the desktop), makes ← and → seek
   −10 s/+30 s instead of moving along the transport row, except in next-up, the rail and the picker. **F** and
   **Esc** (out of full screen first) are the window's, only while a film's player is on screen; a double-click on
   the picture toggles full screen (`wakeOnPointerMove`'s desktop actual). Full screen is macOS's own
   (`WindowPlacement.Fullscreen`); the player never enters it by itself (open question 2's lean), and leaving the
   player leaves it only if the player entered it. The chrome and cursor keep the shared timings (3.6 s and R157's
   2 s) rather than a Mac-only 3 s.
7. **FR-R329-8/10.** While a film is loaded, once a second: the display assertion follows *playing*, and the Now
   Playing card follows the player (title, the kicker as the artist line, the artwork fetched once per URL).
   `MacNowPlaying` gives the card to one owner at a time, so a film that stops cannot clear a song's card.
8. **FR-R329-9 — the music engine** is the Android engine ported to an audio-only AVPlayer, polled four times a
   second where the phone listens (the end, a failure, playing/buffering changes; for a book the early fetch, the
   card's chapter and the sleep timer). Songs direct-play with `mp3, flac, m4a, mp4, aac, wav` / `mp3, aac, flac,
   alac, pcm` (not Opus), and since a direct-play URL has no extension, AVPlayer is told the file's type
   (`AVURLAssetOverrideMIMETypeKey`, from the container). A book's next part is fetched early on direct play and
   played from that ticket at the boundary — on AVPlayer that shortens the gap rather than removing it. AVPlayer has
   no skip-silence: a new `playerSkipsSilence` seam hides that setting on the Mac. Settings ▸ Listening now shows
   wherever music plays off a TV (the phone, the Mac). Media keys: play, pause, toggle, next/previous (songs),
   ±30 s (books), seek.
9. **Stops reach the server on quit** (FR-R328-9 with a film): quitting first takes the app out of the window so the
   player's screen disposes and sends its stop, and a new common `TeardownWork` lets the quit wait (two seconds at
   most) for stops that were sent; the music engine registers its own. Verified on Linux: quitting from the player
   sent `playback stop` to the local server.
10. **R237 on a load-time failure.** R306's latch arms only on a clear read, so a failure this player knows at once
    (no library; a URL AVFoundation refuses) is reported from a second after the load. Verified on Linux: Play
    shows the cold start, then *Something went wrong* · Retry · Back, and Esc returns to the detail page.
11. **Tests:** `MacPlayerStateTest`, `MusicMimeTest`, `TeardownWorkTest` (ravilo-ui desktop: 276). Android, both web
    targets and the desktop app compile.
12. **Owed to a Mac:** everything that plays — the spike's numbers for 1080p H.264 and 4K HEVC, acceptance 2–6, the
    rendition switch, whether AVFoundation's 8-bit conversion of HDR is good enough to claim HDR, and the Swift
    library's first compile.
13. **First run on a real Mac (2026-09-29, the owner's MacBook Pro, macOS 27.0.1, Apple Silicon).** The Swift library
    compiled first time on `macos-15`. **1.45's `.dmg` never started a film:** R290's start latch waits for
    `hasRenderedFirstFrame` before it calls `play()`, and `AVPlayerItemVideoOutput` hands out no frame while the player
    is paused, so the cold start waited forever. Fixed in `2c36a521`: once the item is ready and no start seek is
    pending, the tick counts the first frame as reached. The same commit adds `ravilo_player_debug` (ABI 4) and a log,
    `~/Library/Logs/Ravilo/ravilo.log` (5 MB, one rotation), which writes the player's state once a second until the
    first frame, every five seconds while it buffers, and on a failure.
    **Verified by the owner on that build:** a 4K HEVC HDR film starts from Home and plays with text subtitles, a skip
    of twenty minutes buffers and carries on, the display stays awake while it plays (`pmset -g assertions`: *Ravilo is
    playing a film*), and quitting sends the stop. QoE: 0 dropped frames, 0 rebuffers, over Ethernet.
    **Finding: the Mac is served 1080p SDR.** The source was 3840×2160 HDR at 22 Mbps; AVPlayer's presentation size
    was 1920×1080 and the server transcoded (`directPlay=false`), since the Mac claims no HDR on the 8-bit path
    (item 3). Why 1080p rather than 4K SDR is not yet known. Real 4K HDR needs a different frame path (an
    `AVPlayerLayer`, or a 10-bit one) and is a phase of its own.
    **Still owed:** acceptance 1 at 4K, 3 (DTS, the rendition switch), 4's PGS, and 5 (music, the media keys,
    Control Center).

## Triage (2026-10-09, against `main` `12bffb29`)

- **Code: nothing found missing.** **Owed on the Mac:** acceptance 1 at 4K, 3 (DTS, the rendition switch), 4's PGS,
  5 (music, the media keys) and FR-R329-1's spike numbers.

## Mac live check (2026-10-09, test build `v1.50-117-g3a66ba67` built on the owner's new MacBook (M5 Pro, macOS 27.0.1) in `~/ravilo-test`, **signed ad hoc** (the Ravilo signing key isn't on the new Mac); driven with the in-app test driver)

- **A 4K HDR film:** played in the window through **our encoder** (313): 4 H.264 rungs
  tone-mapped to SDR, top 800p@12 Mbps, first segment 1061 ms; CPU 23–35 %, RSS 0.9–1.7 GB. **Finding:** the M5 Mac
  decodes HEVC/HDR but got H.264 SDR — the Mac app doesn't declare HEVC-over-HLS, so it never gets 313's HEVC HDR rungs.
- **DTS + several audio tracks (a film with TrueHD/DTS/AC-3 English + AC-3 Hindi):** Jellyfin audio-only transcode
  (video copied) with 4 R291 renditions; switching English 1/3 → 2/3 (DTS) used our rendition `-map 0:a:1 -c:a aac
  -ac 6` from the current segment — **no restart**, picture continued (R382's mapping right).
- **Subtitles:** an English text version showed at once. **A German PGS (burn-in) failed** — see 313's notes: the restream
  went to our encoder, ffmpeg refused the filter graph, and the player hung on "Loading…" (NSURLError -1100 every
  second); Esc didn't leave it; only quitting the app did. The restream also asked for `audio=default`, dropping the DTS
  pick.
- **Media keys F7–F9:** not testable remotely (no Accessibility for real key input).
- **Search:** a query of the words around a colon in a title (*Web-Slinger Brand* for a stand-in *Web-Slinger: Brand New Dawn*) found nothing; the words after the colon found it.
- The film's Play button read **"Play on Gæsteværelse"** while a music cast to that audio-only speaker was active — a film
  shouldn't be offered to a speaker with no screen; *This computer* in the sheet changed nothing; only *Stop casting*
  brought back *Play*.

### Found live 2026-10-09 — fixed

- **HEVC HDR never reached the Mac.** *Defect:* the Mac declared HEVC over HLS (AVFoundation's probe) but **no HDR** —
  an 8-bit-frame caution from before the spike — so 313's encoder picked H.264 tone-mapped SDR for every HDR film.
  *Fix:* a Mac whose AVFoundation plays HEVC Main 10 (`hvc1.2.4.L150.B0`, VideoToolbox on Apple silicon) claims HDR10 and
  HLG, so the encoder serves its HEVC HDR rungs; Dolby Vision stays unclaimed (a profile 8 file rides its HDR10 base).
  The frames Skia draws are still 8-bit BGRA, so `Player.swift` now asks `AVPlayerItemVideoOutput` for Rec. 709 colour
  and AVFoundation maps the HDR picture to it. `-Dravilo.hdr=false` turns the claim off. **Mac re-test owed:** an HDR
  film plays as `HEVC … rungs` in the server log, and the picture looks right (not washed out, not dark).
- **A film was offered to an audio-only speaker.** *Defect:* while a music cast ran on a speaker, a film's Play read
  *Play on {speaker}* and sent the film there (the detail asked only "is a cast connected"). *Fix:* a film or an episode
  is cast only when the link's route has a screen (`castsVideoTo` — a speaker, or a group led by one, does not); otherwise
  Play plays on this device and the button reads Play. The *Play on…* sheet already listed no speaker for a film.
  **Mac re-test owed:** with music on a speaker, a film's Play plays in the window and the music keeps playing there.

## Mac re-test (2026-10-09 evening, backend v1.50-130, test build `v1.50-136-ge5b4ec68` from `main`, ad hoc signed, test driver; the Mac's sound muted throughout)

- **The Swift HDR change compiled** on the first build (`AVPlayerItemVideoOutput` asking for Rec. 709).
- **HEVC HDR reaches the Mac but does not play — FAIL.** A stand-in 4K HDR10 film: the server log reads
  `encoder=ours HEVC HDR rungs=1068p@12000k/800p@8000k/534p@4000k/356p@1500k … FMP4 card=0 prewarmed` (the claim works),
  and AVPlayer fails at once with `NSURLErrorDomain -1002 "unsupported URL"` (underlying CoreMedia -1002); one restream
  (our encoder again) fails the same way, then *Something went wrong* with Retry / Back. **Not the Swift change:** a
  plain `AVPlayer` in a 20-line Swift test fails identically on the same master. What was checked: the init segment
  carries `hvc1` + `colr`; segment 0 is valid HEVC Main 10, PQ, BT.2020, 48 frames. Served from the Mac's own
  localhost, the same master fails with CoreMedia **-12646** (playlist parse error); without `VIDEO-RANGE=PQ` it gives
  **-12927**; the HEVC variant playlist alone reaches *ready to play* but its time never leaves 0; the audio playlist
  alone plays. So the master/variant as AVFoundation reads them is the problem, not the frames (Apple's
  `mediastreamvalidator` is not installed to say which line). **Every HDR film through our encoder fails on the Mac
  since the HDR claim (0889c21b)** — recommended: withhold the claim (`-Dravilo.hdr=false` as the default, or the
  server's HEVC-HDR plan for the Mac) until the playlist is fixed and an HDR film plays.
- **A film is never offered to a speaker — PASS.** With music on Gæsteværelse, a film's button read **Play**; Play asked
  only about the bedroom TV, which was already playing that viewer's episode (*Already playing on {TV} · Play on {TV}
  instead / Play on this Mac*) — the speaker was never offered; *Play on this Mac* played the film in the window
  (remembered DTS English) while the speaker kept playing (`PLAYING`, its own clock moving).
- **A PGS pick keeps the place and the picked DTS — PASS** (through Jellyfin; 313's re-test has the log lines): 4:06
  before, 4:06 after, German subtitle drawn in, the DTS track kept.
- **Esc leaves a failed play — PASS** (R237's screen, Back to the title).
- **Side findings:** a film left with Esc stayed in *Playing everywhere* as a paused *{film} · MAC-…* row for a few
  minutes (gone ten minutes later), and the HDR play that failed at once left a paused session at 0:00 in
  `playback_session`. The installed 1.50.0 app's last log line (15:48 the same day) is `OutOfMemoryError: Java heap space` — R383's
  measurement should start there.

### Found live 2026-10-09 (evening) — fixed

- **The Mac claimed HDR on a screen AVPlayer will not play HDR on.** *Cause, found with a bare AVPlayer on the same
  Mac (muted, an `AVPlayerItemVideoOutput` attached):* the Mac shows its picture on a 1080p SDR monitor, and
  `AVPlayer.eligibleForHDRPlayback` is **false** there. AVPlayer then drops every `VIDEO-RANGE=PQ` (or HLG) variant of a
  master; a master that holds only HDR variants has nothing left (`-1002 unsupported URL`; without `VIDEO-RANGE` it
  reads the PQ frames and fails with `-12927`). The same variant opened on its own (no master) plays, which is why the
  frames and the playlists looked valid. **Proved:** our own HEVC 8-bit SDR variant in our full master shape (two audio
  renditions, `hvc1.1.6.L93.B0`, `VIDEO-RANGE=SDR`) plays; a master listing our PQ variant *and* an H.264 SDR variant
  plays — AVPlayer picks the SDR one. Nothing in the playlists or the segments is wrong. *Fix:* the Mac claims HDR only
  while AVPlayer says it is eligible (`ravilo_caps_hdr_eligible`, asked at every start, so moving to the built-in XDR
  screen claims it again); not eligible ⇒ the server tone-maps to H.264 SDR, as before 0889c21b. A library from before
  the call has no symbol and claims no HDR. **Mac re-test owed:** on the external monitor a 4K HDR10 film plays
  (server log `H264 … SDR`/tone-map); on the built-in screen (lid open, no monitor) it plays as `HEVC HDR`.

## Code audit (2026-10-12, DEB-710, against `main` `6af477dc`)

DEB-710 asked for **music**, **the media keys** and **the spike's 4K numbers** as owed code. Music and the media keys
are in and compile — the 2026-10-09 triage was right. The 4K numbers are not code and cannot be produced here; what
this pass adds is the way to read them *off the player* on a Mac, which is why they have stayed unmeasured.

1. **Music (FR-R329-9).** `MusicEngineDesktop.kt` — 593 lines, the Android engine on an audio-only AVPlayer: one
   Jellyfin session per song, `MusicQueue`, a book's parts/speed/sleep timer/chapters, the early next-part fetch on
   direct play. `MusicEngine.supported` is true wherever an engine loaded (`MacNative.lib` on a Mac, `Mpv.lib` on
   Linux), so the listening mode is present — not the `false` stub R328's seam table left behind.
2. **The media keys (FR-R329-10).** `NowPlaying.swift` installs every `MPRemoteCommandCenter` target — play, pause,
   toggle, next, previous, `changePlaybackPosition`, skip ±(interval) and stop — and hops to the main queue both
   ways. Kotlin answers them in two places, so a film and a song both obey: `MusicEngineDesktop.kt:93` (books take the
   skips as ±30 s, songs as a seek, per R323) and `RaviloPlayerDesktop.kt`'s `MacNowPlaying.Target` for a film.
   `MacNowPlaying.claim` keeps one owner, so a film that stops cannot clear a song's card.
3. **FR-R329-1's numbers: what is measured, and what is owed.**
   - **The audio-rendition switch: measured, and it works** (2026-10-09, §Mac live check) — English 1/3 → 2/3 (DTS)
     switched from the current segment with no restart and the picture continuing.
   - **1080p: measured, and it meets the bar** (2026-09-29) — 0 dropped frames, 0 rebuffers over Ethernet. The run was
     not held to five minutes, so the figure is a spot reading, not the FR's five-minute one.
   - **4K: never measured, because 4K has never reached the Mac.** Every Mac play so far was served below it — 1080p
     SDR on 2026-09-29, then 800p H.264 through our encoder on 2026-10-09 (CPU 23–35 %, RSS 0.9–1.7 GB, first segment
     1061 ms — our encoder's numbers, not AVPlayer's decode at 4K). The HEVC HDR route that would carry 4K fails on an
     SDR monitor (`eligibleForHDRPlayback` false), which the evening fix answers by claiming HDR only while eligible.
   - **Nothing further can be measured on this host:** no Mac, no Swift compiler, and the counters live inside
     AVPlayer. The 4K numbers are owed to a Mac and named so.
4. **Added so the Mac run can produce them: a `player` read-out in the test driver.** Until now the Mac's numbers came
   from the server's log and `ps`, neither of which can see a dropped frame; `qoeSnapshot` had the counters but no way
   out over ssh. `DesktopPlayerProbe` (`ravilo-ui/.../desktop/DesktopPlayerProbe.kt`) holds whichever film player is
   loaded, and `RaviloPlayer.spikeLine()` answers in one line: engine, **the presentation size AVPlayer is really
   showing** (how a 4K run is told from a 1080p one), position, how long the picture has been up (the FR's five
   minutes, read off the player), playing/buffering, **dropped frames**, **stalls**, observed bitrate, the audible
   options a rendition switch chooses between, and the app's own CPU and heap — heap because the installed 1.50.0 Mac
   build's last log line was `OutOfMemoryError: Java heap space`. Driver command: `player`. With no film loaded it says
   *no film loaded* rather than reporting zeros, which would read as a pass without a film having played.
   Test: `DesktopPlayerProbeTest`. No product behaviour changes — this is a read-out only.
5. **The HDR claim stays withheld,** as DEB-710 directs. Nothing here marks it proven; the 2026-10-09 evening fix
   (claim HDR only while `AVPlayer.eligibleForHDRPlayback`) is still owed its Mac re-test on both screens.

**Built and green on Debian** (`JAVA_HOME=~/.jdks/jbr-21.0.11`): `:shared:desktopTest` 166, `:ravilo-i18n:desktopTest`
24, `:ravilo-ui:desktopTest` 648 (+3 new), `:ravilo-desktop:compileKotlinDesktop` — 0 failures, 0 errors.

**Still owed, and only a Mac can give it:** acceptance 1 at 4K (now readable with `player`), 3's DTS leg, 4's PGS,
5 (music, the media keys, Control Center — the keys need real input, which ssh has no Accessibility permission for),
and the two re-tests the evening fixes left. All on the Mac-set QA task (DEB-701), not re-filed here.

## Amendment 2026-11-01 — what a Mac viewer gets from a 4K film (DEB-3338)

**A 4K film reaches the Mac as our encoder's ladder, up to the 2160p rung. It is not copied, and it is not held at
1080p.** Found on DEB-701 (the owner's XDR MacBook, app 1.62): a 3840×2160 HDR10 HEVC film played 346 s with 0 dropped
frames at a presentation size of 1920×1080.

**What that play really was** (from the backend log and Jellyfin's own ffmpeg log):

- The app reports no decoder ceiling (dev review 10), so the backend declares 1920×1080 on the `h264` profile. The Mac's
  transcoding profile lists `hevc,h264`, so Jellyfin applies that size to the whole stream: `MaxWidth=1920&MaxHeight=1080`,
  on an HEVC source.
- `TranscodeReasons` named only audio and the container, so `reencodesVideo` read a copy (`reencodes=false`). That skipped
  our encoder and the ladder alike.
- Jellyfin did re-encode: `h264_nvenc`, `scale_cuda=w=1920:h=1080`, `tonemap_cuda` to Rec. 709, at
  `-b:v 46971205`. So the Mac got **1080p H.264 SDR at the 4K source's 47 Mbps**, about four times our own 1080p H.264
  rung's 12 Mbps. The ~84.7 Mbps in the URL is the budget, not what was encoded.
- The Mac did claim HDR: the URL lists `HDR10` in `hevc-rangetype`, which only `supportsHdr10` adds. The claim is also
  what opened this road. Without it the same film carries `VideoRangeTypeNotSupported`, which reads as a re-encode and
  goes to our encoder, as it did on the morning of 2026-10-09. `3aa3e867` (DEB-2212) changed nothing here: the Mac
  reports no decode health, so it keeps the old rule.

The defect that routes this play is in `reencodesVideo`, and FR-313-18 fixes it. It reaches past the Mac, so it lives
in 313's file.

**FR-R329-12 — The road for a film above 1080p.** The app still reports no decoder ceiling, and dev review 10 stands.

- **HDR film, screen eligible for HDR:** our encoder's HEVC HDR ladder, top rung 2160p at up to 20 Mbps, lower rungs under it.
- **SDR film above 1080p, any screen:** our encoder's HEVC ladder, the same rungs.
- **HDR film, screen not eligible** (an SDR monitor): our encoder's H.264 SDR ladder, top rung 1080p (FR-313-3, the
  family's largest box). A 4K SDR monitor therefore gets 1080p for an HDR film. This amendment accepts that.
- **A film at or under 1080p:** unchanged, its picture copied.
- **AVPlayer refuses our stream:** the existing restream from Jellyfin, which is today's picture. A viewer is never worse
  off than now, apart from the failed first attempt.

Why not copy the 4K file: a copy has one quality, and the Mac cannot hand over to a lower one (DEB-2205 FR-2, FR-4: it
reports no decode health). A MacBook is often on Wi-Fi. The owner's rule (DEB-3093, 2026-10-30) is that quality goes down
before the picture ever stops. A copy is worth reopening only once the Mac can hand over.

No client change is needed, so an installed 1.62 gets this from the backend deploy. FR-R329-3's *no backend change* stays
true of what the Mac declares.

**FR-R329-13 — FR-R329-1's *4K playable*, in numbers.** Five minutes full screen on the built-in screen, with the `player`
read-out showing the 2160p rung (`size=` at the film's own width, 3840 for a 16:9 film): under 1 % dropped frames, no
stalls, no visible stutter. Memory is not part of this bar. It is measured after DEB-3336 and read against R383's film
row, which is the owner's number.

**If it misses,** the Mac caps its own choice at 1080p with AVPlayer's `preferredMaximumResolution` (a client change; the
HEVC HDR 1080p rung, 8 Mbps), the result is recorded here, and the owner hears it in one line. The server does not change.

**FR-R329-14 — What HDR means on this picture path.** The picture on screen is SDR on every screen. The frame path is
8-bit BGRA, and `Player.swift` asks AVFoundation to map the picture to Rec. 709. The HDR claim decides who does the mapping
(AVFoundation rather than the server) and which stream arrives. It does not put HDR on the XDR screen.

- **Check, owed since 2026-10-09:** on the built-in screen, an HDR film's picture is not washed out and not dark. The frames
  are SDR, so a screenshot shows what the viewer sees.
- **If it fails:** the default becomes `-Dravilo.hdr=false`, so the server tone-maps again and an HDR film tops out at 1080p
  H.264. The 4K leg then stands only for SDR films.
- **Real HDR on the XDR screen** needs a different frame path (an `AVPlayerLayer`, or a 10-bit one) and stays a phase of its
  own, as item 13 of the build notes says. It is not part of this amendment.

**Acceptance, amended.** Acceptance 1's 4K bar is FR-R329-13. Acceptance 2 splits:

- A 1080p H.264 film: direct video with copied streams, as written.
- A 4K HEVC HDR film: the backend log reads `encoder=ours HEVC HDR` with a 2160p top rung, the quality line reads encoder
  `ours`, and FR-R329-14's picture check passes. It is no longer *direct video*.

All of it is owed to a Mac on DEB-701, after FR-313-18 is on prod.

## Amendment 2026-12-17 (DEB-8849) — ← and → scrub with the picture, and land once

FR-R329-6's **←/→ −10 s/+30 s** no longer seek at once. Each press starts or moves a scrub by the same step, with the picture of
the moment above the bar. The seek lands once, 1.5 s after the last arrow or at once on Return or Space, and Esc cancels it.
This is [`seek-previews-on-every-seek-and-every-client.md`](seek-previews-on-every-seek-and-every-client.md) FR-1 and FR-2.
A drag on the bar is unchanged.

## Amendment 2026-12-27 (DEB-11088) — the new video player is the default from v1.88

From v1.88, films and episodes on the Mac play in the new video player
([`a-calmer-video-player-behind-an-experimental-setting.md`](a-calmer-video-player-behind-an-experimental-setting.md),
FR-17), at any window width (FR-10's amendments of 2026-12-23 there). Music and audiobooks (FR-R329-9) are not that
player and do not change.

- **FR-R329-6** (the chrome with a pointer) and **D4**: moving the mouse shows FR-10's desktop chrome there, not the TV's
  chrome with a pointer. Its row draws no full screen and no picture in picture on the Mac (FR-10's amendments), and
  the control under the mouse is a lifted grey fill, never the white face (FR-4, FR-10's amendment). The keys are
  unchanged (FR-10). In v1.88 the TV chrome draws only behind the *Old video player* switch (FR-18 there). From v1.89, which removes the old
  player (FR-19), the FR's *TV chrome* governs nothing; its timings and keys stand.
- **FR-R329-4** (audio tracks) holds: what plays and how a track is chosen are unchanged (Scope there), and the picker
  is FR-5's panel. So do FR-R329-5's subtitle paths: WebVTT drawn by Compose, PGS burned in, AVPlayer's own group hidden.
