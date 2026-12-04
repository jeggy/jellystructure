# The next episode is the one that has not arrived yet

Task: DEB-7410

## The ask

The owner, 2026-12-04, on a screenshot of a series' detail page. The series has one new episode a day. Episodes 1–3
were in the library; episode 4 was due that day and had not arrived. The hero read *"Next episode · S01E05 · airs
<tomorrow>"*. Paraphrased: while today's episode has not arrived, the line should name today's episode and today's
date. Once it is in the library, the line may move on to tomorrow's. If the day passes and it still has not
arrived, the line may move on too.

## Scope

The choice of *which* episode is "next" for a continuing series. That one choice feeds three readers, and all
three follow this spec without further change: the series-detail hero line (`SeriesDetail.next_airing`), the
poster tile's upcoming badge (`upcoming_episode` and `upcoming_air_utc`, DEB-1478), and the scheduler's
"actively airing" tier (`isActivelyAiring`, FR-181-2). The wire does not change, and neither do the line's words or
its layout.

**What this supersedes.** R149 (`phase-R149-sonarr-next-airing.md`, pruned in `d3b24ab8`; read it with
`git show d3b24ab8^:specs/ravilo/requirements/phase-R149-sonarr-next-airing.md`) defined the line as Sonarr's
*"next-monitored-episode"*. The code reads that as monitored, airing today or later, and **no file in Sonarr**
(`ArrEpisode.hasFile`). This spec replaces Sonarr's file flag with jellystructure's own library as the test of
"has it arrived". Everything else R149 says stands: gated on Sonarr being configured and the series not ended, no
source attribution, the date drawn UTC-pinned.

**Not in scope.** Saying *"airs today"* instead of the date. The owner offered the date as acceptable. The
viewer's own time zone as the day boundary is also out of scope: the server's "today" stays the UTC date, as it is
for the tile badge's safety net. Both are separate asks if the owner wants them.

## Today

`SonarrEnrichService.applyEnrichment` picks:

```kotlin
episodes.filter { ep -> ep.monitored && !ep.hasFile && ep.airDateUtc != null && ep.airDateUtc.take(10) >= todayPrefix }
        .minByOrNull { it.airDateUtc!! }
```

`hasFile` is Sonarr's view, not the viewer's. Sonarr sets it as soon as it imports a file. The viewer only sees
the episode once Jellyfin has it and jellystructure has scanned it into `MediaItem.episodes`. An import fires the
*arr webhook, and `RealtimeIngestService` then rescans the series and calls `enrichOne`. If Jellyfin has not
listed the file yet, the rescan returns the series without it, but Sonarr already says `hasFile`. The pick then
skips the missing episode and names tomorrow's. The same thing happens when an imported file never becomes
playable. Either way the line skips an episode the viewer cannot play.

The screenshot fits only this explanation. The hero printed the stored UTC date of the episode after the missing
one, and that date was tomorrow. Today's episode therefore had a UTC air date of today, which passes the date
filter, so it was dropped by `monitored` or `hasFile`. The builder confirms which from Sonarr's episode list
before closing. If it was `monitored`, this spec does not fix the ask and the task goes back to its author: an
unmonitored episode will never be fetched, so naming it would promise something that never arrives.

## Requirements

**FR-1 — "Next" is the earliest episode the library does not have yet.** The next episode of a continuing series
is the monitored Sonarr episode with the earliest `airDateUtc` whose UTC air date is today or later, **and whose
season and episode number are not among the series' `MediaItem.episodes`**. Sonarr's `hasFile` no longer takes
part. A multi-episode file counts for every episode it holds, because Phase 149 already models such a file as one
`Episode` per part. When no episode qualifies, the fields are cleared exactly as they are today.

**FR-2 — The pick reads the series being written.** `enrichOne` decides FR-1 against the `MediaItem` it is
handed: the freshly merged item in realtime ingest, a rescan and a title refresh. It never decides against the
stored copy. `enrichAll` decides against the stored item, as it does today. The line therefore moves to the
following episode as soon as the arriving episode's ingest writes the series. No new timer, no new job.

**FR-3 — A missed day moves on at the next pass.** If the day passes and the episode still has not arrived, the
first enrichment pass after the UTC date changes picks the following episode under FR-1. That pass is the
scheduled scan's `enrichAll` or any ingest. Nothing new is added for this.

**FR-4 — The choice is a pure function.** The selection in FR-1 lives in one pure function, testable without
Sonarr or a store. Its inputs are Sonarr's episodes, the library's (season, episode) set and today's UTC date. It
returns the chosen episode or `null`.

## What the code makes cheap or expensive

Cheap. `applyEnrichment` already receives the item, and the item already carries `episodes`. The change is the
filter's predicate, plus pulling the filter out into FR-4's function. There is no wire change, no migration and no
client build. The deploy fixes every installed app, because they all draw what the server sends. The first
enrichment pass after the deploy corrects stored values.

The scheduler side effect is intended. While today's episode is missing, the series stays in FR-181-2's
"actively airing" tier, which keeps it on the 24-hour floor. Today that tier applies anyway whenever any later
episode is scheduled.

## Acceptance

1. A `linuxX64Test` of FR-4's function, with a fixed "today", covers:
   - E04 airs today, Sonarr says `hasFile`, the library lacks it → E04.
   - E04 airs today and is in the library → E05.
   - E03 aired yesterday and is missing, E04 airs today and is missing → E04.
   - E04 aired yesterday and is missing, E05 airs today → E05 (FR-3).
   - One library file holds E04 and E05 → E06.
   - An unmonitored episode is never chosen.
   - Nothing qualifies → `null`.
2. The existing backend tests stay green, including DEB-1482's test that `upcoming_air_utc` is present exactly
   when `upcoming_episode` is.
3. On prod after the deploy (QA), on a continuing series whose episode due today has not reached the library: the
   detail hero says *Next episode · <that episode> · airs <today>*, and its poster badge names today. After the
   episode arrives and its ingest has run, both name the following episode.
