# A collection opens on its first title

Task: DEB-9888

> Found by the Android TV D-pad sweep (DEB-9829) on the lab's Google TV, part of the owner's TV push DEB-9818. A viewer
> presses OK on a tile in Home's *Collections* row. The collection's page opens with the highlight on the top bar's
> *Home* tab, and they press Down before they can pick anything. Every other page a Home tile opens starts with the
> highlight inside the page.

## Scope

Touches `:ravilo-ui` only: where focus lands when a collection's page (`ChannelScreen.kt`) draws.

- **What was written before.** No shipped FR says where focus lands when a collection *without a hero* opens. The page
  followed Home's rule, *the hero when there is one, else the bar*. On Home that puts focus on the tab the viewer is
  on. On a collection's page no tab is current (R136, `activeNav = -1`), so the bar's entry is the *Home* tab, and the
  page reads as Home.
- **What already says the same.** Ravilo Samsung's collection page,
  [`ravilo-on-a-samsung-tv-is-a-full-app.md`](ravilo-on-a-samsung-tv-is-a-full-app.md) FR-65: *"Focus lands on the hero
  when the collection has one, else on the first row's first tile"* and, for an empty collection, *"Focus rests on the
  bar"*. It names this page as its model. A computer already opens a hero-less collection on its first tile (DEB-1745,
  FR-R328-5), because its toolbar never takes the bar's focus.
- **Unchanged:**
  - A collection with a hero opens on the hero.
  - Back from a title returns to the tile that opened it (R139, R361).
  - A return to a scrolled page with no tile to return to puts focus on the bar. This is R137, whose file was pruned in
    `d3b24ab8`: *"On a scrolled return, focus the app bar (a fixed overlay that doesn't disturb the scroll…); DOWN
    re-enters the content."*
  - Back-to-top puts focus on the hero, else the bar
    ([FR-R365-6](phase-R365-small-d-pad-findings-from-the-2026-10-04-sweep.md)).
  - While the page loads, and on its failure card, focus is where it is today.
- No wire change, no new string, no design round. The phone's touch layout has no highlight to place.

## Requirements

### FR-1 — A collection without a hero opens with the highlight on its first title

When a collection's rows draw and the page is at its top, focus lands on the first tile of the first row. This holds
for a first visit and for a load that follows the failure card. Up from that tile is the bar, and Down from the bar is
the first row again, as before.

While the feed is still loading the bar holds focus, so Back and the tabs work. Focus moves to the first title when
the rows arrive. If the first tile cannot take focus, the bar takes it; if the bar cannot either, focus moves by the
platform's own search, so the page never opens with nothing focused.

### FR-2 — An empty collection keeps the highlight on the bar

A collection with no hero and no row with a title in it draws its one line (`browse.empty_channel`), and focus is on
the bar. Before this, the bar that held focus during the load left with the loading view and nothing asked for focus
again, so the page could be left with nothing focused.

## Acceptance

- `ChannelTvEntryFocusTest` (Robolectric, TV layout, stand-in titles):
  - a collection with two rows and no hero opens with the first row's first tile focused; Up leaves the tile for the
    bar; Down returns to it;
  - an empty collection draws its line with something in the bar focused.
- `ChannelDesktopFocusTest`, `ChannelRecoveryFocusTest` and `ChannelBackToTopTest` stay green.
- On a TV, with the D-pad: Home → a tile in *Collections* → OK. The page opens with the ring on the first poster of the
  first row, and OK opens that title. Back returns to the collection with the same poster focused. Back again is Home
  with the collection's tile focused. A collection with a hero still opens on its hero.
