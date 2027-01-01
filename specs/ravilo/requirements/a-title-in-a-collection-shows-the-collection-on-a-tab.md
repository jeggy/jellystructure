# A title in a collection shows the whole collection on a tab

Task: DEB-11800

> Owner, DEB-11800, 2027-01-01: *"Now that we have tabs on the media details page for movies and series. Let's add a
> new tab there for items that are in some jellyfin collection. So whenever you open something in Ravilo that is part
> of some collection, we show a collection tab and there you can see all the items available within this collection.
> Please include Rannvá in this as well"*

## Scope

- **Ravilo:** a *Collection* tab on the title page of a film and of a series, on the TV, Ravilo Web, the desktop, the
  phone and the Samsung app. It is drawn only when the title is in a Jellyfin collection that holds at least one other
  title this viewer may see.
- **Backend:** the title's collections and their members go on the detail, read from the collections cache that
  [`jellyfin-collections-managed-from-jellystructure.md`](../../requirements/jellyfin-collections-managed-from-jellystructure.md)
  (DEB-4032) already keeps. No new call to Jellyfin, no table and no migration.
- **Admin:** nothing. Collections are made and edited on the admin's *Jellyfin collections* page and the title page's
  *Collections* line (DEB-4032 FR-6).
- **Which *collection*.** DEB-4032's table names three things. This tab is about the **Jellyfin collection** (a
  `BoxSet`) only:
  - a **Ravilo collection** (the *Collections* section's `ChannelConfig`) is a whole section of the app, not a short
    list of related titles, and is not shown here;
  - a **franchise** (TMDB's `belongs_to_collection`) is not shown either. The owner asked for Jellyfin collections,
    and on DEB-4032 he made collections *"hand-made only"*. The admin's *Suggestions* (DEB-4032 FR-7) already turns a
    franchise into a Jellyfin collection with one press, and from then on it has this tab.
- **Builds on:**
  - the title page's tabs ([`a-title-page-on-the-tv-has-tabs-under-a-lean-hero.md`](a-title-page-on-the-tv-has-tabs-under-a-lean-hero.md)):
    FR-5's *a tab with nothing in it is not drawn*, FR-6's movement and return rules, FR-24's grids, FR-25's move,
    FR-14 for the Samsung app, and FR-18 for the phone;
  - the Extras tab ([`a-title-shows-its-extras.md`](a-title-shows-its-extras.md), DEB-11501 FR-7), for its tab order
    and for *a section heading travels with its row*;
  - tolerant decoding ([R318](phase-R318-a-row-kind-the-app-does-not-know-never-breaks-home.md)).
- **Amends:** DEB-11501 FR-7's tab order, here in FR-4, since that is the latest text to state it. DEB-4032's *Not in
  this spec: a collection page in Ravilo* still holds: this tab shows a collection's titles on its members' pages and
  adds no page of its own.
- **A design round** (Rannvá, DEB-11803, `design/incoming/2027-01-02-title-collection-tab/`) drew the tab. The owner
  picked from its pictures on 2027-01-01 (bundle `855a2208`), and FR-3, FR-4, FR-5 and FR-7 carry the picks.
- **Constitution:** no change. A viewer never reads the word *Jellyfin* (DEB-4032 FR-9).

## What is true today (read from the code, 2027-01-01)

- `JellyfinCollections` (backend, `media/JellyfinCollections.kt`) holds every Jellyfin collection in memory as
  `(id, name, member title ids)`. It is refreshed at start-up, every 5 minutes, after a scan and after each admin
  write. `JellyfinCollectionsSnapshot.boxSetsOf(titleId)` already answers which collections hold a title. A member
  that jellystructure does not hold (an episode, a season, music, an unknown id) is not in it.
- The browse wire already carries collection membership (`BrowseCard.box_sets`, `SeededBrowseResponse.box_sets`), and
  the browse page's *Collection* chip filters by it (DEB-4032 FR-8).
- The detail (`MovieDetail`, `SeriesDetail`) carries no collection. *More Like This* is `related`: up to 12 titles
  sharing a genre (`MediaStore.relatedByGenre`), filtered by `visibleTo(device)` and hydrated with the viewer's watched
  state (`DetailService.hydrateRelated`).
- The tabs are decided in the client: `TitleTab` and `titleTabs(…)` in `ravilo-ui` (`TitlePageTabs.kt`), and
  `DetailTab` / `detailTabs` in `ravilo-screen` (`ScreenDetailTabs.kt`). In the Compose apps the order is a series'
  *Episodes · Details · Extras · Cast & Crew · More Like This*, and a film's the same without *Episodes*. The Samsung
  app has no *Extras* tab yet (DEB-11501's Samsung piece), so its order is the same without *Extras*.

## Requirements

### FR-1 — Which collections a title page shows

For the title being opened, the server takes every Jellyfin collection that holds it
(`JellyfinCollectionsSnapshot.boxSetsOf`), and for each one:

- its members are the titles the cache maps, **filtered by `visibleTo(device)`**, the same filter every other list on
  the page uses. A member this viewer may not see is never named, counted or drawn;
- **the opened title stays in the list**, in its place. Whether the app draws it, and how, is FR-5's; the wire is the
  same either way;
- a collection left with **no member but the opened title** is dropped. So is one left with none.

When no collection is left, the title has no Collection tab (FR-5's existing rule). A collection made in Jellyfin's own
dashboard reaches the tab within the cache's 5 minutes (DEB-4032 FR-3). The detail never waits on Jellyfin: it reads
the cache's last good copy, and before the first refresh there is no tab.

### FR-2 — On the wire

- `MovieDetail` and `SeriesDetail` each gain `collections: List<TvCollection> = emptyList()`. It is additive: an app
  that predates it ignores it, and an older server's detail decodes to empty, which is today's page. The wire baseline
  gains the field and nothing else.
- `TvCollection` has:
  - `id`: the Jellyfin collection's id. The app uses it only as a key (the opened tab, the return target);
  - `name`: the collection's name, as the admin or Jellyfin's dashboard set it;
  - `items: List<MediaCard>`: its members after FR-1, in FR-3's order, each hydrated with the viewer's watched state
    and progress as `related` is (`hydrateRelated`).
- **The order of the collections**, when a title is in more than one: the one with the fewest members first, then by
  name. The smallest is usually the most specific (a trilogy before a broad theme).
- **A cap of 100 members per collection.** The first 100 in FR-3's order are sent. The build measures prod's largest
  collection and writes the figure into its commit. A collection larger than the cap is not otherwise marked in this
  piece.

### FR-3 — The order inside a collection

Members are in **release order, oldest first**: the existing `RELEASE_ORDER` comparator (`model/Media.kt`, DEB-2837
FR-6.2), which is year, then release date (a series' first air date), then sort name, with a title that has no year
last. A collection is usually a story in parts, and release order is the order most of them are watched in. Jellyfin's
own per-collection display order is not read.

> Owner, DEB-11800, 2027-01-01: *"This tab should be sorted by release date and not by added date"*

So the tab is **never** in the order titles were added, which is the order of most other lists in the app
(`recencyKey`, *More Like This*, *Newly added*). No setting changes this order and the app does not re-sort what the
server sends. An acceptance test pins it (Acceptance 1): the most recently added member still appears in its release
place.

**The opened title is drawn in its place in that order, marked *This title*** (owner, decision `7fbab07c`,
*In its place, marked This title*, 2027-01-01, from round DEB-11803). So a trilogy reads 1 ✓ · 2 (*This title*) · 3.
- The mark is a word under the tile's title, in the round's A1: uppercase, Bold, in the page's `text` ink. It is 22 px on
  the TV stage, 13 sp on the phone and 12 px on the computer (`ink-soft` there). Nothing on the poster changes. It is
  never a plate on the poster, which collides with NEW, the episode badge and the ✓. It is never a dimmed poster, which
  reads as watched (R142). It is never an outline, which reads as focus.
- It is still a focus stop, with FR-7's focus look, and OK on it takes focus back to the primary button.
- In two collections it carries the mark in both, each in its own release place.

### FR-4 — The tab and its order

- **The tab's word:** **Collection** when the page shows one collection, **Collections** when it shows more. New keys:
  - `detail.collection`: en *Collection*, da *Samling*, fo *Savn* (the words the *Collection* chip already uses,
    `browse.facet.channel`);
  - `detail.collections`: en *Collections*, da *Samlinger*, fo *Søvn*.

  The da and fo words are drafts, and a native reader checks them before release.
- **Just before *More Like This*** (owner, decision `14015c1d`, *Just before More Like This*, 2027-01-01, from round
  DEB-11803; the round and the investigator had recommended *after Details*). The two grids of titles sit together:
  - a series: **Episodes · Details · Extras · Cast & Crew · Collection · More Like This**;
  - a film, music video or home video: **Details · Extras · Cast & Crew · Collection · More Like This**;
  - the Samsung app, until its Extras tab ships: **Episodes · Details · Cast & Crew · Collection · More Like This**, and the
    same without *Episodes* on a film.

  A tab with nothing in it is still not drawn, and the row closes up. This amends DEB-11501 FR-7's order. *Accepted cost,
  shown beside the pictures:* on a film with extras the tab is three Rights from *Details* (four on a series), and on the
  phone's tab row it can push *More Like This* past the edge. The row already scrolls sideways (tabs spec FR-18 item 4).
  *On a series with two or more seasons, the TV's first tab reads Season 2 ▾ (tabs spec FR-27), not Episodes.*
- It is one more `TitleTab` value in `ravilo-ui` and one more `DetailTab` in `ravilo-screen`. A series still opens on
  *Episodes*, and a film still opens on *Details*.
- Everything FR-5, FR-6 and FR-25 of the tabs spec say of a tab holds for it: its ink and bar when open, Down from a
  button to the open tab, Left and Right along the row, the 220 ms move, and the return to the same tab with focus on
  the same item after a title it opened.

### FR-5 — The tab's content

The reference is round DEB-11803: `design/incoming/2027-01-02-title-collection-tab/` (`REPORT.md`, commit `60af63cf0`).
Its frames `*-q1-b-*`, `*-q2-a-*`, `*-q3-a-*`, `*-q4-*` and `*-names-b-two-lines` draw what the owner picked.

- **Each member is a poster tile, the *More Like This* tile** (tabs spec FR-24). It has the poster with the title under
  it, the house's watched ✓ and progress bar, and the focus look of one-focus-look FR-7 (a 1.10 growth and the
  theme-coloured line, with no white face). The poster keeps enough room under it that, grown, it never covers its title
  (DEB-11809, the restore of FR-7 on *More Like This*). A focused tile grows from its edge nearest the gutter.
- **The title takes up to two lines on this tab** (owner, decision `a36332e7`, *Two lines on the Collection tab*,
  2027-01-01). Members of one collection often share their first words, and one line cut exactly the part that differs
  (*Harbour Lights: U…*). A longer title is cut with an ellipsis at the end of its second line. Every row is as tall as a
  two-line row, so the grid stays even: 34 stage px more per row on the TV. *More Like This* keeps one line.
- **The layout is FR-24's grid that runs downwards**: six across on the TV and the Samsung app, as many as the column
  holds on Ravilo Web and the desktop, three across on the phone. Down from the tab enters on the first tile. Up from
  the first row returns to the tab. Nothing wraps, and Down never skips a row.
- **The heading is the collection's name alone**, with no count (owner, decision `f1a29590`, *The name alone*,
  2027-01-01). It is in the page's `text` ink. One collection has one heading above the grid, because the tab's word
  does not say which collection it is.
- **More than one collection:** one section per collection in FR-2's order, each headed by its name. A heading travels
  with its row on the TV (DEB-11501 FR-7): when focus enters a section, the window scrolls so that its heading is at the
  top. On the phone a heading scrolls with its section (see the 2027-01-01 amendment).
- **OK or a tap on a member** opens that title's page, as on *More Like This*. Back returns to this tab, focus on that
  tile (tabs spec FR-6). OK on the *This title* tile is FR-3's.
- **The computer:** a poster has no hover look today (`Tile` has no `moveFocusOnHover`), and this tab adds none.

### FR-6 — The Samsung app

The Samsung app draws the same tab under the tabs spec's FR-14: the grid of inline-blocks in rows of six (no CSS grid,
no flex `gap`), headings as block elements, focus walked by index. Its CSS is added to `screen.css` only.

### FR-7 — Names for a screen reader

The tab speaks its word and *selected* when open (tabs spec FR-17). A heading is read as a heading. A tile speaks as a
*More Like This* tile does. The opened title's tile adds its state word: *"Harbour Lights: Undertow, This title, 40
percent watched"*. The reading order is the tab, then each heading (level 3) followed by its tiles, left to right and
row by row.

New key `detail.collection_this_title`: en *This title*, da *Denne titel*, fo *Hetta heitið*. The da and fo texts are
drafts, and a native reader checks them before release. The round's count keys (`detail.collection_count`,
`…_count_a11y`) are not added.

## Acceptance

1. **Server** (`linuxX64Test`, a stand-in collections snapshot). A film in collection *Collection A* (three films) gets
   `collections` with *Collection A* and its three films in release order, itself included, even when the oldest film
   was added to the library last. A film in *Collection A*
   and the larger *Collection B* gets both, *A* first. A collection whose other members all carry a tag the device
   may not see is absent from that device's detail, and present on a device that sees them. A film in no collection
   gets an empty list. A series in a collection gets the same.
2. **Wire.** An older app's decode of the new detail succeeds. An app decoding an older server's detail gets an empty
   list and draws no tab. The wire-baseline test differs by the one field only.
3. **Tabs** (`ravilo-ui` common tests, `ScreenDetailTabsTest`). `titleTabs` draws *Collection* only when `collections`
   is not empty, says *Collections* with two, and puts it directly before *More Like This* (last when there is no
   *More Like This*). The same holds on Samsung.
4. **Focus** (the tabs spec's FR-15 walk, extended). Primary → Down → the open tab → Right to *Collection* → Down → the
   first tile → OK opens that title → Back → the same tile on the same tab. OK on the *This title* tile lands on the
   primary button.
5. **The tile.** On this tab a title that needs two lines takes two, and every row is as tall as a two-line row. On
   *More Like This* it still takes one line. The opened title carries *This title* under its name, and no other tile
   does.
6. **On a device (QA queue).** On prod after the deploy, a film that is in a collection shows the tab on a TV, a phone
   and the lab Samsung, with every member the viewer may see. A film in none shows no tab. A collection made in the
   admin reaches the tab within 5 minutes without an app restart beyond reopening the page.
7. **No title in the repository.** Tests and fixtures use stand-in names (*Collection A*, *Film One*).

## Build order

For one engineer, each `blocked` by the one before.

1. **Backend: the detail carries its collections** (FR-1 to FR-3). No viewer sees a change: no app reads the field yet.
2. **Compose apps: the tab** (FR-3's mark, FR-4, FR-5, FR-7), on the TV, Ravilo Web, the desktop and the phone. Blocked
   by slice 1 and by DEB-11809, which brings the same poster grid to FR-7's focus look.
3. **The Samsung app: the tab** (FR-6). Blocked by slice 2.

## Amendment 2027-01-01: the phone's heading and its *This title* tap (DEB-11815)

Sjúrður built the phone (`9f779acd7`) and raised two places where FR-3 and FR-5 read as more than the round drew. Both
are settled as built:

- **A heading scrolls with its section.** It does not stick under the tab row. FR-5 had said the heading of the section in
  view *"sits right under the stuck tab row"*, but the round's phone frame (`phone-*-q4-two-second-heading`) draws one
  scrolled position, not a sticky header, and no pick was made on it (the owner's Q4 was drawn once, with nothing to
  pick). A second sticky line under the stuck tab row would also cost the phone's first screen a line on every scroll.
- **A tap on *This title* takes the page back up to the primary line**, where Play is. FR-3's *"OK on it takes focus back
  to the primary button"* is written for a D-pad: a touch screen has no focus to return, so the scroll is its equal.

Nothing changes on the TV, Ravilo Web, the desktop or the Samsung app.
