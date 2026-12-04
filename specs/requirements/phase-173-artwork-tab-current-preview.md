# Phase 173 — Artwork tab: show the actual current asset, not just TMDB candidates

> Reported live, same session as Phase 171/172: a screenshot of a music video's
> Artwork tab — Poster's rail dot correctly read "2/3 · on disk" (green), but the main panel showed
> "TMDB has no poster candidates for this title" and nothing else. "It still doesn't look like there
> are artwork available within jellystructure."

## Scope

The admin Artwork tab and, from amendment #1 on, every admin surface that draws an item's poster or
backdrop. Admin frontend only; the serving route (`RaviloArtworkService`) is untouched.

## Root cause

Confirmed the file is real and correctly placed: `<artist folder>/<basename>-poster.jpg` exists on disk under the exact `<basename>-poster.jpg`
convention Phase 171's `assetFilePath()` fix reads — the rail's "on disk" status
(`MediaApi.getArtworkStatus`) is correctly live and correct. The bug is upstream of that signal: the
Artwork tab's main panel (`renderArtGallery` in `MediaDetail.kt`) **only ever renders TMDB candidate
images** (`GET .../artwork/candidates`). Episode stills already had a "current on-disk preview" block
(R131, shown whenever `t.onDisk`, independent of candidates) — but the equivalent was never built for
item-level assets (poster/backdrop/clearlogo). A movie or series usually has *some* TMDB candidates, so
this gap was rarely visible; a `MUSIC_VIDEO` routinely has **zero** (no TMDB match by default, per
Phase 168, and even a matched one's TMDB candidates are a different concern from the manually-placed
local file) — so its Artwork tab main panel is reliably empty even when the asset is completely fine,
with nothing on screen to prove it.

## Fix

`renderArtGallery()`'s existing `currentPreview` block (previously `t.kind == "episode"` only) gains a
second branch: when `t.kind == "asset" && t.onDisk`, render a 64px thumbnail labeled "Currently in use"
above the (possibly-empty) candidate grid. Sourced from Ravilo's own public `GET /api/tv/image/{id}/
{type}` (`RaviloArtworkService`/`RaviloImageUrl`, `AuthPlugin` `OPEN_API_PATHS` — no new backend route
needed) — it already resolves through the exact same `ArtworkDownloader.assetPath()` the rail's own
"on disk" status comes from, so the preview and the status can't disagree with each other the way two
independently-built paths could. Type mapping: `clearlogo` → the route's `logo`. `artStillBust` (R131's
existing cache-buster, previously still-only) is now bumped on every item-asset save success too
(gallery card click, paste-URL, upload, drag-drop, lightbox "Use this artwork" — 5 call sites), so a
just-saved asset's preview doesn't show a stale cached thumbnail.

## Explicitly out of scope

- Season posters have the same underlying gap (candidate-only gallery, no current-preview) but weren't
  part of what was reported — not touched here.
- No backend change — `RaviloArtworkService`/`ArtworkDownloader` are untouched; this is purely wiring
  an existing, already-correct serving route into a UI panel that never used it.

## Verification

- `compileKotlinWasmJs` clean (covers the admin frontend).
- Confirmed on disk directly: the item's `<basename>-poster.jpg` exists at the exact path
  `assetFilePath()` computes; no bare `poster.jpg` exists in that shared artist folder (ruling out the
  pre-171 movie-shaped convention as an alternate explanation for the rail's "on disk" status).
- Live-verified in the browser the same day (backend restarted, user confirmed): the "Currently in use"
  preview rendered correctly. Two follow-up rounds of feedback below.

## 2026-08-21 amendment #1 — move the preview into the candidate grid; generalize beyond music videos

**User feedback, live screenshot:** "Doesn't look so good yet. Would be nice to show it in the list as
well, maybe just a badge showing that it's not from tmdb." Separately: the same on-disk-but-
never-TMDB-touched gap "also [happens] in rare cases for normal movies/series, because the image was
included originally alongside the actual media file" — i.e. this was never a music-video-only bug, it's
any item whose poster arrived on disk without ever going through a TMDB fetch or a manual Artwork-tab
save.

- **Visual integration**: the small side-by-side preview strip is gone. The current on-disk asset is now
  a real tile inside the candidate grid itself (`localTile`, prepended to `cards`) — same `.art-card`
  box, same aspect ratio, badged **"NOT FROM TMDB"** (`.art-ribbon.local`, accent-purple, distinct from
  the existing green "ON DISK" ribbon a *matched* TMDB candidate gets) instead of a green on/off dot with
  no visual context. `shown.isEmpty() && localTile.isEmpty()` is now the actual empty-state condition (a
  title with a local asset but zero TMDB candidates no longer shows "No candidates for this filter" next
  to a tile that contradicts it).
- **A second, separate, wider bug surfaced by the same investigation**: `item.posterPath` — the field
  `Library.kt`'s grid cards (`posterCardHtml`) and `MediaDetail.kt`'s Overview-tab hero poster both use to
  decide whether to render an `<img>` at all — is **only ever set** by a TMDB match or a manual
  Artwork-tab save (`MediaRoutes.kt:607`, the Phase 133 `/tv/image/{id}/poster` sentinel convention). It
  is **never** back-filled when the scanner or a pipeline step merely finds a pre-existing on-disk poster
  with no TMDB source — exactly the case the user just described for ordinary movies/series, and the
  reported music video too. So even after this fix made the Artwork tab correctly show the asset, the **Library
  grid card and the item's own Overview-tab poster still rendered a blank placeholder** for the exact
  same title, because both gate on a field that was never the real "does art exist" signal — only a
  record of *how* it got there.
  - Fixed the same way Ravilo's own `toMediaCard()` already does it (`BrowseService.kt` —
    `posterUrl = RaviloImageUrl.poster(id)`, always set, never gated on a stored field): when
    `posterPath == null`, both `posterCardHtml` and the Overview poster now still render an `<img>`
    pointing at the real serving route (`/api/tv/image/{id}/poster`) instead of jumping straight to the
    "no poster" placeholder — a genuine miss 404s and swaps to the placeholder via an error handler
    (Library: one capture-phase listener delegated on `#poster-grid`, since `error` events don't bubble;
    Overview: a single listener, one poster per page). No backend/data-layer change — this is purely
    "stop trusting a provenance field as an existence field" on the two remaining UI call sites that did.
- Verified: `compileKotlinWasmJs` clean. Not yet re-verified live (this amendment landed after the
  live-verified state above; needs another restart).

## 2026-08-21 amendment #2 — soften the badge

**User feedback**, comparing a live side-by-side screenshot (jellystructure's Artwork tab vs. Jellyfin's
own player showing the same image cleanly): asked for design ideas, then scoped the response down to
just one — soften the badge. `"NOT FROM TMDB"` read like a warning/error for what is usually the
correct, expected state (especially for a music video, which never TMDB-searches by default) — a strong
accent-purple ribbon and border gave it unwarranted visual weight.
- Ribbon text: `"NOT FROM TMDB"` → `"Local"`.
- `.art-ribbon.local`: solid `var(--acc)` background → the same muted translucent `#000a` treatment
  `.art-pill` already uses elsewhere in this same grid, `color:var(--muted)` instead of white, no longer
  bold-white-on-accent.
- `.art-card.local`: border color `var(--acc)` (matching the "ON DISK" ribbon's visual weight) →
  `var(--line)`, the same neutral border every other UI element in this codebase uses for "nothing
  special here."
- The other two ideas offered (fix the `cover`→`contain` crop; give the Overview-tab poster a bigger
  hero treatment) were explicitly NOT chosen this round — left for a future pass if wanted.
- `compileKotlinWasmJs` clean. Not yet re-verified live.

## 2026-12-04 amendment #3 — the Ravilo Layout screens draw the item's own artwork too (DEB-7451)

**Reported by the owner, two screenshots:** while editing one viewer's custom layout, a content row's
match preview and hand-picked strip showed two-letter initials instead of posters, and the Home hero
carousel showed plain gradients instead of backdrops. The titles do have artwork on disk, and Ravilo shows
it, but they have no TMDB match and never will. The live preview's hero also printed the item's raw id as
its title.

**Cause.** This is the same mistake amendment #1 fixed in two places: a stored TMDB `posterPath` or
`backdropPath` is treated as proof that artwork exists. Amendment #1 called the Library grid and the Overview
poster "the two remaining UI call sites" that did this. That was wrong. The Ravilo Layout screens, added
later or never audited, still check the TMDB field before they draw anything. Ravilo itself never
does: `BrowseService`/`DetailService` always send `RaviloImageUrl.poster(id)`/`.backdrop(id)`, which
`RaviloArtworkService` serves from the on-disk `poster.jpg`/`fanart.jpg` (or `<basename>-poster.jpg`) whatever
the file's source.

**FR-173-A3-1 — one rule for every admin thumbnail of a library item.** Wherever the admin draws a library
item's poster or backdrop, the image source is:
1. the TMDB CDN URL when the stored path is a TMDB `file_path`, exactly as today;
2. otherwise, including a blank or null path, `/api/tv/image/{id}/{poster|backdrop}?w=<width>`. This
   is the route the Library grid's fallback already uses, and `id` is the item's own id (`jellyfinId ?: id`, as
   the Library card uses). A stored Phase 133 sentinel (`/tv/image/{id}/…`) also resolves to this `/api/…`
   URL.

The rule lives in **one** `commonMain` function next to `posterSrc` in `PosterCardHtml.kt`, and every call
site below uses it. No call site builds `https://image.tmdb.org/…` from a stored item path on its own any more.

**FR-173-A3-2 — a genuine miss still looks like today.** When the item has no artwork at all, the route
404s and the surface shows its current placeholder: the two-letter tile on a poster, or the coloured
gradient on a backdrop. A CSS `background:` thumbnail keeps the gradient as the layer under the image
URL, so a 404 needs no extra code. An `<img>` swaps to the placeholder on `error`, as the Library grid does.
A broken-image icon is never shown.

**FR-173-A3-3 — the surfaces this covers.** All of these are admin frontend, `src/wasmJsMain/…/ui/`:

| Surface | Where | Asset |
|---|---|---|
| Content-row editor: the "title(s) match" preview | `Workbench.kt` (`#wb-preview`) | poster |
| Content-row editor: the hand-picked strip and the "rest" tiles | `WorkbenchOrder.kt` `thumb()` | poster |
| Home hero carousel list | `RaviloConfig.kt` `renderHeroes` | backdrop |
| "Add hero item" picker | `RaviloConfig.kt` `openHeroAddPicker` | backdrop |
| A collection's hero editor list | `RaviloConfig.kt` `openHeroEditorOverlay` | backdrop |
| The item search picker | `RaviloConfig.kt` `openItemSearchPicker` | backdrop |
| A collection's coverage-gap tiles | `RaviloConfig.kt` (coverage check) | poster |
| The live preview's hero | `RaviloConfig.kt` `renderPreview` | backdrop |

These are not covered: the studio/network **logo** picker (a TMDB logo, not a library item), Suggestions (TMDB
candidates that are not in the library), and the Artwork tab's candidate grid (TMDB candidates by definition).

**FR-173-A3-4 — the live preview never shows a raw id.** The live preview's hero label is the item's
title, the same one the hero list beside it shows. Until that title has loaded, the label is "Hero", as it is with no
hero. It never falls back to the item id.

**Wire.** No change. This uses only the existing `GET /api/tv/image/{itemId}/{type}` route.

**Acceptance.**
1. A unit test of the shared function covers four inputs: a TMDB path gives the CDN URL; a null path,
   a blank path and a `/tv/image/{id}/poster` sentinel each give `/api/tv/image/{id}/poster?w=…`. The
   same four cases are covered for `backdrop`.
2. `compileKotlinWasmJs` is clean, and `grep -n 'image.tmdb.org/t/p/w[0-9]*\$\{' src/wasmJsMain` finds no item poster or backdrop call site from
   the table above.
3. On the admin, for an item that has an on-disk poster and backdrop but no TMDB match:
   - its content-row preview tile and hand-picked tile show the poster;
   - its hero-list row shows the backdrop;
   - the live preview shows the backdrop and the item's title.

   An item with no artwork at all still shows the initials or the gradient.
