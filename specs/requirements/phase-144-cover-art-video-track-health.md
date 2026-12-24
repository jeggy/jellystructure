# Phase 144 — Cover-art-muxed-as-video: detect, triage & repair (FR-TK2)

> Some releases mux a `cover.png` as a **second, non-attached-picture video stream**. The file is
> technically malformed and broke Ravilo playback until the client-side fix
> ([research report](../research-reports/ravilo-cover-art-video-track-2026-07-08.md), Ravilo commit
> `b2d672a`). This phase gives jellystructure **library-health management** for the pattern — detect it
> at scan time, surface it in Triage like the other file-health issues, and offer a one-click **repair**
> that drops the junk cover stream — so the whole library is clean for *any* client, not just Ravilo.
> Follows the same model as Phase 128 (zero-audio diagnosis) and Phase 120 (multi-default-audio "keep
> this one"); reuses the write-through track-edit infrastructure (`TrackRoutes` + `FfmpegRunner`,
> `SeedingGuard`, background jobs). Related: R173's SurfaceView switch (the diagnostic caveat in the
> report), Phase 87 (audio-flag pagebar) is untouched.

## Problem

`Server.Farm.S01E01…TURG.mkv` (and every S01 episode of that release) carries two video streams:

```
0:v:0  h264  1920x1080  default=1   (the episode)
0:v:1  png    857x856   default=0   cover.png / MIMETYPE=image/png   ← muxed as a *video* track
```

The cover is **not** flagged as an attached picture, so it reads as a genuine, selectable video track.
Jellyfin negotiates DirectPlay (it counts only the one real video stream), jellystructure hands the raw
MKV to the player, and Media3 exposes the png as `video/x-unknown`. On Ravilo this left the player with
no working video decoder until the client fix landed (`b2d672a`, hardware-only video renderer). But:

- jellystructure has **no awareness** of the malformed track today. `MediaItem.tracks` already records
  the `png` VIDEO track (verified), but nothing flags it, and it does not appear in any Triage bucket.
- The file remains malformed for **other** clients (other Jellyfin apps / players can mishandle it the
  same way), so a durable fix is to repair the library, not only harden one client.

This is the same class of "the scan sees a real file problem but doesn't surface it" that Phase 128
(zero-audio) addressed.

## Current state (verified)

- `Track` (`model/Media.kt:32-41`) stores `streamIndex, specifier, kind (VIDEO/AUDIO/SUBTITLE/DATA),
  codec, language, title, default, forced` — enough to detect an image codec on a VIDEO track (no
  resolution/attached_pic stored, and none is needed).
- `TriageDetection` (`media/TriageDetection.kt`) is the O(1)-metadata predicate home
  (`hasMultiDefault`, `zeroAudioCount`, …); `TriageRoutes.kt` builds the `TriageTypeCount` list (e.g.
  `zero_audio` at line 148, `multi_default` at 130) that feeds the Dashboard breakdown + Library
  `filter=`, and `Shell.kt` renders the Triage-dock subline per type.
- Repair infra exists: `TrackRoutes.kt` + `FfmpegRunner` already do `-c copy` remuxes (the reorder op),
  gated by `SeedingGuard`, run as background `MediaJobQueue` jobs with WS progress, followed by a
  re-probe + `store.updateOne` + Jellyfin refresh. A cover-drop is the same shape.

## Design

### A. Detection (scan-time, O(1))
1. `TriageDetection.coverAsVideoCount(item)` (+ a movie/episode-aware wrapper like the others): count
   VIDEO tracks whose `codec` is an **image codec** — `png`, `mjpeg`/`mjpg`, `bmp`, `gif` — when the item
   also has a real (non-image) video track. That pairing is the cover-as-video signature. Pure read over
   stored tracks; no reprobe.

### B. Surface in Triage (mirror `zero_audio`)
2. Add `TriageTypeCount("cover_as_video", "Cover art muxed as a video track", …)` to `TriageRoutes.kt`,
   include it in the per-item triage detail, the Dashboard "items needing attention" breakdown, the
   Library `filter=cover_as_video` set (`TriageDetection` + the `library.html` filter map), and a
   `Shell.kt` triage-dock subline ("cover art muxed as video — playback-hostile, repairable").

### C. Repair (one write-through action)
3. A **"Fix cover track"** operation on the movie/episode detail (Tracks tab) and offered inline from
   the Triage item. It removes the image video stream via an `ffmpeg -map 0 -map -0:v:<n> -c copy`
   remux (fast, no re-encode) — reusing `FfmpegRunner` + `SeedingGuard` + the background-job + re-probe
   + Jellyfin-refresh path the reorder op already uses. (MKV can't drop a track via `mkvpropedit`, hence
   the ffmpeg remux; the operation is "slow (remux)" like reorder, and the command preview shows exactly
   what runs, matching the track-editor convention.)
4. After the remux + re-probe, the item's tracks no longer contain the image video stream and it drops
   out of the `cover_as_video` triage bucket automatically.

## Non-goals
- **Any client change** — Ravilo already handles these files (`b2d672a`, hardware-only video). This
  phase is library-health/management only.
- **Forcing a Jellyfin transcode** at `PlaybackInfo` time (heavier, gives up direct-play) — rejected in
  the research report in favour of repairing the file once.
- Touching correctly-formed cover art: a real **attached picture** (`attached_pic`) or an MKV
  **attachment** is fine and must not be flagged — only an *image codec on a selectable video track*
  qualifies.
- Re-encoding video/audio — the repair is a `-c copy` stream drop only.
- Auto-repairing during scan — repair stays an explicit operator action (like every other track edit).

## Acceptance
- A scanned item whose tracks include an image-codec VIDEO stream beside a real video track is counted
  under a new `cover_as_video` Triage type (Dashboard breakdown + `Library?filter=cover_as_video` +
  Triage-dock subline); a clean single-video file is not.
- The Tracks tab / Triage item exposes a **Fix cover track** action; running it remuxes the file
  (`-c copy`, cover stream dropped), re-probes, and the item leaves the `cover_as_video` bucket — verified
  on the live Server Farm S01 episodes.
- Detection is O(1) over stored track metadata (no reprobe); unit-tested (image-video-beside-real-video
  ⇒ flagged; single video ⇒ not; attached-picture/attachment ⇒ not).
- `SeedingGuard` blocks the repair while the file is seeding, same as other track edits.
- Verified via `compileKotlinLinuxX64` + `linuxX64Test` + admin `compileKotlinWasmJs`.

## Amendment 2026-11-03 — the repair runs on a hard-linked seeded file (DEB-3493)

The last acceptance line above (*"`SeedingGuard` blocks the repair while the file is seeding"*) no longer holds for a
file that shares its bytes with a torrent through a hard link. Owner, DEB-3493, 2026-11-03: such a file is repaired
as a new library file, and the torrent's copy is left untouched. The repair is still refused when the library path is
itself a torrent's content path. The card shows the extra disk the repair uses before it runs, and a refusal shows the
server's reason. The requirements are 315's FR-315-6 to FR-315-8 (amendment of the same date).

## Amendment 2026-12-24 — a picture ffprobe marks as attached is never flagged (DEB-10571)

The design above says the stored track needs no `attached_pic`. That was wrong, and the non-goal it was meant to keep
failed because of it. ffprobe reports an MKV's image attachment (a `cover.jpg` in the attachments, the usual place
for cover art) as a `video` stream with `disposition.attached_pic=1`, so the codec rule flagged every film that
carries one. On 2026-12-24 that was 10 films, every one `attached_pic=1`, and not one real case. The **Fix cover
track** card offered a full remux of a large file that would gain nothing. The acceptance line *"attached-picture/
attachment ⇒ not"* was never met.

- **FR-144-A1** A video track records whether ffprobe marks it an attached picture (`Track.attachedPic`: `true` or
  `false` on a video track read after this change, `null` on any other track and on a video track stored before it).
  The field is additive: the admin frontend reads it, no Ravilo client does, and an older one ignores it.
- **FR-144-A2** An image-codec video track counts as cover-as-video only when it is **not** marked attached
  (`attachedPic != true`), in the triage count, the repair's specifier and the admin detail card alike. A track
  stored before FR-144-A1 (`null`) still counts until it is read again, so a real case is never hidden because it
  had not yet been read.
- **FR-144-A3** The hourly track pass (DEB-8897) also reads again any file whose stored tracks hold an image-codec
  video track with `attachedPic == null`, once, even when the file has not changed. Its `tracks_reprobe` history row
  says the tracks were read again for the cover-art flag, not that the file changed. After that read the flag is
  set, and the file costs one `stat` per pass again.
