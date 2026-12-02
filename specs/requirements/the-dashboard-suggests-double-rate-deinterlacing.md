# The Dashboard suggests double-rate deinterlacing for interlaced video

Task: DEB-6888

> Owner, 2026-12-02 (on DEB-6842): *"This "DeinterlaceDoubleRate" should be a suggestion in our Jellystructure
> dashboard, just like how we suggest a bunch of other settings, to improve the overall performance and qoe."*

## Scope

Adds one server-wide finding to the Jellyfin settings advisor (`JellyfinAdvisorService.serverWideEncodingFindings`,
beside 246's `transcode_pacing`) and two fields to the advisor's narrow model of Jellyfin's encoding configuration
(`JellyfinEncodingConfig`, `auth/Models.kt`). The Dashboard and the Settings advisor card show it without wiring of
their own (phases 257 and 297: one row per server-wide finding, filed under *Jellyfin*).

It keeps the advisor's rules: read-only and suggest-only (FR-212-2, FR-246-13). jellystructure never writes Jellyfin's
setting. Every sentence must be true for the server it describes (phases 246 and 297).

**No wire change.** `AdvisorFinding` gains no field, and `JellyfinEncodingConfig` is a model of Jellyfin's own DTO,
not a Ravilo wire type.

**Not in scope:**
- Sending interlaced video to the server from Ravilo (an `IsInterlaced` condition in Ravilo's DeviceProfile). The owner
  declined it on DEB-6842.
- How jellystructure's own encoder (phase 313) treats an interlaced source. That is a separate question (see *Notes*).
- A count of interlaced titles (see FR-6).

## What was checked (2026-12-02)

- **The live values.** `GET /System/Configuration/encoding` on the household server (Jellyfin 12.1.0):
  `DeinterlaceDoubleRate: false`, `DeinterlaceMethod: "yadif"`, `HardwareAccelerationType: "nvenc"`.
- **The on-screen labels**, from the English string table that the 12.1 container ships
  (`/jellyfin/jellyfin-web/en-us-json.*.chunk.js`). Both fields sit on the `playback-transcoding` page, which is
  **Dashboard → Playback → Transcoding**:
  - `DeinterlaceDoubleRate`: **"Double the frame rate when deinterlacing"**. Help text: *"This setting uses the field
    rate when deinterlacing, often referred to as bob deinterlacing, which doubles the frame rate of the video to
    provide full motion like what you would see when viewing interlaced video on a TV."*
  - `DeinterlaceMethod`: **"Deinterlacing method"**. Its options are **"Yet Another DeInterlacing Filter (YADIF)"** and
    **"Bob Weaver DeInterlacing Filter (BWDIF)"**. Help text: *"Select the deinterlacing method to use when software
    transcoding interlaced content. When hardware acceleration supporting hardware deinterlacing is enabled the
    hardware deinterlacer will be used instead of this setting."*
- **What Jellyfin does with them.** `EncodingHelper.GetSwDeinterlaceFilter` / `GetHwDeinterlaceFilter` in the Jellyfin
  source (`v12.0-rc7-380`). The 12.1.0 `MediaBrowser.Controller.dll` in the container carries the same filter strings
  (`bwdif_cuda`, `deinterlace_vaapi=rate`, `deinterlace_qsv=mode=2`), and its ffmpeg has `yadif_cuda`, `bwdif_cuda`,
  `yadif_opencl` and `bwdif_opencl`.

### What Jellyfin's code does

Jellyfin deinterlaces every interlaced video stream it **transcodes** (`IsDeinterlaceAvailable` forces it whenever the
stream is interlaced). It never deinterlaces a stream it copies: an interlaced stream is copied only when nothing asked
for it to be deinterlaced (`CanStreamCopyVideo`).

Double-rate applies only to a source whose reference frame rate is **30 frames/s or fewer**. Jellyfin uses the average
frame rate here, so a 1080i or 576i broadcast at 25 frames/s (50 fields/s) qualifies. When the hardware path does not
know the rate, it treats the source as 60 and does not double it.

What each accelerator does with the two fields, for a transcode Jellyfin decodes on that accelerator:

| `HardwareAccelerationType` | deinterlacer | double-rate honoured | method honoured |
|---|---|---|---|
| `none` (software), `v4l2m2m` | `yadif` / `bwdif` | yes | yes |
| `nvenc` | `yadif_cuda` / `bwdif_cuda` | yes | yes (when ffmpeg has `bwdif_cuda`; 12.1's does) |
| `amf` | `yadif_opencl` / `bwdif_opencl` | yes | yes |
| `videotoolbox` | `yadif_videotoolbox` / `bwdif_videotoolbox` | yes | yes |
| `vaapi` | `deinterlace_vaapi=rate=field/frame` | yes | **no** |
| `qsv` | `deinterlace_qsv=mode=2` | **no** | **no** |
| `rkmpp` | none on the hardware path | **no** | **no** |

On every accelerator, a stream that Jellyfin decodes in **software** (a codec the GPU is not set to decode) goes through
the software filter, which honours both fields.

So **Jellyfin's help text for the method is wrong for `nvenc`, `amf` and `videotoolbox`.** The hardware deinterlacer
there follows the setting. The finding says so, because an operator who reads the help text will otherwise doubt the
recommendation.

**The decision on the method** (asked on DEB-6888: fold `DeinterlaceMethod` into the same finding?): **yes, as part of
the recommendation, never as a trigger.** The two fields shape the same deinterlaced transcode, as `transcode_pacing`'s
two fields bound one quantity (FR-246-3). But YADIF against BWDIF is a small quality step. A row kept up by the method
alone would also break the promise that turning double-rate on clears the suggestion. The method sentence is printed
only where the table above says the method is honoured.

## Requirements

**FR-1 — Read the two fields, and treat an absent one as unknown.** `JellyfinEncodingConfig` gains:
- `DeinterlaceDoubleRate`, a nullable boolean;
- `DeinterlaceMethod`, a nullable string (Jellyfin serialises the enum as `"yadif"` / `"bwdif"`).

Both default to `null`, so a Jellyfin that does not send them is told apart from one that sends `false`.

**FR-2 — When it fires.** One finding fires when **all** of these hold:
- `DeinterlaceDoubleRate` is an explicit `false`. When it is `true` or absent, the finding stays silent.
- `HardwareAccelerationType` is not `qsv` or `rkmpp`. The comparison ignores case and surrounding spaces. Absent, empty
  or `none` counts as software and fires. On `qsv` and `rkmpp` the hardware path ignores the setting (table above), so
  "turn it on" would mostly change nothing, and the finding stays silent.

Details:
- **Id:** `deinterlace_double_rate`.
- **Severity:** `warning`. It asks for something (FR-246-9).
- **Silent** in every other case. `DeinterlaceMethod` never makes it fire.

**FR-3 — What it says.**
- **Summary:** *Interlaced video is transcoded at half its motion*.
- **Current value:** `DeinterlaceDoubleRate: Off`. When the method is known and the accelerator honours it (FR-4),
  it continues ` · DeinterlaceMethod: <value as Jellyfin sent it>`. It always ends
  ` · Hardware acceleration: <value, or "none" when absent or empty>`. On the household server it reads
  `DeinterlaceDoubleRate: Off · DeinterlaceMethod: yadif · Hardware acceleration: nvenc`.
- **Navigation path:** `Dashboard → Playback → Transcoding`.
- **Field label:** `"Double the frame rate when deinterlacing" (DeinterlaceDoubleRate)`. When the method sentence is
  printed (FR-4), it continues ` and "Deinterlacing method" (DeinterlaceMethod)`.

**FR-4 — The method is printed only where it acts.** The method appears in the current value, the field label and the
recommendation only when both hold:
- `DeinterlaceMethod` is present;
- the accelerator is software (absent, empty, `none`), `v4l2m2m`, `nvenc`, `amf` or `videotoolbox`.

On `vaapi` the finding speaks of double-rate only. When the method is already `bwdif`, no method sentence is printed;
the current value still shows it.

**FR-5 — It is true about which plays it reaches.** This setting acts only when Jellyfin itself transcodes the
picture. It does not reach:
- a play that is **direct-played**;
- a play whose video is **stream-copied** (Ravilo's DeviceProfile has no `IsInterlaced` condition, so Ravilo gets an
  interlaced file it can decode copied, as the DEB-6842 episode was on 2026-12-01);
- a play **transcoded by jellystructure's own encoder** (phase 313), which never runs Jellyfin's filters.

The Dashboard row shows the summary, path, current value, recommendation and trade-off, but **not** `costHere`
(`DashboardRoutes.findingRow`). So the reach limit is stated in the **recommendation** as well as in the cost.

- **Cost here:** *When Jellyfin transcodes interlaced video it keeps one frame per pair of fields, so a 50-field
  broadcast plays at 25 frames/s, half the motion it was shot with. This reaches only the video transcodes Jellyfin
  runs itself. A play that is direct-played, stream-copied or transcoded by jellystructure's own encoder never passes
  through Jellyfin's deinterlacer, and this setting does not change it.*
- **Recommendation**, with the method sentence (FR-4) and the method at `yadif`: *Tick "Double the frame rate when
  deinterlacing", and set "Deinterlacing method" to BWDIF on the same page. Jellyfin's help text says the method applies
  to software transcoding only. With <accelerator> the hardware deinterlacer follows it too. Both act on the video
  transcodes Jellyfin runs itself, not on plays that are direct-played, stream-copied or transcoded by jellystructure's
  own encoder.* `<accelerator>` is the plain name: NVIDIA (`nvenc`), AMD (`amf`), Apple (`videotoolbox`). The second and
  third sentences are left out when the accelerator is software or `v4l2m2m`, where the help text is already true.
- **Recommendation**, without the method sentence: *Tick "Double the frame rate when deinterlacing". It acts on the
  video transcodes Jellyfin runs itself, not on plays that are direct-played, stream-copied or transcoded by
  jellystructure's own encoder.*
- **Trade-off:** *Each deinterlaced transcode produces twice the frames: more encoder work, and a transcode held to a
  bitrate limit spreads the same bits over twice as many pictures. Jellyfin doubles only sources it reads at 30
  frames/s or fewer.* When the method sentence is printed, add: *BWDIF costs slightly more than YADIF.* When the
  accelerator is `nvenc`, add: *With NVIDIA, the deinterlacing runs on the GPU for video Jellyfin also decodes there, and
  on the CPU otherwise.*

Each sentence matches the table and the code reading above. A change to the copy must stay inside them.

**FR-6 — No count of interlaced titles.** jellystructure stores no field order for any title (no `IsInterlaced` or
field-order data in the backend or its database). Counting them would mean reading every title's media streams from
Jellyfin on each advisor compute, and a guessed number is not allowed (phase 246). The finding names no count.

**FR-7 — Gone when fixed.** Once `DeinterlaceDoubleRate` reads `true`, the next advisor compute drops the finding (the
advisor caches for five minutes, `CACHE_TTL_SEC`). The method alone never keeps it up.

## Acceptance

1. On the household server (values above), the Dashboard's *Jellyfin* group shows *Interlaced video is transcoded at
   half its motion*. It reads `DeinterlaceDoubleRate: Off · DeinterlaceMethod: yadif · Hardware acceleration: nvenc`,
   with path `Dashboard → Playback → Transcoding › "Double the frame rate when deinterlacing" (DeinterlaceDoubleRate)
   and "Deinterlacing method" (DeinterlaceMethod)`.
2. After the owner ticks *Double the frame rate when deinterlacing* in Jellyfin, the row is gone within one advisor
   cache period, whether or not the method was changed.
3. `JellyfinAdvisorServiceTest` covers the predicate and copy:
   - fires on `false` + `nvenc` + `yadif`, with the method sentence and the NVIDIA help-text sentence;
   - silent on `true`;
   - silent when `DeinterlaceDoubleRate` is absent (older Jellyfin);
   - silent on `qsv` and on `rkmpp`;
   - on `vaapi`, fires with no method in the current value, label or recommendation;
   - on `none`/absent, fires with the method sentence but no help-text sentence;
   - with the method already `bwdif`, no method sentence;
   - with `DeinterlaceMethod` absent, no method in any field.
4. Every sentence of the household server's row is true against *What was checked*. QA reads it there, not on a device.

## Notes

- **jellystructure's own encoder does not deinterlace.** `EncoderPlan`'s filter graph decodes on the GPU and scales with
  `scale_cuda`, with no `yadif_cuda` or `bwdif_cuda`. FR-313-12 sends MPEG-2 interlaced to Jellyfin, but an interlaced
  H.264 source can reach our encoder. Read from the code, not seen on a play: a 1080i H.264 file transcoded there
  would be encoded as woven frames at 25 frames/s, and this finding does not reach it. Raised to the product owner on DEB-6888 as a
  separate question. It is not part of this spec.
