# Right at the end of a row stays where it is

Task: DEB-9885

> QA, on DEB-9829, 2026-12-21 (build `1.83-114-g524ca1b42-debug`, Android TV): *"Right on the last card of a row, or on
> the last button of a title page, throws the highlight up into the top bar."*

## Scope

Touches `:ravilo-ui` only: two focus modifiers in `FocusModifiers.kt`, the wide top bar in `AppBar.kt`, the shared
content row in `ContentRow.kt`, and the TV layout's field row in `SearchScreen.kt`.

- **In:** the TV layout family (`LayoutFamily.TV`: Android TV, and Ravilo Web in a window that is not phone-sized, whose
  arrow keys ask the same focus search, R350 FR-R350-19), for the top bar and for Search's field row; the shared content
  row wherever it is drawn (Home, a collection's page, Coming Soon, Discover's Request tab).
- **Out:** the phone layout (no D-pad); the computer's toolbar (R337), which is not this bar; Ravilo Samsung
  (`ravilo-screen`), which has its own key map (DEB-4654); **Left**, which this spec does not touch in either direction.
- **Extends, does not amend.** No shipped FR promises a move from the page into the top bar on Right:
  - R350 FR-R350-20 keeps Right inside Discover's tab strip and FR-R350-21 ends the pill on Right. Both stay as they are.
  - R350 FR-R350-23 names "Right off a row's last tile, which happened to reach the pill" as a route it does **not**
    promise. FR-3 below ends it: the pill keeps its promised routes (Right from the last tab, FR-R350-20; Back from the
    request search, FR-R350-22).
  - R362 FR-R362-5 (a grid's last column keeps Right) and R365 FR-R365-2 (the synopsis keeps Left and Right) already do
    for their own controls what this spec does for the rest of the page.
  - R365 FR-R365-1 (Right from Search's field reaches Clear) and DEB-9812 FR-3 (Up from the field reaches the bar's
    Search, Down comes back) are moves inside or by a named route, and stay.
- No wire change. No new string. No design round: nothing is drawn differently.

## Why

On Android TV an arrow nobody handled is a two-dimensional focus search. With nothing to the right of the focused item
the search does not stop: it takes the nearest focusable in the half-plane to the right, and from the end of a row that
is something above it — a top-bar tab, the bar's Search or avatar, or on the Search page the field. The viewer pressed
Right and the highlight went Up, off the row they were reading, and the page scrolled back to the top with it.

Found on (checked 2026-12-21, DEB-9829): the last card of a Home row (a three-card row, a one-tile row, and the true end
of a long row); the last action button and the last genre chip of a series page; the last action button of a film page;
a short day row on Coming Soon; the last result of a row on Search. Home's channel row already ends properly, and so do
the poster grids (R362 FR-R362-5).

## Requirements

### FR-1 — A Right press never moves focus into the top bar

On the TV layout, a Right press whose focus is outside the top bar never ends with focus inside it. If the bar is what
the search finds, the press does nothing and focus stays on the item it was on.

Unchanged: Left and Right between the bar's own items (brand, tabs, Search, avatar); Up into the bar and Down out of it;
every route that puts focus on a bar item by name (a page's arrival focus, DEB-9812 FR-3's Up from Search's field,
R364 FR-R364-3's return to the avatar).

### FR-2 — A Right press never moves focus into Search's field row

On the TV layout's Search page, a Right press whose focus is below the field row (a result, a genre chip, a person, a
recent search) never ends with focus on the field or on Clear. Unchanged: Right from the field to Clear (R365
FR-R365-1), Left and Down from Clear, Up from the first row to the field (R350 FR-R350-4).

### FR-3 — Right on the last tile of a content row does nothing

In the shared content row (Home's rows, a collection page's rows, Coming Soon's day rows, the Request tab's rows), Right
on the last tile leaves focus on that tile: it moves neither into the bar (FR-1) nor to anything else on the page that
happens to lie up or down to the right. A long row still walks to its true last tile first. Left, Up and Down from any
tile, and Right between two tiles, are what they were.

## Acceptance

Keys only, on the TV layout:

1. Home, a row of three tiles: Right, Right, Right → the third tile is focused; Right again → still the third tile.
2. Home, a row of one tile: Right → still that tile. Down → the next row.
3. Home, a row longer than the screen: Right to its last tile; Right again → still that tile; Left → the tile before.
4. A series page and a film page, from Play: Right until focus stops moving → the last action button is focused and no
   top-bar item is. Up still reaches the bar; Right inside the bar still walks to Search and the avatar; Down comes back.
5. Search, with results: Down to the first result, Right until focus stops moving → a result is focused, never the field
   or Clear — also when the row holds only two results. Up from the first row still returns to the field.
6. Discover, Request tab: Right from the last tab still focuses the pill (R350 FR-R350-20).

**Verification.** Robolectric D-pad tests on the Android focus path (`HomeFocusTest`, `RightAtRowEndTest`) for 1 to 5:
the short rows of 1 and 2, the title pages of 4 and the two-result row of 5 fail without this change, and 3 pins the
long row. The existing R350 desktop test keeps 6. A D-pad pass on an Android TV for 1 to 5 on the real pages.

## Out of scope

- What Left does at the start of a row.
- A row or button strip that is not the shared content row and whose Right finds something other than the bar or
  Search's field row (none is known; one that turns up is a new finding against this spec's FR-3, not a silent change).
- Ravilo Samsung.
