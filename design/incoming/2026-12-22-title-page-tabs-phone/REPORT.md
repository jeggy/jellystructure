# The film and series page in tabs, on the phone, with downloads — round 3

Product design. It is built on round 2's phone kit, `../2026-12-22-title-page-tabs/`. `tp-data.js`, `tp-kit.js` and
`tp-phone.css` are **linked unchanged**, so every title, count and word matches round 2. Aurora, with Nordvest and
Cannery Lights.

> **Pruned at adoption, 2026-12-22.** The owner picked the phone as drawn beside today's page and the
> season line as one line of icons (decisions `4bf8125b` and `1adc4dd9` on DEB-10102). This round's
> phone CSS and round 2's were promoted by hand into `design/ravilo/mobile/ravilo-phone.css`
> (DEB-10126); `.ph-sline2` and `.td-*` were not. Every source file and PNG this report names was
> removed in the same commit. **Read any of them from commit `a8ec5829c`.**

## What is here

- **9 PNGs** in `png/`, named `title-page-tabs-phone-<nn>-<state>.png` and rendered at 2×. The command is
  `scripts/render-design.sh --html design/incoming/2026-12-22-title-page-tabs-phone/frames.html --viewport 412x915 --scale 2 --all '#frames > *' --prefix title-page-tabs-`.
- **Source files:**
  - `frames.html` holds every frame.
  - `dl-phone.js` has two builders:
    - **B** is a fork of round 2's `tp-phone.js` with the download parts added.
    - **Today** draws the page as it ships.
  - `dl-data.js` holds the download strings, the download states and the glyphs.
  - `dl-phone.css` is the round's CSS. It links `design/ravilo/mobile/ravilo-phone.css`; it does not copy it.
  - `measure.mjs` produces the figures below.

| # | file | what it shows |
|---|---|---|
| 1 | `phone-01-today-series` | Today's series page as it ships, with downloads allowed. The whole page is drawn in one tall picture, because today's hero alone fills the first screen; a dashed rule marks the 915 dp line. S02E02 is downloaded and S02E03 is off-screen. |
| 2 | `phone-02-today-film` | Today's film page as it ships, with downloads allowed. Play, Download and the My List icon fill the row; Mark Watched, Trailer and ⋯ start off-screen. |
| 3 | `phone-03-series-opened` | B, series, 412 dp. On the season line, Download season and Shuffle are icon buttons. S02E02 shows its downloaded mark at the edge. |
| 3b | `phone-03b-rail-downloaded-downloading` | The same page with the rail scrolled, so both episode controls show: S02E02 downloaded and S02E03 at 42 %. |
| 4 | `phone-04-season-line-360` | B at 360 dp. The season line fits. |
| 4b | `phone-04b-season-line-options` | The lean as written (it does not fit), the drawn line, the worst case and the two-line fallback, all measured at 412 and 360 dp in en and fo. |
| 5 | `phone-05-film-opened` | B, film. The icon row is *My List · Trailer · Download · More*. |
| 5b | `phone-05b-film-download-states` | The film's Download item in all five states, and the row at 360 dp in en, fo and da. |
| 6 | `phone-06-series-no-downloads` | B, series, downloads not allowed. **This is redrawn, not round 2's frame 21.** The only difference is Shuffle: it is now the round icon button, so it looks the same whether downloads are allowed or not. |

## The season line: the lean does not fit, so this is what I drew

The brief's lean puts all of it on one line: *Season 2 ▾ · 2 of 6 watched · ⬇ Download season · ⤨ Shuffle*. That
needs **530 dp**, which fits neither 412 nor 360 (4b, measured with the gutters).

**Drawn: one line, with both trailing controls as round icon buttons.** Each is a 44 dp circle with a 48 dp hit
area. Each has a spoken name: *Download season* (`download.season`) and *Shuffle* (`detail.shuffle`).

- Widths: 356 dp in English and 344 dp in Faroese, so it fits at 360 and at 412.
- Download season uses a tray glyph. The episode control uses today's arrow into a line. The two glyphs are kept
  different so the season control does not read as a bigger copy of the episode one.

**The worst case, Season 14 with *3 of 10 watched*, needs 371 dp at 360.** The rule I drew for that case: **the count
gives way.** The line keeps the season control and the two buttons (255 dp). The count is still shown in the season
sheet's rows and on the Details tab.

**The fallback, if the owner wants the words kept:** a second line, *⬇ Download season · ⤨ Shuffle*, which is today's
own chip row. It fits everywhere: 314 dp in English and 304 dp in Faroese. It costs 48 dp, which pushes the first
card down by the same amount on the first screen.

**What the drawn line costs:** Shuffle loses its word, which round 2 and today both show. That is why frame 6 changes
as well: Shuffle keeps one look whether or not downloads are allowed.

## Downloads in B

- **The film** (5, 5b). Download is the fourth item in the icon row, and **More stays last**, because it is the
  overflow, as on the TV.
  - The item has today's five states:
    - an arrow and *Download*;
    - a clock and *Queued*, with today's status line under the row (*Waiting for Wi-Fi*);
    - a 28 dp ring filling in the accent, with the percent as the word (*42 %*);
    - a green arrow (`#7FE4C0`, as today) and *Downloaded*;
    - an amber triangle and *Retry*, with *The download didn't finish* under the row.
  - Downloaded uses the arrow, not today's check, because the row already uses a check for *In My List*.
  - At 360 dp the four columns share the width at 80 dp each. *Downloaded* and *Tikið niður* both fit.
- **The series.** The icon row stays at three items (*My List · Trailer · More*). The series' downloads live on the
  season line and under each card, as they do today.
- **The line under a card** is today's:
  - the toggle on the left;
  - the 58 dp control flush with the card's right edge;
  - a 48 dp line (today's is 44 dp).

  The control's states are also today's:
  - at rest: a ghost box with the arrow;
  - downloading: the accent at 38 % filling from the left, with *42 %* over it;
  - downloaded: a solid light box with a dark arrow.

  A downloaded still keeps today's 18 dp mark at the bottom left, raised above an *UP NEXT* ribbon.
- **Downloads not allowed:** none of the above is drawn. The toggle is centred under the card, as in round 2.

## Smallest text and target, from the DOM (B frames at 412 and 360)

- **Smallest text: 13 sp.** That covers the age badge, the runtime badge, *UP NEXT*, the season count, the toggle,
  the icon-row words, the episode control's percent and the status line. Nothing is under 13 sp.
- **Smallest drawn targets:**
  - The toggle is 36 dp tall, as in round 2. Its hit area extends to 48 dp.
  - The episode control is 58 × 44 dp, as today. Its hit area extends to the 48 dp line.
  - The season line's buttons are 44 dp circles with a 48 dp hit area.
- Every other target is 48 dp or larger: the icon-row items are 80–96 × 62, the primary is 52, the tabs are 48.
- Nothing leaves the gutter.

## Contrast

- **The dimmest text in every B frame is 4.96 : 1.** That is the primary's dark ink on the accent, and *UP NEXT*, the
  same figure as round 2.
- The episode control's *42 %* is white on the 38 % accent fill. It is not the frame's dimmest.
- The 5b state colours are on `--bg` and were not measured by the DOM pass. Calculated:
  - green `#7FE4C0`: 12.8 : 1;
  - amber `#F0C07A`: 11.7 : 1;
  - the status line in textSecondary `#AEB4CB`: 9.5 : 1.

## Phone CSS for promotion

All of it goes into `mobile/ravilo-phone.css` under the house's names.

**Round 2's list, unchanged:** `.ph-pri`, `.ph-irow`/`.ph-ib`, `.ph-tabs`/`.ph-tab`, `.ph-sline`/`.ph-pill`, the
season sheet `.ph-sheet .ph-row`, `.ph-det`, and `.ph-ep.seen .st`.

**This round adds:**
- **`.ph-ib` shares the width.** It becomes `flex: 1 1 0; max-width: 96px`, so three or four items fit 360 dp.
- **The download item, `.ph-ib.dl`:** `.queued`, `.done` and `.failed` set the colours. `.run .ring` is the 28 dp
  ring with an 8 dp stop square.
- **`.ph-dlst` / `.ph-dlst.bad`:** the status line under the row, at 13 sp (today's is 12.5 sp).
- **`.ph-icb`:** the season line's 44 dp round button with a 48 dp hit area (`::after`).
- **`.ph-line`:** the 320 × 48 line under a card when downloads are on.
- **`.ph-edl`:** today's episode control, restated here because it is a new class name. Variants: `.done` and `.run`.
- **`.ph-dlm`:** the downloaded mark on a still. Variant: `.up`.
- **`.ph-sline2`:** only if the two-line fallback is chosen.

`.td-*` is today's page, drawn for comparison only. It is not for promotion.

## Strings

**There are no new strings.** Every word this round draws is already in `i18n/*.json`, and da and fo are copied from
there:

- `download.action`, `download.queued`, `download.downloaded`, `download.retry`, `download.failed`;
- `download.season`, `download.waiting_wifi`, `download.episode_a11y`;
- `detail.synopsis_more`.

Round 2's FR-16 drafts (`detail.season_n`, `detail.season_watched`, …) are used as round 2 left them.

## Where a frame departs from the spec or from today, and why

1. **The season line is not the lean.** The lean does not fit (530 dp). Download season and Shuffle are icon buttons
   with spoken names, and on a long line the count gives way. See above for the fallback.
2. **Shuffle loses its word everywhere,** including when downloads are not allowed (frame 6). One look for one
   control.
3. **The film's Downloaded glyph is the arrow, not today's check,** because the check already means *In My List* in
   the same row.
4. **The line under a card is 48 dp, not 44.** That is the house floor for the episode control's hit area.
5. **The status line is 13 sp, not 12.5,** which is the phone floor.
6. **In 3b the tab row is stuck,** which needs the tab body to be at least one screen tall under it. Otherwise a short
   Episodes tab cannot scroll far enough to stick, and switching tabs would make the page jump. Round 2's frames 22
   and 23 assumed the same thing without saying it. This is engineering information.
7. **Today's frames are drawn from the Kotlin, not captured.** Things they leave out or approximate:
   - The IMDb vote count is left out.
   - The certificate region is drawn as *DK*.
   - The *▷* and *⋯* of the series row are clipped at the right edge, as on a device.
   - The film's Play width follows `DownloadControlLayout`'s rule (window − 40 − Download − 44 − 20). *Resume · 71 min
     left* did not fit with 36 dp to spare, so today shows *Resume*.

## What only the pictures showed (fixed before this report)

1. The 5b strip's primary label came out white, because the per-fill ink variable lives on `.ph-frame`. It now sits
   on the strip too.
2. Today's film certificate was drawn with the 16's orange. A 12 is tier 2, amber with dark ink.
3. The first Season 14 measurement showed that the drawn line needs a rule for long values. That is where *the count
   gives way* comes from.

## Open, for Bárður

1. **The season line:** one line of icon buttons with the count giving way (drawn), or the second line with the words
   kept (4b). This is the owner's pick if he cares about Shuffle keeping its word.
2. **The film's Downloaded glyph:** the arrow (drawn) or today's check.
3. **The phone amendment** still needs round 2's three items (the shortened hero, the season sheet, *Mark Watched* in
   More). It now also needs the download placement above and the 48 dp line.

## Skipped

- Graphite and daylight.
- Loading and offline.
- The quality sheet and the action sheet a download control opens, which are unchanged from today.
- The Downloads page.
- A season that is fully downloaded. Today's *Download season* chip has no state of its own, and I gave the icon none.
