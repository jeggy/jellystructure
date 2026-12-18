# A home video is indexed as Jellyfin has it, and nothing tries to match it

Task: DEB-9243

> Owner, DEB-9095, 2026-12-18 (card `ff38e9f7`): *"Make jellystructure index ‹the home-videos library›."* The library
> is known to jellystructure and not skipped, but none of its items is.

The owner's conditions, from the task:
- The items show in the admin and in Ravilo like everything else.
- **Access follows the item's Jellyfin tags.** The owner manages those tags as user access control. jellystructure never
  adds, infers or rewrites a tag on these items, and an untagged item stays visible only to viewers who see the whole
  library.
- **No TMDB requirement.** These items are personal and local one-offs that TMDB does not have. Their NFOs carry
  official text or nothing. An item with no provider id is not "broken", and nothing fetches or invents metadata for it.
- The three existing kinds are unchanged, and a full scan still completes.

## Scope

- **Backend:** scan, model, pipeline and AI selection. **Admin:** the Library page and the title page. **Ravilo:** no
  client change. The wire carries these items as films (FR-3).
- **Builds on:** Phase 181 (the id sweep, FR-181-1/1a), DEB-2518 (tag filter on every surface), Phase 142
  (`MediaItem.visibleTo`), R319 (the wire baseline).
- **Needs a constitution ruling before the build:** FR-6 makes home videos an exception to Key Invariant 6. See *Open
  question* below.
- **Restores in passing:** the Phase 181 id sweep never reads `MusicVideo`, so every music video is recorded as
  `jellyfin_missing` on its History tab every Library cycle (FR-181-1a only meant titles Jellyfin has dropped). FR-2
  changes that query line anyway.

## What is true today (read from the code, 2026-12-18)

- In a `homevideos` library, Jellyfin types every file as **`Video`**. A `mixed` library does the same for anything it
  cannot classify as a film or an episode.
- Every scan read asks only for `Movie,Series,MusicVideo` (`JellyfinClient.getItems`, `getItemsByParent`) and then
  filters to those three types. `Scanner.scanItem` maps any other type to `null` (*unsupported-type*). The id sweep
  (`getAllLibraryItemIds`) reads `Movie,Series,Episode`. Watch state (resume, played, recently touched) reads
  `Movie,Episode`. Tag lookups (`getItemIdsByTag`) and collection members read `Movie,Series,MusicVideo`.
- `MediaKind` is `MOVIE, TV_SHOW, MUSIC_VIDEO`. It is stored as `kind TEXT` with no CHECK, and inside the row's JSON.
  `MediaStore` decodes rows with `runCatching{}.getOrNull()`, so a binary that does not know a kind skips that row and
  keeps every other one.
- **If a home video were simply scanned as a `MOVIE`, these would all act on it:**
  - `scanMovie` searches TMDB **by title** when there is no id (`fetchTmdbMovieMetadata` → `searchMovie`). It can take
    an unrelated film's poster, overview and genres.
  - `pull_tmdb` ("missing" scope) picks every row with `tmdbId == null` on every run.
  - `fetch_artwork` retries every run while poster or fanart is missing.
  - `write_nfo` runs for the whole working set with no TMDB check. A `MOVIE` writes `<dir>/movie.nfo`, so several videos
    in one folder would share, and overwrite, one NFO.
  - `sync_jellyfin`, `detect_drift` and its auto-reassert rewrite the NFO and refresh the item.
  - The no-match webhook, the *No TMDB match* badge, *Find / fix match*, and the *attention* filter (no poster file) all
    flag it.
  - A TMDB re-pull replaces every non-jellystructure tag with TMDB keywords (`mergeRepullTags`). That is a tag rewrite.
  - `FilterTagCheck` compares our tags with `getItemIdsByTag`, which does not read `Video`. It would report every tagged
    home video as different and offer *Save to Jellyfin*, which writes an NFO.
  - Recommendations take every visible item with no kind filter. The AI re-rank, the themes job, the suggestions agent
    and support send title, year, genres and synopsis to the model.
- **What already fits:** `visibleTo(device)` (library grant AND the tag policy, from Jellyfin's `AllowedTags` and
  `BlockedTags`) works on any row that carries its `libraryId` and its tags. The advisor already counts
  `homevideos`/`mixed` as video libraries. Autofetch is driven by TMDB series and `tvshows` libraries only, so it cannot
  reach these items. Playback works per Jellyfin item id and does not care about the type.

## Options

1. **A new backend kind `HOME_VIDEO`, sent to every app as `MOVIE`.** ← **chosen**
   - Every exhaustive `when` (about 40 sites, including the NFO writer, artwork, Bazarr, arr, acquisition, seeding,
     pipeline steps and the wire mappers) stops compiling until someone decides what a home video does there. Every
     `kind == MOVIE` selector (TMDB pull, signals, Bazarr, arr) leaves it out by default.
   - So a missed site fails closed, and nothing reaches TMDB or the NFO by accident.
   - Ravilo sees a film, which is the placement chosen in FR-3, and no installed app is touched.
   - Cost: the engineer gives each exhaustive site an explicit branch. Most of those branches are "skip".
2. **Scan as `MOVIE` with a `homeVideo` flag.** Cheaper to write, but it fails **open**. Every TMDB, NFO, artwork and AI
   path that selects `MOVIE` has to remember to check the flag, and a site that forgets searches TMDB by a personal
   title or writes a shared `movie.nfo`. That is exactly the damage the owner ruled out. Rejected.
3. **A new wire kind with its own Ravilo shelf.** An installed app decodes `MediaKind` strictly where the field has no
   default (`SurpriseAnswer`, and every app from before v1.41, R318/R319), so the new value would fail whole payloads.
   It would also need a client release, a new Browse tab and a design round, all for about five items. Rejected. If the
   library grows to the point where a shelf earns its space, that is a new ask.

## Requirements

### FR-1 — Which items are home videos

- A Jellyfin item with `Type == "Video"`, in a configured, non-skipped library whose `collection_type` is `homevideos`
  or `mixed`, is indexed as `MediaKind.HOME_VIDEO`, one row per item.
- A `Video` anywhere else is skipped as *unsupported-type*, as today.
- `Photo`, `Folder` and every other type in those libraries are not indexed.
- The row carries the library's `libraryId`, which `visibleTo` needs (FR-5).
- `Movie`, `Series` and `MusicVideo` items in any library, including a `mixed` one, are scanned exactly as today.

### FR-2 — Every Jellyfin read that must see a title also sees a home video

Each read gains `Video`. The post-filters, `computeLibraryDiff` and the scan dispatch accept it alongside the existing
types:
- the scan reads (`getItems`, `getItemsByParent`);
- the id sweep (`getAllLibraryItemIds`). Here `Video` and `MusicVideo` are both top-level ids for the missing/stale
  diff, which stops the false `jellyfin_missing` rows on music videos (Scope);
- realtime ingest, so a new home video arrives the way a new film does, or at worst on the next sweep;
- watch state: resume, played, recently played and recently touched (so *Continue* and *watched* work);
- `getItemIdsByTag` (default types) and `getCollectionMembers`.

A `Video` returned from a library outside FR-1 is dropped by the FR-1 rule, not by the query. Reads that only concern
TMDB-matched films (`findRecentItemByPath` for arr imports, the `Movie,Series` read near `JellyfinClient.kt:2090`) are
unchanged.

### FR-3 — On the wire a home video is a film

- Every backend-to-wire mapper (`DetailService`, `BrowseService`, `HomeFeedService`, and any other that maps the kind)
  sends `HOME_VIDEO` as `shared.tv.MediaKind.MOVIE`.
- `HOME_VIDEO` is never sent to an app. The wire baseline (`WireBaseline.kt`) does not change.
- The backend `MediaKind` is serialised only to the admin, which ships in the same image, so the new value is safe
  there.
- **Ravilo placement: with the films.** A home video shows wherever a film is listed for the viewer to look through:
  - Browse *All* and *Films* (`movie`), Search, My List;
  - *Newly added* (the films half);
  - *Continue* and *Next up*;
  - custom rows whose `media_kind` is `MOVIE` or unset and whose conditions it matches;
  - a hero only when the operator picks it by id.
  It opens the film detail page, which shows only what the row has (FR-4). Nothing on that page is invented.
- **Left out of anything that picks a title for the viewer:** the *Recommended* row and its candidates, *Surprise me*,
  and *More like this* / related titles (as source and as result). See FR-8.

### FR-4 — Metadata is what Jellyfin has, and nothing else

- **Title, overview, year, genres and sort name** come from the Jellyfin item: `Name`, `Overview`, `ProductionYear`,
  `Genres`, `SortName`. The scan's `Fields` gain `Overview,Genres`. Jellyfin has already read the owner's NFO, so this
  is the official text, or empty when the NFO is empty.
- **No TMDB call of any kind:** no search, no details, no images, no keywords, no recommendations, no re-pull. This
  holds even if a provider id later appears on the item. A home video stays out of TMDB matching. If the owner wants
  one matched, the remedy is to move it to a films library.
- **Tracks and runtime** come from `ffprobe`, as for a film. The probe reads the file and never writes it.
- **Poster:** Jellyfin's own `Primary` image, served through the existing `/api/tv/image/{id}/poster` route and its
  cache, the way music and audiobook covers already are. When Jellyfin has none, Ravilo shows the same plain card it
  shows for any film without a poster. Backdrop and logo are the same rule (Jellyfin `Backdrop`, else none).
- **jellystructure writes nothing for a home video:** no NFO, no artwork file, no `<lockdata>`, no item refresh with
  `FullRefresh` or `ReplaceAllMetadata`. The pipeline steps `pull_tmdb`, `fetch_artwork`, `write_nfo`, `sync_jellyfin`,
  `detect_drift` (and its reassert), `rescan_arr`, `prewarm_subtitles` and `detect_segments` skip `HOME_VIDEO`, the
  way several already skip `MUSIC_VIDEO`. So do Bazarr, arr, acquisition, the seeding guard and IMDb sync.
- **Unchanged:** the file checks (verify, lengths, subtitles, A/V sync) are read-only, so they include home videos
  like any video file. A fix they suggest stays an operator press, as for a film.

### FR-5 — Access follows the item's Jellyfin tags and library grant, exactly

- A home video is shown to a viewer only if `visibleTo(device)` passes. That means the viewer's library grant includes
  the item's library, no blocked tag is on the item, and, when the viewer has an allowed-tag list, at least one allowed
  tag is on the item.
- So an **untagged** home video is visible only to viewers with no allowed-tag list and access to that library.
- It holds on every surface DEB-2518 lists, including *Continue*, search, detail, playstate, every playback route and
  stream URL, cast hand-off and screen pairing.
- A row with no `libraryId` is shown to no restricted viewer. That is today's fail-closed rule, and FR-1 guarantees the
  id.

### FR-6 — jellystructure never adds, infers or rewrites a tag on a home video

- **On every read path** (full scan, the sweep, realtime ingest, *Re-pull from Jellyfin*), the row's tags are
  **exactly** the Jellyfin item's `Tags`, in Jellyfin's order. Nothing is merged in from the previous row, including a
  tag named in `js-tags.json`. (See *Open question*: this is the exception to Key Invariant 6.)
- **No write path:**
  - The admin's tag editor is read-only on a home video. It shows the tags with the line *Tags on home videos are set
    in Jellyfin*, and the tag-edit route refuses `HOME_VIDEO` with 409.
  - No TMDB re-pull exists for it (FR-4).
  - `FilterTagCheck` leaves home videos out of both sides. Their tags cannot differ from Jellyfin's, and *Save to
    Jellyfin* must never write for one.
  - No tag carrier touches them. `MusicTagSync`, the Lidarr tag and any future automatic tagger select by their own
    kinds.
  - `updateItemTags` and the NFO `<tag>` writer are never called for a `HOME_VIDEO`.
- **Tag scope:** `TagScope` gains no home-video group, since no jellystructure tag can be assigned to one.
- **The test** (`HomeVideoTagsTest`, `linuxX64Test`):
  - A home video whose Jellyfin tags are `[a]`, with `a` and `b` both jellystructure tags and the previous row holding
    `[a, b]`, rescans to exactly `[a]`.
  - With Jellyfin tags `[]`, the row has none, and a device with `allowedTags = [a]` does not see it while an
    unrestricted device does.
  - With Jellyfin tags `[c]` and a device with `blockedTags = [c]`, the device does not see it.
  - The tag-edit route answers 409.
  - `FilterTagCheck` reports nothing for it.
  - No NFO, `updateItemTags` or TMDB call is made during any of the above (fakes record calls).

### FR-7 — No provider id is not a fault

A home video:
- never counts toward the no-match webhook;
- never shows *No TMDB match*, *Find / fix match*, or the NFO button's *No TMDB match* reason (the NFO and *Save to
  Jellyfin* actions are simply absent, FR-4);
- is never in the *attention* filter or the Triage dock, for any reason (no poster file, untagged tracks, missing
  overview);
- is never picked by any "missing" sweep.

Its title page in the admin says **Home video** where a film's says *Film*. It shows the Jellyfin metadata and tracks,
and no TMDB, artwork-picker, age-rating or matching sections. Track default and language edits stay available as an
explicit press (Key Invariant 1), as for a film.

### FR-8 — No home video reaches an AI model or a recommendation

- `HOME_VIDEO` is excluded from the recommendation candidates and from every request to an AI model: the re-rank, the
  themes job, the suggestions agent and the support agent.
- A home video's title, overview and file name never leave the server for a model. These are personal videos.

### FR-9 — The admin

- The Library page gains a **Home videos** kind chip after *Music videos* (`k-hv`, the existing chip styling, no new
  CSS), and `All` includes them.
- The `kind` URL parameter (`mediaKindFromParam`) accepts `home_video`.
- The Dashboard's per-kind counts show home videos where they show music videos.
- The advisor's NFO-saver CRITICAL finding does not apply to a `homevideos` library, because jellystructure writes no
  NFO there (FR-4). Its trickplay finding is unchanged.

### FR-10 — Rollback and the existing kinds

- A rollback to a binary without `HOME_VIDEO` skips those rows on decode and keeps every other row. The rows come back
  with the release that has the kind. Nothing deletes them. No migration and no schema change.
- `MOVIE`, `TV_SHOW` and `MUSIC_VIDEO` scan, select, write and serve exactly as before. The existing scanner, pipeline,
  `HomeFeedService`, `BrowseService`, `FilterTagCheck` and recommendation suites pass unchanged, and the TV wire
  baseline does not change.

## Open question (for Tróndur, before the build)

**FR-6 contradicts Key Invariant 6** (*tags defined in `js_tags` are always preserved on every path*). On a home video,
a jellystructure tag can only have come from Jellyfin, because FR-6 makes the admin's editor read-only. If the owner
removes the household's tag in Jellyfin to hide a video from filtered viewers, the invariant would keep it here. Ravilo
would then list the video to those viewers (title and poster) and Jellyfin would refuse the stream. That is the opposite
of *access follows the item's Jellyfin tags*.

**Recommended:** add a one-line exception to invariant 6 for `HOME_VIDEO` (*its tags are exactly Jellyfin's; nothing
here assigns them*). The alternative is to keep the invariant and accept that a tag removed in Jellyfin lingers in Ravilo
until a manual fix. That breaks the owner's condition.

## Acceptance

1. **Scan.** A full scan with a `homevideos` library holding `Video` items indexes each as `HOME_VIDEO` with its
   `libraryId`. The scan completes, and the counts of the other three kinds are unchanged. On prod after the deploy,
   item `b5cb2c54bcf1e5dca08270e6bead6f3b` is in the admin's Library under **Home videos**.
2. **Nothing matched or written.** During that scan and a full pipeline run, the fakes record no TMDB call, no NFO
   write, no artwork write, no `updateItemTags` and no `FullRefresh` for a home video (`HomeVideoPipelineTest`).
3. **Metadata.** A home video whose Jellyfin item has `Overview = ""` has no overview anywhere, admin or Ravilo. One
   with official text shows that text verbatim.
4. **Tags.** `HomeVideoTagsTest` (FR-6) passes.
5. **Wire.** A home video in Browse *Films*, Search and *Continue* is a card with `kind = MOVIE`. It is never in
   *Recommended*, *Surprise me* or a related row. `WireBaseline` is unchanged.
6. **Sweep.** `computeLibraryDiff` reports a missing `Video` id as missing, and neither a held home video nor a held
   music video as stale while Jellyfin still lists it (`LibrarySweepTest`).
7. **On a device (QA queue).** A viewer who sees the whole library finds the acceptance item under Films on one Ravilo
   client and plays it start to finish. A viewer whose only allowed tag is the household's does not see it, unless the
   item carries that tag in Jellyfin.
8. **No title in the repository.** Tests use stand-in names (*Video V1*, tags *a*/*b*/*c*). Items are named by Jellyfin
   id only.

## Build order

One build piece for one engineer, **not junior-ready** (a new model kind across about 40 sites, and the access-control
FR): FR-1 to FR-10 together, after the open question is answered. Then the deploy (Viti, the tick it lands; the prod
library mapping must have `local_path` set, since `scanItem` drops a library with a blank one), then acceptance 7 on
the QA queue.
