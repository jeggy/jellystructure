# A file replaced at the same path has its tracks read again, and Re-probe says when the file changed

Task: DEB-8897

> From DEB-8896 (Claude Top, from DEB-8847, 2026-12-17): a film's file was replaced twice **at the same path**.
> jellystructure kept the first probe's tracks: one English audio track, where the file now has six with Danish as
> the default. The hourly size pass (phase 268) caught the first size change, but nothing reads the tracks again.
> `resolvedLanguage` and the metadata-language cascade read those tracks, so the stale probe also feeds the wrong
> language into the metadata. The owner could not fix it from the admin: *Re-probe file* is drawn only when a title
> has no tracks at all.

## Scope

Backend and admin. No Ravilo client calls anything this spec adds. Viewers see the result through payloads that
already exist: the audio strip, and the title and overview in the new language. The wire rule is not touched: the
admin gains one additive route (FR-6), and the two re-probe routes keep their response shape (FR-7).

This builds on phase 268's boot-and-hourly pass (FR-268-3, build note 3) and does not change what 268 promises about
sizes. It **supersedes one line of phase 128**: the re-probe routes no longer write `resolvedLanguage` from the first
audio track. That line wrote a language the metadata was never fetched in (FR-7). It does not change phase 261: the
file checks already treat a size or mtime change as "due now" (FR-261-7).

**What DEB-8896 keeps.** The one-title repair on prod, and why the owner's *Refresh ▾ → Find new & changed* did not
re-read the file, are DEB-8896's. That is a restore of FR-10.2 of `processing-runs-as-nine-features.md`. So is the
question of whether an explicit Re-pull overwrites a hand edit. This spec covers only what no spec promised: noticing
a changed file without being asked, what that change sets off, and the button.

### What is there today (`main` at `270b50d7`)

- **Nothing records which file a probe read.** `MediaItem.tracks` and `Episode.tracks` hold ffprobe's last answer
  with no stamp. `FileIntegrityService.stampOf` (size, mtime, device, inode) exists and the file checks, subtitle
  checks and music caches already key on it. The tracks do not.
- **The hourly pass stats every file and stores only the size.** `MediaStore.refreshFileSizes` runs at boot and then
  hourly (`Main.kt`, ~0.6 s for the whole library on prod, 268's measurement). It writes changed sizes in one
  transaction with one feed bump.
- **A scan re-probes a title only when the title is due.** `computeFreshnessFilter` skips a known title until its
  release-age tier's interval has passed. On prod that is weekly, every 6 months or yearly, so a film replaced in place
  keeps its old tracks for up to a year.
- **Track edits are disk truth.** Every track edit (language, default, forced, reorder) writes the file and then reads
  it back with ffprobe. So the stored tracks are always the file's own, and reading the file again never undoes an
  operator's track edit.
- **The re-probe routes** (`TrackRoutes.kt` `/tracks/reprobe`, `MediaRoutes.kt` episode `/tracks/reprobe`) store the
  tracks, the issue count and `resolvedLanguage = primaryAudioLanguage(...)`, with no TMDB lookup. The scanner's
  `resolvedLanguage` is the language TMDB answered in (constitution, *Language Resolution*). So after a re-probe the
  field can name a language that neither the title nor the overview is in.
- **Hand edits.** `PATCH /api/media/{id}/metadata` records `metadata_edit` with a before-snapshot (`MetaSnap`: title,
  overview, year, original title, director, studio, network, tags, genres). The episode route records
  `episode_meta_edit`, which has no snapshot. Nothing marks a field as hand-edited. Today's protections are whole
  locks only: `lockedArtwork`, `tmdbMatchLocked`, `metadataLanguage` (phase 184), user genres (phase 94) and
  `segments.manuallyConfirmed`.

## Requirements

### FR-1 — A probe remembers the file it read

Every path that stores tracks from a probe also stores the **stamp of the file it probed**: size, mtime and inode,
taken with `stampOf` **before** the probe starts, and the time of the probe (`probedAt`). The paths are the scan, a
sync, *Refresh ▾ → Find new & changed*, both re-probe routes, a track edit's read-back, the 254 and 263 jobs, a
file-fix and this spec's pass.

- The stamp is stored on a film's or music video's `MediaItem`, and on each `Episode`. Episodes that share one file
  (phase 149's 3-in-1) each carry that file's stamp.
- It goes in the item's JSON, so there is no migration.
- Taking the stamp before the probe means that a write landing during the probe leaves a stamp that no longer matches,
  so the next pass reads the file again.

### FR-2 — The hourly pass reads a changed file's tracks again

The phase 268 pass (at boot, then hourly) already stats every file. It now compares each file's stamp with the stored
one. A file whose size, mtime **or inode** differs is probed again in the same pass. Inode catches a copy-and-rename
that keeps the size.

1. **Probes run one at a time**, through the existing ffprobe slot (`ProcessGate`). They are not deferred while a
   viewer plays: a probe reads headers only.
2. **The file must hold still.** After the probe the pass stats the file again. If the stamp moved during the probe,
   nothing is stored for that file and the next pass tries again. An outright ffprobe failure also stores nothing, is
   retried every pass, and is logged once per stamp. A probe that read the file stores what it read, even when that
   is no audio (phase 128's honesty rule), and the track editor's empty state then says why.
3. **One write per pass.** Tracks, issue count, size, stamp and `probedAt` for every re-probed file go into the same
   transaction as the pass's size changes, with at most one feed bump, as `setFileSizes` does today. Each item is
   re-read inside the transaction, so a scan's write in between is not undone.
4. **It is recorded.** Each title gets one `tracks_reprobe` history row with the reason *file changed*, naming the
   audio languages before and after (`eng → dan, eng, eng, nor, fin, swe`). The pass logs one line, for example
   *Tracks: 2 changed file(s) read again*.
5. A file that has vanished is left to the scan, as today.

### FR-3 — Titles from before this have no stamp

On the first pass, a file with no stored stamp takes its current stamp **without a probe** only when it can be shown
that the stored tracks were read after the file last changed. That means the last probe of that file (for a film, the
`scannedAt` that `scanMovie`/`syncMovie` set when they probed) is later than the file's mtime. Where the engineer
cannot show that a timestamp marks a probe of that file, it is probed. Episodes are the likely case:
`syncSeason(probeFiles = false)` writes without probing. The pass logs how many files it adopted, how many it probed,
and how long it took.

### FR-4 — A change in the audio languages is followed through the language cascade

The cascade's input is the **ordered list of the audio tracks' languages**, top-down (constitution, *Language
Resolution* step 3). When a read (FR-2, or Re-probe, FR-7) changes that list for a title:

1. **The title's metadata is fetched again in the language the cascade now picks.** The title runs *Metadata &
   artwork* for itself, exactly as *Refresh ▾ → Metadata & artwork* does (`processing-runs-as-nine-features.md`
   FR-10.2). That means the parts switched on in Settings ▸ Processing, then NFO files and telling Jellyfin as FR-1.2
   orders them. It runs as a background job, never on the pass itself. The one difference is FR-5.
2. **Nothing else sets it off.** A change to the ★ default flag, a subtitle track or a video track does not rerun the
   cascade. The default "never affects the metadata language", as the track editor already explains. Tracks, size and
   stamp are still stored.
3. **An operator's language choice wins.** A title with `metadataLanguage` set (phase 184) keeps it. Only the tracks
   are stored.
4. **No audio left:** `resolvedLanguage` becomes null (phase 128) and no fetch runs.
5. **TMDB metadata switched off** in Settings ▸ Processing: no fetch runs. The `tracks_reprobe` row says the language
   change was not followed, and why.
6. **Series.** The constitution resolves language per episode. A changed episode file reruns *Metadata & artwork* for
   **that episode's season**, which fetches the episode in its own language. When the episodes' majority language
   changes (the series' `tvshow.nfo` language), the series' own metadata is fetched again too. A season that several
   changed files belong to runs once.

### FR-5 — This run keeps what the operator wrote by hand

The fetch that FR-4 starts keeps the current value of every field the operator edited by hand. Everything else takes
the new language.

- **A film or series:** a field counts as hand-edited when any `metadata_edit` row in the title's history changed it.
  To find that, compare the row's before-snapshot with the value after it: the next row's snapshot, or the item as it
  is now for the last row. When the engineer cannot tell, the field is kept.
- **An episode:** `episode_meta_edit` has no snapshot. An episode with any such row keeps both its title and its
  overview.
- **The existing locks still hold:** `lockedArtwork`, `tmdbMatchLocked`, user genres and segment confirmation.
- This applies only to the run this spec starts. What an explicit Re-pull or *Refresh ▾* does with a hand edit is
  unchanged here (see *Non-goals*).

### FR-6 — *Re-probe file* is always there, and says when the file changed

In the track editor, for a film and for every episode file, *Re-probe file* is shown **whether or not the title has
tracks**. Under the file name there is one line:

- *Tracks read 17 Dec, 09:12* while the stored stamp matches the file;
- *The file changed on 17 Dec at 08:24, after its tracks were read on 3 Dec*, in the warning tone, with *Re-probe
  file* as the primary button, while it does not (the stretch before the hourly pass reaches it);
- *Tracks read: not recorded* for a file with no stamp yet (FR-3).

The server decides the line's words and its tone. The admin renders them and derives nothing.
`GET /api/media/{id}/tracks/probe` and `GET /api/media/{id}/episodes/{epFilename}/tracks/probe` answer
`{ line, changed }`, in camelCase like the diagnosis route. They are new and admin-only.

The button stays **live** even when the stamp matches. FR-11 of the processing spec disables a control that "can do
nothing new", but a matching stamp does not prove the content is the same: a tool can rewrite a file in place and
keep its size and mtime. This button is also the escape hatch the incident did not have. Under it, one sentence:
*Reads the file's tracks again. Your track edits are in the file, so none are lost.*

### FR-7 — Re-probe runs the pass's code

Both re-probe routes call the same function as FR-2 for their one file: stamp, probe, store tracks, size, stamp and
`probedAt`, then FR-4. They **stop writing `resolvedLanguage` from the first audio track** (this supersedes phase
128's line). `resolvedLanguage` is changed only by the fetch FR-4 starts, or set to null by FR-4.4. The response is
still the track list, so the editor's existing handler keeps working. The editor then fetches the FR-6 line again.

### FR-8 — Tests

`linuxX64Test`:

- A changed size, mtime or inode each trigger a re-probe; an unchanged stamp does not.
- A stamp that moves during the probe stores nothing.
- A failed probe stores nothing and is retried.
- Ten re-probed files are one transaction with one feed bump.
- FR-3's adopt-or-probe rule.
- FR-4:
  - a changed audio order starts the fetch;
  - a default-flag-only change does not;
  - `metadataLanguage` set: no fetch;
  - no audio: null and no fetch;
  - TMDB off: no fetch, with the reason in the history row;
  - an episode starts its season;
  - a majority change starts the series.
- FR-5:
  - a hand-edited title is kept while the overview changes;
  - two edits in a row mark the union of their fields;
  - an episode with an `episode_meta_edit` keeps both fields.
- FR-6's three lines.
- FR-7's routes leave `resolvedLanguage` alone when the audio list did not change.

## Acceptance

1. A film's file is replaced at the same path with a copy that has a different audio set. Within the hour, without
   anyone pressing anything, the title's AUDIO strip in the admin and in Ravilo lists the new tracks. The size is the
   new file's, and one `tracks_reprobe` row names the languages before and after.
2. The same with a replacement of **equal size** written as copy-then-rename. The inode differs, and it is caught.
3. The new file's first audio track is a different language and the title has no `metadataLanguage`. The title and
   overview are fetched again in that language, the NFO is rewritten and Jellyfin is told. A title edited by hand
   beforehand keeps that title, and only the fields not edited change.
4. A replacement that changes only which track is ★ default updates the tracks and fetches no metadata.
5. In the minutes between a replacement and the pass, the track editor of a title that **has** tracks shows *The file
   changed on …* and *Re-probe file*. Pressing it gives acceptance 1's result at once.
6. A file still being written when the pass reaches it is not stored half-read, and is read on a later pass.
7. One episode file of a series is replaced. That episode's tracks and its own metadata follow, its season's
   *Metadata & artwork* runs once, and the series' metadata changes only if the majority language did.
8. On prod, the first pass after the release logs its adopted, probed and duration counts. The film from DEB-8847
   needs no hand repair if DEB-8896 has not already done one.

## Non-goals

- **Making an explicit Re-pull or *Refresh ▾ → Metadata & artwork* keep hand edits.** DEB-8896 checks whether
  `syncMovie` overwrites them and files that as its own row if it does. FR-5's rule is written so that a fix there can
  reuse it.
- **A replacement at a new path.** The scan's discovery finds that, as it does today.
- **The file checks** (254, 255, sound in step). They already re-run on a size or mtime change (FR-261-7).
- **A filesystem watcher.** The hourly pass is the detector; the button covers the hour.
- **Any Ravilo change.**

## Code anchors (`main` at `270b50d7`)

- The pass: `MediaStore.refreshFileSizes` and `setFileSizes` (`media/MediaStore.kt` ~`:366`, `:382`); its loop in
  `Main.kt` ~`:696`.
- The stamp: `FileIntegrityService.stampOf` / `FileStamp` (`media/FileIntegrityService.kt` `:51`, `:466`).
- Places that store a probe: `Scanner.kt` (`scanMovie` `:374`, `syncMovie` `:986`, `syncSeriesEpisodes` `:1061`,
  `syncSeason` `:1276`); `TrackRoutes.kt` (re-probe `:214`, default/forced/language read-backs `:287`, `:339`,
  `:404`, bulk reorder `:638`); the episode routes in `MediaRoutes.kt` (re-probe `:1187`); the reorder, 254, 263 and
  file-fix jobs in `MediaJobQueue.kt`.
- The fetch FR-4 runs: `TitleRefresh` (the *Refresh ▾* single-title runner, FR-10.2).
- Hand edits: `MediaRoutes.kt` `metadata_edit` (`:1547`, `MetaSnap`) and `episode_meta_edit` (`:1465`).
- The editor: `TrackEditor.kt` (`buildUnifiedTrackEditorShell` `:190`, the empty-state button `:365`, the `reprobe`
  handler `:741`).

## Build order

One piece for Sjúrður: FR-1 to FR-8 together, because the stamp, the pass, the button and the cascade share one
function. No design round is needed: the line and the button reuse the editor's existing `tiny muted` / note and
`btn sm` classes. Land it after DEB-8896's fix, which touches the same `syncMovie` / re-probe path.

## Amendment 2026-12-17 — FR-5 does not keep tags (DEB-8901)

FR-5 named tags among the hand-edited fields its run keeps. That contradicts constitution rule 6: non-JS tags are
sourced externally on every path, and *Re-pull from TMDB* sets TMDB keywords plus the existing JS tags. The run FR-4
starts is that re-pull. So **tags are not a kept field**: they follow rule 6, and JS tags survive as they always have.
The other eight fields are unchanged. Drop `HandField.TAGS` from the kept set, or have `KeepEdits.apply` skip it. The
FR-8 test *"a hand-edited title is kept while the overview changes"* stands; add one that a hand-added non-JS tag goes
on the run.

`a-hand-edit-survives-every-refresh.md` (DEB-8901) widens FR-5 to every refresh path, through the same helper. It also
makes a new `metadata_edit` row name the fields it changed, and lets a revert hand them back to the source. Nothing in
this spec waits for that.
