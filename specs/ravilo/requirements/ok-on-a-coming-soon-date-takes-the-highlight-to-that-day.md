# Coming Soon: OK on a date takes the highlight to that day, and an opened card takes it back only once

Task: DEB-9977

## Scope

Touches `:ravilo-ui` only: `UpcomingScreen.kt`. No wire change, no migration, no new string, no design round. Found on
the Stue TV by the QA of DEB-9909 (DEB-9944, leg D2), part of the TV push DEB-9818.

Replaces the first bullet of "Not in this spec" in
[`coming-soon-chips-and-dates-whole-or-gone.md`](coming-soon-chips-and-dates-whole-or-gone.md), which said OK on a date
or on the Missing pill "leaves focus where it was; unchanged". R160, which built the strip, says a date "scrolls to its
section" and the pill "scrolls to it", and nothing about the highlight. Which card of a row takes the highlight is
[`down-into-a-row-lands-on-its-first-tile.md`](down-into-a-row-lands-on-its-first-tile.md) FR-1 and FR-2, used as
written.

The code is shared by every layout. A phone draws no highlight (R298), so nothing a phone viewer sees changes.

## What was seen, and why

On the Stue TV (build `1.83-176-gc99461e23-debug`), Opdag → Coming Soon, with the highlight on a date of the strip:

- **OK on the 4th date, and on the 8th.** The list scrolled to that day and nothing on screen had the highlight. The
  next Down put it on the first card of that day; in another run the next Up put it on a card of the day above.
- **OK on a date after a card had been opened and left with Back.** Three and five seconds later the list was back on
  the day of the card that had been opened, and the highlight was on that card.

Measured in Robolectric in the TV's window (960 × 540 dp at density 2, real text metrics, 28 days of 6 titles):

- **No highlight.** OK scrolled the list and did nothing else, so the date kept the highlight. The chips and the date
  strip are the list's first item; a list keeps the item that holds the highlight when it scrolls it out, and places it
  just above its own top edge, where nothing is drawn: after OK on the 4th date the date was at 251…397 px with the
  list's top at 397 px. The highlight was on a control the viewer could not see, and the next Up or Down started from
  there. This is how OK on a date has worked since the strip was built (R160); `689c51bb2` (DEB-9909) changed where the
  block rests, not what OK does.
- **Taken back.** The card a viewer opens is remembered so that Back lands on it. That memory was never cleared, and
  the day's row asked for the highlight again every time the list brought the row back in. A scroll from the top of the
  list to a later day passes the opened card's day: its row took the highlight in mid-scroll, and the list followed
  the highlight. In the harness the list ended on the chosen day with the highlight on the opened card above the list's
  top edge (67…315 px); on the TV it ended on the opened card's day. One cause, two resting places.

## Requirements

### FR-1 — OK on a date takes the highlight to that day's row

OK on a date of the strip scrolls the list until that day's heading is first under the tab strip, as before, and then
moves the highlight into that day's row: onto its first card, or onto the card that was left there if the row has held
the highlight on this visit (DEB-9895 FR-1 and FR-2). The chips and the strip are not drawn there (DEB-9909 FR-1, the
"not drawn" state). Up, Down, Left and Right go on from that card.

The last date is no exception: the highlight lands on the last day's first card, on screen.

A key pressed while the list is still scrolling wins, as it did before: the scroll stops, the highlight is where that
key put it, and the list does not go on to the chosen day.

A click or a tap on a date does the same. With a mouse the next arrow key then starts from the day that was clicked,
not from a date that is no longer drawn.

### FR-2 — OK on the Missing pill takes the highlight to the overdue row

OK on the Missing pill scrolls the list to the overdue heading and moves the highlight into the overdue row, by the
same rule as FR-1.

### FR-3 — An opened card takes the highlight once

Back from a card's page lands the highlight on that card, as before. That is the only time the memory of the opened
card is used: once the card has the highlight the memory is spent, and nothing gives that card the highlight again
until it is opened again. Scrolling its day out of the list and back in, by a date, by the pill or by walking, leaves
the highlight where the viewer put it.

Only the row that holds the opened card is told about it. A row told about a card it does not hold reports the return
as done at once, which would spend the memory before the right row had used it.

## Acceptance

1. **FR-1, FR-2, FR-3, composed:** `ComingSoonDateJumpTest` (`:ravilo-ui:testDebugUnitTest`, Robolectric with native
   graphics, 960 × 540 dp at density 2, 28 days of 6 titles and 3 overdue ones).
   - OK on the 4th date: that day's row is the list's first item at offset 0 and the highlight is on its first card,
     whole between the list's top and the screen's bottom, at once and 3 s later; Right moves to the second card and it
     is still there 3 s later; Down is the second card of the 5th day.
   - OK on the 8th date: the same for the 8th day; Up is the first card of the 7th day, Down the 8th again.
   - OK on the last date: the highlight is on the last day's first card, on screen.
   - OK on the 1st date, Right to the second card, Up to the block, OK on the 1st date again: the highlight is on the
     second card.
   - A click on the 4th date ends as OK on it does.
   - OK on the Missing pill: the highlight is on the first overdue card, on screen; Right is the second.
   - A card of the 3rd day is opened and its page left: the highlight is on that card and the memory is spent. Up to
     the strip, Right twice, OK: 3 s and 5 s later the chosen day's row is the list's first item and the highlight is
     on its first card.
   - Those seven cases fail on the code before the change.
   - OK on the 8th date and Down three frames later, with the list still short of the 8th day: the highlight is on the
     first card of a day that is on screen, and 3 s later the list has not moved on. This holds before the change too.
2. **Unchanged:** `ComingSoonControlsTest` and `DiscoverRowsSettleTest`'s Coming Soon cases pass as written.
3. **Device only** (a 960 × 540 dp Android TV, `stue-tv`): the report's three runs with a real remote and prod's own
   feed, the highlight visible on a card of the chosen day after each OK; the Missing pill when prod's feed has overdue
   titles.

## Not in this spec

- **A date strip that stays on screen while the list scrolls under it.** That would keep the highlight on the date, as
  DEB-9944's leg D2 expected, and it takes a third of a TV's list height away from the cards for as long as the page is
  open. It is a design round, not a fix.
- **Back after OK on a date.** As anywhere on the page that is not its top: the list returns to the top and the top
  bar takes the highlight (FR-R262-5).
- **How the remote reaches the Missing pill.** Right on the last filter chip stays on the chip; the pill is reached by
  Up from a date under it. As before.
- **The Request tab's opened tile.** Its memory is kept the same way as Coming Soon's was. That tab has no control
  that scrolls the list by itself, so nothing was seen there; it is not changed here.
