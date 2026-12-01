# A season takes its episodes from another series

Task: DEB-6713

> Owner, 2026-12-01 (DEB-6713): *"You fix this. This should be one series. Please fix it properly. Probably needs
> moving files around and making sure sonarr uses one folder for it."*

The owner sees two tiles in the library for one show: its winter run and its one-off summer run. TMDB and TVDB list
them as two separate series. The owner wants one series in one folder, and Sonarr managing that folder.

This spec uses two stand-in series:
- *Advent Stars*, TMDB 1001, with seasons 1–3. Season 3 is airing now, and Sonarr imports it one episode a day.
- *Summer Stars*, TMDB 2002, a summer spin-off of 24 episodes. On TMDB it is season 1 of its own series.

After the merge, *Summer Stars* is season 2026 of *Advent Stars*.

## Scope

An admin can say that one season of a TV series takes its episodes' metadata from another TMDB series. That is a
series id and a season number on TMDB. Every TMDB read for that season then goes to the source: titles, plots, air
dates, stills, guest stars and the season poster. The setting survives every rescan, as an admin's season name does.

This is what lets a library merge two series that TMDB keeps apart. Without it, the merged series loses the metadata of
the season TMDB doesn't list.

The work is in the backend only. It adds one route, one field on the admin read, and one stored field. No Ravilo client
changes, and no admin UI: this is a rare operator step and the route is enough (see *Non-goals*).

**Builds on** [An admin names a season](../ravilo/requirements/an-admin-names-a-season.md) (DEB-5321). Its FR-9 says
how a name behaves through a merge. That holds unchanged here, and a merged season is named with its route.

## What is true today (verified 2026-12-01, `main` `b6019234c`)

- **One TMDB id per series.** A full scan takes the series' TMDB id from Jellyfin's provider ids, or else from a title
  search (`media/Scanner.kt:624-625`). Every episode is fetched as `(seriesTmdbId, season, episode)`. Nothing maps a
  season to another series, applies a season offset, or uses an episode group. The only per-season settings are
  `seasonNameOverrides` (`model/Media.kt:307`) and `newestFirst` (`:395`).
- **The TMDB reads keyed by season.** Each one passes the series' own TMDB id:
  - the full scan's details and credits: `Scanner.kt:746`, `:759`;
  - the season sync: `Scanner.kt:1153`, `:1160`;
  - the per-season metadata pass: `Scanner.kt:1297`;
  - *Re-pull from TMDB*: `Scanner.kt:1441`;
  - the season-poster candidates: `server/routes/MediaRoutes.kt:910`;
  - the per-episode credits refetch: `MediaRoutes.kt:2026`;
  - the season-poster download: `media/ArtworkDownloader.kt:256`.
- **What a season TMDB doesn't have becomes.** The details fetch answers null, and each field then falls back to the
  stored episode, which is looked up by `(season, episode)` on the same item (`Scanner.kt:733`, `:783-791`). Episodes
  moved in under a new number have no stored episode, so title, plot, air date and TMDB episode id are all null.
  `NfoWriter.buildEpisodeDetailsBlock` (`nfo/NfoWriter.kt:177-229`) then writes an `.nfo` holding only `<season>` and
  `<episode>`. That file overwrites the one moved in with the episode: there is no lock and no "file exists" check for
  episode NFOs (`NfoWriter.kt:125-151`).
- **Specials are not a home for a run.** Season 0 is listed last, never counts for Continue, Shuffle or the next
  episode, and nothing follows a special (`tv/DetailService.kt:140-142`, `:394`; R346). A 24-episode run filed as
  Specials would lose Continue and autoplay. So a merged run takes a numbered season.
- **Storage precedent.** `seasonNameOverrides` is carried across a rescan at both store write choke points by
  `preserveSeasonNameOverrides` (`media/SeasonNames.kt:21-28`). Its route writes with that guard off
  (`server/routes/SeasonNameRoutes.kt:60-80`).

## Requirements

**FR-1 — The stored source.**
- `MediaItem` gains `seasonSources: Map<Int, SeasonSource>`, empty by default. `SeasonSource` is
  `{ tmdbSeriesId: Int, tmdbSeason: Int }`.
  - The key is jellystructure's season number, `Episode.seasonNumber`. It must be 1 or more.
  - The map is stored in the item's JSON. It needs no migration.
- The map belongs to the admin. No scan, season sync, Auto-fetch, re-pull or Jellyfin refresh writes it.
- Both store write choke points carry it onto the fresh item, the way `seasonNameOverrides` is carried, unless the
  write is FR-4's route.

**FR-2 — One function says where a season's TMDB data lives.**
- One server function takes a series and a season number. It returns the TMDB series id and the TMDB season number to
  read:
  - the season's `SeasonSource`, when it has one;
  - otherwise the series' own TMDB id and the same season number, as today.
- Every TMDB read keyed by season calls this function. That is each site listed under *What is true today*. Nothing
  else pairs a series' TMDB id with a season number.
- The episode number is passed through unchanged. Episode *N* of the merged season is episode *N* of the source season.

**FR-3 — What a sourced season gets.**
- Each episode's title, plot, air date, runtime, still, TMDB episode id, guest stars and episode crew come from the
  source episode, in the series' language order, as for any other episode.
- The season poster comes from the source season's posters.
- The episode `.nfo` is written with those values, by the existing writer. Its `<season>` is the merged series' season
  number, not the source's.
- The series' own metadata, cast and artwork are unchanged. The main cast inherited into an episode `.nfo` is the merged
  series' cast, as today. The source series' main cast is not merged in.
- A sourced season is a normal numbered season everywhere else. Continue, Shuffle, Next up and the season picker treat
  it like any other.

**FR-4 — The admin sets it.**
- `PUT /api/media/{id}/season-sources/{season}` with `{"tmdb_id": 2002, "season": 1}`. It uses the same admin auth as
  the other `/api/media/{id}` routes.
  - It may be sent **before any episode is in that season.** This lets the source be set before the files are moved,
    so the first scan after the move already reads the source. This differs from the season-name route, which refuses
    an empty season.
  - Before storing, it checks that TMDB has that series and season. It refuses with 409 and TMDB's answer when TMDB
    doesn't.
  - It refuses with 400 an item that is not a TV series, a season below 1, and a body without both numbers.
- `DELETE /api/media/{id}/season-sources/{season}` clears the source. The season then reads the series' own TMDB data
  again.
- Each change records one media-history line, `season_source_set`, with the season, the new source and the old one.
- Setting or clearing a source queues the item's metadata pass for that season, as *Re-pull from TMDB ▸ One season*
  does today. That way the episodes already there take the source's metadata without waiting for the hourly scan.
- It answers with FR-5's list.

**FR-5 — The admin's read.**
- `GET /api/media/{id}` for a TV series gains `season_sources`, added beside the item the way `season_names` is. It is
  a list in season order, such as `{"season": 2026, "tmdb_id": 2002, "tmdb_season": 1, "tmdb_name": "Summer Stars"}`.
  `tmdb_name` is TMDB's series name, kept when the source was set.
- When the series has no source, the list is empty. This is an added field. No client reads it yet.

**FR-6 — A source belongs to its series and its number.** This follows the season-name spec's FR-9.
- The source is keyed by the series' item and the season number, and by nothing else.
- When Jellyfin removes a series and adds it back as a new item, the new item starts with no sources.
- A season that loses all its episodes keeps its source. The source applies again when episodes come back under that
  number.

## Non-goals

- An admin control on the Episodes tab. This is a rare operator step and FR-4's route is enough. If merges become
  common, the control is its own task and goes through a design round.
- Mapping episode numbers: no offsets and no reordering. A source season with a different episode count still matches
  by number.
- Reading a source from TVDB, or from an Auto-fetch page.
- Merging the source series' main cast, genres or artwork into the merged series.
- Telling Sonarr anything. Sonarr keeps managing the seasons TVDB lists for the merged series. A sourced season's
  number is one TVDB doesn't list, so Sonarr leaves its files alone (see *The merge on DEB-6713*).

## Verification

- **Server unit** (`linuxX64Test`, a new `SeasonSourceTest`):
  - *Advent Stars* has a source on season 2026: `{2002, 1}`. A full scan with a fake TMDB client fetches season 2026's
    episodes as `(2002, 1, n)`. The stored episodes carry *Summer Stars*' titles, plots and air dates. Season 3 is
    still fetched as `(1001, 3, n)`.
  - Rescans through each of the two store write choke points keep the source.
  - The episode `.nfo` written for S2026E01 has *Summer Stars*' episode 1 title and plot, and `<season>2026</season>`.
  - The season sync, the re-pull, and the season-poster candidates and download all ask TMDB with `(2002, 1)`.
  - The route stores a source for a season with no episode yet. It refuses with 409 when TMDB has no season 4 of
    2002. It refuses with 400 a film and a season of 0. DELETE clears the source, and the next scan asks
    `(1001, 2026, n)` again.
  - `WireCompatTest`: `season_sources` is added.

## The merge on DEB-6713

This is the library step the feature exists for. It runs after the build is on prod, from the DEB-6713 task, under
the media-safety rules: files are moved with `mv`, never copied or deleted, so every seeding hardlink keeps its inode.
The steps are kept here so the order isn't lost. The real titles and paths are on the task only.

1. The winter series is the host, because Sonarr is importing its current season daily. Its Sonarr series owns the
   one folder.
2. The summer run takes a season number TVDB will never list for the host: its year, 2026. Sonarr sees no TVDB
   episode with that number and leaves those files alone. A number like 4 would be taken over by next winter's
   season, and Sonarr could then "upgrade" over the summer files.
3. Set the source (FR-4) on the host's season 2026 **before** moving any file.
4. Record each viewer's played and resume state on the summer episodes.
5. Move the summer files into the host's `Season 2026/` and rename `S01Eyy` to `S2026Eyy`, with all their sidecar
   files.
6. Remove the summer series from Sonarr without deleting files.
7. Put the summer series' jellystructure tags on the host. These include its access tag, so every viewer who could see
   the summer run can see the merged series.
8. Name the seasons with the season-name route.
9. Restore the played state from step 4, then check one episode in Ravilo.
