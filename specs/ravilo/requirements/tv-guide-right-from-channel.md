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

## Not in this spec

The blank wait as the page opens (the loading skeleton has been in the code since DEB-6046 / DEB-5837 FR-2; whether it is
drawn too faintly on a TV or the 2 s is spent before the page composes needs `lab-tv` timing) and the short-cell text
cut-off, both left on DEB-9897 for the owner's call and the papercuts spec's sizes.
