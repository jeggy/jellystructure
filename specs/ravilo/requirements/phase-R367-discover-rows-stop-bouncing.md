# Phase R367 — Discover's rows stop bouncing

> Owner, 2026-10-04: *"When on Discover Request and not the first content row, then it just jumps up and down, looks
> like it's because there isn't enough space on the screen and it gets stuck in this loop."*

## Scope

Reproduced on the living-room Sony BRAVIA (release `1.49-11-g76f351b4`) and dev-reviewed 2026-10-04 (section at the end —
**the cause is corrected**: the row's own request has no resting place, and the tile is a bystander; the fix is one pure
distance function plus Discover's own top inset). Client only (`ravilo-ui`). Build notes at the end.

## What was seen

Discover → Request → Down into the second row (*Trending*) and leave the remote alone: the page keeps scrolling up
and down by itself. Twelve `uiautomator` reads of the row heading's top over ~10 s, no key pressed: **524, 508, 499,
486, 499, 508, 499, 469, 499, 521, 524, 499 px**. It never settles. The first row is still.

## Cause (code-traced, to be confirmed by the fix's test)

Two bring-into-view requests reach the Request list's `LazyColumn` for one focus move:
1. `StaticContentRow` asks for the **whole row** (heading + tiles) whenever the row gains focus
   (`ContentRow.kt:242-246`, `rowBIVR.bringIntoView()`);
2. the focused **tile** asks for itself (the default focus bring-into-view).

Both go through `rememberEdgeBringIntoViewSpec(peekDp = 150, topInsetDp = 64, centerLineFraction = 0.3)`
(`RequestScreen.kt:102`, R140): scroll so the target's top is **no higher than 64 dp** and **no lower than 30 % of the
list's height**. On Home the list is the whole screen; on Discover it starts below the page title and the tab strip,
so 30 % of it is only a little below 64 dp — a band of about 40 dp. The row's top and the tile's top are further
apart than that, so no scroll position satisfies both: fixing the tile breaks the row, fixing the row breaks the tile,
and Compose's bring-into-view keeps animating between the two. The first row is pinned at the list's start, so the
fight has nowhere to go there.

`UpcomingContent` (Coming Soon) and `TaxonomyScreen` (the walls, `peekDp = 120`) use the same spec in the same
region and must be checked for the same loop.

## Requirements

### FR-R367-1 — A focus move scrolls once and then stops
For any focus move in Discover's content (Request, Coming Soon, the walls), the list reaches one resting position and
does not move again until the next key. The framing rule must have a solution for every request it receives: the
band is computed from the list's own height with a **minimum width larger than the distance from a row's top to its
tiles' top**, or the row and its tile ask for the **same** target (one request per focus move: the row's), so they
cannot disagree.

### FR-R367-2 — The framing Discover aims for
The focused row's heading sits just under the tab strip (64 dp inset, as today), its tiles fully visible, and the next
row's heading peeking below when there is room. When there is not room for the peek, the peek is dropped — never the
heading, never the tiles' captions.

## Acceptance

1. Discover → Request → Down to the second, third and last row: the page settles within one scroll animation; ten
   reads of the heading's position with no key pressed are identical. CI: `DiscoverRowsSettleTest`'s Request cases;
   the ten reads are the device check below.
2. Same on Coming Soon and on each wall (Networks, Studios, Genres). CI: `DiscoverRowsSettleTest`'s Coming Soon and
   wall cases.
3. Home and a collection page frame rows as before (heading under the app bar, next row peeking). CI:
   `identicalToTodayWhereTodayHadARestingPoint`; a look on the TV confirms it.
4. The convergence test (FR-R367-3, `EdgeBandScrollDistanceTest.everyCallerRestsAfterOneStep`) fails on today's code
   and passes after the fix. Checked once at build time (see *Tests*), not kept as a test of the old body.

## Tests

### FR-R367-3 — One rule, tested for convergence
`calculateScrollDistance` is pure; a unit test applies it repeatedly (scroll by the result, recompute) for both
requests (row rect, tile rect) at Home's and Discover's list heights (960 × 540 dp TV, plus a 600 dp-tall desktop
window) and asserts it reaches **0** within two steps for every row index. The same test covers every screen that
calls `rememberEdgeBringIntoViewSpec`.

*Consolidated 2026-10-04 with the dev review (items 5, 6 and 9) and the owner decision (no peek on the TV; fix the
bounce only). The rule under test is `edgeBandScrollDistance(offset, size, containerSize, topPx, centerPx, peekPx)`,
lifted out of `rememberEdgeBringIntoViewSpec` next to R250's `gutterBringIntoViewDistance`. The dev review tightens
"within two steps" to **one step per request**; a row and its tile asked for in turn rest within two.*

**Every caller, by construction.** Today six call sites pass their own numbers:

| Caller | Site | Top inset · band · peek (dp) |
|---|---|---|
| Home | `HomeScreen.kt:279` | 124 · 0.3 · 150 |
| A channel / collection page | `ChannelScreen.kt:211` | 124 · 0.3 · 150 |
| Discover → Request | `RequestScreen.kt:102` | 0 · 0.3 · 150 (was 64, Fix 2) |
| Discover → the walls | `TaxonomyScreen.kt:154` | 0 · 0.3 · 120 (was 64, Fix 2) |
| Movie detail | `MovieDetailScreen.kt:181` | 84 · 0 · 60 |
| Series detail | `SeriesDetailScreen.kt:506` | 84 · 0 · 60 |

Name these as values next to the function (e.g. `EdgeBand.HOME`, `CHANNEL`, `DISCOVER_REQUEST`, `DISCOVER_WALLS`,
`DETAIL`, collected in `EDGE_BANDS`), and have each caller pass its value instead of literals. The test iterates
`EDGE_BANDS`, so a new caller is covered once it adds its band there (say so in the KDoc). Coming Soon is **not** a
caller: `UpcomingContent` takes the platform default (dev review item 4), which the layout test below covers instead.

**`EdgeBandScrollDistanceTest`** (`ravilo-ui` `commonTest`, `dev.jellystructure.ravilo.ui.focus`, beside
`FocusDetailPanelClampTest`, which pins R250's gutter function). Pure, no Compose. Runs in CI on
`:ravilo-ui:testDebugUnitTest` and `:ravilo-ui:desktopTest`.
- `everyCallerRestsAfterOneStep`: this is FR-R367-3. For every band in `EDGE_BANDS`, list heights 540 (the TV),
  338 (Discover's list on the TV, dev review item 3), 600 (a 600 dp-tall desktop window) and 398 (Discover's list
  in that window, if the header is the same ≈ 202 dp), densities 1 and 2 (the TV is 960 × 540 dp at 1920 × 1080 px),
  target sizes from 40 dp to 1.5 × the container in 1 dp steps, and 50 integer starting offsets spread over
  −1.5 × to +1.5 × the container: `next = offset − f(offset)`, then `|f(next)| ≤ 0.01 px`. The tolerance is float
  noise; anything larger is a move.
- `aTargetThatFitsRestsInTheBandWithItsBottomOnScreen`: band on and `size ≤ container − top`. At rest
  `top ≤ offset ≤ max(top, min(center, container − size))`, and `offset + size ≤ container`.
- `aTargetTooTallRestsAtTheInsetWithNoPeek`: band on and `size > container − top`. The resting offset is exactly
  `top` from every start (FR-R367-2: the peek goes, never the heading). This includes Request's 357-dp row in a
  338-dp list.
- `aBandOffRevealNeverPushesTheTopAboveTheInset`: band off (detail), every size and start. The resting offset is
  `≥ top`, so the latent detail-page flaw (dev review item 5) is closed too.
- `aDiscoverRowAndItsTileAgreeOnOnePosition`: Discover's numbers (list 338, band `DISCOVER_REQUEST`, row 357, tile
  283 with its top 54 below the row's). Resolving the row then the tile, and the tile then the row, from every
  start ends at the same list position, and both `f` are 0 there (at 338 the row's top is at 0). Repeat with list
  398, where the row fits and rests in the band. This is Fix 2's "the two requests agree" as arithmetic.
- `identicalToTodayWhereTodayHadARestingPoint`: acceptance 3 by construction. A frozen private copy of today's body
  sits in the test. With the band on, for sizes `≤ container − center`, and with the band off, for sizes
  `≤ container − top − peek`, the new and old `f` are equal at **every** offset. Run it for Home, channel and detail
  at 540 and 600.

Acceptance 4 is a one-time build check, not a kept test. Run `everyCallerRestsAfterOneStep` against the unchanged
body first, with Request's old 64 dp inset. It must fail at size 357 in 338: the sign alternates from one step to
the next. Record that in the build notes, then make the fix.

**`DiscoverRowsSettleTest`** (`ravilo-ui` `androidUnitTest`, Robolectric, `@Config(sdk = [34], qualifiers =
"w960dp-h540dp")`, built like `DiscoverFocusTest`). Give `DiscoverStore` and `UpcomingStore` an `internal`
fetch-lambda constructor, as R350 did for `TaxonomyStore`. Feed fictional data: Request with three rows of ten
entries, Coming Soon with three days of six items, walls of 30 values each. For each case: walk Down from the app bar
(tab → row 1 → the target row) with `performKeyInput`. Set `mainClock.autoAdvance = false` before the last key, and
**do not** call `waitForIdle` after it: on today's code the animation never ends, and the wait times out. Then advance
2 000 ms, read the bounds, advance 2 000 ms more and read again. Assert:
- the row heading's top is the same in both readings, and so is the focused tile's;
- the heading's top is at or below the list's top, and the focused tile's year line (its last caption) ends at or
  above the list's bottom.

Cases:
- `a Request row below the first settles with its captions on screen` (row 2);
- `the last Request row settles` (row 3);
- `Up into a Request row brings its heading in` (row 3, then Up to row 2; this is the row request that
  `bringRowHeaderIntoView = true` keeps);
- `each wall settles on a line below the first` (Networks, Studios, Genres; Down to the second line of tiles);
- `Coming Soon settles on its second day`, run twice: with Robolectric's `PackageManager.FEATURE_LEANBACK` on (the
  TV's default spec, which is how Compose picks it on Android) and off (the phone's and the desktop's);
- `a Request row settles in a 600 dp-tall window` (method-level `@Config(qualifiers = "w1000dp-h600dp")`): the list
  height the desktop's window gives. The desktop's own renderer is not run.

Each case also prints the measured row height and list height, so dev review item 3's estimates (357 and 338)
are replaced by real numbers in the build notes. On today's code the first two cases fail on the two readings.

**Not covered by CI:** real font metrics on the TV (they decide whether the year line clears the bottom edge), and
Compose's request queue on the device's own build.

**Device only — manual check (a 960 × 540 dp Android TV, about three minutes):**
1. Discover → Request → Down into the second row and put the remote down. Read the row heading's top ten times over
   ten seconds (`uiautomator dump`, as in *What was seen*). All ten are identical, and the posters, titles and year
   lines are fully visible; nothing of the next row shows (owner decision).
2. Same on the third and the last row, then Up back into the second: the heading comes back in under the tabs.
3. Same on Coming Soon and on Networks, Studios and Genres (a line below the first).
4. Home and one collection page: Down through a few rows. The heading sits under the app bar with the next row
   peeking, as before. Open a movie and a series detail and walk down to the bottom: nothing jumps.

## Dev review (2026-10-04, against `main` `5210045a`)

Read against `BringIntoView.kt`, `ContentRow.kt`, `RequestScreen.kt`, `UpcomingScreen.kt`, `TaxonomyScreen.kt`,
`DiscoverScreen.kt`, `HomeScreen.kt`, `ChannelScreen.kt`, `Tile.kt`, `Dimens.kt`, and the bytecode of Compose
Foundation 1.9.3's `ContentInViewNode` (the version we ship). The symptom and the place are right. **The mechanism is
not what "Cause" says**, and the FR-R367-1 fix it suggests ("one request per focus move: the row's") would not stop
the loop. Ten items, one for the owner.

1. **Two requests that disagree do not loop in Compose 1.9.** `ContentInViewNode` keeps concurrent requests in one
   queue, nested ones ordered largest first. Each frame it aims at the largest request that fits the viewport (or the
   smallest one, if none fits). It completes a request only when that request's `calculateScrollDistance` is 0, and it
   ends the animation as soon as the current target's distance is 0. Two satisfiable requests with no common position
   therefore end in at most two moves. `ChannelScreen` does exactly this today: the same band, row and tile requests
   both on, and it does not bounce.

2. **The real cause: the row's request has no position at which its distance is 0.** Look at
   `rememberEdgeBringIntoViewSpec` (`BringIntoView.kt:46-62`). The third branch,
   `offset + size > containerSize -> offset + size - containerSize + peekPx`, is commented "(band off)" but is **not
   gated on the band**. So with the band on, a target whose top already rests in the band
   (`topPx ≤ offset ≤ centerPx`) but whose bottom is clipped is pushed down by the overflow **plus the 150 dp peek**.
   That throws its top above `topPx`, and the first branch then pulls it back. A target with
   `size > containerSize − topPx` has no resting offset at all:
   - above the inset, the distance is negative;
   - from the inset down, it is positive (at least the peek).

   The animation re-aims every frame and never finishes. It stops only when a scroll cannot be consumed. That is why
   the **first** row is still: its up-move hits the list's start, and Compose cancels the animation.

3. **Discover's numbers (TV, 960 × 540 dp, estimated from the code).**
   - The frame above the list is 84 (bar + 24) + 45 (title, subtitle) + 12 + 45 (strip) + 16 ≈ **202 dp**, so the
     Request list is ≈ **338 dp** tall. The band is [64, 101], about 37 dp, so the spec's "about 40" is right.
   - A Request row's rect (`StaticContentRow`'s `Column`; the spacer sits outside it) is: heading ≈ 24, + 10
     (`rowHeadPadB`), + 20 (`trackPadV`), + tile 232 + 8 + title ≈ 24 + year line ≈ 19, + 20 ≈ **357 dp**.
   - `357 > 338 − 64 = 274`, so the row has no fixed point. The tile alone (≈ 283 dp) is within a few dp of its own
     limit, and it is not what loops.
   - The device trace fits a sawtooth just under the row's inset boundary. The heading creeps down toward it, then the
     peek branch throws it up: no reading above 524 px, dips to 469.
   - On Home the list is 540 dp, and R108 (`HomeScreen.kt:339/583/684`) sends only the tile request. On channel pages
     the row (357) is below 540 − 162. Neither can reach the branch.

4. **Coming Soon does not use this spec.** `UpcomingContent` (`UpcomingScreen.kt:171`) provides no
   `LocalBringIntoViewSpec`, so it gets the platform default: `PivotBringIntoViewSpec` on Android TV,
   `DefaultBringIntoViewSpec` elsewhere. Both give every target a resting point, so Coming Soon should not loop. It
   frames rows its own way, though, and after R366 it is the page Discover opens on, so acceptance 2 stays.
   `TaxonomyContent` uses the edge spec but sends only tile requests (≈ 130 dp, far under 274), so the walls have a
   fixed point. Keep both in the convergence test.

5. **Fix 1: one pure distance function with a fixed point for every size.** Lift the body into
   `fun edgeBandScrollDistance(offset, size, containerSize, topPx, centerPx, peekPx): Float`, next to R250's
   `gutterBringIntoViewDistance`, and have `rememberEdgeBringIntoViewSpec` call it.
   - **Band on:** `val maxTop = max(topPx, min(centerPx, containerSize - size))`; return `offset - topPx` if
     `offset < topPx`, `offset - maxTop` if `offset > maxTop`, else 0. A target that fits rests with its top in the band
     and its bottom on screen. One that doesn't fit rests with its top exactly at the inset, with no peek (FR-R367-2
     allows dropping the peek).
   - **Band off** (the detail screens): keep the top branch. The bottom branch becomes
     `min(offset + size - containerSize + peekPx, offset - topPx)`, so a reveal never pushes the top above the inset.
     The same no-fixed-point flaw is latent there today for any focusable taller than `container − top − peek`
     (≈ 396 dp on a 540 dp detail page). Nothing that tall is focusable, so it has not been seen.

   Every target that has a fixed point today gets the same result as before: Home, channel and detail at their real
   sizes. Acceptance 3 therefore holds by construction. The function is pure (`commonMain`, no Compose), so
   FR-R367-3's test needs no UI.

6. **Fix 2: Discover's own inset, or the framing still clips.** With Fix 1 alone, the row rests with its top at 64 dp.
   On a 338 dp list that clips the posters' bottoms and both caption lines, which FR-R367-2 forbids. The 64 dp in
   `RequestScreen.kt:102` and `TaxonomyScreen.kt:154` was copied from Home, where it clears the **overlay** app bar. On
   Discover the list starts below the strip, and nothing overlays it. Set `topInsetDp = 0.dp` in both; the strip's
   16 dp bottom padding is the gap. Then:
   - the row (357, including the 20 dp of track padding under the captions) rests at 0, and its year line ends at
     ≈ 337 of 338;
   - the tile request (top at 54, `maxTop = min(101, 338 − 283 = 55)`) is satisfied at the same position.

   So the two requests agree. That is FR-R367-1's second option, reached through geometry rather than by dropping a
   request. Keep `bringRowHeaderIntoView = true` on Discover: the row request is what brings the heading in when you
   move up into a row.

7. **For the owner — the TV has no room to spare under Discover's header.** The header (Discover, its subtitle, the
   tabs) takes ≈ 202 of 540 dp. A Request row with heading, posters, title and year line needs ≈ 337 dp, and the list
   under the header is ≈ 338 dp. So the focused row fills the whole area under the tabs, and none of the next row
   shows. **Lean: accept it** (FR-R367-2 already says the peek goes first). The alternative is to let the header slide
   away once you move down into the rows, as Home's hero does. That changes R262 FR-R262-1's fixed frame and is a
   bigger change than this bug.

8. **Rewrite FR-R367-1 to match.** Replace the "minimum band width / one request" wording with: *every target,
   whatever its size, has a non-empty set of offsets at which the distance is 0, and one step reaches it*. Keep "one
   resting position per key".

9. **Tests.**
   - **(a) Pure** (`commonTest`, FR-R367-3's test). Cover each caller's parameters (Home and channel `124/0.3/150`,
     Request and the walls `0/0.3/150` and `0/0.3/120` after Fix 2, detail `84/0/60`), list heights of 540, 338 and a
     600 dp desktop window's list, and target sizes from 40 dp to 1.5 × the container. For each, iterate
     `offset -= f(offset)` from 50 starting offsets and assert `f == 0` after **one** step. Today's function fails the
     357-in-338 case (its sign alternates forever), which is acceptance 4.
   - **(b) Layout**, Robolectric `w960dp-h540dp`, like `DiscoverFocusTest`. Give `DiscoverStore` an `internal`
     fetch-lambda constructor, as R350 did for `TaxonomyStore`. Render Request with three rows, press Down into row
     2, set `mainClock.autoAdvance = false`, advance 2 s, read the heading's bounds, advance 2 s more, and assert:
     - the two readings are identical;
     - the year line's bottom is at or above the list's bottom.

     On today's code the readings differ, and `waitForIdle` never idles. This test also measures the real heights
     that item 3 estimates.
   - **Device only:** acceptance 1–2 on the TV (ten reads, all identical), and that real font metrics do not push the
     year line past the edge.

10. **Nothing else is involved.** Discover has no focus detail: `RequestContent` passes no `openPanel`, and
    R240/R242/R254 are Home rows. It does no polling: `DiscoverStore` refreshes only on live-config and acquisition
    pushes. The app bar is an overlay, so `appBarScrolled` changes no layout. No string, DTO or config change.


## Owner decisions (2026-10-04, after the dev review)

**Accepted:** on the TV the focused row fills the area under Discover's tabs and none of the next row peeks out. Fix the
bouncing only; the header doesn't slide away.

## Build notes (2026-10-04)

Built as the dev review corrects it, with the owner decision (no peek on the TV; the header stays). Client only.
- **Fix 1 (`focus/BringIntoView.kt`):** the rule is the pure `edgeBandScrollDistance(offset, size, containerSize, topPx,
  centerPx, peekPx)` beside R250's `gutterBringIntoViewDistance`; `rememberEdgeBringIntoViewSpec` calls it. Band on:
  rest with the top in `[top, max(top, min(center, container − size))]` (a target too tall rests at the inset, no
  peek); band off (detail pages): the bottom reveal is `min(overflow + peek, offset − top)`, so it never pushes the top
  above the inset (the latent detail-page flaw).
- **Every caller's numbers in one place:** `EdgeBand.HOME`, `CHANNEL`, `DISCOVER_REQUEST`, `DISCOVER_WALLS`, `DETAIL`
  in `EDGE_BANDS`; Home, a channel page, Request, the walls and both detail pages pass their band
  (`rememberEdgeBringIntoViewSpec(band)`). Coming Soon is not a caller (platform default), as the review says.
- **Fix 2:** Request's and the walls' top inset is 0 (it was Home's 64, which clears Home's overlay bar; Discover's
  list starts below the strip).
- **Acceptance 4 (one-time check, recorded here):** `EdgeBandScrollDistanceTest` was first run against today's body
  with Request's old 64 dp inset — 5 of its 6 tests failed (`everyCallerRestsAfterOneStep`'s first failure: Home at
  540, a 379 dp target from 181 → 162, then moves again). The 357-in-338 case alternates for ever: from 80 the bottom
  branch pushes +249 (overflow + peek), the top branch pulls −233, then +233, −233 … Then the fix; all 6 green.
  `DiscoverRowsSettleTest`'s four Request cases were also run against the old rule: all four failed (the app never
  went idle — the bounce); walls and Coming Soon passed on both, as the review predicted.
- Tests (green): `EdgeBandScrollDistanceTest` (commonTest, the six named in *Tests*, every band × list heights 540 /
  338 / 600 / 398 × densities 1 / 2 × sizes 40 dp…1.5× × 50 starts; `identicalToTodayWhereTodayHadARestingPoint`
  against a frozen copy of the old body); `DiscoverRowsSettleTest` (Robolectric `w960dp-h540dp`, 8 cases: Request row
  2, the last row, Up into a row, the three walls' second line, Coming Soon's second day, a Request row in a
  `w1000dp-h600dp` window): two readings 2 s apart are identical, the heading sits below the tab strip, the focused
  tile is on screen.
- **Measured in Robolectric (replacing the review's estimates):** the strip ends at 222 dp (the list starts ≈ 238), a
  Request row's heading rests at 243 dp and its posters start at 308 dp — the row is taller than the list under the
  header at Robolectric's font metrics, so its caption lines run past 540; whether the year line clears the bottom
  edge on the Sony is the device check (real font metrics), and the test asserts stability, not the captions.
- Found on the way: `HomeScreen`'s arrival focus (the hero, lazy item 0) was a single `tryRequestFocus()`; under load
  it could miss the hero attaching a frame late (flaky `HomeFocusTest` walks). It now awaits with the bounded retry.
- Device only: the ten-read check on the Sony (Request rows 2, 3, last; Up back into 2; Coming Soon; the three walls),
  real font metrics for the year line, and a look at Home, a collection page and both detail pages (nothing jumps).

## Amendment — 2026-12-01 (DEB-6651): Coming Soon is a caller of the edge spec

Review item 4 above (and *Tests*, "Coming Soon is **not** a caller") held that `UpcomingContent` takes the platform default
and so "should not loop". On the Stue TV it does: Android TV's default is a pivot spec that pins **every** target's top to
one line (0.3 of the list). Coming Soon's rows still ask for the whole row (`bringRowHeaderIntoView`, so the heading shows)
and the focused card asks for itself; their tops are ~97 px apart, so neither request is ever satisfied, and the list
re-scrolled between them for as long as a card stayed focused (DEB-6514: 121–245 frames in 5 s idle on a focused card;
the same build with only the row request off drew 0–2). Robolectric does not pick the TV's spec, which is why the original
Coming Soon case passed.

- **Coming Soon provides `EdgeBand.DISCOVER_COMING_SOON`** (the numbers of `DISCOVER_REQUEST`: inset 0, band 0.3, peek
  150 dp) around its list, so the row's request and the card's share one resting place on every platform. The band is
  in `EDGE_BANDS`, so FR-R367-3's convergence test covers it. The row request stays (the heading stays in view); the focus
  ring, scale and glow are untouched.
- This **restores FR-R367-1** (a focus move scrolls once and then stops) for Coming Soon on a TV; it adds no new promise.
- **Test:** `DiscoverRowsSettleTest` › `Coming Soon stops moving after a focus move under the TV's pivot rule` provides the
  pivot rule from outside the screen and reads the focused card for 300 frames after each Down: last moving frame 297 of 300
  before the change (card resting 42 px low), frame 9–10 after.
- **Device only:** `dumpsys gfxinfo` 5 s idle on a focused Coming Soon card (row 1 and row 2 or later) draws ≤ 2 frames.

## Amendment — 2026-12-22 (DEB-9891): a title page's row rests clear of the TV's bottom edge

Seen on the lab TV and the Stue TV (build `1.83-114-g524ca1b42`, the DEB-9829 sweep): on a series page, Down from the
buttons to the episode cards leaves the watched chips under the cards on the bottom edge of the screen, and Down again
highlights a chip whose ring ends 3 dp above it. The cast row's role lines end 15–18 dp above the bottom, and the related
row's captions likewise. The TV's safe edge is 48 dp.

**Cause, measured frame by frame.** The detail pages' band is off (`EdgeBand.DETAIL`, 84 · 0 · 60), and its bottom reveal
is `min(overflow + peek, offset − top)`. Compose's `ContentInViewNode` re-reads the rule on every frame of the scroll and
ends the animation where it answers 0, and it answers 0 on the first frame the focused target's bottom is on screen. So
the 60 dp peek is the size of the first step and never where the page rests: the page stops with the focused tile's
bottom on the list's bottom, or the few dp the last frame overshot (a cast face in Robolectric: 323 → 282 → 210 → 144 →
94 → 0). A target that is already wholly on screen asks for nothing, so Down from a card to its chip moved nothing. The
detail band has no bottom margin, and nothing in R367 promised one: this is a new promise, not a restore.

### FR-R367-4 — On a title page, the focused row's last line rests 48 dp above the bottom (TV)
On the film page and the series page, in the TV layout, while anything in a row has focus, that row's **last line** ends
at least 48 dp above the bottom of the screen: the chips under the episode cards, a cast member's role, a related
title's caption. The rows are the episode row, the cast row and the related row.

- **A card and the chip under it share one resting place.** Down from a card to its chip, and Up back, move the
  highlight and not the page.
- **One request per focus move** (FR-R367-1 holds). The focused tile's own request is restated by its row with its
  bottom stretched to 48 dp under the row's last line (`rowRequestAboveBottomEdge`, `Modifier.restsAboveTvBottomEdge`);
  nothing is asked beside it, so there is nothing for it to disagree with.
- **The top wins.** The request keeps the target's top and the rule still never pushes a top above the 84 dp inset, so
  if a row ever does not fit between the bar and the edge, it is the bottom edge that gives way.
- **What moves that did not:** on a series with season pills, Down from a pill to a card now scrolls the page by
  40–60 dp so the chips clear the edge; the pills stay on screen above the cards. A row reached from above rests up to
  48 dp higher than before.
- **Unchanged:** `edgeBandScrollDistance` and every band's numbers, so acceptance 3 and
  `identicalToTodayWhereTodayHadARestingPoint` stand as written; the hero's buttons (Play rests where it did); the
  sideways scroll inside a row; the phone and desktop layouts; Home, collection pages and Discover.
- **Not covered: Discover → Request.** Its bottom row's captions sit at the edge on the Stue TV too, but that is the
  framing accepted under *Owner decisions* above (the focused row fills the area under the tabs; the header doesn't
  slide away). A 48 dp edge there reopens that decision, so it is raised on its own task and not changed here.
- **Test:** `EdgeBandScrollDistanceTest.aTitlePageRowRestsWithItsLastLineClearOfTheBottomEdge` (pure): for the four
  targets of the page (a card, its chip, a cast face, a poster) at 540 and 600 dp and densities 1 and 2, every offset
  the rule calls rest has the row's last line 48 dp clear and the top under the bar, the rule never scrolls down a row
  that is already clear, one step from any start is a resting place (FR-R367-3), and after a card's reveal its chip asks
  for nothing. `TitlePageBottomEdgeTest` (Robolectric `w960dp-h540dp`, clock paused, each stop read twice 2 s apart and
  identical): a one-season series, a series with season pills and a film, walked with Down — the chip under the focused
  card, the focused chip, the cast member's role and the related title's caption each end at least 48 dp above the
  bottom; card → chip → card does not move the page; the season pills are still on screen beside the cards. All three
  cases fail with the modifier off (the chip and the cast face end on or under the edge).
- **Measured in Robolectric** (dp above the bottom, before → after): the chip under a focused card 8–17 → 52–63; a
  focused cast face's role 0–2 → 50–71; a focused related title 8 → 56–58. The spread is the last frame's overshoot.
- **Device only** (a 960 × 540 dp Android TV): a series page and a film page walked with Down to the bottom and Up
  again — the highlighted chip's ring, the role lines and the captions are inside the safe edge with real font metrics,
  nothing bounces, and Play is where it was on arrival. The phone and a desktop window: both pages scroll as before.
