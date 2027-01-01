# Out-of-step sound is shifted from the title page, one file or a whole title at a time

Task: DEB-11779

> Owner, 2026-12-31 (DEB-11770): *"Can you apply these for me"*, with a screenshot of a series' A/V sync banner,
> 12 episodes out of step. The same day, on the Decisions tab (decision `8e91ae1a`), asked whether to build the
> one-click **Shift audio** so that next time it is a click on the page: *"Yes, queue it"*.

## Scope

Backend and admin. A new write job, `av_shift`, that turns phase 317's suggested command into an action. It
writes a work file, proves it, swaps it in and stores the new reading. Two buttons on the title page's A/V sync
banner start it: **Shift audio** per file, and **Shift all** per title. A third, **Undo**, reverses it. The admin's
A/V sync DTO gains fields; no installed client reads that DTO, and nothing here touches Ravilo.

**It supersedes the *Later (317b, not this phase)* paragraph of
[phase 317](phase-317-sound-that-runs-ahead-of-the-picture-is-found-and-explained.md) for the one-click action and
its Undo.** Phase 317's file is left exactly as it is. The other items in that paragraph are measurement work and
stay where they are: TensorRT for S3FD and cuDNN autotune are not taken up here, and "two files in flight" stays
withdrawn as the 2026-10-13 amendments ruled (one measurement in flight; FR-317-27 to FR-317-29, and the card that
OOMed eleven times in two minutes at one).

What stays as it is: the measurement, the verdict, the zero, the Dashboard rows `av_offset` / `av_drift` and their
*open the item* fix (FR-317-9), the copy-paste command and its words (FR-317-10, FR-317-11), and drift (no shift can
fix it; out of scope since phase 317).

**No design round.** The banner exists. The buttons and the status line use the `.btn` and banner line classes
already in `wf.css`, as the cover-art banner's *Fix all (N)* does (`MediaDetail.kt:622`).

## What happened on 2026-12-31, and what it teaches

The owner's 12 episodes were shifted by hand across four rows (DEB-11771, -11773, -11774, -11778). The result was
right: all 12 shifted, and 0 still flagged after the re-measure (16 `in_sync`, 14 `unknown` of the series' 30 files).
The route showed five things this spec has to get right:

1. **A second press shifts twice.** A re-run of the hand loop shifted 4 files a second time. It was caught only by
   comparing audio start times with untouched episodes, and undone with a reverse remux. → FR-6.
2. **"Duration within one frame" is the wrong check for a shift.** 317b's plan said so; on real files the
   container's duration changed by exactly the shift (80 or 120 ms), because the audio's start moved. The picture's
   own duration is what stays within a frame. → FR-4.
3. **A shifted file waited four hours to be re-measured.** A changed file is due at once, but only the whole-library
   run queues checks (`scan_schedule`, every 6 h), so the banner read *unchecked* from 14:26 to 18:47 UTC. → FR-5.
4. **A correct shift can re-measure `unknown`.** Of the 12, ten re-measured `in_sync` and two `unknown` (*no window
   read clearly enough*, as 12 untouched episodes of the same series also read). 317b's "re-measured `in_sync`"
   would have refused two good shifts. → FR-4.
5. **Seeded files were checked by hand** (link count 1 on all 12). The owner's rule on phase 314 (Q1, 2026-10-08)
   is that a seeded file is never modified, *not even "just a remux"*. That rule binds this action. → FR-1.

## Requirements

### FR-1 — Which files can be shifted, decided by the server on read

A file is **shiftable** when all of these hold, computed on each `GET /media/{id}/health/avsync`:

- its A/V sync reading is **current** (same size, mtime, pipeline version and model: FR-317-41's rule) and its
  verdict is **`offset`**;
- `AvSyncAdvice` gives it a command (MKV or MP4, track ids read; FR-317-11, FR-317-24);
- it is **not seeded**: `SeedingGuard` allows it **and** its link count is 1 (phase 314's definition, as FileFix
  uses it, `Main.kt:543`). qBittorrent unreachable counts as seeded;
- A/V sync is on and the sidecar is ready (`AvSyncService.ready()`). The shifted copy has to be measured (FR-4);
- no `av_shift` job for the path is queued or running, and no earlier shift of this same reading was refused by its
  measurement (FR-6).

Each file in the DTO carries a `shift` object: `state` (`available` · `queued` · `running` · `seeded` · `off` ·
`unsupported` · `refused` · `none`), the button's label, and when it is not `available`, **one sentence** saying
why. The sentences:

- `seeded`: *"Seeded — a torrent shares this file, so it is not changed while one holds it. The button comes back
  when none does."*
- `off`: *"A/V sync is off, so the shifted copy can't be measured. Turn it on in Settings → Advanced."*
- `unsupported`: the existing FR-317-24 sentence.
- `refused`: FR-6's.
- `none`: no button and no sentence (`in_sync`, `unknown`, `drift`, skipped, unchecked).

A seeded file becomes shiftable on the next read after the torrent lets go. Nothing is held waiting.

### FR-2 — The buttons on the banner

- **Per file**, in each flagged file's block under *Suggested fix*: **Shift audio 160 ms later** (audio early) or
  **Shift audio 160 ms earlier** (audio late). The number is the one the command already shows (FR-317-11). One
  click, no confirm dialog: the original is only replaced once the copy is proven (FR-4), and Undo reverses it
  (FR-7). The copy-paste command stays under it, folded, as it is today.
- **Per title**, in the banner's header when two or more files are `available`: **Shift all (N)**. It queues every
  `available` file of the title, each with its own measured amount, in season and episode order. Files that are
  flagged but not `available` are not queued; the line under the button counts them by reason (*2 seeded · 1 MKV
  and MP4 only*).
- A file that is not `available` shows its sentence in place of the button. `seeded` and `refused` show the button
  disabled with the sentence as its popover (FR-317-41's pattern). The others show the sentence as a line.
- While a file is `queued` or `running`, its block shows the job's step as a line, from the server: *Waiting —
  something is playing* · *Writing the shifted copy* · *Checking the copy* · *Measuring the copy* · *Swapping it
  in*. The banner re-reads `GET …/health/avsync` when a `MediaJobUpdate` for an `av_shift` job of this title arrives
  over `/ws`. The page derives nothing.

`POST /media/{mediaId}/health/avsync/shift` with `{paths: [...]}` (one file) or `{all: true}` (the title). The
server re-checks FR-1 for each path. It queues the shiftable ones and answers with what it queued and, per path it
refused, FR-1's sentence. A request that queues nothing answers **409** with the sentences.

### FR-3 — The job: one file at a time, on the media lane

`av_shift` is a job on the **media** lane, queued like `file_fix` (`MediaJobQueue.enqueue`), dedupe key
`avshift:<path>`, `deferWhilePlaying = true` (a remux reads and writes a whole file on the spinning disks while a viewer may be
streaming from them). It holds `MediaFileLock` for the path. The media lane has one worker (213), so **one shift is
in flight at a time**, whatever *Shift all* queued. The measurement of the copy goes to the sidecar, which measures
one file at a time on its own (FR-317-2's `503 busy`, retried as FR-317-31). So the card never sees a second
measurement because of this feature.

The job carries the reading it was computed from: the path's size and mtime, the shift in ms, and the mkvmerge ids
or MP4 stream indices to move. **At its start it refuses, touching nothing, when:** the file's size or mtime differ
from the carried ones (*"The file changed after it was measured — measure it again first."*), the reading is no
longer current or no longer `offset`, the file is now seeded (FR-1), or the filesystem holding the file has less
free space than the file's size plus 5 %. The last case says *"Not enough free space on {root} for the shifted copy
({size} needed)."*

### FR-4 — Work file, proof, swap

1. **Write** the shifted copy as `WorkFiles.Kind.AV_SHIFT` in `<dir>/.jellystructure/` with the same remux
   `AvSyncAdvice.command` builds (`mkvmerge --sync` with the `--global-tags` file for MKV; `ffmpeg -itsoffset … -c
   copy` with `-metadata` for MP4), at `nice -n 19 ionice -c3`. The tag `JELLYSTRUCTURE_AV_SHIFT` holds the file's
   **total** shift: the value already in the file (0 if none) plus this one. The command text and the job are built
   by one function, so they cannot disagree.
2. **Prove the copy is the same file with its sound moved.** Read both files' packets once (`ffprobe -show_packets
   -show_data_hash`, or equivalent) and require all of these:
   - the same streams in the same order, with the same codecs, languages, titles and default/forced flags;
   - every video and subtitle packet, and every packet of an audio track that was not shifted: same payload hash,
     same timestamp;
   - every packet of a shifted track: same payload hash, timestamp moved by exactly the shift (±1 ms of
     rounding). For a shift **earlier**, the leading packets whose new timestamp would fall below zero may be
     missing, and only those;
   - the picture's duration (the video stream's, not the container's) within one frame of the original's;
   - the tag reads the total from step 1.
3. **Measure the copy** with the sidecar: the same audio track (`audio`, `others`) and the same windows as the
   stored reading (FR-317-42's triples). The copy passes when its verdict is **`in_sync` or `unknown`**. It is
   refused when it reads **`offset` or `drift`**, in either direction. Rationale (from evidence 4 above): step 2
   already proves the shift is exactly the measured amount and touches nothing else. The measurement is there to
   catch a wrong amount or a wrong sign, and only a confident reading can show either. `unknown` is the same *can't
   tell* that untouched files of the same title read.
4. **Swap.** Seeding is checked again (FR-1) immediately before the swap. Then FileFix's `moveIntoPlace` runs:
   owner and mode copied from the original, then `mv -f` over the library name. The original's bytes go with the
   rename. No backup is kept: see FR-7 and owner decision Q2.
5. Any failure in steps 1–4 deletes the work file and leaves the original untouched. The file's block says which
   step failed in one sentence, e.g. *"The shifted copy still measured 80 ms early, so the file was left as it
   was."* The job's `finally` removes `avshift_` and `avtags_` work files, which FileFix's cleanup does not sweep
   today.

### FR-5 — After the swap, the page is right at once

- **The copy's reading is stored for the library path** with the swapped file's size and mtime (a rename keeps
  both). It is the reading of these exact bytes, so the file is current at once. The banner drops the file or
  shows it *can't tell*. Nothing waits for the six-hourly library run (evidence 3), and no second measurement is
  spent.
- The file's other per-file checks (read end to end, track lengths) are made due and queued now at their normal
  priority, not left for the library run.
- `afterWrite` runs as for FileFix kinds A/B: Jellyfin `refreshItem` and the Radarr/Sonarr rescan nudge.
- `media_history` records `av_shifted` with the ms and the direction, for *Since your last visit*.
- The Dashboard's `av_offset` count drops on its next read (FR-317-9 computes it from the stored readings).

### FR-6 — A reading is shifted once

- A file that has been shifted has a new reading (FR-5), so the old reading's shift can never be applied a second
  time. Pressing again, a stale page, a second *Shift all*, or a re-run cannot repeat evidence 1: the job's start
  check (FR-3) refuses on the changed size and mtime, and the dedupe key holds while it is queued.
- If a shift is **refused by its measurement** (FR-4 step 3), the same reading would produce the same copy and the
  same refusal. The file's `shift.state` is then `refused` until the reading stops being current. The button is
  disabled, with the popover *"Tried on {date}: the shifted copy still measured {n} ms {early/late}, so the file was
  left as it was. Shifting again would do the same. This unlocks when the file changes."* The server finds this from
  the last `av_shift` job for the path that carries the current size and mtime.
- A file that is still `offset` after a **successful** shift (re-measured later, after the file changed again) is
  offered again. The tag's total keeps the sum (FR-4 step 1).

### FR-7 — Undo, from the tag

- At check time the A/V sync check also reads `JELLYSTRUCTURE_AV_SHIFT` from the file. It is in the container tags
  that `ffprobe` already returns (MKV global tags and MP4 metadata alike). The check stores the value beside the
  reading in a new column of `file_av_sync`, so the request path never reads a media file (255's rule). The
  migration number is checked free at build time.
- A file whose stored tag is not 0 shows a quiet line in its block: *Audio shifted {ms} ms later by jellystructure ·
  **Undo***. This applies whatever its verdict now is, `in_sync` and *can't tell* included; the Checks card's file
  list shows the same line.
- **Undo** queues an `av_shift` job with the negative total and a target tag of 0, meaning the tag is removed. It
  runs FR-3 and FR-4 steps 1, 2, 4 and 5. **Step 3's measurement is skipped**: Undo puts back what was measured
  before, and refusing it on a reading would leave the owner unable to reverse his own click. FR-5 then queues a
  normal re-measure in place of storing the copy's reading.
- **What Undo cannot give back:** a shift *earlier* dropped the audio packets that fell before 0:00 (FR-4 step 2),
  at most the shift's length at the very start of the file. Undo cannot recreate them. Undo says so on those files:
  *"Undo puts the sound back where it was, except the first {ms} ms, which the shift removed."* A shift *later*
  (audio early, the common case and all 12 of 2026-12-31) undoes exactly.
- A file shifted **by hand** with phase 317's command carries the same tag and gets the same Undo.

### FR-8 — Seeded files keep their torrent

FR-1 and FR-4 step 4 apply the owner's phase 314 rule. A seeded file is never rewritten, *Shift all* skips it and
counts it, and the job checks seeding again just before the swap. The copy-paste command's sentence that a rename
"keeps seeding" (FR-317-12, `AvSync.kt:430`) is unchanged by this spec. It describes the hand route, and phase 317's
file is left as it is. The action does not rely on it.

## Amendment 2027-01-01 (DEB-11781) — what the real tools did on synthetic clips

Measured with `mkvmerge` v92 and `ffmpeg` 7.1 on a test-pattern and tone clip (MKV and MP4, two AAC tracks), the
commands FR-4 step 1 builds, read back with `ffprobe -show_packets -show_data_hash SHA256`. Three things differ from
what FR-4 and FR-1 say, and the build follows these:

1. **Timestamps agree within 2 ms, not 1 ms.** Every payload hash was equal. The shifted track's timestamps moved by
   158–160 ms for a 160 ms shift, and the *untouched* audio track read −2…0 ms against the original: mkvmerge
   re-times AAC frames to its millisecond grid. FR-4 step 2's "±1 ms" is **±2 ms**, for moved and unmoved tracks
   alike. It is still far below a frame (40 ms), so it cannot let a wrong amount through.
2. **A shift earlier drops leading packets in MKV and keeps them in MP4.** mkvmerge dropped the 9 audio packets that
   fell below zero for −200 ms; ffmpeg kept all 260 and wrote their negative timestamps into the edit list. FR-4 step
   2's rule is therefore *at most* the leading packets whose new timestamp is below zero may be missing: none missing
   passes, exactly those missing passes, one more than those fails.
3. **A second shift needs `--no-global-tags`.** `mkvmerge --global-tags` *adds* to the source's global tags, and
   ffprobe reads the first, so a file already tagged 160 that is shifted another 160 kept reading 160. The job writes
   `--no-global-tags` ahead of `--global-tags` when the file already carries the tag (the MP4 route overwrites it
   with `-metadata`). Other global tags on such a file are not carried over: they are the source's own and rare, and
   the alternative is a tag that reads wrong.

FR-1 adds one state sentence the table above lacks. When A/V sync is on but the sidecar is not ready, the state is
`off` with *"The A/V sync sidecar isn't answering, so the shifted copy can't be measured. The button comes back when
it does."*, and FR-1's `off` sentence stays for A/V sync switched off.

FR-4 step 3 measures the copy over **every window the stored reading holds**, three at a time as the check does, and
waits out the sidecar's `503 busy` (every few seconds, up to 15 minutes) rather than failing on it, because the
library's own sweep keeps the sidecar busy for hours at a time.

## Amendment 2027-01-01 (DEB-11782) — Undo as built, and what FR-7 left open

FR-7 says *what* Undo does; building it settled six things the text did not say, and the build follows these:

1. **The tag is read by its own header probe at check time, and stored in `file_av_sync.shift_tag`** (migration 117,
   `INTEGER`, no default). `NULL` is *not read yet* and `0` is *read, no tag*; the check writes one of the two after every
   reading it stores, and a probe that could not read the file leaves `NULL`. **Rows stored before 117 read `NULL` until
   their file is checked again**, so a file shifted by hand with phase 317's command shows its Undo after its next check,
   not at once. No sweep reads the library for it: the tag is not worth an `ffprobe` per file of a 100 000-file library,
   and a row whose file changed is measured again anyway.
2. **The tag belongs to the bytes it was read from.** Undo is offered only while the row's size and mtime still equal the
   file's. The model and pipeline version do not matter: Undo measures nothing.
3. **Undo moves the tracks the stored reading says moved together:** the measured track and every other track in step with
   it (FR-317-11's `inStep` rule, read off the row's `others`), the same set a shift of that file would have moved. A file
   whose row has no measured track (a skip, or a reading that stored none) has no such set, so its Undo is `unsupported`
   with *"Undo needs to know which track was moved, and this file has no reading of its audio. Measure it again (↻ on the
   Checks card) and the button comes back."* A container with no command says FR-317-24's sentence.
4. **Undo does not need A/V sync to be on or its sidecar to answer**, because it measures nothing. Its states are
   `available`, `queued`, `running`, `seeded` (FR-8: never rewritten while a torrent holds the file) and `unsupported`. A
   shift and an Undo of one file share the dedupe key `avshift:<path>`, so one can never be queued beside the other.
5. **The target tag is *none*, written by the tools like this** (measured with mkvmerge v92 and ffmpeg 7.1 on the synthetic
   clips): MKV `--no-global-tags` with no `--global-tags` file; MP4 `-metadata JELLYSTRUCTURE_AV_SHIFT=` with an empty
   value, which drops the key. The proof (FR-4 step 2) reads the copy back and requires the tag to be absent or 0, and the
   job refuses, touching nothing, when the file's own tag is not the total it was computed from.
6. **Nothing is stored after an Undo.** The swapped file is not the bytes any row describes, so it is due, and the job
   queues its A/V sync check at the normal priority (`queueAvSyncAfterUndo`) with its other checks (FR-5). The quiet line
   and the button go at once; the banner or *can't tell* follows the re-measure.

The wire gains `undo` on the A/V sync file (`{ms, line, state, label, sentence, step, note}`) and on the Checks card's A/V
sync file row, and `POST …/health/avsync/shift` takes `{paths, undo: true}` (one file at a time; no *Undo all*). The line
reads *Audio shifted {ms} ms later by jellystructure* (*earlier* for a negative total); `note` carries *"Undo puts the
sound back where it was, except the first {ms} ms, which the shift removed."* for a negative total only. The Checks card's
button is `available` from the row alone: the server checks seeding and the queue again on the press and answers a refusal
with its sentence, as for *Shift audio*. Only the admin reads any of it.

## Owner decisions

| # | Question | Answer |
|---|---|---|
| — | Build the one-click Shift audio? | **Yes, queue it** (decision `8e91ae1a`, 2026-12-31) |
| Q1 | How far does one click reach? | **Per file, plus Shift all per title** (decision `8d2d90cd`, 2026-12-31). Not chosen: a library-wide *Shift all* on the Dashboard row; per file only |
| Q2 | What does Undo keep? | **Nothing; Undo shifts back from the tag** (FR-7; decision `77957954`, 2026-12-31). Not chosen: keeping the original beside the file for 7 days |

Both answers match what this spec was written to, so nothing above changes.

## Acceptance

1. **Per file, MKV, audio early.** A synthetic MKV (test pattern and a tone, audio muxed 160 ms early, one other
   audio track in step and one not) with a stored `offset` +160 ms reading and a fake sidecar that reads the copy
   `in_sync`: *Shift audio 160 ms later* → the file is replaced, its owner and mode are unchanged, both in-step tracks
   moved 160 ms, the third untouched, every packet hash equal, the tag reads 160, and the stored reading is the
   copy's with the new size and mtime. The banner drops the file without a library run.
2. **MP4, audio late** (−200 ms): the same, with the leading audio packets below zero the only ones missing.
3. **A refused copy:** the fake sidecar reads the copy `offset` +80 ms → the original is byte-identical, there is no
   work file, the block says why, and the button is disabled with FR-6's popover. Touching the file unlocks it.
4. **No double shift:** two presses, a stale page and a second *Shift all* → one job, one shift; the tag reads
   160, not 320.
5. **Seeded:** a file with link count 2 is not shiftable and *Shift all* counts it. A file that becomes linked between
   the start and the swap is left untouched and says *seeded*.
6. **Proof:** a copy with one video packet altered, a dropped audio packet past 0:00, or a moved subtitle fails step
   2 and is not swapped.
7. **Shift all** on a title with five flagged files (three `available`, one seeded, one AVI) queues three jobs, runs
   them one after another, and the header line reads *1 seeded · 1 MKV and MP4 only*.
8. **Undo** on acceptance 1's file: the tag is gone, the audio is back at its original timestamps, every packet
   hash matches the original, and a re-measure is queued. On acceptance 2's file, the message names the dropped
   milliseconds.
9. **Off:** with A/V sync off, no file is `available` and each says FR-1's `off` sentence.
10. **On the household server:** the owner's next flagged title is fixed from its page with one click, and after
    the jobs finish its banner shows no `offset` file without waiting for the library run.

Tests: `AvShiftProofTest` (FR-4 step 2 over packet lists: each pass and fail case above, both signs) and
`AvShiftEligibilityTest` (FR-1's states and sentences, FR-6's `refused`) as pure `linuxX64Test`s. A job test with a
fake shell and a fake sidecar for acceptance 1–5 and 8. The tag read in the check's probe. The route's 409.
`scripts/check-phases.sh`, `scripts/check-deanonymization.sh`, `scripts/check-workfiles.sh`.

## Not in scope

- Shifting newly found files by itself, with nobody pressing anything. Ask the owner again once the one-click route
  has a record.
- A library-wide button on the Dashboard (Q1).
- Drift, and anything that re-encodes.
- Seeded files by any route (phase 314's rule), including a sidecar audio track.
- Ravilo, and any field an installed client reads.
