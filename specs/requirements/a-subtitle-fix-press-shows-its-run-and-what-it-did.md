# A subtitle fix press shows its run while it goes, and what it did to each subtitle

Task: DEB-6732

> Owner, 2026-12-01 (DEB-6732): *"I feel like nothing happens when I click on 'Move them in Bazarr'. Can you make
> sure there is some visual indicator somewhere, showing that some work has started and where I can follow it's
> progress. Either directly here on the page, or within the Activity Page (or even both)"*.
>
> This is the second time. On 2026-10-11 the same words came about *Sync them in Bazarr* (phase 302's amendment of
> that date). That fix made the run go ahead while a TV plays, but it did not make the run visible.

## Scope

Backend and admin only. No Ravilo client reads any of this, so no installed build changes. Every wire change is an
added field or an added `/ws` event. This spec builds on phase 302 (`phase-302-subtitle-problems-are-grouped-by-cause-with-one-fix-each.md`):

- FR-1 and FR-2 **restore** FR-302-4's last paragraph: *"While a group is being worked through, its row says so
  (Fixing now: 23 of 176), and the button is not offered again until the run ends."* That has never held on the
  Dashboard, and on the Subtitles page it held only at the moment of the press.
- FR-3 to FR-6 are new. They put the run on Activity and make every subtitle's outcome readable.

The owner left the place open (*"or even both"*). Both is the recommendation, and this spec takes it. The page is
where the press happens, so it must answer there. Activity is where every other long piece of work is followed, and
a run log is already built there (*Open log* on History).

**UX surface:** admin only, using existing classes: the AI card's shape on *Now*, History's run entry and its
*Open log*, and the Subtitles page's existing group block. No design round is needed, and no new CSS.

## Why nothing seemed to happen (read from the code, `main` `2ff1de73b`)

- **Dashboard.** The button reads *Started ✓* for a moment. Then `loadOverview` redraws the row from the
  **held** overview (`DashboardRoutes` serves a pre-built one). `POST /api/subtitles/fit/{group}/fix` never asks
  for a rebuild, unlike the other row actions (`settleAfterAction()`). So the row comes back with its button and
  without *Fixing now*. *Fixing now* appears only after the next five-minute rebuild.
- **Subtitles page.** *Started ✓* is drawn, then `loadFit` redraws the card at once, so the text is gone. If the
  run is still going, *Fixing now: n of N* shows with the count as it was at that moment. Nothing pushes or
  re-reads after that, so the count never moves. For a nine-subtitle `episode` group the run is often over in
  seconds, and then the button is simply back.
- **Nowhere else.** The run lives in memory (`BazarrSteering.runs`). It is not on Activity, and at the end it
  writes one log line (`Subtitle fix episode: 0 done, 9 not done of 9`) that no admin page shows.
- **No reasons.** Every subtitle that is *not done* is silent. `fixRow` and `move` return `false` without a word
  in many cases:
  - Bazarr does not know the series or episode.
  - The verdict has no matched video.
  - The destination episode already has a good subtitle in that language.
  - The file can't be read.
  - The step was already done on this file.
  - The daily download budget is spent.
  - The subtitle was checked again and has left the group.

  So even a press that did run gives no answer to "what happened?".

## Requirements

**FR-1 — The press answers where it was made, at once.**
- On the Subtitles page and on the Dashboard row, a successful press replaces the button with *Fixing now: 0 of N*
  and a link *Follow it on Activity* (FR-3). The button is not offered again while the run goes (FR-302-4).
- The fix route rebuilds the Dashboard's held overview before it answers, as the other row actions do. The next
  read already carries `running`.
- A refused press says why, in the place of the button. The words are the server's: *This group is already being
  fixed* (409) or *Bazarr is not connected* (503). It never says a bare *Couldn't start*.

**FR-2 — The count moves by itself.**
- The run tells the admin over the existing `/ws` socket each time a subtitle is finished, and once when the run
  ends: a new event, `SubtitleFixChanged {group}`.
- The Subtitles page and the Dashboard re-read on it. The admin still draws only what the server sends. No timer
  and no polling.
- When the run ends, the row shows its result (FR-6) in place of *Fixing now*.

**FR-3 — Activity ▸ Now shows a running fix.**
- While any group is being fixed, *Now* has a card **Fixing subtitles through Bazarr**, in the AI card's shape.
- It has one line per running group:
  - the group's label;
  - the button's words (*Move them in Bazarr*);
  - *n of N*;
  - *x done · y not done*;
  - a link to `/subtitles?fit=<group>`.
- The card moves with FR-2's event. With nothing running, there is no card.
- This is added to `GET /api/processing/activity` as a new field, `subtitle_fixes`.

**FR-4 — Each press is a run on Activity ▸ History.**
- A press starts a run in the activity log (`Logger.startRun`, scope `subtitle-fix`, trigger `admin`) and finishes
  it when the last subtitle is done (`Logger.finishRun`).
- History lists it as **Subtitle fix · <when>**. Its line is the button's words, then *N subtitles · x done · y not
  done*, then who started it. While it runs, the line says *running*, as a scan's does.
- *Open log* shows FR-5's lines. They arrive live while it runs, through the existing `LogLine` event.
- A run left open by a restart reads as one, like a scan cut off by a restart (`processing-runs-as-nine-features.md` FR-8.4). The in-memory
  run is then gone, and the next press starts over (FR-302-4 skips what was already done).

**FR-5 — Every subtitle says what happened to it.**
- Each subtitle the run reaches writes one line inside the run. The line has:
  - the title;
  - the episode (`S01E05`);
  - the language;
  - the sidecar's file name;
  - then one outcome.
- **Done** outcomes:
  - *synced*;
  - *synced, fixing the speed*;
  - *replaced: blacklisted, searching again*;
  - *replaced: removed, searching again*;
  - *moved to S01E06, then searched again for this one*.
- **Not done**: one reason from a fixed list, each in plain words:
  - *Bazarr doesn't know this series* / *this episode*;
  - *No other episode was matched* (no `match_video_path`);
  - *The episode it belongs to isn't in Bazarr*;
  - *The episode it belongs to already has a good subtitle in this language*;
  - *The file couldn't be read*;
  - *Already done to this file*;
  - *Waiting for the check after its sync; press again later*;
  - *The daily download budget is used; the rest continue on the next press*;
  - *Checked again since the press, and no longer in this group*;
  - *Bazarr answered an error: <message>*.
- **Also on the list (2026-12-01, DEB-6736)**, found while building it, since a path that has no word is a silent `false`:
  - done: *replaced: another episode's candidate downloaded* (the third round of the day goes to a neighbour's candidate before it removes);
    *moved to S01E06* alone, when the move went through and the search after it did not;
  - not done: *Bazarr doesn't know this film*; *Bazarr is not connected* (the connection went away mid-run); *The title is no longer in the library*.
  - *<message>* is the call that was refused (*the sync was not accepted*): the Bazarr client reports only whether a call was accepted, not its body.
- A reason not on the list is a defect in this FR, never a silent `false`. The check is a test that every
  `false` path in `fixRow`, `step` and `move` returns one of these reasons.

**FR-6 — The last press stays on the page.**
- On the Subtitles page, the group's block shows its last finished run under the sentence: *Last pressed 12 min
  ago: 6 done, 3 not done · Open log*. *Open log* opens that run on Activity ▸ History.
- It is read from the History run (FR-4), so it lasts as long as that run does.
- When every subtitle was *not done*, the line says so first and shows the most common reason: *Nothing was done:
  7 of 9 — the episode it belongs to already has a good subtitle in this language*. This way a press that changed
  nothing never looks like a press that did not happen.

## API (admin only, additive)

| | |
|---|---|
| `POST /api/subtitles/fit/{group}/fix` | unchanged answers; rebuilds the held Dashboard overview before `202` (FR-1) |
| `GET /api/subtitles/fit` | each group gains `last_run?: {run_id, finished_at, total, done, not_done, top_reason?, top_reason_count}` (FR-6); `top_reason_count` is how many subtitles gave that reason, for *7 of 9* |
| `GET /api/processing/activity` | gains `subtitle_fixes: [{group, label, action, total, done, not_done}]` (FR-3) |
| `/ws` | new event `SubtitleFixChanged {group}` (FR-2) |

## Not in scope

- Why the owner's own press of the `episode` group changed nothing. FR-5 makes the next press answer that, and a
  run that does nothing for a reason that is a bug gets its own task.
- Keeping a run across a restart. That is unchanged from 302: the next press starts over and skips what was done.
- A per-subtitle fix button. This is unchanged from 302.

## Acceptance

1. Pressing *Move them in Bazarr* on the Dashboard: on the next read, the row says *Fixing now: 0 of N* and has no
   button. With Bazarr disconnected, the row says *Bazarr is not connected*.
2. While a run goes, the Subtitles page's *n of N* moves each time a subtitle is finished, without a reload.
3. Activity ▸ Now shows the card while the run goes and drops it after. History has *Subtitle fix* with the
   counts, and *Open log* shows one line per subtitle.
4. A run in which every subtitle is *not done* leaves *Nothing was done* on the page, with its most common reason.
5. Every `false` path of `fixRow` / `step` / `move` returns a reason from FR-5's list (a unit test with
   `BazarrOps` faked).

## Verification plan

- Unit tests:
  - `BazarrSteeringTest`: one reason for each *not done* path; a run is started and finished in the activity log;
    one line per subtitle.
  - The Activity view builder: the History title and line for scope `subtitle-fix`; `subtitle_fixes` on Now.
- Compile the admin.
- `scripts/check-phases.sh`, `scripts/check-deanonymization.sh`.
- On prod, after a deploy the owner approves: one press of the `episode` group, followed on the Subtitles page and
  on Activity. This is admin only, so it goes on the QA queue with no device.
