# A feature's own page: round report

Round `2026-12-28-feature-page`. Admin only. Drawn over the shipped `wf.css`, `app.css`,
`dashboard.css` and `processing.css` (linked, not copied). Every value comes from `fp-data.js`;
every new class is `.pfx .fpg-*` in `fp-round.css` § 2 and is written to be promoted into
`processing.css` as it stands. The canvas classes (`fpr-*`) promote to nothing.

**23 PNGs** were rendered with `scripts/render-design.sh` at 1440×1000 (`?w=1440`, 18 frames) and
412×915 (`?w=412`, 5 frames), all with `--all .fpr-frame`. The PNGs are attached to the task. They are not
committed.

## Recommendation: **Column**

The five blocks in reading order, 980 px wide, with the header held to the same width.

- **It is one page at both widths.** At 412 px the column *is* the phone page, so the owner learns
  one order. The panes direction changes its reading order at 640 px.
- **It holds up when a feature has little to say.** Intro & credits has one part, and in
  panes its left side is one short card above a hole about 550 px deep (`panes-intro`). Idle and off
  fall back to one column in panes anyway, so panes only pays off for the multi-part features
  (Music, Metadata & artwork, File health).
- **What it costs:** on Music at 1440 the log sits about 1 500 px down, and panes puts the
  whole Music page on one screen. If the owner mostly watches Music, panes is the better
  pick, and that is a fair reason to choose it.

**Option B (the drawer) fails twice on the pictures, as well as on the investigation's reasons.** Music
runs inside the run and has no Queued work line, so a drawer on Queued work cannot open one of
the two features the owner named. One open drawer also pushes Pacing and Playback quality about
740 px down at 1440 and about 1 100 px at 412 (`drawer-b-drawer`, `drawer-b-drawer-phone`).

## Frames

| Brief name | File(s) `feature-page-…png` |
|---|---|
| `fp-music` | `column-music`, `panes-music` |
| `fp-intro` | `column-intro`, `panes-intro` |
| `fp-holding` | `column-holding`, `panes-holding` |
| `fp-idle` | `column-idle`, `panes-idle` |
| `fp-off` | `column-off`, `panes-off` |
| `fp-offline` | `column-offline`, `panes-offline` |
| `fp-intro-light` | `column-intro-light`, `panes-intro-light` |
| `fp-music-phone`, `fp-intro-phone`, `fp-music-phone-light` | `both-music-phone`, `both-intro-phone`, `both-music-phone-light` |
| `now-doors`, `now-doors-phone` | `doors-now-doors`, `doors-now-doors-phone` |
| (not in the brief: the brief asks for doors on Schedule) | `doors-sched-doors` |
| `dock-feature` | `doors-dock-feature` |
| `fp-b-drawer` | `drawer-b-drawer`, plus `drawer-b-drawer-phone` |

At 412 px the two directions are the same page, so the phone frames are drawn once (`both`).

## What did not hold up when drawn

1. **Music's parts do not add up.** The brief has one done, one running, *five* waiting and *Write tags*
   skipped. That is eight parts, and Music has seven. I drew four waiting and one skipped.
2. **On a queue feature's page, *Cancel run* would not stop what the page shows.** FR-7.2 says
   *"Cancel run cancels the run; queued work stays queued"*, so on Intro & credits it would leave the episode
   being read alone. I drew *Cancel run* only on Music, which runs inside the run. Intro & credits gets *Run now*
   (disabled) and *Empty*. Even on Music, *Cancel run* cancels the **whole scan**, not only Music.
   Bárður should decide whether the page labels it so.
3. **Holding: I put *Run anyway* in *Run now*'s place.** Two controls that both mean "start it now" would
   be one too many.
4. **Waiting *Cancel* is only drawn where there are queued items** (Intro & credits, File health). Music's
   "Next to match" is the rest of one pass, not a queue, so there is nothing to cancel one of. The
   owner's yes or no on Cancel is therefore about queue features only. *Move to front* is not drawn.
5. **Naming: *"MusicBrainz didn't answer"*** is the brief's string. Shipped Settings and round 9 say
   *"the music database"* (*Match on the music database*). I drew the brief's string; one of the two
   should give way, and that is a naming call under FR-13 for Bárður.
6. **The dock names one feature, but two can run at once.** In this round's world Music runs in the
   scan while Intro & credits reads queued work. I drew the brief's case (Intro & credits). A rule is needed:
   does the dock follow the run's current part, or the queued reading?
7. **The idle stand-in disagrees with round 9's schedule.** The brief says *next Sunday 03:00*;
   round 9's data says *weekly, Monday 04:00*. I drew the brief's value.
8. **The Holding chip appeared twice in my first render** (in the header and in the Now block). It is now only in
   the header, following round 9's rule of one fact in one place.

## What the pictures need from the server (not sent today)

Read from the `wire` marks in `fp-data.js` and checked against the investigation's table:

| Value on the page | Feature | Today |
|---|---|---|
| Current item + *n of m* for six of Music's parts (only *Match* has it) | Music | `StepStarted(total = 1)` + one closing sentence |
| Speed (*9 albums a minute*, *about 2 min an episode*) | all | not sent for any feature |
| ETA (*about 14 min left*) | Intro & credits | only remux sets `etaSeconds` |
| Waiting grouped by series/season or album, with counts and *and N more* | Intro & credits, File health, Music | per-feature summary only (FR-12.2); no grouping |
| Failed items with their error sentence, and Retry on each | all | per-album failures exist only as WARN lines; `POST /api/jobs/{id}/retry` exists for jobs |
| Per-part waiting counts (*412 waiting*, *182 waiting*, *610 waiting*) | File health | one waiting count per feature |
| This run's log filtered to one feature | all | History has up to 500 lines tagged by feature; there is no filter. Intro & credits' job lines are not filed under a run at all |
| The last run's per-part closing sentences while idle | all | the `StepFinished` sentence exists; it is not kept per feature for the page |
| The dock's title = the running feature, its count and its item | dock | the dock follows only *Find new & changed* |

The investigation's way to send this (push the detail only to a page with the feature open, capped)
is consistent with every picture: no frame shows more than 5 waiting rows or 3 failed rows.

## Accessibility

**Contrast** (`probe.mjs`, colour composited over the flat card surface #282c39 dark / #fbfbfd light):

| Text | Dark | Light |
|---|---|---|
| `--ink-soft` (artist/season, block labels, counts, part sentences, door, idle labels) | 5.34 | 5.77 |
| Error sentence (`.fpg-err`, `--bad` / #c23b2d) | 5.10 | 5.13 |
| Warning log line, blocked part sentence (`--warn` / #9a6a06) | 7.66 | 4.58 |

The floor is **4.58 : 1** (a warning log line in light), above the 4.5 : 1 that AA asks for text. No reason text
and no container holding a reason carries `opacity` (processing.css's DEB-6348 rule). Disabled controls are the shipped
`.btn.dis`. The door is `--ink-soft` and turns `--ink` with an underline on hover and on `:focus-visible`. Focus
otherwise uses the shipped 2 px `--hi` ring.

**Sizes** (DOM, `getBoundingClientRect`): the smallest text on the page is the block label `.fpg-k`
at **10.56 px** (.66rem uppercase, the size of the shipped `.pf-age` / `.sched th` labels). The smallest
control at 412 is **44 px** tall (`← Activity`, every `.btn.sm`, `Open ›`, `Show all`, *Errors only*). That
is under `.fpr-coarse`, which repeats the coarse block; in production, § 2's `@media (pointer: coarse)` block
does the same. No frame scrolls sideways (`scrollWidth` checked on all 23).

**Motion:** none is added. The bar is the shipped `.prog`, which moves only when a push arrives.

**Names and reading order:** there are no icon-only controls. The door's `›` and the part marks
(✓ – !) are `aria-hidden` or sit beside the words that carry the meaning: *Waiting*, the closing sentence,
the reason. Reading order: ← Activity → name → state → controls → what it does → Now → Parts → Failed →
Waiting → Log. Panes reads Now → Parts → Failed → Waiting → Log in the DOM too.

English only, as the brief asks. No Danish or Faroese drafts in this round.

## Canvas concessions

`--blur: none` on every frame (`backdrop-filter` breaks the render; the live admin keeps its glass).
The dock is `absolute` inside its frame and drawn on the flat `--card-bg`-over-`--bg` colour.
`(pointer: coarse)` is repeated by `.fpr-coarse` on the phone frames. The canvas has no side gutter:
with the 22 px gutter, a 1440 frame's right edge sat outside the 1440 viewport and its bottom row drew the
scrollbar's black (only visible at magnification). Frame heights are rounded after the woff2 load,
because rounding before left a one-pixel line of the canvas under twelve frames.

## Seen only in the PNGs, and fixed before this report

- *1 204* broke across two lines in the page sentence. Every thousands space is now non-breaking.
- In the column direction the controls ended about 420 px right of the cards at 1440. The header is now held to
  the column's width.
- On the phone, the state chip floated to the far right, away from the name. It now sits beside the name.
- On the phone, the season wrapped beside the series name (*The Lantern Coast ·* / *Season 1*). It now drops to its own line.
  Retry had first been pushed under each failed row, which doubled their height; it stays on the right now.
- The door rendered *Open›* with no space under the coarse rule (inline-flex trims the space). It now uses `&nbsp;›`.
- My run-card lines carried an empty `.acts`, which dropped to a blank line at 412. The shipped run card
  never has one, and mine no longer does.
- A waiting row with no action left its count 14 px short of the Retry column.
- **Still in the pictures:** in `panes-offline`, the open reason popover on the first Retry covers the
  second failed row's sentence in the narrower pane. In the column direction it covers only the second Retry.
  It is one more point against panes.

## Gates

On the staged directory: `check-deanonymization.sh`, `check-css-scoping.sh`, `check-mobile-css.sh` and
`check-phases.sh` all pass. `fpg-` and `fpr-` occurred nowhere in `design/**` or `src/wasmJsMain` before this round. Nothing
dropped: the round's inputs held no `STATUS.md`, `CLAUDE.md`, `specs/` or `scripts/` file. Every album, artist and
title not named in the brief is invented.

## Files

`frames.html` · `fp-data.js` · `fp-kit.js` · `fp-round.css` · `probe.mjs` ·
`Feature Page - Directions.html` · `REPORT.md`
