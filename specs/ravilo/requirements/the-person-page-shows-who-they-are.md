# The person page shows who they are

Task: DEB-8652

## The ask

The owner, 2026-12-14, on a phone screenshot of a person page (a cast face's page: the breadcrumb, the role and the
count on one line, the name under it, the facet bar, a grid of four posters, no picture of the person): *"When
navigating to a page like this one, it would be nice to show an image of the person as well. So nice profile view of
the person. Get a designer to make it beautiful on both mobile and tv."*

## Scope

The person page — `SeededBrowseScreen` when `openPersonBrowse` opened it (Android TV, phone, Mac, Linux, Ravilo Web),
and `ScreenBrowse` in person mode on Tizen (FR-49 of `ravilo-on-a-samsung-tv-is-a-full-app.md`). Both ways in are in:
a cast or crew face on a film's or a series' page, and Search's People row. (Discover's and Upcoming's detail pages
draw faces that open nothing; that stays.) A row's *See all*, the Discover walls and the Movies / Series / Library tabs are the same screen with a
different seed and are **not** in scope: their header stays DEB-7398's one line.

What stays as it is: the seed (every library title the person is in, R190 FR-RV-PPL1-2), the facet bar, the sort,
the grid, the Seerr overflow row under the grid (FR-RV-PPL1-4), Back to the face the viewer came from, and the
breadcrumb rule of R365 FR-R365-7.

Supersedes:
- R190's non-goal *"No person artwork/headshots in this phase (the avatar keeps the initials treatment)"*.
- On the person page only, and only while the profile is on screen: DEB-7398 FR-1 and FR-2 (the one-line header),
  and that spec's non-goal *"A header that scrolls away or collapses with the grid"*. Where FR-5 below brings the
  one-line header back, it is DEB-7398's, unchanged.

The look is a design round's, and is the owner's pick. FR-5 says what any pick must hold; the pick itself is written
into FR-5 by a dated amendment when it is taken.

## Today

- The cast face already shows the person's photo: `CastCircle` draws `Person.image_url`, TMDB's `w185` profile URL,
  which the server builds from the `profile_path` it stored at scan time (`DetailService.castFrom`). Tizen's cast row
  draws the same URL.
- The tap drops it. `openPersonBrowse` keeps the person's id, name and role, but `Dest.SeededBrowse` has no field for
  the picture, so the page has nothing to draw. Search's People row passes `imageUrl`, and it is dropped the same way.
- The server knows nothing else about a person: no biography, no dates, no place. There is no TMDB `/person/{id}`
  call anywhere. `GET /api/people/{tmdbId}/image` caches the `w185` picture for the admin; no client uses it.

## Requirements

### FR-1 — The page shows the person's photo
The person page draws the person's photo: TMDB's profile picture, portrait, 2:3. It is drawn from the moment the
page opens. The cast face (or Search's people row) hands the `w185` URL it already drew to the page, so the photo is
on screen at once from the image cache. The page swaps to the larger picture (FR-3's `image_url`, `h632`) when it has
loaded, without the photo's box changing size.

A person TMDB has no picture for gets the fallback that client's cast face draws, scaled to the photo's box: in
Compose, `CastCircle`'s single initial (`person.name.take(1)`) on `surfaceVariant`; on Tizen, the cast row's own.
Never an empty box, never a broken-image glyph, never a generic silhouette.

### FR-2 — The page says who they are
Under or beside the photo, as the picked design places them:

1. **The name**, the page's title, in the app's display face (R364 FR-R364-4).
2. **What they did in the title the viewer came from** — the role line the page already carries (*Detective*,
   *Director*) — and the count of their titles in the library (`browse.titles` / `browse.title_one`). The breadcrumb
   back to that title stays (R365 FR-R365-7: nothing else repeats where the page came from).
3. **The life facts**, each only when TMDB has it:
   - born: *Born 14 March 1981* · *Født 14. marts 1981* · *f. 14. mars 1981*;
   - died, with the age: *Died 11 January 2019 (aged 80)* · *Død 11. januar 2019 (80 år)* · *d. 11. januar 2019
     (80 ár)*. A person who has died shows the born line too;
   - the place of birth, after the date with a `·`, in TMDB's own wording (TMDB does not translate places).

   Faroese uses the abbreviations *f.* and *d.* because *føddur / fødd* and *deyður / deyð* take the person's gender,
   which the page does not know. The dates use the app's date format for the language. When TMDB has a year but no
   day, nothing is shown: a partial date is not guessed into a whole one.
4. **The biography** — TMDB's, in the viewer's app language (`uiLanguage`), else English (FR-3). It shows its first
   few lines; FR-5 says how the rest is reached. A trailing attribution line TMDB copies in from Wikipedia
   (*"Description above from the Wikipedia article …, licensed under CC-BY-SA …"*) is removed; nothing else in the
   text is edited.

A fact TMDB does not have leaves no gap, no label and no placeholder: a person with no biography and no dates is a
photo, a name, the role line and the count.

### FR-3 — The server answers who a person is
A new route beside the person page's other one:

`GET /api/tv/browse/person/{tmdbId}/profile` →

```json
{ "id": 12345, "name": "…", "image_url": "https://image.tmdb.org/t/p/h632/….jpg",
  "biography": "…", "biography_language": "en",
  "birthday": "1981-03-14", "deathday": null, "place_of_birth": "…",
  "known_for_department": "Acting" }
```

- Every field but `id` and `name` may be `null`. `birthday` and `deathday` are ISO dates and are `null` unless TMDB
  gives a whole date. `biography` is `null`, not `""`, when TMDB has none.
- The source is TMDB's `GET /person/{id}` with `language` = the device's `uiLanguage`. When that answer's biography is
  empty and the language is not English, the server asks once more in English and says so in
  `biography_language`. The server key and `TmdbClient` are the ones the scanner already uses.
- The server keeps each answer per person and language for **7 days**, so a page that many viewers open costs TMDB
  one request a week. When TMDB fails, it serves the kept answer however old; with none, it answers `404`.
- The device-token auth of every `/api/tv/` route applies.
- **The wire stays backwards compatible.** This is a new route and a new DTO; nothing existing changes. A client
  that gets `404` (an older server, or nothing known) draws the page from what it carried in (FR-6).

### FR-4 — The profile never moves the grid
The page lays out from what it carries in — the name, the role, the count's skeleton, the `w185` photo — and the
profile request does not move the grid, the facet bar or the focus when it lands or when it fails. The space the
facts and the biography take is the picked design's to fix; it does not depend on whether the answer has arrived.
(DEB-7398 FR-5's rule for the count, applied to the whole profile.)

*Amendment, 2026-12-14 (round `design/incoming/2026-12-14-person-profile/`, `b0dc4dc9e`).* The round found that
FR-2 (*no gap*) and the rule above disagree on the phone: holding the space whatever arrives leaves about 150 px of
blank under a person with no biography and no dates. On the TV there is no conflict: the band is as tall as its photo
either way, and the rule above holds as written. **On the phone** the profile holds the space while the request
runs, and when the answer lands (or fails) it settles to its natural height **if the viewer has not yet scrolled or
touched the page**. Once they have, it keeps the held space for the rest of the visit, so nothing moves under a finger.

### FR-5 — The layout, on the phone and on the TV
The owner asked for it to be *"beautiful on both mobile and tv"*. The look is a design round's; whatever the pick,
it holds:

- ~~**TV (Android TV and Tizen), 1920 × 1080:**~~ *(replaced by the TV amendment below: the owner picked C, which
  keeps the facts and the biography behind More)* on arrival, the photo, the name, the facts and the start of the
  biography are on screen **together with the top of the grid's first row**. The owner asked on 2026-12-04 for the
  browse page's header to take less room, *"especially on TVs"*; the profile must not undo that once the viewer is
  browsing the grid.
- **Focus on the TV lands where it does today**, on the grid. The profile is not a focus stop unless it holds
  something to do: the way to the rest of the biography (a *More* that opens it whole) is the only one. Back from
  that closes it and returns focus to where it was. Back from the page is unchanged.
- **Phone, 412 dp:** the profile is above the facet bar and scrolls away with the page. The full biography opens in
  place or in a sheet, as the pick draws it.
- **Mac, Linux and Ravilo Web** use the TV's layout at desktop widths and the phone's in a phone-width window, as the
  rest of `SeededBrowseScreen` does today. Neither is drawn separately; one desktop frame in the round proves the TV
  layout holds there.
- **Tizen** draws the TV layout in `screen.css`, as simply as its engine floor (Chromium 47–56) needs: no blur, no
  `backdrop-filter`, no mask. Where the pick uses one, Tizen uses a flat tint instead.
- **A light phone theme keeps a dark band behind the photo** (the house rule: a surface on artwork stays dark).

*Amendment, 2026-12-14: the phone is **P2 · Compact*** (owner, decision `13477b14`, against the recommended *P1 · Photo
band*). It is drawn in `design/incoming/2026-12-14-person-profile/` (`b0dc4dc9e`), frames `p2-*`, with its rules in
`pp-round.css` under *P2 · Compact*. Read the round from that commit once it is pruned. On a handset (`LocalHandset`),
and on Ravilo Web in a phone-width window:

- **One row under the app bar, then the biography, then the facet bar.** The row has 18 dp side padding and 10 dp
  above it. On the left is the photo, 96 × 144 dp (2:3, FR-1's fallback when there is none), with 14 dp to the
  column beside it. The column holds:
  - the name, at 19 sp in the display face (FR-2.1);
  - the cluster `◂ <breadcrumb> · <role> · <count>`, at 12 sp in `textSecondary`, which wraps between its parts and
    never inside one;
  - the facts lines (born, died), at 12 sp in `textSecondary`, 7 dp under the cluster, with a line height of 1.45.
- **The biography** sits under the row, with 18 dp side padding and 10 dp above it: 13 sp, line height 1.55, clamped to
  three lines, then *More* (`music.more`, a 30 dp pill, 9 dp under the text). When the text is no longer than three
  lines, there is no *More*.
- ***More* opens the whole biography in a bottom sheet.** The page under it does not move. The sheet's heading is the
  person's name (no *Biography* label). It has a grab handle and is at most 72 % of the screen's height, with the text
  scrolling inside it. Back, a swipe down or a tap on the scrim closes it.
- **The space** is held for one facts line and three biography lines plus *More* while the request runs, so the facet
  bar sits at the same place in the loading, arrived and failed states. FR-4's phone amendment above lets it settle
  when the answer lands, if the viewer has not yet scrolled or touched.
- **A light phone theme** keeps the photo's own plate dark (`#0a0c13` behind the picture). The rest of the row takes
  the light tokens: P2's photo is small, so the house rule applies to the photo itself, not to a band.
- The profile scrolls away with the page, as FR-5 says.

*Amendment, 2026-12-14: the TV is **C · Header photo**, with the photo as a **portrait*** (owner, decisions `93110169`
and `245d673a`, against the recommended *A · Collapsing band*). **This replaces the first TV bullet above.** On the
TV, arrival shows the photo and the name in DEB-7398's one line; the facts and the biography are behind *More*. It is
drawn in the same round (`b0dc4dc9e`), frames `c-*`, with its rules in `pp-round.css` under *C · Header photo* and *the
full biography, opened whole*. Numbers below are the round's 1920 × 1080 canvas px; Compose takes half of each in dp at
the TV's density 320, as DEB-7398 FR-2 does. It applies on Android TV, and on the Mac, Linux and Ravilo Web at desktop
widths (FR-5's earlier bullet), which keep their own `PageTitle` size, with the photo scaled to match it.

- **The header line** is DEB-7398 FR-2's *B · Split*, unchanged on the right (`◂ <breadcrumb> · <role> · <count>`,
  right-aligned to the gutter). On the left, in order:
  - **the photo**, then 22 px;
  - **the name** (the page title, as today), then 22 px;
  - ***More***.

  The line is 136 px tall (68 dp), so the facet bar sits 65 px (32.5 dp) lower than on a row's *See all* page. That is
  C's whole cost, and the owner accepted it.
- **The photo** is a 2:3 portrait, 70 × 104 px (35 × 52 dp), with corners of 8 px (4 dp), vertically centred on the line.
  The round drew C's header photo as a 104 px circle. The owner's *portrait* answer was taken on A's frame and is
  applied here as the same box in 2:3 at the circle's height. The header draws the carried-in `w185` picture and
  never needs the larger one. FR-1's fallback (the initial) fills the same box.
- ***More*** is a pill, 44 px tall, 20 px Sora SemiBold, 20 px side padding, with a small `▾`. Its focused state is
  the app's inverted pill fill. It is the profile's **only** focus stop, reached with Up from the facet bar. It is
  shown only when the answer has a biography or a birth date. Until the answer lands, and for a person TMDB knows
  nothing about, there is no pill and nothing else on the line moves (FR-4).
- **A long name gives way first.** The name ellipsises before *More* or the count do. *More* and the count never
  truncate, and the breadcrumb gives way as DEB-7398 FR-4 says.
- ***More* opens the profile whole**, in a centred panel over a scrim (`rgba(5,6,10,.72)`):
  - **The panel:** 1560 px wide (780 dp), at most 920 px tall (460 dp), corners of 24 px, 44 px / 48 px padding,
    with the shipped surface `--bg-2` and a 1 px line.
  - **On the left:** the photo at 220 × 330 px (110 × 165 dp), using the larger `image_url` once it has loaded.
  - **On the right:**
    - the name, 42 px;
    - the facts lines, 21 px;
    - the whole biography, 21 px at line height 1.6, with 18 px between paragraphs;
    - **Close**, a 52 px pill, focused on open: *Close* · *Luk* · *Lat aftur*, three new strings added in all three
      languages. *(Build note, 2026-12-17, DEB-8824: the shipped `action.close` already reads exactly these three, so
      the panel uses it and no string is added. *More* is shown when the answer has a biography or any whole date —
      a person who has died with no birth date still has a died line to open.)*
  - **A long biography** scrolls inside the panel with the D-pad; *Close* stays at the panel's foot.
  - **Back or *Close*** shuts the panel and puts focus back on *More*.
  - **On the desktop**, the panel is also closed by Escape or a click outside it.
- **Tizen** draws the same line and panel in `screen.css`, at the canvas px above:
  - the scrim is a flat `#05060a` (no blur);
  - the photo has a 1 px `rgba(255,255,255,.14)` hairline instead of a shadow;
  - the panel has no shadow.

  *(Build note, 2026-12-17, DEB-8825: Tizen's browse page has no facet bar, so **Up from the grid reaches *More*** and
  Up again the app bar; Down from *More* is the grid's first tile; Left and Right stay on it. A page with no *More*
  keeps today's Up from the grid to the bar. The `▾` on *More* is a CSS triangle, not the glyph (Sora has none, as
  DEB-7508 found for `◂`). `personFacts` is mirrored in `ravilo-screen` (`ScreenPersonProfile.kt`), which does not
  depend on `ravilo-ui`, with the same keys. Tizen has no desktop, so the Escape-or-click-outside line above is
  Back only there.)*

  *Amendment, 2026-12-17 (found by QA, DEB-8921 legs 4–5).* **The panel's biography shows whole lines only.** On
  open and at every scroll stop, the visible part of the text ends on a line boundary. The text area's height is a
  whole number of lines (21 px × 1.6 = 33.6 px a line), and a D-pad step scrolls by whole lines. On Tizen today the
  last line at rest is cut through its glyphs just above *Close*. This holds on Android TV, the desktop and Tizen. No
  fade and no mask: Tizen's engine floor rules a mask out, and a whole-line height needs none.

  *(Build note, 2026-12-17, DEB-8967: a paragraph gap is **one line** (33.6 px on Tizen, 16.8 sp on Android TV and the
  desktop), where the pick drew 18 px (9 dp). Any other gap moves every line after it off the grid, and the last line
  at rest would be cut again. The text area's height is rounded down to a whole number of lines, from the line the
  text layout really draws (Compose rounds 16.8 sp to a whole px on some engines); a step is five lines, or one fewer
  than the area shows. On Android TV and the desktop only the biography scrolls now, under the name and the facts,
  which stay put.)*

  *(Build note, 2026-12-17, DEB-9009: DEB-8967's "33.6 px on Tizen" was wrong. **Tizen 5.0's engine (Chromium 63) lays a
  line out at a whole pixel: `line-height: 33.6px` draws 33 px**, so ten lines measure 330 px, not 336. The restore of
  FR-5 above is unchanged — the text area is a whole number of lines and a step is whole lines — but the line is
  **whatever the engine draws**, not 33.6. On Tizen the biography measures the pitch from ten laid-out lines, holds it as
  the line height and as the paragraph gap (a gap is still one line), and takes the area and the step from it, so a
  two-line biography (66 px) shows both lines and the long one ends on a line boundary at rest and at every stop. CI's
  modern Chromium honours 33.6 and cannot see the difference; the proof is the same measurement on the Tizen 5.0
  emulator.)*

  *Note on the biography text (DEB-8879, 2026-12-17).* QA saw a Danish page show the birth date twice: FR-2's
  *"Født 14. marts 1981 · <place>"* and *"Født: 14-3-1981"* (the stand-in's date, not the person's). The second is in no format and no string the client has, so it
  is TMDB's own biography text.
  This is FR-2.4 working as written (nothing in the text is edited but the Wikipedia attribution), and it is left so.

### FR-6 — When the profile cannot be had
- The request is slow: the page shows what it carried in (FR-4); the facts and the biography fade in when they
  arrive, with the app's content fade-in.
- The request fails, the server is older, or TMDB knows nothing: the page is the photo (or the initial), the name,
  the role line and the count. No error text: nothing the viewer can do would fix it.
- The page is opened offline: the page's own offline behaviour, unchanged.

### FR-7 — Every language
English, Danish and Faroese, with the strings FR-2 names (born, died, the age, *More*) added to all three. The role
line and the place of birth are TMDB's text and are not translated.

## Non-goals

- A person page of its own, outside the browse page (a separate route, a deep link). The seed has no URL-safe form,
  and the owner asked for the picture on *this* page.
- The person's titles outside the library beyond the Seerr overflow row that already exists. No "known for" strip
  from TMDB.
- Other pictures of the person (TMDB's image gallery), a backdrop TMDB does not have, or a photo picked from one of
  their titles' artwork.
- The cast row itself (its size, its fallback): unchanged.
- The Chromecast receiver: it has no person page.

## Decisions

Taken by the owner on 2026-12-14 in the Decisions tab (bundle `e92abe65`), on the round
`design/incoming/2026-12-14-person-profile/` (`b0dc4dc9e`, `REPORT.md`, `measurements.txt`):

1. **The TV: C · Header photo** (decision `93110169`). The round and Bárður recommended *A · Collapsing band*, which put
   the whole profile on screen on arrival and folded it into the one line once the viewer moved down. *B · Side
   column* gave the profile two of the grid's six columns for good.
2. **The phone: P2 · Compact** (decision `13477b14`). *P1 · Photo band*, a full-width photo band, was recommended.
3. **The photo is a 2:3 portrait, not a circle** (decision `245d673a`), as recommended. It was drawn on A's arrival
   frame and is applied to C's header photo in FR-5.

## Acceptance

1. Android TV: a cast face on a film's page → the person page's one line shows the face's photo as a small portrait,
   the name, *More* once the answer has landed, and the breadcrumb, role and count on the right; the facet bar is one
   line lower than on a *See all* page; focus is on the grid. Up from the facet bar reaches *More*.
2. The same in Danish and in Faroese: the born and died lines read as FR-2 gives them; a biography TMDB has only in
   English shows in English.
3. A person with no TMDB picture: their initial on the face's colour, in the photo's place.
4. A person with no biography and no dates: photo, name, role, count, and no gap where the facts would be.
5. A person who has died: both lines, with the age.
6. *More* opens the panel (the larger portrait, the facts, the whole biography; a long one scrolls with the D-pad);
   Back or *Close* returns focus to *More*.
7. The phone: the profile sits above the facet bar and scrolls away with the grid; the full biography opens as the
   pick draws it.
8. With the server's route answering `404`: the page shows the carried-in photo, name, role and count, and nothing
   moves.
9. Tizen: the same page in the TV layout, with no blur.
10. The grid does not move while the profile loads, on the TV and on the phone.

## Proof

- **Server:** a `linuxX64Test` for the route — the English fallback and `biography_language`, a partial date dropped
  to `null`, the Wikipedia attribution line removed, the 7-day keep, a TMDB failure served from what was kept, and
  `404` with nothing kept.
- **Clients:** a `:ravilo-ui:desktopTest` that the page renders from the carried-in seed with no profile and does not
  re-lay the grid when the profile lands; the strings in all three languages.
- **On a device** (QA): Acceptance 1–7 on Android TV and the phone, 9 on Tizen in the lab.

## Amendment 2026-12-22 (DEB-9863) — the biography's language is the one the app is drawn in

FR-3 asks TMDB with `language` = the device's `uiLanguage`. On the Samsung app that is not the language on screen
(DEB-4663: the TV's own, or the one its Settings picked), so an English app could show a Danish biography under English
facts.

- **FR-3 (amended).** `language` is the one the asking app says it is drawn in (`X-Ravilo-Language`,
  `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-68), else the device's `uiLanguage`. The English fallback,
  `biography_language` and the 7-day keep per person and language are unchanged.
- An app that sends no header is answered as before.
- **Tests.** `linuxX64Test`: the language the route asks TMDB in is the header's for a viewer whose `uiLanguage` is
  Danish, and Danish with no header. Playwright, `ravilo-screen-person-profile.spec.ts`: the Samsung case in FR-68.

## Amendment — 2026-12-27: an own person's page (DEB-11072)

FR-3 assumed every person is a TMDB person. Home videos can now credit **own people**: people the owner adds by
hand, who have a negative id, a name and an optional photo
([`a-collection-can-use-the-timeline-layout.md`](a-collection-can-use-the-timeline-layout.md), FR-10 to FR-12).

**A-1 — The profile route answers for a negative id from the server's own store, never from TMDB.**
- **What it answers with.** The name, and the photo as a signed `image_url`. `biography`, `birthday`, `deathday`,
  `place_of_birth` and `known_for_department` are null.
- **Who gets it.** The route answers `404` to a viewer who can see no title crediting that person.
- **What the page shows.** Following FR-2, the page shows the photo and the name and leaves no gap for the rest.
  FR-4's rule holds as well: the grid does not move.
