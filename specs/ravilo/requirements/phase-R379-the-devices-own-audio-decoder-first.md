# Phase R379 — The device's own audio decoder first, like Jellyfin's Android app

> Owner, 2026-10-07, relaying a remote household member: Ravilo crashes on his phone — an episode *"crashed at 0.35"*,
> just as its intro finished. Then: *"We want the same approach jellyfin android has."*

## Scope

Written 2026-10-07 from the owner's ask. The decoder choice and the retry are Android only (`:ravilo-player`,
`:ravilo-ui` androidMain, `:ravilo-android`), with no string or config change. The owner's 2026-10-08 decisions (*Decided
by the owner*) added the backend's audio-only re-encode for devices without a platform Dolby decoder
(`tv/PlatformAudio.kt`) and three additive wire fields (`platform_audio_decoders`, `hls_hevc_capable`, QoE
`audio_decoder`). The 2026-12-18 amendment to FR-R379-2 (DEB-9197) is Tróndur's decision and is Android only.

## What happened

Prod, 2026-10-07 17:46–17:50 UTC: a Galaxy S23 (SM-S911B, Ravilo 1.50 from Play) direct-played an episode five times
(H.264 1080p, **AC3 5.1**, an HDTV capture). Four plays ended with the events socket closing without a close frame
(`1006`) and the stop watchdog stopping the play — the app process died, with no error the app could catch. The fifth
played on for ten minutes.

The file's audio changes channel count for three frames at the end of the intro:

```
0.000 s   AC3 6 ch (5.1)
36.032 s  AC3 2 ch (stereo)
36.128 s  AC3 6 ch (5.1)
```

Ravilo decodes all audio with jellyfin's FFmpeg extension first (`RaviloRenderers`: `EXTENSION_RENDERER_MODE_PREFER`).
Media3's `ffmpeg_jni.cc` (`decodePacket`, 1.8.0, unchanged on `main` 2026-10) builds its `SwrContext` once, from the
first frame's channel layout, and never rebuilds it. When the stereo frames arrive the resampler still converts six
channels: it reads input planes that don't exist and writes past the output buffer it sized for two. That is a native
crash, so the whole app goes with it. Any AC3/E-AC3 stream that changes channel count (common in TV captures:
5.1 programme, stereo adverts or idents) does this on every Android client.

`RaviloRenderers`' own doc says PREFER gives *"the same automatic DTS / TrueHD / AC3 / E-AC3 handling as
jellyfin-androidtv"*. It doesn't: neither Jellyfin app prefers FFmpeg by default.

## What Jellyfin's Android apps do (2026-10-07, `master`)

- **jellyfin-android** (`PlayerViewModel.setupPlayer`): `DefaultRenderersFactory` with
  `setEnableDecoderFallback(true)` and **`EXTENSION_RENDERER_MODE_ON`** — the platform's MediaCodec decoders first,
  FFmpeg only for a format no platform decoder takes. When playback fails with a `MediaCodecDecoderException`
  (`onPlayerError`), it releases the player once, rebuilds it with **`EXTENSION_RENDERER_MODE_PREFER`**, and restarts
  the item; the preference stays for the rest of that player's life.
- **jellyfin-androidtv** (`ExoPlayerBackend`): the same `ON` by default; `PREFER` only behind the user setting
  *Prefer FFmpeg* (`exoplayer_prefer_ffmpeg`, default off).

## Requirements

**FR-R379-1 — Platform first.** The video player's and the music player's renderers factory uses
`EXTENSION_RENDERER_MODE_ON` with decoder fallback on. A format the device decodes itself (AC3/E-AC3 on most phones
and TVs with Dolby decoders, AAC, MP3, FLAC, Opus) uses the device's decoder — or passthrough, where the audio output
takes the format — and FFmpeg only takes what nothing on the device can (DTS and TrueHD on most devices, WMA).
Video stays MediaCodec-only, as today (the cover-track fix in `RaviloRenderers`).

**FR-R379-2 — Retry once with FFmpeg preferred.** When a video play fails because a platform decoder failed
(`PlaybackException` whose cause is a `MediaCodecDecoderException`), the player does not report the failure. It
releases its engine, builds a new one with `EXTENSION_RENDERER_MODE_PREFER`, and starts the same item where it was,
in the same play/pause state and with the same track choices. It does this once: a failure on the preferring engine
is a failure (R306 as today). The preference holds for the rest of that player's life (the player screen, including
the next episodes), as in jellyfin-android. *Amended 2026-12-18 (DEB-9197): a failed platform audio decoder is
also passed over for that track's mime for the rest of the process — see the amendment at the end.*

**FR-R379-3 — Nothing else changes.** The audio codecs Ravilo declares to the server (`supportedAudioCodecs`) stay as
they are; direct play vs transcode is decided exactly as today.

## Out of scope / open

- A device with **no** platform AC3 decoder still decodes AC3 with FFmpeg and still crashes on a channel change — as
  Jellyfin's apps do. Fixing the native decoder (rebuild the `SwrContext` when the layout changes) is a separate,
  larger phase: our own build of the GPL decoder, or an upstream fix.
- No user setting (jellyfin-androidtv's *Prefer FFmpeg*); the automatic retry covers what it was for.

## Acceptance

1. The reported episode's file (AC3 5.1 → 2.0 → 5.1 at 36.03 s) plays past 0:37 on a phone with a Dolby decoder.
2. A debug build logs which audio decoder each play used (`onAudioDecoderInitialized`): an AC3 file on the Pixel 9
   and on Stue TV names a platform decoder (or no decoder, for passthrough), a DTS file names FFmpeg.
3. Forcing a `MediaCodecDecoderException` restarts the item once at the same position with FFmpeg preferred; a second
   failure shows R306's failure as today.

## Build notes (2026-10-07)

- `RaviloRenderers.create(context, preferExtensions = false)`: `EXTENSION_RENDERER_MODE_ON`, or `PREFER` when asked;
  video still forced to MediaCodec only. `RaviloPlayerEngine.renderersFactoryProvider` is `(Context, Boolean)`; both
  `MainActivity`s pass the flag through; the music engine always asks for `false` (FR-R379-1).
- `RaviloPlayer` (androidMain): `preferExtensions` per player; `onPlayerError` with a `MediaCodecDecoderException`
  cause sets it, posts `restartPreferringExtensions()` on the engine's looper and does not set `playbackFailed`; the
  restart releases the failed engine (unless it was already released or replaced), builds a new one, and re-prepares
  the same `MediaItem` at the same position with the same `playWhenReady` and `trackSelectionParameters`.
- Debug builds: `DebugLoadLogger` (tag `R291`) logs `audio decoder <name>` and an error's cause class (acceptance 2).
- Check: `:ravilo-android:compileDebugKotlin` green. Device acceptance 1–3 owed.

## Re-dev review (2026-10-08, against `main` `fde62635`)

Read against `RaviloRenderers.kt` (`create(context, preferExtensions)`), `RaviloPlayerAndroid.kt`
(`preferExtensions`, the `onPlayerError` path, `restartPreferringExtensions`), `RaviloPlayerEngine.kt`, the
dependency `org.jellyfin.media3:media3-ffmpeg-decoder:1.8.0+1`, and 308/309/R291 for interactions. Five items, one for
the owner.

1. **Built as specified.** `EXTENSION_RENDERER_MODE_ON` by default, `PREFER` on the one retry after a
   `MediaCodecDecoderException`, video still MediaCodec-only, the music engine always `false`. The `preferExtensions`
   flag lives as long as the player, as jellyfin-android does. Device acceptance 1–3 is still owed.
2. **The crash stays on devices with no platform AC3/E-AC3 decoder, possibly including the household's Pixel.**
   Platform-first only helps where a Dolby decoder exists (the reporting Galaxy S23 has one). Google's Pixel phones
   have historically shipped without platform AC3/E-AC3 decoding; if the Pixel 9 Pro is one of them, every AC3 file
   still goes through the FFmpeg extension and still crashes on a channel-count change. Verify first, as acceptance 2's
   decoder log (or the phone's `media_codecs*.xml`) shows. **For the owner:**
   - (a) fix the native decoder: rebuild `SwrContext` in `ffmpeg_jni.cc` when the channel layout changes, in our own
     build of the jellyfin decoder 1.8.0+1, and offer it upstream **(lean: a small, contained native change that fixes
     every device)**;
   - (b) server-side: the app reports which audio codecs its platform decodes, and AC3 files with a channel change
     (found at scan by ffprobe) get an audio-only transcode on devices without one. This costs a transcode, though a
     video-copy one;
   - (c) accept the gap, as Jellyfin's apps do.
3. **The retry is a cold start on a transcode.** The rebuild re-prepares the same `MediaItem` at the position. On a
   direct play that is cheap. On an HLS transcode it is a new Jellyfin request at that position: 8–38 s cold today, and
   on a ladder it starts from the first listed variant. It is acceptable for a rare failure, but 309's re-review item 7
   applies: refresh the ladder's first listed variant from the device's record.
4. **Interaction with R291: an improvement.** Renditions are made in the variant's audio codec (AC3 when Jellyfin
   copies AC3). Under platform-first those AC3 renditions now reach the device's own decoder, or passthrough on a TV,
   instead of FFmpeg, which removes the crash path for transcoded multi-audio films on Dolby-capable devices. No
   conflict with 308/309: the audio decoder is independent of the video rung.
5. **Make the decoder visible in production.** Acceptance 2's decoder name is logged only in debug builds. Add it to
   the QoE report as an additive `audio_decoder` field (like `video_decoder`), so the next crash report says which
   decoder was in use without a device in hand. Lean: yes, in the same app release as 309b.

## Decided by the owner (2026-10-08, after the streaming re-review)

1. **Phones with no platform AC3 decoder: the server re-encodes just the audio** for them (against the lean of
   patching our FFmpeg decoder). A device whose decoder list has no AC3/E-AC3 decoder declares so, and the backend asks
   Jellyfin for an audio-only transcode (video copied) for AC3/E-AC3 sources on it. Verify first whether the household
   Pixel is one of them.
2. QoE gains an `audio_decoder` field, so a crash report names the decoder. See `specs/research-reports/ravilo-streaming-plan-2026-10-08.md` for the whole order.

## Build notes (2026-10-08) — the owner's decisions

- **The Pixel 9 Pro has platform Dolby decoders** (read-only `dumpsys media.player`: `c2.dolby.eac3.decoder` takes
  `audio/ac3` and `audio/eac3`, vendor `media_codecs_dolby_c2.xml`). So on the household phone R379's platform-first
  already keeps AC-3 away from FFmpeg, and the rule below changes nothing there; it is for phones without Dolby.
- **The app reports what its platform decodes** (additive wire fields on `ClientCapabilities`):
  `platform_audio_decoders` — the AC-3 family (`ac3`, `eac3`) a `MediaCodecList` decoder takes for `audio/ac3`,
  `audio/eac3` or `audio/eac3-joc`, read once per process (`platformAudioDecoders()`, Android; null on the desktop
  and the web, which never decode AC-3 with Media3's FFmpeg extension). HDMI passthrough is deliberately not counted:
  it depends on what is plugged in at the moment, and without it Media3 falls back to the crashing FFmpeg path.
  `hls_hevc_capable` — the player takes HEVC in fMP4 HLS (`supportsHevcOverHls()`), stated without opting every
  transcode into it (Android's `hls_hevc` stays false, as today).
- **The server re-encodes just the audio** (`tv/PlatformAudio.kt`, one pure rule `forPlatformAudio`): on a device that
  reports the list, every AC-3 family codec it lacks leaves the declared audio codecs, so Jellyfin neither direct-plays
  nor copies it (R297's transcode audio is the declared list's intersection) and converts it instead. When the play's
  own audio track (the picked one, else the default, else the first — `playingAudioCodec`) is such a codec and the app
  is `hls_hevc_capable`, the negotiation also offers fMP4 with HEVC first, so an HEVC picture is copied, not re-encoded
  (an H.264 picture is copied in either container). Applied at every negotiation: start, R381's prepare, both restreams
  (the burn-in one narrows before `burnInLimits`) and Live TV's tune (list only — a channel's codec isn't known before
  tuning). A start that narrows logs `no platform … decoder — those are re-encoded[, HEVC copied in fMP4] (R379)`.
  Older apps (no list) are negotiated byte for byte as before.
- **QoE `audio_decoder`** (additive): Media3's `onAudioDecoderInitialized` name on Android (the engine's, kept across
  items like the video decoder's; a FR-R379-2 rebuild reports its new one), null for passthrough and elsewhere; stored in
  `playback_qoe.audio_decoder` (migration 76, after 314a's 75) and returned in the QoE
  summaries.
- **With 314's added copies:** the list is narrowed first, so 314's `copyForDevice` chooses against it: an AC-3 film
  that 314 gave an AAC *Stereo* copy plays that copy directly on a phone without Dolby (no encode at all); only then
  does the playing track decide the HEVC-copy path.
- **Tests:** `PlatformAudioTest` (9: an older app unchanged, both decoders unchanged, none ⇒ both out of the direct-play
  and transcode profiles, only the missing one leaves, AC-3 play + HEVC-capable ⇒ fMP4 profile, not capable ⇒ TS, the
  declared-nothing guard, the playing-track choice, 314's AAC copy chosen on a phone without Dolby); `MusicEditionsStoreTest`'s schema rewind drops the new column.
- **Device check, Pixel 9 Pro (2026-10-09, debug build `1.50-80-g0bd87f0c` from this branch, against the deployed dev
  backend):** a 1962 short film with AC-3 2.0 audio (H.264 480p) direct-played. The app logged
  `R379 platform_audio_decoders=[ac3, eac3]` (the value `PlayerStore` puts on the start request) and the player logged
  `audio decoder c2.dolby.eac3.decoder.ac3` — the platform's Dolby decoder, not FFmpeg: **acceptance 2 holds on the
  Pixel**. The field's presence on the wire is pinned by `PlaybackStartRequestWireTest` with the app's own encoder
  (`RaviloWireJson`); the request body itself was not captured (no packet capture on the host). **Owed:** the backend
  half live (this branch's backend isn't deployed: the narrowing log line and QoE `audio_decoder` storage), and the
  no-Dolby path on a real device (no allowed device lacks a Dolby decoder — unit tests only). The test play's
  play count and last-played date were put back on the owner's account afterwards.

## Live results after the integration deploy (2026-10-09, v1.50-105 → v1.50-106)

Backend half deployed (migration 76: QoE `audio_decoder`). The Pixel has platform Dolby decoders, so the narrowing is
a no-op for it (no `no platform … decoder` line on its plays, as expected). Not verified live: a QoE row carrying
`audio_decoder` (needs a real play from the R379 client; the Pixel locked before the retest) and the no-Dolby path (no
allowed device lacks a Dolby decoder — unit tests only).

## The no-Dolby path is a standing limitation, not an owed test (2026-10-12)

Recorded while building DEB-668's first queue, where this had been queued as a device test it can never pass. The
live note above already says it: *"no allowed device lacks a Dolby decoder"*. Confirming it as a conclusion rather
than a gap —

- The household Pixel 9 Pro reports `[ac3, eac3]` and decodes AC-3 with `c2.dolby.eac3.decoder.ac3`, so this phase's
  narrowing is a measured no-op on it.
- **No device on the QA board lacks a platform AC-3/E-AC-3 decoder.** There is therefore no device set on which
  acceptance for the no-Dolby path can be claimed, and it has been removed from the QA queue rather than left on it
  for a seat to discover.

So the no-Dolby half rests on `PlatformAudioTest` (9/9) and the negotiation unit tests, and it stays that way until a
device without a platform Dolby decoder enters the house — the phase that first needs one re-opens this. The one item
still genuinely owed on a device is **a QoE row carrying `audio_decoder` from a real play**, which the Pixel can
prove; that is what the Pixel-set QA task covers.

This mirrors R335, whose GPU/4K/HDR path is unprovable for the same kind of reason. Two of the 29 `⚠ Partial` rows
are limited by hardware we do not own, and saying so beats keeping a test on a queue nobody can run.

## Amendment (2026-12-18, DEB-9197) — FR-R379-2: a platform audio decoder that failed on a mime is passed over for the process

**Why.** A native crash on the Pixel 9 (DEB-9131) came ~1 s after *Afspil* on a film with HEVC 4K video and an Atmos
(E-AC-3 JOC) track. Its frames are the audio renderer copying one E-AC-3 frame (3084 bytes) into a MediaCodec input
buffer. On that film the platform `c2.dolby.eac3.decoder` fails on **every** start (DEB-9133, 41 starts, release
build): `Codec reported err 0x80000000` 0.54–0.64 s after the first player's init, the engine released 34–64 ms
later, then FR-R379-2's rebuild plays it with FFmpeg. A film with no such track never does this. The likeliest cause
is a write into the failing codec's input buffer racing its teardown. That is not proven, because no crash occurred in
those 41 starts. The decoder bug is the platform's, but FR-R379-2 as written chooses to start the failing decoder again
on every new player screen, so it opens that window on every start.

**FR-R379-2a — Remember the failure for the process.** When FR-R379-2's retry fires because a **platform audio
decoder** failed, the app records that decoder together with **the sample mime of the track it was decoding, as Media3
reports it for the track's `Format`**. For the rest of the app process, the video player's renderers do not offer that
platform decoder for a track with that mime. With nothing else on the device offering it, FFmpeg takes the track under
the unchanged `EXTENSION_RENDERER_MODE_ON` (FR-R379-1). The player is not rebuilt and there is no detour.

- **The key is the track's own mime, not the decoder's family.** An Atmos track is `audio/eac3-joc`. A failure on one
  passes the platform decoder over for `audio/eac3-joc` only. Plain E-AC-3 (`audio/eac3`) and AC-3 (`audio/ac3`)
  tracks stay on `c2.dolby.eac3.decoder`, which plays them. Keeping them off FFmpeg is what this phase exists for (the
  channel-count crash above). So FFmpeg gets exactly the tracks it already gets today after the retry, without the
  detour first. Media3 also asks the codec selector for a JOC format's fallback mime (`audio/eac3`), so the rule has to
  be applied where the track's `Format` is known, not on the mime string the selector is given.
- **For the process, not persisted.** The record lives in memory and is gone when the app process ends. A firmware
  update can fix the decoder, and one transient failure must not demote it permanently. The cost is one failure and
  retry on the first such start after each app launch, so the window opens once per process, not on every start.
  Persisting it per install is not decided. If QA shows once per process is not enough, it comes back as its own task.
- **Unchanged:** the failing start's own FR-R379-2 retry (rebuilt with `EXTENSION_RENDERER_MODE_PREFER`, kept for the
  rest of that player screen), and a second failure on that preferring engine is still a failure (R306). The music
  engine, passthrough (a track the audio output takes is not decoded at all), the video decoders, the wire, strings and
  `platform_audio_decoders` (still read from `MediaCodecList` and not narrowed by this record) are all unchanged.
- **Rejected:** leaving it as written, because then every Atmos start runs into a known native crash window. Also
  rejected: making FR-R379-2's FFmpeg preference last for the process, because one unrelated failure would then put
  every later AC-3 track on FFmpeg, which is the crash this phase exists to avoid.

**Acceptance (amendment).**

4. A unit test of the decoder choice shows three things. Before any failure, nothing is dropped. After a recorded
   failure on an `audio/eac3-joc` track, the platform decoder is no longer offered for an `audio/eac3-joc` format.
   `audio/eac3` and `audio/ac3` formats still get the platform decoder.
5. On the `pixel-9` with an Atmos (E-AC-3 JOC) title started 5+ times in one app process: the first start shows the
   platform failure and FR-R379-2's retry, as today. Every later start logs FFmpeg as the audio decoder from the first
   player's init, with no `0x80000000` and no rebuild. A plain E-AC-3 or AC-3 film started after it in the same
   process still names `c2.dolby.eac3.decoder`. After the app process restarts, the first Atmos start tries the
   platform decoder again.

## Amendment (2026-12-18, DEB-9242) — FR-R379-2a: the first init of a later Atmos start still goes to the platform renderer, so the retry also covers a decoder that cannot be built

**What QA found (DEB-9206, Pixel 9 Pro, `1.83-7-gb262f1126-debug`).** After one Atmos start in a process, every later
Atmos start showed *Noget gik galt* and never played, until the app was force-stopped. Starts 2 to 6 each logged one
player `Init`, no `c2.dolby` allocation, and `ERROR_CODE_DECODER_INIT_FAILED` (`Decoder init failed: [-49999]`, no
suitable decoder) from `MediaCodecAudioRenderer`. FFmpeg was never started and no second player was built.

**Why.** FR-R379-2a said the decision is made where the track's `Format` is known and that FFmpeg then takes the track
from the first init. For an MKV that is not true at the moment Media3 hands a track to a renderer. The container header
only says `audio/eac3`; `RaviloMatroskaExtractor` declares `audio/eac3-joc` from the first sample (DEB-3162), after
track mapping. Mapping therefore sees plain E-AC-3, which the platform renderer still claims (and must keep claiming),
and the platform renderer then receives the JOC format and finds no decoder, because the record has already removed
it. That failure is a `DecoderInitializationException`, not the `MediaCodecDecoderException` FR-R379-2's retry was keyed
on, so the retry did not fire.

**Amended FR-R379-2a.** The record still does its job: the passed-over platform decoder is never created again in the
process (no codec is allocated, so the DEB-9131 window stays closed). The "from the first init, no rebuild" sentence is
withdrawn for an MKV Atmos track. What replaces it: FR-R379-2's retry **also fires on a `DecoderInitializationException`
from an audio renderer**, once per player screen as before. The rebuilt engine prefers FFmpeg and plays the track. A
later Atmos start therefore costs one quick failure with no codec involved (no `0x80000000`) and one rebuild, about the
detour DEB-9133 measured, and plays. Video decoder init failures are not retried: no video renderer uses FFmpeg. A
second failure on the preferring engine is still a failure (R306). Plain `audio/eac3` and `audio/ac3` are unchanged.

**Rejected.** Offering FFmpeg every `audio/eac3` track once a JOC failure is recorded, which would put plain E-AC-3 on
FFmpeg and reopen the channel-count crash this phase exists to prevent. Also rejected: holding back the extractor's
initial format until the first sample so mapping sees JOC; a track with no early sample would stall preparation.

**Acceptance (amendment).**

6. `PlatformDecoderFailureTest`: an audio renderer's `DecoderInitializationException` counts as a platform decoder
   failure (retry), a video renderer's and an unrelated cause do not.
7. On the `pixel-9`, one process, an Atmos title whose platform decoder fails there, started 5 times: every start plays.
   Every start after the first shows one failed first player (`ERROR_CODE_DECODER_INIT_FAILED`, no `0x80000000`, no
   `c2.dolby` allocation), a second `Init` and `audio decoder ffmpegLavc…`. A plain E-AC-3 and an AC-3 film in the same
   process still name `c2.dolby.eac3.decoder.*`. This replaces acceptance 5's "no rebuild".

## Amendment (2026-12-22, DEB-10047) — the audio-only re-encode stays in MPEG-TS: Jellyfin's fMP4 is withdrawn for these devices

**What QA found (DEB-10047, `lab-tv`, `1.83-176-gc99461e23-debug`, the lab backend).** *Sintel* (H.264, AC-3 5.1) did
not start, 3 of 3. The player showed R306's failure and *Try again* gave the same. Media3 refused the first media
segment: `Unexpected IllegalStateException: Top bit not zero: -2048` from `FragmentedMp4Extractor.parseTfdt`. The lab
TV is an emulator with no platform AC-3 decoder, so it is the first device on the QA board to take the path the
2026-10-12 section above could not test. The lab backend has no encoder of its own, so the stream was Jellyfin's.

**Why.** The 2026-10-08 rule turns `hls_hevc` on when the playing track is AC-3 family and the app is
`hls_hevc_capable`, so Jellyfin answers with fMP4 segments, the picture copied and the audio re-encoded to AAC. Jellyfin
runs that job with `-copyts -avoid_negative_ts disabled` and the fMP4 fragments keep the encoder's own times. An AAC
encoder's first packet lies before zero by its priming (libfdk_aac: 2048 samples), so the first audio fragment of a
job that starts at the file's start carries a decode time (`tfdt`) of −2048. Media3 reads that field as unsigned and
throws on a value with the top bit set. Measured on 2026-12-22 with Jellyfin's own command line and ffmpeg on the same
file:

| Job | First fragment's audio `tfdt` (1/48000 s) | Media3 |
|---|---|---|
| fMP4 from the file's start | −2048 | refuses the segment |
| fMP4 from a seek (`-ss`, a resume) | 997 936 for a start at 20.8 s | reads it |
| MPEG-TS from the file's start | no negative time: the muxer starts its clock at 10 s | reads it |

It does not depend on the picture's codec or on the file: the audio is re-encoded on every play that takes this path,
so every such play from 0:00, and every seek back to 0:00, fails on a Media3 player. Only an Android app reports
`platform_audio_decoders`, so only Media3 players take this path. On an installation with its own encoder (phase 313)
the play is almost always served by that encoder and never reads Jellyfin's answer. Prod's log holds 60 such starts
between 2026-12-03 and 2026-12-19: 57 on our encoder and 3 on Jellyfin's fMP4, where the copy was kept (DEB-4541
FR-1). Those 3 were one device resuming one title on one day; the two whose end is in the log resumed near 1:47 and
stopped near 3:32, so they played, as the table's second row says a resume does. No start from 0:00 on Jellyfin's
fMP4 is in that log. The failure is reached where our encoder is absent (the lab) or hands a play from 0:00 back to
Jellyfin.

**Amended rule.** On a device that reports `platform_audio_decoders`, the AC-3 family codecs it lacks leave the declared
audio codecs, as before. That is all `forPlatformAudio` does. The playing track no longer turns `hls_hevc` on, so the
negotiation for an Android app always carries the MPEG-TS transcoding profile and Jellyfin's stream has `.ts` segments.
An H.264 picture is copied in MPEG-TS, as it was in either container. An HEVC picture on Jellyfin's stream is re-encoded
to H.264: Jellyfin copies HEVC over HLS only in fMP4, which this player cannot start from 0:00. Where our encoder runs,
that answer is a re-encode of the picture, so the play goes to our encoder (phase 313) and gets its HEVC rungs; the
proven-path copy of DEB-4541 FR-1 no longer applies to an HEVC source on these devices, because Jellyfin's answer is no
longer a copy. The sentence *"the
negotiation also offers fMP4 with HEVC first, so an HEVC picture is copied, not re-encoded"* in the 2026-10-08 build
notes is withdrawn, and the start's log line loses its `, HEVC copied in fMP4` clause.

- **Unchanged:** `hls_hevc_capable` on the wire and what our own encoder does with it (it chooses HEVC rungs from
  `hls_hevc_capable` and never read the flag this amendment stops setting). Also unchanged: the narrowed audio list at
  every negotiation (start, R381's prepare, both restreams, Live TV's tune), 314's added AAC copy, and every client that
  sets `hls_hevc` itself (the Mac's player, the Cast receiver).
- **Rejected:** keeping fMP4 for an HEVC picture only. The audio is re-encoded there too, so the first fragment is
  refused the same way. Also rejected: keeping fMP4 for a start that resumes. A seek back to 0:00 or *Start over*
  would then fail mid-play. Also rejected: rewriting the fragment's time in the app. It would keep the HEVC copy only
  for a play that has already lost our encoder, at the price of a patched extractor path nothing else uses, and an
  installed app would still fail until it is updated.

**Tests.** `PlatformAudioTest`: an AC-3 play on an `hls_hevc_capable` device without the decoder negotiates the MPEG-TS
profile (`"Container":"ts"`, H.264 only) and `hls_hevc` stays off; a client that set `hls_hevc` itself keeps it. Whether
the player reads the stream is a device fact (Media3 against Jellyfin's real segments), so it is on the QA ticket.

**Acceptance (amendment).**

8. On a device with no platform AC-3 decoder (`lab-tv`), against a backend with no encoder of its own, an H.264 film
   with an AC-3 track starts from 0:00 and plays with sound; the stream's segments are `.ts`; the backend logs
   `no platform ac3/eac3 decoder — those are re-encoded (R379)` with no fMP4 clause.

## Amendment (2026-12-31, DEB-11732) — FR-R379-2: the retry also covers an audio output that refuses a passthrough track

**What happened.** Prod, 2026-12-30 20:21 UTC: a MediaTek Android TV (Sony BRAVIA, Ravilo 1.88 release) direct-played
a film twice. The film is H.264 in MKV with a DTS-HD MA 5.1 default track and an AC-3 5.1 track in the same language.
Both starts ended at 0 ms within 2 s on R306's failure screen, and *Try again* did the same. The first start's QoE row
reads `video_decoder=OMX.MTK.VIDEO.DECODER.AVC`, first frame at 773 ms, one frame rendered, and **no `audio_decoder`**.
The same set played an E-AC-3 title for 76 minutes straight afterwards. On this set every DTS play has a null
`audio_decoder`, including a 43-minute DTS-HD MA play on 2026-12-17. So the set does not decode DTS: its audio output
takes it as **passthrough**, and on 12-30 the output refused it.

**Why the retry did not save it.** FR-R379-2's retry is keyed on a platform *decoder* failing
(`MediaCodecDecoderException`, or since DEB-9242 an audio renderer's `DecoderInitializationException`). A passthrough
track has no decoder. When the audio output will not open or write the passthrough stream, the error's cause is the
audio sink (`AudioSink.InitializationException` or `AudioSink.WriteException`), and the play goes straight to R306.
The rebuild FR-R379-2 already does would have played it. Under `EXTENSION_RENDERER_MODE_PREFER` the FFmpeg audio
renderer comes first. It takes DTS and TrueHD and decodes them to PCM, which every audio output accepts, so nothing
is passed through.

**FR-R379-2b — A refused passthrough is retried like a failed decoder.** FR-R379-2's retry also fires when the error
comes from the **audio** renderer and its cause is an `AudioSink.InitializationException` or an
`AudioSink.WriteException`. The retry is the existing one: once per player screen, the engine rebuilt with
`EXTENSION_RENDERER_MODE_PREFER`, the same item, position, play/pause state and track choices. A failure on the
preferring engine is a failure (R306), as today. Nothing is recorded for the process: no platform decoder failed, so
FR-R379-2a's record is not written. The next start on a new player screen tries passthrough again, because the output
may take it by then (a soundbar switched back on). That costs about one second on a set whose output still refuses it.

- **Unchanged:** passthrough stays first where the output takes the format (FR-R379-1). The declared audio codecs, the
  server's track choice, direct play versus transcode, the music engine, video and the wire are all unchanged.
- **Rejected:** having the server pick the AC-3 track when a file has both. The server cannot see the set's audio
  output, so it would take lossless sound from every set whose output plays it. Also rejected: turning passthrough off
  for DTS on Android TV. That takes the bitstream away from every household with a receiver that decodes it.
- **Not decided here:** a later play on a set that still refuses passthrough costs a one-second detour each time.
  Remembering the refusal for the process, as FR-R379-2a does for a decoder, comes back as its own task if QA shows
  the detour is noticeable.

**Tests.** `PlatformDecoderFailureTest` (`:ravilo-ui:testDebugUnitTest`) gains three cases. An audio renderer's error
caused by an `AudioSink.InitializationException` counts as a retryable failure. An audio renderer's error caused by an
`AudioSink.WriteException` also counts. A video renderer's error never does.

**Acceptance (amendment).**

9. On the set above (`sovevaerelse-tv`), with its audio output in the state that refuses DTS, a film whose default
   track is DTS-HD MA starts from its detail page and plays with sound, with no failure screen. Logcat shows one
   failed first player with an `AudioSink` cause, a second `Init`, and `audio decoder ffmpegLavc…`. The set's CPU is
   weak (Cortex-A9) and FFmpeg decodes the lossless DTS-HD MA stream, so the film plays at least 10 minutes with no
   audible stutter and no `AudioTrack` underrun in logcat. If it cannot keep up, this comes back to Bárður before it
   ships. With the output in a state that takes DTS, the
   same film still plays by passthrough (`audio_decoder` null) with no rebuild. QA DEB-11742 records which exception
   and which audio route the set had. If it is not an `AudioSink` cause, this amendment is re-read before it ships.
