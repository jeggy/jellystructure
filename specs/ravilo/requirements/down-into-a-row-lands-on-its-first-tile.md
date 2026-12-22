# Down into a row lands on its first tile

Task: DEB-9895

> Part of the owner's 15-hour TV push, DEB-9818. The Android TV D-pad sweep (DEB-9829, on the lab TV and the Stue TV,
> build `524ca1b42`) found that Down from one part of a page into a row of tiles lands on whichever tile happens to sit
> under the control the viewer came from: the second face in the cast row from an episode's watched chip, the second
> poster of the related row from the cast row, the second card of a day on Coming Soon, the fourth tile of the Request
> tab's first row. The viewer presses Left to get to the start. No shipped requirement says where a row is entered
> the first time; R350 only says a row gives back the tile that was left.

## Scope

Touches `:ravilo-ui` only. The rule is about moving with a D-pad or a keyboard's arrows, so it is the same on the TV
layout and on a computer; a phone has no highlight to land.

- **In:** the cast row and the related row of the film page (`MovieDetailScreen.kt`) and the series page
  (`SeriesDetailScreen.kt`); the day rows and the overdue row of Coming Soon (`UpcomingScreen.kt`); the rows of the
  Request tab (`RequestScreen.kt`); the row they share (`StaticContentRow`).
- **Out:** Home and a channel's page. Their rows are entered from the hero at the first tile already, and between two
  of their rows Up and Down keep the column; changing that is something a viewer would notice, so it is the owner's
  call and not part of this. Also out: the series page's episode rail, which is entered at the episode to watch next;
  the poster grids (Film, Serier, Search), where Down from a chip is the poster under it; and the request detail
  page's cast row, which [`seven-small-tv-papercuts.md`](seven-small-tv-papercuts.md) FR-5 already sends to its first
  face.
- **Keeps, does not amend:** R350's remembered tile, and DEB-5839 FR-1 (Back to a film or series page lands on the
  face or the title that was opened). FR-2 below restates both for the rows in scope so the two rules are read
  together.
- No wire change, no migration, no design round, no new string.

## Requirements

### FR-1 — The first Up or Down into a row lands on its first tile

On a film page and a series page, the first time Up or Down takes the highlight into the cast row or the related row,
it lands on the row's first tile, wherever the highlight came from: Play, a genre chip, the synopsis, an episode
card, an episode's watched chip, or the other of the two rows. Faces, posters and episode cards are different widths,
so "the tile under where I was" is a different tile each time and never one the viewer chose.

"The first time" is per visit to the page: a row that has not held the highlight since the page was drawn.

### FR-2 — A row entered again gives back the tile that was left

Once a row has held the highlight, Up or Down into it lands on the tile that was left, and the row scrolls to show it.
This holds for both directions: Down from the cast row to the related row and Up again returns to the face that was
left, not to the first face.

Back to a film or series page from a person, a related title or a genre still lands on the control that was opened
(DEB-5839 FR-1). The row that holds it counts as entered. A row the highlight has not been in on this visit is still
entered at its first tile (FR-1), also when the page was scrolled by that return.

A request for one particular tile, which is what a Back return and a row's Left and Right are, is never turned into
the first tile. Only Up and Down are.

### FR-3 — Coming Soon and the Request tab: the rows are entered at the first tile, and keep the column between them

On Coming Soon, Up or Down into a day's row or the overdue row from anything that is not one of those rows (the type
chips, the overdue pill, the date strip, the tabs, the top bar) lands on that row's first card the first time, and on
the card that was left after that (FR-2).

On the Request tab the same holds for its rows, the *In progress* row included: Down from the tabs or the search pill
lands on the first tile of the first row.

Between two of those rows Up and Down are unchanged: a row not entered before is entered at the tile nearest across,
so walking down a column of days stays in the column, as it does on Home.

## Amendment 2026-12-22 (DEB-9984): a visit lasts through a page opened from it

The device retest (DEB-9942, step 4, emulated TV, debug build `1.83-176-gc99461e23`) walked a series page to the third
related title, went Up to a face, opened that person and came Back. The ring was on the face, as FR-2 says. Down from
it landed on the first related title, not the third.

FR-1 and FR-2 read both ways here. FR-1 counts "since the page was drawn", and the app draws the page again on Back:
only the top page is kept. FR-2 says "on this visit". The visit is what was meant. A viewer who opens a person and
comes Back has not left the page.

### FR-4 — Opening something from a film or series page and coming Back is the same visit

A visit to a film page or a series page starts when the page is opened and ends when the viewer leaves it with Back.
A person, a related title, a genre or the player opened from the page, and Back from it, is the same visit.

So after such a return FR-2 still holds for the cast row and the related row. A row that held the highlight before
the page was left is entered by Up or Down at the tile that was left, and it is scrolled as it was left. A row the
highlight was never in is entered at its first tile (FR-1).

In FR-1, "since the page was drawn" is replaced by "on this visit".

When the tile that was left is no longer in the row on the return (the related titles can change between two loads),
the row is entered at its first tile and starts at its beginning.

Unchanged: where Back itself lands (DEB-5839 FR-1, R350), the episode rail, and the rows of Coming Soon and the
Request tab.

**Tests.** `RowFirstTileEntryTest` leaves the film page and the series page by OK on a face and builds the page again
on the same store, as the app does on Back. It then presses Down, for a title on the row's first screen and for one
the row had to scroll to. It also checks that a page left with Back and opened again enters both rows at the first
tile. On a TV the walk is the QA row's.
