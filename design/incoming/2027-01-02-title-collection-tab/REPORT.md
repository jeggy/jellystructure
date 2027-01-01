# A title in a collection: the Collection tab

Product design. The owner's four questions about the tab on a film's and a series' page, each drawn
two ways, with a recommendation. Also drawn: every surface the brief names (TV in aurora and noir,
the Samsung app, the phone in aurora and daylight, the computer), plus two findings that only the
pictures showed.

31 PNGs in `png/`, all prefixed `title-collection-`. Every name, year, mark and count in them comes
from `cx-data.js`, and the stand-ins are the brief's, exactly. The posters are generated (a sky, a
sea, one lamp). TV and Samsung frames are 1920 × 1080 stage px; phone frames are 412 dp and computer
frames 1440 px, both rendered at 2×. The Extras round's `xt-data.js`, `xt-kit.js` and `xt-round.css`
are **copied here unchanged**, so this round keeps rendering after that round is pruned. This
round's own files are `cx-*`.

## The recommendations

| Question | Recommended | The other option |
|---|---|---|
| 1 · Where the tab stands | **A, directly after Details** | B, just before More Like This |
| 2 · The opened title | **A, in its place, with *This title* under its name** | B, left out |
| 3 · The heading | **A, the name alone** | B, the name and a count |
| 4 · Two collections | one section per collection, smallest first, and a heading travels with its row (drawn once; nothing to pick) | — |

### 1 · Where the tab stands: A, after Details

`tv-q1-a-film-opened`, `tv-q1-a-series-tab` against `tv-q1-b-film-opened`, `tv-q1-b-series-tab`.
The phone: `phone-aurora-q3-a-one-collection` (A) against `phone-aurora-q1-b-one-collection` (B).

- **A gives:** a film opens on Details, so the collection is one Right away. It is also the nearest
  thing to *what to watch next*, so it should come before bonus material and people.
- **A costs:** More Like This and the collection are not side by side, although both are grids of
  posters.
- **B gives:** the two grids of titles sit together.
- **B costs:** three Rights on a film and four on a series. On the phone, *Collection* is the last
  word in view and *More Like This* is pushed off the edge (`phone-aurora-q1-b-one-collection`).
  Side by side, the two grids also read as two versions of the same list, when one of them is
  hand-made and the other is worked out from genre.

### 2 · The opened title: A, in its place, with a word

`tv-q2-a-next-to-it`, `tv-noir-02-next-to-it`, the phone in every `q3-a` / `q4` frame, against
`tv-q2-b-left-out` and `phone-aurora-q2-b-left-out`. The mark itself is chosen on
`tv-q2-marks-sheet` (and `tv-noir-q2-marks-sheet`), which draws the opened title four ways, between
a watched member and a focused one:

| Mark | Verdict |
|---|---|
| **A1 · *This title* under the name** (chosen) | It says what it is. Nothing on the poster changes, so it cannot collide with NEW, the episode badge, the ✓ or the bar. It is 22 px uppercase in the page's ink: not the soft title colour, not the focus colour, not the watched green. It costs one line under one tile |
| A2 · a plate on the poster | It reads, but the poster's top corners are already taken: NEW and the episode badge sit top-left and the ✓ top-right (R249). This would be a fourth badge on a shared corner |
| A3 · the poster dimmed | It reads as *watched*. The shipped tile already dims a watched poster by 38 % (R142), and the sheet puts the two side by side |
| A4 · an outline | It reads as *focus*. Next to the focused tile, a D-pad user sees two targets |

- **A gives:** the trilogy reads as a trilogy (*1 ✓, 2 ← you are here, 3*). The viewer sees where
  this film stands in the order, which a collection exists to show.
- **B gives:** every tile on the tab opens something new.
- **B costs:** a trilogy is drawn as two posters. A heading with a count (3 B) would then say
  *3 titles* over two tiles. And *Rainy Sunday Films* loses the one title the viewer knows is in it.

FR-3 says OK on the opened title takes focus back to the primary button. That has nothing to draw,
and it holds under A.

### 3 · The heading: A, the name alone

`tv-q3-a-first-tile` against `tv-q3-b-first-tile`; `tv-q4-02-second-section` against
`tv-q4-03-second-section-count`; `phone-aurora-q3-a-one-collection` against `phone-aurora-q3-b-count`.

- **A gives:** the one fact the tab's word leaves out, which collection this is. Every member is
  already on screen, or one row away.
- **B costs:**
  - FR-2 caps a collection at 100 members and marks nothing beyond that, so a count would read *100
    titles* over a collection that has more.
  - Under 2 B, the count and the tiles disagree by one.
  - The count is 28 px in `textSecondary` at 9.48 : 1. It is legible, but it is one more line for
    the eye to read past on its way down to the posters.

### 4 · Two collections on one page

`tv-q4-01-tab` shows the *Collections* tab in focus: *Harbour Lights Trilogy* (3) first, then
*Rainy Sunday Films* (8), each under its heading. In `tv-q4-02-second-section` focus has entered the
second section on *Paper Boats*, and the window has scrolled so that *Rainy Sunday Films* sits at
its top. That is the Extras round's rule, *a heading travels with its row*.

- The phone: `phone-aurora-q4-two-second-heading` and `phone-daylight-q4-two-second-heading`, with
  the tab row stuck at the top and the second heading right under it.
- The computer: `desk-02-two-collections`.
- *Harbour Lights: Undertow* is in both collections, so it carries *This title* in both, each in its
  release-order place.

## Frames

| PNG | What it shows |
|---|---|
| `tv-q1-a-film-opened`, `tv-q1-b-film-opened` | The film's page as it opens: Play in focus, Details open, the Collection tab in the row, A and B. Details' own content is drawn as tagged blocks because it is not this round's |
| `tv-q1-a-series-tab`, `tv-q1-b-series-tab` | *Saltwind*, folded, with the Collection tab in focus and *Saltwind and Friends* under it (a series and a film side by side, *Saltwind* marked) |
| `tv-q2-a-next-to-it`, `tv-q2-b-left-out` | Focus on *Landfall*, next to the opened film, kept and left out |
| `tv-q2-marks-sheet`, `tv-noir-q2-marks-sheet` | The four marks, A1 to A4 |
| `tv-q3-a-first-tile`, `tv-q3-b-first-tile` | Collection open, focus on the first tile (the watched *Harbour Lights*, shown at full brightness in focus), without and with the count |
| `tv-q4-01-tab`, `tv-q4-02-second-section`, `tv-q4-03-second-section-count` | Two collections |
| `tv-long-01-third-row` | The 14-member *Rainy Sunday Films*, focus on the third row (*The Last Ferry Home*). The window has scrolled only as far as that row needs, 24 px clear of the foot |
| `tv-da-01-tab-row` | Danish: *Detaljer · **Samlinger** · Ekstramateriale · Medvirkende · Mere som dette*, the tab in focus, *DENNE TITEL* under the opened film |
| `tv-noir-01-first-tile`, `tv-noir-02-next-to-it` | Noir: an amber line, an amber bar, the 6 dp radius |
| `tv-names-b-two-lines` | Finding 1, drawn: the title on two lines |
| `samsung-01-one-collection`, `samsung-02-next-to-it` | The Samsung app in its own CSS: each row a box of inline-blocks with margins (no grid, no `gap`), the heading a block, and the whole tile growing 1.1 with its ring on an `::after`, as `screen.css` does |
| `phone-{aurora,daylight}-q3-a-one-collection` | The phone, one collection, at the top of the page |
| `phone-{aurora,daylight}-q4-two-second-heading` | Scrolled to the second heading |
| `phone-aurora-q2-b-left-out`, `-q3-b-count`, `-q1-b-one-collection` | The other options on the phone |
| `phone-aurora-names-b-two-lines` | Finding 1 on the phone |
| `phone-aurora-series-one-collection` | *Saltwind*'s page on the phone |
| `desk-01-pointer-on-tile` | 1440: the pointer on *Landfall* (see finding 4) |
| `desk-02-two-collections` | 1440: two collections, eight across in this column |

**Stand-in choices the brief left open:**
- The long case opens *Paper Boats*, which is only in *Rainy Sunday Films*, so the fourteen members
  are one section and the third row is a plain scroll.
- *Harbour Lights: Undertow* is given extras so that its tab row carries *Extras*. They are not
  drawn.

## What I saw only in the PNGs

1. **The one-line title cuts exactly the words that differ.** FR-24's tile cuts a title with an
   ellipsis. Members of one collection often share their first words, so the trilogy reads *Harbour
   Lights*, *Harbour Lights: U…*, *Harbour Lights: L…* on the TV, the phone and the computer. More
   Like This rarely shows this, because its titles are unrelated. **Recommendation:** on this tab,
   the title takes two lines (`tv-names-b-two-lines`, `phone-aurora-names-b-two-lines`). It costs 34
   stage px per row on the TV, and the 14-member case still scrolls by rows. This changes the tile
   the spec says to reuse, so it is Bárður's and the owner's call. All the option frames keep the
   shipped single line.
2. **A focused poster covers the top of its own title.** Under FR-7 the poster grows 1.10 about its
   vertical centre (`FocusPicture.kt`, `TransformOrigin(x, 0.5f)`), which is 19 px past its foot,
   and the title is 12 px under it. So the line clips the title's top in every focused TV frame (for
   example `tv-q2-a-next-to-it`). It is drawn as the code would draw it, not hidden. It would happen
   on More Like This too, once that grid takes FR-7's look (3). Cast & Crew does not show it: its
   name has 16 px of clearance. Possible fixes are to grow from the poster's foot, or to put the
   title 20 px under the poster. Neither is drawn, because the brief says *draw nothing new about
   focus*.
3. **The shipped More Like This grid on the TV still paints the white face.** `RelatedGrid` uses
   `GridFace` with `drawsFace = true`: a `colors.text` card that grows 1.04, with the title in the
   page's dark ink. That is FR-1's old look, which FR-7 (a poster is a picture) and FR-13 (no white
   face) have both replaced. Cast & Crew was brought to FR-7 in DEB-11543; More Like This was not.
   I drew FR-7, the rule in force. A Collection tab built by reusing `RelatedGrid` would inherit the
   white face.
4. **The computer has no hover look on a poster.** `Tile` uses `dpadFocusable` without
   `moveFocusOnHover`. The pointer turns into the hand, and nothing on the tile changes. So
   `desk-01` draws exactly that, and I did not invent a hover. The Extras round's card lift belongs
   to the extras card only.
5. **A series with two seasons names its first tab *Season 2 ▾*** (tabs spec FR-27), not *Episodes*
   as the brief's list has it. The TV frames draw the shipped word. The phone keeps *Episodes*
   (FR-27 is every layout but the phone).
6. **The Samsung app has no Extras tab yet** (DEB-11501's Samsung piece). Its frames draw the target
   order, with Extras in it.
7. **Samsung grows the whole tile, title included** (`.home-tile.focused { transform: scale(1.1) }`),
   where Compose grows the poster alone. That is how both ship today. It also means the Samsung
   frames do not show finding 2.

Fixed before reporting: the marks sheet was clipped at 1080 px by the TV frame's fixed height, and a
bad edit to the kit had dropped the TV frame's opening tag. Both were caught in the first render.

## Contrast (measured from the DOM by `measure.mjs`)

| Skin | Pair | Ratio |
|---|---|---|
| aurora | the collection heading (`text` on the page) | 17.81 |
| aurora | *THIS TITLE* (`text`, 22 px Bold) | 17.81 |
| aurora | a resting tile's title (`textSecondary`, 26 px) | 9.48 |
| aurora | the count (3 B, `textSecondary`, 28 px) | 9.48 |
| aurora | a resting tab / the focused tab's label (`#0a0c13` on `#8e82ff`) | 9.48 / 6.31 |
| noir | heading · *THIS TITLE* · a tile's title · a resting tab | 18.09 · 18.09 · 10.96 · 10.96 |
| Samsung (aurora literals) | heading | 17.81 |
| phone aurora | heading · *THIS TITLE* · a tile's title · the count · a resting tab | 17.81 · 17.81 · 9.48 · 9.48 · 9.48 |
| phone daylight | heading · *THIS TITLE* · a tile's title · a resting tab | 17.30 · 17.30 · 7.85 · 7.85 |
| computer | heading · a tile's title · *THIS TITLE* (`ink-soft`) · a resting tab | 17.81 · 17.81 · 9.48 · 9.48 |

The focus line against a poster is FR-7's, measured on 2026-12-28 with the `ringDeep` amendment. I
did not re-measure it. The ✓ and the bar are the shipped tile's.

## Sizes (from the DOM)

- **TV:** the smallest text is *THIS TITLE* at 22 px, which is FR-12's floor. The smallest target is
  a tab, 70 px tall.
- **Phone:** the smallest text is 13 sp (the titles and *THIS TITLE*). The smallest target is the
  tab row, 48 dp. A poster tile is 116 × 198 dp or more.
- **Computer:** the smallest text is *THIS TITLE* at 12 px, and a tile's title is 13 px (Tile's desk
  size). The smallest button is 44 px.

## Motion, and its reduced variant

There is no new motion. The tab's move is FR-25's. The window glides to a row or a section heading
(the existing tab window), and that becomes a cut under reduced motion. Focus is FR-7's 150 ms,
which jumps to its end under reduced motion.

## Names and reading order (screen readers)

- **A tile** speaks as a More Like This tile does. The opened title adds the state word: *"Harbour
  Lights: Undertow, This title, 40 percent watched"*. A watched member adds *"Watched"*.
- **A heading** is a heading (level 3): *"Harbour Lights Trilogy"*. Under 3 B it reads *"Harbour
  Lights Trilogy, 3 titles"* (`detail.collection_count_a11y`).
- **The tab** speaks its word and *selected* (tabs spec FR-17).
- **Reading order:** the tab, then each heading followed by its tiles, left to right and row by row.

## Words (new keys; en · da · fo; da and fo are drafts)

| Key | en | da | fo |
|---|---|---|---|
| `detail.collection` | Collection | Samling | Savn |
| `detail.collections` | Collections | Samlinger | Søvn |
| `detail.collection_this_title` | This title | Denne titel | Hetta heitið |
| `detail.collection_count` (3 B only) | {n} titles | {n} titler | {n} heiti |
| `detail.collection_count_a11y` (3 B only) | {name}, {n} titles | {name}, {n} titler | {name}, {n} heiti |

The first two are the spec's. *Denne titel*, *Hetta heitið* and *heiti* are mine and need a native
reader. Reused as shipped: `detail.details` (da *Detaljer*, fo *Smálutir*, both drafts in
`i18n/*.json`), `detail.cast`, `section.related`, `detail.season_n`, `action.play`,
`action.watched`. Extras is the Extras round's `xt.tab` (da *Ekstramateriale*).

## States: drawn and skipped

| State | Drawn? |
|---|---|
| One collection, two collections, a long one (14), a series' page | Drawn |
| Watched, started, and the opened title among the members | Drawn |
| 10-foot focus on the tab, a first tile, a tile next to the opened one, a third row, a second section | Drawn |
| Danish | The TV tab row, and *DENNE TITEL* |
| Longest string | *Ekstramateriale* in the Danish row. Long titles: finding 1 |
| Empty | Not drawn, on purpose: with no collection left the tab is not drawn (FR-1) |
| Loading, error, offline | Skipped: the collections arrive with the detail (FR-2), so they load and fail with the page |
| Chromecast | Not drawn (no title page) |

## Canvas concessions

- The linked stylesheets set `html`/`body` to 100 % height with overflow hidden; the canvas undoes
  that (in `xt-round.css`).
- Daylight's phone hero: the round gives the logo the page's ink and fades the picture to the light
  page. The hero is not this round's.
- The yellow tag on Details is canvas furniture.

## Open questions for Bárður

1. **Finding 1:** should the title take two lines on this tab, or in every poster grid?
2. **Finding 2:** the focused poster covers the top of its own title under FR-7. Is the fix to grow
   from the foot, or to add space under the poster? This is also More Like This's problem, once
   finding 3 is fixed.
3. **Finding 3:** More Like This on the TV still paints the white face. That is a restore of FR-7,
   and it is for whoever owns that grid.
4. **The three new da/fo drafts** need a native reader.

Nothing in the inputs was a `STATUS.md`, a `specs/research-reports/` file, a `scripts/` file or a
`CLAUDE.md`. No phase number and no task id appear in any drawing or file name.
