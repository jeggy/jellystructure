# Phase 313 — Our own encoder makes every quality at once

> Owner, 2026-10-08, after the streaming re-review: *"Then let's change and use our own encoder if that makes the
> experience better."* (This reverses the same day's "stay on Jellyfin". Plan:
> `specs/research-reports/ravilo-streaming-plan-2026-10-08.md`, step 4.)

## Scope

Written 2026-10-08 (dev-authored), against `main` `79779ad1`; **dev-reviewed 2026-10-08** (see the end). Touches the
backend (a new encoder beside R291's rendition jobs, the composed master, `PlaybackService`), the Docker image and
compose files (GPU and ffmpeg), and the admin's *Playing now*. No app release is needed for the backend half: every
adaptive player already reads a composed master (308). Builds on **308** (the ladder table, the composed master, the
players' ABR), **309** (the per-device record, the start rung, the prewarm and its leave signal), **R291** (our own
ffmpeg runner and audio renditions), **180** (teardown), **310/312** (the stop path). The build, live-test and
amendment notes below are dated records of what was built, measured and found when — the board task (DEB-315) is the
status, here as everywhere.

## What happens today

From `specs/research-reports/ravilo-streaming-evidence-2026-10-08.md` and `…-approach-2026-10-08.md`:

- **Most plays never transcode** (94 % of Android TV plays, 86 % of phone plays, 1–2 s to the first frame). The rest
  are where viewers feel it.
- **A transcode is a Jellyfin job, one per ladder rung.** Its ffmpeg needs a **median 8.5 s (p90 16 s)** to its first
  frame and then runs 4–11× realtime. Phone transcodes start in a median 13 s. Each job probes with
  `-analyzeduration 200M -probesize 1G` (4.6 s on a cold disk for a 4K REMUX with image subtitles, 78 ms with small
  limits), and each decodes the 4K source on its own.
- **Every rung switch and every seek is a new cold job.** 25 of the 57 jobs in the logs were restarts at a seek or
  resume position. A step up stalled 2.7 s on Stue TV's Chromecast; a remote receiver stalled 29 s.
- **Every transcode is H.264 SDR** (`AllowHevcEncoding=false`): HDR TVs see tone-mapped SDR.
- **The backend container has no GPU** (`DeviceRequests: null`, 64 MB `/dev/shm`). Its ffmpeg is Debian's **5.1**:
  `h264_nvenc`, `hevc_nvenc`, `scale_cuda`, `overlay_cuda` and `libplacebo` are there, `tonemap_cuda` is not. Jellyfin's
  container has both cards and jellyfin-ffmpeg **8.1.2**.
- The cards: **Quadro P4000** (no NVENC session cap) and **RTX 2060 SUPER** (consumer cap, 8 sessions on current
  drivers). At most 4 concurrent video encodes have been seen.
- **R291's runner already works:** our own ffmpeg per audio rendition, segments made on request, paused (SIGSTOP)
  when ahead, restarted on a seek, first segment in 0.6–0.8 s, served at `/api/tv/stream/{id}`.

## Principles

1. **One play, one encoder process.** The source is read and decoded once; every rung comes from that decode.
2. **Every rung exists at every segment boundary**, keyframe-aligned, so a player switches up or down without waiting.
3. **We already know the file.** Our own scan's tracks replace Jellyfin's 1 GB probe.
4. **Jellyfin's transcode stays as the fallback**, chosen per play by rule, never by guessing after a failure.
5. **Nothing changes for the viewer except speed and picture.** No setting, no quality menu (308 FR-308-6).

## Requirements

### FR-313-1 — The job

- One **encoder job per play** (device × item × chosen audio/subtitle), owned by the backend.
- **Started** by Play, or earlier by 309's detail-page prewarm (> 2 s on a detail page, or a cast sheet with a
  receiver chosen). The prewarm's job is **adopted** by Play when the play matches it (same device, item, start
  position within one segment, same audio/subtitle). Otherwise it is stopped and a new one started.
- **Stopped** by 180's teardown (the play's stop, a superseding start, the watchdog), by 309's leave signal (the viewer
  left the detail page without pressing Play), or after **60 s without a segment request** (idle kill, as R291's
  `IDLE_MS`).
- **Paused** (SIGSTOP) once it is **40 s** ahead of the furthest segment any rung has been asked for; resumed when
  requests come within 20 s. A two-hour film is never encoded ahead for nobody.
- One job serves **all** its rungs. A rung no player reads costs only its encoder slice, never a second decode or disk
  read.

### FR-313-2 — The input

- The source is the file on **this server's disk** (R291's `localFileOf`). A file the backend cannot read falls back to
  Jellyfin (FR-313-12).
- **No 1 GB probe.** The job maps streams by index from our scan's `Track` rows (`-map 0:v:0`, the chosen audio, the
  chosen subtitle) and opens with small probe limits (`-probesize 5M -analyzeduration 5M`; measured at 78 ms against
  4.6 s). A burned-in image subtitle needs its frame size: it comes from the scan, never from probing.
- A source our scan has not described (no tracks yet) falls back to Jellyfin.

### FR-313-3 — The ladder

> *Amendment 2026-11-14 (DEB-4541):* the table gains 360p and 240p floor rungs, and on a path not known to be fast they
> are kept ahead of the rungs just under the top. See FR-2 of
> [`a-thin-path-always-has-a-lower-rung.md`](a-thin-path-always-has-a-lower-rung.md).

- 308's table stays the one table (`VideoLadder.kt`): top, 1080p 12, 1080p 8, 720p 4, 480p 1.5 Mbps; rungs above the
  device's decode ceiling or not clearly below the one above are left out.
- **The top rung is capped by its own output resolution**, not the source's bitrate: about 20 Mbps for 2160p HEVC,
  12 Mbps for 1080p H.264, 8 Mbps for 1080p HEVC (one table next to the ladder). The 2026-10-06 cast's 24.4 Mbps 1080p
  H.264 top rung is the case this removes.
- **309 decides which rungs a play gets and where it starts**: the per-device record, FR-309-13's real measurements,
  the start rung. The encoder makes exactly the rungs listed in the master, at least the start rung, the one below and
  the one above, and up to **4 rungs** per play (FR-313-8's budget may lower that).

### FR-313-4 — Codec per device

- **HEVC rungs (10-bit, HDR kept)** for a device that decodes HEVC over HLS and declares the source's HDR form
  (`supports_hdr10`, `supports_hlg`; Dolby Vision is sent as its HDR10 base layer). The BRAVIAs and the Pixel qualify;
  the Chromecast HD and the web in most browsers do not.
- **H.264 SDR rungs** for every other device, tone-mapped on the GPU when the source is HDR (`libplacebo`, or
  jellyfin-ffmpeg's `tonemap_cuda`, FR-313-11). The tone-map runs **once**, before the split into rungs.
- A device gets **one codec family** per play: the master lists either HEVC rungs or H.264 rungs, never a mix, so a
  player can't switch codec mid-play.
- **Dolby Vision 7 with an enhancement layer** plays as its HDR10 base layer (the enhancement layer is dropped).
  Profile 5 (no HDR10 base) is tone-mapped by `libplacebo`'s Dolby Vision support, or falls back to Jellyfin when the
  image's ffmpeg can't.
- HDR10+ dynamic metadata is not carried into the rungs (static HDR10 only); stated, not hidden.

### FR-313-5 — Audio

- Audio comes from the **same process** as R291's renditions, not from a second job. Every audio track the master
  lists is one `-map` in the encoder job (AAC stereo/5.1, or AC-3/E-AC-3 where the device decodes it), on the same
  segment timeline as the video.
- Switching audio stays instant (R291): the player picks another rendition in the master; nothing restarts.
- R291's separate audio jobs remain for direct-play files that only need a rendition, and for the Jellyfin fallback.
- *Amendment 2026-10-30 (DEB-3093):* which codec, and when a track is copied rather than encoded, is at the end of this
  file.

### FR-313-6 — Subtitles

- **Text subtitles** (SRT, ASS, WebVTT, `mov_text`) are served as **WebVTT** renditions in the master (converted once
  per file and cached), never burned in.
- **Image subtitles** (PGS, VobSub) are burned in only when the viewer picks one (`overlay_cuda` on the GPU, the
  subtitle's frame size from the scan).
- **A burn-in switch** (turning an image subtitle on, off or to another track) **replaces** the job: a new job starts at
  the current segment with the new overlay, the player is handed the new master by R284's restream at the same
  position, and the old job is stopped once the new one has served its first segment. No other switch restarts the
  job.

### FR-313-7 — Segments, seek and the master

- **Segments are 2 s fMP4 (CMAF)**, one init segment per rung, keyframes forced at every segment boundary
  (`-force_key_frames "expr:gte(t,n_forced*2)"`, scene-cut off, fixed GOP), the same boundaries for every rung and for
  audio.
- **Seek:** a request for a segment the job cannot reach within **20 s** of what it has made (forward) or before what it
  has kept (backward) **restarts the job at that segment's keyframe-aligned start**. Segments already made are kept for
  as long as they fit FR-313-9's cap, so seeking back into them needs no encode.
- **The master is ours** (308's `composeLadderMaster`, extended): every rung's `BANDWIDTH`, `RESOLUTION` and `CODECS`
  from the encoder's own settings, the audio and WebVTT groups, the start rung first (309).
- Segments and playlists are served from `/api/tv/stream/{id}/…` as R291's are. The URL carries no credential.

### FR-313-8 — The encode budget, across viewers

- The backend counts its own encoder sessions per card. The **P4000 carries ladder jobs** (no session cap). The
  2060 SUPER is used only when the P4000 is full, and only up to **6 of its 8 sessions** (Jellyfin's own jobs and its
  trickplay also use that card).
- A job needs one NVENC session per rung and one NVDEC session. When a new play doesn't fit, it gets **fewer rungs**
  (the start rung, then the one below). Only when even one rung won't fit does the play fall back to Jellyfin.
- A prewarm (309) never takes a slot a real play needs: a prewarm job is the first stopped when slots run out.
- `/api/health` gains an `encoder` block: sessions per card, jobs, rungs, paused, fallbacks in the last hour.

### FR-313-9 — Disk

- Segments go to a tmpfs: the backend container gets `shm_size` raised (2 GB) or a dedicated tmpfs mount at
  `/transcode/js` (≈ 1 GB per 4K play at 3–4 rungs over FR-313-1's 40 s ahead plus what's kept behind).
- A total cap (default 4 GB, in config). Over the cap, the oldest kept-behind segments of the least recently read rung
  go first. Never the segments ahead of a playhead.
- Everything a job wrote is deleted when it stops; a sweep at start deletes leftovers from a crash.

### FR-313-10 — The Jellyfin side

> *Amendment 2026-11-14 (DEB-4541):* "transcode" includes Jellyfin's video copy. A copy to a player that adapts comes to
> our encoder unless the device's record proves the path carries twice the copy's bitrate. See FR-1 of
> [`a-thin-path-always-has-a-lower-rung.md`](a-thin-path-always-has-a-lower-rung.md).

- **No Jellyfin transcode job and no Jellyfin stream URL** for a play our encoder serves. So no `PlaySessionId`
  variants, no Jellyfin ping timer, and no second session that could send 312's stray stop.
- Watch state still goes through `/Sessions/Playing`, `/Progress` and `/Stopped` (310's writer), with the same
  identity and `PlayMethod: Transcode`. Jellyfin's dashboard then shows the play as playing, but not as one of its own
  transcodes.
- Jellyfin's `PlaybackInfo` is still asked once per play for what it is good at: whether the device can direct-play
  (183/306/309's gate). Our encoder is used only where the answer is "transcode".

### FR-313-11 — The image and the container

- The backend image ships **jellyfin-ffmpeg** (the same build Jellyfin uses, for `tonemap_cuda`, `overlay_cuda`,
  current NVENC/NVDEC and Dolby Vision handling) in place of Debian's ffmpeg 5.1, or beside it for the encoder only.
- The compose files pass the GPU to the backend (`deploy.resources.reservations.devices: nvidia, capabilities: [gpu,
  video, compute]`), as Jellyfin's already is.
- The backend runs without a GPU too: then every transcode falls back to Jellyfin, and `/api/health` says so.

### FR-313-12 — When Jellyfin does it instead

> *Amendment 2026-11-05 (DEB-3627):* "fails at start" includes a job that is still running and has written nothing. A cold
> card gets 15 s, and the play in flight moves. See the amendment of that date at the end of this file.

Decided per play, before the job starts, and logged with the reason (`encoder: fallback to Jellyfin — <reason>`):
no GPU or no slot (FR-313-8), the file isn't on our disk or not scanned, a video codec the image can't decode on the GPU
(VC-1, MPEG-2 interlaced — measured in 313a), Dolby Vision profile 5 when `libplacebo` can't tone-map it, a live TV
channel, and a music or audiobook stream (never this encoder). A job that fails at start (no first segment within
5 s) falls back once, and records why.

### FR-313-13 — Measured, and visible

- QoE gains `encoder` (`ours` / `jellyfin` / `direct`), the time from Play to the first segment served, and the rung
  count. The admin's *Playing now* shows *our encoder · 4 qualities · HEVC HDR* or *Jellyfin* beside 308's current
  variant.
- The backend logs one line per job: start (source, rungs, codec, card, start segment, why), the first segment's time,
  every restart (seek / burn-in switch) and the stop.

### FR-313-14 — What changes in 309

- **Dropped once 313e makes this the default:** FR-309-6's warm rungs (every rung is already running in the one job)
  and FR-309-7's decision cache (the start is ~1 s).
- **Relaxed:** FR-309-4's climb rule falls back to the players' stock values (Media3's 10 s, Shaka's stock switch
  interval), since a climb never waits for an encode.
- **Unchanged:** the per-device record, FR-309-13, the speed test, the start rung, the early step-down (the receiver
  enforcing it over Shaka), the direct-play gate, the stall rule, the leave signal (it now stops our job), mpv/AVPlayer.

## Non-goals

- Pre-encoding titles ahead of time (the plan's "later").
- Music and audiobooks (direct play / R291 as today).
- Live TV (Jellyfin's path).
- HDR10+ dynamic metadata and Dolby Vision RPU in the rungs.
- Replacing direct play: a file the device can play untouched is still played untouched.

## Acceptance

1. A transcoded 4K HDR film on Stue TV (HEVC HDR rungs) and on the Pixel: **first frame ≤ 1.5 s after Play**, or
   ≤ 0.5 s when 309's prewarm ran.
2. The same film on a Chromecast (H.264 SDR rungs, tone-mapped): first frame ≤ 2 s; a throttle from 50 to 5 Mbps
   mid-film steps down with **0 stalls**, and back up when lifted, with **0 stalls**.
3. A 15-minute forward seek resumes in **≤ 2 s**; seeking back into already-made segments resumes in ≤ 0.5 s.
4. Turning a PGS subtitle on mid-film: picture with the subtitle within 2 s, no stall after.
5. Three viewers transcoding at once: no fallback to Jellyfin while the P4000 has sessions; `/api/health` shows the
   sessions and rungs.
6. Jellyfin's log shows one start and one stop per play, and no transcode job, for every play our encoder serves.
7. With the GPU removed from the backend's compose file, every transcode still plays, through Jellyfin.

## Tests

1. The command builder: rungs, codec, keyframe forcing, segment length, maps, probe limits, tone-map once before the
   split, burn-in overlay, per device kind (BRAVIA HEVC HDR, Pixel HEVC, Chromecast H.264 SDR, web H.264).
2. The top-rung cap by output resolution; the rung list from 309's record and FR-313-8's budget.
3. The master: one codec family, the start rung first, `CODECS`/`RESOLUTION`/`BANDWIDTH` per rung, audio and WebVTT
   groups.
4. The job lifecycle with a fake process: start, adopt a prewarm, pause ahead, resume, seek restart, keep-behind,
   idle kill, stop on teardown, stop on the leave signal, the crash sweep.
5. The budget: sessions per card, fewer rungs before fallback, a prewarm stopped first.
6. The fallback rules, each with its logged reason.
7. The disk cap: eviction order, never a segment ahead of a playhead.
8. Jellyfin side: one `/Sessions/Playing` start, progress and stop per play, no Jellyfin stream URL handed out.
9. An integration test in the e2e stack (a short HEVC HDR fixture, CPU encode in CI): segments of every rung align at
   every boundary (same PTS), a switch mid-play decodes without a gap.

## Open questions (dev)

1. **Measure first (313a):** NVENC throughput on the P4000 for one 4K HDR source → 3–4 rungs (HEVC and H.264),
   `realtime ×` and first-segment time. This decides FR-313-3's rung count per play and whether the 2060 SUPER is
   needed at all.
2. The 2060 SUPER's session cap on the installed driver (8 assumed), and whether Jellyfin's `cu:0` is the 2060 SUPER as
   the evidence report suggests.
3. **Chromecast:** does the household's Chromecast (CAF, Shaka or MPL — see the R266 review's `useShakaForHls`) play
   fMP4/CMAF HLS and HEVC rungs? If not, it gets TS segments and H.264 only; measure on the device.
4. Licensing and size of shipping jellyfin-ffmpeg in our image (GPL build; the image is public on GHCR).
5. Whether `libplacebo` in the image tone-maps Dolby Vision profile 5 correctly, or profile 5 always falls back.
6. 2 s segments vs 3 s: Media3 and Shaka handle 2 s fine; confirm the request rate through Caddy is no issue.

## Build order

- **313a — measure and plumb:** the GPU in the backend container, jellyfin-ffmpeg in the image, the P4000 measurements
  (open question 1), the health block. No player sees anything yet.
- **313b — H.264 ladder:** the job, the input, the ladder, segments, seek, the master, the budget, disk, the Jellyfin
  side, the fallback; behind a config switch, on for the dev stack.
- **313c — HEVC and HDR:** HEVC rungs for HEVC devices, the tone-map once for H.264 rungs, Dolby Vision base layers.
- **313d — subtitles:** WebVTT renditions and the burn-in switch.
- **313e — make it the default:** on for every transcode; 309's FR-309-6/-7 removed; the Jellyfin path stays as the
  fallback.

## Dev review (2026-10-08, against `main` `cfbba310`)

Read against `AudioRenditionJobs.kt`, `AudioRenditions.kt`, `VideoLadder.kt`, `PlaybackService` (`withRenditions`,
`releaseEncodes`, `TICKET_TTL_MS`), `TvRoutes.kt` (`/tv/stream/{id}/…`), `AuthPlugin.kt`, the `Dockerfile`, both
compose files in the deployment and Jellyfin's, and on the host: `nvidia-smi`, the NVIDIA container toolkit, the
`/dev/nvidia*` nodes, `/dev/shm`, and the jellyfin-ffmpeg build in Jellyfin's container (filters, encoders, build
configuration). **Not measured:** NVENC throughput (open question 1). A household play started two minutes before the
measurement would have run, so it stays 313a's first step. The design holds; fifteen items, one for the owner.

1. **The GPU can reach the backend container, as Jellyfin's does.** Driver 550.163.01, NVIDIA container toolkit 1.20,
   default runtime `runc`; Jellyfin gets both cards through a `DeviceRequests` entry (`driver: nvidia`, all devices,
   `capabilities: [gpu]`) plus `NVIDIA_VISIBLE_DEVICES=all` / `NVIDIA_DRIVER_CAPABILITIES=all`. The device nodes are
   `0666`, so the backend's uid 1000 needs no extra group. FR-313-11: mirror that stanza, with
   `NVIDIA_DRIVER_CAPABILITIES=compute,video,utility`. **Put it in a separate override file** (e.g.
   `docker-compose.gpu.yml`): the public compose must still start on a machine without an NVIDIA card (the repo is
   public), and FR-313-11's "runs without a GPU" then holds by construction.

2. **Which card is which.** `nvidia-smi` index 0 is the P4000 (bus 08:00.0), index 1 the RTX 2060 SUPER (42:00.0). CUDA
   numbers devices fastest first by default, so Jellyfin's `-init_hw_device cuda=cu:0` is almost certainly the 2060
   SUPER (consistent with 2026-10-05, when `nvidia-smi` showed Jellyfin's ffmpeg on GPU 1). Our encoder must set
   `CUDA_DEVICE_ORDER=PCI_BUS_ID` (or address the card by UUID) and choose the P4000 deliberately.

3. **Count sessions from the card, not only our own.** FR-313-8 counts "its own encoder sessions per card", but
   Jellyfin's jobs and trickplay share the 2060 SUPER. Read the live counts from NVML at each start
   (`nvidia-smi --query-gpu=encoder.stats.sessionCount`, or the library). A paused (SIGSTOP) job **keeps** its NVENC
   sessions, so paused jobs count as holding them until they are stopped.

4. **The P4000 is Pascal.** It has one NVENC engine, HEVC Main 10 encode but no HEVC B-frames, and lower quality per
   bit than the Turing 2060 SUPER. A four-rung 4K HEVC job may not reach the ≥ 1.5× realtime the targets need. 313a
   decides: H.264 ladders on the P4000; a 4K HEVC top rung on the 2060 SUPER (within the 6-session limit) if the P4000
   can't keep up. One job stays on one card (no frame copies between cards).

5. **ffmpeg in the image.** The backend image is Debian 12 (bookworm) with Debian's ffmpeg **5.1** (no `tonemap_cuda`).
   The jellyfin-ffmpeg in Jellyfin's container is the **trixie** package `jellyfin-ffmpeg8 8.1.2`, 218 MB, GPL v3, built
   with `libfdk-aac`. Our image is public on GHCR, so avoid redistributing fdk-aac. Lean: **jellyfin-ffmpeg's portable
   GPL build**, pinned by version and SHA-256, in `/usr/lib/jellyfin-ffmpeg`, used by the encoder only. Its built-in
   `aac` encoder replaces fdk (R291 already uses `aac`). Moving the whole image to trixie is the alternative. Debian's
   ffmpeg + `libplacebo` would need Vulkan and the `graphics` capability in the container, so no.

6. **R291's runner is the base, with three differences.** (a) It writes to `/tmp/js-renditions`, the container's
   overlay disk, not a tmpfs. Mount a dedicated tmpfs with a `size=` limit for the encoder (the host's `/dev/shm` is
   63 GB), so FR-313-9's cap is enforced by the kernel too. (b) A segment is read whole into a `ByteArray` and sent with
   `respondBytes`. A 2 s 4K rung is ~5 MB per request, and that churn hits K/N's GC (phase 228). Stream video segments
   from the file in chunks instead. (c) `IDLE_MS` is **90 s**, not 60 (FR-313-1's text). Its segments are 3 s MPEG-TS
   aligned to Jellyfin's; inside a 313 job, audio follows the video's 2 s fMP4 timeline. R291's own jobs (direct-play
   renditions, the Jellyfin fallback) keep theirs. One master never mixes the two timelines.

7. **The stream URL is a bearer, so its id must be unguessable.** `/api/tv/stream/` is a public prefix in
   `AuthPlugin`, and `AudioRenditions.randomId()` uses `kotlin.random.Random`, not a cryptographic generator. Today it
   guards audio segments; with 313 it guards whole films. Take 128 bits from `getrandom`/`/dev/urandom` (313b, which
   fixes R291 at the same time). An id expires with its ticket (4 h); resuming after that re-issues it through the
   normal restream.

8. **"No app release is needed for the backend half" is true only for the Cast receiver and post-308 builds.** Ravilo
   1.50 does not declare `hls_adaptive` (308's re-review), so installed phones and TVs never get a ladder. **But they
   can still get our encoder:** a **one-rung** master (the rung 309's rules pick) gives a non-adaptive client a ~1 s
   start instead of Jellyfin's 8.5 s, with no app change. Media3 1.50 plays a single-variant fMP4 HLS. Add this as an FR
   in 313b: the quickest felt win for every installed app.

9. **What each player needs in the master and the segments.** HEVC in fMP4 must use the `hvc1` sample entry
   (`-tag:v hvc1`) or AVPlayer/Safari refuse it. `CODECS` must be exact (`avc1.6400xx`, `hvc1.2.4.L1xx.B0`, `mp4a.40.2`,
   `ec-3`), computed from each rung's profile and level. Media3 drops a variant whose codec string its decoders don't
   support, so a wrong string silently hides rungs. HDR10 rungs carry `VIDEO-RANGE=PQ` (HLG: `HLG`); every rung carries
   `FRAME-RATE` and `CLOSED-CAPTIONS=NONE`. Tests for each string.

10. **The Chromecast.** CAF's default HLS player assumes MPEG-TS unless the load request sets
    `hlsSegmentFormat`/`hlsVideoSegmentFormat` to FMP4; with 309a0's `useShakaForHls`, Shaka handles fMP4. The encoder
    supports both muxings, one per job: **TS for the receiver** until 309a0 is verified on the device, fMP4 elsewhere.
    HEVC rungs on a receiver only when its own capabilities say HEVC. The BRAVIA's built-in Cast may; a Chromecast HD
    does not.

11. **A restart must line up with what was already made.** After a seek or burn-in switch the new job must produce the
    same init segment and continuous `tfdt`/PTS for its `start_number`: identical encoder settings, `-copyts` and the
    segment's start offset, as R291 does for TS. Kept-behind segments from an earlier job then sit in the same rung, so
    a test decodes segment k from the restarted job right after segment k−1 from the first.

12. **Jobs have a fixed set of rungs.** A running ffmpeg can't gain an output, so a prewarm (309) starts with the full
    rung set the play will use, and adoption (FR-313-1) requires the same set. Starting the full set is cheap: it
    pauses 40 s ahead.

13. **Teardown.** `releaseEncodes` today calls Jellyfin's `stopActiveEncoding` and `audioRenditions.stopFor`. With 313,
    a play has no Jellyfin job, so it stops **our** job by the play's key and skips the Jellyfin call. 312's "release
    the encodes only" path is the same call. PlaybackInfo still mints a `PlaySessionId` (it starts nothing), and the
    Jellyfin session keeps `PlayMethod: Transcode` (FR-313-10).

14. **Tests are feasible as listed.** `AudioRenditionsTest`/`VideoLadderTest` show the pattern for pure builders.
    Lifecycle tests use a fake process like R291's. The e2e alignment test (Test 9) needs libx264/libx265 in the CI image
    (CPU encode, no GPU).

15. **Build order:** 313a also does items 1, 2, 5 and the tmpfs mount; 313b adds item 7 and item 8's one-rung mode
    first, then the ladder.

**For the owner:**

- **Q1 — Installed apps (1.50) and our encoder:** they can't use a ladder until the app update, but a **single fixed
  quality from our encoder** starts in ~1 s instead of ~8.5 s, with the quality chosen from the device's record. Options:
  (a) **yes, as soon as 313b works (lean)**; (b) only after the app update brings the ladder, so installed apps keep
  Jellyfin's single stream until then.

## Decided by the owner (2026-10-08, after the dev review)

1. **Installed 1.50 apps get our encoder as one fixed quality as soon as 313b works** (Q1, the lean): ~1 s starts for
   every installed app before any app release; the ladder follows with the app update.


## Build notes (2026-10-08, worktree branch, not merged or deployed)

### 313a — measured on the household host (nobody watching; Jellyfin's container and its jellyfin-ffmpeg 8.1.2)

Source: a 4K HDR10 HEVC REMUX (3840×2160, ~50 Mbps), 60 s of film from 10:00. Cards: `nvidia-smi` index 0 = Quadro
P4000 (bus 08:00.0), index 1 = RTX 2060 SUPER (42:00.0); with `CUDA_DEVICE_ORDER=PCI_BUS_ID` CUDA's numbering matches.

| Run (one ffmpeg, one decode) | First segment | Speed | Notes |
|---|---|---|---|
| H.264 SDR, 4 rungs (1080p 12 · 1080p 8 · 720p 4 · 480p 1.5 Mbps), tone-mapped once, P4000, **no kernel cache** | 17.7 s | 2.1× | see below |
| same, **CUDA kernel cache warm** | **2.0 s** | **4.7×** | |
| HEVC Main 10 HDR, 4 rungs (2160p 20 · 1080p 8 · 720p 4 · 480p 1.5 Mbps), P4000 | **2.3 s** | **2.6×** | 2160p top: 132 MB/min |
| two HEVC 4-rung jobs at once on the P4000 | 2.9 / 3.2 s | **1.3× each** | the P4000 carries two 4K HEVC ladders |
| decode only, 4 s of film | — | — | 2.4 s wall incl. start-up |

**The 15 s "cold start" is the GPU kernels being compiled, not the encoder.** `tonemap_cuda`/`scale_cuda` kernels are
JIT-compiled on first use; Jellyfin's container has `HOME=/` and no `CUDA_CACHE_PATH`, so the compiled kernels are never
kept and **every Jellyfin transcode with a tone-map pays ~7–10 s** (on the 2060 SUPER too: 12.5 s cold, 2.3 s cached).
This is very likely a large part of the 8.5 s median transcode start in the evidence report. Our encoder sets
`CUDA_CACHE_PATH` to a persistent folder (`[encoder] cuda_cache_dir`, under `/config`). **Side finding for Jellyfin itself:**
giving Jellyfin's container a persistent `CUDA_CACHE_PATH` (e.g. `/cache/cuda`) should cut its own tone-mapped starts by
~7 s — a one-line compose change, the owner's call.

Decisions from the numbers: up to **4 rungs** per play; the **P4000 first** (no session cap), a 4K HEVC ladder counts as
half the card (two fit at ≥ 1.3×), an H.264 1080p ladder a quarter; the 2060 SUPER only when the P4000 is full, within
6 of its 8 sessions. The FR-313-3 caps stand (2160p HEVC 20 Mbps, 1080p H.264 12 Mbps, 1080p HEVC 8 Mbps).

### What was built

- `tv/EncoderPlan.kt` (pure): rungs (top capped by its own output size, the source and the decode ceiling; lower rungs
  capped per codec family), `trimRungs` (start, below, above), `startRung` (309's budget), codec family per device
  (HEVC only with `hls_hevc` + the source's HDR form), exact `CODECS` strings (`avc1.6400xx`, `hvc1.2.4.L150.B0`…),
  `VIDEO-RANGE`, the master (start rung first, audio renditions `a{pos} {label}` as R291), the VOD playlists (2 s, init
  segment for fMP4), the ffmpeg command (5 MB probe, one GPU decode, scale-then-tone-map once, `split`, NVENC per rung,
  `-tag:v hvc1`, colour tags, every audio rendition from the same process, `-copyts`, `temp_file`), the budget
  (`placeJob`, `nvidia-smi` parsing) and the fallback rules with their reasons.
- `tv/EncoderJobs.kt`: one ffmpeg per stream; pause 40 s ahead / resume within 20 s; a seek replaces the job and keeps
  the two previous jobs' segments (served without an encode); idle kill after 60 s; stop with the play; a sweep of
  leftovers at start.
- `tv/Encoder.kt`: the per-play decision and plan (`planFor`), the stream registry under 128-bit ids, the routes'
  playlists/segments/init, `stopFor` (phase 180), `/api/health`'s `encoder` block, and `ensureFfmpeg`: jellyfin-ffmpeg's
  **portable GPL build 8.1.2-5, pinned by SHA-256**, downloaded into `/config/encoder` on first start when the encoder is
  on (not shipped in the public image — it contains libfdk_aac; we never use that encoder, ffmpeg's own `aac` is used).
- `tv/SecureIds.kt`: stream ids from `/dev/urandom` (dev review item 7) — R291's rendition ids now use it too.
- `PlaybackService.withRenditions`: for a transcode that re-encodes the picture, our encoder is asked first; when it
  serves, the ticket's URL is our master and **no Jellyfin stream URL is handed out** (so Jellyfin starts no transcode
  job); otherwise the 308/R291 path as before, with `encoder: fallback to Jellyfin — <reason>` logged.
  `releaseEncodes` stops our job first (phase 180 / 312's encodes-only path).
- Routes `GET /api/tv/stream/{id}/{v|a}/{i}/main.m3u8 | init.mp4 | <k>.m4s | <k>.ts`, segments sent in 256 KB pieces
  (`server/RespondFileChunked.kt`, dev review item 6b).
- Config `[encoder]`: `enabled` (default **false**), `ffmpeg_dir`, `download_ffmpeg`, `work_dir` (tmpfs), `cuda_cache_dir`,
  `max_disk_mb`. `docker-compose.gpu.yml` (new): the GPU + a 4 GB tmpfs at `/transcode/js`, used on top of the base
  compose; without it the backend starts as before and every transcode stays Jellyfin's. `Dockerfile`: `xz-utils`.
- **Found while building (EncoderAlignmentTest):** `-start_number K` makes ffmpeg's HLS muxer count its cut targets from
  K (a restarted job's first segment came out 2(K+1) s long), and `force_key_frames`' `t` counts from the job's own first
  frame even with `-copyts`. Every job therefore numbers its files from 0 and forces keyframes on its own 2 s grid, which
  is the file's grid because a job always starts on a 2 s boundary; `EncoderJobs` maps segment k to file `s<k − start>`.

### Sub-phases

- **313a** ✓ measured; GPU override + ffmpeg fetch + health block built.
- **313b** ✓ built (H.264 and the one-rung mode for 1.50 apps — owner Q1 — via `hls_adaptive`), behind `[encoder] enabled`.
- **313c** ✓ built in the same code: HEVC Main 10 HDR rungs for HEVC/HDR devices, tone-map once for H.264. Dolby Vision 5
  falls back to Jellyfin; DV 7/8 play as their HDR10 base (the decoder drops the RPU/EL).
- **313d** partly: text subtitles are left to the player as today (the ticket's own subtitle list); the burn-in overlay
  is in the command builder (`overlay_cuda`, composited once before the split, H.264 only) but **a burn-in play still
  goes to Jellyfin** until it is verified on a device. WebVTT renditions in the master: not built.
- **313e** not done: the encoder is **off by default**; turning it on for the dev stack is the live test.

### Tests

`EncoderPlanTest` (16: caps, cropped 4K, ceilings, trim order, start rung, codec family, codec strings, master, playlists,
commands incl. one tone-map and the keyframe grid, burn-in before the split, budget across cards, every fallback reason,
the planner for a BRAVIA-like device / a 1.50 app / the receiver / a burn-in, secure ids) and `EncoderAlignmentTest`
(a real libx264 encode: segment k of every rung and of a job restarted at segment 3 starts at the same PTS, 2 s apart;
the audio rendition and fMP4 init segments exist). Full `linuxX64Test` green. Also verified by hand on the host's GPU:
the builder's exact command shape (H.264 tone-mapped, 2 rungs + audio, fMP4) on the P4000 — 10 aligned 2.002 s segments
per rung and an init segment each.

### Not verified (needs the deploy)

No device has played through our encoder yet: that needs `docker-compose.gpu.yml` on the dev stack, `[encoder]
enabled = true`, and a test play (Stue TV debug app, the Pixel, a Chromecast for the TS path).

## Live testing (2026-10-08 night, v1.50-73/-74)

- **Deployed** with the GPU override and `[encoder] enabled = true`: `/api/health` shows jellyfin-ffmpeg 8.1.2-5 ready
  (checksum OK) and both cards.
- **Pixel 9 Pro (debug app), a 4K Dolby Vision 7 REMUX:** `encoder=ours`, H.264, 4 rungs, card 0; **no Jellyfin
  transcode job** (no `FFmpeg.Transcode-*` log). First segment 9.0 s on the first start after the deploy (empty CUDA
  cache), 5.8 s on the next.
- **Found 1 — fMP4 doesn't play on Media3:** with fMP4 video + fMP4 audio renditions the player stayed BUFFERING at 0 with
  48 s buffered and never created a decoder (the stream itself decodes cleanly in ffmpeg). Fixed: `encoderMuxFor` gives
  MPEG-TS to everything except the Mac, iOS and the web (`bde10a46`); with TS the Pixel went READY 7.5 s after Play.
- **Found 2 — the P4000 couldn't keep up at preset p4:** a seek restarted the job once (segment 725, as designed), but
  the job then ran at ~0.5× realtime and playback stalled. Measured on the same source, 30 s: decode only 9.2×,
  decode + tone-map 4.8×, + 4 H.264 rungs at **p4 1.1×**, at **p1 8.8×**; the 2060 SUPER at p4 4.4×, p1 6.1×; HEVC Main 10
  (2160p top + 3) on the P4000 p4 2.3×, p1 4.6×. 313a's 4.7× figure matched decode + tone-map, not the encode. Fixed:
  preset p1 for every GPU encode.
- **The app's 8 s segment timeout** fires before a cold first segment (9 s, 12.9 s after a seek at p4); Media3 retries
  and recovers, but the first frame waits for the retry. With p1 and a warm cache the first segment should land well
  inside 8 s; if not, the backend should answer a not-yet-made segment early (e.g. 503 + Retry-After) rather than hold.
- **With p1 (v1.50-76), the same film on the Pixel:** first segment **1.7 s**, READY **3.2 s** after Play, ~2.5× overall;
  one slow patch early (segments 4–5 took 9 s for 4 s of film → a 3.8 s stall at 0:10). A seek (to 43:33) restarted the
  job once, first segment 1.6 s after the restart, but seek-to-picture took ~8.7 s and stalled once more:
  (a) Media3 waited ~4 s for an in-flight request for a segment the job hadn't made (paused 40 s ahead) before it asked
  for the new position — a request for a segment beyond the pause point should resume the job or be answered at once,
  never held; (b) the first segments after a restart came at ~0.6× before the job sped up. Both measured while the
  qBittorrent force recheck read the films disk at ~220 MB/s (60–80 % busy), which likely explains the slow patches;
  re-measure when the recheck is done.
- **A cast to Stue TV's web receiver (2026-10-09, debug Pixel build with the development Cast app):** the receiver
  enrolled, `encoder=ours HEVC HDR rungs=2160p@20000k/… TS card=0`, but ffmpeg exited at once: NVENC refused the 2160p
  rung — *"InitializeEncoder failed: Invalid Level"*. Level 5.0 (Main tier) caps the peak at 25 Mbps and the 20 Mbps
  top rung peaks at 30 Mbps (`-maxrate` 1.5×). Fixed: 2160p HEVC is level **5.1** (`hvc1.2.4.L153.B0`), verified by
  hand on the P4000 (5.0 fails, 5.1 encodes). The job retried 3× and the phone's remote showed *"Stue TV couldn't play
  this · Play on this phone"* — the failure path works. **Open:** when our encoder's job fails to start, the play should
  fall back to Jellyfin's transcode instead of retrying the same command (FR-313 fallback covers "no slot/no GPU" but not
  "ffmpeg refused").
- **Køkken Hub:** casting from the Pixel failed before anything reached the backend — the hub's Cast port (8009) times
  out from both the host and the phone (8008 answers), so the hub's Cast service is down; not a jellystructure fault.
  Reboot the hub.
- **With level 5.1 (v1.50-78), the same cast to Stue TV's receiver started:** `encoder=ours HEVC HDR` 2160p/1080p/720p/480p,
  TS, card 0, first segment 5.9 s; the receiver reported PLAYING and advanced normally for the first minutes. **But
  the unattended play then ran ~62 min (23:15–00:17 UTC) with 208 rebuffers totalling 1 495 s** (QoE: first frame
  15.9 s, 5 steps up / 3 down, last variant ~30 Mbps, 5 212 bandwidth samples). **Not diagnosed yet** — candidates:
  (a) the P4000 can't hold 4 HEVC Main 10 rungs incl. 2160p at realtime while the qBittorrent force recheck reads the
  films disk (~220 MB/s, 60–80 % busy); (b) Shaka climbing to the 2160p rung the receiver then can't fetch/decode fast
  enough; (c) the paused-job / in-flight-segment wait seen on the Pixel. Measure next: segment production rate vs
  realtime per rung during a cast, after the recheck has finished; consider capping a cast at 1080p HEVC, or the
  2160p rung on the 2060 SUPER. **Until then, 313 should not be the default for casts.**
- **The receiver's stop lost the place:** it reported its stop at 0 ms after ~37 min of film (backend `playback stop …
  at 0ms`); a 312-class bug on the receiver side — to fix with 312.

## Build notes — 313d / 313e (2026-10-08, worktree branch with 309a/309b, not merged or deployed)

- **313d, burn-in in our job:** a restream with an image subtitle passes its place among the file's own subtitle streams
  (`embeddedSubtitleOrder`: Jellyfin's non-external subtitle streams in index order, what `0:s:N` names) to the plan;
  the plan is H.264 (tone-mapped once from HDR; `overlay_cuda` composites 8-bit frames), the overlay before the split as
  already built. A subtitle the scan can't place, or a sidecar, stays Jellyfin's (`… (313d)` fallback reason). Not yet
  seen on a device.
- **313d, WebVTT renditions:** for a client with `hls_subtitles` (AVPlayer/Safari), the ticket's `hls` text subtitles
  become `#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs"` renditions of our master (`SUBTITLES="subs"` on every variant);
  `/api/tv/stream/{id}/t/{i}/main.m3u8` is one VOD segment of the whole track and `…/sub.vtt` is Jellyfin's own VTT
  conversion, fetched by this server (the tokened URL never reaches the player), cached ≤ 64 texts, refused unless it
  starts with `WEBVTT`. Other clients keep the ticket's own subtitle list as before.
- **313e:** `[encoder] enabled` now defaults to **true**; with no GPU in the container the ffmpeg download is skipped and
  every play falls back to Jellyfin with the reason *no GPU in the container*. The ticket says `encoder`
  (`ours`/`jellyfin`/`direct`), QoE stores it, and *Playing now* shows *our encoder · 4 qualities · HEVC HDR* or
  *Jellyfin* beside 308's variant. FR-313-14: 309's warm rungs and decision cache were never built, so nothing was
  removed.
- **Deploy:** the dev stack needs `docker-compose.gpu.yml` (else the default-on encoder simply falls back).


## Integration fixes (2026-10-09, before the deploy of R379 + 309 + R376 + 314b/c)

From the live cast test (a Chromecast cast served by our encoder stalled **208 times, ~25 min of stalls in 62 min, first
frame 15.9 s**; cause not found — the qBittorrent force recheck had the films disk 60–80 % busy at the time):

1. **Cast receivers use Jellyfin until the stall is diagnosed.** `encoderDecision` gains the device kind: a `cast`
   device (the Chromecast web receiver) gets `cast receivers use Jellyfin until the stall is diagnosed (313)` as its
   logged fallback reason. A Cast Connect load into the Ravilo TV app plays as the TV (`tv`) and keeps our encoder.
   Test: `EncoderPlanTest`'s decision test. To lift: diagnose the stall (receiver QoE + segment timings with the disk
   idle), then remove the rule.
2. **ffmpeg refusing a plan no longer loops.** A job that exits with an error before writing its first segment marks
   its stream *refused*: no job is started again for it (its segments answer null until the play ends), and the file is
   remembered for 6 h, so the next play of it (the player's retry asks for a new ticket) goes to Jellyfin with
   `ffmpeg refused this file (…) — Jellyfin serves it (313)`. A job that fails later (after segments) is not a refusal.
   Tests: `refusedBeforeFirstSegment` and `RefusedSources` in `EncoderPlanTest`. Not done: switching the *running* play
   to Jellyfin without the player's own retry (needs a server-sent restream; listed for later).
3. **The receiver reports its stop where it stopped** (312's class): CAF's last `TIME_UPDATE` after the player stops
   carries no media time, which read as 0 and overwrote the place just before the stop was sent. `castPositionAfterUpdate`
   (`:shared`, `CastStopPositionTest`) keeps the last real position over a missing time or an idle reset to 0.

## Live results after the integration deploy (2026-10-09, v1.50-105 → v1.50-106)

- **Health:** `encoder enabled true, ffmpeg true, gpu true, cards [Quadro P4000, RTX 2060 SUPER]`.
- **A start served by our encoder** (a synthetic player with the Pixel's token and phone capabilities, 4K DV7 film):
  `encoder=ours H264 rungs=1080p@12000k/1080p@8000k/720p@4000k/480p@1500k audio=7 TS card=0`, start route 200 ms, master
  with four variants and exact `CODECS`/`VIDEO-RANGE`; **first segment 781 ms**; a resume at 10:00 restarted the job at
  segment 300 — **first segment 994 ms**; a different rung of the same job **0.5 s** per segment, no new encode.
- **313d burn-in:** a restream with the English SDH PGS subtitle → `encoder=ours … burn-in`, first segment **1.3 s**;
  frames pulled from the segments show the subtitle drawn in, tone-mapped to SDR.
- **Cast receivers → Jellyfin** (integration fix 1) is live; its live check needs a cast (not run: the Chromecast stall
  is still to be diagnosed with an idle disk).
- The stop watchdog ended each synthetic play within 30 s — correct: the Pixel's app (whose device id the test used)
  had no events socket open, which the watchdog reads as *app gone*.

## Mac live check (2026-10-09, test build `v1.50-117-g3a66ba67` built on the owner's new MacBook (M5 Pro, macOS 27.0.1) in `~/ravilo-test`, **signed ad hoc** (the Ravilo signing key isn't on the new Mac); driven with the in-app test driver) — two burn-in bugs

1. **The burn-in filter graph is broken for an SDR H.264 source:** picking a German PGS subtitle on a film with several audio tracks
   restreamed through our encoder (`H264 4 rungs … burn-in, card 0`) and ffmpeg failed: *"Impossible to convert between
   the formats supported by the filter 'Parsed_split_5' and the filter 'auto_scale_0' … src: cuda"* (CUDA frames into a
   software filter). The refusal path worked (`ffmpeg refused this plan — no restart; the file goes to Jellyfin`).
2. **A refused plan during a restream leaves the player dead:** the client keeps the ticket that points at our
   encoder's (now empty) master and retries it every second (`NSURLError -1100`), showing "Loading…" forever; Esc didn't
   leave it. The "goes to Jellyfin" fallback only helps the *next* play — the restream itself must be re-answered from
   Jellyfin (or the client told to restream). The restream also started at segment 0 and with `audio=default`.

### Found live 2026-10-09 — fixed

- **F1 · A burn-in's filter graph.** *Defect:* with a picked PGS subtitle the graph overlaid the subtitle with
  `overlay_cuda` and then split; ffmpeg 8 adds a colour conversion in front of the encoder whenever the output's colour
  flags (BT.709) do not match the frames' own tags, and the overlaid frames carried none — a software `auto_scale` on
  CUDA frames, so ffmpeg refused the plan. Without Jellyfin's subtitle chain the overlay also waited on subtitle frames
  and produced nothing. *Fix:* the subtitle goes through Jellyfin's own chain (`scale,scale=W:H:fast_bilinear,
  format=yuva420p,hwupload`), `overlay_cuda=eof_action=pass:repeatlast=0`, then `setparams` tags the composited frames
  BT.709 before the split, and the input gets `-canvas_size` (the PGS canvas = the source size). Checked on a real
  file with a German PGS track: 2 s segments at ~8× real time. A plan ffmpeg still refuses keeps going to Jellyfin.
- **F2 · A refused restream left the player dead.** *Defect:* the restream's ticket pointed at our encoder's master;
  ffmpeg refused, the master stayed empty, and the Mac's AVPlayer retried it every second ("Loading…", Esc could not
  leave). It also started at segment 0 and asked for `audio=default`, losing a picked DTS track. *Fix:* (a) the master,
  a variant playlist and a segment of a refused stream answer **410 Gone**, so the player fails at once instead of
  waiting; (b) the client's failure watch is armed again after a restream, and an our-encoder stream that fails or whose position has
  not moved for 20 s while playing is restreamed **once** — the refused file is marked, so that restream is Jellyfin's —
  and a second failure or stall ends in R237's error (Retry / Back), never an endless spinner; (c) the master of a play that starts
  mid-film carries `#EXT-X-START:TIME-OFFSET=<s>,PRECISE=YES`, the init segment is made at the start segment, and the
  restream asks for the audio the viewer picked (R291's renditions carry none in the session, so the picked track's
  index is sent). **Mac re-test owed:** a PGS pick on a film with several audio tracks (picture + subtitle + the picked
  audio, from the current place), and a forced refusal (playback continues from Jellyfin; Esc leaves).

## The cast stall: cause and fix (2026-10-09, v1.50-118 → v1.50-130)

- **Cause (ours):** nothing ever deleted a job's segments. Four H.264 rungs plus audio fill the 4 GB tmpfs
  (`/transcode/js`) in about 16 minutes of a film; from then on ffmpeg cannot write, the receiver's next segment never
  comes and the cast stalls for good — the stall the receiver showed at the same point every time.
- **Fix (9f4751b8):** the job keeps `KEEP_BEHIND = 30` segments (a minute) behind the furthest one asked for and
  unlinks everything older, for itself and for the stream's retired jobs (every 8 progress lines); a request below the
  pruned point is not "reached" (a seek back restarts the job there). `pruneRangeKeepsAMinuteBehind` tests the range.
- **Verified with the dev-only override** (`[encoder] cast_receivers = true`, set for this one test and removed
  again): a 21-minute cast of a 4K HDR film to the Køkken hub on our encoder (H.264 4 rungs, TS, tone-mapped) went
  BUFFERING → PLAYING in 7 s and stayed PLAYING to the end (1242 s, no rebuffer); the tmpfs held 350–415 MB the whole
  way (it had reached 4 GB at ~16 min before); the encoder stopped with the cast. Casts stay on Jellyfin's transcode by
  default (`cast_receivers` off) until the owner turns them on.

## Mac re-test (2026-10-09 evening, backend v1.50-130, Mac test build `v1.50-136-ge5b4ec68`, ad hoc signed, test driver)

- **F2 · a failed or refused stream recovers or ends — passes on the client.** An HDR film whose stream the Mac
  could not play (below) was restreamed **once**, failed again and ended on R237's *Something went wrong* with
  **Retry / Back**; no endless *Loading…*; **Esc** left to the title's page. The 410 path of a refusal *during* a
  restream was not reached: the refusal below happened at the 309 prewarm, so the play itself was answered by
  Jellyfin from the start.
- **F1 · a burn-in keeps the place and the audio — passes, through Jellyfin.** On a stand-in SDR film with
  TrueHD/DTS/AC-3 English + AC-3 Hindi + PGS, playing the remembered DTS English at 4:06, a German PGS pick logged
  `PlaybackInfo(restream, burn-in) … sub=9 audio=5` (Jellyfin's index 5 = the DTS track, sidecars counted first) and the
  restream loaded at `start=246684ms`; the picture came back at 4:06 with the German subtitle drawn in and played on.
  Our encoder's burn-in could not be tried on that file (marked for Jellyfin, below).
- **New, found live — every SDR source with untagged colour is refused by our encoder.** The Mac (HEVC over HLS) got
  `HEVC 3 rungs 1080p@8000k/720p@4000k/480p@1500k, 4 audio, FMP4, card 0` at the prewarm; ffmpeg exited 55808
  (*Error reinitializing filters … -38 Function not implemented*, then *hevc_nvenc: Could not open encoder*), the plan
  was refused and the file marked for Jellyfin. **Cause, reproduced on the host:** the source's colour tags are
  `unknown`, and the output's `-color_primaries/-color_trc/-colorspace bt709` make ffmpeg 8 insert a software
  `auto_scale` after the `split` on CUDA frames — the same failure as F1, on the plain SDR path. The codec doesn't
  matter: `h264_nvenc` fails the same way (*Impossible to convert between … 'Parsed_split_1' and 'auto_scale_0'*);
  `setparams=color_primaries=bt709:color_trc=bt709:colorspace=bt709` before the `split` makes both encode (4 s test,
  exit 0). **Fix owed (not done here):** tag the frames with `setparams` on the SDR path too (`encoderCommand`'s
  non-tone-map branch), and a test that an untagged SDR source gets it. Until then such files fall to Jellyfin for 6 h
  after their first play.
- **New, found live — an HEVC HDR stream does not play on the Mac.** See R329's re-test: the server served
  `encoder=ours HEVC HDR rungs=1068p@12000k/800p@8000k/534p@4000k/356p@1500k … FMP4 card=0 prewarmed`, and AVPlayer
  failed at once (`NSURLErrorDomain -1002 unsupported URL`). The init and the first segment are valid HEVC Main 10 PQ.
  A failed client stream is restreamed to **our encoder again** (only an ffmpeg refusal marks the file), so the
  restream fails the same way; a client-side failure of our stream should ask for Jellyfin on the restream.

## Cast on our encoder, live 2026-10-09 evening (Stue TV's built-in Chromecast, v1.50-139, dev-only `cast_receivers`)

- **A 4K HDR film cast to the Chromecast web receiver on our encoder (HEVC HDR, 4 rungs, TS) played 16 minutes with
  0 rebuffers** (69 s → 1030 s of the film; host-side sender, the receiver's own QoE: `rebuffer_count 0`). Shaka
  climbed 4 rungs to 2160p at 30.2 Mbps and never stepped down; `/transcode/js` held 349–464 MB the whole way (9f4751b8's
  pruning). Start: BUFFERING → PLAYING in ~7 s.
- **An audio switch on the receiver** (Cast channel `audio`) restreamed on our encoder at segment 22 (first segment
  1.26 s) and resumed at the same position ~6 s later — after 635cb97f; before it, the same switch crashed Shaka (7999).
- **The Ravilo TV app (Cast Connect) on our encoder:** a 4K HEVC HDR film as an H.264 SDR ladder, first segment 1.3 s,
  played — but only because 309 capped a TV with no record at 8 Mbps (see 309's live note); the BRAVIA could play it
  directly.
- Both dev-only switches (`cast_receivers`, `receiver_renditions`) are removed again; **casts stay on Jellyfin by
  default until the owner decides** — the evidence above (21 min on the Køkken hub, 16 min on Stue TV, 0 rebuffers)
  supports making `cast_receivers` the default.

### Found live 2026-10-09 (evening) — fixed

- **The Mac's HEVC HDR stream: not our playlist.** AVPlayer drops HDR variants on a screen that cannot show HDR
  (`AVPlayer.eligibleForHDRPlayback` false — the Mac drives a 1080p SDR monitor), so an HDR-only master has no variant
  left. Our master, variant playlists, init and segments play in AVPlayer when the claim matches the screen (R329's
  *Found live 2026-10-09 (evening)*). *Fix (client):* the Mac claims HDR only while AVPlayer is eligible. Nothing
  changes in the playlists, so Media3, hls.js and the Cast receiver read exactly what they read before. *Not done:*
  an SDR rung beside the HDR ones in the same master (Apple's authoring guidance) — it costs a second tone-mapped
  encode per play; a screen change in the middle of a film is not covered.
- **An SDR source with untagged colour is refused by our encoder** (the re-test above). *Fix:* the GPU graph tags the
  frames with the output's own colours before the `split` on every path that doesn't tone-map — `setparams` bt709 for
  SDR, bt2020 + PQ/HLG when HDR is kept (a no-op for a tagged source; metadata only, no conversion). The output's
  `-color_*` flags then match the frames and ffmpeg 8 inserts no software `auto_scale` on CUDA frames. Test: the
  generated command for an SDR and an HDR-keep plan carries the tags before `split`; the same graph run on the host's
  jellyfin-ffmpeg + P4000 against an untagged SDR clip encodes (exit 0) where the old one failed.
- **A stream the player could not play was restreamed to our encoder again.** Only an ffmpeg refusal marked a file
  for Jellyfin, so a failure on the player's side (the Mac's HDR above, or any stream a player rejects) got the same
  stream back, failed again and ended on R237's error. *Fix:* the recovery restream (failed, or not moving for 20 s)
  sends `not_our_encoder: true` on `POST /api/tv/playback/restream`; the server then answers with Jellyfin's stream
  (log `encoder: fallback to Jellyfin — the player could not play ours`) and the client keeps asking for Jellyfin on
  every later restream of that item (an audio or subtitle pick), until another item plays. Only this device, only
  this play: nothing is marked for anyone else. A server from before the field ignores it (the old behaviour). Tests:
  the wire field's default and an old body; the recovery decision (ours + first failure ⇒ Jellyfin restream; second
  failure ⇒ R237's error).

## Decided by the owner (2026-10-09, late evening): casts use our encoder by default

> Owner: *"Yes, default for casts."*

- **`[encoder] cast_receivers` defaults to `true`** (`EncoderConfig.castReceivers`, `encoderDecision(…, castReceivers =
  true)`): a cast to the Chromecast web receiver is encoded by us like every other transcode (TS segments, the
  receiver's ladder). Jellyfin's transcode stays the fallback — every FR-313-12 reason still sends a play there, and
  `cast_receivers = false` in `config.toml` sends every cast back to Jellyfin (`CAST_RECEIVER_FALLBACK`), the switch
  kept for the dev team.
- **The evidence:** a 21-minute cast to the Køkken hub (H.264, 4 rungs, 9f4751b8's segment pruning) and a 16-minute
  cast to Stue TV's built-in Chromecast (HEVC HDR, 4 rungs, up to 2160p at 30 Mbps), both with **0 rebuffers**, the
  tmpfs under 470 MB the whole way; an audio switch on the receiver restreamed on our encoder and resumed in ~6 s.
- **Tests:** `EncoderPlanTest` — with no override a cast is ours (`encoderDecision(…, "cast") == null`, `planFor`
  answers `ours` with TS segments); `cast_receivers = false` answers `CAST_RECEIVER_FALLBACK`.
- `receiver_renditions` (R291's audio renditions on the receiver) stays a dev switch until it is verified (R291
  FR-R291-12).

### Live, 2026-10-10 (Stue TV's built-in Chromecast, dev stack v1.50-158, no override)

- **A default cast is ours:** a 4K HEVC remux above the receiver's record (84 Mbps) cast with no `[encoder]` override →
  `encoder=ours HEVC HDR rungs=2160p@20000k/1080p@8000k/720p@4000k/480p@1500k … audio=5 TS`, first segment 1.6 s,
  BUFFERING → PLAYING in ~7 s, played on; an audio switch restreamed on our encoder (segment 16, first segment 1.3 s)
  and resumed at the same place.
- **Found (not fixed here): a copy-only cast of a 4K HDR remux stalls on the receiver.** With the Chromecast's record at
  62 Mbps, a 51.6 Mbps 4K HDR10 remux (TrueHD) is under the cap, so it is not re-encoded: Jellyfin copies the HEVC into
  fMP4 and re-encodes only the audio — and the receiver sat on its spinner (BUFFERING at 0:00) for 3 minutes while
  Jellyfin's job had made 3 minutes of segments and paused. A 1080p HEVC copy (4.9 Mbps) played. The receiver reports
  no decode ceiling (`ceiling=null`), so nothing stopped a 51 Mbps 4K copy. To decide: cap a receiver's copy by a
  measured ceiling, or send a 4K copy above ~40 Mbps to our encoder.

## Amendment (2026-10-12) — `[encoder]` is config-file-only, and a Settings save leaves it alone

Found by dev while wiring phase 317's own `[avsync]` block; raised on DEB-319 and answered by the owner the
same day (*spec before fix, and it is 313's*) — DEB-729.

**The bug.** `PUT /api/config` deserialises the posted JSON into `AppConfig` and then restores, from the stored
config, every block the Settings form does not carry: `acquisition`, `trackers`, `ingest`, `subtitleCheck`,
`musicbrainz`, `music`, `audiobooks`, `metadata.ageRatingMap`, the `##KEEP##` secrets and (317) the
server-owned seed flags. **`encoder` is not in that list**, and the admin's own `AppConfig`
(`wasmJsMain/.../api/ConfigApi.kt`) has no `encoder` field at all. So the posted JSON omits the block,
kotlinx fills in `EncoderConfig()`'s defaults, and the save writes those over the operator's values:
`enabled`, `ffmpeg_dir`, `download_ffmpeg`, `work_dir`, `cuda_cache_dir`, `max_disk_mb`, `cast_receivers`,
`receiver_renditions`. Any save, from any Settings tab, changing anything.

It has gone unnoticed because `enabled` defaults to `true` (313e) and `cast_receivers` to `true` (the owner's
2026-10-09 decision): the encoder does not switch off, so nothing visibly breaks. Only a tuned value reverts —
silently, with no log line, until the next transcode behaves differently. (The card a job runs on is *not*
affected: there is no `cuda_device` key; placement is `Encoder`'s budget decision.) This is the same class as
the `age_rating_map` bug the route's own comment describes (fixed 2026-09-04).

### FR-313-15 — Every `[encoder]` value is the config file's, and only the config file's

- **`[encoder]` is not a Settings field.** It is deployment plumbing — where jellyfin-ffmpeg lives, a tmpfs, a
  disk cap, and the encoder's own switches — not a household setting, and FR-285-12 (*Settings holds settings
  only*) keeps it off the form. Phase 317 chose the other shape for `[avsync]` (a card in Settings ▸ Advanced)
  because a sidecar's URL and timeout are an operator's to set from the admin; `[encoder]`'s values are set
  where the container is defined, next to `docker-compose.gpu.yml`'s mounts, or they are wrong.
- **Therefore `PUT /api/config` restores the whole block from the stored config**, exactly as it does for
  `acquisition` and `ingest`: `config = config.copy(encoder = stored.encoder)`. A Settings save can never
  change an `[encoder]` value, because a Settings save never carries one.
- **A change to `[encoder]` takes effect the way it always has:** edit `config.toml`, restart. Nothing in this
  amendment adds a write path, and no admin page gains a field.

**Test.** `ConfigSavePreservesBlocksTest` — a stored config with a non-default `[encoder]` (a different
`work_dir`, `max_disk_mb`, `cast_receivers = false` and `enabled = false`), then a `PUT /api/config` with the
admin's body shape (no `encoder` key at all): every stored value survives, and the blocks already on the
restore list (`ingest`, `subtitleCheck`, `acquisition`) survive beside it, so the next block added to
`AppConfig` without a line here has a test that fails rather than a household value that quietly resets.

## Amendment (2026-10-14) — the HEVC/HDR branch asks `hls_hevc`, which no app on Android can answer yes

Found on DEB-788 QA-D and filed as DEB-1083 (QA, 2026-10-14); diagnosed here the same day against `main`
`2068b7d8`. **FR-313-4 is not changed by this amendment.** It says what it should say; the code has never matched
it, on any build, for any Android device.

**What a viewer sees.** On the household's main panel — a BRAVIA, `kind=tv`, which FR-313-4 names as a device that
qualifies for the HEVC rungs — a 4K HDR HEVC source that transcodes is served the **H.264 SDR branch**, tone-mapped,
with the ladder capped at 1080p. QA measured it on **both** roads (the server road, and a Cast Connect load into the
TV app, which plays as `tv`): `encoder=ours H264 rungs=1080p@12000k/1080p@8000k/720p@4000k/480p@1500k … tone-mapped`,
and `playback_qoe` for the same device and item `video_decoder=OMX.MTK.VIDEO.DECODER.AVC`, `variant_height=1080`,
`direct_play=0`. A 4K HDR film on a 4K HDR panel plays 1080p SDR whenever it transcodes.

### The branch, sited

1. **The gate.** `Encoder.planFor` chooses the codec family with
   `encoderCodecFor(caps.hlsHevc, caps.videoCodecs, caps.supportsHdr10, caps.supportsHlg, source)`
   (`tv/Encoder.kt:122`; the function is `tv/EncoderPlan.kt:477`). Its first clause is
   `hlsHevc && videoCodecs.contains("hevc")`, so a `false` `hls_hevc` returns `H264` before HDR is ever considered.
2. **`hls_hevc` is not the flag FR-313-4 describes.** It is phase 253's **fMP4** opt-in
   (`shared/.../tv/Models.kt:80` — *"this client plays HEVC in fMP4 HLS … a wrong yes is a black screen"*), and
   saying yes also changes **Jellyfin's** transcoding profile to `{"Container":"mp4","VideoCodec":"hevc,h264"}`
   (`auth/JellyfinClient.kt:114`). It is an opt-in for a different road, not a statement about the decoder.
3. **The app cannot send it.** `currentClientCapabilities` sets
   `hlsHevc = hlsOnly && !airplayHls && supportsHevcOverHls()` (`ravilo-ui/.../screens/PlayerStore.kt:194`), where
   `hlsOnly = airplayHls || playsOnlyHls()` (`:189`) and Android's `playsOnlyHls()` is **`false`**
   (`ravilo-ui/.../seams/AudioCapabilities.android.kt:39`) — R329 made `hlsOnly` the Mac/AirPlay gate, and its own
   comment says so (*"Android and the web negotiate exactly as before (hlsHevc stays false)"*). So `hls_hevc` is
   false on every Android build, phone and TV alike, and **both** devices FR-313-4 names (the BRAVIAs *and* the
   Pixel) take the H.264 SDR branch on every transcode.
4. **What the app does send is enough.** `hls_hevc_capable = true` (`PlayerStore.kt:205` ←
   `supportsHevcOverHls()`, `AudioCapabilities.android.kt:18`, whose own doc is *"Media3's HLS source plays fMP4
   segments, and HEVC decode is the platform's — the same MediaCodec path direct play already uses for every HEVC
   title in the library"*); `video_codecs` containing `hevc` (`AudioCapabilities.kt:36`); and `supports_hdr10` from
   the decoder probe, not the panel (`ravilo-ui/.../seams/HdrCapabilities.kt` — `HEVCProfileMain10HDR10`). R379
   added `hls_hevc_capable` for exactly this reason: *"this player takes HEVC in fMP4 HLS, stated without opting
   every transcode into it"* (`Models.kt:126`).
5. **The exception proves the diagnosis.** The one road that *has* shown HEVC HDR rungs on this panel is its
   built-in Chromecast (the 2026-10-10 live note above: `encoder=ours HEVC HDR rungs=2160p@20000k/…`), because the
   web receiver is a different app and sets `hlsOnly = true` and `hlsHevc = <its own canDisplayType probe>`
   (`ravilo-cast/.../cast/Receiver.kt:744`, `:750`) — and sets **no** `hls_hevc_capable`. The same panel, the same
   SoC, two capability shapes, two branches.

### Not the cause: the device's HEVC decode ceiling

DEB-1083's second candidate was that `decode_max_bitrate_hevc = 60000000` against an 80.9 Mbps source is read as
*cannot do HEVC at all*. It is not. The ceiling is computed **after** the family is chosen (`Encoder.kt:123`) and
only caps rung bitrates — the top rung at `ceiling × 0.9` (`EncoderPlan.kt:84`) and a lower rung skipped if it sits
above it (`:94`). With HEVC chosen, the 2160p top rung is capped at **20 Mbps** by `topCapBps` (`:55`) regardless, so
the whole ladder sits inside a 60 Mbps ceiling and every rung would be made. Prod data says the same: on this device
a **51.6 Mbps** 4K HDR HEVC source — *under* its own 60 Mbps HEVC ceiling — also got `encoder=ours` with
`variant_height=1080` and the AVC decoder (`playback_qoe`, read 2026-10-14). The family is dropped whatever the
source's bitrate is.

### Why it was built, reviewed and live-tested without being caught

`EncoderPlanTest`'s *a BRAVIA-like device gets HEVC HDR rungs and every audio rendition* builds
`ClientCapabilities(hlsHevc = true, …)` — a shape **no Android build sends**, so the test proves the branch and not
the device. And it was seen live once already: the 2026-10-09 Cast Connect note above records *"a 4K HEVC HDR film as
an H.264 SDR ladder"* on this TV and attributes it to 309's no-record 8 Mbps cap. The cap explained the rung; it did
not explain the codec.

### FR-313-16 — the codec family asks whether the device decodes HEVC over HLS, not whether it opted into fMP4

- **The family is chosen on `hls_hevc_capable` OR `hls_hevc`** (plus `hevc` in `video_codecs`, unchanged). Either
  field is a device saying *"I decode HEVC over HLS"* — FR-313-4's own words — and neither is sufficient alone: the
  apps send only the first, the Cast receiver only the second. A client that sends neither keeps H.264 SDR, exactly
  as today.
- **No client flag changes, and nothing changes on the Jellyfin road.** `hls_hevc` keeps 253's meaning and keeps
  selecting Jellyfin's `hevc,h264` fMP4 transcoding profile; flipping it on for Android would change the Jellyfin
  fallback and ask for fMP4, which 313's own *Found 1* measured as not playing on Media3. This is a server-side
  gate only.
- **The HDR half of FR-313-4 is unchanged.** HDR is kept only when the source's own form is declared
  (`supports_hdr10`, `supports_hlg`; DV sent as its HDR10 base). An HEVC-capable device that declares neither still
  gets tone-mapped H.264, and a burn-in play is still H.264 (`overlay_cuda` composites 8-bit frames).
- **The segment format does not change.** Media3 keeps **MPEG-TS** (`encoderMuxFor`), so the TV and the phone get
  HEVC in MPEG-TS. `media3-extractor` 1.8.0 reads it: `DefaultTsPayloadReaderFactory.createPayloadReader` maps
  stream type **36 (0x24)** straight to `H265Reader`, with no flag guard (read from the cached `.aar`, 2026-10-14).
  This panel's built-in Chromecast has already played HEVC HDR in TS from this encoder for 16 minutes with 0
  rebuffers. fMP4 stays Apple's and the browsers'.
- **A decoder that refuses degrades to Jellyfin, it does not break the play.** The 2026-10-09 evening fix stands: a
  stream the player cannot play is restreamed **once** with `not_our_encoder: true` and answered by Jellyfin's
  transcode, and a second failure ends on R237's Retry / Back. So the worst case of this change is the picture that
  plays today, through the other encoder.
- **Which surfaces this moves**, read off each platform's own `supportsHevcOverHls()` (the probe `hls_hevc_capable`
  carries): the **TV and phone apps gain** the HEVC branch (Android's probe is `true`); **mpv on Linux gains it too**
  — `DesktopCapabilities.kt`'s probe is `mpv || hevc` while mpv's `playsOnlyHls()` is false, so its `hls_hevc` was
  false; it decodes HEVC in MPEG-TS natively and takes one rung (FR-308-4), and no device has played it yet; the
  **Mac's AVPlayer and the Cast web receiver are unchanged**, both having sent `hls_hevc` all along; and the **web and
  the Tizen screen app are unchanged**, because their probe answers `false` (R284 FR-R284-6, R285 FR-R285-5). Nothing
  gains the branch that had not already told us it decodes HEVC over HLS — which is the whole point of reading the
  statement rather than the opt-in.

**Tests.** `EncoderPlanTest`: the TV/phone shape **as the fleet really sends it** (`hls_hevc = false`,
`hls_hevc_capable = true`, `supports_hdr10 = true`, `video_codecs` with `hevc`) gets HEVC Main 10 rungs with
`keepsHdr`, a 2160p top rung and TS segments; the receiver's shape (`hls_hevc = true`, `hls_hevc_capable = false`)
still gets HEVC, so the one working road does not regress; neither field → H.264 SDR, tone-mapped; HEVC-capable but
no declared HDR form on an HDR source → H.264, tone-mapped; and a 60 Mbps `decode_max_bitrate_hevc` against an
80.9 Mbps 4K HDR source → HEVC rungs with the top at 20 Mbps, proving the ceiling caps rungs and never the family.
The existing *a BRAVIA-like device* test is **rewritten to the real shape** rather than left beside the new one: the
invented shape is what hid this for six days.

**Owed on a device** (QA, after the deploy — not provable from this seat): the same 4K HDR source on the Stue TV app
on both roads shows `encoder=ours … HEVC HDR`, an HEVC `video_decoder` in `playback_qoe`, `variant_height=2160` and
HDR on the panel; the Pixel too, since FR-313-4 names it; and one re-check of the panel's built-in Chromecast,
because the fix touches the branch that road already uses. The one gate this diagnosis cannot read without a device
is whether the TV app's `supports_hdr10` is true — the device reports a hardware HEVC decoder (its 60 Mbps ceiling
comes from one), but `HEVCProfileMain10HDR10` specifically is the probe, and the on-device check settles it: an
`encoder=ours H264 … tone-mapped` line *after* this fix means the HDR form was not declared, which is then a
different finding against the app's probe, not against this amendment.

### What the fix costs FR-313-8's budget (2026-10-14, read off the code at `02ae8b21`)

The amendment above changes which family a device gets; it does not say that the family is also what a job **costs**
a card. It does, and the apps are the surfaces that move, so this is written down rather than discovered on a busy
evening. Nothing here is a new requirement — it is FR-313-8 and FR-313-3 arithmetic after FR-313-16, and it is
load-shaped, not correctness-shaped.

- **A 4K HEVC ladder costs 0.5 of a card; the 1080p H.264 ladder it replaces cost 0.25** (`jobLoad`: `HEVC` with a
  top box ≥ 2160 → 0.5, anything else H.264 → 0.25, times `rungs / 4` floored at 0.5). Both ladders are four rungs
  for a 4K source — H.264 stops at `maxBoxHeight` 1080 and still fills 1080p@12M / 1080p@8M / 720p@4M / 480p@1.5M —
  so the multiplier is 1.0 either way and the cost doubles exactly. **A 1080p source is unaffected** (HEVC under
  2160 costs 0.3, and nothing about a sub-4K play changed), and a **direct play costs nothing at all**: on this panel
  only an above-the-60-Mbps-ceiling 4K source transcodes, so the set of plays this touches is small.
- **The fallback does not begin at the third simultaneous play.** `placeJob` fills the P4000 (no session cap, so load
  alone gates it) and then **spills to the 2060 SUPER**, and only then trims rungs; `EncoderPlanTest`'s *the budget
  fills the P4000 — uses the consumer card within its cap — then gives fewer rungs* already asserts exactly that
  (`placeJob(…, mapOf(0 to 1.0), HEVC, 2160, 4)` → card 1, four rungs). So the household's ceiling for concurrent
  4K HEVC transcodes is **four** with the consumer card otherwise idle — two on the P4000, one on the 2060 SUPER,
  then a fourth trimmed to two rungs by `sessionCap 8 − reservePerCard 2` — and **three** when Jellyfin or trickplay
  already holds two sessions there. The play after that gets no placement and is answered by Jellyfin (FR-313-12),
  which is a working picture through the other encoder, not a failure.
- **Before the fix the same ceiling was six** (idle consumer card) or five (two sessions taken). So the change is
  roughly halving a ceiling that sits above the household's simultaneous-4K habit, not lowering one it reaches
  daily. **Still an owner-visible number**, because a Jellyfin fallback looks different on the panel; it is recorded
  here so that a fallback on a fourth or fifth concurrent 4K play is read as this arithmetic and not as a new defect.

**Owed on a device, and cheap because it rides the run above** (DEB-1094): `encoder.cards[].jobs` and `rungs` off
`/api/health` at the start of each road, so the acceptance numbers (`rebuffer_count`, `dropped_frames`) are read
against the load that actually existed. Two 4K HEVC ladders at once fill the P4000, so **the two roads go serially** —
run simultaneously they measure contention rather than the fix. Whether the ceiling of four wants a cap of its own on
this panel is a question for the owner **after** a measurement, not before one.

## Amendment (2026-10-16) — a 4K copy to a cast receiver: re-test first, then ~40 Mbps goes to our encoder (owner decision; DEB-315)

> Owner, 2026-10-16 (card `c8500823` on DEB-1406), asked about the 2026-10-10 copy-only stall above (*To decide: cap
> a receiver's copy by a measured ceiling, or send a 4K copy above ~40 Mbps to our encoder*): *"Re-test, then the
> 40 Mbps rule if it still stalls."* The measured-ceiling option was not taken.

The stall was seen once, on 2026-10-10, and has not been re-checked since FR-309-15 changed how a direct play's
bitrate is proven and FR-313-16 changed which family the receiver's shape gets. So the rule below is **conditional**:
it is built only if the re-test reproduces the stall, and it is withdrawn, not built, if the re-test passes.

**The re-test (QA, on prod).** A cast of a ~45–55 Mbps 4K HDR10 remux to the Stue TV's built-in Chromecast, served as
the 2026-10-10 one was: Jellyfin's copy-only road, the HEVC picture copied and only the audio re-encoded. The
backend's `playback start … takes … → cap …` line and the absence of an `encoder=ours` line for the play show that it
went that road; a play that went any other road did not test this, and is reported as such rather than as a pass.
**Pass:** first picture within 15 s of the receiver's BUFFERING, and 5 min played on with `rebuffer_count = 0` in
`playback_qoe`. **Fail:** BUFFERING at 0:00 for 60 s or more, or any rebuffer in those 5 min. A pass closes DEB-315
with this amendment's rule withdrawn; a fail makes FR-313-17 the build.

### FR-313-17 — if the re-test fails: a cast receiver's 4K copy above ~40 Mbps is ours

- **Which plays.** A play on a `cast` device (the Chromecast web receiver) of a 2160p source whose whole-file bitrate
  — FR-309-15's `directPlayStreamBps`, the figure Jellyfin weighs — is above **40 Mbps**. Every other device kind, and
  every source at or under 40 Mbps or under 2160p, is unchanged. The owner's *every 4K copy* is read within the
  question it answered, which was about the receiver; extending it to the apps would be a new decision, because a
  4K direct play on the TV app is measured to work up to its 60 Mbps ceiling.
- **What happens.** The play's negotiation cap is at most 40 Mbps, so Jellyfin answers with a picture re-encode
  (`ContainerBitrateExceedsLimit`) instead of a copy; `reencodesVideo` is then true and our encoder plans it like any
  other cast transcode — the receiver's own HEVC or H.264 family, its ladder, TS segments. The cap sits beside
  `negotiationCap` (`StreamRecord.kt`) and only ever narrows, like every cap there.
- **What does not change.** FR-313-12's fallback: a play our encoder cannot serve still goes to Jellyfin, which at a
  40 Mbps cap is a Jellyfin re-encode, not the copy that stalled. A receiver's 309 record is not written from this
  cap. Non-goals still hold: this receiver never direct-plays a file (it plays HLS only), so no direct play is
  replaced.
- **Logged.** The `playback start` line names the cap's reason, `4K copy to a cast receiver above 40 Mbps (313)`, so
  the admin reads why a remux was re-encoded.

**Tests (if built).** `EncoderPlanTest` / `StreamRecordTest`: a `cast` device and a 2160p source at 51.6 Mbps gets a
cap ≤ 40 Mbps; the same source at 38 Mbps, a 1080p source at 51.6 Mbps, and a `tv`-platform device with the 2160p
51.6 Mbps source are uncapped by this rule; an existing lower cap (a 309 record below 40 Mbps) is kept.

### Withdrawn 2026-11-30 — FR-313-17 is not built; DEB-4541 FR-1 already decides this play (DEB-315)

**The re-test did not reach the copy road** (DEB-1439, 2026-10-16). The same 51.6 Mbps 4K HDR10 source went to our
encoder (`encoder=ours HEVC HDR`, first segment 1 465 ms) because the receiver's record had fallen to 14.3 Mbps
measured, a 10 Mbps cap, so Jellyfin re-encoded the picture. Under the amendment's own terms that is "a play that went
any other road" and not a pass. It is not a fail either. The rule was conditional on a fail, so it is not built.

**The copy road the stall needed has since been closed by another rule.** `a-thin-path-always-has-a-lower-rung.md`
FR-1 (DEB-4541, built in `7e30e086`) sends a picture copy to a player that declares `hls_adaptive` to our ladder,
unless the device's take (measured × 0.7) is at least **twice** the copy's bitrate and no stall hold is live. The Cast
receiver declares `hls_adaptive`. For this source the copy now needs a take of about 103 Mbps, which is about 148 Mbps
measured. The highest record this receiver has ever written is the 62 Mbps of 2026-10-10. At that record the 10-10 play
would now go to our ladder, as at 14.3 Mbps.

**If a receiver is ever measured fast enough to keep the copy and then stalls on it,** DEB-4541 FR-3 reports the stall
per item, the stall hold makes the path unproven, and the restream goes to our ladder. FR-4 asks for a ladder when
there is no lower rung. So the next play recovers without a fixed 40 Mbps cap. The owner's decision (*"Re-test, then the
40 Mbps rule if it still stalls"*) is unchanged. This only records that the stall can no longer be reached at any
receiver speed seen so far. If a cast on a proven copy is ever seen stalling, FR-313-17 above is the build, as written.

## Amendment 2026-10-23 — a frozen play recovers downward, in seconds (DEB-2205)

On 2026-10-22 a 2160p HDR10 play on our encoder froze at 0:02 on the stue TV. F2's stuck watch waited 20 s, then
restreamed to Jellyfin at the ladder's **top** (4K H.264 at 40 Mbps, tone-mapped to SDR). The owner, on where a
frozen play should go: *"Whatever you think is best for the user. User should feel as little as possible
interference."*

- **F2's recovery is replaced.**
  - A position that does not move for **5 s with ≥ 3 s buffered** (decode or render, not delivery) restreams once to
    **our encoder** at the rung below the frozen one, in the other codec family where the device has one.
  - A second freeze goes to Jellyfin (`not_our_encoder`) capped at the rung below the first frozen one.
  - A third ends on R237's error.
  - An empty buffer is FR-309-5's step-down, plus a cap one rung down after 3 s, in place, with no restream.
  - **Nothing recovers upward**, and nothing climbs for 2 min after a recovery.
- **FR-313-6 on Android:** text subtitles are served by jellystructure's own WebVTT cache (keyed by the container's
  stream index), sideloaded only when shown, and never part of the stream's preparation. They are still not in the
  master on Android.
- **FR-313-13:** each job's stop writes an `encoder_summary` (segments, speed, longest segment wait, input read rate,
  rungs) to the play's own QoE row and to the activity ring.

See [`a-play-stops-at-most-once-at-its-start.md`](a-play-stops-at-most-once-at-its-start.md) FR-5, FR-6 and FR-8.

## Amendment 2026-10-30 — the ladder keeps the film's own Dolby track (DEB-3093)

FR-313-5 has always said *"AAC stereo/5.1, or AC-3/E-AC-3 where the device decodes it"*. The code has always sent AAC
(`Encoder.kt`, `planFor`). So a play that moves between the file and our encoder also changes how its sound reaches the
speakers: E-AC-3 goes to the device's own Dolby path, and AAC is decoded in the app. On 2026-10-30 a film on the stue TV
moved from our encoder to the file and got audibly louder (*"the same sound, just louder"*). Nobody has measured the
level on either road.

**Owner, 2026-10-30, on DEB-3093:** keep the film's own Dolby track on every quality, knowing it takes more bandwidth
than AAC and so leaves less room for the picture on the slowest quality.

### FR-313-5a — Which codec a master's audio is in

- **The family is the codec of the track the play starts on.** If that track is AC-3 or E-AC-3 and the device names that
  codec in `platform_audio_decoders` (R379), the master's audio is in that codec. Otherwise it is AAC, exactly as today.
  An app that does not report the field (`null`: the web, the desktop apps, a cast receiver, an app older than R379)
  stays on AAC.
- **One codec per master.** An `EXT-X-MEDIA` tag carries no CODECS of its own, so Media3 gives every rendition the
  variant's audio format, and a rendition in another codec fails the switch (R291, *"Unable to bind a sample queue"*).
- The family is fixed when the plan is made. Picking another track inside the master does not change it.

### FR-313-5b — Copied, not re-encoded

- A track already in the family's codec is **stream-copied** (`-c:a:N copy`, with no `-b:a:N` or `-ac:a:N`), as long as
  its channel count is within the device's `max_audio_channels`. The bytes are the file's own, so the level and Atmos
  stay as they are on a direct play. Checked 2026-10-30 on a real E-AC-3 Atmos track through this job's HLS flags: 20 s
  of copied TS segments, joined, were byte-identical to the same 20 s copied straight from the file, and still read as
  Atmos.
- **A restarted job copies from the same frame as the video** (DEB-3101, 2026-10-31). After a seek the demuxer hands a copied
  track over from the start of the cluster the keyframe sits in, measured 2 s before it, and nothing trims a stream that is
  not decoded. A copied rendition therefore carries `-copypriorss 0`, so a job restarted at segment K starts its audio
  where its video starts and every segment stays on the 2 s grid. `EncoderAlignmentTest` copies an E-AC-3 input in TS and
  fMP4, from the first frame and from a restart, and checks the bytes against the file's own.
- A track in any other codec (a sibling AC-3, TrueHD or DTS) is encoded to the family's codec at today's
  `audioBitrate`. Only copied tracks carry the promise of the same level.
- An AAC-family master is unchanged.

### FR-313-5c — The bandwidth is told honestly

- A copied track counts at its real bitrate: Jellyfin's `BitRate` on the media stream. When that is missing it counts as
  768 kb/s for E-AC-3 and 640 kb/s for AC-3, the 90th percentile of the library's 5.1 tracks on 2026-10-30 (the
  medians are 640 and 448).
- `audioPeak` remains the largest rendition's bitrate, and that one figure feeds `BANDWIDTH`, `AVERAGE-BANDWIDTH`, the
  start rung (`startRungFor`) and a recovery's bound (`rungsBelowBandwidth`). A Dolby play can therefore start one rung
  lower than the same film on AAC. That is the cost the owner accepted.

### FR-313-5d — Both routes tell the device the same format (2026-10-31, DEB-3162)

QA on the stue TV (DEB-3135) read the same film as plain E-AC-3 5.1 on the file and as E-AC-3 JOC 5.1.2 on our encoder. The
bytes are the same. Only the declaration differs: `RaviloMatroskaExtractor` always names an `A_EAC3` track `audio/eac3`, and
the TS road reads the stream and finds Atmos. So FR-313-5b's *"the level and Atmos stay as they are on a direct play"* did
not hold for an MKV, which nearly every E-AC-3 film in the library is, and no such film has ever declared Atmos on the file.

- **A device is told what the stream is, on both routes.** An MKV's E-AC-3 track carrying JOC declares `audio/eac3-joc`, read
  from the stream's own syncframes as the TS road does. A plain E-AC-3 track stays `audio/eac3`. The file gains Atmos; our
  encoder is left as it is. Declaring plain on both would reach the same match by giving Atmos up.
- A track on a device with no JOC path falls back exactly as a JOC track on our encoder already does: Media3 chooses, and
  this adds no rule.
- Whether a move between the routes is the same **level** can only be heard. Matching the format removes the last difference
  we can read; the ear check stays open on DEB-3093.

### Not changed

- The direct play and R379's rule for a device without the decoder.
- Jellyfin's own ladder, and R291's separate rendition jobs.
- A film whose track is TrueHD, DTS or AAC. Its two roads are not made the same by this amendment.
- Live channels: `planFor` is the VOD plan.
- A stream that fails on a device still takes F2's road: restream once from Jellyfin. So a device that lists the decoder
  but cannot read the segments gets one restream, not a dead play.

## Amendment 2026-11-01 — a size cap in Jellyfin's URL is a re-encode (DEB-3338)

Measured on the Mac (R329's amendment of the same date has the whole play). A 3840×2160 HDR10 HEVC film, with
`TranscodeReasons=AudioCodecNotSupported,DirectPlayError` and `MaxWidth=1920&MaxHeight=1080` in the URL: `reencodesVideo`
said copy, and Jellyfin ran `h264_nvenc` at 1920×1080 and the source's 47 Mbps. No `encoder: fallback` line was written,
because the play never asked for our encoder. FR-313-10 says our encoder serves where the answer is *transcode*. The answer
here was a transcode that we misread.

### FR-313-18 — a source larger than the URL's size cap is re-encoded, whatever `TranscodeReasons` says

- **The rule.** `reencodesVideo` is also true when the source's width is above the URL's `MaxWidth`, or its height above
  `MaxHeight`. An unknown source size, or a URL with no cap, reads as it does today.
- **Where it applies.** All three callers follow it: the road to our encoder, Jellyfin's own ladder, and the prewarm
  (`the picture is copied` no longer holds for such a play).
- **Rungs.**
  - A device that declared no picture ceiling (`max_h264_width` and `max_h264_height` 0: the Mac, the web, older builds)
    gets its family's own rungs (FR-313-3). Its cap was the backend's fallback, not something it said about itself.
  - A device that declared a ceiling, and reaches our encoder only because of this rule, gets no rung above that ceiling.
    The Cast receiver probes HEVC at 1080p (`canDisplayType` with its default 1920×1080), so its H.264 ceiling is the only
    size it has answered for.
  - A play that reaches our encoder today, for any other reason, keeps exactly the rungs it gets today.
- **Fallback.** FR-313-12 holds. With no slot, such a play goes to Jellyfin with the ladder (308) rather than one stream at
  the source's bitrate.

**Who this reaches.** The Mac on every film above 1080p whose range it claims; the web only on an H.264 source above 1080p
(an HEVC source already reaches our encoder there); a Cast receiver or an R379 Android device whose declared H.264 ceiling is
below an HEVC source. Android and TV plays with a declared 4K ceiling, and every direct play, are unchanged.

**Not changed.** The `h264` profile's size condition stays: every H.264 decoder in the fleet relies on it (R183), and a
receiver's HEVC claim has not been probed at 4K. The Mac still reports no ceiling.

**Tests.** `VideoLadderTest`: the measured URL with a 3840×2160 source is a re-encode; the same URL with a 1920×1080 source
and with an unknown size are not; a URL with no cap is not. `EncoderPlanTest`: a device with no declared ceiling keeps the
2160p top rung; one that declared 1920×1080 and reached the plan by this rule tops out at 1080p; one that reached the plan by
`VideoRangeTypeNotSupported` keeps today's rungs.

## Amendment 2026-11-05 — a job that never writes its first segment is a failed start, alive or not (DEB-3627)

Measured on prod, 2026-11-04 ~23:17Z, stue TV. An episode whose Matroska header lists its tracks twice: the file carries
one video and two audio tracks, but ffprobe and Jellyfin both read two video and four audio tracks, and the second set
carries no packets. The plan mapped all four audio tracks (`-map 0:a:0` … `0:a:3`). ffmpeg stayed alive waiting for audio
from the two empty tracks and wrote nothing. Three starts on our encoder each ended with `segments=0` and `input=-MB/s`, with up to
six `segment 0 … not ready in 15000ms` answers (503, DEB-3093 FR-3). The player kept asking until the viewer pressed
Back, after 22 s, 59 s and 2 s. There was no fallback, no `encoder: fallback` line and no error. The viewer saw a
spinner each time. Reproduced on prod's own ffmpeg with the plan's shape: with two audio maps the job wrote four
segments in 5 s, with four it wrote none in 30 s. The next episode from the same release started in 494 ms.

FR-313-12 already says a job with no first segment within 5 s falls back. The code counts only a job that **exits**
with an error before its first segment (`refusedBeforeFirstSegment`). A job that stays alive is never caught. This
amendment restores the FR and says how it reads:

- **A first start with no first segment by its deadline is refused, whether ffmpeg has exited or not.** The job is
  stopped, and the stream is handled exactly like an exit refusal: its URLs answer 410, the file goes to Jellyfin for
  6 h (`RefusedSources`), and one line is logged, `encoder <id>: no first segment in <ms> ms — the file goes to
  Jellyfin (313)`. Its `encoder_summary` keeps `segments=0`.
- **The deadline is 5 s from the job's start.** The first job on a card after a backend start gets **15 s** instead,
  because a cold CUDA start was measured at 9 s (Live testing, 2026-10-08). On prod over the 30 days to 11-04, our
  encoder's first frame was under 2 s at p90 and 6.7 s at p99.
- **Only a stream's first start can be refused this way** (DEB-3093 FR-2). An adopted prewarm counts as that first start.
  A later job, such as a seek or a restart after a deploy, keeps FR-2's rule: started again, and 503 meanwhile.
- **The play in flight moves, not only the next play.** The 410 reaches the player while it is still starting. DEB-3093
  FR-6 then replaces the stream with Jellyfin's. R218's amendment of the same date is the net if no picture arrives.
- **Not done here:** leaving out a track that carries no packets. That would let a file like this one play on our
  encoder from the first try. One file in the library (1 of 22 992 items with stream data) has the defect today, and the
  deadline covers it and any cause we have not met yet.

**Tests.** `EncoderJobsTest` (or the nearest existing class): a first job that stays alive and writes no segment is
refused at 5 s, and at 15 s when it is the card's first job since start. A first job that writes segment 0 at 4.9 s is
not refused. A non-first job that stays silent is not refused. A refused-by-deadline stream answers 410 and its file is
in `RefusedSources`.

## Amendment 2026-11-25 — the encode is running at the start before the player asks, and a stop stays warm for a minute (DEB-5640)

> Owner on DEB-5531, 2026-11-25: *"lets also try to add support for pre buffering and ladder up again etc. So it feels
> faster and better and with highest quality possible."* On DEB-5620 the same day: buffering and cache improvements,
> server-side fixes included when they serve the Samsung.

**What prod shows.** The household's Samsung TV: median first frame 5.1 s over 48 plays (DEB-5531). On 2026-11-25 it
resumed an episode at 10:44 (segment 322). The backend log reads, in this order:

```
encoder 20406325…: start at segment 0 — H264 4 rungs …
encoder 20406325…: first segment in 528 ms (segment 0, variant 1)
encoder 20406325…: start at segment 322 — H264 4 rungs …
encoder 20406325…: first segment in 655 ms (segment 322, variant 1)
```

Two things in that start cost time, and they are both ours:

1. **The job starts only when the player asks for a segment** (`register` → the first `segment()` call). The player's
   whole open runs first: the ticket's answer, `open()`, the master, the variant playlist, and only then the segment
   request that starts ffmpeg. Our encoder makes its first segment in about 0.5 s on a warm card, but no part of that
   overlaps the player's own work.
2. **A resume encodes the head of the file first.** The master carries `EXT-X-START` for a start past 0, but AVPlay's
   `prepareAsync` reads segment 0 before the app's `seekTo(start)` (`MediaBackend.kt`). FR-313-7's seek rule then starts
   a job at 0, and the seek replaces it with a second job at the start. A prewarmed resume (309 FR-309-6, the Samsung's
   FR-35) is hit the same way: the warm job at the resume point is adopted, and then the read of segment 0 replaces it.
   Every warm resume starts cold.

A third gap is a cache gap. **A stop deletes everything at once** (FR-313-9, `stopFor`). A viewer who presses Back and
then Play again, or hides the app and comes back (the Samsung's FR-22), gets a cold encode of the segments the server
deleted a few seconds before.

### FR-313-19 — A stream's first job starts with its ticket, at its start

- When a play's ticket names one of our streams, its first job starts **when the ticket is issued**, at the ticket's
  start segment, as a prewarm's does (`Encoder.prewarm`). It does not wait for the first segment request. This holds
  for a start, a restream and a prepare that issues a ticket.
- A ticket that adopts a prewarm (309) already has its job running, and nothing changes for it.
- The job runs under the rules it has today. It pauses 40 s ahead (FR-313-1). If nobody reads it, it is stopped after
  `IDLE_MS` (60 s), counted from the ticket. FR-313-12's first-segment deadline runs from the job's own start, so an
  eager job is judged exactly like a lazy one.
- The job takes its slot under FR-313-8 when it starts, as a play's job does today on its first segment.

### FR-313-20 — The player's opening read does not move the job

While a stream that starts past 0 has served **no segment at or after its start segment**, a request for a segment
before the start does **not** replace the job at the start. The request is the player reading the head of the list
while it prepares, as AVPlay does.

- The request is answered by a **side job** of the same plan, started at that segment. It stops after it has written 3
  segments (6 s), and is kept like a retired job (`KEEP_RETIRED`), so a repeat read of those segments costs nothing.
- The job at the start keeps running. The first request at or after the start is served by that job, as if the head
  had never been asked for.
- Once a segment at or after the start has been served, FR-313-7's seek rule is unchanged. A later read before what the
  stream has kept is a seek, and it restarts the job.
- A side job takes a slot under FR-313-8 like any job, and is the first stopped after a prewarm when slots run out.
- A stream that starts at 0 has no head to read, and nothing changes for it.

### FR-313-21 — A stopped play's encode stays warm for a minute

- When a play on our encoder stops and leaves a resume point, its stream is **not** deleted at once. It becomes the
  device's prewarm for that item (309's entry, keyed by device and item, `prewarmKey`), with its start at the stop's
  position, rounded to its segment. What it has made stays on disk, and its job stays paused or running under FR-313-1's
  40 s rule. "Leaves a resume point" means that R347 does not call the item finished.
- From there it is an ordinary prewarm:
  - A play of the same item on the same device whose plan matches and whose start is within one segment adopts it,
    as `adoptPrewarm` does. Its first segments are then served from disk.
  - A prewarm post for the same item and plan (the title's page the viewer returns to, the Samsung's FR-35 and Android
    TV's `DetailPrewarm`) keeps it alive, as `prewarm` does for a matching entry.
  - Nobody touching it for `IDLE_MS` (60 s) stops it and deletes its folder, as for any idle job.
  - A `cancelPrewarm` for the item, a start of any other item by the device, and FR-313-8's budget all stop it, as for
    any prewarm.
- A stop that finishes the item, a stop that a restream or a replacement makes (the play continues on another stream),
  a refused stream (FR-313-12) and a download are deleted at once, as today.
- `encoder_summary` is written at the stop, as today. A later adoption writes its own summary when it stops.
- FR-313-9 (*"Everything a job wrote is deleted when it stops"*) now reads: when its stream ends, which for a play that
  leaves a resume point is when this warm minute ends without an adoption.

### Not changed

The plan, the rungs, the start rung, 309's adoption rule (same plan, start within one segment), the 2 s segments, the
seek rule after the opening read, and the tmpfs cap. No wire change, no schema, no client change. Android TV, the web and
the Chromecast get FR-313-19 and FR-313-21. FR-313-20 changes nothing for a player that never reads the head.

### Tests

- **FR-313-19** (`EncoderJobsRestartTest`, `EncoderJobsFirstSegmentTest` or a new `EncoderEagerStartTest`, with their fake
  ffmpeg): issuing a ticket at segment 30 starts one job at 30 before any segment request; the first request for segment
  30 is served by it with no second start; a ticket never read is stopped at `IDLE_MS`; an adopted prewarm starts no new
  job.
- **FR-313-20:** a stream that starts at 322 serves a request for segment 0 from a side job and keeps the job at 322; the
  next request, for 322, starts no job; the side job stops after 3 segments; after 322 has been served, a request for
  segment 0 restarts the job as today; a stream at 0 is unchanged.
- **FR-313-21:** a stop mid-item leaves a prewarm entry for (device, item) at the stop's segment; a start of the same item
  within one segment adopts it and serves its first segment with no new job; a start 5 segments away stops it and starts
  fresh; a start of another item stops it; 60 s untouched deletes its folder; a stop at the end, a restream's stop and a
  download's stop delete at once.

### Proof (QA, parked on DEB-4608; does not block the build)

On the `tizen-emulator` row: a resume of an episode on our ladder logs one `start at segment <k>` and no `start at
segment 0` before it. `first_frame_ms` against the same resume on the build before. Back, then Play again within 30 s,
logs `play adopted the prewarm`, and the first frame is under 1.5 s. *Field read*, 14 days after the deploy: the household
set's median `first_frame_ms` on our encoder, against 5.1 s.

Build order: FR-313-19 and FR-313-20 are one piece. FR-313-21 is a second piece, `blocked` by the first, because both
change `Encoder.kt` and `EncoderJobs.kt`.

## Amendment 2026-11-26 (DEB-5685) — a warm stream that is adopted stays warm, and a busy card is shared in order

> Owner on DEB-5620, 2026-11-26: *"He finished a lot. Let's give him way more tasks again."* DEB-5685's theme 2, QoE,
> buffering and cache, building on what DEB-5645 to DEB-5648 shipped. Found by reading `Encoder.kt`, `EncoderJobs.kt`
> and `PlaybackService.kt` on `main` at `2c207f2c9`. Each one is provable with the fake ffmpeg the encoder tests already
> use. No wire change, no schema, no client change.

**What the code does today.**
1. **A kept-warm stream loses FR-313-20 when it is adopted.** `Stream.headStart` / `headServed` are set by the stream's
   first job only. `adoptPrewarm` re-keys the entry and leaves `headServed` true from the first play. So Back, then Play
   again on the Samsung (FR-313-21's own case) adopts the stream at segment S, AVPlay's `prepareAsync` reads segment 0,
   and `segment()` takes the read as a seek: it kills the paused job at S, runs a job at 0 that nobody watches, and the
   play restarts cold once the kept files run out. FR-313-21's QA line (*"no `start at segment 0`"*) cannot pass. And an
   adopted entry whose job had idled out gets no eager start (`withRenditions` calls `startWithTicket` only when nothing
   was adopted).
2. **The budget counts a play's own warm job against it, trims before it evicts, then evicts everything.** `place` sums
   every running job, this device's prewarm for this item included. `planFor` evicts only when nothing fits; a partial fit
   goes straight to `trimRungs`. And `stopPrewarms` stops every prewarm on every device at once.
3. **A prewarm can evict.** `prewarmPlayback` calls the same `planFor`, so a page dwell or a Continue Watching hold on one
   TV stops another TV's kept-warm stream and its side job. Two pages re-posting every 30 s evict each other in turn.
4. **Placement has no reservation.** `place` reads jobs that exist. Two starts at once, or every play re-asking a second
   after a deploy (`restartFor`), each see an empty card, and `cards()`' session count is 5 s old.
5. **The job pool can run out.** `EncoderJobs`' dispatcher has `MAX_JOBS + 1` (9) threads. Each job's `popen`/`fgets`
   loop holds a thread for its whole life, a paused (SIGSTOPped) one too, and the idle sweeper, `watchFirstSegment` and
   `removeTree` share the same pool. One-rung jobs cost 0.125, side jobs skip placement, and kept-warm streams add to the
   count, so ten live jobs are reachable. The tenth job's reader then never runs (its first read is a 503 after 15 s), and
   the idle sweep stops.
6. **An unread warm job runs 40 s ahead.** Before any read, `furthestRequest` is the start, so a prewarm or an eager
   ticket job pauses only at `PAUSE_AHEAD` (20 segments): every rung, 40 s, at full speed, for a dwell the viewer may
   walk away from.
7. **Adoption asks for the same start rung, which the job never uses.** `samePlay` compares `startRung`, but
   `encoderCommand` never reads it: only the master's order does. The take moves whenever a QoE report lands (the
   Samsung's FR-25 posts every 120 s and at the end), so a start rung that moved inside the same rung set throws a warm
   stream away and starts cold.

### FR-313-22 — An adopted stream protects its opening read again

- When a play adopts a prewarm or a kept-warm stream (`adoptPrewarm`), the stream's head is re-armed at the adopted
  start: `headStart` = the start segment and `headServed` = (start == 0). FR-313-20 then applies to the adopting play's
  opening read exactly as to a fresh stream: a read before the start is a side job, and the job at the start keeps
  running.
- A play that adopts an entry whose job is gone (stopped by idle or by the budget, the entry still there) starts it with
  the ticket, at the adopted start, as FR-313-19 does for a stream with nothing adopted.
- Everything else in FR-313-20 and FR-313-21 is unchanged.

### FR-313-23 — Warm jobs give way one at a time, and only to a play

- **A play's own warm job is not counted against it.** When a play is placed, the load of the warm stream for the same
  (device, item), the one it may adopt, is left out.
- **A play that does not fit with all its rungs stops warm jobs before it trims.** One at a time, then it is placed
  again: first other devices' page prewarms (oldest post first), then kept-warm streams (FR-313-21, oldest stop first),
  then side jobs (FR-313-20). It stops when the play fits with every rung, and trims only when none is left. This
  replaces the stop-all in `stopPrewarms` and FR-313-8's *"a prewarm job is the first stopped when slots run out"* reads
  this way.
- **A prewarm never stops anything.** A prewarm post that does not fit is answered `none` (`"no encoder slot free"`),
  and nothing running is touched. It never trims either: a prewarm is made with the plan a play would get, or not at all.
- A download keeps its own order (`cardsLastFirst`) and is a play for this rule.

### FR-313-24 — Placement counts what it has just placed

- Placing a job and registering its stream are one step under one lock, so two plays placed at the same moment see each
  other.
- A registered stream with no job yet (its ticket is out and its first job has not started) counts at its plan's load
  for 15 s after it is registered, or until its job starts.
- Each placement adds its sessions to the card's cached session count until the next `nvidia-smi` read, so the 2060
  SUPER's session rule (`placeJob`) sees them.
- `restartFor` (the plays re-asking after a deploy) goes through the same step, so the re-asks after a restart are
  placed one after the other.

### FR-313-25 — A job's reader never holds the pool

- Each job's ffmpeg reader runs on a thread of its own, or on a dispatcher sized for blocking reads (at least 64), never
  on the pool the sweeper and the watchers use. A paused job's reader blocking on `fgets` holds only its own thread.
- The idle sweep, `watchFirstSegment` and `removeTree` run on a small dispatcher of their own, so they run whatever the
  jobs are doing.
- `MAX_JOBS` stays the budget's figure. Nothing here changes how many jobs placement allows.

### FR-313-26 — A warm job nobody reads yet runs 10 s ahead, not 40 s

- A job started by a prewarm, a kept-warm stop or a ticket (FR-313-19) is *warm-only* until its first read that is not a
  prewarm's own. While it is warm-only it pauses at `WARM_AHEAD` = 5 segments (10 s) ahead of its start, instead of
  `PAUSE_AHEAD` (40 s).
- The first real read ends warm-only. The job then runs and pauses under FR-313-1 as today, and `touch`'s
  `RESUME_AHEAD` resumes it when it is paused.
- A prewarm re-post (every 30 s) does not end warm-only.

### FR-313-27 — Adoption does not ask for the same start rung

309's adoption rule (*"same plan, start within one segment"*) and FR-313-21's *Not changed* are amended: the plan
compared for adoption leaves out `startRung`. When the rung set, codec, audio, subtitles, burn-in and muxing match, the
play adopts the warm stream, and the stream takes the play's start rung: its master lists that rung first from then on,
and the ticket's `startVariantBps` is the play's own. The job is not restarted, because its command does not depend on the
start rung. A play whose rung set differs (the take moved past a rung boundary, a budget trim) still does not adopt.

### Not changed

The plan, the rungs, `trimRungs`' order (which rung a trim keeps is the owner's call, see *Open* below), the 2 s segments,
FR-313-1's pause and resume figures for a job that is being read, FR-313-9's disk rules, and every client.

**Open, for the owner (not built here).** Under a budget trim, `trimRungs` keeps the start rung, then the one below, then
the one above. With DEB-5645's floor-first ladder `720/480/360/240` (start 480) a two-slot card keeps `480/360`, so the
climb rung DEB-5645 added is the first thing a busy card drops. Keeping the rung below is what *a thin path always has a
lower rung* asks for, and it is the recommendation: no change.

### Tests

All with the fake ffmpeg and `cardsOverride` the encoder tests use today (`EncoderEagerStartTest`, `EncoderWarmStopTest`).
- **FR-313-22** (`EncoderWarmStopTest`): play at 30, stop with a resume point, adopt at 31, read segment 0. A side job
  answers it, the job at 31 is still running, and no job starts at 0 as the current one. An adopted entry whose job
  idled out (`idleTimingMs`) starts a job at its start with the ticket.
- **FR-313-23** (new `EncoderBudgetTest`, one card): a play whose own prewarm is on the card gets every rung and adopts
  it; a full card with two other devices' prewarms stops one and places the play with every rung; a prewarm post on a
  full card with a kept-warm stream for another device is answered `none` and the kept stream is still there.
- **FR-313-24** (`EncoderBudgetTest`, `kickJobs = false`): two `planFor` + `register` calls on one card; the second sees
  the first's load. Restored streams (`StreamPlanStore`, as `StreamPlansSurviveTest`) read concurrently are placed one
  after the other.
- **FR-313-25** (new `EncoderJobsThreadsTest`, `cudaDevice = null`): ten streams started with their tickets, all paused;
  an eleventh stream's first segment arrives in under 3 s, and an idle stream is still swept.
- **FR-313-26** (`EncoderEagerStartTest`): after a prewarm, the job is paused with at most 5 segments past its start; a
  real read resumes it and it keeps up to 20 ahead; a re-post leaves it at 5.
- **FR-313-27** (`EncoderWarmStopTest`): kept warm with start rung 0, a play with the same rungs and start rung 1 adopts
  the same stream id, and its `master()` lists the play's rung first; a play whose rung set differs does not adopt.

### Proof (QA, parked on DEB-4608; does not block the build)

On the `tizen-emulator` row: Back, then Play again within 30 s, logs `play adopted the prewarm` and then the side job's
line for segment 0, with no `start at segment 0` (FR-313-22). The log of a prewarm shows it paused 10 s ahead (FR-313-26).

### Build order

- FR-313-22 first.
- FR-313-27 follows it (both change `adoptPrewarm`).
- FR-313-23 and FR-313-24 are one piece: both change `place` and `planFor`.
- FR-313-25 stands alone.
- FR-313-26 follows FR-313-25 (both change `EncoderJobs.start`).

## Amendment 2026-11-28 (DEB-5988) — a rung's level holds its frame rate, so a 30 or 60 fps file is not refused

> Found on DEB-5024 (the Samsung buffers often), from the refusal DEB-5078 first saw on the Tizen emulator. DEB-5082's
> log of a refusal (DEB-3093 FR-8) made the cause readable, and DEB-5952 reproduced it on prod `v1.73-139`. No wire
> change: the master's `CODECS` values change with the levels, and no client reads them as data. No schema change.

**What the code does today.** `levelOf` picks a rung's level from its box height alone. For H.264 the levels are 4.1
(1080), 3.1 (720) and 3.0 (everything lower). For HEVC they are 5.1, 5.0, 4.1, 3.1 and 3.0. A level also limits how many
macroblocks (H.264) or luma samples (HEVC) a second the encoder may produce. NVENC enforces that limit: it refuses
the whole job with *"InitializeEncoder failed: invalid param (8): Invalid Level"*, and ffmpeg exits 234. So:

- H.264 at 3.0 holds an 854×480 rung only up to 25 fps (40 500 MB/s). The refused play on 2026-11-27 was rungs
  `1000p/444p/360p/240p`; the refusal came from output stream 1, the 444p rung at 3.0, so the source was over ~27 fps.
- At 50 or 60 fps every H.264 rung is refused, and the HEVC 720p and 480p rungs are too.
- A refused file goes to Jellyfin for that device class for 6 hours (DEB-3093). On the Samsung that is the video copy
  FR-32 of the Samsung spec restreams away from, and on a thin path the one that has no lower quality.
- **How many files.** The library's Jellyfin DB on 2026-11-28 has 10 797 video streams. 545 of them run at 27–32.5 fps:
  their 480p-box rung is refused. 281 run at 32.5–61 fps: every rung is refused. Together that is 7.7 % of the library.

### FR-313-28 — A rung's level holds its own frame size, frame rate and bitrate

- Each rung's level is the **lowest level whose limits hold that rung, and never below the level today's table gives
  its box**. With that floor, a rung that fits today keeps its level and `CODECS` string. Its limits are:
  - H.264: frame size in macroblocks, macroblocks per second at the source's frame rate, and `-maxrate`/`-bufsize`
    against MaxBR/MaxCPB (High profile).
  - HEVC: luma picture size, luma samples per second, and the Main tier bitrate.

  The rung's size is its real output (`width × height`, rounded up to 16 for H.264), not its box. The level then goes to
  `-level:v:N` and to the rung's `CODECS` string (`avc1.6400xx` with the level's hex; `hvc1.…L<level×30>`).
- **The source's frame rate travels with the plan** (`EncoderSource.frameRate`). The build picks where it comes from:
  Jellyfin's `RealFrameRate`, which the start already fetches, or ffprobe's `avg_frame_rate` on the scanned track. An
  interlaced source counts at its field rate only if the encoder outputs fields; today it outputs frames.
- **Unknown frame rate:** the level is chosen as for 60 fps. A rung announced one level too high costs nothing on the
  devices we serve. A refused job costs the whole play.
- **What stays.** At 24, 25 and 30 fps a 1080p H.264 rung stays 4.1 and a 720p one 3.1, so a 4.1-only decoder still
  sees them. HEVC 2160p stays 5.1 (the 2026-10-09 fix). Frame rates are never reduced: a 50 or 60 fps file keeps its
  motion on every rung.
- A device whose decoder cannot take a rung at its source's frame rate would not decode the file directly either. This
  amendment adds no device level check.

### Tests

- `EncoderPlanTest`, table-driven over `levelOf` and `videoCodecString`:
  - H.264 854×444 at 23.976 → 3.0, at 29.97 → 3.1;
  - 1920×1080 at 25 → 4.1, at 50 → 4.2;
  - 1280×720 at 60 → 3.2;
  - 640×360 at 60 → 3.1;
  - unknown frame rate → the 60 fps level;
  - HEVC 1280×720 at 60 → 4.0, 3840×2160 at 24 → 5.1.

  Each `CODECS` string matches its level.
- `encoderCommand` for a 29.97 fps source with the 2026-11-27 rungs writes `-level:v:1 3.1`.
- `encoderSourceOf` (or the start path) carries the frame rate into the plan.

### Proof (QA, after the deploy)

A play on our encoder of a 29.97 fps file, and of a 50 fps file, from a Tizen-like `playback/start` (DEB-5952's recipe).
Each logs `start at segment 0 — H264 … rungs` and writes its first segment. No `Invalid Level` and no `refused this plan`
appear in the backend log for either.

## Amendment 2026-11-30 (DEB-6502) — the Samsung field read closes on the set's last numbers

No physical Samsung is reachable any more (owner, DEB-6482). The 2026-11-25 amendment's *field read* on the household
set is therefore read from any Samsung that reports to prod, and the household's set stopped reporting at 2026-11-29
12:25Z. It closes on that set's last full release: on 1.73 (2026-11-26 to 11-28), the median `first_frame_ms` on our
encoder was **4.6 s** over 46 plays, against 5.1 s. The emulator legs above stand as the proof.
`ravilo-on-a-samsung-tv-is-a-full-app.md`'s amendment of the same date carries the full rule.

## Amendment 2026-12-02 (DEB-6889) — an interlaced-flagged H.264 file stays on our encoder, woven

> A lead from DEB-6888: our encoder has no deinterlace filter (`scale_cuda` only, no `yadif_cuda` or `bwdif_cuda`), and
> FR-313-12 sends only MPEG-2 to Jellyfin, so an interlaced H.264 file could be encoded as woven frames: combing on
> motion, and half the motion it was shot with. Measured on prod before deciding. No code change, no wire change, no
> schema change: this records why the code stays as it is, so the lead is not re-raised from reading it.

**What was measured (2026-12-02).**

- **The library.** Jellyfin's DB holds 10 842 video streams. 118 carry `IsInterlaced`: 111 are MPEG-2, which is Jellyfin's
  already (MPEG-2 is not in `GPU_DECODABLE`), and 7 are H.264. All 7 are 1920×1080 at 25 frames/s: one film and six
  episodes of one series.
- **Which reached our encoder.** The film did, four times, on 2026-11-19 and 2026-11-21: a browser, a phone, a Cast
  receiver and a TV, each with `playback_qoe.encoder = 'ours'`. The six episodes (about 3.5 Mb/s) have no play on our
  encoder in the QoE history, which starts on 2026-09-02.
- **What the pictures are.** ffmpeg's `idet`, run over decoded frames:
  - The film: no interlaced frame in seven samples spread across it, about 8 900 frames in all.
  - Four of the episodes, whole files: 2–3 % of frames interlaced, the rest progressive.
  - Every frame of both is *coded* as interlaced, top field first. So a deinterlacer told to touch only interlaced
    frames (`deint=interlaced`) would still touch all of them.
- **The interlaced material is MPEG-2.** Of four MPEG-2 files sampled, three are interlaced throughout and one is mixed.
  Those go to Jellyfin, which is where DEB-6888's double-rate suggestion applies.

**So the harm in the lead did not happen.** These H.264 files are progressive pictures at 25 frames/s, carried as
interlaced. Weaving the two fields rebuilds each picture exactly, and 25 frames/s is all the motion the file holds. The
four plays of the film on our encoder lost nothing.

**The options weighed.**

- *Send interlaced H.264 to Jellyfin* (extend FR-313-12). One condition, since Jellyfin's `IsInterlaced` arrives with the
  `RealFrameRate` the start already reads. But each such play loses the ladder, and Jellyfin deinterlaces every frame of
  an interlaced-flagged stream it transcodes. On a progressive picture `yadif` softens moving detail, and with double
  rate on (DEB-6888) it turns each picture into two at twice the encode cost. Worse on all seven files.
- *Add `bwdif_cuda` to our graph.* The same softening on 97–100 % of the frames, to repair 0–3 %. At double rate it also
  doubles the job's NVENC load and raises each rung's level (FR-313-28), again for no motion.
- *Keep weaving* — chosen.

### FR-313-29 — An interlaced-flagged source is encoded as it is coded, without a deinterlacer

- An H.264 (or HEVC) source that Jellyfin marks `IsInterlaced` stays on our encoder, and the graph adds no deinterlace
  filter. Being interlaced is not a FR-313-12 reason. Each rung's level counts frames, not fields (FR-313-28).
- **The cost accepted:** a source whose pictures really are interlaced shows combing on those frames when it plays on our
  encoder. On 2026-12-02 that is 2–3 % of the frames of six episodes, none of which has played there.
- **What reopens this:** an interlaced-flagged H.264 or HEVC file whose pictures are mostly interlaced, for example a
  broadcast recording kept as H.264. The check: Jellyfin's `MediaStreamInfos` where `IsInterlaced = 1` and `Codec` is
  `h264` or `hevc`, then `idet` on each file found. If one is mostly interlaced, the choice is made per file from that
  measurement, not from the flag, in a new spec.
