# A file with no subtitles is not an error

Task: DEB-11736

> Owner, 2026-12-31 (DEB-11736), on a screenshot of a film's Tracks & subtitles → Subtitles tab: *"if it's just
> because it has no subtitles, then it shouldn't be an error. It's common for movies to not have subtitles"*

It was only that. The film in the screenshot is a healthy file with one video and one audio stream and no
subtitles inside it. The admin's Subtitles tab still drew a red **⚠ No subtitle tracks detected** card, the one
built for a broken file, with the reason *"Unknown probe failure — Input #0, matroska,webm, from '…'"*, the file's
path, and **Re-acquire via Sonarr/Radarr**. Two defects made that card:

1. **The card is the zero-audio card.** Phase 128 (zero-audio-track diagnosis) wrote one empty-state card for
   the Tracks editor and asked for a *"subs variant for subtitles"* (§D). A file with no audio track is nearly
   always a truncated download. A file with no embedded subtitles is ordinary. The subtitle variant treats the
   ordinary case as a broken file.
2. **The diagnosis calls every healthy file an unknown failure.** `FfprobeRunner.diagnose` runs
   `ffprobe -hide_banner -show_streams -print_format json '<file>' 2>&1`. `-hide_banner` hides the version
   banner only. ffprobe still writes its `Input #0, <format>, from '<path>':` stream summary to stderr, and `2>&1`
   puts that text in front of the JSON. The JSON parse then fails for every readable file, none of the
   CORRUPT/UNREADABLE/PROBE_MISSING patterns match, and the result is `UNKNOWN` with that summary's first line
   as its detail. Reproduced on a synthetic one-second mkv on 2026-12-31. Phase 128 §A.2 promised `OK` or
   `NO_AUDIO` for a file whose streams parse, so this half is a restore.

## Scope

- Supersedes Phase 128 §D's subtitle variant. Phase 128's file was pruned in `d3b24ab8`; read it from
  `d3b24ab8^:specs/requirements/phase-128-zero-audio-track-diagnosis.md`. Phase 128's zero-**audio** card (its
  headline, reasons, path, Re-probe and Re-acquire) is unchanged.
- Admin only: `ui/TrackEditor.kt` (the shared editor behind the movie tab and the episode modal) and
  `media/FfprobeRunner.kt`. No wire change: `GET …/tracks/diagnose` keeps its shape.
- Ravilo is untouched. It never shows this card, and a title without subtitles already shows only its audio.
- Nothing else in the admin counts a title without subtitles as a problem. The R239 / Phase 200 flag strip
  already draws no subtitle flags for such a title, and this spec does not add a badge or a triage row.

## Requirements

**FR-1 — No embedded subtitles is a plain line, not a card.** When the Subtitles tab has no embedded subtitle
track, the list shows one muted line, **No subtitles in this file.** It has no ⚠, no `--bad` colour, no file
path, no Re-acquire button and no diagnosis. The tab never calls `…/tracks/diagnose` for subtitles. The
header's **Re-probe file** (DEB-8897) is still there, as on every file, for a subtitle that was muxed in since
the last read. The reorder/default/forced explanation stays hidden, because there is nothing to reorder.

**FR-2 — Sidecars still show.** When the file has no embedded subtitle tracks but has sidecar subtitles
(Phase 200), the line reads **No subtitles inside the file.** and the read-only sidecar list follows it, as it
does under a non-empty list. Today the empty branch returns before the sidecar list is drawn, so a file with
sidecars and no embedded tracks hides its sidecars.

**FR-3 — The audio card is untouched.** The Audio tab with zero audio tracks keeps Phase 128's card exactly:
⚠ headline, per-status reason, copyable path, Re-probe, and Re-acquire only when managed.

**FR-4 — A file whose streams ffprobe reads is never `UNKNOWN`** (restores Phase 128 §A.2). `diagnose` reads its
streams from ffprobe's stdout alone. Whatever ffprobe writes to its log (the `Input #0` summary, warnings) is
used only to classify a run whose stdout does not parse. A readable file with an audio stream is `OK`, one with
none is `NO_AUDIO`. `CORRUPT`, `UNREADABLE` and `PROBE_MISSING` still match on the log text as before. When the
result is `UNKNOWN`, its `detail` is the first log line that is not the `Input #…` summary.

  *Build note, not a requirement:* either capture stderr separately, or add `-v error` so a healthy file writes
  nothing to the log. Check that the CORRUPT patterns (`moov atom not found`, `Invalid data found`,
  `Invalid NAL`) are still printed at that level. Put the classification in a pure function that takes
  stdout and log text, so the proof is a `linuxX64Test` that needs no ffprobe.

## Acceptance

- Open a film whose file has audio and no subtitles, go to Tracks & subtitles → Subtitles: one muted line,
  *No subtitles in this file.*, and no red card.
- The same on an episode with no subtitles, through the episode's track modal.
- A file with only sidecar subtitles: *No subtitles inside the file.* and its sidecar rows.
- A file with zero audio tracks (a truncated mp4): the Audio tab still shows Phase 128's red card, with
  **Corrupt container** as the reason.
- `GET …/tracks/diagnose` on a healthy file answers `OK` with its stream counts, not `UNKNOWN`.
- Test: the classifier's `linuxX64Test` covers a healthy mkv (JSON on stdout plus the `Input #0` summary in
  the log, giving `OK`), an audio-less file (`NO_AUDIO`), `moov atom not found` (`CORRUPT`), a missing file
  (`UNREADABLE`) and unmatched text (`UNKNOWN`, with the summary line skipped).
