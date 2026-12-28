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
- **On TV, a heading above each band**, as Home's row titles with a count, not a timeline spine (DEB-11094, decision `d87e85b1`).
- **Two separate chips** in the header, Order and Group, not one combined button (DEB-11094, decision `00ef9fb3`).
- **No year scrubber** on phone, desktop or web (DEB-11094, decision `02d36764`).
- **People on the phone is a control** after Order and Group that opens a sheet, as on the TV, not a strip of faces (DEB-11110, decision `7c8d8462`).

> Owner, DEB-11072, 2026-12-27, later the same day: *"also something that should come … is to filter by people
> dynamically in this new layout as well. This also means we need to be able to add "cast" people to our videos and
> preferably add profile pictures as well to that person. As these people are family and won't be on tmdb"*

That ask is FR-10 to FR-14: **own people**, who are added by hand and have their own photo, and a **People** filter on
the Timeline page.

> Owner, DEB-11094, 2026-12-27, after picking the round's options: *"Also be able to group by people"*

That ask is FR-15: **People** as a fifth *Group* value.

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
- **Design round:** yes. The Timeline page on TV, phone and desktop, the header controls, the tile caption, the Undated and On this day bands, and the admin additions. Drawn on DEB-11094 in `design/incoming/2026-12-27-timeline-layout/`.
- **A second design round, for people** (FR-10 to FR-14):
  - the admin's own-people editor and the home video's Cast tab;
  - the People control and its picker on the Timeline page;
  - the page grouped by People (FR-15);
  - an own person on the detail page and on the person page.

  It follows the first round and draws the header with all three controls.
- **Own people:**
  - **Credited on home videos only.** A film's or a series' cast stays TMDB's.
  - **Stored outside the database.** They live in a file in the data directory, beside `js-tags.json`, and their photos in `artwork/own-people/`. There is still no migration.
  - **Never sent anywhere.** Not to Jellyfin, not to an NFO, not to TMDB, and not to any AI.
  - **Keep the wire's types.** Every person key on the wire stays as it is today: the integer `BrowseCard.people`, the string `Person.id`, and the `cast_crew` condition value. An own person takes a **negative** id, which cannot collide with a TMDB id because TMDB ids are positive.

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
   - An ignored tag does not end the search: the next tag in the list is tried, and only when none gives a usable date does the file count as having none (settled in the build, DEB-11095).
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
  Clearing a date the owner never set (one from the file or from Jellyfin) changes nothing (settled in the build, DEB-11095).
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
    - **Row titles and ids** (settled in the build, DEB-11097). A band row is titled with the label alone, with no count, because the row shows its own tiles. Its id is `timeline-` and the band's id (`y2019`, `f2015`, `d2010`, `all`, `undated`). The titles are in the viewer's language. A band row with a See all opens in the year order, newest first when the collection's Order is *Newest first*.
  - **Where the new fields appear.** `recorded` and `runtime_seconds` are filled on the cards in `timeline`. Elsewhere they may be null.
- **What the apps do.** An app that knows Timeline draws `timeline`, and from `rows` it takes only Continue watching. An app that does not know Timeline draws `rows` as it does today.
- **Who sees the collection.** It is hidden from a viewer for whom `timeline` is empty, by the same rule as R228. A viewer who may not see the family videos never sees the collection on the rail.

### FR-5 — The admin's collection editor

- **The choice.** The collection editor gains **Layout: Rows / Timeline**, above *Page hero*.
- **What Timeline changes in the editor.**
  - *Page hero* and *Content rows* are hidden.
  - In their place come the Timeline defaults: **Order**, **Group**, and **Continue watching at the top**, an on/off switch.
  - Below them, one line counts the titles in this collection with **no recorded date**. It links to FR-2's Library view.
  - **The count** (settled in the build, DEB-11097). It is read from the server, `GET /api/tv/admin/channels/{id}/undated-count`, for the saved collection in the editor's scope. A home video counts when it has no recorded date, and any other kind when it has no year, the same rule the Undated band uses. A collection the server does not have yet shows no line. At 0 the line reads *Every title in this collection has a recorded date.*
- **What stays.** *Button* and *Content filter* are unchanged for both layouts.
  - The *Content filter* summary names the home-video kind as `Home video` (`Type is Home video`). Today its label table
    knows only films, series and music videos, so a home-video filter shows no summary.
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
- **People** gives one band per person (FR-15).
- A band with no videos is not drawn.
- Each label carries the band's count (`12 videos`, `1 video`).
- **Undated** is always the last band, whatever the Order. With *None* too, it is its own labelled band after the
  unlabelled one.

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
- the decade label: `2010s` in English, `2010'erne` in Danish, `2010-árini` in Faroese;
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
  - The list opens with focus on its first row, as Browse's does. The current value carries the check.
  - Each *Group* value except *None* shows, under its name, the label the newest dated video would get under it
    (`2026`, `2025–2029`, `2020s`). It is computed, so it adds no string. When nothing is dated, the lines are not shown.
- **Opening the page.** Focus lands on the first tile of the first row: Continue watching, then On this day, then the first band. This is the rule in `a-collection-opens-on-its-first-title.md`.
- **Back.** Back from a title returns to the tile that opened it.
- **After a change of Order or Group.** Focus stays on the control.

**Phone, desktop and web:**
- **Layout.** The bands are drawn as one grid, with a heading for each band that stays at the top while its band scrolls under it. The column count is the browse grid's count for landscape tiles.
- **The header** scrolls away with the page.
- **No year scrubber.** The sticky band headings are the only way through the years.
- **The controls** open the same choice list as Browse's sort control.

### FR-8 — Samsung draws the same Timeline page

`ravilo-screen` draws FR-6 and FR-7's TV page with its own DOM components:
- the same bands, labels, tiles, captions, controls and focus rules;
- the same fallback when `timeline` is absent;
- the choice remembered in `localStorage` under `ravilo.screen.timeline.<collectionId>`.

**Amendment 2026-12-28 (DEB-11099, the Samsung build).**
- **One page model.** Order, Group, the bands, the captions and the People filter come from the same shared code the Compose apps use (`TimelineView.kt` in `shared`, moved there from `ravilo-ui` with no change of behaviour); `ravilo-screen` adds only its state and its DOM.
- **Drawn as Home draws.** A band is a Home row, so Left and Right, Down never skipping a band, and the rail's slide are the shell's existing rules. The header's controls (Order, Group, People, then Clear when someone is picked) are one row of targets above Continue watching. Up from the first row reaches them, and Up again the bar. Opening the page lands on the first tile.
- **Lists.** A list (Order, Group, People) is an overlay under its control, opens on its first row, and takes every key while it is open. On Order and Group, OK applies and closes with focus on the control. On People, OK toggles a person, and Back applies the toggles and returns focus to People. Back from Order or Group closes without a change.
- **Not testable in a browser in CI.** The client's own tests (`ScreenTimelineModelTest`, `jsNodeTest`) cover the state, the storage key, the bands, the captions, the lists' rows and the People filter on stand-in data. How the DOM looks and moves on the set goes to the QA ticket.
- **Own people** need nothing new on Samsung: a negative id travels as any person id, the cast face shows the signed photo or initials, and the person page's profile has a name and a photo and no biography, so *More* is not drawn (the existing rule).

### FR-9 — On this day (its own piece, after FR-8)

- **What it shows.** A band titled **On this day**, at the top of a Timeline collection, after Continue watching. It holds the videos whose recorded date has **day** precision, falls on today's month and day in the **device's** local date, and is in an earlier year.
- **When it shows.** It is drawn only when it holds at least one video.
- **Order and captions.** It is ordered newest first, and each tile's caption reads `n years ago` instead of the date.
- **Heading.** `On this day · 2 videos`, with the count like any band and no date.
- **Unaffected by the viewer's choices.** Order and Group do not change it. A video in it also stays in its own band.
- **29 February.** In a year that is not a leap year, a video recorded on 29 February shows on 28 February.
- **Client only.** The app computes it from `timeline`, so it needs no server change. Old apps never show it.
- **Samsung.** It draws the same band.
- **Amendment 2026-12-28 (DEB-11100).** Built as written. The rule is `TimelineOnThisDay` in `shared`, so the Compose apps and Samsung read one rule. A People pick narrows the band as it narrows the page. A video one year back reads `1 year ago`. On this day is the first band, so it is the page's first tile when Continue watching is absent. Proof: the FR-9 cases in `TimelineGroupingTest`, one `TimelinePageTest` case, and `ScreenTimelineModelTest`. The look of the band on a set goes to QA.

### FR-10 — Own people: a person who is not on TMDB

- **Who they are.** An **own person** is one the owner adds by hand. They have:
  - a negative integer id, given out by the server, never reused, and never 0;
  - a name;
  - optionally a **photo**.

  They are kept in `$dataDir/own-people.json`, and their photos as `$dataDir/artwork/own-people/<id>.jpg`.
- **Where they can be credited.** On **home videos only**, as cast in billing order. An own person has no character and no job.
  - On a home video, `MediaItem.cast` holds them as `Person(tmdbId = <negative id>, name, profilePath = null, type = "Actor")`.
  - The name in the credit is refreshed from the store whenever the person is renamed.
- **A scan keeps a home video's cast and crew.** The scan never writes cast for a home video (DEB-9243 FR-4), so it carries the existing lists forward unchanged. This is what makes a hand-made credit last.
- **Deleting an own person** removes their credits from every home video. The admin confirms first, naming how many videos lose them.
- **Every existing person path treats a negative id as an ordinary person:**
  - the detail page's cast (`castFrom`, `distinctBy` on the id);
  - `BrowseCard.people` and the browse page's People facet;
  - the Workbench's *Cast or crew* condition (`cast_crew`), so a collection can be "every video with ‹person›";
  - the actor split rows;
  - search (`PeopleIndex`).

  Where one of these drops `tmdbId == 0`, it keeps a negative id.
- **Never sent anywhere.** An own person's name and photo never reach Jellyfin, an NFO, TMDB or an AI.

### FR-11 — The admin adds, credits and edits own people

- **The Cast tab.** A home video's *Cast & crew* tab, **＋ Add person**, offers:
  - the owner's own people, searched by name, each with their photo and how many home videos credit them. With nothing typed yet, every own person is listed, because they are few and local. Today's two-letter minimum applies to TMDB search only;
  - **New person**: a name, and an optional photo;
  - TMDB search, as today. It stays below the own people.
- **The photo.** The owner uploads a JPEG, PNG or WebP of up to 5 MB, crops it to a square in the browser, and it is saved as a 512 px JPEG. It can be replaced or removed later.
- **The credit card.** On the Cast tab, an own person's card shows *Own person* where a TMDB person's shows their role. That is a new admin string.
- **The New person line** says where the person lives: *A name and, if you like, a photo. They stay on this server and never go to TMDB.* It must not say that only the owner sees them, because every viewer who can see one of their videos does (FR-12).
- **An own-people page in the admin**, a **People** tab on the Metadata page beside *Tags*, lists every own person with:
  - their photo, or initials where there is none;
  - their name;
  - the number of home videos crediting them.

  From it the owner can rename a person, change or remove their photo, or delete them (FR-10's confirm). A person with no credits stays listed until the owner deletes them.
- **Saving.** Adding or removing a credit saves at once through the existing `PATCH /api/media/{id}/cast`.
- **The admin's image of an own person** is served by the existing admin route `GET /api/people/{id}/image`, extended to negative ids and read from FR-10's file. It never goes to TMDB for a negative id.

**Amendment 2026-12-28 (DEB-11383).** The People tab fits a phone-width admin: at 390 px the page does not scroll sideways (`scrollWidth` equals the window) and every row action (Rename, Add/Change photo, Remove photo, Delete) is reachable. Under the admin's `max-width: 640px` tier the row wraps, so the buttons flow onto the lines below the face, name and chip. CSS only (`.ownp-row` in `design/app/wf.css`); no wire or DOM change. Proof: `check-mobile-css.sh` fences the rule; the layout itself was measured in headless Chromium at 390 px (761 px before, 390 after), and the retest goes to QA.

**Amendment 2026-12-28 (DEB-11483).** The 640 px tier was not enough: above it, a person with a photo (Rename, Change photo, Remove photo, Delete) still ran past the card (`scrollWidth` 816 at 641–760 px and 1084 at 1000 px on prod; 808 at 641–760 px on a static page of the same markup). The row now wraps at every width, so the buttons drop to the line below as soon as they do not fit and none leaves the card; the phone tier only adds the shrinking name column. On the static page `scrollWidth` equals the window at 390, 641, 700, 760, 820, 1000 and 1400 px and every button's right edge is inside the card. CSS only; no wire or DOM change. Proof: `check-mobile-css.sh` fences the rule; the layout retest goes to QA.

### FR-12 — An own person's photo and page are seen only by viewers who can see one of their videos

- **Who gets the photo.** An own person's photo reaches an app only through a **signed URL**, `/api/tv/image/own-person/<id>?exp=…&sig=…`. The signature is an HMAC with a server secret, and the URL expires 7 days after it is issued.
  - The server puts that URL into a response, as `image_url`, only when **that viewer can see at least one title crediting the person** (`visibleTo`).
  - The image route serves the file only for a valid, unexpired signature. A request without one gets `404`.
  - Unlike every other `/api/tv/image/` route, the photo is never public by its plain id.
- **Their page.** `GET /api/tv/browse/person/{id}/profile` answers for a negative id with the name and the signed `image_url`, and with `biography`, `birthday`, `deathday` and `place_of_birth` all null. That follows [`the-person-page-shows-who-they-are.md`](the-person-page-shows-who-they-are.md) FR-2: a fact the person does not have leaves no gap. The page's photo slot is a 2:3 portrait; the square photo fills it, cropped at its middle.
  - The route answers `404` to a viewer who can see none of the person's titles, so a hidden person's name never reaches that viewer.
  - The Seerr overflow (`/seerr-overflow`) is empty for a negative id.
- **Nowhere else.** The person page's grid, the People facet and search are already built from the viewer's visible titles only. So a viewer who may not see a family video never meets anyone credited only on it.

### FR-13 — The wire carries who is in each Timeline video

All additions are optional fields with defaults (R318).
- **`timeline.people`** is a list of `Person`: every person credited on at least one title in `timeline`, own people and TMDB people alike.
  - It is ordered by how many of those titles credit them, then by name.
  - Each entry carries `image_url` (an own person's is signed, per FR-12).
- **`MediaCard.people`** is a list of person ids as strings, matching `Person.id`. It is filled on the cards in `timeline`.
- **Old apps** ignore both fields.

### FR-14 — The People filter on the Timeline page

- **Where it is.** The Timeline header gains a third control, **People**, after Order and Group. It is drawn only when `timeline.people` is not empty.
- **The picker.** It lists the people with their photo (or initials) and the number of videos each is in **in the whole collection**. The counts do not narrow as people are picked; a pick that leaves nothing shows the no-match line below. The viewer can pick **one or more** people.
- **What it shows.** The page shows only the videos that credit **every** picked person ("videos with Anna and Ben"), so each extra pick narrows the page.
  - Bands, counts and On this day are recomputed from the filtered videos.
  - Continue watching is not filtered.
  - The People control then shows the picked people's faces and names: up to two names, then `+n` (`Anna, Ben`, `Anna, Ben +1`). One action after it, **Clear**, removes them all.
- **When nothing matches.** The page shows one line in place of the bands, *No videos with all of them*, and the header's clear action.
- **Not remembered.** The filter lasts while the viewer is on the page. Leaving the collection clears it. Order and Group are still remembered (FR-6).
- **TV:**
  - OK on **People** opens the picker as a list. OK toggles a person, and Back closes the picker and applies the selection.
  - Focus returns to the People control.
  - With people picked, the control reads with their faces, and **Clear** is the next control to its right.
- **Phone, desktop and web:** the control opens the same picker as a sheet. Tapping a face toggles it, and the page updates at once.
- **Samsung** draws the same as the TV (FR-8).
- **New strings** go into every language table: *People*, *Clear*, *No videos with all of them*, and the count `n videos` (already added in FR-6).

**Amendment 2026-12-28 (DEB-11098, Compose build).** On a phone, a computer and the web, the People control opens the same list the TV opens, drawn as an overlay under the header, not as a bottom sheet: one component serves every Compose platform, with the same rows, face and count. A tap toggles a person, Back (or a tap away from the list) closes it and the page has already updated. The sheet shape drawn in the people round (`.tlp-sheet`) is left for the Samsung build's own markup and for a later pass on the Compose phone if the owner wants it.

**Amendment 2026-12-28 (Bárður, on the amendment above).** That amendment holds for a **computer and the web**, where
no sheet was drawn. It does not hold for the **phone**. The owner chose the phone's People control on the round's
pictures (decision `7c8d8462`), and those pictures open it as a bottom sheet (`phone-A-02-picker-sheet`). A change a
viewer would notice to a picture the owner picked is the owner's to make, not the build's. So, on a phone (portrait,
handset), the People control opens the shipped handset sheet (`HandsetSheet`, the component behind the season and More
sheets):
- the sheet's title is *People*, with one row per person: face or initials, the name, `n videos`, and a check when picked;
- a tap toggles that person, and the page behind the sheet updates at once;
- dismissing the sheet (a swipe down, a tap outside it, or Back) keeps the picks.

The overlay stays the interim on the phone until that follow-up lands (DEB-11072).

### FR-15 — Group by People

- **Where it is.** *People* is a fifth value in the *Group* list, after *Decade* and before *None*. It is offered only
  when `timeline.people` is not empty (FR-13), so it needs no wire change.
- **Bands.**
  - There is one band per person credited on at least one video. Each band holds every video that credits them.
  - A video with several people is in **each** of their bands. The count on a band counts that band's videos.
  - Bands follow `timeline.people`'s order: the person in the most videos first, then by name. *Order* does not
    reorder the bands.
  - The last band is **No people added**, holding the videos that credit no one. It is not drawn when it is empty.
- **Inside a band.** Videos follow *Order* by recorded date, and undated videos come last, ordered by title.
- **The heading.** The person's photo (or their initials) as a small circle, then their name and the count:
  `Anna · 9 videos`.
- **With the People filter (FR-14).** The bands are built from the filtered videos. A picked person still gets a band.
- **Remembered** like any Group value (FR-6). If the remembered value is *People* and the collection has no people
  any more, the page uses the admin's default.
- **Viewer only.** The admin's default *Group* (FR-3, FR-5) stays *Year*, *5 years*, *Decade* or *None*, so the rows
  sent to older apps (FR-4) are unchanged.
- **TV.** Each person's band is a row, and FR-7's movement holds: Down never skips a band. The same video can be met in
  two rows.
- **The Group list's example line** for *People* is the first band's name.
- **New strings** go into every language table: *People* as a Group value (FR-14's string), and *No people added*.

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
- **`OwnPeopleTest`** (`linuxX64Test`):
  - creating a person gives a fresh negative id;
  - a credit on a home video survives a scan;
  - renaming updates every credit;
  - deleting removes every credit;
  - a credit on a film is refused;
  - a negative id passes through `castFrom`, `BrowseCard.people`, `cast_crew`, the People facet and `PeopleIndex`;
  - nothing about an own person is written to an NFO or sent to TMDB.
- **`OwnPersonImageTest`** (`linuxX64Test`):
  - a signed URL serves the photo; an expired or forged one, or one with no signature, gets `404`;
  - the URL appears only for a viewer who can see a crediting title;
  - the profile route answers `404` to a viewer who cannot.
- **`TimelinePeopleFilterTest`** (`shared` commonTest) covers FR-14's every-picked-person rule:
  - bands and counts recomputed;
  - On this day filtered;
  - Continue watching untouched;
  - the empty result.
- **`TimelineGroupingTest`** also covers FR-15: one band per person in `timeline.people`'s order, a video with two
  people in both bands, *No people added* last and dropped when empty, undated videos last inside a band, and the
  bands built from the People filter's result.
- **`:ravilo-ui:desktopTest`** gains the People control:
  - it is hidden with no people;
  - picking two people narrows the page;
  - clearing the pick restores the page;
  - leaving the page and coming back starts with no filter.
- **On a device (QA):**
  - On the lab TV and a phone, with a Timeline collection built on stand-in home videos dated across at least three 5-year bands, plus at least one undated video:
    - each control changes the page at once;
    - the choice survives closing and reopening the app;
    - an older installed APK shows the same collection as rows, one per band.
  - Signed in as a viewer who may not see those videos, the collection is not on the rail at all.
  - With three stand-in own people credited across the videos, on the TV and a phone: picking two narrows the page to the videos with both. A face opens that person's page, with their photo and name and no biography.
  - Signed in as a viewer who may not see those videos: search for an own person's name finds nothing.

**Stand-in data.** Tests and the design round use synthetic home videos only:
- titles such as `Beach day`, `First steps`, `Birthday party`, `Snow walk`, `School play`;
- recorded dates spread from 1998 to 2026, at all three precisions;
- runtimes from 40 s to 1 h 20 min;
- two undated videos.

Own people in tests and rounds are stand-ins too: `Anna`, `Ben`, `Clara`, `Grandpa Joe`. Their photos are neutral
stand-ins: a silhouette, initials, or a flat colour, never a photograph of a real person.

Never a library title, a file name, a tag from the owner's library, or the name of anyone in the household.

## Build order

Each piece is its own task, the next `blocked` by the one before. The first design round runs beside piece 1, and the
people round follows it.

1. **The recorded date:** FR-1 and FR-2, plus DEB-9243's amendment A-5. Backend, the admin's title page and the Library view. It needs no round: *Recorded* replaces the existing *Year* input, and the Library's no-date view is a chip in the existing chip styling (`k-hv`), with no new CSS.
2. **Layout and wire:** FR-3, FR-4 and FR-5. Backend and admin; the editor follows the round.
- **2b. Own people:** FR-10 to FR-13. Backend and admin; the admin follows the people round.
3. **The Compose Timeline page:** FR-6, FR-7, FR-14 and FR-15, plus own people on the detail and person pages.
4. **The Samsung Timeline page:** FR-8, FR-14 and FR-15, plus own people on the detail and person pages.
5. **On this day:** FR-9, both client families.
