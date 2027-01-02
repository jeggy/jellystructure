# Home looks new every few days, from the same library

Task: DEB-9684

> Owner, 2026-12-21 (DEB-9684): *"Can you suggest some updated content rows and ordering on the home screen to make it
> feel like everything is new but still just keeping the same library. Also welcome to suggest changes or even new
> collections"*

Tróndur answered the owner on the task the same day with a recommended row set and order, and said that if the owner
did not reply, the team would go ahead with that order and leave out *Because you watched X* rows. This spec builds
the machinery that order needs. It changes that recommendation only where the prod counts below showed a row would not
hold up (see *What the data allows*).

> Owner, 2026-12-21 12:52Z (DEB-9684), answering the recommendation: *"Lets not remove our existing collections as of
> yet, so new collections can be added but keep the others as well. Lets build this. And maybe weekly or 3 day updates
> instead of every day. And i like the 4 in the night idea"*

**Amended before the build, 2026-12-21 (DEB-9717).** The spec had not shipped, so it was changed in place to that
answer: every row on today's layout stays where it is and shows every day, and only new rows rotate (*The recommended
layout*); the rotation turns every **3 days** by default, or weekly, as a layout setting (FR-1); the 04:00 turn stays.
The `daily` sort key became `rotating` (FR-10) because it no longer changes daily. The file keeps its name because the
build tasks cite it.

## Scope

Home today is a fixed list the admin built. It changes only when a title is added or the admin edits the layout. This
spec makes three things change **once a rotation period, per viewer**, and stay put for the rest of the period. The
period is **3 days** by default, or a week (FR-1):

1. **Which rows show.** New rows can be put in a **pool**. Each period Home shows a few rows from each pool, a
   different few each period, and cycles through every row in the pool before repeating one.
2. **The order inside a row.** A row can be sorted **rotating**: a fresh order each period, fixed for the period.
3. **The hero.** The admin can ask for up to five **rotating picks**: highly rated titles the viewer has not started.

**Today's rows stay as they are** (owner, 2026-12-21). Every row and Channel on today's layout, including the genre
rows, the custom rows and the Christmas row, keeps its place and shows every day. The rows this spec makes possible are
**added** around them. Nothing in this spec moves, hides or rotates an existing row by itself: a row rotates only if
the admin puts it in a pool or sorts it `rotating`, and the recommended layout does that only to new rows.

It also adds the facets the recommended rows need: running time, TMDB keyword/theme, series status, a vote ceiling on
the rating rule, and the viewer's own played state. Templates that split into one row per keyword or per person are
added beside the existing franchise split. A row can also get a **yearly date window**, so a seasonal row shows itself
and hides itself.

**Backend and admin only. No Ravilo client changes, and no wire change.** Every served row is an ordinary `CUSTOM` row
with a stable id, as DEB-2837's franchise rows already are. The new config fields are additive keys on
`RaviloConfig` / `RowConfig`, which every installed app ignores (`ignoreUnknownKeys`). The one new sort key is a string,
and an app that does not know it opens *See all* newest-first (`initialBrowseSort`'s `else` branch). The rotation
period is a layout setting and never reaches a client. No new `RowKind`
and no new enum value reach a client (FR-R319-3.4).

**No design round** (Bárður, 2026-12-21). The viewer sees ordinary rows and an ordinary hero. The admin additions are
fields in the row editor's existing Order section, the Home rows section's header (beside *Merge Newly Added*) and the
hero carousel's existing header. They use controls that
section already draws (the four-way seg, the *Show N* stepper, `select`, `input.input`). If a control turns out to need
a new class, it is added to `wf.css` and the round is skipped. A layout that cannot be expressed with those controls goes
back to Bárður, not into a new component.

**Home only.** Pools, rotating order, windows and rotating hero picks are honoured on Home. A collection's custom rows keep
today's behaviour. The editor does not offer these fields there, and the server rejects them there (FR-12).

**Who approved what.** The owner asked; Tróndur's reply on DEB-9684 (2026-12-21) is the recommended default, and the
owner's answer the same day (quoted above) approved the build, the 3-day-or-weekly period, the 04:00 turn and keeping
today's rows. This spec
amends Phase 225's *No "random" / "shuffle"* non-goal (see the dated amendment in
`specs/requirements/phase-225-row-order-sort-and-hand-picked-prefix.md`). It leaves Phase 269 untouched: *Recommended*
is never in a pool and never sorted `rotating` (FR-269-7).

### What exists today (HEAD `a7509562a`, 2026-12-21)

- `HomeFeedService.buildRows` serves `config.rows.filter { enabled }.sortedBy { order }`. CUSTOM rows go through
  `ConditionEvaluator.matches` and `RowOrder.resolve`. The cap is 30.
- `RowOrder.KEYS` = `added · title · year · size · rating`. Nothing is random. The only randomness on Home is
  *Surprise me* (`SurprisePicker`, unseeded).
- `feedCache` is keyed by Jellyfin user. An entry holds while `feedVer`, `cfgHash`, `allowedHash`, `continueStamp`
  and `collVer` match and it is under `FEED_TTL_MS` (5 min). **No date is part of it.**
- Heroes are the admin's curated `config.heroes` or, when that list is empty, the 5 newest titles
  (`HERO_AUTO_COUNT`). Prod has a curated list.
- `RowConfig` has `enabled`, but no window, schedule or pool. `split_by` takes only `"franchise"`.
- Facets (`ConditionEvaluator.kt:137-199`): studio, network, genre, tag, audio/subtitle language, audio codec,
  age rating, `cast_crew`, `franchise`, metadata language, `media_item`, `jellyfin_collection`, `year` (between),
  `age`, `rating` (at least, with a vote minimum), track title, `hero_item`, `content_row`. **No runtime, keyword,
  series status or played state.**
- `PlaystateCache` holds, per viewer and title, `played`, `resume_ms`, `played_pct`, `continue_episode_id` and
  more. It is refreshed every 20 s off the request path and has **no last-played date**.
- The `ai_theme` table is written only for titles that have **no TMDB keywords** (`AiRequests.wantsThemes`). Only
  the recommender reads it. The *Theme tags* AI job is off by default.

### What the data allows (prod, read-only copy, 2026-12-21)

Counted over the 853 films and series in the library (537 films, 316 series). Counts only: no title is named here.

| Candidate | Count | What it means for the layout |
|---|---|---|
| **AI themes** (`ai_theme`) | **0 rows** | The job is off on prod, and it would only cover the 61 titles TMDB has no keywords for. The "5–8 themes per title" are TMDB **keywords**: 792 of 853 titles have them. |
| TMDB keywords on ≥10 / ≥15 / ≥20 titles | 87 / 38 / 23 | Enough for months of a *Featured theme* row at one theme a period. The most frequent keywords include production trivia (`duringcreditsstinger`, `aftercreditsstinger`), so the theme list is **picked by the admin**, not generated. |
| Decades: 60s · 70s · 80s · 90s · 00s · 10s · 20s | 3 · 7 · 15 · 36 · 89 · 141 · 558 | 80s to 2010s make four rows. A *2020s* row is two-thirds of the library, so it adds nothing. 60s and 70s fall under any floor. |
| Films under 100 min / 140 min and over / no runtime | 211 / 36 / 62+ | *Short tonight* holds. *Settle in* holds at 140+. Series have no runtime, so runtime rows are films only. |
| Rated ≥7.0 / ≥7.5 / ≥8.0 (IMDb) | 274 / 171 / 98 | *Worth your evening* holds. 170 of the ≥7.5 titles have a backdrop: the rotating-hero pool. |
| "Hidden gems": ≥7.3 with under 50 000 votes | 103 (67 series, 36 films) | Holds. Needs a vote **ceiling** on the rating rule (FR-5). |
| Franchises with ≥2 / ≥3 / ≥4 titles | 35 / 16 / 7 | A 2-title row looks emptier, not newer. A franchise pool with a 3-title floor gives 16 rows, eight days at two a day. |
| Directors with ≥4 / ≥5 titles | 24 / 5 | A weekly director spotlight at a 4-title floor lasts about half a year. |
| Actors billed in the top 5 on ≥4 / ≥6 titles | 60 / 14 | Actors join the directors in the one weekly Spotlight, at its 4-title floor: 84 names, over a year and a half before a viewer sees one twice. |
| Ended series | 120 | *Series to binge* holds, before each viewer's played titles are removed. |
| Titles added more than a year ago | **59** | **"Watch it again" (finished more than a year ago) is dropped.** At most 59 titles qualify, and for each viewer it is a handful. It would also need a last-played date that `PlaystateCache` does not keep. |
| Seasonal keywords `christmas` / `holiday` | 23 / 16 | A December row holds. Prod already has a hand-made Christmas row, and it stays as it is (owner, 2026-12-21). FR-9 is there for a new seasonal row the admin adds later. |

## Requirements

### The day and the rotation period

**FR-1 — A viewer's day and the rotation period.** The server has one notion of "today" for Home: the local date in
`[general] timezone` (`ScheduleZone.resolve`, the zone the cron schedules already use), with the day turning at
**04:00** local time, so a film started at 23:30 does not change Home under the viewer at midnight. `dayNumber` = days
since 1970-01-01 of that date.

Rotation turns every **N days**, where N is the layout setting `RaviloConfig.rotation_days: Int = 3` (`@SerialName`
`"rotation_days"`). The values are **3** (the default) and **7**. Any other value is a 400: *"Rotation is every 3 or 7
days."* The rotation period is `period = dayNumber / N` (integer division), so it turns at 04:00 on the day whose
`dayNumber` is a multiple of N, on the same morning for every viewer. With N = 7 that is a Thursday, because
1970-01-01 was one. A pool may carry its own period (FR-11). The editor draws the setting as a `select` in the Home rows
section's header, beside *Merge Newly Added*: *Rotating rows change* · *every 3 days* / *every week*. An absent key
reads as 3, and `normalize()` drops 3 as absent, so a layout that never touches it saves byte-identically.

Every rotating choice below is a pure function of `(jellyfinUserId, period, ids)`, hashed with **FNV-1a 64** over the
UTF-8 bytes of the `|`-joined parts. Not `String.hashCode`, and nothing from `Random`. A restart, a cache rebuild or a
second device of the same viewer therefore gives the same Home for the whole period. Two viewers get different mixes.

**FR-2 — The cache knows the day.** `FeedEntry` gains `dayNumber`, and an entry is a hit only when it matches. The
first request after 04:00 rebuilds. This is per day, not per period, because a window (FR-9) is per date; a rebuild
inside a period gives the same rows. Nothing is pushed at 04:00: an app that stays open on Home keeps the previous
period's rows until its next refresh, and an app that shows its stored snapshot first (R212) swaps once to the new
ones, as it does for any other change (FR-R248-1).

### Facets

**FR-3 — `runtime`.** A `between` condition in minutes, inclusive. Either bound may be blank. It reads
`MediaItem.runtime`. A title with no runtime, or a runtime of 0, never matches, so a series never matches.
`valueProblem()` rejects a value that is not a whole number from 1 to 600, or a range whose minimum is above its
maximum.

**FR-4 — `keyword`.** An `is_any_of` / `is_none_of` condition over the title's **themes**: the `name` of each TMDB
keyword plus each `ai_theme` theme for that title, lower-cased and trimmed. The theme map is read into memory with the
catalog, never per request. The editor's picker lists every theme on at least three titles in the viewer-visible
library, most frequent first, with its count. `duringcreditsstinger` and `aftercreditsstinger` are left out of the
picker; they describe the film's credits, not its story. If the admin turns on the *Theme tags* job, its themes join
the picker on the next catalog load. Nothing else changes.

**FR-5 — A vote ceiling on `rating`.** The `rating` condition gains an optional third value: at most this many votes.
`["7.3", "200", "50000"]` reads *rated 7.3 or better by at least 200 voters and at most 50 000*. Blank or absent means
no ceiling, so every saved condition reads as it does today. It uses the same rule as today (IMDb, else TMDB). The
editor shows the ceiling as a third field labelled *at most … votes*.

**FR-6 — `series_status`.** An `is_any_of` / `is_none_of` condition with values `ended` and `continuing`. It reads
`sonarrStatus`. A film, and a series with no status, matches neither value.

**FR-7 — `played`, the viewer's own state.** An `is_any_of` / `is_none_of` condition with values:
- `unplayed`: the title is in `SurprisePicker.pool`'s sense untouched. For a film, not played, no resume position and
  no Continue episode. For a series, none of that on the series **or any of its episodes**. The rule is moved into one
  shared function that both `SurprisePicker` and this facet call.
- `started`: touched, not played.
- `played`: `played` is true.

It reads the requesting viewer's `PlaystateCache` map and **never asks Jellyfin** (FR-205-1). The evaluator gets the
viewer's map through `FeedCtx`. The same map is used on the seeded *See all* endpoint, so a row and its page agree. When
the viewer has **no map yet** (the cold window after a restart), a row whose query contains `played` is **left out**,
not served with every title (FR-205-3). When a stop invalidates the feed (`invalidatePlaystate`), a title the viewer just
finished leaves an *unplayed* row on the next build, like any card leaving Continue.

**Amended 2026-12-23 (DEB-10433, found by DEB-10223).** Two gaps that FR-7's cold window and Acceptance 1 and 2 left open:
- **A cold viewer's first Home waits for the maps, once.** The first Home read of a viewer with no `PlaystateCache` map or
  no Continue Watching list (the first sign-in of the day, or the first read after a restart) used to be built without
  them: no *Continue Watching*, no `played` row, and a different Discover pick, because a pool counts its candidates
  after FR-7 drops the `played` rows. A read 20 s later was right, so one viewer saw two Homes inside one period. Now
  that read starts both refreshes at once and waits for them, at most **12 s**, before it builds. *(Amended 2027-01-01,
  DEB-11796: at most 3 s, and a late warm-up pushes `home_changed`. See the amendment at the end.)* One refresh runs per
  viewer however many reads arrive; a refresh that does not finish in time keeps running and lands in the cache, and
  that viewer's next reads do not wait again for 30 s. If the maps are still absent when the wait ends, FR-7's rule above
  stands (a `played` row is left out) and the next build, once they land, replaces it as before.
- **A title just marked leaves the row on the very next read.** *(Amended 2027-01-02, DEB-11796: it leaves the row
  when the rebuild behind the answer lands, and its card shows the new state at once. See the amendment at the end.)*
  `PUT /tv/played` and `POST /tv/mark` drop the viewer's
  cached feed, rail and channel pages **before** they respond (the play-state map is already patched by then), so a client
  that reloads Home on the response builds from the new state. The slower refresh from Jellyfin and the `home_changed`
  push still follow the response, as in `invalidatePlaystate`.

Where there is no viewer (the admin's row preview, match counts, the franchise-count fill), a `played` condition is
**treated as true**. The editor puts one line under the preview: *Varies per viewer: their played titles are left
out.*

### Templates and windows

**FR-8 — Split by theme or by person.** `split_by` gains `"keyword"`, `"director"` and `"actor"`, beside `"franchise"`.
`RowOrder.problem` accepts the four values and still rejects a split on a system row.
- **`keyword`**: one row per theme named in the template's own `keyword` `is_any_of` condition. A keyword split
  without one is a 400: *"A row split by theme needs a theme condition naming the themes."* This is how the admin
  keeps production trivia out: only the themes they picked become rows.
- **`director`**: one row per person with job `Director` in `crew`. **`actor`**: one row per person in the first five
  `cast` entries by billing order. Each is limited to the template's matches.
- Each served row is a plain `CUSTOM` row with id `<template id>~<split>-<key>`. The key is the lower-cased theme with
  spaces as `-`, or the TMDB person id. The id is stable across days, so focus restore and *See all* hold. Its seed is
  the template's seed ANDed with a `keyword` or `cast_crew` condition naming that key, so *See all* on an installed app
  opens exactly that row.
- **Title.** The template's `title` with `{name}` replaced by the theme (first letter upper-cased) or the person's
  name. A template title without `{name}` gives the name alone. This applies to `franchise` too: an existing franchise
  template's title has no `{name}`, so it is served as today.
- **Order inside each row.** A keyword or person row uses the template's `sort`, including `rotating`. Pins are ignored, as
  FR-6.4 of DEB-2837 already says for splits. A franchise row stays in release order.
- **Which rows, outside a pool.** Rows with at least the pool floor's titles (FR-10) if the template is in a pool,
  otherwise at least 2. The cap is 12 rows per template, the rows with the most titles first, ties by name. In a pool,
  every qualifying row is a candidate, uncapped.

**Amended with the build, 2026-12-22 (DEB-9690).** Three things the bullets above left open, as built:
- **A person row's *See all* can hold more than the row.** The `cast_crew` condition finds a person anywhere in a
  title's cast and crew, so a director's *See all* also lists a matching title they only act in, and an actor's lists
  one where they are billed sixth or later. The row keeps the cut above. Its `seedTotalCount` is what the seed
  returns, so the *See all* tile and the page it opens agree. A theme row's *See all* is exactly the row.
- **Two named themes that give one key** (`time travel` and `time-travel`) serve one row: the first one named.
- **The editor shows the server's answer.** The row editor's *Serve as* control offers the four splits, and its
  Matches panel asks `POST /api/media/split-rows` (admin session; the row's matches, the split, the pool floor) for the
  rows the feed would build, from the same code. A `franchise` split is unchanged: uncapped, as it shipped.

**FR-9 — A yearly window.** `RowConfig.window: RowWindow?` with `from` and `to` as `MM-DD` strings (`@SerialName`
`"window"`, `"from"`, `"to"`). Absent means always. The row is served only when FR-1's local date falls between them,
inclusive. A window whose `from` is after its `to` wraps the new year (`12-15` → `01-06`). `02-29` is accepted and
matches only in a leap year. Outside its window a row is not served and is not a pool candidate. A bad date is a 400:
*"Show between needs two dates as MM-DD."* The editor draws it as two `input.input` fields under *Show between*, with
*every year* after them. The row list adds *· Dec 1 – Dec 31* to the row's summary line.

### Rotating order

**FR-10 — The `rotating` sort key.** `RowOrder.KEYS` gains `"rotating"`. The row's matches are ordered by
`FNV(userId | rowId | period | itemId)`, with `period` from FR-1, and pins first as for every key. `descending` is
ignored. The order is fixed for the period for that viewer and different in the next one. On the wire `Row.sort_by` is
`"rotating"`. Every installed app opens *See all* newest-first for a key it does not know (`initialBrowseSort`), and
that is accepted: the page is the viewer's own browse, as R253 intends. The editor's four-way seg becomes five-way:
*Rotates*. The preview orders the row as the signed-in admin would see it in this period. The row list summary reads
*a new order every 3 days*, or *every week*, after the setting.

### Pools

**FR-11 — A pool.** `RaviloConfig.row_pools: List<RowPool>` (absent = empty) with
`RowPool(id, name, shows = 2, every_days = null, min_titles = 10)`, and `RowConfig.pool: String?` naming the pool a row
belongs to. `name` is shown only in the admin. `every_days` absent means the layout's `rotation_days` (FR-1); set, it is
3 or 7 and overrides it for that pool, which is how the weekly Spotlight turns weekly under a 3-day layout. Limits:
`shows` 1–10, `every_days` absent, 3 or 7, `min_titles` 1–30. The editor lists the pools in the Home rows section's
header under the period `select` (name, *Show N*, *at least N titles*, *every* · *layout* / *3 days* / *week*, remove),
and the row editor's Order section gains *Rotates in* (a `select` of the pools, *none* first).
- **Candidates.** Every row served by the pool's member rows on this build: a plain row counts as one candidate, a
  split template as all its qualifying split rows (FR-8). Candidates are counted after visibility (allowed libraries
  and tags), after FR-7 and after FR-9's window. A candidate with fewer than `min_titles` titles is dropped.
- **Pick.** Sort the candidates by `FNV(userId | poolId | candidateId)`. Let `p = dayNumber / D` (integer division),
  where D is the pool's `every_days` or else `rotation_days`, and `n` = the number of candidates. Take `shows`
  candidates from position `(p × shows) mod n`, wrapping around the end. When `n ≤ shows`, take all `n` from that
  position, so the pool's order changes each period. A viewer therefore sees every candidate once before any repeats,
  and never the same pick two periods running unless `n ≤ shows`.
- **Place.** The picked rows are served together, in pick order, at the position of the pool's member row with the
  lowest `order`. The other member rows take no position. An empty pool takes no position.
- **Ids.** A picked row keeps its own id (or its split id), so focus restore works as it does for any row
  (FR-R248-3).

**FR-12 — What a pool, a window and a rotating order may not touch.** `RaviloConfigService.validate` rejects with a 400
and a sentence:
- `pool`, `window` or a `rotating` sort on `CONTINUE`, `NEWLY_ADDED` or `RECOMMENDED`, with *"Continue Watching, Newly
  Added and Recommended always show; they cannot rotate or have dates."* This keeps FR-225-7 and FR-269-7.
- `pool` naming no pool in `row_pools`;
- any of the three on a collection's row (`ChannelRowsConfig.items`), with *"Rotation and dates are for Home rows."*
- `rotation_days`, or a pool's `every_days`, other than 3 or 7, with FR-1's sentence.

A pool deleted in the editor clears `pool` from its members in the same save. `normalize()` drops an absent field as
absent, so a layout that never uses any of this saves byte-identically (DEB-5003 FR-6's `cfgHash` holds).

### The hero

**FR-13 — Rotating hero picks.** `RaviloConfig.hero_daily: Int = 0` (0–5; the key keeps its name, it is not on any
client). With 0, heroes are exactly today's. With K > 0, the carousel opens with K **rotating picks** for this viewer,
followed by the curated heroes, or by nothing when no curated heroes are set (the newest-titles auto mode is not used
when `hero_daily > 0`).
- **Candidates.** Films and series (never a home video or music video) that are visible to the device, have a Jellyfin
  id and a backdrop, are rated **7.5 or better** by the unified rule with at least `DEFAULT_MIN_VOTES` votes, are
  `unplayed` for this viewer by FR-7, and are not curated heroes.
- **Pick.** FR-11's cycle with the layout's `rotation_days` as its period, keyed `FNV(userId | "hero" | itemId)`. A
  rotating pick is dressed like the auto mode: no badge, no tagline, clearlogo overlay on.
- **No playstate map yet.** No rotating picks on that build. The curated heroes, or the auto mode, are served as today.
- **Range.** `RaviloConfigService.validate` rejects a value outside 0–5 with a 400: *"Rotating hero picks are 0 to 5."* A layout that leaves it at 0 saves without the key.
- **Editor.** The hero carousel's header gains a *Rotating picks* stepper (0–5) with the line *Highly rated titles this
  viewer hasn't started, new every 3 days, shown before your picks* (*every week* when the setting says so).

### Proof

**FR-14 — Tests.** `linuxX64Test`, against a fixed catalog and fixed playstate maps:
1. **The day and the period.** 03:59 and 04:00 local on the same date fall on different `dayNumber`s. With
   `rotation_days` absent (3), every build on the three days of one period gives identical rows, ids and orders, and the
   first day of the next period gives a different pool pick and rotating order. With 7, nothing changes for seven days
   and the turn falls on a Thursday. A pool with `every_days = 7` under a 3-day layout turns weekly while a pool without
   it turns every 3 days.
2. **A pool.** With 5 candidates and `shows = 2`, five consecutive periods show every candidate and never the same pair
   twice in a row. With `n ≤ shows` every candidate shows and the order rotates. A candidate under `min_titles` is
   never picked. Two viewers get different picks.
3. **Played.** An `unplayed` row leaves out a film with a resume position and a series with one played episode. It is
   left out entirely when the viewer has no map. The admin preview ignores it.
4. **Split.** A keyword split serves only the themes named in its condition, with stable ids and `{name}` titles. A
   person split respects the billing cut and the floor.
5. **Window.** `12-15`→`01-06` shows on 12-31 and 01-02 and not on 01-07. A pool candidate outside its window is not
   picked.
6. **Rejections.** Every 400 in FR-8, FR-9 and FR-12 gives its sentence.
7. **Hero.** `hero_daily = 3` puts three unplayed, rated, backdropped titles before the curated ones. They stay for the
   period and change in the next one. `hero_daily = 0` is byte-identical to today.
8. **Unchanged.** A layout with no pool, no window, no rotating sort and no `rotation_days` key serves byte-identical
   rows to today, every day (every existing feed test unchanged), and saves byte-identically.
9. **The wire.** FR-R319-3's installed-app decode tests stay green. A served pool row, split row and rotating row decode
   as `CUSTOM` in the floor app's DTOs.

## The recommended layout (an admin act after the build, not code)

This is Tróndur's order from DEB-9684, adjusted to the counts above and to the owner's answer of 2026-12-21. It is set in
the admin on the global layout, by whoever Tróndur names. The titles are the owner's to word; the ones here are
placeholders.

**Every row on today's layout stays where it is, as it is, and shows every day**: Continue Watching, Newly Added,
Recommended, the genre rows, the custom rows, the existing franchise split, the Christmas row, and every Channel. None
of them goes into a pool, gets a window or is re-sorted. The new rows below are **added** at the points named, and
everything else keeps today's relative order. `rotation_days` stays at its default, 3.

| Where | New row | How |
|---|---|---|
| Directly after Continue Watching | *Featured theme* | pool `Themes` (shows 1, floor 10): one keyword-split template over about 25 hand-picked themes from the FR-4 picker, sorted `rotating` |
| Directly after Newly Added | *Worth your evening* | rating ≥ 7.5, `played` is `unplayed`, sorted `rotating`, 20 titles |
| Next | *Discover*, two rows | pool `Discover` (shows 2, floor 10): 80s, 90s, 2000s and 2010s by `year`, *Hidden gems* (rating ≥ 7.3, ≤ 50 000 votes, unplayed), *Series to binge* (series, `ended`, unplayed), *Settle in* (runtime ≥ 140). Only new rows; no existing custom row is in it |
| Next | *Spotlight* | pool `Spotlight` (shows 1, `every_days` 7, floor 4): a director split and an actor split, both at the pool's floor of 4. `{name}` titles such as *Directed by {name}* and *Starring {name}* |
| Next | *Short tonight* | films, runtime 1–99, unplayed, sorted `rotating` |
| — | Hero | `hero_daily = 2` in front of the curated heroes |

**Amended 2026-12-22 (DEB-10226, DEB-10227).** The *Spotlight* row used to read *an actor split at floor 6*, and the
data table said *An actor spotlight holds at 6*. That cannot be built: FR-11 gives `min_titles` to the pool, not to a
member row, so every member of `Spotlight` is cut at the pool's 4. Viti found it while setting the layout (DEB-10224).
Tróndur's decision on DEB-10226: the actor split *Starring {name}* joins `Spotlight` at the pool's floor of 4. There is
still one spotlight row a week, taking turns by FR-11's per-viewer pick across 84 candidates (24 directors and 60 actors,
see the data table). A second, actor-only pool at floor 6 was not added, because two spotlight rows side by side every
week would change the shape of Home. No FR changed.

Dropped from Tróndur's order by the owner's answer: moving Recommended to second, a pool of the existing franchise
split, a weekly pool of the genre rows, existing custom rows in the rotation, and a window on the Christmas row. Each of
those touches a row that exists today. The admin can still do any of them later with the same fields.

## Non-goals

- **No *Because you watched X* rows.** Phase 269's non-goal and DEB-5841 stand. Tróndur put this to the owner on
  DEB-9684, and leaving them out is the default.
- **No *Watch it again*.** See the data table: 59 titles are old enough, and the date is not kept. Revisit when the
  library has a longer history.
- **No AI job is switched on by this spec.** FR-4 reads `ai_theme` if the admin ever turns *Theme tags* on. It covers
  the 61 titles without TMDB keywords and is not needed for any recommended row.
- **No change to an existing row or Channel.** The owner keeps them all for now (2026-12-21). New rows are added beside
  them.
- **No daily rotation.** The shortest period is 3 days (FR-1). The 04:00 day still matters for windows (FR-9).
- **No new client strings, no new row kind, no wire field.** Rows are served as `CUSTOM`. A rotating row's *See all*
  opening newest-first is accepted (FR-10).
- **No rotation inside collections, and no seasonal heroes.** FR-12 keeps this to Home rows. A curated hero has no
  window in this spec.
- **No per-viewer layout editing.** Pools live in the layout; a per-user layout override can carry its own like any
  other row field.

## Acceptance

1. Two viewers open Home on the same morning and see different theme, *Discover* and Spotlight rows. Each sees the same
   Home on a second device, after a server restart, and on the next morning inside the same period. On the morning a
   period turns, after 04:00, both see different picks.
2. A viewer finishes a film that was in *Worth your evening*. On the next Home load it is gone from that row.
3. A row given the window `12-01` → `12-31` is gone in January without anyone editing the layout, and back on
   1 December.
4. An app built before this spec, with nothing upgraded, shows every new row as an ordinary row and opens its *See all*.
5. A layout that uses none of this serves Home exactly as before. With the recommended layout set, every row that was
   on Home before it is still there, in the same relative order, every day.

## Build order

One engineer, each piece `blocked` by the one before:

1. **The day, the rotation period setting, rotating order, windows and pools** (FR-1, FR-2, FR-9, FR-10, FR-11, FR-12,
   and tests 1, 2, 5, 6 and 8). This works with today's facets (`year` decades, `rating`, genres), so new decade rows
   in a pool can rotate on Home after this piece alone.
2. **The four catalog facets** (FR-3, FR-4, FR-5, FR-6) with their editor fields and pickers.
3. **The `played` facet** (FR-7, test 3): `FeedCtx` carries the viewer's map, the seeded *See all* path reads it too,
   and the `SurprisePicker` rule is shared.
4. **Theme and person splits** (FR-8, test 4).
5. **Rotating hero picks** (FR-13, test 7), then test 9 over the whole set.

QA after piece 5: one viewer on a TV and one on a phone, against Acceptance 1–5, on the last morning of one period and
the first morning of the next (with the default 3, the morning whose `dayNumber` is a multiple of 3). Acceptance 3 is
proved by test 5, not on a device.

## Amendment 2027-01-01 (DEB-11796) — the cold-viewer wait is 3 s, and a late warm-up pushes

The owner, on DEB-11796: *"This loaded very slow. I don't like it this slow.."* (the Mac's Home as skeletons for over
10 s). The 12 s wait above outlasts every Compose client's 10 s request timeout (`RaviloRootActuals.kt:64-68` on
desktop), so a cold viewer's first read could never be answered in time. The client gave up, retried, and drew
skeletons throughout.

The DEB-10433 bullet now reads:
- The wait is at most **3 s**. The refreshes keep running past it and land in the cache, as before, and the 30 s
  "don't wait again" window is unchanged.
- When a refresh that outlasted the wait lands, the server sends that viewer `home_changed` (R248). So the Home built
  without the maps is replaced at once, not when the feed next goes stale.
- One viewer can still see two Homes in a row: the one built without the maps, then the pushed one. That is the price of
  answering in time. It lasts seconds, where before the rows changed on the next read, up to 5 minutes later.

Specified and built as FR-3 of [Home answers at once](home-answers-at-once.md).

## Amendment 2027-01-02 (DEB-11796) — a mark rebuilds behind the answer

Measured on prod on 2027-01-01 (DEB-11796): 142 of the day's 363 Home answers over 1 s began within 30 s of a `PUT
/tv/played` or `POST /tv/mark`. The drop before the response made the client's reload build Home while it waited, about
5 s, and every other device of that viewer did the same on the push.

The DEB-10433 bullet on marks now reads:
- `PUT /tv/played` and `POST /tv/mark` patch the play-state map before they respond, as before. Then they start a
  rebuild of the viewer's feed, rail and cached collection pages behind the answer, and drop nothing.
- A client that reloads Home on the response gets the previous rows with the title's new state on its card: the
  watched mark or progress comes from the play-state overlay at once.
- The title leaves (or joins) its rows when the rebuild lands, and `home_changed` is sent then. That's seconds later,
  and the re-pull is answered from the cache.

Specified and built as FR-5 of [Home answers at once](home-answers-at-once.md).

