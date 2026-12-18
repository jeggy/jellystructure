# Search also finds what you can request

Task: DEB-8433

> Owner, on DEB-8433: *"Pressing search Seerr on the Android TV app is almost impossible. Let's make it way better."*
> On the decision card of 2026-12-13 he picked *Both*: make Discover's *Search to request* pill reachable now (R350's
> amendment of 2026-12-13, FR-R350-20 to FR-R350-23), then let the one Search the app already has also find what the
> viewer can request.
> On the decision card of 2026-12-14 he picked placement **C** from the design round: the library's title grid stops at
> one row with its own *See all titles*, and the Request group sits under it (FR-5, FR-8).

## Scope

Touches the Search page in `:ravilo-ui` (`SearchScreen.kt` and its store) and nothing on the server.

- **In:** every client that draws `SearchScreen.kt`: Android TV, phone, Ravilo Web, desktop Mac and Linux. The TV is
  the one the owner named; the others get the same page because it is the same page.
- **Out:** Ravilo Samsung (`ravilo-screen`), which the constitution fences to its own list
  ([Ravilo on a Samsung TV is a full app](ravilo-on-a-samsung-tv-is-a-full-app.md)). Chromecast has no search.
- **No wire change.** The page calls the route it already calls for the library (`GET /api/tv/search`) and the route
  the request search already calls (`GET /api/tv/search/seerr`, R171 FR-R171-3; a failure answers 502 since DEB-8383).
  No field is added, removed or retyped.
- **Extends, does not amend:** DEB-5842's Search page (its groups, its D-pad order in FR-5, its recent searches in
  FR-6/FR-7, its *No results* rule in FR-4), R171's request search screen and request page, R295's Back to the opened
  result. Their promises still hold; where this spec adds to one, it says so below. The one thing on DEB-5842's page
  that changes is how many rows of titles it draws before *See all titles*, and only for a viewer who may request
  (FR-8). No spec promised the grid's length; R174's configured column count still decides how wide a row is.
- **Stays:** the request search screen and Discover's *Search to request* pill. A viewer who goes to Discover to
  request still has them, and with R350's amendment the remote reaches the pill.

## Why

On a real TV (QA, DEB-8434) the one route to the request search was 7 presses through an edge that only worked by
accident. The move a viewer does try, Right past the last tab, lands on the library search, which finds nothing that
is not in the library. Google TV, Apple TV and Netflix each have one search that also shows what you can get but do
not have yet; Streamyfin, a Jellyfin client with Seerr, puts both on its one search page. A viewer should not need to
know there are two searches.

## Requirements

### FR-1 — Search shows a *Request* group under the library's results
When the viewer may request (the same test that shows Discover's Request tab, `discoverAvailable`), each search also
asks the request service for the same words. Its results are a **Request** group on the Search page, drawn **after**
the library's own groups (genres, people, titles). Each tile is the request tile the request search already draws
(`RequestTile`: poster, title, year · genre · rating, and the live status badge).

A viewer who may not request sees no Request group and the page sends no request-service query for them.

### FR-2 — The library's results never wait for the request service
The two queries go out together on the same debounce. The library's groups draw as soon as their answer arrives,
whatever the request service is doing. A slow request answer changes nothing above it; when it arrives the Request
group appears below without moving what the viewer has focused. DEB-5842 FR-8's rule (Search does not get slower) holds
for the library's groups, measured as it measures them.

### FR-3 — What the Request group leaves out
- A result the request service reports as **already in the library** (`AcquisitionStatus.AVAILABLE`) is left out:
  it belongs to the library's groups, and its request page has nothing to do.
- Everything else stays, with its badge: not requested, requested, queued, downloading, importing, failed.
- One row is drawn, at the Search grid's own column count (R174): **columns − 1 tiles, then a See all tile in the
  row's last cell.** With the shipped columns that is 5 tiles on the TV, 2 on the phone and 4 on the desktop at 1280.
  Fewer results draw fewer tiles, and See all follows the last one. **See all** (the shipped `see_all` string, with
  no count on it: the request search's length is not a number this page knows) opens the request search screen with
  the query already in its field and the results showing.

### FR-4 — Empty, loading and failed
- **No results** from the request service: no Request group at all, no heading, no sentence.
- **Loading:** nothing is drawn for the group until it has results; it never shows a spinner under the library's
  results.
- **Failed** (502, a timeout, no answer): one line in the group's place in the words of
  [A failure says what happened and offers a way out](a-failure-says-what-happened-and-offers-a-way-out.md), with
  **Try again**. The failed state draws **no heading**: the heading says there is something to request, and the line
  under it says that could not be checked (the round drew both and they read as one sentence arguing with itself).
  The line never takes focus on its own: it is not where focus lands when the page loads, and a late failure never
  pulls focus to itself. *Try again* is a focus stop in the group's place in the D-pad order (FR-5), so the remote can
  reach it. On the phone it is at least 46 dp tall. The library's groups are unaffected.
- DEB-5842 FR-4's *No results for "…"* shows only when the library's groups **and** the Request group are all empty.

### FR-5 — On a TV the D-pad reaches the Request group in page order
The group joins DEB-5842 FR-5's page order as the last group: Down from the library's last group reaches it, Up from it
goes back. Because the title grid is one row (FR-8), **the number of Downs from the field to the Request group never
depends on how many titles the search found**: it is one Down per library group the page draws (genres, people, the
title row) plus one. So it is 2 on a search that found titles, 3 when it also matched genres or people, 4 when it
matched genres, people and titles at once, and 1 when only the request service found anything. The owner accepted the
4 with placement C on 2026-12-14; the alternative was the Request group above the library's titles. When the group
is in its failed state, *Try again* is the stop in its place. OK on a tile opens its request page
(R171), the same page the request search opens. **Back from the request page returns to that tile**, as R295 does for
a library result. *What shows before the group is reached: the amendment of 2026-12-17 (DEB-8948), FR-5a and FR-5b.*

### FR-6 — Recent searches
A query whose only results are in the Request group is still a search that found something: DEB-5842 FR-6 remembers
it when a Request tile is opened or the keyboard's Search is pressed.

### FR-7 — Strings
Three new strings in `i18n/en.json`, `da.json` and `fo.json`; Danish and Faroese land as drafts with a review note,
like DEB-5836's. The words are the design round's (the keys are the builder's):

| String | English | Dansk (draft) | Føroyskt (draft) |
| --- | --- | --- | --- |
| The Request group's heading | Available to request | Kan anmodes | Kann biðjast um |
| The failure line (FR-4) | Couldn't check what you can request. | Kunne ikke se efter, hvad du kan anmode om. | Kundi ikki kanna, hvat tú kanst biðja um. |
| The title row's last cell (FR-8) | See all titles | Se alle titler | Síggj allar heitir |

*Try again* and the Request group's *See all* are the shipped `try_again` and `see_all`. The words are written for a
viewer who has never heard of Seerr. The app never names the service: [The words on screen are right](the-words-on-screen-are-right.md)
already took "Seerr" out of viewer text (`search_seerr` reads *Search to request*), and the Ravilo constitution's rule
12 says copy *"says what the viewer can do"* and names none of our parts.

### FR-8 — For a viewer who may request, the title grid stops at one row
- For a viewer who may request (FR-1's test), the library's title grid on the Search page draws **one row** at its
  configured column count (R174). If the search found more titles than that, the row draws **columns − 1 titles and a
  *See all titles* cell in the last cell**, carrying the count of titles not drawn (the shipped `.tile.seeall` with
  its `.sa-n`). The count line above the grid (*"14 results"*) is unchanged.
- The row is capped whether or not the request service has answered, has results, or failed. So a Request answer
  arriving late never moves the title row (FR-2).
- **OK on *See all titles*** draws the whole grid in place, on the same page, with focus on the first title that was
  not drawn before. The Request group then follows the whole grid. Back from a title opened from the whole grid
  returns to that title with the grid still whole (R295). A new query draws the row capped again. Back from the page
  itself still leaves Search in one press (R350, FR-R350-4).
- A viewer who may not request gets today's whole grid with no cell added: nothing on their page changes.

## Design

The product design round with Rannvá, DEB-8443, is committed in `3cb78bfde` under
`design/incoming/2026-12-13-search-request/` (`REPORT.md` and the directions document). It drew three placements on
the TV, the phone and the desktop and measured the Down presses for each against every combination of library
groups. The owner picked **C, titles stop at one row**, on 2026-12-14. The other two:

- **A**, two rows of titles: over three presses whenever a query also matched a genre.
- **B**, the Request group above the titles: within three presses everywhere, but it puts what can be requested
  above what can be watched, and it leaves the library's *"3 results"* line sitting over request tiles.

The pictures are the `search-request-c-*` frames on the round's task; the builder ports from them. Where the round's
mockup CSS and the shipped `RequestTile` disagree about where the status badge goes (the subline or the poster), the
shipped `RequestTile` wins, as the round drew it.

## What this does not do yet

- No request from the Search page itself: OK opens the request page, and the request is made there, as today.
- Search on Ravilo Samsung is unchanged.
- No merging or ranking of library and request results into one list: two groups, the library's first.

## Acceptance

- **Unit** (`:ravilo-ui:desktopTest`, a store test with both calls stubbed): a viewer who may request gets both
  queries on one debounce; the library's groups are drawn while the request call is still pending; AVAILABLE results
  are left out; a 502 draws the failure line and Try again re-asks only the request service; a viewer who may not
  request sends no request query. *No results* shows only when every group is empty. The title list is capped at
  columns − 1 plus a *See all titles* count for a viewer who may request, whether the request call is pending, empty
  or failed. It is whole for a viewer who may not. The request row is columns − 1 tiles plus See all.
- **Unit** (the page's zone order, `searchZoneBelow`/`searchZoneAbove`, `:ravilo-ui:desktopTest`): Downs from the
  field to the Request zone are 1 + the number of library groups drawn: 2, 3, 4 and 1 for the four cases in FR-5,
  whatever the number of titles. With the group failed, the Request zone's stop is *Try again*.
- **Unit** (Robolectric): with 14 titles, the Request group is reached in two Downs from the field. OK on *See all
  titles* puts focus on the first title that was not drawn. Back from a request page lands on the tile that opened
  it.
- **On the TV** (QA): type a word that matches both library titles and titles not in the library. The library's
  results come first, one row, then the Request row below, reached in two presses. OK opens the request page, Back
  returns to the tile. *See all titles* shows the rest in place. With the request service unreachable, the library's
  results still show and the Request group shows its one line with no heading, and *Try again* can be reached and
  pressed.

## Build order

1. R350's amendment of 2026-12-13 (FR-R350-20 to FR-R350-23): the pill's D-pad edges. No design needed; it ships first.
2. FR-1 to FR-8 on the Search page, ported from the round's `search-request-c-*` frames.

## Amendment 2026-12-17 (DEB-8948) — the Request group is seen before it is reached

> From QA on DEB-8947 (Óluva, a real Android TV): on a search that also matched people, once the title row was drawn
> the whole Request group, heading included, sat below the fold at rest.

FR-5 promised the number of Downs, not what shows before the first one, and the round's own caption said so (*"FR-5
counts presses, not pixels"*). That leaves the case the parent ask is about: a viewer who cannot see that a Request
group exists does not know to press Down for it. This amendment adds what the viewer sees. It changes no size, no
order and no look on the page, so it needs no round.

### FR-5a — At rest, a search that found only titles shows the Request heading
On a TV at 960 × 540 dp, a search whose only library group is the title row draws the Request group's heading and the
top of its row above the fold at rest, as `search-request-c-tv-lantern-field.png` and
`search-request-c-tv-night-field.png` draw it. Those are the frames the owner picked C from, and the build ports from
them (*Design*), so a built page that hides the heading in this case is a port defect against the frames, not a
question. In the failed state, the failure line stands where the heading would.

### FR-5b — Reaching the library's last group brings the Request heading into view
With a genre or People row above the titles, the Request group may start below the fold at rest. Nothing on DEB-5842's
page shrinks to prevent that: the round put it outside the brief, and the owner picked C on the press ladder that
counts this case. Instead, **on a TV, when focus enters the library's last drawn group** (the title row; the People row
or the genre chips on a search that found no titles), **the page scrolls so that the Request group's heading is on
screen below the focused group**, with the focused group still whole on screen. In the failed state the failure line
and *Try again* are what come into view. So the viewer sees *Available to request* one press before the press that
reaches it.

- The look-ahead runs on that focus move only. A Request answer that arrives later never scrolls the page (FR-2); it
  draws below, and the next focus move into the last library group brings it into view.
- With no Request group drawn (a viewer who may not request, no request results, the answer still loading), focus
  scrolls the page as it does today.
- Up, Back from a title or a request page (R295), and *See all titles* (FR-8) keep their own scroll. After *See all
  titles* the last library group is the whole grid's last row, and focus entering that row brings the heading in.
- The phone and the desktop are unchanged: they scroll by touch and wheel, and FR-5 is the TV's rule.

*Note 2026-12-17 (DEB-8984, from building DEB-8952): on a TV, what sits under the field scrolls with the results.*
FR-5b as written cannot hold on `main`: on a TV the genre chips, the People row, Recent searches and the count line sit
in the page's `Column` above the `LazyVerticalGrid` and never scroll, so with a People row the grid's viewport is
shorter than a title row (about 275 dp) plus the heading. FR-5b stands as written, and this is how it holds:

- **On a TV, the genre chips, the People row, Recent searches and the count line are the grid's first items** (one
  full-span item, or one each), so the D-pad's scroll takes them up and off the top with the titles below them. It is
  the same move the phone made in DEB-8840 FR-1, for the same reason. The *Search* title with *Clear* (R365) and the
  field stay where they are, above the grid, on screen at all times. That way Up from the first group and Right to
  *Clear* still reach a field that is always composed, and R350's Back still leaves the page in one press.
- That makes the room under the field, with focus on the title row, the room FR-5a's titles-only case has, plus
  the count line. FR-5a already requires a whole row and the heading to fit there.
- Up from the title row to the People row or the genre chips scrolls them back into view before they take focus (a
  lazy item off the screen cannot be focused). Back from a person's page (DEB-5842 FR-4) opens with that row in view
  and focus on the face, as it does today.
- **Not a round.** At rest the page draws exactly what the C frames and DEB-5842's page draw: the same parts, sizes
  and order. Only where they sit after a focus move changes. No spec promised that the TV's header stays pinned
  (DEB-8840 checked the same for the phone).
- Not chosen: loosening FR-5b so the focused row may be cut. It leaves the focused tile cut through on the one press
  that is meant to show the viewer what comes next. Where a TV's layout is smaller than 960 × 540 dp and both still
  cannot fit, **the focused group stays whole first**, and the page scrolls as far toward the heading as that allows.

### Acceptance, added
- **Unit** (Robolectric, `SearchRequestFocusTest`, at 960 × 540 dp): with a People row, 14 titles and request
  results, after the Down that puts focus on the title row, the Request heading's bounds are inside the viewport and
  the focused title is whole. With the group failed, *Try again* is inside the viewport. With no Request group, the
  scroll after that Down is what it is today. With genre chips and a People row, the Down to the titles leaves the
  field on screen, and Up from the titles puts focus back on the People row with that row whole (note of 2026-12-17,
  DEB-8984).
- **On the TV** (QA): a word that matches only titles and requests shows *Available to request* and the top of its row
  at rest, before any press. A word that also matches people shows *Available to request* once the Down lands on the
  titles, and the next Down reaches the first request tile.

## Amendment 2026-12-18 (DEB-9156) — the empty field's suggestions are not capped

> From the owner's report on DEB-9156 (a phone on v1.81): with the field empty, a viewer who may request saw two
> suggestions, a *See all titles* cell with a count, and the rest of the screen empty.

FR-8 was written for a search: *"If the search found more titles than that…"*, and its reason is the press ladder to
the Request group (FR-5). The empty field asks the request service nothing (FR-1), so it has no Request group and the
cap buys nothing there. The build applied it to every answer the title grid draws, the empty field's suggestions
included. That breaks an older promise: R277 (FR-R277-1) says the suggestions on the empty field *"are visible in full,
which is the reason they are drawn"*. No frame in the design round (DEB-8443) draws the empty field, so this restores
what the page drew before DEB-8493 and needs no round.

### FR-8a — FR-8's cap applies to a query's answer only
- The cap follows the answer the title grid is drawing. **An answer for the empty field (the suggestions) is drawn
  whole, for every viewer, with no *See all titles* cell**, as it was before this spec. An answer for a query is capped
  as FR-8 says.
- Nothing else about loading changes. A first query never loads over the suggestions: it waits as the skeleton
  (DEB-5837 FR-2, `LastShown` keeps only a query's results), so the only results ever kept while a query loads are a
  query's, still capped. *Clear* or emptying the field draws the suggestions whole when they arrive.
- *See all titles* and the expanded state are a query's. The empty field never shows the cell, and a later query starts
  capped as FR-8 already says.
- Every client that draws `SearchScreen.kt` (Scope). On a TV, Down from the field or the recent chips reaches the
  suggestions as DEB-5842 FR-7 says; with no Request group there is no ladder for the cap to protect.

### Acceptance, added (DEB-9156)
- **Unit** (desktop, the cap's own test): for a viewer who may request, the empty field's answer with more suggestions
  than one row draws every one and no *See all titles*; a query's answer with as many titles is capped at columns − 1
  plus *See all titles N*.
- **On a phone** (QA): signed in as a viewer who may request, open Search with the field empty. The suggestions fill the
  page in whole rows, under *Recent searches* and *Suggestions*, with no *See all titles*. Type a word that finds more
  than a row: one row and *See all titles N*. Clear it: the suggestions are whole again.
