# Phase R335 — Ravilo on Linux plays: films, music and audiobooks through mpv

> Owner, 2026-09-30, after playing a film in the Flatpak on the GNOME desktop and getting R237's card: *"let's make
> the specs and then start implementing, so we can have full proper 4k support (on devices that have 4k support) on
> linux machines"*.

## Scope

Written 2026-09-30 (dev-authored) from `research-reports/ravilo-linux-flatpak-2026-09-29.md` §5. What was verified where, and
what is owed (a real GPU, a 4K display, HDR's look, path (b)), is in §Build notes and §Triage.

**Builds on** R328 (the desktop app; on Linux every seam but the player already answers), R329 (the player seam's
shape on the desktop: an engine behind `RaviloPlayer`/`MusicEngine`, frames copied into a three-buffer ring Skia
wraps, subtitles at R180's position, R237's card on failure), R333 (the Flatpak: `--device=dri` and `--socket=pulseaudio`
were reserved for exactly this), R237/R218 (failure and waiting copy), R284/R302 (a client tells the server the truth
about what it decodes), R283 (the audio codecs a client really plays), phase 177/R216 (decoder ceilings are measured,
never invented).

## The shape in six lines

1. **One engine, mpv through `libmpv`**, driven over JNA from `desktopMain` — the same binding pattern as the Swift
   library, without a library of our own to build. mpv plays every container and codec the household has (MKV, HEVC,
   AV1, DTS, TrueHD, PGS), decodes on the GPU where there is one, tone-maps HDR to SDR itself, and renders
   subtitles itself.
2. **Direct play, said honestly.** The Linux capabilities name what mpv plays; HDR10 and HLG are claimed because the
   picture that reaches the screen is right (tone-mapped by libplacebo), which is what "supports" means to the
   server's profile (a `false` forces a tone-mapped *transcode* instead — the opposite of 4K). No decoder ceiling is
   invented (`DecoderLimits.UNKNOWN`); a 4K file is offered as it is and the machine's decoder answers.
3. **Two ways to the screen.** (a) mpv's software render API writes the frame into R329's ring at the size of the
   surface, and Skia draws it — works on every machine, including one with no GL, and is the path of the first build.
   (b) mpv's own GPU output (`vo=gpu-next`) into an X11 child window embedded in the Compose window, zero copies,
   hardware decode to display — the path 4K deserves, taken when the display has GL and Compose can draw the chrome
   over the child (D3).
4. **Subtitles and audio are mpv's**: embedded tracks from the container, the ticket's sidecar files added to mpv,
   PGS drawn by mpv, the pick applied in place (`sid`/`aid`); R180's position and the S/M/L size become `sub-pos` and
   `sub-scale`. R329's Compose cue overlay stays the Mac's.
5. **Music and books** run on a second, audio-only mpv instance behind the same `MusicEngine` the Mac uses, with the
   Mac's session bookkeeping unchanged; WMA, Opus and Vorbis direct-play on Linux (mpv decodes them), so the server
   converts nothing.
6. **The Flatpak builds mpv from source** (mpv, libplacebo, libass as modules; FFmpeg from the runtime's
   `ffmpeg-full` extension; NVDEC headers), the recipe jellyfin-media-player's Flathub manifest already uses.

## Decisions

| # | Question | Decision |
|---|---|---|
| D1 | Engine | **mpv via `libmpv`** (research §5.2). GStreamer, the runtime's own, stays the fallback plan if mpv proves unbuildable on Flathub — nothing in the seams would change |
| D2 | Binding | **JNA in Kotlin**, no C of our own: ~20 functions (`mpv_create/initialize/set_option_string/command/get_property/set_property/observe_property/wait_event/terminate_destroy`, the render context's `create/render/update/free`), events on one daemon thread, properties polled into a snapshot with the Mac's 15 ms TTL |
| D3 | The picture | **(a) software render into the ring, the default everywhere** — the proven R329 path, at the surface's size so a 1080p window never pays for 4K, and (measured, build note 2) 3 ms a frame at 1080p, 5 ms for 4K on a 1080p surface. **Owner, 2026-09-30:** the users are on **GNOME with Wayland** on Ubuntu, Debian, Fedora or Arch, through the Flatpak — a path with no dependency on graphics-stack particulars is the one that works the same on all of them (the app reaches the Wayland session through XWayland, which every GNOME session ships). **(b) the embedded GPU window** exists behind `-Dravilo.video=gpu` as an experiment (an X11 child window, `vo=gpu-next`, Compose's interop blending for the chrome) and stays off until a real desktop shows the chrome drawing over it |
| D4 | Decoding | `hwdec=auto-safe` (VA-API, NVDEC, Vulkan — whatever the machine and the sandbox expose; a copy-back variant on path (a)) |
| D5 | HDR | **`supportsHdr10 = supportsHlg = true`**: mpv tone-maps (libplacebo) to the SDR window, so the file direct-plays and looks right. Dolby Vision profile 8 rides that (its HDR10 base layer); `supportsDolbyVision` stays false (profile 5 needs a DV decoder). When a Wayland/HDR display path exists for a child window, D5 is revisited |
| D6 | Capabilities | containers mkv/mp4/mov/avi/ts/webm; video h264/hevc/av1/vp9/mpeg2video/mpeg4; audio aac/mp3/ac3/eac3/dts/truehd/flac/opus/vorbis/pcm; `supportsEmbeddedTextSubs = true`; `hlsOnly = false`; decoder limits unknown |
| D7 | Music | one audio-only mpv instance (`vid=no`), the engine's queue/book logic untouched; music capabilities gain wma/asf, opus, vorbis, ogg |
| D8 | What the machine does while a film plays | the Inhibit portal (no screen blanking) and MPRIS (media keys, GNOME's player controls) are **R336**, not here — playback first |
| D9 | The dev loop | the host has no libmpv and the owner installs nothing on it: **the Fedora container is the bench** (`mpv-libs` 0.41 installed there); the app is built on the host and run on the container's XFCE display, and the Flatpak is built there too |

## Requirements

**FR-R335-1 — `Mpv`, the binding.** `ravilo-ui/src/desktopMain/…/desktop/Mpv.kt`: the JNA `Library` for `libmpv.so.2`
(loaded lazily, absent = `MpvPlayer.available == false` and the honest R329 fallbacks stay), the `mpv_event` and
`mpv_render_param` layouts, `mpv_get_property` for flag/int64/double/string, and `track-list` read as the JSON mpv
returns for a node. Nothing above the binding sees a pointer.

**FR-R335-2 — `MpvPlayer`, the engine**, the same surface `MacPlayer` gives `RaviloPlayerDesktop` and
`MusicEngineDesktop` (`load(url, mime, startMs)`, `play`, `pause`, `seekTo`, `setRate`, `setVolume`, `selectAudio`,
`state`, `error`, `debug`, `audioOptions`, `takeFrame`, `release`), so both actuals pick the engine by platform and
change nothing else. The state snapshot is R329's `MacPlayerState` (position, duration, buffered, time control, item
state, ended, first frame, size, dropped frames, stalls, seeking, wants-play) filled from mpv's properties:
`time-pos`, `duration`, `demuxer-cache-time`, `pause`, `paused-for-cache`, `core-idle`, `eof-reached`, `seeking`,
`video-params/w|h`, `frame-drop-count`, `idle-active`, and the `end-file` event's error. Options at creation: `vo=libmpv`
(path a) or `vo=gpu-next` + `wid` (path b), `hwdec=auto-safe`, `keep-open=yes`, `terminal=no`, `input-default-bindings=no`,
`audio-client-name=Ravilo`, `ytdl=no`, `cache=yes`, `demuxer-max-bytes` sized for a 4K remux, and `sub-visibility=no` until a
track is picked. A load is `loadfile <url> replace start=<s>`.

**FR-R335-3 — The picture, path (a).** `takeFrame(surfaceW, surfaceH)`: when `mpv_render_context_update` says a
frame is new, `mpv_render_context_render` writes `bgr0` at `min(video, surface)` size into the ring's next buffer
(the three-buffer discipline and the retired-buffers rule of R329 kept), and the surface draws it as today. On a
resize the buffers grow once. Nothing is rendered when no frame is new: a paused film costs no CPU.

**FR-R335-4 — The picture, path (b).** A `SwingPanel` hosting a heavyweight `Canvas` gives mpv its `wid`
(`Native.getComponentID`); the player chrome is Compose over it, which needs `compose.interop.blending` — probed at
first use on this machine (an X11 display, a GL context, and the blending property honoured) and remembered; when the
probe fails the player uses path (a) silently. `--stop-screensaver=no` (D8's portal will do it), `--force-window=no`.
The surface composable is one for both paths.

**FR-R335-5 — Subtitles.** The ticket's text tracks whose delivery is a file are added with `sub-add <url> auto` in
the ticket's order; embedded tracks come from the container. `subtitleTracks` is mpv's `track-list` filtered to
subtitles, in mpv's order, labelled as R329 labels (title, else language name, else `Sub N`), `deliveryMethod`
`embedded`/`external`; `selectSubtitleTrack(i)` sets `sid` (−1 = `no`); `setSubtitleScale` sets `sub-scale`
(S/M/L = 0.8/1.0/1.3 on mpv's default size, which is already R110's look); `sub-pos` and `sub-margin-y` keep R180's
position above the chrome. PGS is drawn by mpv. R329's Compose cues are not used when the engine is mpv.

**FR-R335-6 — Audio.** `audioTracks` from `track-list` (language, channels, title, default); `selectAudioTrack(i)` sets
`aid`. R181's remembered pick resolves against them as on Android.

**FR-R335-7 — Capabilities (Linux).** `DesktopCapabilities` answers D6 when `MpvPlayer.available`; `playsOnlyHls()`,
`switchesHlsAudioRenditions()` false; `supportsEmbeddedTextSubtitles()` true; `detectHdrSupport()` per D5;
`detectDecoderLimits()` unknown. With no libmpv the answers stay R329's conservative ones and the player fails at
once with R237's card, saying (new string, three languages) *Playback is not available in this build*.

**FR-R335-8 — Music and books.** `MusicEngineDesktop` builds `MpvPlayer(audioOnly = true)` on Linux; `musicMimeFor`
is unused there (mpv sniffs); `gapless-audio=weak`; a book's next part is fetched early exactly as on the Mac. The
Linux music capabilities: containers mp3/flac/m4a/mp4/aac/wav/ogg/opus/wma/asf; codecs mp3/aac/flac/alac/pcm/opus/vorbis/wmav2/wmapro.

**FR-R335-9 — Failure and waiting.** mpv's `end-file` with an error, or no first frame within R237's window, is
`playbackFailed` with the cause mapped to R237's copy (network, format, decoder); `paused-for-cache` is R218's stall;
`seeking` is R218's seek moment.

**FR-R335-10 — The Flatpak.** `flatpak/net.jebster.Ravilo.yml` gains, before the app module: `libass`, `libplacebo`
(OpenGL on, Vulkan on where the SDK's headers allow, no shader compiler needed for GL), `nv-codec-headers`, and `mpv`
(`-Dlibmpv=true -Dcplayer=false -Dlua=disabled -Djavascript=disabled -Dlibplacebo=enabled`), each pinned by tag and
checksum, FFmpeg from `org.freedesktop.Platform.ffmpeg-full` declared in `add-extensions` (already the runtime's
`ffmpeg` at build time). `finish-args` are unchanged: `dri` and `pulseaudio` were reserved for this. The Flatpak's
`LD_LIBRARY_PATH` reaches `/app/lib` so `libmpv.so.2` loads.

**FR-R335-11 — The Linux dev loop and tests.** `ravilo-desktop/README.md` says how: build the app image on the host
(`-Pravilo.desktopOnly=true :ravilo-desktop:createDistributable`), run it on the container's XFCE display as `xfce`
(`DISPLAY=:1`, libmpv from Fedora), screenshots from inside; the Flatpak from the container. Tests: the `track-list`
JSON → tracks mapping, the state mapping (`MpvState` from property values), the render-param packing, and — where
`libmpv` exists (the container) — one integration test that plays a generated file headlessly and sees frames;
elsewhere it skips, saying so.

**Amendment 2026-11-26 (DEB-5764) — FR-R335-12 — The engine starts under the viewer's own locale, and never fails without a word.**
Found on the 1.73 Flatpak in the QA lab (DEB-5754): a song loaded in the player bar and stayed at 0:00, no audio stream opened,
and `ravilo.log` said nothing. Reproduced in a container with the release bundle: libmpv refuses to start — `mpv_create`
returns NULL, `Non-C locale detected. This is not supported.` — while the process's `LC_NUMERIC` is not "C", and a desktop
session's `LANG` (`en_US.UTF-8`, `da_DK.UTF-8`, `de_DE.UTF-8`) puts it there. Only `C.UTF-8` or an unset locale worked, which
is every container this phase was verified in. Films failed the same way. This restores FR-R335-2, FR-R335-8 and FR-R335-9
(music and films play on a Linux desktop, a failure is R237's card); what it adds is:
1. **The numeric locale is "C" before every `mpv_create`.** `Mpv.useCNumericLocale()` calls libc's `setlocale(LC_NUMERIC, "C")`
   through JNA on each create, not once at load: a toolkit that starts later restores the session's.
2. **A player that cannot be made is a failed item and a log line.** `MpvPlayer.load` writes one stamped line to `ravilo.log`
   (`mpv: could not start the player (<cause>) — the song|film cannot play`) and reports the item failed, so R237's card (films)
   or R322's sheet (music) shows; the monitors keep reading until they see it. Before this, `load` returned silently, the
   state stayed empty and `loaded` stayed false, so no freeze watch, no sheet and no line could ever fire. Without libmpv at
   all (`available == false`) nothing changes: FR-R335-7's honest absence.
Tests: `MpvPlayerTest` — the locale helper turns a non-"C" `LC_NUMERIC` back to "C"; a `MpvLib` whose `mpv_create` is NULL gives
a failed item, `loaded` true, a non-network error and the log line; where libmpv exists, a player is made under the session's
locale. On-device: a Linux desktop in a regional locale plays a song with the position moving (QA).

**Amendment 2026-12-28 (DEB-11308) — FR-R335-13 — A machine with no sound device keeps the app open.**
Found beside DEB-11265 in the Fedora container (no audio device; software render): after an episode played for about 100 s,
Escape out of the player ended the whole process, the output's last line `../misc/dispatch.c:68: queue_dtor: Assertion
`!queue->lock_requests' failed.` just after ALSA/JACK "cannot find card 0" / "jack server is not running" — a native abort
while mpv's audio output was torn down. With a silent PipeWire sink the same steps left the app running, so the abort needs a
machine with no audio output; the exact cause inside libmpv is not measured. What this adds, for films and for music:
1. **The engine sets `audio-fallback-to-null=yes` on every player**, so when no output opens mpv plays on its own null output
   (the film plays silent, the clock runs) instead of leaving audio half-initialised. `ravilo.mpv.ao` still wins where set.
Tests: `MpvPlayerTest` — a film's and a song's player both set the option. On-device: a Linux machine or container with no sound
device plays an episode for 30 s, Escape returns to the series page and the app stays open (QA); whether the abort is gone is
decided there, not by the unit test.

**Amendment 2026-12-28 (DEB-11349) — FR-R335-13 — Leaving the player never destroys libmpv under a read.**
The retest of DEB-11308 (QA row DEB-11310) showed the abort is not about a missing sound device: with a silent PipeWire sink
present, Escape out of an episode still ended the process with `queue_dtor: Assertion '!queue->lock_requests' failed`. That
assertion is mpv's own dispatch queue being freed while a client call is still queued on it. The cause is ours: the player store
polls the engine from `Dispatchers.Default` (the failure watch, the position, the stall reads — each an `mpv_get_property`)
while `PlayerScreen`'s dispose runs `store.close()` and then `player.release()` on the UI thread, and `mpv_terminate_destroy`
ran under a poll that was still queued. What this adds, superseding the premise above that no device was the trigger:
1. **`MpvPlayer` guards its handle with a read/write lock.** Every call that uses the handle (state, tracks, load, seek, rate,
   volume, subtitles, the frame) holds it for reading; creating and releasing hold it for writing. `release()` therefore waits
   for the reads in flight, and a read that comes after sees no handle and answers as an unloaded player does — nothing reaches
   libmpv once its handle is destroyed.
2. `audio-fallback-to-null` (DEB-11308) stays: it is right for a machine with no device, and it was never the whole cause.
Tests: `MpvPlayerTest` — with a fake libmpv that counts property reads in flight, a poll on another thread during `release()` is
never in flight when the handle is destroyed and never calls libmpv after it. On-device: in `fedora-desktop`, with and without the
silent sink, a fresh process plays an episode for 30 s, Escape returns to the series page with no `queue_dtor` line, and a second
play and leave in the same process does the same (QA). The second symptom of DEB-11349 — a second play in one process ignoring
Escape — is not explained by this and is decided by that retest; if it persists it is its own finding.

## Out of scope

The Inhibit portal and MPRIS (**R336**) · AirPlay/Cast from Linux beyond what R330's JmDNS path already gives · HDR
passthrough to an HDR display · a Linux menu-bar redesign (the Swing strip under GNOME's title bar — a small R328
follow-up) · Windows.

## Acceptance

1. On the container's XFCE display (software decode, llvmpipe): a 1080p H.264/AAC MKV and a 4K HEVC MKV play from the
   local stack with picture and sound, seek, pause, audio switch and an embedded subtitle; the engine's dropped-frame
   count and CPU are recorded in the build notes (the container measures correctness, not speed).
2. On the owner's Linux desktop with a GPU, through the Flatpak: a 4K HEVC HDR10 remux from the household's server
   direct-plays (the ticket says direct play, `hwdec` reports a hardware decoder in `debug()`), tone-mapped, smooth
   at the file's frame rate; the audio pick and a PGS subtitle work in place.
3. Music and a book play on Linux; a WMA track direct-plays (the ticket's container is `wma`).
4. With `-Dravilo.video=gpu` on a machine where the probe passes, the chrome draws over the video; with `sw`, the same
   film plays through the ring.
5. `flatpak-builder` builds the manifest with the mpv modules in the container; the installed Flatpak plays.
6. Without libmpv (the plain app image on a machine without it) the player says *Playback is not available in this
   build* instead of *Something went wrong*.

## Open questions

1. **Does Compose 1.9's interop blending work on X11 with an OpenGL Skia backend?** It is documented for Windows and
   Linux as experimental. If not, path (b) waits for a Compose release, and 4K rides path (a) — which is what the
   Compose-desktop players in the wild do; measure it on the owner's machine before deciding it is not enough.
2. **NVDEC inside the Flatpak** — the `org.freedesktop.Platform.GL.nvidia-*` extension ships `libcuda`/`libnvcuvid`
   for the host's driver; verify on the owner's NVIDIA machine that `hwdec` reports `nvdec`, else `vaapi`/software.
3. **A 4K window on path (a)**: 33 MB per frame through zimg and a Skia upload; at 24 fps plausible on a desktop
   CPU, at 60 fps probably not. The build notes carry the numbers from wherever they can be measured.
4. **The failure copy for "no libmpv"** — three languages, R279's table.

## Build notes (2026-09-30)

Built the same day, on Debian, run in the Fedora container (`~/fedora`, D9): Fedora's `mpv-libs` 0.41 (libmpv API 2.5),
RPM Fusion's FFmpeg for H.264/HEVC decoders, two generated files — 1080p H.264 with two audio tracks and a SubRip
track, 4K HEVC 10-bit — and `Ravilo --mpv-bench` / `--mpv-window` (FR-R335-11), added to the app for exactly this.

1. **FR-R335-1/2 as specified.** `Mpv.kt` (the JNA surface), `MpvPlayer.kt` (the engine), `DesktopEngine.kt` (the
   shared surface; the Mac's `MacPlayer` is wrapped, not changed). Both desktop players pick the engine by platform;
   `MacPlayerState` stays the state's name on both — renaming it would have touched the Mac's files for nothing.
2. **The ring (path a) plays at the file's frame rate**: 1080p H.264 — first frame in 413 ms, 133 frames in 5.6 s
   (23.7 fps), 6 drops; 4K HEVC 10-bit — first frame in 850 ms, 24.0 fps, software decode on 32 cores. The first
   measurement said 33 ms of "render" at every size; that was mpv holding each frame until its display time
   (`MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME`, on by default). Off, the real cost is **3 ms a frame at 1080p and 5 ms
   for 4K scaled to a 1080p surface**, and the update flag paces the frames. `sw-fast` changed nothing measurable.
3. **Tracks, seek, picks:** mpv's `track-list` gives both audio tracks with language and channels and the subtitle
   with its codec; a seek to 2 s lands at 2.08 s; `aid` and `sid` follow the picks. Unit tests cover the JSON, the
   param layout and the honest absence.
4. **Path (b) is unproven** (open question 1). The plumbing works — with mpv's `x11` output the picture paints inside
   the embedded canvas — but the container has no GL for anyone: Skia falls back to software, mpv's `gpu`/`gpu-next`
   stay black, and the red Compose box of `--mpv-window` does not draw over the canvas. Whether interop blending
   composes the chrome over a native child on a real desktop is the first thing to try there; until then the ring is
   the default and `-Dravilo.video=gpu` is an experiment. The engine releases mpv before AWT destroys the canvas
   (Xlib's BadWindow would otherwise end the process).
5. **FR-R335-7's copy** (*Playback is not available in this build*) is **not done**: the failure card's text comes from
   `PlayerSessionState.Error` in common code with one generic kind, and a new kind touches every platform; R237's card
   shows as before. Owed.
6. **The Flatpak (FR-R335-10) builds and plays.** Modules: libass 0.17.4, nv-codec-headers n13.1.15.0, libplacebo
   v7.351.0 (Vulkan off), libXpresent 1.0.1 (mpv's X11 output wants it; the SDK lacks it), zimg 3.0.6 (build note 8),
   mpv v0.41.0 as a library (`-Dlibplacebo`/`-Dsdl2` are not options any more). **No codec extension is declared**: in
   Freedesktop 26.08 the decoders come with the runtime's own `codecs-extra` extension, installed with the runtime
   (the `ffmpeg-full` extension of 24.08 is gone from Flathub) — inside the sandbox H.264 and HEVC decode. The bench
   inside the sandbox (`flatpak run --filesystem=<media>:ro --command=/app/ravilo/bin/Ravilo net.jebster.Ravilo
   --mpv-bench …`): both files play, tracks, seek and picks as outside; `hwdec` picked `vulkan-copy` on the container's
   software Vulkan (a real GPU's Vulkan is a hardware decoder there). R333's `--local` render changed twice for this:
   it clones the checkout's HEAD (a `dir` source walked every module's build output and the backend's unreadable
   files) and matches the app module's source line by line (its regex had crossed into the mpv modules).
7. **FR-R335-7's copy is done after all:** `LoadErrorKind.PLAYBACK_UNAVAILABLE`, *Playback is not available in this
   build* (da/fo drafts), raised by the player store when the desktop reported no engine; Android and web compile.
8. **zimg.** The first sandbox build rendered a 1080p frame in 30 ms and a 4K one in 50 ms against 3 and 5 ms outside:
   mpv's meson had found no zimg in the SDK and used swscale. With zimg as a module the sandbox matches the bare
   engine — **1080p 24.6 fps at 3.5 ms a frame, 4K HEVC 24.7 fps at 6.7 ms**, software decode; with `auto-copy-safe`
   the container's software Vulkan is picked (`vulkan-copy`, 17 ms at 4K), which on a real GPU is a hardware decoder.
9. **Not measured anywhere yet:** hardware decode (`hwdec` reports `no` in the container — CUDA has no driver there,
   VA-API no device), a 4K surface, a real display's frame pacing, HDR tone-mapping's look. Acceptance 2 is the
   owner's Linux desktop with a GPU.

## Triage (2026-10-09, against `main` `12bffb29`)

- **FR-R335-7 is done** (build note 5 said owed): `LoadErrorKind.PLAYBACK_UNAVAILABLE` → `player.unavailable`
  (*Playback is not available in this build*), chosen in `PlayerStore` when `PlaybackAvailability.unavailable`.
- **Owed: a real GPU** — the GPU-window path (b), a 4K display and HDR's look; only on a Linux desktop with a GPU
  (never Skiko/Xvfb on the dev host; the `~/fedora` container has no GL).
