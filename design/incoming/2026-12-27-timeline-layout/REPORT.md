# The Timeline layout for a collection · REPORT

> **Adopted 2026-12-27 and pruned to this file.** The owner picked TV **A** (a heading per band), **two chips**
> (Order, Group), and **no phone scrubber**; desktop and admin were adopted as drawn. Promoted by hand:
> - `design/app/wf.css`: the three Recorded-field rules (`.field .rec-src`, `.rec-err`, `.input.rec-bad`).
> - `design/ravilo/ravilo.css`: `.tl-*` (TV header, chips, band heading, caption, the list's sample line).
> - `design/ravilo/mobile/ravilo-phone.css`: `.tlp-*`.
> - `design/ravilo/desktop-directions.css`: `.tld-*`.
>
> Not promoted: B (the spine), the combined button, the year scrubber, and the canvas. The collection editor
> needed no CSS. The round's sources and 28 PNGs are read from `5298f92e2`. Spec changes made since this
> report: the list opens on its first row (FR-7), and Group by People (FR-15) is drawn in DEB-11110.

A product-design round: every jellystructure instance ships this. It draws FR-2, FR-5, FR-6, FR-7 and
FR-9 of `specs/ravilo/requirements/a-collection-can-use-the-timeline-layout.md` on TV, phone, desktop and
admin. It uses the brief's stand-in data only: one collection, `Home movies`, 17 invented videos, and
"today" fixed at 27 December 2026.

**Files.** `Timeline Layout - Directions.html` is the page to read. The frames are built from one data
file, `tl-data.js`, which computes every band, count, caption and On this day entry from the 17 rows, and
by one builder per surface:
- `tv.html` + `tl-tv.js` + `tl-tv.css`
- `phone.html` + `tl-phone.js` + `tl-phone.css`
- `desktop.html` + `tl-desk.js` + `tl-desk.css`
- `admin.html` + `tl-admin.js` + `tl-admin.css`

`tl-fonts.css` points at the shipped woff2 files in `design/app/fonts/`. `png/` holds the 28 pictures.
At load, `tl-data.js` checks its 5-year bands against the brief's list. They match, and a mismatch would
paint a red bar on every frame.

**What is linked rather than copied:**
- `design/ravilo/mobile/ravilo-phone.css` (the bezel, app bar, bottom bar and five skins);
- `design/ravilo/desktop-directions.css` and `desktop-kit.js` (the real page shell, `DK.mac`);
- `design/app/wf.css` and `app.css`.

On the TV, `design/ravilo/ravilo.css` is **not** linked. Its mockup `.tile`, `.chip` and `.tab` rules have
drifted from the Kotlin and collide with this markup. Like the TV focus round, every TV size and colour is
read from `ravilo-ui` (`Tile.kt`, `ContentRow.kt`, `Dimens.kt`, `SeededBrowseScreen.kt`, `theme/Colors.kt`).

**The brief's phone stylesheet path does not exist.** It names `design/ravilo/ravilo-mobile.css`, but the
file is `design/ravilo/mobile/ravilo-mobile.css`. `PROCESS.md` names `ravilo-phone.css`, which is where the
phone's tokens and chrome live, so that is the one linked.

## Nothing is new on the TV except the band heading's count

- **The tile is Home's landscape tile, unchanged:**
  - 256 × 144 dp;
  - grows to 1.10 in focus;
  - a 3 dp ring in `focusRing` inside the picture, with a 24 dp glow;
  - the title fallback is drawn as `TileTitleFallback` draws it: the hue comes from Kotlin's `String.hashCode`, computed in JS;
  - a watched tile is dimmed by 38 % with a ✓, and un-dims in focus.
- **The header controls are Browse's sort chip:**
  - 18 dp radius, `surfaceVariant`, 14 sp;
  - a 2 dp ring in focus, and the chip does not grow.
  - The only change is a chevron instead of Browse's direction triangle, because this chip opens a list rather than showing a direction.
- **The list is Browse's `SortPopover`:**
  - 260 dp wide, 12 dp radius;
  - two-line rows, a ✓ on the chosen value;
  - the focused row is a white face with dark text.
- **The heading is `ContentRow`'s:**
  - 16 sp Space Grotesk SemiBold;
  - DEB-3983's `Heading · N` count, with the word: `2025–2029 · 3 videos`.

## The decisions, each with what the pictures showed

1. **TV bands: A (a heading per row, recommended) or B (the spine).**
   - **A** keeps the D-pad and the look exactly as on Home, and costs no new component.
     - Its cost shows in `tv-A-06`: when a band is half scrolled under the bar, its heading goes with it, so `First tape` is on screen with no band name.
   - **B** (`tv-B-01`) keeps a band's name beside its row the whole time, and the rows are 60 px shorter, so more of the next band shows.
     - It costs 284 px of every row's width: 2.85 tiles are visible instead of 3.35.
     - It also costs a new component, the spine with a node per band. Samsung would have to draw it too.
   - My lean stays **A**. The lost label is only lost mid-scroll, and the next Down puts the heading back on screen.
2. **Phone: no scrubber (recommended) or a year scrubber (`phone-B-05`).**
   - With 17 videos and 8 bands, the whole page is about 2½ screens, so a scrubber has nothing to save.
   - The scrubber is drawn as a 4 dp rail at the right edge with a tick per band, and while held, a pill naming the band.
   - It overlaps nothing, but it sits 6 dp from the right column's tiles.
3. **Header controls: two chips (recommended) or one combined button (`tv-A-02c`).**
   - The combined button needs two short new strings, *Newest* and *Oldest*.
   - It also gives a list of 6 rows in two sections, and the 6-row list reaches down past the first band's heading.
   - Two chips reuse Browse's control as it is, and each list stays at 4 rows or fewer.

## Found only in the pictures (and fixed before this report)

- **The chip I first drew grew 5 % in focus.** On the Faroese frame that made it touch its neighbour. Browse's shipped chip does not grow (`SeededBrowseScreen.kt:1052`), and neither does this one now.
- **The tile sheet was cut off** after its third row of states. Its frame is now 2140 px tall.
- **In the admin, the two editor frames shared radio group names.** The browser unchecked Rows/Timeline and Logo/Text in the first frame, so the "exactly like today" control frame showed nothing chosen. Radio names are now minted per frame.
- **The refusal line wrapped inside `YYYY-MM-DD`.** The field is now 240 px, the line does not wrap, and the ≠ trigger the Year label already had is back on the label, which also aligns the two inputs.

## For Bárður: questions the round could not settle

1. **With *None*, is Undated its own band?** FR-6 says *None* gives "one band", and also that Undated is "always last". I drew one unlabelled band followed by the Undated band (`tv-A-05`). If *None* means the undated videos join the end of the one band, `tl-data.js` changes in one line.
2. **The On this day heading:** I drew `On this day · 2 videos`, the same as the other bands. `On this day · 27 December` would say which day, but needs a date format.
3. **Which row the list opens on.** Browse's list opens on its first row. I drew this one opening on the chosen value (`5 years`), so OK followed by OK keeps the choice. It is one line in the Kotlin if Browse's exact behaviour is wanted.
4. **The value examples in the list** (`2019`, `2015–2019`, `2010s` under each Group value) are computed from the band labels and add no words. *None* has none. They can be dropped.
5. **Decade labels in da and fo:** I drew `2010'erne` and `2010-árini`. FR-6 writes `2010s`.
6. **Admin, an assumption.** Shipped `mediaKindLabel` has no home-video label, so the content filter summary is drawn as `Type is Home video`.
7. **The Recorded field's five states use a sequence on one title** (`Old reel 1`: not known, then refused, then set by you), plus `Beach day` from the file and `Holiday drive` from Jellyfin. The brief gave no title for `2019-07-14`. The Ravilo frames keep `Old reel 1` Undated.
8. **An open question on Year view (`tv-A-03`):** on a sparse collection, *Year* gives mostly one-tile rows (15 rows for 17 videos) and the most Down presses. That is the spec as written, and I am noting it, not changing it.

## Drift between the shipped code and the spec it ships against

- **The shipped `browse.facet.year` reads `Årti` in da and `Áratíggju` in fo,** which both mean *decade*. I took *Year* from `music.sort_year` (`År`, `Ár`). Reported here, not fixed.
- **Shipped tile subtitles and heading counts are `textDim`,** which is 4.13 : 1 against the aurora page, 4.33 in midnight and 4.58 in noir. Captions here are read, so they use `textSecondary` (9.5–11 : 1). Browse's list sub-line on the phone ships at 12 sp, below the 13 sp floor; it is drawn at 13 sp here.
- **The TV focus round (DEB-9945) designed a white face for every focus.** Home's tiles and Browse's chip still ship the ring, and that is what this round draws. If the one look lands, this page follows it with no change of its own.

## States: drawn and skipped

- **Drawn:**
  - default, list open, Year mid-scroll, Oldest + Decade, None, bottom + Undated, On this day, tile sheet, empty (as today, DEB-9888 FR-2: no header, the bar keeps focus);
  - Faroese on TV and phone;
  - noir and midnight on TV, daylight on the phone;
  - admin in light and dark.
- **Skipped,** because they are unchanged and shared with today's collection page: loading (`HomeLoadingShell`), error (`LoadErrorState`), and offline.
- **The longest string** is the Faroese chip `Raðfylgja: Nýggjast fyrst`. It fits on one line beside `Bólka: 5 ár` at 412 dp.

## Contrast (computed from the theme tokens; the dimmest text and the focus marks)

| Pair | aurora | midnight | noir |
|---|---|---|---|
| caption / count (`textSecondary`) on page | 9.48 | 10.14 | 10.96 |
| chip label and list sub-line on `surfaceVariant` | 7.85 | 8.33 | 9.30 |
| focus ring vs page | 6.31 | 12.23 | 13.73 |
| focus ring vs chip | 5.23 | 10.05 | 11.65 |
| focused list row (white) vs list | 14.75 | 14.92 | 15.35 |
| dark ink on the focused row | 17.81 | 18.16 | 18.09 |
| ✓ (accent) on the list | 4.11 | 8.62 | 9.37 |
| shipped `textDim` on page (not used for text here) | 4.13 | 4.33 | 4.58 |

- **Phone:** `ink-soft` captions on the page are 9.48 in aurora and 7.85 in daylight; in the list they are 7.85 and 6.74.
- **Admin, dark:** `ink-soft` is 6.81 and the refusal line is 5.84.
- **Admin, light:** `ink-soft` is 5.96, the refusal line (`#ad3528`) is 6.33, and the Library link is 6.66.

## Sizes, motion, names

- **Smallest text:**
  - TV: 24 px (the list's sub-line and section labels, at the 24 px floor for read-to-act text); captions are 28 px.
  - Phone: 13 sp, plus the shipped bottom-bar labels at 11.5 sp.
  - Desktop: 12 px, at mouse density.
- **Targets:**
  - The phone chip is drawn 34 dp tall, and its hit area is extended to 48 dp by an invisible `::before`.
  - List rows are at least 48 dp.
  - The TV keeps its 4 px ring.
- **Reduced motion:**
  - The tile's focus growth jumps to its end value.
  - The list appears as a cut.
  - A change of Order or Group re-bands with no animation in either mode.
  - Sticky headings do not animate.
  - The scrubber pill (B) appears as a cut.
- **Screen-reader names:**
  - A chip is *"Order: Newest first, button, opens a list"*.
  - A list row is *"5 years, selected"*.
  - A band heading reads as one sentence: *"2015–2019, 4 videos"*.
  - A tile reads *"Christmas morning, 25 December 2019, 47 minutes"*, and a watched one adds *"watched"*.
  - The admin switch is `role="switch"` and named *Continue watching at the top*.
  - The refusal line is `role="alert"` and tied to its input by `aria-describedby`.
- **Reading order** is the visual order: name, Order, Group, Continue Watching, then each band from its heading to its tiles.

## Words (en · da · fo; da and fo are drafts; shipped keys are marked)

| Key | en | da | fo |
|---|---|---|---|
| order | Order | Rækkefølge | Raðfylgja |
| group | Group | Gruppér | Bólka |
| newest / oldest (shipped `browse.sort.*`) | Newest first / Oldest first | Nyeste først / Ældste først | Nýggjast fyrst / Elst fyrst |
| year · 5 years · decade · none | Year · 5 years · Decade · None | År · 5 år · Årti · Ingen | Ár · 5 ár · Áratíggju · Einki |
| decade label | {y}s | {y}'erne | {y}-árini |
| undated | Undated | Udateret | Ódagfest |
| on this day | On this day | På denne dag | Á hesum degi |
| n videos | {n} video / {n} videos | {n} video / {n} videoer | {n} sjónband / {n} sjónbond |
| n years ago | {n} year ago / {n} years ago | for {n} år siden | fyri {n} ári / árum síðan |
| runtime (shipped `music.*`) | {n} min · {h} h {m} min | {n} min · {h} t {m} min | {n} min · {h} t {m} min |
| combined button only | Newest · Oldest | Nyeste · Ældste | Nýggjast · Elst |

Month abbreviations are tabled per language in `tl-data.js`, because Chromium has no Faroese locale.

The admin strings are English only, matching the admin:
- *Layout*, *Rows*, *Timeline*, and the two one-line hints;
- *Continue watching at the top*;
- *{n} titles in this collection have no recorded date. They show under Undated.* and *Show them in the Library →*;
- *Recorded*, *set by you*, *from the file*, *from Jellyfin*, *not known*;
- *Use YYYY, YYYY-MM or YYYY-MM-DD.*

## Promotion notes

- **The collection editor needs no new CSS.** It uses only `wf.css` classes and the shipped editor's own inline idiom.
- **The Recorded field needs three rules, proposed for `wf.css`.** They are at the head of `tl-admin.css`: `.field .rec-src`, `.field .rec-err` with a light-theme override, and `.field .input.rec-bad`. Each needs a line in `check-mobile-css.sh` when it is promoted.
- **Ravilo is reference.** The TV and phone CSS here is the specification to reimplement in Compose.
- **Canvas deviations:** the desktop sidebar and the admin cards are glass in production and are drawn flat here, because `backdrop-filter` breaks the render.
- **Nothing in the round's inputs needed dropping:** no `STATUS.md`, `CLAUDE.md`, `specs/` or `scripts/`.
