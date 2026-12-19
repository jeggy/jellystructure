# A library can be kept out of matching, so nothing in it is ever matched to TMDB or Bazarr

Task: DEB-9433

> Owner, DEB-9433, 2026-12-19: *"Lets add support in jellystructure to disable automatic tmdb matching with a setting
> in a library level. Use case, for our ‹home-videos› library, its gonna be family videos and we dont want these to
> match anything and most importantly, we dont want them incorrectly match something and then override title or any
> other fields because of this. Suggestion is then on the library setting in Jellystructure library settings to say no
> tmdb matching [or] bazarr matching should happen on items in this library"*.

## Scope

- **Backend:** the library mapping and the scan dispatch. **Admin:** the library card in Settings. **Ravilo:** no
  change, and nothing new on the client wire.
- **Builds on** `a-home-video-is-indexed-as-jellyfin-has-it.md` (DEB-9243). This spec reuses that spec's
  `MediaKind.HOME_VIDEO` and all of its rules (its FR-3 to FR-8) unchanged. It only changes **which items get them**: today
  that is decided by Jellyfin's item type, and with this spec the library decides too.
- **Constitution:** no change.
- **Restores in passing** three DEB-9243 promises the code does not keep, all on the lines this piece changes:
  - **FR-1 `mixed`.** Jellyfin reports a mixed library with an **empty** `CollectionType`, so
    `HOME_VIDEO_LIBRARY_TYPES = setOf("homevideos", "mixed")` (`Scanner.kt:175`) never matches one. A `Video` there is
    dropped. The set gains `""`.
  - **FR-2 realtime ingest.** The webhook accepts only `Movie`, `Series` and `Episode` (`WebhookRoutes.kt:373`), and
    `RealtimeIngestService` ingests only `Movie`/`Series` (`:228`). A `Video` waits for the next Library run. Both
    gain `Video`, and `scanItem` decides from there.
  - **FR-9 advisor.** The NFO-saver CRITICAL is still raised for a managed `homevideos` library
    (`JellyfinAdvisorService.kt:542`). FR-5 below covers it.

## What is true today (read from the code, 2026-12-19)

- The library the owner means is a Jellyfin `homevideos` library. Since DEB-9243 (on prod from `v1.83-39`), each of its
  items is indexed as `HOME_VIDEO`. A home video never reaches TMDB, Bazarr, the NFO writer, the artwork fetcher or an AI
  model. So **for that library as it is set up today, the owner's ask already holds.**
- That guarantee hangs on Jellyfin's item type, not on the library. `Scanner.scanItem` (`media/Scanner.kt:282`)
  dispatches on `jItem.type`. A `Video` in a `homevideos`/`mixed` library becomes `HOME_VIDEO`, but in the same library:
  - a **`Movie`** goes to `scanMovie`, which searches TMDB **by title** when the item has no id;
  - a **`Series`** goes to `scanSeries` and is matched the same way;
  - a **`MusicVideo`** goes to `scanMusicVideo`.

  Jellyfin produces `Movie` and `Series` items in a `mixed` library, and in any library whose type is changed later. A
  family video in such a library can then take an unrelated film's title, overview, poster and genres. jellystructure
  writes those into the NFO, and Jellyfin reads them back as the item's own. That is the damage the owner described.
- `scanItem` is the only place a Jellyfin item becomes a row: the full scan, the library sweep, the title page's
  single-item rescan (`MediaRoutes.kt` ~2646) and realtime ingest (`RealtimeIngestService.kt:243`) all call it. So one
  rule there covers every path.
- jellystructure's Bazarr work selects only `MOVIE` rows with a Radarr id, and Sonarr series
  (`bazarr/BazarrService.kt:51`). A `HOME_VIDEO` is never sent to Bazarr. Bazarr itself works only from Radarr and
  Sonarr, and these videos are in neither.
- The per-library settings already exist: `LibraryMapping` (`config/AppConfig.kt:800`) carries `skip` and
  `fallback_language`, edited on the library card in Settings (`ui/Settings.kt` `buildLibraryCardHtml`). The config
  reader ignores unknown names (`ConfigStore.kt:24`), so a new key is rollback-safe. `LibraryReconciler` keeps a
  mapping's fields with `copy()`, so a Jellyfin rename keeps the setting.
- **Jellyfin's own matching is outside this switch.** If a library's *Metadata downloaders* in Jellyfin include TMDB,
  Jellyfin can match and retitle an item by itself. jellystructure never changes Jellyfin's library options. The
  advisor already flags any configured downloader or external image fetcher on that library's card
  (`JellyfinAdvisorService.metadataOwnershipFindings`, FR-242-3). FR-4 points the owner at that finding.

## Options

1. **A per-library "No matching" switch. Every item in that library is indexed as a home video.** ← **chosen**
   - The switch goes on the existing library card, which is where the owner asked for it.
   - It reuses DEB-9243's `HOME_VIDEO`, which fails closed. Every TMDB, NFO, artwork, Bazarr, arr and AI selector
     already leaves it out. One branch in `scanItem` is the whole rule, and no new selector has to remember a flag.
   - A `homevideos` library shows the switch on and locked, because Jellyfin types everything there as `Video`. The
     owner can see the guarantee without having to know that rule.
2. **A per-library flag that each TMDB/Bazarr/NFO site checks, keeping the items as films.** Items would keep their
   film metadata paths, and every one of about a dozen sites would have to read the flag. One site that forgets
   searches TMDB by a family video's name. This fails open, which is the reason DEB-9243 rejected it too. Rejected.
3. **No code. Tell the owner the library is already safe.** True today, but the safety depends on a Jellyfin type rule
   the owner never sees, and a type change on the library would lose it silently. The owner asked for a visible
   setting. Rejected.

## Requirements

### FR-1 — The setting

- `LibraryMapping` gains `@SerialName("no_match") val noMatch: Boolean = false`.
- **Effective rule:** a library is *kept out of matching* when `noMatch` is `true` **or** its `collection_type` is
  `homevideos`.
- `false` (the default) keeps every existing library exactly as it is today.
- Rollback to a binary without the field: the key is ignored on read (`ignoreUnknownNames`), so that binary matches the
  library again from its next scan. This is stated on the card's help line (FR-5), not hidden.
- Every path that saves or rebuilds the mappings keeps the field: the Settings save, `LibraryReconciler` (it already
  uses `copy()`), and the TOML text the admin writes (`ui/Settings.kt` ~1955, which writes `no_match = true` only when
  it is set).

### FR-2 — Every item in a library kept out of matching is a home video

In `Scanner.scanItem`, before the type dispatch, when the matched library is kept out of matching (FR-1):
- **`Movie`, `Video` and `MusicVideo`** → `scanHomeVideo`. The row is `MediaKind.HOME_VIDEO`, with every rule of
  DEB-9243 FR-3 to FR-8:
  - Jellyfin's own metadata;
  - no TMDB call of any kind, even if the item carries a provider id;
  - no NFO but the tags-only *Save to Jellyfin*;
  - no artwork, no AI, no Bazarr, no arr;
  - a film on the wire, left out of *Recommended*, *Surprise me* and related rows.
- **`Series`** → not indexed. The skip reason is `no-match-series`, and the library card counts these items (FR-5). A
  series has no home-video shape, and indexing it as `TV_SHOW` would send it to TMDB. If a kept-out library ever holds
  series that should show, that is a new ask.
- Every other type is skipped as today.
- A library that is not kept out of matching dispatches exactly as today. That includes the DEB-9243 rule that a `Video`
  in a `mixed` library is a home video, now with the empty type counted as mixed (Scope).

### FR-3 — A second guard on the paths that act on rows already stored

The scan alone leaves a window. A row stored as `MOVIE` before the switch went on stays a `MOVIE` until the item is
scanned again. These paths read stored rows by kind:
- `pull_tmdb` (`tmdbWorkingSet`, `PipelineEngine.kt:402`), and so `fetch_artwork`, `write_nfo`, `rescan_arr` and
  `detect_drift`;
- `sync_jellyfin`;
- `Scanner.rescanMetadata` and `syncMovie`;
- `TitleRefresh.runFind`, and the title page's *Pull from TMDB* and *Find / fix match*;
- the Bazarr search press, `BazarrSteering.targetFor`, and the age-rating fetch.

Each of them also skips, or refuses with `409 library_not_matched`, any row whose `libraryId` belongs to a library
kept out of matching, **whatever its kind**. One shared predicate (`LibraryMatching.keptOut(libraryId, config)`) is the
only place that reads the switch. The scan rule (FR-2) is still what makes these rows home videos; this guard only
closes the window before that.

**Amendment 2026-12-19 (DEB-9457, found on DEB-9448 step 4).** The list above missed the title page's *read* routes: opening
a stored film's page in the window made the backend ask TMDB for `translations` and `images` through
`GET /api/media/{id}/tmdb-languages`. FR-3's intent is that nothing in a kept-out library is looked up, so the list also
holds every other `/api/media/{id}/…` route that reads TMDB for a stored row:
- `GET /api/media/{id}/tmdb-languages` answers **`200 []`**, the same body as a title with no TMDB id, because the page
  calls it on every open and a 409 there would be an error on a page that is only being looked at. No TMDB request is made;
- the artwork, season-poster and episode-still `…/candidates` GETs, and the title and episode `cast/fetch` POSTs, refuse
  with `409 library_not_matched` like the other presses.

A row already stored as a `HOME_VIDEO` is not held by this (`LibraryMatching.awaitsReplacement`), and no response shape
changes, so no installed client breaks.

### FR-4 — Turning it on stops matching. It undoes nothing.

- **On.** Saving the switch on starts that library's *Scan*, exactly as if the card's *Scan* button were pressed. From
  that scan on (and on every later full, sweep, single-title or realtime scan), a row that was `MOVIE` or `MUSIC_VIDEO`
  is replaced by its `HOME_VIDEO` row, which is built from Jellyfin alone. Until the scan reaches a row, FR-3
  holds it.
  - It is a replacement keyed on the Jellyfin item id, and no second row is left behind. `itemId()` takes the name and
    year, and a matched film's may be TMDB's, so the engineer makes sure the old row goes even when the two ids differ.
  - The new row carries no TMDB id, no TMDB-derived field and no artwork path.
  - Its tags follow Key Invariant 6 exactly as on any rescan: Jellyfin's `Tags` plus the row's jellystructure tags.
    Nothing removes or adds a tag because of the switch.
  - jellystructure writes nothing in the process: no NFO, no artwork removal, no refresh.
  - A title and text that an earlier match already wrote into the NFO stay there, because Jellyfin now reads them as its
    own. Correcting them is a hand edit of that NFO or in Jellyfin. The card's help line says so (FR-5).
- **Off.** The library goes back to today's rules from the next scan, and its `Movie` items are matched to TMDB by title
  again. Unticking the switch asks for confirmation first: *"The next scan will search TMDB by these titles and may
  change their title, text and poster. Turn matching back on?"* The library's rows are never deleted.
- **A `homevideos` library** cannot be switched off, because the rule follows its type (FR-1). The switch is shown on
  and disabled.

### FR-5 — The admin

On each library card in *Settings → Libraries*, for every collection type except `music` and `books` (music and
audiobooks are matched by their own providers, so the line is not shown there):
- A **Matching** row, using the existing card row markup and no new CSS. It holds a checkbox labelled
  **No TMDB or Bazarr matching**.
  - Ticked when `noMatch` is `true`, or when the type is `homevideos`, where it is also `disabled`.
  - It is dimmed with the other skip-governed controls (`.lib-skip-gov`) when the library is skipped.
- A help line under it:
  - When ticked: *"Every title here is indexed as Jellyfin has it, as a home video. Nothing is looked up, written or
    matched. Text an earlier match already wrote stays until you edit it."*
  - For a `homevideos` library: *"Always on for a home-videos library."*
  - When series were skipped by FR-2: *"‹n› series here are not indexed: a library kept out of matching indexes
    single videos only."*
- Saving follows `settings-saves-from-anywhere-and-never-loses-an-edit.md` like every other library field.
- The advisor's NFO-saver CRITICAL finding does not apply to a library kept out of matching, as DEB-9243 FR-9 already
  says for `homevideos`.
- On a library kept out of matching, the advisor's FR-242-3 *metadata fetchers* finding stays a `warning`. Its
  `costHere` reads: *"Jellyfin itself can match these videos and change their title and text. jellystructure's
  switch does not stop Jellyfin's own downloaders."* Its recommendation is to clear them, with no carve-out.

### FR-6 — Logs

When the scan turns a row into `HOME_VIDEO` because of this switch, it logs one line at `info` naming the Jellyfin
item id, the library id and the old kind. It does this once per row, not on every scan (`a-log-line-is-as-loud-as-what-happened.md`).
It never logs the title, because these are personal videos.

## Acceptance

1. **`NoMatchLibraryScanTest`** (`linuxX64Test`), with a library mapping `collection_type = ""` (how Jellyfin reports
   a mixed library) and
   `no_match = true`, using stand-in items *Video V1* (`Movie`), *Video V2* (`Video`), *Video V3* (`MusicVideo`) and
   *Show S1* (`Series`):
   - V1, V2 and V3 are `HOME_VIDEO` rows carrying the library id.
   - S1 is skipped as `no-match-series`.
   - The fakes record no TMDB call, no NFO write, no artwork write and no Bazarr call. This holds through the scan and
     through a full pipeline run.
2. **Flip on.** In the same test, V1 is first scanned with `no_match = false` and becomes a `MOVIE` with a TMDB id.
   After the switch is set, the next scan of V1:
   - makes it `HOME_VIDEO`, with no TMDB id;
   - keeps its jellystructure tag `a`;
   - records no write of any kind.
3. **The window (FR-3).** With V1 still stored as `MOVIE` and the switch on but no scan yet, a `pull_tmdb` run, a
   *Pull from TMDB* press and a Bazarr search press each leave V1 alone. The two presses answer
   `409 library_not_matched`, and the fakes record no TMDB or Bazarr call.
4. **Default unchanged.** With `no_match` absent, the existing scanner, pipeline and `HomeVideoScanTest` suites pass
   unchanged. A `Movie` in a mixed library is still a `MOVIE`. A `Video` in a library with `collection_type = ""` is now
   a `HOME_VIDEO` (the DEB-9243 restore), and a `Video` webhook event reaches `scanItem`.
5. **Config round-trip.** `no_match = true` survives a Settings save, a `LibraryReconciler` rename, and a re-read of the
   written TOML. A config file without the key reads as `false`.
6. **Admin.** A `homevideos` card shows the box ticked and disabled. A `movies` card shows it unticked. Unticking a
   ticked mixed card asks the FR-4 confirmation. A managed `homevideos` library raises no NFO-saver CRITICAL.
7. **No title in the repository.** Tests use the stand-in names above, and items are named by Jellyfin id only.

There is no device leg: nothing reaches a client that DEB-9243 did not already send.

## Build order

One build piece for one engineer, **not junior-ready**: it touches the scanner's dispatch, which every scan path runs
through, and the confirmation flow in Settings. FR-1 to FR-6 go together. Then a deploy whenever the next one goes. No
prod config change is needed for the owner's library, because a `homevideos` library is covered by FR-1's type rule.
