# Phase 285 — The Dashboard is one overview of what could be fixed

> Owner, 2026-09-28: every warning, suggestion and count on the Dashboard should read as **one overview of what
> could be fixed** — grouped by what it is about, and saying what fixing means. And: *"We want to just fully remove
> this dock from our application."*

## Scope

Written 2026-09-28 from `specs/design-brief-dashboard-one-overview-2026-09-28.md` (§A–§G) and the mockup
`design/app/index.html` on `design/app/dashboard-data.js` · `dashboard.js` · `dashboard.css`, with the dock removed
from `design/app/app-shell.js`; dev-reviewed against `main` `32daeee2` (§Dev review), built in `7de3625c`. A
presentation phase in the shape of 146/257, plus one count-endpoint change (FR-285-9). The 2026-10-25 amendment
(DEB-2497) adds how fast the page answers (FR-285-15 – FR-285-20).

**Supersedes:** 146's fixed 28-row attention list and `ATTENTION_ROW_ORDER` · 257's advisor card placement · the
*Recently processed* column · the *Quick actions* chips · the floating attention dock (117/146) everywhere.
**Amends:** 212/257/273 (the advisor cards in Settings become one indicator each) · 150/SEG (a missing intro is not
reported).

## Decisions (owner, 2026-09-28)

| # | Question | Answer |
|---|---|---|
| Q1 | Direction | **Direction 2 — severity first, domain as chips.** (The brief's lean was 1) |
| Q2 | What a row counts | **The things that have the problem** — *1 065 tracks*, not *48 series*; the titles go in the sentence; the headline sums the same unit per row |
| Q3 | Rows at zero | **Hidden** |
| Q4 | Fold | **3 per group, then *+N more*** |
| Q5 | Host findings | **On the Dashboard as *This server*.** Settings holds settings only: at most one small indicator (*5 findings · see the Dashboard →*) |
| Q6 | Intro detection | **A missing intro is not a jellystructure problem** — no *No intro or credits found* row, no *Waiting for intro detection* row |
| Q7 | *Recently processed* | **Replaced by *Since your last visit*** |
| Q8 | Quick actions | **Folded into the groups they serve**; *Scan* and *Activity* stay in the pagebar |
| Q9 | Per-kind counts | **Yes** — Films and Series split server-side |
| Q10 | The floating dock | **Removed from the application** (§D rule 9) |
| — | A row that stops playback | **Critical** (owner confirmed the lean) |
| — | *Since your last visit* is measured from | **The last time this admin opened the Dashboard** (per admin user, server-side) |

## Requirements

**FR-285-1 — Eight domains, one list.** Every existing attention type, advisor finding and card lands in exactly one
domain: **Films · Series · Music · Audiobooks · Subtitles · Jellyfin · This server · Services** (brief §C's table).
The page is **one list ordered critical → warning → info**, then by count; each row carries its domain as a chip.
The domains are **filter chips** at the top (*All · Films 4 · Series 6 · …*, a count per chip, absent at zero);
picking one filters the list, and the choice is remembered.

**FR-285-2 — One row grammar** for all three of today's vocabularies:

> severity mark · **label** — one plain sentence (the titles it concerns, named) · **count** of the things with the
> problem · domain chip · **what fixing means** — one of: **one click here** (Repair · Convert… · Apply in Bazarr ·
> Re-check · Remove) · **open the item** (Find match…, the Tracks tab, the segment editor) · **change it elsewhere**
> (Jellyfin's exact label and path) · **for information**.

Every row opens somewhere. The count is **the unit the problem is in** (tracks, episodes, files, albums, findings)
and says it (*1 065 tracks*); the sentence names the titles (*in 48 series, most in Sommeren ’92*).

**FR-285-3 — Severity comes from the server** for every row, in the advisor's three words (critical · warning ·
info). `ATTENTION_ROW_ORDER` goes. **A row that stops playback is critical**: zero audio · MKV structure · damaged
file · cover muxed as video · duplicate episode files · an advisor finding marked as stopping playback.

**FR-285-4 — One fold rule.** 3 rows per severity band in the unfiltered list and 3 per domain when filtered, then
*+N more*; *Show all* on the page remembers itself. With everything folded the page fits a 1080p screen.

**FR-285-5 — Zero is silence.** A type at zero is absent; a domain with nothing is absent (and so is its chip); the
page with nothing renders one sentence: *Nothing needs you. Last scan 13:30, next 14:30.* Empty filters stay
reachable from Library's facets.

**FR-285-6 — The headline** above the list: the critical and warning counts in words (*2 critical · 18 warnings*) and
the domain chips. The sidebar badge and the stat tile show **the same number of rows** (not a sum of mixed units);
`/api/stats.issues` follows or is retired.

**FR-285-7 — Removed rows.** `no_segments` (*No intro or credits found*) and the segment queue's *waiting* row are not
reported anywhere on the Dashboard (owner: not a jellystructure problem). The segment editor keeps its own
filters; `segments_lowconf` stays as a Series warning. macOS leftover files are not a row (284 FR-284-13 removes them
on every scan).

**FR-285-8 — *Since your last visit*** replaces *Recently processed*: one strip under the headline, what changed by
domain since this admin last opened the Dashboard (*2 albums matched · 41 subtitles checked, 7 out of sync · 1
damaged file replaced*), or *Nothing new since Tuesday 21:40.* The raw log stays on Activity. The *last opened*
time is stored per admin user on the server, updated when the page is left.

**FR-285-9 — Per-kind counts.** `/api/triage/count` (or its successor) splits every file-level type by **film /
series** so the Films and Series chips count honestly.

**FR-285-10 — Quick actions fold into the rows they serve** (*Repair corrupt artwork* on the missing-poster row,
*Sync NFOs* on Jellyfin's NFO row, …). The pagebar keeps **▶ Scan library** (split: *full rescan*) · *next run* ·
*Activity*.

**FR-285-11 — The scan banner stays at the top** in every state (scanning · paused for a TV · stopped with
subtitles finishing · complete · failed to start).

**FR-285-12 — Settings holds settings only.** The Jellyfin advisor, the per-library findings, the Bazarr advisor
and the memory-budget swap line leave Settings; each place they stood shows one indicator: *N findings · see the
Dashboard →* (linking to the list filtered to that domain), absent at zero.

**FR-285-13 — The attention dock is removed from the application.** Not hidden: gone from every page — the
floating dock, *Show attention dock*, *Closed the dock?*, the dock's own item queue, `openAttentionDock`, its ⌘K
entries and its n / p / o keys. The sidebar count stays as a plain link to the Dashboard.

**FR-285-14 — States** (all reachable in the mockup's preview fence): all clear · one critical (the NFO saver) ·
first run before any scan · Jellyfin unreachable (its domain and *This server* replaced by one line) · Bazarr off
(Subtitles absent) · Seerr off · scanning / paused / stopped · one type with 1 065 rows (the fold holds) · music
library only (Films/Series absent) · folded vs *Show all* · a domain whose only rows are information · *Since your
last visit* with nothing new.

## Out of scope

New checks; any change to what a row's target page does; the Activity page.

## Acceptance

1. On the household server the list opens with the 2 critical rows first, each saying what fixing means.
2. No row shows `✓ 0`; picking *Music* shows only music rows and the choice survives a reload.
3. The untagged-tracks row reads *1 065 tracks* with the series named in its sentence.
4. No page has a floating dock; ⌘K has no dock entries; the sidebar count opens the Dashboard.
5. Settings shows no advisor finding, only *N findings · see the Dashboard →* where one stood.
6. No Dashboard row mentions a missing intro.

## Open questions (for the dev review)

1. Whether `/api/stats.issues` is kept (as a row count) or retired with its last caller.

## Dev review (2026-09-28, against `main` `32daeee2`)

Buildable. The one structural change is that the page stops computing: severity, order, units and sentences come
from one endpoint. Eleven items.

1. **One endpoint, rendered.** Today `Dashboard.kt` orders and grades client-side (`ATTENTION_ROW_ORDER`, 28 keys →
   `bad`/`warn`/`info`) from `/api/triage/count` (24 `TriageTypeCount` rows in `TriageRoutes.kt`) plus three advisor
   fetches (Jellyfin · Bazarr · memory budget) and the cards. FR-285-3 moves all of it server-side: one
   `GET /api/dashboard` → `{headline, domains[], rows[{key, domain, severity, label, sentence, count, unit, fix:
   click|open|elsewhere|info, action?, href}], since_last_visit, scan}` built from the triage counts, the advisors
   (`AdvisorFinding.severity` already speaks the three words), `WebhookStatus.findings`, 273's subtitle check and the
   Services lines. The page renders it (render-never-compute). `/api/triage/count` stays for Library's chips.
2. **Per-kind counts (FR-285-9):** `TriageTypeCount(key, label, description, count)` gains `movies`/`series` (additive)
   by running `MediaStore`'s per-type filter per `MediaKind`; music and audiobook types already own their keys.
3. **The unit.** Each type states what it counts: `untagged` counts tracks (today it counts items), `missing_still`
   episodes, `duplicate_episode` files, `music_needs_match` albums… the server computes the item count (Library's
   filter needs it) and the unit count (the row) and names up to three titles in the sentence.
4. **Removed rows:** `no_segments` and the segment queue's *waiting* line leave `/api/dashboard`; `no_segments`
   stays in `/api/triage/count` for Library's chip and the segment editor.
5. **Since your last visit:** `media_history(ts, action, detail, media_id)` is queryable by `ts` → actions grouped into
   domains since `dashboard_visit.opened_at`; a new table `dashboard_visit(jellyfin_user_id PRIMARY KEY, opened_at)` —
   an admin session is a Jellyfin user (`session.jellyfin_user_id`), so "per admin" = per that id. Written by
   `POST /api/dashboard/seen` on leaving the page, read by the GET.
6. **The dock removal:** `Shell.kt` (`triageDockItems`, `triageDockIndex`, `navigateToTriageItem`, the n/p/o keys at
   `:463–479`, the ⌘K entries, `triageSubline`) and `Dashboard.kt`'s *Show attention dock* (`#reopen-dock`) — deleted,
   ~130 lines; `JsInterop.kt` and `BulkReorderWizard.kt` reference the dock (fix on build). The sidebar count keeps
   reading a count, but the **dashboard's row count** (`Shell.kt:221` reads `/api/triage/count` today) so the badge,
   the tile and the list agree (FR-285-6).
7. **`/api/stats.issues`** = `store.totalIssueCount()` (`MediaRoutes.kt:2152`): kept, redefined as the dashboard's
   row count (open question 1 → keep; the stat tile is its other caller).
8. **Settings indicators (FR-285-12):** `advisorFindingHtml` at `Settings.kt:1412` (server-wide), `:1434` (per
   library), `:1475` (Bazarr) and the memory-budget swap line → one `settingsIndicator(domain, n)` each, linking to
   `#/?domain=…`. The advisor endpoints stay; the dashboard reads them server-side.
9. **The scan banner (FR-285-11)** exists (`#dash-scan-banner`) — unchanged.
10. **Design assets:** `dashboard.css` is a new file → both `syncDesignAssets` copy lists in `build.gradle.kts` and
    `index.html`'s `<link>` set, and its fragile rules registered in `scripts/check-mobile-css.sh` (the 8th-incident
    lesson: a new stylesheet not on those lists ships with no CSS).
11. **Wire:** admin only; `RemoteDevice`/Ravilo untouched.

## Build notes (2026-09-29)

Built from the dev review (commit `7de3625c`):

1. **One overview** — `DashboardRoutes.kt` (new): every row is decided server-side (`Spec`s: severity, the unit, the
   sentence, what fixing means), grouped into the eight domains, **counted in the things with the problem** (1 065
   tracks, not 48 series) with the titles in the sentence; zero rows ⇒ the group is silent. The attention counts the
   sidebar shows come from the same list (`TriageRoutes.kt` reshaped to share it; `DashboardApi.kt`).
2. **Since your last visit** — per admin: `dashboard_visit` (migration 63, `Dashboard.sq`), stamped when the page
   opens; `MediaHistory` gained the one query the "new since" line needs.
3. **The Dashboard page** (`Dashboard.kt`, rewritten): severity first, domain chips, 3 + *more* per group, the row
   grammar (*one click here · open the item · change elsewhere · for information*), the scan states in place. The
   two intro rows are gone (a missing intro is not a jellystructure problem — owner).
4. **Settings holds settings only** — the advisor cards are one indicator each (*N findings · see the Dashboard →*).
5. **The floating attention dock is removed** from `Shell.kt` (the queue, the palette entries, the n/p/o keys) and the
   served `app.css`; the sidebar count links to the Dashboard.

Not deployed and not device-tested: the owner withdrew backend-restart and device permission on 2026-09-29, mid-round. Verified by compile (`compileKotlinLinuxX64` · `compileKotlinWasmJs` · `:ravilo-ui:compileDebugKotlinAndroid` · `:ravilo-web:compileKotlinWasmJs` · `:ravilo-cast:compileKotlinJs`), the unit tests named below, and the six fences.

## Amendment 2026-10-25 — the Dashboard answers from what is already known (DEB-2497)

> Owner, 2026-10-25: *"jellystructure dashboard page is too slow to load."*

**Measured on prod, 2026-10-25, no scan running** (626 titles): `/api/music/status`, `/api/audiobooks/status`,
`/api/stats` and `/api/scan/status` each answer in 18–35 ms. `GET /api/dashboard` took **15.7 s** on the first
call and **5.8–6.0 s on every repeat**; two concurrent calls each took 6.4 s. The page waits for it before the
list paints, and on a cold app load `Shell.kt` asks for it a second time for the sidebar count.

**Why.** FR-285-1's dev review made the page render one endpoint, and that endpoint
(`DashboardService.build()`, `DashboardRoutes.kt`) recomputes the whole overview on every request, in series:
a decode of every title, the triage breakdown (a `stat()` per title and per-episode segment queries, behind a
cache whose key moves on every library write and every health-check revision), an uncached predicate pass per
row to name its titles, full scans of `subtitle_check` and `file_fix`, and outbound calls to Jellyfin, Bazarr,
Lidarr and Jellyfin item lookups for the playback repair plan — some cached for 5 minutes, none single-flight,
and a failed Bazarr call not cached at all. A steady ~6 s on a 626-title library is the sum of those, and it
grows with the library. Phase 203 FR-203-7 already required *cached, background-warmed, single-owner* for any
check on the Dashboard's path; the overview as a whole never adopted it.

**FR-285-15 — The request does not compute the overview.** `GET /api/dashboard` returns the most recent
complete overview held in memory. No handler on the request path walks the library, stats a file per title,
or calls an outside service (Jellyfin, Bazarr, Lidarr, Seerr). Target: under 100 ms server time once built, and
the list painted within 1 s of opening the page on the LAN, on any library size.

**FR-285-16 — One owner builds it, in the background.** The overview is rebuilt off the request path: at boot,
after a library write or a scan step finishes, when a health check (MKV, file damage, track coverage, A/V sync)
publishes a new revision, and otherwise at most every 5 minutes (the advisors' existing cache, FR-212-1). Triggers
that land while a build runs coalesce into **one** follow-up build; a build is never run twice at once and no
request waits on one (FR-203-4's shape). An outside service that fails is remembered as failed for the same
interval as a success, so a down Bazarr costs one timeout per interval, not one per page open.

*Amendment 2026-11-27 (DEB-2498):* a **saved setting** is also a trigger — turning Bazarr on, setting a webhook or
Lidarr changes which rows exist without touching the library, and the page an admin opens next must not show the old
list for up to five minutes. The builder watches the configuration alongside the library and the health-check revisions.
A reader that needs the new row waits for it (the `dashboard_updated` push, or a poll); `GET /api/dashboard` still never builds.

**FR-285-17 — "Not built yet" is not "nothing needs you".** Before the first build after a boot completes, the
response says so (`built: false`) and the page keeps its existing *Loading…* state; it never renders FR-285-5's
*Nothing needs you* from an overview that was never computed (the Phase 203 lesson).

**FR-285-18 — The page shows a fresh overview without being asked.** When a build completes, the server pushes a
`dashboard_updated` event on `/ws`; an open Dashboard re-fetches and re-renders. A row action (Repair, Re-check,
Remove, …) triggers a build, and the page's list after the action reflects that action — the action handler waits
for the coalesced build, bounded at 10 s, before it answers; past the bound, the push delivers it.

**FR-285-19 — Every build says how long it took, per step.** Each build logs the duration of each step and the
total, and the response carries `computedAt` and `buildMs` (additive fields). The next slow step is found by
reading a number, not by a household member noticing (FR-203-6's reasoning).

**FR-285-20 — The page's own requests do not queue.** On open, the Dashboard's status, stats, scan-status and
overview requests run concurrently; the scan banner does not wait behind the overview, the overview does not wait
behind `POST /api/dashboard/seen`, and the sidebar count reads the same held overview rather than causing a
second build.

**Out of scope for this amendment:** what any row says or counts; making an individual detector cheaper (Phase
203's out-of-scope reasoning holds); persisting the overview across a restart (FR-285-17 covers the window).

**Acceptance:** on the household server, after a deploy and the first build, ten consecutive
`GET /api/dashboard` calls each answer in under 100 ms; the page's list paints within 1 s of opening; a row
action's result is visible on the list without a manual reload; the build log names every step's duration.

## Amendment 2026-12-02 — a build that finds nothing changed costs nothing, and the to-triage count is never computed on a request (DEB-7043)

Found by the DEB-7015 log review, from FR-285-19's own build lines. FR-285-15 holds: `GET /api/dashboard` answers
from memory. The cost moved into the background build, and one request still pays it.

**Measured on prod, 2026-12-02, no scan running** (69 rows):

- The five-minute build takes **12.4–13.0 s every time**, changed library or not. 10.7–11.5 s of it is naming
  titles: each row's sentence shows three names, and `titlesFor` runs the row's predicate over the whole library to
  find them, for every row, on every build. Nothing holds the result.
- When the library's version key has moved, the to-triage count is recomputed on top: **11–18 s** more (a 28.9 s
  build at 12:26Z; 17.7 s and 25.7 s for the two builds after the 12:07Z boot). The count walks the library three
  times — all titles, films only, series only — with a `stat()` per title in each.
- `GET /api/triage/count` runs that same computation **on the request** when the key has moved and no build has
  refreshed it yet. The Library page asks for it on open. The slow-request log shows it answering in 12.5 s after
  the boot and 16.2 s at 01:11Z.

The backend spends about one second in twenty-five building an overview nobody changed, and an admin who opens the
Library just after a write waits for a count the page shows in one corner. The 2026-10-25 amendment left "making an
individual detector cheaper" out of scope; this amendment takes that back for the two steps above.

**FR-285-21 — A build is cheap when nothing changed, and one pass when something did.** The row names and the
to-triage count are held against the version key they were computed from (the key the count's cache already
uses). A build that finds the key unchanged reuses both and recomputes neither. A build after a change finds
each row's three names without naming every title of the row, and counts films and series in the same pass as
the total, not in two further passes. The parts of the build that ask an outside service are unchanged (FR-285-16).
Target on the household server: a build with an unchanged key completes in under 2 s; the rows and counts are
identical to what today's build produces from the same library.

**FR-285-22 — The to-triage count is never computed on a request.** `GET /api/triage/count` answers with the count
the most recent build held. It starts no computation of its own. After a library write the answer may be one
build behind; the build that write triggers (FR-285-16) brings it up to date. `heldBack` is read at the moment of
the request, as today, so the Library's held-back note is never a build behind. Before the first build after a
boot there is no count to hold: the request waits for that build, which is already running, and never starts a
second one. That is the only case in which it waits. Target: under 100 ms server time once a build has completed.
The response shape is unchanged.

**Out of scope for this amendment:** what any row says or counts; the outside-service steps of the build; the
five-minute interval; persisting the overview across a restart. Whether this work is what delayed `/api/health`
to 2.6–2.9 s in the minute after the 12:07Z boot is not proven: read the slow-request lines again once it ships.

**Acceptance:** a unit test (`DashboardBuildReuseTest`, `linuxX64Test`) — two builds over an unchanged store run
the name pass and the count pass once; a library write between two builds runs them again; the counts equal
what `triageCountFor` gives today on the same store; a count request made while a build runs starts no second
computation. On the household server: the five-minute build line reads under 2 s when nothing changed, and ten
consecutive `GET /api/triage/count` calls made right after a library write each answer in under 100 ms.
