# A processing feature has its own page, opened from its line on Activity

Task: DEB-11476

> Owner, 2026-12-28 (DEB-11476): *"I love the new designs we have made. But I would love to make it both simple, but
> also more advanced at the same time. So somehow I could click on "open" or "watch" etc for the currently ongoing
> task of "Music" or "Intro & credits" and see it's progress more in depth on a page specific to that."*

## Scope

Admin and backend. It adds one page per processing feature (the nine features of
`specs/requirements/processing-runs-as-nine-features.md`, called *the features spec* below) and the doors to it.
Activity ▸ Now stays as simple as it is today: it only gains an **Open ›** on each line. No Ravilo client reads
anything this spec adds or changes; every wire change is additive (a new route, a new push event, new fields).

The investigation, with today's behaviour, what the backend already knows and the prior art, is the
[investigation document on DEB-11476](/DEB/issues/DEB-11476#document-investigation). The pictures are Rannvá's round
`design/incoming/2026-12-28-feature-page/` (`8a883bf5c`, 23 PNGs on DEB-11480) and its `REPORT.md`. Where a
picture and this file disagree, this file wins and the picture is a defect.

### Owner decisions (DEB-11476's card, answered 2026-12-29 00:23–00:24)

1. **Layout: Panes** (`panes-*` frames), not the recommended Column. FR-9 says where Panes gives way to one column.
2. **All nine features get a page**, built from one template.
3. **The page may act on one item:** *Retry* on a failed item, and *Cancel* on a waiting group, for the four
   features that queue work. There is no *Move to front*.
4. **The dock follows the feature that is running**, and its open ↗ goes to that feature's page.

### Settled in review of the round (DEB-11480, 2026-12-28)

- Music has **seven** parts. The brief's eighth was a mistake; the pictures draw four waiting and one skipped.
- Music's failure sentence is ***The music database didn't answer***, as shipped Settings says. The brief's
  *MusicBrainz didn't answer* is not used (FR-13).
- *Cancel run* appears only on a feature that runs inside the scan, and its hint says it stops the whole scan.
- While a feature is holding for a TV, *Run anyway* takes *Run now*'s place.
- The page shows the schedule the server sends; it never invents one.

## Requirements

### FR-1 — The doors

1. **Every feature line on Activity ▸ Now carries *Open ›*:** each line of the run card and each line of the
   *Queued work* card (`doors-now-doors`, `doors-now-doors-phone`). Nothing else on Now changes, and Now does not
   grow.
2. **Every row of Activity ▸ Schedule carries *Open ›*** (`doors-sched-doors`).
3. **The dock's *open ↗* goes to the page of the feature it names** (FR-10).
4. Every door goes to `#/activity?feature={id}`, where `{id}` is the feature's stable id from
   `GET /api/processing/…`. It is a query on the existing Activity route: the sidebar keeps Activity lit and the
   page's *← Activity* returns to the tab the person came from.
5. An unknown `feature` id shows Activity ▸ Now with one line saying that feature does not exist. It never shows
   an empty page.

### FR-2 — One template, nine pages

1. **All nine features use the same page**, in blocks, in this order: **Header · Now · Parts · Failed · Waiting ·
   Log**.
2. **A block with nothing to say is not drawn.** Intro & credits, Audiobooks and Make files play directly have no
   Parts block (one part each). A feature that queues nothing has no Waiting block. A run with no failures has no
   Failed block.
3. The page never composes a sentence, a count or a total. Every value, name and reason comes from the server
   (features spec FR-12.1).

### FR-3 — Header

1. *← Activity*, the feature's name, its **state chip**, and its one sentence of what it does.
2. **The state chip appears once, in the header** (round 9's rule of one fact in one place). States: *Running*,
   *Holding for a TV*, *Waiting*, *Idle*, *Off*.
3. **The controls are the ones Activity already has for that feature**, with the same behaviour and the same
   reasons (features spec FR-7, FR-8, FR-11):
   - *Run now*, or ***Run anyway* in its place while the feature is holding for a TV** (the existing
     `POST /api/pipeline/{jobId}/run-anyway`). Never both. *Run anyway* is the held scan's only (FR-11.5c).
   - *Empty*, on the four features that queue work, with the features spec's confirmation (FR-8.3).
   - ***Cancel run*, only on a feature that runs inside the scan**. Its hint says it stops the whole scan, not only
     this feature. On a feature that queues work, *Cancel run* would not stop the item being read (FR-7.2), so it
     is not on that page.
   - *Off in Settings →* when the feature is off, linking its Settings row.

### FR-4 — Now

1. **The item being read:** *{Series} · Season 2 · episode 4 of 10*, *album 212 of 640*, with its own bar.
2. **Speed and time left, only when the server sends them.** Speed (*9 albums a minute*, *about 2 min an episode*)
   and time left (*about 14 min left*) are drawn only when the server has measured them. With none, the line
   shows the count alone. The page never estimates.
3. When two items are in flight (the pooled metadata parts), Now lists each, at most four, then *and N more*.

### FR-5 — Parts

1. **One row per part**, in the features spec's order: ✓ done with its closing sentence; running with *n of m*
   and its current item; *Waiting*; *Skipped* with its reason; or *blocked* with its reason. The marks (✓ – !) are
   `aria-hidden`; the words carry the meaning.
2. **Every part of Music reports a live count and its current album or artist**, not only *Match on the music
   database*. Today the other six send `StepStarted(total = 1)` and one closing sentence (investigation). They send
   *n of m* and the current item as they go, at most once a second.
3. File health's parts each show their own waiting count (*412 waiting*).

### FR-6 — Failed

1. **The run's failed items for this feature, newest first, up to 20**, then *and N more*. Each row is the item
   (*{Album} · {Artist}*, *{Series} S02E04*), its error sentence from the server, and **Retry**.
2. **Retry runs that feature's failed part again for that one item.** A job's Retry is the existing
   `POST /api/jobs/{id}/retry`. A failure that is not a job (a Music album, a pooled metadata part) goes through
   `POST /api/processing/{feature}/retry` with the item, which runs that part for that one item as a single-title
   run does (features spec FR-10.2). The row moves when the server pushes the result.
3. A failure the server cannot retry (the cause is outside jellystructure, such as an *arr being offline) shows
   Retry disabled with its reason (features spec FR-11).
4. Music's failure sentence when the music database does not answer is *The music database didn't answer.*
5. **Amendment, 2027-01-01 (DEB-11916): a title that has left the library is a cause outside our control (FR-6.3).** A failed job whose error
   is *Media item no longer exists* shows Retry disabled with *This title is no longer in the library.*: running it again only fails the same way.

### FR-7 — Waiting

1. **On the four features that queue work, the next waiting work, grouped:** by series and season, or *Films*, for
   Intro & credits, File health and Subtitles; by title for Make files play directly. Up to 20 groups, each with its
   count, then *and N more*.
2. **Each group has *Cancel*,** which removes that group's waiting jobs for this feature only. Nothing running is
   touched, other features' jobs for the same titles stay, and nothing is reordered. It is one click with no
   confirmation (it drops one group, where *Empty* drops everything and confirms), and it writes one History
   entry, as *Empty* does.
3. **There is no *Move to front*.** The queue's order rules stay as they are.
4. Music's *Next to match* is the rest of one pass, not a queue. It is listed without *Cancel*.

### FR-8 — Log

1. **This run's log lines for this feature only**, newest at the bottom, with an *Errors only* switch.
2. **Intro & credits' job lines are filed under the run and the feature.** Today `MediaJobQueue` never sets the run
   context, so its lines belong to no run and History cannot show them.
3. When the feature is idle, the Log block shows the last run's lines for it, under the date that run ended.

### FR-9 — Layout: Panes, and where it gives way

1. **At more than 640 px, a feature with a Parts block is drawn as two panes** (`panes-music`): Now and Parts on
   the left, Failed, Waiting and Log on the right.
2. **A feature with no Parts block, or one that is idle or off, is one column** (`panes-idle`, `panes-off`). Panes
   is for the multi-part features. The ~550 px hole in `panes-intro` is a defect and is not built: Intro & credits
   is one column.
3. **At 640 px and below, the page is one stack** (`both-*`). The DOM order is Now → Parts → Failed → Waiting →
   Log at every width, so the panes and the phone read the same way.
4. **A disabled control's reason never covers the next row.** In the narrow pane it opens as a line under its row,
   as the features spec's FR-11 already requires at phone width (the `panes-offline` defect).
5. Every control is at least 44 px tall on a coarse pointer. Nothing scrolls sideways at 412 px.
6. **Amendment, 2027-01-01 (DEB-11916).** Acceptance 6 is a width, so at 640 px and below every control on the page is at least 44 px tall
   whatever the pointer. A log line that is one unbroken URL or path wraps at every width and never widens its pane (at 1440 px a
   line of that kind ran the log 2185 px wide).

### FR-10 — The dock follows the running feature

1. **The ambient scan dock names the feature that is running**, with its count and current item, and its
   *open ↗* goes to that feature's page. Today it follows only *Find new & changed* and goes blank once that step
   ends.
2. **When the scan and a queued feature run at once, the dock names the scan's feature**, and the other shows as a
   small chip beside it that opens its own page (`doors-dock-feature`).
3. With nothing running, the dock behaves as it does today.
4. **Amendment, 2027-01-01 (DEB-11916): never a bare bar.** While a part of the scan's feature has not yet reported its count (its first
   seconds, or a page opened mid-run), the dock shows the run card's own line for that feature under its name, as the server worded it,
   and takes the *n/m* and the item as soon as the part reports.

### FR-11 — States

1. **Running**, **Holding for a TV** (with *Run anyway*), **Waiting** (queued work, nothing being read), **Idle**
   and **Off** each have their frame in the round, and each draws only the blocks FR-2.2 allows.
2. **Idle** shows the last run's closing sentence per part, when it ended, and the server's *next* (FR-8.1 of the
   features spec). It never shows a schedule of its own.
3. **Off** shows the header with *Off in Settings →* and the last run's sentences if there are any. Every action is
   disabled with *Off in Settings*.
4. **Offline** is the features spec's FR-7.4: every value keeps what it last had and says how old it is, and every
   control is disabled with *Reconnecting…*.
5. **Amendment, 2027-01-01 (DEB-12008): an Off page disables every action, each with its reason, and a held scan's features read Holding.**
   (a) On an Off feature *Empty*, every failed row's *Retry* and every waiting group's *Cancel* are drawn disabled with *Off in Settings.*
   (FR-11.3 already said so; only *Run now* did). *Empty* says that even when nothing waits, not *Nothing is waiting for it.* The detail's
   `waiting.cancelReason` (additive) carries it for *Cancel*. (b) While the scan holds for a TV (FR-11.1), every feature the run card's
   line shows as holding has the chip *Holding for a TV*, the TV in the server's words (`holdingText`, from that line) and *Run anyway*,
   whatever its own summary reads. (c) **A queue-only hold has no *Run anyway*:** *Run anyway* (`POST /api/pipeline/{jobId}/run-anyway`)
   lifts one scan's hold and names that scan; queued work waiting for playback is not a scan, and no route lifts the queue's hold, so the
   page draws *Holding for a TV* and *Run now* for it (FR-3.3's *Run anyway in its place* is the held scan's, not the queue's). Building
   a route that releases the queue is a behaviour change of its own and needs a spec of its own.

### FR-12 — What the server sends

1. **`GET /api/processing/{feature}/detail`** seeds the page: state, header controls and their reasons, Now, Parts,
   up to 20 failed items, up to 20 waiting groups with their counts and totals, and the run's log lines for that
   feature.
2. **`processing_feature_detail` is pushed only to a socket that has subscribed to that feature**, at most once a
   second, with the same shape and the same caps. A page subscribes when it opens and unsubscribes when it closes
   or changes feature. A reconnect re-seeds from the `GET`. No other socket receives it.
3. The existing `processing_feature` and `processing_run` events are unchanged. Activity ▸ Now still receives only
   the per-feature summary.
4. **New routes**, in the features spec's `/api/processing/…` family:
   - `GET /api/processing/{feature}/detail`;
   - `POST /api/processing/{feature}/retry` (one item, FR-6.2);
   - `POST /api/processing/{feature}/waiting/cancel` (one group, FR-7.2).
5. **Additive only.** No route, event or field anything reads today is removed or retyped.
6. **Intro & credits gets a time-left estimate** from the episodes-per-minute it already measures, sent as
   `etaSeconds` on its jobs as remux does today, and summed for the feature's Now line.
7. **Amendment, 2026-12-31 (DEB-11747): a holding feature's detail carries `holdingText`.** The Now block of a page that is holding for a
   TV (FR-11.1) says which TV is playing (*Living-room TV is playing*), in the server's words, as the feature's line on Now does. The
   field is additive and null for every other state, and the page draws nothing of its own in its place.

### FR-13 — Names and copy

1. The features spec's FR-13 holds: the product's names for features and parts, never a step id, phase, FR id or
   route on screen, and English only.
2. The door is *Open ›* (with a non-breaking space before ›). The back link is *← Activity*.
3. *The music database didn't answer.* is the only wording for that failure (FR-6.4).

## Acceptance

1. From Activity ▸ Now, *Open ›* on Music's run-card line opens Music's page in panes at 1440 px: Now shows
   *album n of m* with a bar, Parts shows all seven with their own counts or sentences, and the log shows only
   Music's lines.
2. *Open ›* on Intro & credits' *Queued work* line opens a one-column page with the season being read, *episode n
   of m*, time left once measured, waiting groups by series and season with *Cancel*, and its own job log lines.
3. *Cancel* on one waiting season removes only that season's Intro & credits jobs. File health's jobs for the same
   episodes stay, nothing running stops, and History has one entry.
4. *Retry* on a failed item runs that item again and the row moves on the server's push.
5. While Music runs in the scan and Intro & credits reads queued work, the dock names Music with its count, shows an
   Intro & credits chip, and each opens its own page.
6. At 412 px every page is one stack in the order Now → Parts → Failed → Waiting → Log, every control is at least
   44 px tall, and nothing scrolls sideways.
7. A second admin tab on Activity ▸ Now receives no `processing_feature_detail` events.
8. With the socket down, every value says how old it is and every control is disabled with *Reconnecting…*.

## Not in this spec

- *Move to front* or any other reordering of a queue.
- Per-item history across runs (the title page's Checks card already has a title's own history).
- Ravilo clients.

## Code anchors (`main` at `187a0a592`)

| What | Where |
|---|---|
| Activity ▸ Now, Queued work lines | `ui/ActivityLive.kt` (304–321) |
| The run card's feature line | `media/ProcessingActivity.kt` (282) |
| The dock | `ui/Shell.kt` (397–481) |
| The first running job kept per feature | `ProcessingRoutes.kt` (117–119) |
| Music's live match status | `MusicMatchService.kt` (181), `GET /api/music/status` |
| Music's six silent parts | `PipelineEngine.kt` (447–552) |
| Job rows, push, lane summaries | `MediaJobQueue.kt` (1572–1629, 1782) |
| `StepProgress`, items in flight | `JobEvent.kt` (38–45), `ScanTracker.kt` (167) |
| The run's log, tagged by feature | `GET /api/processing/history/{runId}` |

## Build order

1. **Backend: the feature detail.** `GET /api/processing/{feature}/detail`, the subscribed
   `processing_feature_detail` push (FR-12), Intro & credits' log filed by run and feature (FR-8.2) and its time
   left (FR-12.6), and the retry and waiting-cancel routes (FR-6.2, FR-7.2).
2. **Backend: live counts in Music's six silent parts** (FR-5.2).
3. **Design: promote the round's CSS** (`fpg-*` from `fp-round.css` § 2 into `processing.css`) for the Panes layout
   with FR-9's rules. Rannvá.
4. **Admin: the page, its doors on Now and Schedule, and the dock** (FR-1–FR-11), server-pushed state only.
