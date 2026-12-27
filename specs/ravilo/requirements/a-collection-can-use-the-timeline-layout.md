# A collection can use the Timeline layout

Task: DEB-11072

> Owner, DEB-11072, 2026-12-27: *"I want to create a new collection in jellystructure for our ravilo clients which will
> be family videos with ‹the family tag›. … what we have now for all existing collections will keep being on the
> "default" layout and then for this new collection we will have a new layout mode … where it's not really content
> rows. But just a bunch of videos and then they can be sorted and groupped dynamically by the end user in ravilo.
> Maybe some default settings for it from the jellystructure admin when setting this collection up. … The common thing
> could be show newest to oldest with content rows groupped by 5 or 10 years etc per row."*

Owner's decisions, 2026-12-27, from the Decisions tab:
- The layout is called **Timeline** (decision `e3369e1e`). The existing layout is called **Rows**.
- **On this day** ships right after the Timeline page, as its own piece (decision `3988b832`). It is FR-9 below.

## Scope

- **Backend:**
  - a recorded date for every home video (FR-1);
  - a collection's layout and its Timeline defaults (FR-3);
  - the Timeline feed and the rows sent to apps that predate it (FR-4).
- **Admin:**
  - the home video's title page (FR-2);
  - the Library page (FR-2);
  - the collection editor (FR-5).
- **Ravilo:**
  - the Timeline page in the Compose apps: TV, phone, desktop and web (FR-6, FR-7);
  - the same page on Samsung (FR-8);
  - On this day (FR-9).
- **Builds on:**
  - collections as they are today (`ChannelConfig`, `ChannelRowsConfig`, Phase 140's query tree);
  - home videos, [`a-home-video-is-indexed-as-jellyfin-has-it.md`](../../requirements/a-home-video-is-indexed-as-jellyfin-has-it.md) (DEB-9243). Its FR-4 gains a dated amendment for the recorded date (A-5, 2026-12-27);
  - tolerant decoding of the wire ([R318](phase-R318-a-row-kind-the-app-does-not-know-never-breaks-home.md));
  - empty collections hidden per viewer ([R228](phase-R228-hide-empty-channels.md));
  - focus on entry ([`a-collection-opens-on-its-first-title.md`](a-collection-opens-on-its-first-title.md)).
- **Unchanged:**
  - every existing collection, which stays on Rows with exactly today's page;
  - membership, which is still the collection's filter. A tag condition is how "everything tagged X" is written today;
  - access: who may see a title (DEB-2518, DEB-9243 FR-5);
  - the detail page and playback;
  - Home.
- **Not product design for this instance only.** The family collection itself is the owner's own setup. He makes it in the admin, and no name or tag of it enters this repository or a design round.
- **No migration.** The recorded date lives in the title's JSON. The layout lives in the layout JSON (`ravilo_config`).
- **Wire:** additive only (FR-4). Old apps open a Timeline collection as ordinary rows.
- **Design round:** yes. The Timeline page on TV, phone and desktop, the header controls, the tile caption, the Undated and On this day bands, and the admin additions.

## What is true today (read from the code and prod, 2026-12-27)

- **A collection has no layout.**
  - `ChannelConfig` carries a filter, a button style, an optional page hero and its rows (`ChannelRowsConfig`: *Same as Home* or *Custom*).
  - The only presentation setting is the layout-wide `tile_shape`.
  - `ChannelScreen` (Compose) and `ScreenHome.render` (Samsung) draw a collection as a column of rows.
  - No screen in either client draws section headings.
- **Apps learn about a collection before they open it.** `Channel` arrives on Home's rail (`GET /api/tv/home`, `GET /api/tv/channels`), so a field on `Channel` is known before `GET /api/tv/channel/{id}`.
- **A home video has no recorded date.**
  - Its `year` is Jellyfin's `ProductionYear`. Jellyfin's `DateCreated` is stored as `addedAt`, and that is when Jellyfin first saw the file.
  - The backend runs `ffprobe -show_format` on the file at every scan (`FfprobeRunner`), but `FfprobeFormat` keeps only `bit_rate` and `duration`. The container's `creation_time` tag is dropped.
  - On prod: 13 home videos, 7 with a year, 1 with a poster. File modification time matches the year on only 3 of the 7, so it is not a recorded date, and this spec never uses it.
- **On the wire a home video is a film** (DEB-9243 FR-3). `MediaCard` has `year` and no runtime.
- **Per-device preferences already exist:**
  - Compose apps use small `expect object` stores (`DiscoverPrefs`, `ScreensSheetPrefs`): SharedPreferences on Android, `DesktopApp.prefs` on desktop, `localStorage` on the web;
  - Samsung uses `localStorage` with `ravilo.screen.*` keys.

## Requirements

### FR-1 — Every home video has a recorded date, or is Undated

A home video's **recorded date** is a calendar date with a precision. It is one of:
- a **day** (`2019-07-14`),
- a **month** (`2019-07`),
- a **year** (`2019`),
- none, which makes it **Undated**.

It is resolved at every scan, in this order:

1. **Set by the owner** in the admin (FR-2). This always wins, and a scan never changes it.
2. **From Jellyfin and the file together.** The file's date is read from the container's own tags, which the scan's existing `ffprobe -show_format` already returns. It takes the first of these that parses: `creation_time`, `com.apple.quicktime.creationdate`, `date`.
   - The file's date is ignored when it is a placeholder or impossible: before 1900, the QuickTime or Unix epoch day (`1904-01-01`, `1970-01-01`), or later than the scan's own date.
   - When Jellyfin has a `ProductionYear` and the file's date falls in that year, the recorded date is the file's date at **day** precision.
   - When Jellyfin has a year and the file's date does not match it, Jellyfin's **year** wins, because a person or an NFO set it. A digitised tape carries the year it was digitised.
   - When Jellyfin has no year, the recorded date is the file's date at **day** precision.
3. **Jellyfin's `ProductionYear` alone**, at **year** precision.
4. Otherwise the video is **Undated**.

Further rules:
- **The date is the UTC calendar day of the stamp.** A video recorded near midnight may land on the next day, and the owner corrects it in the admin.
- **A home video's year is its recorded year.** The `year` it carries everywhere is the recorded date's year, or none when Undated. That covers the wire's `MediaCard.year`, the Workbench year facet, sort by year, and the year filter on Browse. For a film, a series or a music video, nothing changes.
- **Every other kind uses its year.** In a Timeline collection, a film, series or music video is placed by its `year` at **year** precision.
- **Nothing is written back.** The recorded date is never written to Jellyfin or to an NFO. DEB-9243 FR-6's tags-only write is unchanged, and Jellyfin's own data is never changed by this.

### FR-2 — The owner sets a date in the admin and finds the videos that have none

- **The Recorded field.** On a home video's title page, the *Year* field becomes **Recorded**.
  - It accepts `YYYY`, `YYYY-MM` or `YYYY-MM-DD`, and refuses anything else inline with one line saying the three forms.
  - Beside it, one dim word says where the current value came from: *set by you*, *from the file*, *from Jellyfin*, or *not known*.
- **Saving.** Saving a value records it as the owner's (FR-1, step 1) and sets the year to match in the same edit. A scan keeps both: the edit is a hand edit, as `HandEdits` keeps a hand-edited year today.
- **Clearing.** Clearing the field removes the owner's value, and the next scan resolves the date from steps 2–4 again.
- **The Library page.** In the *Home videos* view, the owner can show only the videos with **no recorded date**, and the view says how many there are.
- **Other kinds.** A film's, series' and music video's title page keep their *Year* field as today.

### FR-3 — A collection has a layout: Rows or Timeline

- **The setting.** `ChannelConfig` gains `layout`: `rows` or `timeline`.
  - Absent means `rows`, so every existing collection is Rows, and nothing about a Rows collection changes.
- **The Timeline defaults.** A Timeline collection also carries:
  - its default **Order**, *Newest first* (the default) or *Oldest first*;
  - its default **Group**, *Year*, *5 years* (the default), *Decade* or *None*;
  - whether **Continue watching** shows at the top (default: on).
- **Membership.** It is the collection's filter, exactly as for Rows. The Include setting and the query tree are unchanged.
- **What a Timeline collection does not use.** It has no page hero and no configured content rows. *Newly added* and *Recommended* never show in it.
  - Switching an existing collection to Timeline keeps its hero and rows settings in the config, unused.
  - Switching back to Rows shows them again.

### FR-4 — The wire: one list for new apps, ordinary rows for old ones

All additions are optional fields with defaults, decoded by `RaviloWireJson` as R318 requires. No field an installed app reads is removed or retyped.

- **On the collection.** `Channel` gains `layout`, an enum `ROWS | TIMELINE` with the default `ROWS`, sent with `@EncodeDefault`. An app that does not know a value draws Rows.
- **In the collection's feed.** For a Timeline collection, `GET /api/tv/channel/{id}` returns its `HomeFeed` with two parts.
  - **`timeline`**, a new optional field. It holds:
    - the defaults `order` and `group`;
    - **every** title in the collection that the viewer may see (`visibleTo`), as `MediaCard`s, in no promised order.
  - **The cards.** Each card carries two new optional fields, as well as its existing ones:
    - `recorded`, the recorded date as `YYYY`, `YYYY-MM` or `YYYY-MM-DD`, or null when Undated;
    - `runtime_seconds`, or null.
  - **`rows`**, for apps that predate Timeline:
    - Continue watching, when it is on and has something in this collection;
    - then one row per band in the admin's default Order and Group (FR-6's bands, titled with FR-6's labels). With *None*, this is one row titled with the collection's name;
    - each band row carries at most 30 videos. When it has more, it offers See all, seeded with the collection's query and the band's year range. The year facet already exists (DEB-2837), and FR-1 makes a home video's year its recorded year;
    - the Undated row carries every undated video, and it has no See all.
  - **Where the new fields appear.** `recorded` and `runtime_seconds` are filled on the cards in `timeline`. Elsewhere they may be null.
- **What the apps do.** An app that knows Timeline draws `timeline`, and from `rows` it takes only Continue watching. An app that does not know Timeline draws `rows` as it does today.
- **Who sees the collection.** It is hidden from a viewer for whom `timeline` is empty, by the same rule as R228. A viewer who may not see the family videos never sees the collection on the rail.

### FR-5 — The admin's collection editor

- **The choice.** The collection editor gains **Layout: Rows / Timeline**, above *Page hero*.
- **What Timeline changes in the editor.**
  - *Page hero* and *Content rows* are hidden.
  - In their place come the Timeline defaults: **Order**, **Group**, and **Continue watching at the top**, an on/off switch.
  - Below them, one line counts the titles in this collection with **no recorded date**. It links to FR-2's Library view.
- **What stays.** *Button* and *Content filter* are unchanged for both layouts.
- **Saving.** Saving goes through `PUT /api/tv/admin/config` as today.

### FR-6 — The Timeline page: bands, order and tiles

On every Compose app (TV, phone, desktop, web), a collection whose `Channel.layout` is `TIMELINE` opens the Timeline page. While its feed has no `timeline` (an older server), the page is drawn as Rows.

**Top to bottom:**
1. **Header.** The collection's name, and two controls showing their current values: **Order** (*Newest first*) and **Group** (*5 years*).
2. **Continue watching**, when the feed's rows have it.
3. **The bands.**

**Bands.** The cards are grouped by recorded year:
- **Year** gives one band per year, labelled `2019`.
- **5 years** gives bands that start on a year divisible by 5, labelled `2015–2019`.
- **Decade** gives bands that start on a year divisible by 10, labelled `2010s`.
- **None** gives one band with no label.
- A band with no videos is not drawn.
- Each label carries the band's count (`12 videos`, `1 video`).
- **Undated** is always the last band, whatever the Order.

**Order.**
- *Newest first* puts the newest band first and the newest video first inside each band. *Oldest first* reverses both.
- Ties break by title.
- Inside the Undated band, videos are ordered by title.
- When dates of different precision fall in the same band, a year-only date sorts as 1 January and a month-only date as the 1st of its month.

**Tiles.**
- Tiles are **landscape**, using the card's `backdrop_url`. A title with no picture draws today's title fallback.
- The caption under the title gives:
  - the recorded date at its own precision: `14 Jul 2019`, `Jul 2019`, `2019`, or *Undated*;
  - the runtime: `12 min`, or `1 h 4 min`.
  - Month names come from the app's language.
- A watched video is dimmed as on any tile today.
- OK or a tap opens the title's detail page, as today.

**Changing Order or Group.**
- The change takes effect at once. It makes no request to the server.
- It is **remembered on this device, per collection**, and only once the viewer has changed it. A viewer who never changes it follows the admin's default, including when the admin changes that default later.

**Empty collection.** An empty Timeline collection behaves like an empty collection today (DEB-9888 FR-2).

**New strings.** These go into every language table:
- the two control names and their values;
- *Undated*;
- *On this day*;
- `n videos`;
- `n years ago`;
- the runtime formats.

### FR-7 — Moving around the Timeline page

**TV (D-pad):**
- **Bands are rows.** Left and Right move along a band, and the row scrolls as any row does. Up and Down move between bands, and Down never skips a band.
- **The header.**
  - Up from the first row reaches the header's controls, and Up again reaches the bar.
  - OK on a control opens its list of values, the same component as Browse's sort list. OK on a value applies it and returns focus to the control.
- **Opening the page.** Focus lands on the first tile of the first row: Continue watching, then On this day, then the first band. This is the rule in `a-collection-opens-on-its-first-title.md`.
- **Back.** Back from a title returns to the tile that opened it.
- **After a change of Order or Group.** Focus stays on the control.

**Phone, desktop and web:**
- **Layout.** The bands are drawn as one grid, with a heading for each band that stays at the top while its band scrolls under it. The column count is the browse grid's count for landscape tiles.
- **The header** scrolls away with the page.
- **The controls** open the same choice list as Browse's sort control.

### FR-8 — Samsung draws the same Timeline page

`ravilo-screen` draws FR-6 and FR-7's TV page with its own DOM components:
- the same bands, labels, tiles, captions, controls and focus rules;
- the same fallback when `timeline` is absent;
- the choice remembered in `localStorage` under `ravilo.screen.timeline.<collectionId>`.

### FR-9 — On this day (its own piece, after FR-8)

- **What it shows.** A band titled **On this day**, at the top of a Timeline collection, after Continue watching. It holds the videos whose recorded date has **day** precision, falls on today's month and day in the **device's** local date, and is in an earlier year.
- **When it shows.** It is drawn only when it holds at least one video.
- **Order and captions.** It is ordered newest first, and each tile's caption reads `n years ago` instead of the date.
- **Unaffected by the viewer's choices.** Order and Group do not change it. A video in it also stays in its own band.
- **29 February.** In a year that is not a leap year, a video recorded on 29 February shows on 28 February.
- **Client only.** The app computes it from `timeline`, so it needs no server change. Old apps never show it.
- **Samsung.** It draws the same band.

## Acceptance

- **`RecordedDateTest`** (`linuxX64Test`) covers each step of FR-1:
  - the owner's value wins over a file date and a Jellyfin year;
  - a matching file date and Jellyfin year give day precision;
  - a mismatched pair gives Jellyfin's year;
  - a file date with no Jellyfin year gives day precision;
  - `1970-01-01`, `1904-01-01`, a date before 1900 and a future date are each ignored;
  - nothing gives Undated;
  - the year a home video carries on the wire is its recorded year;
  - a scan keeps the owner's value. Clearing it makes the next scan resolve again.
- **`TimelineFeedTest`** (`linuxX64Test`):
  - A Rows collection's feed is byte-identical to today's.
  - A Timeline collection's feed carries `timeline` with every visible title and their `recorded` and `runtime_seconds`.
  - Its `rows` are Continue watching, then one row per band in the default Order and Group, with at most 30 videos, See all seeded with the band's year range, and an uncapped Undated row.
  - A viewer who may see none of the titles gets no such collection on the rail.
  - An old-shape client model (the R319 wire baseline) decodes the new feed and the `Channel`.
- **`TimelineGroupingTest`** (`shared` `commonTest`) covers FR-6's bands, labels, counts and both orders for all four groups:
  - a mixed-precision tie, the Undated band last in both orders, the empty-band rule;
  - FR-9's month-and-day match, including 29 February in a non-leap year.
- **`:ravilo-ui:desktopTest`**:
  - A Timeline collection draws the header, the bands and the captions.
  - A change of Group re-bands without a request and is remembered for that collection only.
  - TV focus follows FR-7: opening the page, Up to the header and the bar, Down never skipping a band, Back returning to the opening tile.
  - A Rows collection is unchanged (`ChannelTvEntryFocusTest` stays green).
- **Samsung:** the client's own test suite covers FR-8's bands and focus on stand-in data.
- **On a device (QA):**
  - On the lab TV and a phone, with a Timeline collection built on stand-in home videos dated across at least three 5-year bands, plus at least one undated video:
    - each control changes the page at once;
    - the choice survives closing and reopening the app;
    - an older installed APK shows the same collection as rows, one per band.
  - Signed in as a viewer who may not see those videos, the collection is not on the rail at all.

**Stand-in data.** Tests and the design round use synthetic home videos only:
- titles such as `Beach day`, `First steps`, `Birthday party`, `Snow walk`, `School play`;
- recorded dates spread from 1998 to 2026, at all three precisions;
- runtimes from 40 s to 1 h 20 min;
- two undated videos.

Never a library title, a file name, a tag from the owner's library, or a person's name.

## Build order

Each piece is its own task, the next `blocked` by the one before. The design round runs beside piece 1.

1. **The recorded date:** FR-1 and FR-2, plus DEB-9243's amendment A-5. Backend, the admin's title page and the Library view. It needs no round: *Recorded* replaces the existing *Year* input, and the Library's no-date view is a chip in the existing chip styling (`k-hv`), with no new CSS.
2. **Layout and wire:** FR-3, FR-4 and FR-5. Backend and admin; the editor follows the round.
3. **The Compose Timeline page:** FR-6 and FR-7.
4. **The Samsung Timeline page:** FR-8.
5. **On this day:** FR-9, both client families.
