# Search pages keep the Ravilo top bar

Task: DEB-9812

> Owner, on DEB-9812, 2026-12-21: *"The searches pages lose their Ravilo top header bar. We do not want to lose this.
> Please fix that"*

## Scope

Touches `:ravilo-ui` only: the library Search page (`SearchScreen.kt`), the request search page that the Request tab's
search pill and Search's *See all* open (`SeerrSearchScreen.kt`, R171 FR-R171-3, DEB-8493 FR-3), the two routes that
draw them in `RaviloApp.kt`, and one optional parameter on `AppBar`.

- **In:** the TV layout family (`LayoutFamily.TV`: Android TV, and Ravilo Web in a window that is not phone-sized), for
  both pages; the phone and desktop layouts for the request search page.
- **Out:** the library Search page on a phone (R267 FR-R267-2 already draws brand · cast there) and on a computer
  (R337's toolbar is already drawn there); music search (it keeps `MusicBrowseScreen`'s bar); Ravilo Samsung
  (`ravilo-screen`), whose Search is one of the bar's own items and keeps the bar.
- **Extends, does not amend:** R267 kept the TV's Search page as it was (no bar) without promising it; no spec says a
  search page has no bar, so nothing is amended. R350's arrival focus on the field with no keyboard, R365's Clear
  reached by Right, DEB-5842 FR-5's D-pad order below the field, R295's Back to the opened tile and the page's
  one-press Back all keep their promises.
- No wire change. No new string. No design round: the bar is the one every other page draws.

## Why

What the code does today (checked 2026-12-21 against `a1b98e47a`):

- `SearchScreen.kt:1086` draws `AppBar()` only `if (handset || desk)`; the TV layout gets the 24 dp gap left for a bar
  (`SearchScreen.kt:930`) and no bar in it.
- `SeerrSearchScreen.kt:134-138` pads its column by `RaviloDimens.appBarHeight + 24.dp` and never draws an `AppBar` on
  any layout: an empty strip where the bar should be, on a phone, a computer and a TV alike.

Every other page a viewer reaches from the bar (Home, Movies, Series, Discover, a title's page, Apps) draws it, so
opening Search is the one move that takes the brand, the tabs and the avatar away.

## Requirements

### FR-1 — The library Search page draws the top bar in the TV layout

In the TV layout the Search page draws the same bar a title's page draws: the brand, the four tabs with none of them
active, Search and the avatar. The brand and a tab do what they do on every other page (Home resets the stack; Movies,
Series and Discover open their page); the avatar opens the profile menu.

### FR-2 — The request search page draws the top bar on every layout

The request search page draws the bar of its layout: on a phone the brand · cast row (R267 FR-R267-2), on a computer the
platform toolbar (R337 FR-R337-5), on the TV layout the bar of FR-1. On the TV layout its Search opens the library
Search page.

### FR-3 — The D-pad between the field and the bar

On the TV layout, on both pages:

- Arrival is unchanged: the field takes focus without the keyboard (R350 FR-R350-4), or Back lands on the opened tile.
- **Up** from the field, while it is not being edited, moves focus to the bar's **Search**.
- **Down** from any item of the bar moves focus back to the field, without the keyboard.
- **Search** on the library Search page moves focus to the field and does not push a second Search page.

## Acceptance

1. A TV-layout test of `SearchScreen` with the bar's callbacks finds the brand and the four tab labels on screen; with
   none of them, the page draws no bar (the shape every existing test composes).
2. A TV-layout test of `SeerrSearchScreen` finds the brand; a phone-layout test finds it too.
3. A D-pad test: from the focused field, Up puts focus on the bar's Search; Down from there puts it back on the field.

## Out of scope

- Collapsing the bar on scroll (DEB-4270): on the TV layout neither page scrolls under the bar — the field and title stay
  above the grid.
- Moving the request search page's top gap to the desktop toolbar's height.
