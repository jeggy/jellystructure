# Coming Soon on the TV: the chips and the dates are whole or not drawn, the dates walk back to the first, and a focused date has the ring

Task: DEB-9909

## Scope

Touches `:ravilo-ui` only: `UpcomingScreen.kt`, and one pure rule beside the framing rules in `focus/`. No wire change, no
migration, no new string. Found in the Android TV D-pad sweep (DEB-9829), part of the TV push DEB-9818.

The page's framing rule keeps its numbers (`EdgeBand.DISCOVER_COMING_SOON`, R367 FR-R367-1 as restored by DEB-6651); FR-1
corrects its answer in one case. FR-2 gives the date strip the gutter rule that
[`seven-small-tv-papercuts.md`](seven-small-tv-papercuts.md) FR-11 gave the rows of tiles (R250 FR-R250-6). The code is
shared by every layout; the three FRs are about focus moved by a remote or a keyboard. A page scrolled by pointer, touch
or wheel rests where the viewer leaves it.

## What was seen, and why

On the Stue TV (build `1.83-114-g524ca1b42`): with a card further down focused, the filter chips and the date strip were
drawn half-cut under the tab strip; after a walk Right along the dates and Left back, the strip did not return to a whole
first date on the page's edge; and a focused date was a faint tint that read as a mark on that day.

Measured in Robolectric in the TV's window (960 × 540 dp at density 2, real text metrics, 28 days of 6 titles):

- **Half-cut.** The chips, the Missing pill and the date strip are the list's first item, and the band rests a focused
  row anywhere in the list's top 30 %. Down from a date to the first day scrolled the list 18 dp: the chips were cut by
  the list's top edge, the strip whole under them.
- **The walk back.** The strip was a lazy row with no rule of its own, so it inherited the page's vertical band and held
  the focused date 30 % of the way along. Left and Right asked the neighbouring date for focus directly; a date that has
  scrolled off the strip is not composed, so the request did nothing. Walked to the last date and back, the highlight
  stopped on the 12th of 28 with the first eleven out of reach. The strip also sat inside the page's 48 dp padding, so
  a date leaving it was cut 48 dp in from the screen's edge.
- **The tint.** A focused date was the accent at 25 % over its fill, with no ring. Nothing on the strip marks today.

### FR-1 — The chips and the date strip are whole or not drawn

When focus moves, the block that holds the filter chips, the Missing pill and the date strip rests in one of two
states: **whole**, its top on the list's top edge, or **not drawn**, the focused row's heading first under the tab strip.
It is never cut by the list's top edge, and the strip is never there without its chips.

- **Focus in the block** (a chip, the pill, a date): the block is whole. Up from the first day into the block brings
  all of it back, not only the control that took focus.
- **Focus on a day's row or the Missing row:** where the band's own resting place leaves the block whole (a window tall
  enough for the block and the row), it stays. Where it would cut the block, the block goes and the focused row's
  heading rests on the list's top edge.
- **The band is corrected, not replaced** (`wholeOrGoneScrollDistance` over `edgeBandScrollDistance`). Both whole
  states are places where the corrected rule answers 0 for the row's request and for the tile's, so FR-R367-1 and
  FR-R367-3 hold: one resting place, reached in one move, and nothing re-aims.
- **A block taller than the list** cannot be shown whole and is left to the band.
- **What moves that did not:** on the TV, the first day's row rests with its heading on the list's top edge instead of
  part-way down it.

### FR-2 — The date strip keeps the page's edge and walks both ways

- The strip runs to both screen edges and pads itself 48 dp (`raviloHPad`) on each side: the first date rests on the
  page's left edge, the last on its right, and a date leaving the strip is cut by the screen's edge, as a tile of a row
  is (FR-11).
- The focused date rests wholly between the two 48 dp gutters (`gutterBringIntoViewDistance`), the strip's own
  horizontal rule in place of the page's vertical band.
- Left and Right move one date at a time along the whole strip, in both directions. A date that is not drawn is
  scrolled in first and then takes focus. Left on the first date and Right on the last stay where they are.

### FR-3 — The focused date draws the focus ring

A focused date draws the 2 dp focus ring in the theme's ring colour on its own 10 dp shape — `chipFocusRing`, the ring of
the filter chips above it. Its fill is `surfaceVariant` focused or not; the 25 % accent tint is gone. The ring's modifier
is always in the chain (R338). No date is marked as today, as before.

## Acceptance

1. **FR-1, pure:** `WholeOrGoneScrollDistanceTest` (`commonTest`): a distance that leaves the block whole or takes it
   out stands; a target below a cut block gets the block's whole height, a target inside it gets the block's top; a
   block taller than the list is left alone; and over list heights 237–837 dp, block heights 34–180 dp, row heights
   120–340 dp, densities 1 and 2 and every start, one step for a chip, a date, a row or a card ends whole-or-gone and
   the next step is 0.
2. **FR-1, FR-2, FR-3, composed:** `ComingSoonControlsTest` (`:ravilo-ui:testDebugUnitTest`, Robolectric with native
   graphics, 960 × 540 dp at density 2). A walk Down through four days and Up again: at every stop every placed chip
   and date is wholly under the list's top edge or none is, the block is gone on each day and whole again when Up
   reaches it, and the focused item is on screen; the same walk in 1280 × 720 dp, and in 1920 × 1080 dp, where the
   block stays whole on the first day. Right along all 28 dates and Left back: each press moves one date, each focused
   date rests between the gutters, and the walk ends on the first date at 48 dp. The focused date's edge pixel is the
   ring colour, its neighbour's is not, and the two fills are the same pixel. All five cases fail on the code before
   the change.
3. **Unchanged:** `DiscoverRowsSettleTest`'s Coming Soon cases (the list stops moving within 60 frames of a key, under
   the TV's pivot rule and the platform default, in every window) pass as written.
4. **Device only** (a 960 × 540 dp Android TV, `stue-tv`): the three steps of the report with real fonts and a real
   remote; the ring told from the fill at viewing distance; Opdag → Anmod's header where it was.

## Not in this spec

- **OK on a date or on the Missing pill.** It scrolls the list to that day and leaves focus where it was; unchanged.
  *Amended 2026-12-22 (DEB-9977):* "where it was" is a date the scroll has just taken off the screen, so the TV was
  left with no highlight. OK now takes the highlight to that day's row:
  [`ok-on-a-coming-soon-date-takes-the-highlight-to-that-day.md`](ok-on-a-coming-soon-date-takes-the-highlight-to-that-day.md).
- **Which control Up from the first day reaches.** A date in the TV's 960 dp window (the test pins it); the chips in a
  window wide enough that the strip's centre is further from the card than the chips are. That is the focus search's
  geometry, as before.
- **A mark for today on the strip.** There is none; whether there should be is a design question.
