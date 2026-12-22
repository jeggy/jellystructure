# Phase R346 — Specials sort first on the series page

> Found 2026-10-01 in R343's dev review, by reading the code. Owner, the same day: spec it now, fix it later.

## Scope

Written 2026-10-01 (dev-authored), from R343's dev review (item 2) against `main` `44e26871`. **Amends** R150-2 (which
season a series opens on) and R84's watched counts. **Used by** R343 (*the episodes that count*). One FR (FR-R346-5)
fixes the episode-code spelling on the viewer's screens. **Amended 2026-12-20 (DEB-6831)** with FR-R346-6 and
FR-R346-7: a file Jellyfin does not have yet is left off the viewer's page, and its Jellyfin id is filled in within
minutes. **Amended 2026-12-22 (DEB-10231)** with FR-R346-8: a file Auto-fetch places gets its row at placement.

## What happens

On a series with specials, the page treats Season 0 as the first season:

- **It opens on Specials** when any special is unwatched, even if the viewer is halfway through Season 2.
- **Play can start a special.** With nothing in progress and no Continue watching entry (a series nobody has started,
  or one whose next-up Jellyfin can't name), the button reads *Play · E1* and plays the first unwatched special.
- **The watched counts include specials.** *{w} of {n} episodes watched* counts them, so a viewer who has seen every
  episode but not the specials never sees the series as finished.

## Why it happens

1. `DetailService.kt:135` builds the season list as `uniqueEpisodes.map { it.seasonNumber ?: 0 }.distinct().sorted()`.
   Season 0 sorts first, and an episode with **no** season number is filed under 0 as well.
2. Three client paths walk that list in order:
   - the opening season: the first season with an unwatched episode (`SeriesDetailScreen.kt:295–303`);
   - the Play fallback: `allEps.firstOrNull { not played }` (`:330`), where `allEps` starts with the specials;
   - `watchedCount` over every episode (`:313`), shown on the hero (`:470`).
3. A catalog row with no Jellyfin item gets a path as its id (`DetailService.kt:165`, `"${ep.path}#…"`). It can never
   be played or ticked, but it still counts as an unwatched episode.
4. The server already has the right rule for its own next-episode: `MediaStore.nextEpisodeAfter`
   (`MediaStore.kt:679–690`) skips season 0, needs a Jellyfin id, and orders by season, episode, part. The client
   never got the same rule.

## Requirements

**FR-R346-1 — The episodes that count.** One helper in `ravilo-ui`: an episode counts when its season index is ≥ 1 and
its id is a Jellyfin id (not a path). The watched counts, the opening season and the Play fallback use it, and so does
R343 (finished, the 9+ count, Start over, the shuffle set).

**FR-R346-2 — The server lists Specials last.** `getSeriesDetail` orders the seasons 1, 2, … and puts Season 0 after
the last one. Installed apps take the first unwatched season and episode in list order, so this alone fixes the
opening season and the Play fallback for them, with no app update. No field changes: `Season.index` still says 0.

**FR-R346-3 — The opening season and the Play fallback skip specials.** The page opens on the first season (index ≥ 1)
with an unwatched counted episode, else on Season 1 (R343), and on Specials only when the series has nothing else. The
Play fallback is the first unwatched counted episode. A special the viewer has **started** still resumes: an
in-progress special and R306's `continue_episode_id` keep their place ahead of the fallback.

**FR-R346-4 — The counts are counted episodes.** *{w} of {n} episodes watched* counts counted episodes only. The
Specials pill keeps its own ✓ / partial badge (R151), counted over its own episodes.

**FR-R346-5 — Episode codes are S01E05 on every viewer screen.** The house spelling is S01E05, and a range is
S01E01–E03. The viewer's screens print other spellings today:
- the series page and the player: `S1 · E5` and `S1E5` (`SeriesDetailScreen.kt:168–178`);
- the Continue watching badge on Home: `S1:E5` (`HomeScreen.kt:609`);
- Upcoming and its detail: `S1·E5` (`UpcomingScreen.kt:425`, `UpcomingDetailScreen.kt:191`);
- the next-up label the server builds for Continue watching: `S1E5` (`EpisodeSpan.kt:17`);
- the play push's kicker for a screen: `S1 · E5` (`MediaStore.kt:665`, `:689`).

Put one formatter in `shared` (season, episode, optional range end → `S01E05` / `S01E01–E03`) and use it at every
site above. The admin's own codes (already padded) are not in scope. The strings are display text, not wire values,
so an older app on a newer server just shows the new spelling.

## Amended 2026-12-20 (DEB-6831): a file Jellyfin does not have yet is not on the viewer's page

Found by QA on DEB-6456 (2026-12-01, prod `v1.76-92-g4b70ffbd6`), on a newest-first programme that Auto-fetch numbers
by `datetime`. 5 of its 8 cards had no Jellyfin item. One was the bulletin from 30 Nov 21:00, still unmatched at
1 Dec 15:01Z, so this is not a lag of minutes. Tapping one sent its path id to `/api/tv/playback/start`, which answers
`403 Item not visible to this device` (`PlaybackService.requireVisible`), and the player said *Not available on this
profile*. *Play newest* skipped those cards (FR-R346-1), so the rail's first card and the button named different
bulletins, and on Ravilo Web the rail opened one card in. What is true today #3 said such a row "can never be played";
this spec never said what a viewer should see of it.

**Why the row exists.** Jellyfin is not slow: told `Created` by path (auto-fetch FR-6.7), it lists the file 50–60 s
later (measured on 12.1, DEB-1009). The row is ours. A scan builds a series' episodes from the files on disk and takes
each Jellyfin id from Jellyfin's episode list at that moment (`Scanner.scanSeries`, R82; season and episode, then path,
Phase 152). A file Jellyfin has not listed yet gets `DetailService`'s path id. Nothing fills that id in until the next
thing that rescans the series: a Jellyfin `ItemAdded` webhook for that series (Phase 165) or a scheduled scan. A
programme that airs several times a day places files between scans all day.

**FR-R346-6 — A viewer is never shown an episode that cannot play.**
- `GET /api/tv/series/{id}` leaves out every file where no episode has a Jellyfin item. It also leaves out a season,
  Specials included, that has no file left.
- A multi-episode file stays whole when any of its episodes has an item (R179).
- This is the server's rule. Every installed app gets it without an update: the TV, phone, web and desktop apps, the
  Cast sender and `ravilo-screen`. The wire's shape is unchanged: no field is added, removed or retyped. The list is
  only shorter.
- The client's `isCatalogOnly` guards stay, for an app talking to an older server.
- With the rule in place, the rail's first card on a newest-first series is the episode *Play newest* plays (FR-4 of
  `a-newest-first-series-lists-and-plays-its-latest-episode.md`). A tap never reaches the 403, so *Not available on
  this profile* keeps its one meaning: the profile's scope (R237, R280). No new message is added.
- The admin's series page is unchanged. It lists every file on disk, matched or not.

**FR-R346-7 — A file Jellyfin has is matched within minutes.**
- **The loop.** Every 2 minutes, for each series with an episode whose file is on disk and that has no Jellyfin id,
  the server asks Jellyfin once for that series' episodes. It fills in each id it can match by the scan's own rules:
  season and episode, then path.
- **Which episodes it looks at** (clarified 2026-12-20, from DEB-9562's prod read). The loop considers only a file
  that has a season and an episode number and is not a duplicate copy (`DuplicateEpisodes`' extra: a second file on
  the same season and episode). On prod, every episode with no Jellyfin id on 12-20 was one of these. A duplicate's
  id belongs to the other file, and filling it would give two cards one Jellyfin item. A file with no number, such as
  one in an `Extras/` folder, is never listed by Jellyfin as an episode. Neither kind costs a request, a re-notice or
  a warning. FR-R346-6 still leaves both off the viewer's page, because neither has a Jellyfin item.
- **What it changes.** Only the id. It probes no file, asks TMDB nothing and writes no NFO. A series with no unmatched
  episode costs no request.
- **No memory of its own.** The loop rereads the store on every tick and keeps no queue, so an episode that is removed
  or rescanned in the meantime needs no cleanup (FR-314-21's *asserted, never remembered*).
- **A file Jellyfin still lacks after 15 minutes.** The server tells Jellyfin again, once, by path (`Created`, the call
  auto-fetch FR-6.7 uses). A dropped notice heals no other way before the next scan.
- **After an hour unmatched.** One Activity warning names the series and the file, once per file.
- An Auto-fetch bulletin is therefore on the viewer's page about 1 to 3 minutes after it is placed (Jellyfin's
  50–60 s, then the next tick).

**FR-R346-8 — A file Auto-fetch places has its row from placement** (amended 2026-12-22, DEB-10231). DEB-10231 found, on
prod after a KVF run, that the placed file was on neither the viewer's page nor the admin's list 16 minutes later, and
Jellyfin had it. The loop of FR-R346-7 only fills an id on an episode the store already has, and the store had no row:
the hand-off Auto-fetch FR-6.7 promises (*handed to the single-title run every new episode gets*) rode only on Jellyfin's
webhook, and no webhook came for that file. So the hand-off is the server's own now:
- **At placement.** When Auto-fetch has placed a file (or replaced one) and told Jellyfin, the server runs the same
  single-title ingest the webhook runs, on the series the file's path sits under, if the store has that series. The
  ingest builds the episode list from the files on disk, so the row exists **before Jellyfin has the file**, with no
  Jellyfin id. A webhook that does arrive later finds the same series and changes nothing the ingest did not.
- **Then FR-R346-7.** The loop fills the id once Jellyfin lists the file, so the file is on the viewer's page about 1 to
  3 minutes after placement, and in the admin's list from placement (acceptance 5).
- **A series the store does not hold** is left for the scan, as the webhook leaves it.
- The wire is unchanged.

**Acceptance (DEB-6831):**
1. On the `datetime` programme, a newly placed bulletin is not on the series page, and is on it within 5 minutes of
   placement. This holds on a new app and on an app installed before this change.
2. On that page the rail's first card is the bulletin *Play newest* names, and on Ravilo Web the rail opens at its
   start.
3. No card on any series page answers *Not available on this profile* because its file is not in Jellyfin yet.
4. A multi-episode file is still one card, as before.
5. The admin's series page lists the placed file before Jellyfin has it, as before.

**Tests (`linuxX64Test`):**
- FR-R346-6: a file with no Jellyfin item is left out; a season of only such files is left out; a multi-episode file
  with one matched part stays whole; `WireCompatTest`.
- FR-R346-7:
  - an id filled by season and episode, and by path;
  - nothing else on the episode changes;
  - no Jellyfin request while every episode is matched;
  - one re-notice at 15 minutes, and one warning at an hour.
- FR-R346-8: the series a placed path sits under is found (longest folder wins, a sibling folder that shares a name
  prefix is not it, a series of another kind is not); a path under no stored series hands off nothing.

## Out of scope

Where Specials are listed in the admin · a special's own placement between episodes (Jellyfin's *airs before* data) ·
R343's own changes.

## Acceptance

1. A series with three seasons and an unwatched Specials folder, watched to S02E04: the page opens on Season 2, and
   Play reads *Resume* or *Play · S02E05*, never a special.
2. A series nobody has started that has specials: the page opens on Season 1, and Play reads *Play · S01E01*.
3. A series with every episode watched and the specials not: *{n} of {n} episodes watched*, and R343 treats it as
   finished.
4. The Specials pill is the last pill, after the last season.
5. A special stopped half-way still offers *Resume* on the page.
6. Every code on the series page, the player, Home's Continue watching and Upcoming reads S01E05 / S01E01–E03.

## Build notes (2026-10-01)

Built 2026-10-01 (on `main` `f5d2b22b`), with R343 and R347 in the same stream. Not deployed, not device-tested.

**What was built**

- **FR-R346-1** — `ravilo-ui/.../screens/SeriesEpisodes.kt`: `countedEpisodes` (season index ≥ 1, an id that is not
  a catalog path — `isCatalogOnly()` = starts with `/` or holds `#`, the shape `DetailService` gives a row with no
  Jellyfin item), `seriesFinished`, `openingSeasonIndex`, `primaryEpisodeId`, `seriesStarted`. The server has the
  same rule as `countedEpisodes(List<model.Episode>)` in `DetailService.kt` (R343's 9+ count).
- **FR-R346-2** — `getSeriesDetail` orders the seasons 1, 2, …, 0. `Season.index` is unchanged.
- **FR-R346-3** — the page opens on the first season of index ≥ 1 with an unwatched counted episode, else Season 1,
  Specials only when alone; the Play fallback is the first unwatched counted episode. The Continue Watching
  episode and any in-progress episode (a started special included) keep their place ahead of it.
- **FR-R346-4** — *{w} of {n} episodes watched* counts counted episodes. The Specials pill keeps its own badge.
- **FR-R346-5** — `shared/.../tv/EpisodeCode.kt` `episodeCode(season, episode, end?)` → `S01E05` / `S01E01–E03`,
  used by the series page (kicker, button, resume line), the player (its kicker and rail come from the page),
  Home's Continue Watching badge, Upcoming and its detail, the server's Continue Watching next-up label
  (`EpisodeSpan.code`) and the play push's kicker and next kicker (`MediaStore.resolvePlayPush` /
  `nextEpisodeAfter`, which now also name a multi-episode file's range). The admin's own codes are untouched.

**Beyond the FRs, from acceptance 1–2:** the primary button names the episode it plays — *Play · S01E01* on an
unstarted series, *Resume · S02E05* once begun — instead of the literal *Play · E1* (whose target already was the
right episode). *Resume* means the series has a watched or in-progress counted episode, or the target is in progress.

**Verified:** `SeriesEpisodesTest` (ravilo-ui common: counts, finished, opening season, the fallback never a special,
a started special resumes); backend `SeriesDetailMultiEpisodeFileTest` (*Specials are listed after the last season*;
the span codes now `S01E01–E03`) and `PlayPushResolverTest` (kickers `S02E07`); `SeriesDetailFocusTest` reads
*Play · S01E01* on the page. Compiles: backend, Android, desktop, web, receiver.

**Needs a device:** acceptance 1–6 on a series with a Specials folder (Pixel 9 and a TV): the opening season, the
button, the counts, the pill order, a half-watched special's *Resume*, and the codes on Home / Upcoming / the player.
An installed (older) app gets FR-R346-2's fix from the server alone.
