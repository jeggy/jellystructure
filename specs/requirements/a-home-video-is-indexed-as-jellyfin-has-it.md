# A home video is indexed as Jellyfin has it, and nothing tries to match it

Task: DEB-9243

> Owner, DEB-9095, 2026-12-18 (card `ff38e9f7`): *"Make jellystructure index ‹the home-videos library›."* The library
> is known to jellystructure and not skipped, but none of its items is.

The owner's conditions, from the task:
- The items show in the admin and in Ravilo like everything else.
- **Access follows the item's tags.** The owner uses those tags as user access control. Nothing adds or infers a tag on
  these items by itself, and an untagged item stays visible only to viewers who see the whole library.
- **The owner keeps the tags in jellystructure**, as for every other title (owner, DEB-9243, 2026-12-18: *"Jellystructure
  should maintain tags. I maintain tags in Jellystructure. Jellyfin reads the tags from the nfo files written by
  jellyfin or Jellystructure (most often Jellystructure)"*). So Key Invariant 6 holds unchanged for home videos (FR-6).
- **No TMDB requirement.** These items are personal and local one-offs that TMDB does not have. Their NFOs carry
  official text or nothing. An item with no provider id is not "broken", and nothing fetches or invents metadata for it.
- The three existing kinds are unchanged, and a full scan still completes.

## Scope

- **Backend:** scan, model, pipeline and AI selection. **Admin:** the Library page and the title page. **Ravilo:** no
  client change. The wire carries these items as films (FR-3).
- **Builds on:** Phase 181 (the id sweep, FR-181-1/1a), DEB-2518 (tag filter on every surface), Phase 142
  (`MediaItem.visibleTo`), R319 (the wire baseline).
- **Constitution:** no change. Key Invariant 6 applies to home videos as written. The first draft of this spec
  (`c0669c9ad`) made them an exception. The owner's answer above withdrew that.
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
    home video as different, and its *Save to Jellyfin* would write a whole film NFO over the owner's.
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
- **jellystructure writes nothing else for a home video.** The one write is FR-6's tags-only NFO write, on the
  operator's *Save to Jellyfin*. There is no film NFO, no artwork file, no `<lockdata>`, and no refresh with
  `ReplaceAllMetadata`. The pipeline steps `pull_tmdb`, `fetch_artwork`, `write_nfo`, `sync_jellyfin`,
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

### FR-6 — Tags: the owner sets them in the admin, and *Save to Jellyfin* writes only the tags

The owner keeps a home video's tags in jellystructure, as for a film. Jellyfin reads them from the NFO.

- **Where tags come from.**
  - Key Invariant 6 applies unchanged. A full scan sets `item.tags` = Jellyfin `Tags` + the row's existing
    jellystructure tags. *Re-pull from Jellyfin* is additive.
  - There is no TMDB re-pull for a home video (FR-4), so no TMDB keyword ever becomes one of its tags.
  - The admin's tag editor works on a home video exactly as on a film. Its scope group is the films' group:
    `TagScope.groupOf(HOME_VIDEO)` = `MOVIE`, so a tag scoped to films applies and `TagScope.KEYS` gains nothing.
- **Nothing adds a tag on its own.** Only two things change a home video's tags: the operator's edit in the admin and
  Jellyfin's own `Tags` on a scan. Specifically:
  - no tagger, no inference (language, library, path or genre → tag), and no AI;
  - `MusicTagSync`, the Lidarr tag and any future automatic tagger select by their own kinds and never reach
    `HOME_VIDEO`.

  (Owner, DEB-9243, 2026-12-19: an AI agent had put the Faroese tag on titles without telling him. *"Its me (via
  Jellystructure) or via pull tmdb that sets tags."* The same holds for every agent seat working on the library, not
  only the product. A seat never edits a title's tags.)
- ***Save to Jellyfin* writes the tags, and only the tags.** This covers the title page's button and `FilterTagCheck`'s
  *Save to Jellyfin*, which now include home videos (with `Video` in `getItemIdsByTag`, FR-2).
  - **Which file.** The NFO Jellyfin reads for that video:
    - `<file name without extension>.nfo` beside the file when it exists;
    - else `movie.nfo` in the folder, when the video is the only video file in that folder and `movie.nfo` exists;
    - else a new `<file name without extension>.nfo`.

    The engineer confirms this order against the running Jellyfin's `Video` NFO lookup before building, and the spec
    follows whatever it finds.
    *(Gunnar, DEB-9243, 2026-12-19: built in this order. The engineer seat has no access to the running Jellyfin, so the
    lookup order is not yet confirmed against it; the QA row checks it on the acceptance item, and a different order
    amends this paragraph before the deploy.)* A shared `movie.nfo` beside several videos is never written.
  - **What changes.** In an existing NFO, every `<tag>` element is replaced by the row's tags, in the row's order.
    Every other byte is kept exactly as it was: the root element, the owner's official text, empty elements,
    comments, unknown elements and their order.
  - **What is never added.** No title, overview, year, provider id, artwork reference, `<lockdata>` or any other field.
  - **A new NFO** holds the root element Jellyfin's `Video` NFO reader accepts, with the `<tag>` elements and nothing
    else.
  - **How it is written.** The write is streamed and atomic (`.tmp` + `rename()`, Key Invariant 3). It is followed by
    the same refresh a film's save triggers, without `ReplaceAllMetadata`, so Jellyfin re-reads the NFO it was given.
  - **No other write.** `updateItemTags` (the `/Items/{id}` POST music uses) is not used for a home video, and the
    pipeline's `write_nfo`, `sync_jellyfin` and `detect_drift` reassert still skip it (FR-4).
- **The test** (`HomeVideoTagsTest`, `linuxX64Test`):
  - **Tags-only write.** An NFO fixture with an official title, an empty `<plot/>`, a comment, an unknown element and
    `<tag>a</tag>` is saved after the admin sets the tags to `[a, b]`. Afterwards the file is byte-identical except
    that its `<tag>` lines are `a`, `b`. Saving `[]` removes the `<tag>` lines and changes nothing else.
  - **New NFO.** With no NFO present, saving `[a]` creates `<name>.nfo` holding only the root element and `<tag>a</tag>`.
  - **Shared `movie.nfo`.** With two videos in one folder and a `movie.nfo`, saving either never writes `movie.nfo`.
  - **Invariant 6.** A rescan where Jellyfin reports `[]` and the row holds jellystructure tag `a` keeps `[a]`. A
    non-jellystructure tag that Jellyfin dropped is dropped.
  - **Nothing automatic.** A full scan and a full pipeline run over a home video with Jellyfin tags `[]` leave its tags
    `[]`.
  - **Access.** Untagged: a device with `allowedTags = [a]` does not see it, and an unrestricted device does. Tagged
    `[c]` with a device that has `blockedTags = [c]`: hidden.
  - **No stray calls.** Fakes record no TMDB call, no artwork write and no `updateItemTags` anywhere above.

### FR-7 — No provider id is not a fault

A home video:
- never counts toward the no-match webhook;
- never shows *No TMDB match* or *Find / fix match*. Its NFO button is *Save to Jellyfin*, enabled, and writes the tags
  only (FR-6). It is never disabled with the *No TMDB match* reason;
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

## Acceptance

1. **Scan.** A full scan with a `homevideos` library holding `Video` items indexes each as `HOME_VIDEO` with its
   `libraryId`. The scan completes, and the counts of the other three kinds are unchanged. On prod after the deploy,
   item `b5cb2c54bcf1e5dca08270e6bead6f3b` is in the admin's Library under **Home videos**.
2. **Nothing matched or written by itself.** During that scan and a full pipeline run, the fakes record no TMDB call,
   no NFO write, no artwork write and no `updateItemTags` for a home video (`HomeVideoPipelineTest`). The only NFO
   write is the operator's *Save to Jellyfin* (FR-6).
3. **Metadata.** A home video whose Jellyfin item has `Overview = ""` has no overview anywhere, admin or Ravilo. One
   with official text shows that text verbatim.
4. **Tags.** `HomeVideoTagsTest` (FR-6) passes.
5. **Wire.** A home video in Browse *Films*, Search and *Continue* is a card with `kind = MOVIE`. It is never in
   *Recommended*, *Surprise me* or a related row. `WireBaseline` is unchanged.
6. **Sweep.** `computeLibraryDiff` reports a missing `Video` id as missing, and neither a held home video nor a held
   music video as stale while Jellyfin still lists it (`LibrarySweepTest`).
7. **On a device (QA queue).** A viewer who sees the whole library finds the acceptance item under Films on one Ravilo
   client and plays it start to finish. A viewer whose only allowed tag is the household's does not see it while the
   item is untagged. QA does not add the tag to test the other half. Tags are the owner's (FR-6), so that half is
   proven by `HomeVideoTagsTest`.
8. **No title in the repository.** Tests use stand-in names (*Video V1*, tags *a*/*b*/*c*). Items are named by Jellyfin
   id only.

## Build order

One build piece for one engineer, **not junior-ready** (a new model kind across about 40 sites, the access-control FR,
and a new tags-only NFO writer): FR-1 to FR-10 together. Then the deploy (Viti, the tick it lands; the prod
library mapping must have `local_path` set, since `scanItem` drops a library with a blank one), then acceptance 7 on
the QA queue.

## Amendment — 2026-12-26: the admin may make a home video's poster, backdrop and logo (DEB-10826)

> Owner, DEB-10826, 2026-12-26: *"Home videos are very much in scope"*, about the artwork studio in
> `the-admin-makes-a-poster-or-backdrop-from-the-video.md`.

FR-4 said jellystructure writes no artwork file for a home video, and FR-7 said its title page shows no artwork
section. Both still hold for everything **automatic**. The one change is that the admin may now make or upload a
home video's poster, backdrop and logo.

**A-1 — Only the admin writes a home video's artwork.**
- A home video's poster, backdrop or logo is written only when the admin saves one in the artwork studio, uploads
  one, or restores a previous one. It goes through the same write as `POST /api/media/{id}/artwork/upload`, under a
  per-file name beside the video: `<base>-poster.jpg`, `<base>-fanart.jpg` or `<base>-clearlogo.png`
  (`ArtworkDownloader.assetFilePath`, which already gives `HOME_VIDEO` per-file names).
- The scan, `fetch_artwork`, the batch artwork routes and every sweep still write nothing for a home video
  (`ArtworkDownloader.kt:190/299/560` stay as they are). Nothing ever fetches, replaces or removes a home video's
  picture by itself.
- The Jellyfin refresh after the upload never uses `ReplaceAllMetadata` (FR-4). If Jellyfin's light refresh does not
  pick up the new file, the build uses an image-only refresh, and the test proves which one is needed.
- Ravilo serves the file the way it serves any title's on-disk poster (`RaviloArtworkService.sourceFile` reads
  `assetPath`). When there is no such file, FR-4's fallback to Jellyfin's `Primary` image holds unchanged.

**A-2 — The home video's title page gains an Artwork tab** with *Make artwork*, *Upload* and *Clear*, and the
studio's *Edit* and *Previous* (FR-14 of the studio spec). It has no TMDB grid, no *Paste URL* and no language
filter. *Clear* removes only a file the admin made or
uploaded (a `.manual` marker beside it). Every other line of FR-7 is unchanged: still no TMDB, matching or
age-rating section, and no *attention* or *missing* sweep counts a home video without a poster.

**Detail the build fixed (2026-12-26, DEB-10842).** The upload, the studio's save, a restore and *Clear* are one piece of code
(`ArtworkAdminWrites`), so what holds for a film's file holds for a home video's. *Clear* on a file with no `.manual` marker answers `409` and
removes nothing; with no file at all it is a no-op. The refresh after a write is `refreshItem` with `ValidationOnly` and no `ReplaceAllMetadata`
(`HomeVideoPipelineTest` holds the request). Whether Jellyfin's light refresh picks up a new local file for a `Video` was not proven against a
live Jellyfin in the build; it is the one check left to QA, and the image-only fallback above is not built until QA shows it is needed.

**A-3 — FR-8 holds.** The studio uses no AI, and no frame, title or file name of a home video leaves the server.

**A-4 — The *Artwork to make* page lists home videos** (studio spec FR-12, owner's suggestion 5, decision
`e015f437`). That page opens only when the admin opens it, and it is not FR-7's *attention* filter, the Triage dock
or a sweep. So FR-7's "never in the attention filter or the Triage dock, never picked by any missing sweep" holds
unchanged.

**Test:** `HomeVideoPipelineTest` keeps its *no artwork write* assertion for the scan and the pipeline, and gains one
case: an upload with `type=poster` writes `<base>-poster.jpg` and its `.manual` marker, and a following scan leaves
both in place.

## Amendment — 2026-12-27: a home video has a recorded date (DEB-11072)

> Owner, DEB-11072, 2026-12-27: a collection of family videos laid out by period, newest to oldest, in bands of
> 5 or 10 years. Grouping by period needs a date, and on prod only 7 of 13 home videos carry a year.

FR-4 said a home video's metadata is "what Jellyfin has, and nothing else". One field is added, and FR-4 otherwise
holds unchanged.

**A-5 — The recorded date.** A home video gains a recorded date. The full rule is in
[`a-collection-can-use-the-timeline-layout.md`](../ravilo/requirements/a-collection-can-use-the-timeline-layout.md),
FR-1 and FR-2. In short:
- **Sources, in order:** the owner's value from the admin, then the date in the file's own container tags (read
  from the `ffprobe -show_format` output that FR-4's probe already produces), then Jellyfin's `ProductionYear`.
- **The year follows it.** A home video's year becomes the recorded date's year.
- **This is not invented metadata.** It is read from the file, which FR-4 already probes read-only, or typed by the
  owner. Nothing is fetched.
- **Nothing is written.** The date is never written to Jellyfin or to an NFO. FR-6's tags-only write and A-1's
  artwork rule are unchanged.
- **The title page.** The home video's title page (FR-7) shows the date as **Recorded** in place of *Year*.
