# The TV guide: Right from a channel lands on what is on now

Task: DEB-9897

## Scope

Touches `:ravilo-ui` only, `LiveTvGuideScreen.kt`, in the TV layout. No wire change, no migration, no new string.
Found in the Android TV D-pad sweep (DEB-9829), part of the TV push DEB-9818. Same screen as
[`seven-small-tv-papercuts.md`](seven-small-tv-papercuts.md); none of its FRs is changed.

### FR-1 — Right from a channel's name focuses the programme that is on now

With a channel's name focused, Right moves focus to that line's on-now cell (the one whose start is at or before now and
whose end is after it), not to the first cell of the line, which can be a programme that is already over and partly
scrolled off. A line with no on-now cell keeps the focus search it has today.

### FR-2 — A focused channel is not drawn like an on-now cell

An on-now cell is filled `accentDim`. A focused channel's name block is filled `surfaceVariant` and carries the 2 dp focus
ring, so the highlight and "on now" never read as the same purple.

## Acceptance

1. **FR-1:** `LiveTvGuideRightFromChannelTest` (`:ravilo-ui:desktopTest`): a line with a past, an on-now and a later
   programme, Right from the channel focuses the on-now one.
2. **FR-2:** a colour and ring change, not testable in the desktop harness; it goes to the QA row (`lab-tv`).

## Amendment 2026-12-22 (DEB-10004) — Right from a channel's name never leaves that channel's line

QA on DEB-9903 (`lab-tv`, prod) found what FR-1's last sentence allowed. A line with no on-now cell was left to the focus
search, and when no cell of that line was on screen the search took a cell of the line above: another channel's first
programme, over for two hours, with the whole guide scrolling back to it. Left from there went to that other channel's
name. A line reading *No program info* did the same. FR-1's last sentence is withdrawn and FR-3 takes its place.

### FR-3 — Right from a channel's name moves along that channel's line, or does nothing

With a channel's name focused, Right is decided by that channel's own listings and by nothing else on the page:

1. **A programme is on now** — focus moves to it (FR-1). That holds wherever the guide has been moved to: when the on-now
   cell is not on screen the guide moves to show it, as it does for any cell that takes focus, and focus lands on it. It
   also holds after that cell's details have been opened and closed; until this amendment the cell then answered only to
   the Back of [`seven-small-tv-papercuts.md`](seven-small-tv-papercuts.md) FR-1, and Right from the name did nothing.
2. **Nothing is on now, and a programme starts later** — focus moves to the next programme of that line (the first one
   that starts after now), on screen or not; the guide moves to show it in the same way.
3. **Neither** (the line reads *No program info*, or its last listed programme has ended) — Right does nothing. Focus
   stays on the name, and OK there still tunes the channel.
4. **A radio station with no guide** — focus moves to its *Live radio* block, as before.

Focus never moves to another channel's line and never to a programme that has ended.

### Acceptance (DEB-10004)

1. **FR-3:** `LiveTvGuideRightFromChannelTest` (`:ravilo-ui:desktopTest`), with the arrow keys moving focus natively as
   they do on a TV, so a Right that is not handled is seen to leave the line: a line with no listing and a line whose
   only programme has ended keep focus on the name; a line with nothing on now takes its next programme, also when that
   one is hours ahead and not drawn; the on-now cell is reached after the guide has been moved away from it, and after
   its details were opened and closed; a radio station with no guide takes its *Live radio* block.
2. **FR-3 on Android's own focus search:** `LiveTvGuideRightFromChannelAndroidTest` (`:ravilo-ui:testDebugUnitTest`,
   Robolectric, TV qualifiers): the no-listing line and the ended-programme line keep focus on the name, where the code
   before this amendment moved it off the name, and a line whose next programme is six hours ahead takes that programme.
3. A remote on a real TV is not in CI; the QA row repeats items 1–3 of FR-3 on `lab-tv` against prod's lineup.

### Not in this amendment

Right and Left **from a programme cell** are still the focus search's, and this amendment does not change them. Two
things seen while reproducing the finding are filed on their own rows rather than changed here: a cell that is not
drawn cannot be found by the search, so Right from a cell that ends at the screen's right edge has no cell of its own
line to go to; and a line whose listings end before the visible window is drawn at the window's left edge, under hours
it does not belong to.

## Amendment 2026-12-22 (DEB-10017) — Right and Left along a line, and every line under its own hours

The two things the amendment above left on their own rows, seen while DEB-10004 was reproduced in the desktop and
Robolectric harnesses and not on a device. On a line of nine one-hour programmes Right went from the name to the on-now
cell and to the one after it, which the guide shows with its end on the screen's right edge, and then stopped: the next
programme is not drawn, and the focus search finds only what is drawn. With another line's cell crossing that edge the
search would take that one instead, which is DEB-10004 again from a cell. And a line whose only programme ended three
hours ago was drawn at the left edge of a guide that opens about 70 minutes before now. Tróndur's call on DEB-10017: both
are built now. The first sentence of *Not in this amendment* above is withdrawn and FR-4 takes its place.

No wire change, no migration, no new string, no new drawing. FR-4 holds wherever the arrow keys or a D-pad move focus in
the guide. FR-5 holds in every layout, a phone's too: the lines are drawn by the same code.

### FR-4 — Right and Left from a programme move along that programme's line

With a programme's cell focused, Right and Left are decided by that channel's own listings, in order of start time, and
by nothing else on the page:

1. **Right** — focus moves to the line's next programme. From the line's last programme Right does nothing, and focus
   stays on that programme.
2. **Left** — focus moves to the line's previous programme, also when that one has ended: the guide holds the hours
   before now, and Left is how they are read. From the line's first programme Left moves focus to the channel's name.
3. **The programme to land on is not drawn** — the guide moves to show it, as it does for any cell that takes focus, and
   focus lands on it. This is the ordinary case and not a rare one: the cell after one that ends on the screen's edge is
   never drawn. A stretch with no listing between the two programmes is passed in the same press.
4. **Every programme of the line is a stop**, however short its cell, and also the one whose details were last opened
   and closed (the cell of [`seven-small-tv-papercuts.md`](seven-small-tv-papercuts.md) FR-1). From any programme, Right
   pressed often enough ends on the line's last one, and Left pressed often enough ends on the channel's name.
5. **A key held down, or pressed again while the guide is still moving**, never takes focus off the line and never
   passes over a programme. Holding Right walks the line to its last programme. If another key moves focus away while
   the guide is moving, the programme it was moving to does not take focus afterwards.
6. **A station's *Live radio* block** is its line's only cell: Left moves focus to the station's name, and Right does
   nothing.

Right and Left never move focus to another channel's line. FR-3's *never to a programme that has ended* speaks of Right
from a channel's name and still holds there. Up and Down are not changed.

### FR-5 — Every line is drawn under the hours its programmes belong to

At every position the guide can be moved to, by the remote or by a drag, each line shows the same stretch of time as
the hour ruler above it. A programme's cell starts under its start time and ends under its end time, or is cut by the
screen's edge.

1. A line whose listings end before the guide's last hour is not held at its last programme while the other lines move
   on. After that programme the line is empty, drawn as a stretch with no listing between two programmes is drawn
   today: no fill, no text, and nothing to focus.
2. A line whose listings ended before the hours on screen shows its name and an empty line. A line whose listings end
   inside the hours on screen shows its last cell ending under the time it ends, and is empty after it. Neither reads
   *No program info*; that stays the line of a channel with no listing at all.
3. The guide opens where it does today. A programme that ended before the hours it opens on is not on screen then.
4. The same holds at the guide's far end: moved as far forward as it goes, the ruler and every line still show one
   stretch of time.

So Up or Down from a cell can no longer land on a programme drawn under hours it does not belong to. FR-3 item 3 is not
changed: Right from the name of a line whose last programme has ended still does nothing.

### Acceptance (DEB-10017)

1. **FR-4, the walk:** a test in `:ravilo-ui:desktopTest` beside `LiveTvGuideRightFromChannelTest`, with the arrow keys
   moving focus natively. One line of nine one-hour programmes, the second on now, and a second line whose one-hour
   programmes start on the half hours: wherever a cell of the first line ends on the screen's edge a cell of the second
   crosses that edge, so a Right that is not handled has another line's cell to take. Right from the name lands on the
   second programme. Seven more land on the third to the ninth, each named. One more stays on the ninth. Eight Lefts
   land on the eighth back to the first, which has ended. One more lands on the channel's name.
2. **FR-4, the rest:** in the same test class, a line with two hours without a listing between two programmes (Right
   and Left pass it in one press); a five-minute programme between two longer ones (a stop in both directions); a
   programme whose details were opened and closed (reached again by Right from the one before it and by Left from the
   one after it); and a radio station with no guide (Left from its *Live radio* block lands on its name, Right stays on
   the block).
3. **FR-4 on Android's own focus search:** a Robolectric test with the TV qualifiers beside
   `LiveTvGuideRightFromChannelAndroidTest` (`:ravilo-ui:testDebugUnitTest`) repeats the walk of item 1. In the
   finding the code before this amendment stopped on the third programme.
4. **FR-5:** `:ravilo-ui:desktopTest`. A line whose only programme ran from four hours ago to three hours ago has no
   programme on screen when the guide opens, and Down from the on-now cell of the line above does not land on that
   programme. Two lines each have a programme that ends in thirty minutes, and it is the last listing of one of them:
   the two cells' right edges are at the same x. With the guide moved as far forward as it goes, the last cell of the
   longest line and a cell of another line that ends at the same time still have their right edges at the same x.
5. **On a TV:** a remote on a real TV is not in CI. The QA row on `lab-tv` against prod's lineup walks Right along one
   line through six hours of programmes, then Left from the on-now cell back to the channel's name, and notes every
   landing. It also looks at a line whose listings end early, if the lineup has one, at the hours after its last
   programme.

### Not in this amendment

Up and Down from a cell are still the focus search's. Where the line above or below has nothing drawn under the focused
cell, the key goes where it goes today over a stretch with no listing. How far back and forward the guide reaches, where
it opens, and how much it moves to show a cell are not changed.

## Not in this spec

The blank wait as the page opens (the loading skeleton has been in the code since DEB-6046 / DEB-5837 FR-2; whether it is
drawn too faintly on a TV or the 2 s is spent before the page composes needs `lab-tv` timing) and the short-cell text
cut-off, both left on DEB-9897 for the owner's call and the papercuts spec's sizes.
