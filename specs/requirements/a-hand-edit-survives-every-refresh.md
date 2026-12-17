# A field edited by hand survives every refresh, until its edit is reverted

Task: DEB-8901

> Found on DEB-8896 (2026-12-17): `Scanner.syncMovie` builds the title, overview, original title, studio and the rest
> from TMDB unconditionally. So a title's *Find new & changed* throws away a `metadata_edit` the owner made earlier. The
> edit stays in History, revertable, but nothing on the page says it is gone. `rescanMetadata` (*Pull from TMDB*,
> *Metadata & artwork*) has the same shape.
>
> Tróndur, on DEB-8901 (2026-12-17): *"yes. A field the owner edited by hand survives every refresh path."* The
> precedent is `metadataLanguage` (phase 184/191), user genres (phase 94), `lockedArtwork` (phase 151) and
> `tmdbMatchLocked` (phase 174), which all survive a re-pull, and DEB-8897 FR-5, which keeps hand edits for the one run
> it starts. *"Reuse DEB-8897 FR-5's rule as written"*; settle in the spec whether a revert in History hands the field
> back to TMDB.

## Scope

Backend only. No admin control is added and no Ravilo client is touched. The wire rule is not touched: no DTO gains,
loses or retypes a field. Two history rows change what they store **inside** their snapshot string, which the admin
does not parse (FR-2, FR-4).

It builds on DEB-8897 (`a-replaced-file-is-re-probed.md`) FR-5. That FR keeps hand edits for the one run FR-4 starts,
and its *Non-goals* line leaves the explicit Re-pull and *Refresh* to this row. This spec widens the same rule, read by
the same helper, to every write that refreshes a title. It does not change what `processing-runs-as-nine-features.md`
FR-10.2 promises: each Refresh item still runs the automatic run's code, and the automatic run now keeps the edit too.

**Tags are not in it.** Constitution rule 6 says non-JS tags are sourced externally on every path, and that *Re-pull
from TMDB* sets TMDB keywords plus the existing JS tags. A hand-edited tag list that survived a re-pull would break
that. Tags keep the lifecycle rule 6 gives them. A tag the operator wants to keep is a jellystructure tag. DEB-8897
FR-5 named tags too; it is amended in the same commit as this spec.

### What is there today (`main` at `27976376`)

- **Hand edits.** `PATCH /api/media/{id}/metadata` sets title, overview, year, original title, director, studio,
  network, tags and genres. It records `metadata_edit` with a before-snapshot (`MetaSnap`) of those nine fields, and
  the detail is `title=<new title>`. The admin's one caller (`saveMetaNow`) always sends the whole form, so the
  snapshot and the item after the edit differ exactly in what the operator changed. `PATCH
  …/episodes/{epFilename}/metadata` sets an episode's title and overview. It records `episode_meta_edit` with the
  detail `ep=<filename>`, no snapshot, and the row is not revertable.
- **Revert** (`POST /api/media/{id}/history/{entryId}/revert`) of a `metadata_edit` writes **all nine** fields back
  from the snapshot, not only the ones that edit changed. It records a `revert` row with the detail
  `reverted entry <id> (metadata_edit)`. The edit row stays.
- **Every refresh overwrites the eight non-tag fields**:
  - the scan's `scanMovie`, `scanSeries` and `scanMusicVideo`, through the store's merge;
  - *Find new & changed* (`syncMovie`, `syncSeriesEpisodes`, `syncSeason`, including auto-fetch's season sync);
  - *Metadata & artwork*, *Pull from TMDB* and the pipeline's TMDB step (`rescanMetadata`);
  - *Re-pull ▸ From Jellyfin…* (`rescanFromJellyfin`);
  - a metadata-language choice (phase 184), which re-pulls through `rescanMetadata`.

  Genres are merged by phase 94's rule and tags by `mergeRepullTags`. An episode's title and overview are overwritten
  by the re-pull and the season sync, a blank from TMDB included.
- **The locks that already hold are store guards.** `MediaStore` runs a chain of `preserve…(merged, old)` guards on a
  scan's write (~`:946`) and in `updateOne` (~`:1049`), each with a `respect…` switch a route can turn off for its own
  write. `lockedArtwork`, `tmdbMatchLocked`, `metadataLanguage` and JS tags all work this way.
- **DEB-8897's helper** (`HandEdits.keepFor`, being written by Sjúrður on DEB-8897) reads a title's history and
  answers the hand-edited fields and the hand-edited episodes. `KeepEdits.apply` puts their values back onto a fresh
  item.

## Requirements

### FR-1 — A hand-edited field survives every write that refreshes the title

Any write that takes a title's metadata from a source keeps the current value of each field the operator edited by
hand (FR-2 to FR-5). The sources are TMDB, Jellyfin, MusicBrainz and the auto-fetch page. Every other field takes the
source's value, as today.

1. **The fields.** For a film, series or music video: title, overview, year, original title, director, studio,
   network and genres. For an episode: its title and overview. **Not tags** (constitution rule 6, see *Scope*).
2. **The writes.** Every path listed under *What is there today*, and DEB-8897's FR-4 run. A future refresh path is
   covered without being listed, because the guard sits in the store (FR-6).
3. **What follows the write sees the kept value.** The NFO that *Metadata & artwork* writes, the Jellyfin refresh it
   sends and the item the page shows all carry the hand value.
4. **A language change does not lift it.** A hand-edited title stays when the metadata language changes. That applies
   to an operator's choice (phase 184) and to an audio change (DEB-8897 FR-4). The fields not edited take the new
   language. DEB-8897 FR-5 already decided this for its run, and it holds here too. To get TMDB's title in the new
   language, revert the edit (FR-3).
5. **The existing rules still run underneath.** `mergeUserGenres` still applies to a title whose genres were not
   edited by hand. The locks are unchanged. Auto-fetch's page-text marker (`auto-fetch-…` FR-8.4) still applies to an
   episode with no hand edit. Where an episode has both, the hand edit wins.

### FR-2 — Which fields are hand-edited: DEB-8897 FR-5's rule, read exactly from now on

The rule is DEB-8897 FR-5's, in one helper, called by both specs. There is never a second copy. This spec adds one
thing to the helper's input.

1. **A new `metadata_edit` row names the fields it changed.** The route already holds the item before and after. It
   adds `changed` to the snapshot it stores, listing the fields that differ (for example
   `"changed":["title","overview"]`). The revert decodes the snapshot leniently, so the extra key costs it nothing.
2. **The helper reads such a row exactly**: the row marks the fields its `changed` names, and only those.
3. **A row without `changed`** (every row from before this release) is read as DEB-8897 FR-5 says: its before-snapshot
   against the next row's snapshot, or the item as it is now for the last row. A row whose snapshot cannot be read
   marks every field. This errs toward keeping. A field that TMDB changed after an old edit counts as edited and is
   kept. FR-3 is the way out.
4. **The hand-edited set is the union** over the rows that still count (FR-3, FR-5).

### FR-3 — A revert hands the fields back to the source

The open question on DEB-8901 is settled: **yes.** After a revert in History, the fields that edit set count as not
hand-edited, and the next refresh takes the source's value.

- **A revert of `metadata_edit` row N cancels row N and every `metadata_edit` row recorded after N and before the
  revert.** The revert writes all nine fields back as they were before N, so the later edits are gone from the item
  too.
- Rows recorded before N still count. Their values are what the snapshot restored, so they are still hand values.
- An edit made after the revert counts as usual.
- The revert itself writes with the guard off (FR-6), so the restored values land as they are. The next refresh then
  treats the cancelled fields as the source's.

### FR-4 — An episode edit records what it changed, and can be reverted

1. **A new `episode_meta_edit` row stores a before-snapshot**: the episode's filename, its title and overview before
   the edit, and `changed` (`title`, `overview` or both). The detail stays `ep=<filename>`. The row is recorded
   **revertable**, so History draws its *Revert* as it does for any revertable row.
2. **Its revert** writes that episode's title and overview back from the snapshot, with the episode matched by
   filename, and records a `revert` row. It cancels that row and every later `episode_meta_edit` row for the same
   episode, as FR-3 does for a title.
3. **An episode is hand-edited** in the fields its counting rows name. A row from before this release has no snapshot
   and keeps both fields, as DEB-8897 FR-5 says. Such a row cannot be reverted. To change the value, edit the field
   again.

### FR-5 — A new match starts over

A hand edit belongs to the TMDB match it was made on. If the title is matched to a different work, the edit is about the
wrong film and must not be carried over.

- A `set_tmdb_id` row that changed the id, or a `tmdb_match_clear` row, cancels every edit row recorded before it.
  This covers both `metadata_edit` and `episode_meta_edit`.
- A refresh whose own write changes `tmdbId` (a *From Jellyfin…* re-pull that lands a different match) keeps nothing
  for that write.
- A revert of the re-match does not bring the cancelled edits back. Their rows stay in History, and each is revertable
  as before.

### FR-6 — One guard in the store, beside the locks

1. **`preserveHandEdits(merged, old)` joins the guard chain** in `MediaStore`. It covers the scan's merge (~`:946`),
   the wholesale replace (~`:513`) and `updateOne` (~`:1049`), and goes after the existing guards. It calls DEB-8897's
   helper and `KeepEdits.apply` against `old`.
2. **`updateOne` gains `respectHandEdits`, default on.** Three writes turn it off for themselves: the metadata PATCH,
   the episode metadata PATCH, and the History revert (every revert, because a revert is an explicit restore).
3. **A title with no hand edit costs nothing.** The store keeps the set of item ids that have a counting edit row. It
   loads the set once and the edit and revert routes update it. A full scan reads history only for titles in that set,
   and never runs one query per title.
4. **DEB-8897's FR-4 run needs no second application.** It writes through the store, and the guard covers it. Whether
   its own `KeepEdits.apply` call stays is the engineer's call. Applying it twice is harmless.
5. **One log line per write that kept something:** `kept hand-edited title, overview on <id>`. Debug level on the
   scan's path, info on a single-title refresh.

### FR-7 — Tests

`linuxX64Test`:

- For each path (scan merge, `syncMovie`, `syncSeriesEpisodes`, `syncSeason`, `rescanMetadata`,
  `rescanFromJellyfin`): a hand-edited title and overview are kept, an unedited field takes the source's value, and
  the tags follow rule 6 unchanged.
- A new `metadata_edit` row stores `changed`, and the helper reads exactly those fields. A field the source changed
  after the edit is **not** marked.
- An old row without `changed` is read by FR-5's comparison, and an unreadable one marks every field.
- A revert of row N unmarks N and the rows after it, rows before N still count, and an edit after the revert counts.
- An episode: a new edit is revertable and keeps only its changed field, its revert unmarks it, and an old row keeps
  both fields.
- `set_tmdb_id` with a new id, and `tmdb_match_clear`, unmark the earlier edits. A write that changes `tmdbId` keeps
  nothing.
- The metadata PATCH and the revert write their own values through the guard.
- A metadata-language choice keeps a hand-edited title and changes the overview.

## Acceptance

1. Edit a film's title by hand, then run *Refresh → Find new & changed*, then *Pull from TMDB*, then wait for the
   scheduled scan to reach it. The title stays as edited after each one, and the overview follows TMDB.
2. Revert that edit in History, then *Pull from TMDB*. The title is TMDB's.
3. Edit an episode's overview, then run the season's *Find new & changed*. The overview stays and the episode's title
   follows TMDB. Revert the edit and run it again: the overview is TMDB's.
4. Choose a different metadata language for a title whose title was edited by hand. The title stays, and the overview
   arrives in the new language.
5. Change the title's TMDB match, then refresh. Every field is the new match's.
6. Add a non-JS tag by hand, then *Pull from TMDB*. The tag goes, as rule 6 says. A JS tag stays.
7. A full scan on prod takes no measurably longer than the scan before the release. Compare the scan's duration in
   Activity.

## Non-goals

- **Tags** (constitution rule 6).
- **A per-field "edited" badge or lock control** on the title page. The rule follows from the edit itself, and History
  is where an edit is seen and undone. A badge would be a design round of its own.
- **Reverting an episode edit made before this release.** That row has no snapshot (FR-4.3).
- **Artwork, cast, age rating and season names.** They have their own locks and overrides (phase 151, the age-rating
  spec, DEB-5321).
- **Any Ravilo change.**

## Code anchors (`main` at `27976376`)

- The edit routes: `MediaRoutes.kt` `metadata_edit` (~`:1520`–`:1556`, `MetaSnap`) and `episode_meta_edit`
  (~`:1452`–`:1475`).
- The revert: `MediaRoutes.kt` `/history/{entryId}/revert` (~`:454`–`:548`).
- The re-match rows: `set_tmdb_id` (~`:1563`), `tmdb_match_clear` (~`:1606`).
- The guard chain: `MediaStore.kt` (~`:513`, ~`:946`–`:966`, `updateOne` ~`:1016`–`:1056`).
- The refresh paths: `Scanner.kt` (`scanMovie` ~`:374`, `scanSeries` ~`:595`, `syncMovie` ~`:992`,
  `syncSeriesEpisodes` ~`:1069`, `syncSeason` ~`:1286`, `rescanMetadata` ~`:1334`, `rescanFromJellyfin` ~`:314`);
  `TitleRefresh.kt` (~`:252`–`:303`); `PipelineStepOps.kt` ~`:40`; auto-fetch `ProductionPorts.kt` ~`:375`.
- The helper: `HandEdits.kt` (DEB-8897).

## Build order

One piece for Sjúrður, **after DEB-8897 lands**, because it extends that helper rather than copying it. No design round
is needed: the only visible change is that History draws *Revert* on a new episode edit, which it already draws for
any revertable row. Not junior-ready: it changes the store's write guards, which every path runs through.
