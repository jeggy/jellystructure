# Back lands on the control that opened the page

Task: DEB-9887

> Found in the Android TV D-pad sweep (DEB-9829): *"They open a page from somewhere on Home, look, and press Back. Home
> comes back, but the highlight is on the top bar's Home tab — not on the thing they opened the page from. They have to
> find their place again."*

## Scope

Touches `:ravilo-ui` only: the app frame's stack bookkeeping (`RaviloApp.kt`), the bar (`AppBar.kt`), Home's On Now row
(`HomeScreen.kt`, `ContentRow.kt`) and the page shell's first frame (`PageShellFirst.kt`).

- **In:** the TV layout family (Android TV, and Ravilo Web in a window that is not phone-sized).
- **Out:** the phone (it draws no focus, R298, and its Search is a bottom-bar page, R267); the computer layouts (R337's
  toolbar has no bar to return to); Ravilo Samsung (`ravilo-screen`), which has its own bar.
- **Extends:** R365 FR-R365-5 (Back from a page the profile menu opened returns focus to the avatar) to the bar's
  Search, and R139 / R361 (Back to Home returns to the tile that was opened) to the On Now row's *Open TV Guide* tile,
  which is a tile of that row but not one of its channels.
- **Supersedes, in part:** R365's as-built note 5. *"Cleared by any other push"* becomes FR-4, and *"Switch profile
  resets the stack (nothing needed)"* no longer holds: the picker that *Switch profile* opens is a pushed page that Back
  leaves. FR-R365-5's own text stands and is what FR-1 restores.
- No wire change. No new string. No design round.

## What was seen

Android TV debug `1.83-114-g524ca1b42`, on the lab's Google TV emulator and on the living-room Sony:

| Opened from | Page | Back landed on | Expected |
|---|---|---|---|
| Avatar → *Switch profile* | the profile picker | the bar's Home tab | the avatar |
| Home, the *Open TV Guide* tile of the On Now row | the TV guide | the bar's Home tab | that tile |
| The bar's Search | Search | the bar's Home tab | the bar's Search |

Back from Settings and from My List landed on the avatar, and Back from a title's page landed on its card.

**Cause (code-traced on `582f73845`).**

- *Switch profile* pushes the picker without remembering the page under it, unlike the menu's other three pages
  (`RaviloApp.kt`, the profile menu's `onSwitchProfile`).
- The guide tile is the On Now row's leading item. A channel tile remembers itself for the Back-return
  (`store.rememberReturn`); the guide tile remembers nothing, so Home's own arrival focus runs: the hero at the top of
  the page, the active tab when the page is scrolled, and On Now is rarely at the top.
- The bar's Search pushes Search and nothing remembers where the press came from.

## Requirements

### FR-1 — Back from the profile picker lands on the avatar

Back from the picker that the profile menu's *Switch profile* opened returns focus to the avatar on the page
underneath. This is FR-R365-5, which names *Switch profile*; it is restated here so the acceptance below is whole.

### FR-2 — Back from the TV guide lands on the Open TV Guide tile

Back from the guide that Home's *Open TV Guide* tile opened returns focus to that tile. The page keeps its vertical
place and the row moves only as far as needed to show the tile (FR-R361-2). If the On Now row is gone when the viewer
comes back, FR-R361-1's third step applies: the row now in its place, its first tile.

### FR-3 — Back from Search lands on the bar's Search

Back from the Search page that the bar's Search opened returns focus to the bar's Search on the page underneath,
whichever page that is (Home, Movies, Series, Discover, a collection, a title's page, the request search page). The
focus arrives after the page's own arrival focus, as the avatar's does.

### FR-4 — The return waits under the pages opened from that page

The return of FR-1, FR-3 and FR-R365-5 belongs to the page underneath and is spent once, when focus lands there. It
holds while the viewer goes further up from the opened page and comes back through it: Search, a result, Back, Back
lands on the bar's Search; My List, a title, Back, Back lands on the avatar. It is dropped when the viewer goes
somewhere else from the page it belongs to, and when the stack is reset (the bar's Home tab, signing out).

## Acceptance

On a TV, with the D-pad:

1. Home → Right along the bar to the avatar → OK → *Switch profile* → Back: the avatar is focused.
2. Home → Down to the On Now row, its first tile (*Open TV Guide*) → OK → Back: that tile is focused, the page where
   it was. The same after tuning a channel from the guide and pressing Back twice.
3. Home → the bar's Search → OK → Back: the bar's Search is focused. The same from Movies and from a title's page.
4. Home → the bar's Search → type, open a result → Back (the result's tile, R295) → Back: the bar's Search is focused.
5. Unchanged: Back from Settings and from My List lands on the avatar; Back from a title lands on its card; Back from
   a channel tuned from the On Now row lands on its tile.

## Tests

- `HomeOnNowFocusTest` (+2): the guide tile → OK → Home composed again from the kept store → the guide tile is focused
  and no channel tile is; with the On Now row gone on return, the first tile of the row in its place.
- `HomeFocusTest` (+2): arriving with the return-to-Search flag focuses the bar's Search (`APP_BAR_SEARCH_TAG`) and
  consumes the flag once; without it the arrival focus is unchanged.
- `BarReturnTest` (new, common): a return set for a page survives a push from a page above it, is dropped by a push
  from its own page and by a reset, and is offered only while its page is on top.

Device only: the five acceptance walks, on the lab's Google TV.
