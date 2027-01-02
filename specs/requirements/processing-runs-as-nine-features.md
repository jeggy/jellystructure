# Processing runs as nine features, each with its own switch and interval

Task: DEB-1664

> Owner, 2026-10-17 (DEB-1664): *"I'm thinking we should try to do a full re-think of how all of this work
> (configuration and overview wise), we still want all the same functionality and types of scanning etc. But we
> also want it as simple to configure and maintain, but also as powerful as possible at the same time. […] I'm
> open for removing the whole pipeline schedule configurator, so everything that's available will just run
> automatically. And configurations about interval for specific things can still be configured, but not as part
> of the pipeline it self, but rather just it's own setting. I still want to be able to trigger a manual scan,
> and possibility to choose what it will include."*

## Scope

Admin and backend. No Ravilo client calls any route this spec changes, so the wire rule does not bind them. It
**replaces** the configurable scan pipeline (`[[scan.pipeline]]`, the Settings ▸ Libraries ▸ Scanning pipeline
card and its *Add step* palette) with nine fixed features. The engine underneath (`runPipeline`, the step
functions, the four job lanes, the per-title `item_step_run` record) stays.

The investigation, with every trigger, step, lane and per-title button as it was, is the
[investigation document on DEB-1664](/DEB/issues/DEB-1664#document-investigation). The pictures are round 9,
revision 1 (`51206b00`, `design/incoming/2026-10-22-processing-features/`, 34 PNGs on DEB-1675). This spec is
written from them; where a picture and this file disagree, this file wins and the picture is a defect.

### Owner decisions

On DEB-1664's first card (2026-10-17):
1. **Features, not steps.** The order lives in code. Each feature has its own on/off and interval, and
   everything that is on runs by itself. No nightly window.
2. **One manual Scan dialog, grouped by feature, with every part tickable for one run.**

On the second card (2026-10-23), from round 9's pictures:
3. **Settings ▸ Processing is its own tab.**
4. **The Scan dialog has two panes:** the features on the left, the chosen feature's parts on the right; a
   drill-in at phone width.
5. **Activity has three tabs: Now · Schedule · History.**
6. **No per-library switches.** One set of switches for every library.

On DEB-1076 (2026-10-18), carried in as FR-317-41: a control that cannot do anything new is **shown, disabled,
with its reason**, never hidden and never live-but-useless. This spec applies it everywhere (FR-11).

### Estate facts (Munin, DEB-1677, 2026-10-17)

- Nothing on the estate calls `/api/scan`, `/api/pipeline/*` or `/api/jobs` automatically. The only automated
  inbound processing traffic is the Bazarr post-processing hook (`POST /api/webhooks/bazarr`) and the Jellyfin
  Webhook plugin (`POST /api/webhooks/jellyfin`, films, episodes and series). **Both keep working unchanged.**
- Prod runs `scan_schedule = "30 */1 * * *"` with `recheck_unchanged = true` on `scan_files` (weekly / 6 months /
  yearly). Of 200 runs, 169 were webhook ingests, 31 scheduled, 0 manual.
- The demo stack documents `POST /api/scan?full=true` as a hand command; it keeps working (FR-9).

## The nine features

The order and the dependencies between steps are fixed in code (FR-1). These names are the product's names,
and they are the only names on any screen (FR-13). Step ids appear in this file so the engineer can map them;
they never appear in the admin.

| # | Feature | Parts (today's step ids) | Kind | Its settings |
|---|---|---|---|---|
| 1 | **Find new & changed** | none; it is `scan_files`, plus everything a library run does that is not a step today: the Jellyfin id comparison, the retry list, Sonarr's airing check, the remux-leftover sweep and MKV header health | inline; always on | how often to look (FR-3); re-check unchanged titles by release age (this year / 1–5 y / older) |
| 2 | **Metadata & artwork** | TMDB metadata `pull_tmdb` · Artwork `fetch_artwork` · IMDb ratings `sync_imdb_ratings` · NFO files `write_nfo` · Drift check `detect_drift` · Rescan in Radarr/Sonarr `rescan_arr`; plus `sync_jellyfin`, which is **not a part** (FR-1.3) | inline | which titles (missing only / all); overwrite other tools' NFO fields; download missing artwork; re-assert drift automatically; the *arr rescan switch stays on the *arr cards, shown here as a link |
| 3 | **Intro & credits** | one part, `detect_segments` | queues work | on/off; which titles (missing only / all); *Cross-episode intro fingerprinting*; *Trust TMDB stinger tags*; *Extra chapter-title keywords (credits)*, added to the built-in list |
| 4 | **File health** | Read files end to end `verify_files` · Track lengths `check_track_lengths` · Sound in step with the picture `check_av_sync` | queues work | each part on/off; the first two with re-checks by release age; sound in step once per file, and only while its measuring service is configured |
| 5 | **Subtitles** | Pre-warm `prewarm_subtitles` · Check fit `check_subtitles`; plus the Bazarr hook, poll and steering | queues work | each part on/off; *When a subtitle does not fit*: *Fix it* · *Ask me first* · *Only report* (moves here from the Bazarr card) |
| 6 | **Recommendations & suggestions** | Recommendations `build_recommendations` · Suggestions `build_suggestions` | inline, whole library | each part daily or weekly; suggestions only while Seerr is connected; the AI follow-ups stay on the AI tab |
| 7 | **Music** | Read the music library `scan_music` · Match on the music database `match_musicbrainz` · Songs held twice `compare_songs` · Covers & pictures `fetch_music_artwork` · Lyrics `fetch_lyrics` · Album/artist NFO files `write_music_nfo` · Write tags `write_tags` | inline, whole library | the existing provider switches; shown, and explained, when no music library is mapped |
| 8 | **Audiobooks** | one part, `scan_audiobooks` | inline, whole library | none; shown, and explained, when no audiobook library is mapped |
| 9 | **Make files play directly** | one part: the file-fix kinds (*Stereo for everything*, *Surround for lossless-only audio*, *Dolby Vision the TVs play*) and their one-minute tick | queues work | each kind on/off; apply automatically to new files (moves here from the Libraries tab) |

`wait` is removed. `notify` folds into Notifications ▸ *Scan finished* (FR-14).

## Requirements

### FR-1 — Nine features, fixed in code

1. The nine features and their parts are a fixed list in the backend, the single source for every surface:
   Settings, the Scan dialog, Activity, a title's Refresh ▾ and its Checks card. The admin renders that list from
   the server and never keeps a copy of it (FR-12).
2. **The order is a dependency graph in code, not a setting.** Only these orderings matter, and the engine keeps
   them:
   - Find new & changed runs first;
   - TMDB metadata before Artwork, NFO files and Recommendations;
   - NFO files before telling Jellyfin;
   - Pre-warm before Check fit;
   - Read the music library before Match on the music database, which comes before Covers & pictures, Lyrics,
     Album/artist NFO files and Write tags.

   Everything else is independent. The order the old configurator allowed is gone, including the ordering in
   which Rescan in Radarr/Sonarr ran before NFO files: it now always runs after them.
3. **Telling Jellyfin is not a part and cannot be switched off.** The constitution: *"After completing metadata
   or file modifications, the system calls Jellyfin's REST API to trigger a refresh — the user never has to do
   this manually."* `sync_jellyfin` runs whenever NFO files wrote anything, exactly as it does today for the
   titles whose NFO changed.
4. **A part that depends on a switch elsewhere** (Write tags needs tag writing on; Suggestions needs Seerr; Lyrics
   needs its provider; Sound in step needs its measuring service) is part of the list whatever that switch says,
   and carries a reason while it cannot run (FR-11). It is never silently dropped from the list, so *n of m*
   counts stay honest.

### FR-2 — The configuration, and how today's is carried over

1. A new `[processing]` section holds, per feature: `enabled`, its interval (FR-3), the on/off of each part,
   and the feature's options from the table above. Find new & changed has no `enabled` key.
2. Options that already live elsewhere **keep their keys and their meaning**, and `[processing]` does not
   duplicate them; the Processing tab reads and writes them where they are:
   - `[scan] defer_while_playing`; `behavior.overwrite_nfo`; `behavior.fetch_images`;
   - `musicbrainz.enabled`, `music.fetch_lyrics`, `music.write_tags`; `[avsync] enabled`;
   - `[subtitle_check] action` (`fix` / `ask` / `report`);
   - the file-fix kinds' *enabled* and *apply automatically to new files*, which are database rows
     (`file_fix_setting`, `POST /api/file-fix/{kind}/setting`), not TOML.
3. **Carry-over, once, at load.** When `[processing]` is absent, it is derived from the saved `[[scan.pipeline]]`
   and `scan_schedule`:
   - a feature is on when any of its parts is an enabled step; a part is on when its step is enabled;
   - a part's per-step options (scope, overwrite, re-check by release age and the three intervals) carry over
     unchanged;
   - Intro & credits' options are carried from the `detect_segments` step even when it is disabled, because
     the code reads them from there today whether the step is on or not (`detect_fingerprint`,
     `trust_stinger_tags`, `chapter_keywords`);
   - recommendations' and suggestions' `rebuild_every`, drift's `auto_reassert`, and the release-age tiers of
     `scan_files`, `verify_files` and `check_track_lengths` carry over as they are;
   - root `scan_schedule` becomes Find new & changed's interval (FR-3.2); when it is blank and the legacy
     `behavior.scan_interval_hours` is above 0, that becomes *every N hours*;
   - the seed markers (`*_seeded`) are not carried; there is nothing left to seed;
   - **with no saved pipeline, the fresh-install defaults of FR-2.6 apply**, not the engine's built-in step list
     (which leaves NFO files and telling Jellyfin out) and not the admin's old three-step default. That closes
     the investigation's defect 4. Prod has a saved pipeline, so prod is not affected by this branch.

   The derived section is written back on the next save. A carry-over that meets a step id it does not know
   logs it once and drops it.
4. **Rollback safety, one release.** For one release after this ships, every save also writes a
   `[[scan.pipeline]]` derived from `[processing]`, so a rolled-back image still finds a pipeline that does what
   the features said. A release later the block is no longer written. This is the wire rule's "add, deprecate,
   remove a release later", applied to the config file.
5. `PUT /api/config` keeps replacing the whole config. Phase 274's seed-marker bug is the reason the carry-over
   runs on load, on the server, and never in the admin. **Every `[processing]` key round-trips through the
   admin's config model.** Today `auto_reassert` is missing from it, so every Settings save turns *re-assert
   drift automatically* off; that ends here.
6. **Fresh-install defaults:** every feature and part on, except Intro & credits (off, as today) and the parts
   whose own switch is off by default (FR-1.4). Find new & changed every hour; Metadata & artwork re-checks
   unchanged titles weekly / monthly / every 6 months by release age; File health keeps FR-261-6's
   (5 y / 5 y / 5 y to read files, 1 y / 2 y / 5 y for track lengths, sound in step once per file); Check fit
   weekly; Recommendations & suggestions weekly; Music and Audiobooks daily.

### FR-3 — When things run

1. **A new or changed title gets every enabled feature at once.** That is the single-title run today's webhook
   ingest already does (FR-145-7 decides what it tells Jellyfin), now driven by the feature switches instead of
   the pipeline list. A title found new or changed by a scheduled or manual look gets the same.
2. **Find new & changed runs on its own interval.** The picker offers *every N hours*, *daily at*, *weekly on*,
   and *Custom* (the cron of phase 166, still validated before it can be saved). A saved cron that matches a
   preset shows as that preset; anything else shows as Custom with the expression. A fire is still dropped when
   a run is already going.
3. **Every other feature is re-checked when its own interval says so**, independently of Find new & changed:
   - Metadata & artwork: unchanged titles by release age (the three intervals `scan_files` carries today);
   - Intro & credits, File health, Subtitles: each part's existing *due* rule (FR-261-7) decides what to queue;
     the pass that queues runs with every Find new & changed;
   - Recommendations & suggestions: daily or weekly;
   - Music and Audiobooks: their own interval;
   - Make files play directly: its one-minute tick.

   A feature that is off neither runs nor queues anything, and its waiting work is left alone (Empty is the
   operator's choice, FR-8).
4. **Waiting while someone is watching is unchanged.** One household switch (FR-262-1), read live. Scans wait
   whoever started them (FR-213-6). Work queued from a title's own Refresh ▾ or ↻ never waits. *Run anyway* on
   Activity stays the override (FR-178-4).

### FR-4 — Settings ▸ Processing

1. A tab of its own, right after Libraries in the Settings tab list (today: Connections, Libraries, Metadata,
   Downloads, Notifications, AI, Advanced). The tab row in the pictures is stand-in (`set-desktop`).
2. At the top, one card for *Wait while someone is watching*: the `defer_while_playing` switch, moved here from
   where it is today.
   While it holds, the card says which TV is playing.
3. Then the nine features, one row each: the switch, the name, the interval in words, the last-ran line and
   one state chip. A row expands to its parts and options (`set-interval`).
   - Find new & changed's switch is shown on and disabled, with its reason (FR-11).
   - A feature that cannot run because a library is not mapped is shown greyed with one sentence saying what
     to do (`set-firstrun`).
   - "Last ran" appears once per row, in the line, not repeated in the chip.
4. Under the list, one line: there is no order to arrange.
5. **Libraries ▸ Scanning loses the pipeline card, the *Add step* palette and the cron card**, and the Libraries
   tab loses the *Make files play directly* card, whose switches move into feature 9's row. The Bazarr card
   loses *When a subtitle does not fit*, which moves into Subtitles. The library cards' *Scan* button stays and
   opens the dialog scoped to that library (FR-5.6).

### FR-5 — The Scan dialog

1. **Every door opens it:** ▶ *Scan library* and its full face on Dashboard and Library; the command palette's
   *Start full scan*; *Scan now* in the Music and Audiobooks empty states; a library card's *Scan*; and
   Dashboard's *Start new scan* banner. The last two skip the dialog today, against FR-265-2/3; that ends.
2. **Two panes** (`dlg-desktop`). On the left, the nine features, each with its own tick and, on a second line,
   *n of m* or *one tick*, plus *queues work* when every part of it queues work. On the right, the chosen
   feature's parts, each with its own tick.
3. **Find new & changed** is ticked, disabled and labelled *always*.
4. **At the top, one switch: *Re-check everything, not only what's due.*** Off is the normal scan. On lifts the
   due rule for every ticked part for this run only. It replaces the *(full rescan)* split-button face, which
   now opens the dialog with the switch on (`dlg-rescan`).
5. **A feature or part that cannot run is shown disabled with its reason**, in both panes when it is selected
   (`dlg-off`, `dlg-music`): *Off in Settings*, with a link to its row; or the dependent switch's reason, as
   Write tags while tag writing is off. It cannot be ticked for one run either.
6. **Scoped to one library** when opened from that library's card. The title says so, and the features that do
   not apply to that library are listed and explained, not hidden (`dlg-scoped`).
7. **What you untick is remembered, once, for every page** (FR-265-7), per part, and always shown, never
   applied silently.
8. A note under the panes says what *queues work* means: the part is not finished when the scan ends; the
   reading happens afterwards and shows on Activity.
9. **At 412 px it is a drill-in:** the feature list, with a chevron on every feature that has parts; tap one for
   its parts and a back control (`dlg-phone`, `dlg-phone-parts`, `dlg-phone-partly`).
10. *Start scan* starts it and closes the dialog. The toast names what was skipped (*Scan started · skipped
    Intro & credits*); a finished scan's toast says what it queued and links Activity (`toast`). *Cancel* starts
    nothing, and the dialog does not say so in words.

### FR-6 — What a manual scan does

1. It runs Find new & changed over the chosen libraries (all, or the one it was scoped to), then every ticked
   part, in the FR-1.2 order, over the titles that are due, or over every title when *Re-check everything* is on.
2. Ticked queue-only parts queue what is due; the scan does not wait for them.
3. Whole-library parts (recommendations, suggestions, music, audiobooks) run when ticked, whatever their own
   interval says, as a manual run does today (FR-272-7).
4. The run carries its trigger, scope and the parts it skipped, as today's run descriptor does (FR-135-4), and
   History shows them.

### FR-7 — Activity ▸ Now

1. **Three tabs: Now · Schedule · History.** *Now* opens by default (`act-now`).
2. **The run card**: what started it, how long ago, whether it is running, and one line per feature it ran, each
   saying what it did or what it **queued**. *Cancel run* cancels the run; queued work stays queued.
3. **The *Queued work* card lists only the four features that queue work:** Intro & credits, File health,
   Subtitles and Make files play directly. Each line says what is being read now, how many wait, and whether the
   feature is holding for a TV, with *Run now* and *Empty*. It never says a feature has "a lane": **the backend
   keeps its four lanes** (media edits; file checks and intro/credits; subtitle pre-warm; sound in step), the
   one-worker-per-lane rule and the shared pool (FR-213-1) are unchanged, and nothing here changes concurrency or
   disk load. Activity only labels work by feature.
4. **Offline** (`act-offline`): when the socket drops, every value says it is as old as the last push and every
   control is disabled with that reason.
5. The Pacing and AI cards stay as they are.

### FR-8 — Activity ▸ Schedule and History

1. **Schedule** is one row per feature: every · last ran · next · waiting · *Run now* · *Empty*
   (`act-sched`). It is the only place the inline features (Metadata & artwork, Recommendations & suggestions,
   Music, Audiobooks) have *Run now*.
2. **Run now** on a feature runs that feature now, over what is due. On a feature that is off it is disabled
   with *Off in Settings — nothing would run* (FR-11).
3. **Empty** on a feature removes only that feature's waiting jobs, and never what runs (FR-260-1…5): one
   confirmation, no undo, one History entry. Today emptying is by lane (`POST /api/jobs/empty {queues}`), and the
   file-checks lane carries intro detection, waveforms, read-files, track lengths and check-fit together, so
   emptying becomes **by job type**: File health's types, Intro & credits' types (with waveforms), and so on.
   Emptying one feature leaves the others' jobs in place.
4. **History** lists past runs with their trigger, scope, skipped parts and outcome, and opens the log
   (`act-hist`).

### FR-9 — Routes

1. The admin's reads and writes for this spec go through one new route family, `/api/processing/…`: the
   feature list with each feature's state and schedule; save; run (a scan, with libraries, ticked parts and the
   re-check switch); run one feature now; empty one feature; refresh one title for one feature.
2. **The old routes keep working for one release**, mapped onto the features: `POST /api/scan` (with `?full=`,
   `?library=` and the `skipSteps` body), `POST /api/scan/resume`, `POST /api/pipeline/run` and
   `GET /api/pipeline/plan`. Old step ids in `skipSteps` map to their parts; an unknown id is ignored. They are
   deprecated, and removed a release later. Nothing on the estate calls them (DEB-1677); the demo stack's hand
   command keeps working until then.
3. The two webhooks (`/api/webhooks/jellyfin`, `/api/webhooks/bazarr`) are unchanged, and so are
   `POST /api/scan/cancel`, `POST /api/scan/stop-step`, `POST /api/pipeline/{jobId}/run-anyway` (*Run anyway*),
   `GET /api/scan/status`, and the per-job `POST /api/jobs/{id}/cancel` and `/retry`.

### FR-10 — A title: Refresh ▾ and the Checks card

1. **Refresh ▾** in the title's header lists the features that apply to that title (`title-series-menu`):
   Find new & changed, Metadata & artwork, Intro & credits (series), File health, Subtitles and Make files play
   directly. Recommendations, Music and Audiobooks are not there; one line under the menu says why. A series
   chooses the whole series or one season.
2. **Each item runs the same code as the automatic run**: a single-title run of that feature's parts. The
   per-title buttons that today have their own implementations (Re-pull, Save → disk, Sync Jellyfin, IMDb
   re-sync, trailer re-fetch, season sync and the Checks card's ↻ for Scan files and TMDB) call the step
   functions instead, so their side effects are the automatic run's. Where today's side effects differ, the
   automatic run's win, and *Save → disk* stops refreshing Jellyfin (its menu has always said it does not).
3. A Refresh ▾ item covering several parts, of which some can do nothing new (Sound in step on a file already
   measured), stays live, runs the others, and says what it skips (*Runs two of its three checks*).
4. **The Checks card lists the same features**, one row each, with sub-rows for File health's three parts: a
   chip, *last ran*, *next due* and ↻ (`title-film`, `title-series`). It lists only what applies to the title
   (FR-303).
5. **A ↻ updates its own row**, from the server's push, when the run it started finishes. The investigation found
   five rows that never moved after their own ↻ (TMDB, Artwork, NFO, Jellyfin, IMDb): their per-title runs now go
   through the step functions, which write `item_step_run` as the automatic run does.
6. Sound in step's *can't tell* row and its disabled ↻ with the two fixed sentences are FR-317-41, unchanged.
7. The header badge *plays directly* describes the file, not a feature, and stays.

### FR-11 — A control that cannot act is shown, disabled, with its reason

Everywhere in this spec, a control that can do nothing new is visible, disabled, and gives its reason in one
sentence on hover, focus **and** tap. It is never hidden and never live but useless. The cases this spec draws:

- Find new & changed's switch (always on);
- *Run now* on a feature that is off;
- a dialog feature or part that is off in Settings, or whose dependent switch is off (FR-1.4);
- every control on Activity while the socket is down;
- a Checks-card ↻ with nothing new to do (FR-317-41).

**At phone width (≤ 640 px) the reason opens as a line directly under its row**, not as a popover over it: at
412 px a popover beside the ↻ has nowhere to go and covers the very sentence and values it explains (found in
the CSS promotion's both-theme renders, DEB-2193). On wider screens it is a popover beside the control, as drawn.

### FR-12 — Server-pushed state only

1. Every value on these four surfaces comes from the server: names, the *n of m* counts, states, *last ran*,
   *next*, *waiting*, and every reason sentence. The admin composes none of them and draws no summary that
   would be arithmetic over a list.
2. **Activity stops polling.** Today it polls `GET /api/jobs` every 2 s while visible and every 10 s otherwise,
   and no admin code reads the `media_job` event. It renders pushed events instead, as the constitution requires
   (*"push status updates from backend to frontend; no HTTP polling"*). Per-file check rows are never broadcast
   today, and broadcasting thousands of them is not the fix: the server pushes **one per-feature summary** (what
   is running, how many wait, holding or not) whenever it changes, at most once a second per feature. A first
   `GET` seeds the page, and a reconnect re-seeds it.

### FR-13 — Names and copy

1. The product's names for features and parts, as in the table, everywhere. No step id, phase number, FR id or
   route on any screen.
2. **Sound in step with the picture**, shortened to *sound in step* only where a column forces it. The service
   that measures it is *the measuring service*, never *the sidecar*. The metadata *stale* reason says *the NFO
   files*.
3. No screen says a feature has its own lane, or that a cancelled scan "left nothing half-written".
4. The Settings card's line under *Wait while someone is watching* says what is true (FR-3.4): *Scans wait while
   a TV is playing. A title you refresh yourself never waits.* Round 9's *"Work that you start yourself never
   waits"* is wrong for a manual scan and is not used.
5. The admin stays English only.

### FR-14 — What goes

1. The pipeline configurator: the card, the palette, `[[scan.pipeline]]` as something a person edits, and its
   TOML preview.
2. The `wait` step, with no replacement.
3. The `notify` step and its `pipeline_complete` webhook. Notifications ▸ *Scan finished*
   (`behavior.notify_on_scan_done`, the `scan_complete` webhook) is the one place for it; today a run with both
   sends two webhooks. A saved pipeline whose `notify` was on turns *Scan finished* on during the carry-over
   (FR-2.3).
4. The old dialog's copy: phase numbers, `POST /Items/{id}/Refresh`, the raw `write_tags`, and *"by far the
   slowest step (hours)"* on intro detection, untrue since August.
5. The Jobs & workers view, replaced by Activity's three tabs.

## Acceptance

1. With a prod-shaped `config.toml` (every step enabled, `recheck_unchanged` on, hourly cron), the carry-over
   yields nine features all on, the same per-part options and an hourly Find new & changed, and an hourly run
   does the same work as before. A unit test over the carry-over, plus one with no saved pipeline (the built-in
   default, not three steps).
2. A rolled-back image started on a config the new one saved finds a working pipeline (FR-2.4).
3. The two webhooks behave exactly as before; a webhook title gets every enabled feature at once.
4. The Scan dialog, opened from every door in FR-5.1, unticking one part and starting, runs everything else and
   names the skip in the toast and in History.
5. A title's Refresh ▾ ▸ Metadata & artwork produces the same NFO, artwork and Jellyfin refresh as the automatic
   run for that title, and its Checks-card row moves.
6. *Empty* on File health leaves Intro & credits' waiting jobs in place.
7. Activity draws from pushed events with no periodic `GET` in the network log.
8. Every surface at 412 px holds, as in the pictures, in both themes.

## Not in this spec

- Per-library feature switches (owner, 2026-10-23: one set for every library).
- A nightly heavy-work window (owner, 2026-10-17).
- Any change to what a check measures, or to the four lanes' concurrency.
- The AI tab, the Pacing card and Notifications beyond FR-14.3.
- Ravilo clients.

## Supersedes and amends

Each of these gets a dated amendment, 2026-10-23, pointing here: 135 (FR-135-3's pipeline chips become the run
card), 154 (FR-PIPE1-1…8: the per-step dialog becomes the two-pane dialog), 164 (`detect_segments` is a feature,
not a configured step), 166 (the cron moves to Find new & changed, FR-3.2), 175 (the engine takes features, not a
step list), 213 (FR-213-1's lanes stay, labelled by feature), 261 (FR-261-4's steps become File health's parts;
the Checks card is FR-10), 262 (FR-262-3a: the switch moves to Settings ▸ Processing), 265 (FR-265-1…8: the dialog
is FR-5) and 303 (the Checks card lists features).

Amended 2026-10-25 (DEB-2470): Phase 175 §6's `POST /api/scan/resume` row (`fullRun = true`, *"resume already means
finish the full run"*) is superseded by FR-15 below, and 175 carries a dated amendment pointing here.

## Amendment 2026-10-24 — what slice 1 fixed where this file was silent (DEB-2194)

- **The keys.** `[processing.find]` `schedule` (a cron; blank = no automatic look); `[processing.metadata]` (`enabled`, `tmdb`, `tmdb_scope`,
  `artwork`, `artwork_scope`, `imdb`, `nfo`, `nfo_overwrite`, `drift`, `auto_reassert`, `rescan_arr`, and `[processing.metadata.tiers]` —
  `recheck_unchanged`, `this_year`, `one_to_five_years`, `older`); `[processing.segments]`; `[processing.health]` (`verify`, `lengths`, `av_sync`,
  each with `*_tiers`); `[processing.subtitles]` (`prewarm`, `check_fit`, `check_fit_tiers`); `[processing.suggestions]` (`recommendations`,
  `suggestions`, each with `*_every`); `[processing.music]` (`interval` = `hourly` | `daily` | `weekly`, one switch per part, three scopes);
  `[processing.audiobooks]` (`enabled`, `interval`). The release-age tiers that `scan_files` carries today live under Metadata & artwork (FR-3.3),
  and the derived `scan_files` step reads them from there. Make files play directly has no key: its switches are the database rows (FR-2.2).
- **Part ids on the wire are the step ids** (`GET /api/processing`, `skipSteps`). They never reach a screen (FR-13.1). `sync_jellyfin` is not a part, so a
  `skipSteps` that names it is ignored, as `wait`, `notify` and unknown ids are.
- **Music and Audiobooks carry over as `hourly`.** The pipeline ran their steps with every run, so an hourly Find keeps doing exactly that; a fresh install
  gets `daily` (FR-2.6). A schedule the install had is kept as it is, including a blank one (manual only): only a new install starts on every hour.
- **Whole-library features run on their own interval.** A scheduled or start-up run takes Music and Audiobooks only when their interval has passed
  (measured from the start of the run they last ran in); a feature tick in the scheduler runs them alone — no discovery, no *Scan finished* — when they are
  due and Find new & changed is more than 15 minutes from its next look. Recommendations and suggestions keep their own "not due" rule and now run
  even when a look found nothing to examine.
- **`PUT /api/config`.** Until the Processing tab exists the Settings pipeline card still edits the derived `[[scan.pipeline]]` and `scan_schedule` and
  sends `[processing]` back untouched. When only those moved, they win and `[processing]` is derived from them; when `[processing]` moved, it wins and they
  are derived from it. Find new & changed's schedule is what is validated (phase 166), whichever side carried it.
- **`GET /api/processing`** answers every feature with `enabled`, `locked`, `canRun`, `state`, `reason`, `interval`, `lastRan`, `next`, `waiting`, their
  epoch-second twins, and its parts with `on`, `canRun` and `reason`; every sentence is built on the server.

## Amendment 2026-10-24 — what slice 2 fixed where this file was silent (DEB-2195)

- **Who is playing.** FR-4.2 needs the name of the playing device, and `GET /api/processing` carried only a boolean. It now also carries
  `holdingText` — one sentence built on the server (FR-12.1), present only while *Wait while someone is watching* is on and a device is
  playing. This is an added field; nothing was removed or retyped.
- **Find new & changed's picker.** Four modes: *Every N hours* (hours and the minute past the hour, so a saved `30 */1 * * *` keeps its
  :30), *Daily at*, *Weekly on* (any weekday; the server now names every weekday, not only Sunday) and *Custom* (the cron, validated live
  by phase 166's route and holding Save while invalid). A blank cron is *Custom* with nothing in it, which the field says means *look only when
  you scan*.
- **Make files play directly's switch.** The row's own switch is shown, disabled, with its reason (*Each repair has its own switch inside*),
  because the feature has no key of its own (FR-2.2); the kinds' switches, counts, *Show the list* and *Apply* are the row's body, unchanged.
  They still act at once.
- **When a subtitle does not fit** is `[subtitle_check] action` and keeps its own route: choosing it saves at once, not with the page's Save.
  The Bazarr card keeps the daily download budget and the address Bazarr reaches us at, and says where the choice went. With Bazarr not
  connected the choice is shown disabled with that reason (FR-11).
- **What the tab edits.** `[processing]` only. The options FR-2.2 says live elsewhere (`behavior.overwrite_nfo`, `behavior.fetch_images`,
  the music provider switches) stay on the tabs that own them; the tab shows a part's reason while one of them keeps it from running. The page
  sends `scan.pipeline` and `scan_schedule` back exactly as the server last gave them, so a save that did not touch them does not look to the
  server like a change to them (FR-2.5).
- **What cannot be proved in CI.** How the tab looks at 412 px in both themes against `set-desktop`, `set-interval`, `set-off`, `set-firstrun`,
  `set-loading`, `set-light` and `set-phone`: Playwright proves there is no horizontal overflow and that every control acts; the likeness to
  the pictures is on the QA task.

## Amendment 2026-10-25 — what slice 3 fixed where this file was silent (DEB-2196)

- **Routes (FR-9.1).** `GET /api/processing/scan?library=` answers the dialog: every sentence, the features with their parts and each one's
  reason, with the *queues work* marker and the counts the *Re-check everything* note names. `POST /api/processing/scan` starts the run, body
  `{library, skip, recheckAll}`, and answers `202 {status, jobId, library, skipped, skippedText}`; `409` while a scan is running (a scan
  merely waiting for a TV is preempted, as `POST /api/scan` does, FR-178-2); `404` for a library that is not mapped. `skip` names part ids
  (the step ids of the earlier amendment) or a feature id; an id that is no part, no feature, or is Find new & changed is ignored. A part that
  could not have run anyway (off in Settings, behind a dependent switch, or not in the scoped library) is never *skipped*: the toast, the run
  descriptor and `skipped` name only what was unticked and could have run. `recheckAll` is the run's existing `full`.
- **One tick.** A feature with no more than one part (Intro & credits, Audiobooks, Make files play directly) has nothing to drill into: its row
  is the one tick, the right pane says so, and a phone row carries no chevron (as drawn). Its remembered id is the part's, or `direct_play`.
- **What *Make files play directly* does in a scan (FR-6.2).** It has no engine step, only the one-minute tick. Ticked, the run does what the
  tick does, at once: it queues the next planned repair (one at a time, inside the 24 h read cap) and the queue holds it while a TV plays.
  `POST /api/scan` never did this and still does not.
- **A scoped scan (FR-5.6).** A video library runs Find new & changed, Metadata & artwork, Intro & credits, File health, Subtitles and Make files
  play directly; Recommendations & suggestions, Music and Audiobooks are listed, disabled, as *Not in this library*, and do not run. A music
  library runs Find new & changed and Music, a books library Find new & changed and Audiobooks, and everything else is listed the same way.
  Music and Audiobooks still read every library of their kind, because the steps have no per-library form.
- **The one number the dialog composes** is *n of m*, because it moves with every tick a person makes: *m* is a feature's parts, *n* those ticked
  and tickable. Every sentence, name and reason is the server's (FR-12.1). One legend sentence serves both widths.
- **What is remembered** is the unticked part ids, in the browser's `localStorage`, shared by every page of the admin. The earlier key held the
  same ids (a step id is a part id), so it is read once as a fallback and what it held survives; an id that is no part now is dropped. It is
  shown in the dialog, never applied silently.
- **The toasts.** *Started* names the skip and says it stays until ticked again. *Finished* appears for a run **this browser started**, never
  for an hourly one: `JobEvent.Finished` gains a defaulted `queued` list of server-built sentences (*37 episodes queued for intro & credits*),
  counted where the run queues. *Cancelled* says how many titles were looked at and offers *Continue scan*. The history line carries the skipped
  parts by product name, replacing the step ids it used to print.
- **Not drawn, and why.** `dlg-desktop`'s *The measuring service is not answering* line under Sound in step: nothing in the server reads that
  service's health, so the dialog shows only the dependent-switch reason (*The measuring service is not set up*). Activity (slice 4) is where a
  live health line belongs.
- **What cannot be proved in CI.** Whether the dialog matches `dlg-desktop`, `dlg-music`, `dlg-rescan`, `dlg-scoped`, `dlg-off`, `dlg-phone`,
  `dlg-phone-parts`, `dlg-phone-partly` and `toast` in both themes. Playwright proves every door opens it, the skip is named and remembered, a
  disabled part cannot be ticked and 412 px has no horizontal overflow; the likeness is on the QA task.

## Amendment 2026-10-25 — *Continue scan* resumes the run as it was started (DEB-2470)

Found by QA on prod during DEB-2429. A narrow scan (everything unticked but one File health part, *Re-check everything* off)
was cancelled and continued. It came back as the whole pipeline with *Re-check everything* on. The cause is
`POST /api/scan/resume` (`MediaRoutes.kt:2152`): it rebuilt the run from the titles already looked at and nothing else, with
`full = true`, no skip and no library. That is Phase 175 §6's row, written when a scan had no per-run choice. FR-5 gave a scan
that choice, and the slice 3 amendment above gave the cancelled toast *Continue scan*, but nothing said what continuing runs. This
amendment says it, and changes a shipped promise: a resume no longer means the full run.

### FR-15 — *Continue scan*

1. **A run keeps how it was started.** When any run starts, the tracker keeps a record beside it: its trigger, its library (or
   all), the parts it runs, the parts it skipped with their product names, the *Re-check everything* switch, and, for a feature
   run the scheduler started alone (FR-3.3), that it runs those features with no discovery. Every trigger keeps one, not only the
   dialog, because the Dashboard banner offers *Continue scan* for any cancelled run, an hourly one included. The record is held
   in memory only, and is replaced when the next run starts. A restart loses it (FR-15.5). No schema change.
2. **Continue scan runs that record again**, over the titles the cancelled run had not looked at, which is today's
   `resumeSkipIds`. It keeps the same library, the same *Re-check everything* and the same no-discovery rule. Its parts are the
   cancelled run's parts, less any part turned off in Settings since (FR-1.4 still holds). It never runs a part the cancelled run
   did not have. Music and Audiobooks are taken if and only if the cancelled run took them; their interval is not judged again.
   With Settings unchanged, the resumed run's step plan equals the cancelled run's.
3. **It does not queue *Make files play directly* a second time.** A ticked run queued the next repair when it started (slice 3
   amendment, FR-6.2), and the one-minute tick carries on from there.
4. **What History and Activity say.** The resumed run keeps the cancelled run's job id, as today. Its trigger is *manual*,
   because a person pressed the button. Its first log line is the original's shape with *(resumed)*:
   `▶ Manual pipeline started (resumed) · skipped: …`, naming the same skipped parts by product name (FR-6.4). *(full)* appears,
   and Activity's header says *Full pipeline · ignoring freshness*, only when the cancelled run had *Re-check everything* on. A
   resumed run that is cancelled again can be continued again: the record is the same one, and the titles both legs looked at
   are skipped.
5. **No record: refused, never guessed.** The server may hold no record of how a cancelled run started. That happens when it was
   cancelled before this change was deployed, or when the server has restarted since (a run that a restart interrupted is marked
   cancelled at start-up, `ScanTracker.load`). Then `POST /api/scan/resume` answers `409 {error, reason}`, where `reason` is the
   server's sentence: *This scan can't be continued: the server has restarted since it stopped, so it no longer knows which parts
   it was running. Start a new scan.* It never falls back to a full run. The existing 409 for a status that is not cancelled
   keeps its `error` and gains a `reason` too: *There is no stopped scan to continue.* Both bodies are strings only.
6. **The admin shows the refusal before anyone presses.** `GET /api/scan/status` gains two defaulted fields. `canResume` is true
   only while the status is cancelled and a record is held. `resumeReason` is FR-15.5's sentence while the status is cancelled and
   there is no record, and null otherwise. These fields are added; nothing is removed or retyped. When `canResume` is false:
   - the Dashboard banner shows *↻ Continue scan* disabled, with `resumeReason` as its reason (FR-11), and *Start new scan* stays
     live and opens the dialog;
   - the *Scan cancelled* toast shows `resumeReason` in place of the *Continue scan* link.

   If a press is refused anyway (the server restarted between the read and the press), the admin shows the 409's `reason`: in the
   banner's badge, or as the toast's problem line. It never shows *check server connection*, which today's banner says for every
   failure. The admin composes none of these sentences (FR-12.1).
7. **The route keeps its shape** (FR-9.2). `POST /api/scan/resume` and its `202 {status: "resumed"}` are unchanged. This changes
   what the route runs, not how it is called.

**Acceptance (adds to the list above).**

9. A narrow run (one feature ticked, one of its parts unticked, *Re-check everything* off) is cancelled and continued. The
   resumed run's step plan equals the cancelled run's, `full` is false, and its first log line says *(resumed)* and names the
   skipped parts.
10. A run scoped to one library continues scoped to that library. A run with *Re-check everything* on continues with `full`
    true. A scheduler's feature run continues as those features alone, with no discovery.
11. Continuing a run that queued a *Make files play directly* repair queues no second one.
12. A tracker loaded from a cancelled row with no record answers the resume with 409 and FR-15.5's `reason`, and its status says
    `canResume` false with that `resumeReason`.
13. On prod (QA, after deploy), Turið's two-part selection from DEB-2470: Cancel, then *Continue scan*. The first Activity line
    shows the same steps as the cancelled run's, and no *(full)*. Until this ships, nobody presses *Continue scan* on prod.

## Code anchors (`main` at `51206b00`)

- **Config:** root `scan_schedule` (`config/AppConfig.kt:34`); `ScanConfig` with `[[scan.pipeline]]`,
  `defer_while_playing` and six seed markers (`:283-311`); `PipelineStep` (`:477-504`); the seeds (`:342-474`),
  run once at load (`config/ConfigStore.kt:42-133`); the admin's copy of `PipelineStep`, which lacks
  `auto_reassert` (`api/ConfigApi.kt:104-128`); `PUT /api/config` keeping only the seed markers
  (`ConfigRoutes.kt:217`).
- **Engine:** `effectivePipeline` / `rawPipeline` and the built-in list (`media/PipelineEngine.kt:162-187`);
  `planOrder` (`PipelinePlan.kt:14-18`); each step's options as the engine reads them (`PipelineEngine.kt`
  `:240-827`); `detect_segments`' options read from the raw pipeline (`media/MediaJobQueue.kt:1441-1443`).
- **Routes:** `POST /api/scan` (`MediaRoutes.kt:2044`), `GET /api/pipeline/plan` (`:2071`),
  `POST /api/pipeline/run` (`:2078`), `run-anyway` (`:2109`), `POST /api/scan/resume` (`:2115`),
  `GET /api/scan/status` (`:2137`); cancel and stop-step (`ScanStopRoutes.kt:29,45`); `GET /api/jobs`,
  `/jobs/groups/{type}`, `POST /jobs/empty` (by lane), cancel and retry (`JobsRoutes.kt:54-98`).
- **Queue:** lanes and the pool (`MediaJobQueue.kt:1682-1686`); job types per lane (`:354-375`, `:851-862`,
  `FileCheckSchedule.kt:30-60`); `emptyQueues(lanes, by)` (`MediaJobQueue.kt:726`); per-file rows not
  broadcast (`:819`); `item_step_run` written only for intro detection and pre-warm among queue jobs
  (`:822-834`).
- **Per title:** `item_step_run` (`ItemStepRun.sq:5-12`); `GET /api/media/{id}/checks` (`TrackRoutes.kt:829`),
  `TitleChecks.forItem` (`TitleChecks.kt:70-124`, falling back to `effectivePipeline` only when the pipeline is
  empty) and `STEP_LABELS` (`:427-434`); `nextDueMs` (`FreshnessFilter.kt:70`), `nextCadenceDueMs`
  (`FileCheckSchedule.kt:64-77`).
- **Admin:** the Scanning card and pipeline builder (`ui/Settings.kt:353-442`, `:1123-1160`, `:2918-3521`); the
  tabs (`:71-77`, `SETTINGS_TABS` `:872`); *When a subtitle does not fit* on the Bazarr card (`:605-614`);
  *Scan finished* (`:690-691`); the dialog (`ui/PipelineRunDialog.kt`); Activity's jobs view and its polling
  (`ui/Activity.kt:158-353`, `:637-645`, `:787-875`, `:1057-1242`); the Checks card (`ui/MediaDetail.kt:3268-3368`);
  *Make files play directly* (`ui/SettingsFileFix.kt`).
- **Pictures:** `design/incoming/2026-10-22-processing-features/`, data in `pf-data.js`, the argument in
  `Processing Features - Directions.html`, the report in `REPORT.md`.

## Build order

One engineer, one piece at a time, each a task of its own, in this order. The CSS piece is Rannvá's.

1. **Backend: the feature model and the carry-over.** FR-1, FR-2, FR-3; `GET`/save of `/api/processing`; the
   engine takes the feature switches; the old routes mapped (FR-9.2). No admin change; the old pipeline card
   still reads a pipeline the server derives.
2. **Rannvá: promote round 9's CSS** into the production stylesheets, hand-edited, both themes.
3. **Admin: Settings ▸ Processing** (FR-4), removing the pipeline card (FR-14.1).
   **It also wires `design/app/processing.css` (Rannvá, `68f26bab`) into the build**, or every admin slice renders
   unstyled. A new file is not picked up by a glob; three edits are needed:
   - add it to `syncDesignAssets`' explicit `include(...)` list in `build.gradle.kts` (the development copy);
   - add it to the `wasmJsBrowserDistribution` `doLast` copy's own `include(...)` list in the same file (the
     production copy that the Docker image bakes);
   - add a `<link rel="stylesheet" href="processing.css">` in `src/wasmJsMain/resources/index.html`.

   Found by Viti on the DEB-2229 deploy: the file was absent from the image and served 404.
4. **Backend + admin: the Scan dialog and its run** (FR-5, FR-6, the run route of FR-9.1).
5. **Backend + admin: Activity** (FR-7, FR-8, FR-12.2), with per-feature *Empty* and *Run now*.
6. **Backend + admin: a title's Refresh ▾ and the Checks card** (FR-10), rewiring the per-title buttons.

Each piece files its own QA row when built, with a written plan and no named seat.

## Amendment 2026-10-29 — Recommendations & suggestions: a schedule per part, the quiet-viewer rule, and the AI only when asked (DEB-2823)

Four changes to this spec:

- **FR-2 and the 2026-10-24 keys.** `[processing.suggestions]` gains `recommendations_schedule` and
  `suggestions_schedule` (cron) and `recommendations_quiet` and `suggestions_quiet` (`skip_ai` | `skip_both` |
  `rebuild`, default `skip_ai`). `*_every` carries over to a schedule once, at load, and is still written for one
  release (FR-2.4's rule).
- **FR-3.3.** *Recommendations & suggestions: daily or weekly* becomes each part's own picker: *every N hours*,
  *daily at*, *weekly on*, ***monthly on*** (new) or *Custom*. A part is due when its cron's first fire after its
  last build has passed. Missed fires run once.
- **FR-5.** With Recommendations & suggestions selected, each part's line in the right pane says what this scan does
  with it and when the schedule would next run it. Each part gains a dependent ***and ask AI*** tick, unticked on
  every open and never remembered (FR-5.7 does not apply to it), with a server-built line that gives the viewers,
  the worst case and what is left of the month. One summary line above *Start scan* lists what runs, what is
  skipped and the AI. The server sends every sentence, and the dialog selects the ones that match its ticks. The
  toast and the history line name the AI.
- **FR-6.3.** Whole-library parts still run when ticked, whatever their schedule says. Recommendations and
  Suggestions queue their AI step only with *and ask AI* ticked. `POST /api/processing/scan` gains `ai` (part ids;
  default empty).

The full rules are in
[`ai-re-rank-is-switched-per-viewer-and-recommendations-run-on-a-schedule-you-pick.md`](ai-re-rank-is-switched-per-viewer-and-recommendations-run-on-a-schedule-you-pick.md)
FR-2, FR-3 and FR-4.


## Amendment 2026-11-12 — one shared schedule picker (DEB-4387)

FR-3.2's four *Find* modes, the 2026-10-29 amendment's per-part picker with *Monthly on*, and the Music and Audiobooks
`interval` select all become the one shared control of [`one-schedule-picker-for-every-recurring-job.md`](one-schedule-picker-for-every-recurring-job.md) FR-3. That control adds weekday sets, *every N*
days/weeks/months/years, ordinal weekdays and *last day of the month*. Music and Audiobooks gain a `schedule` key,
carried over once from `interval` (FR-5 there). Every feature is due by that spec's FR-2.3 rule, so a *Find* fire
missed while the backend was down runs once when it comes back.

## Amendment 2026-11-29 — what slice 4 fixed where this file was silent (DEB-2197)

Activity ▸ Now · Schedule · History (FR-7, FR-8, FR-12.2). Where a picture and this file disagree, this file wins; the places that happens are named.

- **Routes (FR-9.1).** `GET /api/processing/activity` seeds Now and Schedule (every feature's summary and the run card); `GET /api/processing/history` and
  `GET /api/processing/history/{runId}` seed History and open a run's log; `POST /api/processing/{feature}/run` is *Run now*; `POST /api/processing/{feature}/empty`
  is *Empty*, by job type (FR-8.3). `POST /api/jobs/empty` (by lane) and `GET /api/jobs` stay for one release, for anything that still calls them; Activity calls neither.
  A feature that queues no work answers *Empty* with `409 {error, reason}`, and a feature that cannot run answers *Run now* with `409 {error, reason}`, the sentence the disabled
  button shows; an id that is no feature is `404` for both (the server's own not-found body replaces whatever a 404 carried, which is why a refusal with a reason is a 409).
- **What is pushed (FR-12.2).** Two `/ws` events: `processing_feature` (one feature's summary) and `processing_run` (the run card). The server looks at the summary twice a second,
  only while an admin is connected, and sends a feature's summary only when it differs from the one it last sent **and** that send is at least a second old; a change held
  back by the gap is sent, newest value only, once the gap has passed. Nothing is built while nobody listens. The summary carries counts, never per-file rows: the waiting
  count is one `GROUP BY` over job types. Because the sentences contain *12 min ago*, a feature's summary changes (and is sent) about once a minute with nothing else happening.
  A first `GET` seeds the page; the socket is opened first, and a feature an event has already updated while the `GET` was in flight keeps the event's value.
- **Offline (FR-7.4).** When the socket drops, the page keeps what it last had, marks every value as old, disables every control with *Reconnecting…*, and re-seeds from the
  `GET` when the socket is back. The one number the admin composes is the age of the last push (*40 s ago*): it is the page's own connection fact, not server state.
- **Empty is on all four queue features and always shown (FR-11).** The pictures hide *Empty* when nothing waits and draw none on Make files play directly. Here it is on
  Intro & credits, File health, Subtitles and Make files play directly, disabled with *Nothing is waiting for it.* when nothing waits. It removes only that feature's
  waiting jobs, by type (`MediaJobQueue.emptyFeature`): Intro & credits' types are its detection jobs and waveforms; File health's are read-files, track-lengths and
  sound-in-step; Subtitles' are pre-warm and check-fit; Make files play directly's is the file fix. What runs is left alone. One `queue_emptied` record is the History entry.
  The confirmation is one dialog per feature, its three sentences built on the server from the count as last pushed.
- **Run now (FR-8.2).** Make files play directly queues the next planned repair (as its one-minute tick would; the queue holds it while a TV plays). Recommendations &
  suggestions, Music and Audiobooks run that feature alone, with no discovery (the scheduler's own feature run, FR-3.3). Find new & changed runs as its schedule would, so a
  title it finds gets every enabled feature (FR-3.1). Metadata & artwork, Intro & credits, File health and Subtitles run discovery, then that feature over the titles that are due.
  A run that is already going, and not waiting for a TV, disables every *Run now* but Make files play directly's with *A scan is running. Wait for it, or cancel it on Now.*
  What a *Run now* leaves out is not a person's untick, so History lists no skipped parts for it.
- **Holding.** A feature is *holding* when *Wait while someone is watching* is on, a device is playing, work of that feature waits and none of it is running. It says
  *{device} is playing*. That is the same rule the queue's claim applies, read at the level of a feature rather than a row.
- **The run card (FR-7.2).** Its line per feature comes from the steps the engine already broadcasts, kept in memory for the last few runs, and from what the run queued. A
  restart empties it; the card then shows the run's title and state with no lines. *Run anyway* (FR-178-4) is on the card while the run waits for a TV, and *Continue scan*
  (FR-15) with its reason on a cancelled run, both unchanged in what they do.
- **History (FR-8.4).** The runs index gains `skipped` (product names) and `outcome` (`finished` | `cancelled` | `failed`), added with defaults. A run recorded before this has no
  outcome and reads as finished. Each run's log lines are filed under the product name of the feature they belong to; a line that belongs to no step has no name. The log's
  *Clear log* and *Errors only* stay.
- **Pacing and AI (FR-7.5).** Unchanged, including how they read: the Pacing card still reads `GET /api/health` and the AI card `GET /api/ai/jobs` on their own cadence. They
  are the only repeating reads Activity makes, and neither is part of FR-12.2's run, queue or feature state; pushing them is a separate piece if the owner wants it.
  Acceptance 7 is therefore read as: no periodic `GET /api/jobs`, `/api/scan/status` or `/api/processing*`.
- **Jobs & workers goes (FR-14.5).** The view, its three-queue explanatory note, the lane cards, the flat Queue and Recent lists, and the *Empty queues…* panel leave the admin.
  The Playback quality card, which lived on that view, moves to the bottom of Now beside Pacing and AI. The *Scan console* (overall progress card, workers list, step chips) goes with
  it: the run card is what says what a run is doing.
- **What cannot be proved in CI.** That Now, Schedule (table and cards), History, the Empty confirmation and the offline state look like `act-now`, `act-now-phone`, `act-sched`,
  `act-sched-phone`, `act-hist`, `act-empty`, `act-cancel` and `act-offline` in both themes. Playwright proves the tabs, that a pushed summary reaches the page, that no periodic
  `GET /api/jobs` is made, that the controls disable offline and that 412 px has no horizontal overflow; the likeness is on the QA task.

## Amendment 2026-11-29 — what slice 5 fixed where this file was silent (DEB-2198)

FR-10 says *what* a title's Refresh ▾ and Checks card do. These are the decisions it left to the engineer; where one differs from a picture, this paragraph wins, as the rest of the file does.

- **The route.** `GET /api/media/{id}/refresh` answers the menu: the features that apply to that title in FR-10.1's order, each with `live`, its `reason` when it is not, and `skips` (how many of its parts would be left out), the seasons of a series, and the one line under the menu. `POST /api/media/{id}/refresh/{feature}` (body `{"season": n}` for one season of a series; absent = the whole title) runs that feature's parts for this one title and answers what ran and what was left out, each with the part's product name and a sentence. A feature that does not apply, or whose parts can all do nothing new, answers 409 with the server's reason (FR-11).
- **Which parts run.** The parts that are switched on in Settings ▸ Processing, as the automatic run would take them. A part that is off, or whose dependent switch is off (FR-1.4), is *left out and named* with its reason — the same rule the Scan dialog applies — so a title you refresh yourself runs what the library runs, not more. A part with nothing new to do for this title (no IMDb id; Sound in step on files that all have a current reading, FR-317-41; a title with no TMDB match) is left out the same way. A feature with no part left is shown disabled in the menu with that reason; with some left it stays live and says *Runs two of its three checks* (FR-10.3).
- **Run as a single title, not as a library.** The step functions are the engine's (`PipelineStepOps`); a title's run is the engine's `RunTarget.SingleItem` shape: `write_nfo` also writes each episode's NFO, `sync_jellyfin` runs after `write_nfo` and refreshes the title's own item (a series recursively), never `/Library/Refresh`, and `pull_tmdb` runs because the person asked for it. A run **forced on the title** reads what the title needs now: the freshness filter and the part's *missing only* scope do not apply to a title you name. Each part writes `item_step_run` as the automatic run does, with the engine's outcome words.
- **Find new & changed for one title** re-reads that title's files (a film; a series' episodes, or one season) and takes the metadata a re-read needs, as the automatic run's discovery does. It does **not** write the NFO or tell Jellyfin — those are Metadata & artwork's parts — so *Sync* and *Season sync* stop doing so (FR-10.2: the automatic run's side effects win). It moves the title's *last examined* date (FR-196-2) only when it read files.
- **Queued features answer when they are queued, and the card moves when the work finishes.** Intro & credits, File health and Subtitles queue the title's jobs first in their lanes and never wait for a TV (*A title you refresh yourself never waits*, FR-13.4), and the answer says *Queued*. Make files play directly queues the title's next planned repair. Each of those jobs, when it finishes, sends `title_checks` (`JobEvent.TitleChecksChanged`, carrying the title id and nothing else) **only when it was started by a person**, so the whole-library run's thousands of finished jobs send none (FR-12.2's rule). An inline feature sends it when its run ends. An open title page asks `GET /api/media/{id}/checks` again and moves the rows; it moves nothing itself.
- **The Checks card is one row per feature** (the pictures). Metadata & artwork's row carries the latest of its parts' *last ran*, the worst outcome and a sentence naming what changed; its ↻ is the feature's Refresh item. File health keeps its three sub-rows, each with its own ↻, as FR-317-41 drew them. `GET /api/media/{id}/checks` keeps the `steps` it always had (a step per row, an old page still reads it) and adds `feature` and `parent` (the feature a step belongs to, and for File health's three sub-rows the id of the group row) and `action`, now one of the Refresh items' ids. The rows a title does not get are not listed (FR-303), and a feature that is off in Settings reads *off*.
- **Intro & credits applies to a film too.** FR-10.1 reads *(series)*, but the engine detects a film's credits, the pictures draw the item in the film menu, and today's card already lists it for a film. It is listed for films and series.
- **The buttons that were their own code.** *Re-pull ▸ From TMDB* is Metadata & artwork's TMDB part; *From Jellyfin…* is unchanged (it re-discovers identity, not a feature's part); *Save → disk* is the NFO write with **no** Jellyfin refresh (`POST /api/media/{id}/nfo` refreshes Jellyfin only when asked with `?refresh=true`); *Sync Jellyfin* (and the Checks card's Jellyfin ↻) is `sync_jellyfin` forced for the title; the IMDb re-sync and the trailer re-fetch are the IMDb part and the trailer step of TMDB metadata. Each route keeps its path and its answer so an open page keeps working.
- **What cannot be proved in CI.** That Refresh ▾ and the Checks card look like `title-film`, `title-series`, `title-series-menu`, `title-row-pop`, `title-phone` and `title-light` in both themes, and that each item does what it says on a real film and a real series. The `linuxX64Test` cases prove the step functions are the ones called, `item_step_run` is written, *Save → disk* posts no Jellyfin refresh, and the menu's reasons; Playwright proves the menu, the season choice and a pushed row; the likeness and the prod run are the QA task.

## Amendment 2026-11-29 — what the QA of slice 5 settled (DEB-6334)

The prod pass of a title's Refresh ▾ and Checks card found four places where the build reads differently from FR-10. Each is a fix to what FR-10
already says; these are the decisions it left open.

- **One season of File health queues that season's files only, and leaves out Sound in step when they are all measured** (FR-10.1, FR-10.3). The
  menu and the run read the same plan: a part the menu says it skips is not queued, and *skips 1* in the menu means one part fewer in the answer.
- **A queued part's line counts its own jobs.** *Read files end to end · queued 5 jobs*, never the feature's total repeated on every part's line
  (FR-12.1: a count the server sends is true for the line it is on).
- ***Season sync ▸ Season metadata only* is Metadata & artwork's TMDB part for that season**, the same run as Refresh ▾ ▸ Metadata & artwork ▸ One
  season. It records TMDB metadata in `item_step_run`, so the Metadata & artwork row moves (FR-10.2, FR-10.5). *Season sync* with its episodes stays
  Find new & changed.
- **A Checks-card row says *next due* once.** The value under *Next due*, and after *next* on the phone, is the date alone (*6 Dec*, *2027*, *due
  now*), as `title-film` and `title-phone` draw it. The server sends it; `nextDue` keeps its whole phrase for a page that still reads it.
- **The title page holds at 412 px while the damaged-file banner shows** (Acceptance 8): its buttons wrap instead of pushing the page sideways. The
  banner is phase 254's (FR-254-11); only its width at 412 px is settled here.

## Amendment 2026-11-30 — what the QA of *Off in Settings* and *Cancel run* settled (DEB-6349)

The prod pass of a switched-off feature and of *Cancel run* / *Continue scan* passed both legs and raised four questions this file did not answer.

- **An off feature's options stay editable in Settings** (FR-4.3). They are saved, and they apply the moment the feature is switched on, so they are
  not controls that can do nothing new (FR-11). The reason (*Off in Settings — nothing in it runs*) is on the feature's row, once.
- **At 412 px an off feature does not drill in** (FR-5.9). It has nothing to tick for one run, so its row carries the reason and the *Off in
  Settings →* link itself, and that satisfies FR-11.
- **History names a run's scope when it was narrower than every library** (FR-8.4, FR-6.4): the one library a scoped scan covered, or *one title*
  for a webhook's single-title run. A run over every library says nothing more. The round-9 picture draws no scope; this file wins.
- **A run is listed once, with its own outcome** (FR-8.4). *Interrupted by a restart* is only for a run the server was restarted under. A run
  started twice under one id is still one entry, and its outcome is how the last start ended.

## Amendment 2026-11-30 — what was kept for one release, now that the release has passed (DEB-1664)

FR-2.4, FR-9.2 and the slice 4 amendment kept the old pipeline block and the old routes "for one release". That release passed in October. This
settles which of them go and which stay.

- **The server stops writing `[[scan.pipeline]]` on save** (FR-2.4). It still reads one once, for an install that upgrades from before
  `[processing]` (the carry-over of FR-2.3, unchanged). A file that still holds the block loses it on its next save. Rolling back to an image older
  than `[processing]` is no longer supported.
- **`POST /api/scan` (with `?full=`, `?library=` and `skipSteps`), `POST /api/pipeline/run` and `GET /api/pipeline/plan` are removed** (FR-9.2).
  Neither the admin nor any Ravilo client calls them. The demo stack's hand command becomes `POST /api/processing/scan` with `{"recheckAll": true}`.
  `POST /api/scan/resume` stays, because *Continue scan* uses it (FR-15.7), and so does everything FR-9.3 lists.
- **`GET /api/jobs` and `POST /api/jobs/empty` stay, as operator routes, not deprecated.** The QA and deploy seats read and empty lanes through
  them, and the media-edits lane has no feature to empty by (FR-8.3 empties by feature). Activity still calls neither (FR-12.2).

## Amendment 2026-12-14 — a title's Refresh list moves into the header's ⋯ (DEB-8583)

The owner picked a new film and series header (DEB-8583, Decisions tab `db13763a`). It has two named actions,
*Pull from TMDB* and *Save & sync*, and one ⋯. This changes where FR-10.1's menu sits, not what it holds.

- **FR-10.1's *Refresh ▾* is no longer its own menu in a title's header.** The same list, with the same items,
  the series' whole-series-or-one-season choice and the line saying what is not there, is the *Refresh* section
  of the header's ⋯ at every width (`a-title-pages-two-main-actions-are-always-in-reach.md` FR-4). On a phone
  it already was (DEB-8242 FR-5).
- **FR-10.2's *Re-pull* door for TMDB is the header's *Pull from TMDB* button.** It is the same single-title
  Metadata & artwork run. *Refresh → Metadata & artwork* stays in the list; the two are one run behind two
  doors, as before.
- FR-11 applies to the new button as written: a locked or missing match shows it disabled, with its reason.

## Amendment 2026-12-31 — every feature gets its own page (DEB-11476)

The owner's picks on DEB-11476 (2026-12-29) add a page per feature, specified in
`specs/requirements/a-processing-feature-has-its-own-page.md`. What it changes here:

- **FR-7.2 and FR-7.3.** Each line of the run card and of *Queued work* gains *Open ›*, which goes to that feature's
  page. Nothing else on Now changes.
- **FR-8.1.** Each Schedule row gains *Open ›*.
- **FR-12.2.** Per-item rows are still never broadcast. The one exception is `processing_feature_detail`: a capped
  detail (up to 20 failed items and 20 waiting groups) pushed **only to a socket that has that feature's page open**,
  at most once a second. Activity ▸ Now still receives only the per-feature summary.
- **The ambient dock** no longer follows only *Find new & changed*: it names the feature that is running and opens
  its page (the new spec's FR-10).

## Amendment 2027-01-02 — a part the person cancelled says *cancelled*, not *failed* (DEB-12110)

The QA of DEB-11746 (DEB-11769, 2027-01-01) cancelled a Music run 12 s into *Covers & pictures*. The run went `CANCELLED`
as it should, but the part's line closed with *failed — see the log*, and the log carried a warning that the part had
failed. Every Music and Audiobooks part wraps its work in `runCatching`, which also catches the `CancellationException`
that *Cancel run* raises when it cancels the run's job (FR-182-5). That is FR-182-4's defect in another place.

- **FR-7.2.** A part that stops because the person cancelled the run says *cancelled* on its line, wherever the part's
  summary is read (the run card, History's log, the feature's page). *failed — see the log* is only for a part that
  failed on its own. This holds for every Music part (`scan_music`, `match_musicbrainz`, `compare_songs`, `write_tags`,
  `fetch_music_artwork`, `fetch_lyrics`, `write_music_nfo`) and for `scan_audiobooks`.
- **The log line** for such a part is an info line, `<step> cancelled`, not a warning that it failed.
- **Nothing else changes.** What follows a cancel is unchanged: the part's `step_finished`, then the run's `finished`,
  and the run's outcome is *Cancelled* (FR-8.4). *Continue scan* (FR-15) is unchanged. A part that fails on its own still
  reads *failed — see the log* and still logs its warning.
