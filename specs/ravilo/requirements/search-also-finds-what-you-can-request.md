# Search also finds what you can request

Task: DEB-8433

> Owner, on DEB-8433: *"Pressing search Seerr on the Android TV app is almost impossible. Let's make it way better."*
> On the decision card of 2026-12-13 he picked *Both*: make Discover's *Search to request* pill reachable now (R350's
> amendment of 2026-12-13, FR-R350-20 to FR-R350-23), then let the one Search the app already has also find what the
> viewer can request.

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
  result. Their promises still hold; where this spec adds to one, it says so below.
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
- At most one row's worth of tiles is drawn (the count is the design round's); the group ends with a **See all**
  tile that opens the request search screen with the query already in its field and the results showing.

### FR-4 — Empty, loading and failed
- **No results** from the request service: no Request group at all, no heading, no sentence.
- **Loading:** nothing is drawn for the group until it has results; it never shows a spinner under the library's
  results.
- **Failed** (502, a timeout, no answer): one line in the group's place in the words of
  [A failure says what happened and offers a way out](a-failure-says-what-happened-and-offers-a-way-out.md), with
  **Try again**. It never takes focus. The library's groups are unaffected.
- DEB-5842 FR-4's *No results for "…"* shows only when the library's groups **and** the Request group are all empty.

### FR-5 — On a TV the D-pad reaches the Request group in page order
The group joins DEB-5842 FR-5's page order as the last group: Down from the library's last group reaches it, Up from it
goes back. However many library titles the search found, the Request group is reachable from the field in **at most
three Down presses** (the design round decides how: the round's lean is below). OK on a tile opens its request page
(R171), the same page the request search opens. **Back from the request page returns to that tile**, as R295 does for
a library result.

### FR-6 — Recent searches
A query whose only results are in the Request group is still a search that found something: DEB-5842 FR-6 remembers
it when a Request tile is opened or the keyboard's Search is pressed.

### FR-7 — Strings
The group's heading and the failure line are new strings in `i18n/en.json`, `da.json` and `fo.json`; Danish and Faroese
land as drafts with a review note, like DEB-5836's. The words are the design round's, written for a viewer who has
never heard of Seerr. The app never names the service: [The words on screen are right](the-words-on-screen-are-right.md)
already took "Seerr" out of viewer text (`search_seerr` reads *Search to request*), and the Ravilo constitution's rule
12 says copy *"says what the viewer can do"* and names none of our parts.

## Design

A product design round with Rannvá (the brief is on DEB-8433's round task). It draws the Search page on the TV
(960 × 540 dp), the phone and the desktop with the Request group in each state of FR-4, and decides FR-3's tile count,
FR-5's placement and FR-7's words. The owner reviews the pictures on the task.

**Lean for FR-5's placement,** stated as a lean: the library's titles are a grid with no fixed length, so a group drawn
under the grid is as far away as the grid is long. The lean is that the title grid stops at one or two rows on the
Search page with its own *See all*, so the Request row sits close under it on every search. The round may draw
something better.

## What this does not do yet

- No request from the Search page itself: OK opens the request page, and the request is made there, as today.
- Search on Ravilo Samsung is unchanged.
- No merging or ranking of library and request results into one list: two groups, the library's first.

## Acceptance

- **Unit** (`:ravilo-ui:desktopTest`, a store test with both calls stubbed): a viewer who may request gets both
  queries on one debounce; the library's groups are drawn while the request call is still pending; AVAILABLE results
  are left out; a 502 draws the failure line and Try again re-asks only the request service; a viewer who may not
  request sends no request query. *No results* shows only when every group is empty.
- **Unit** (Robolectric): from the field, the Request group is reached in at most three Downs with a long title
  result; Back from a request page lands on the tile that opened it.
- **On the TV** (QA): type a word that matches both library titles and titles not in the library. The library's
  results come first, the Request row below, reached in three presses or fewer. OK opens the request page, Back
  returns to the tile. With the request service unreachable, the library's results still show and the Request group
  shows its one line.

## Build order

1. R350's amendment of 2026-12-13 (FR-R350-20 to FR-R350-23): the pill's D-pad edges. No design needed; it ships first.
2. After the design round: FR-1 to FR-7 on the Search page.
