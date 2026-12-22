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

## Not in this spec

The blank wait as the page opens (the loading skeleton has been in the code since DEB-6046 / DEB-5837 FR-2; whether it is
drawn too faintly on a TV or the 2 s is spent before the page composes needs `lab-tv` timing) and the short-cell text
cut-off, both left on DEB-9897 for the owner's call and the papercuts spec's sizes.
