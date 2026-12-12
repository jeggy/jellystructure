# The album header, the album’s Tracks table and a series’ episode row, on a phone

Task: DEB-8292 · drawn, rendered and measured 2026-12-12 · source DEB-8271 § triage, which came from
DEB-8246’s `REPORT.md` § 7 · product design, so it lands under `design/incoming/`.

Six directions over three defects, at 375 and 412 px in both themes, with 1280 px measured element by
element rather than asserted.

The package: `directions.html` (what the pictures mean), `real-markup.html` + `round.css` +
`render.mjs` (what they render from), and 86 PNGs in `png/`.

**Every PNG in this round was opened one at a time and magnified before this report was written.**
Five of the eleven defects in § 6 are things no measurement in `render.mjs` could see, and one of
them is a defect in the SHIPPED page that the measurements said was fine.

---

## 1 · The album header

### What ships

`alHead` (`MusicAlbum.kt:179`) is `.mu-pb`, a 160 px cover beside the text. `music.css:217` stacks
the grid at ≤ 720 px but `music.css:102` keeps the cover at 160 px, so at phone width the cover takes
a row of its own above the artist line, the release line, the action row, the partial-album note and
the library · folder path.

| | | cover | header | banner | tab strip ends | on the first screen |
|---|---|---:|---:|---:|---:|:---|
| **375 × 667** | today | 160 | 507 | 227 | 1038 | **no, by 371 px** |
| | A · thumbnail | 96 | 416 | 227 | 948 | no, by 281 |
| | B · fold | 160 | 402 | 227 | 933 | no, by 266 |
| | **C · both** | 96 | **227** | 227 | **758** | no, by 91 |
| | C′ · C, trigger on the line | 96 | **195** | 227 | **726** | no, by 59 |
| **412 × 915** | today | 160 | 480 | 206 | 976 | **no, by 61 px** |
| | A · thumbnail | 96 | 416 | 206 | 913 | **yes** |
| | B · fold | 160 | 402 | 206 | 898 | **yes** |
| | **C · both** | 96 | 227 | 206 | 723 | **yes** |
| | C′ | 96 | 195 | 206 | 691 | **yes** |

Light and dark measure identically; the table is the dark frames.

### The brief’s question, answered with the arithmetic

**At 412 × 915 all four directions put the tab strip on the first screen with the banner showing.
At 375 × 667 none of them does, and no header treatment can.** The blocks above the strip are:

```
breadcrumb row 46 + pagebar 89 + HEADER + banner 227 + strip 42 + 127 px of margins  ≤  667
```

Everything but HEADER is DEB-8242’s and is not this round’s to move, so the header’s entire budget
at 375 × 667 is **136 px**. The artist line (26) and the action row FR-5 requires (≈ 90) are 116 px
of that before anything else is drawn. C spends 227 and C′ 195.

**With no banner showing, C ends the strip at y 517 and C′ at 485** — both on the first screen, with
the first track rows visible under the strip (`album-headc-375-nobanner-*.png`). Today, with no
banner, it is still 130 px short. So the header treatment is worth having at 375 px even though it
does not reach: it takes the page from 371 px short to 91.

**The 59–91 px that remains is the drift banner, at 227 px of a 667 px screen.** That is a question
for Bárður and `an-admin-title-page-on-a-phone-uses-the-whole-width.md`, not something to take out of
the header under cover. It is in § 7.

### Why these four, and what each costs

- **A — a thumbnail beside the text.** 96 px, which is what DEB-8242 FR-2 did to the film’s poster
  (`detail.css:845`, a 150 px cap). 96 rather than 150 because an album cover is 1:1 and sits in the
  header rather than in a card: 150 px would cost 54 px of header height for nothing, and 96 px still
  leaves a 229 px text column at 375, which is what the action row’s match chip needs.
  **No markup change at all** — three CSS rules.
- **B — a details fold.** The release line keeps its first line and the rest of it, the
  official-album lines, the partial-album note and the folder path go behind one *Details*
  disclosure, closed. The release line is CLIPPED rather than hidden because it is the line that says
  what the album is; with it hidden the header is an artist name and two buttons.
- **C — both, plus the match chip’s second line.** `release: DK · 2016 · Saltmarsh Records · CD` is
  the only part of the action row that is a fact rather than a control, and it repeats what the
  release line above it says. At 375 px it is what turns the action row from one line into three.
- **C′ — C with the disclosure on the release line.** Drawn because C was short of the budget and
  this is the only place left to take a row out of the header. It saves 32 px, not the 54 px the
  button costs, because the line then has to be a 44 px target itself. **It does not reach 667
  either**, which is the finding: the header is not where the remaining distance is.

### The recommendation

**C.** It is the only direction that reaches 412 px with room to spare and gets 375 px within 91 px
of the fold, and its disclosure is a labelled button rather than a line a reader has to discover is a
control. C′ is there to be picked if the owner would rather have the 32 px than the label.

**Album-only, or does it carry?** `.mu-pb` is also the **artist** page’s header (`.mu-circ`) and the
**audiobook** page’s.
- **A carries to both as drawn.** The rule is on `.mu-pb .mu-cov, .mu-pb .mu-circ` and both pages
  gain the same thumbnail. An artist circle at 96 px is a 96 px circle; nothing else about it depends
  on 160.
- **B and C do not.** The fold’s contents are `alHead`’s own blocks; the artist and audiobook headers
  have different ones. The *mechanism* (`.mu-fold` + `.mu-foldb`) is page-agnostic and would be
  reused, the **choice of what goes inside is a drawing per page** and is not in this round.

## 2 · The album’s Tracks table

### What ships, measured

At 375 px `.mu-scroll` is 339 px wide and holds 762 px of table. The nine cells of an ordinary row:

| | cell | width | right edge | |
|---:|---|---:|---:|---|
| 1 | `#` | 38 | 38 | |
| 2 | Title | 101 | 139 | |
| 3 | Length | 70 | 209 | |
| 4 | Format | 125 | 334 | |
| 5 | Recording | 167 | 501 | **past the edge** |
| 6 | Lyrics | 91 | 592 | **past the edge** |
| 7 | Gain | 69 | 661 | **past the edge** |
| 8 | *(play)* | 59 | 720 | **past the edge** |
| 9 | *(Files glyph)* | 42 | 762 | **past the edge** |

**423 px of table past the right edge at 375 px, 386 px at 412 px.** The document itself never
scrolls — 375 stays 375 — which is exactly why this is invisible: the page is fine and the box inside
it is not.

### The two directions

| | hidden at 375 | table height 375 / 412 | markup change |
|---|---:|---:|---|
| today | 423 px | 1185 / 1185 | — |
| **A · a hint** | 423 px | 1185 / 1185 | none; two classes the Kotlin sets |
| **B · a row per track** | **0** | 1283 / **1075** | **none at all** |

- **A** pins `#` and *Title* and fades the right edge while there is more. The fade is the same edge
  rule DEB-8242 FR-4 gave `.tabs2` and needs the same two Kotlin-set classes for the same reason:
  CSS cannot ask “is there more to the right”. `more-l` is deliberately NOT used — a left mask would
  fade the two pinned columns, which are the one thing that must stay readable.
- **B** is DEB-8273’s Live TV shape: the table stops being a table, each `<tr>` is a two-line flex
  row, the cells stay in their shipped DOM order and are placed. **It changes no markup**, so there
  is no second renderer and no phone branch in the Kotlin.

**Does A generalise to the other `.mu-scroll` tables?** The brief asks, and the answer is split:
**the fade does, the pinning does not.** The fade is a property of the box and one rule on
`.mu-scroll` gives all eight tables the hint. The pinning is a property of `.mu-tbl`’s own first two
columns — `.mu-tbl`’s first is a 34 px `.n`, `.ft-grid`’s is a 210 px filename — so a shared `left:`
offset would be wrong for the other seven.

### The recommendation

**B.** It is the only one of the two that actually shows *Recording*, *Lyrics*, *Gain*, the play
control and the Files glyph on a phone, it costs 98 px over the whole eleven-track table at 375 px
and **saves 110 px at 412 px**, and it changes no Kotlin. A’s standing cost is the reason it is
second: a pinned cell paints over the row beneath it, so four row states (`tr:hover`, `tr.off`,
`tr.gap`, `tr.vr-on`) have to be restated for the two pinned columns and kept in step with the four
rules they copy for as long as the table exists. **A is also nearly invisible**: with the first two
columns pinned, the frame at 375 px looks like today’s until you swipe — the 28 px fade is the only
cue, and at 375 px it lands mid-column.

### ⚠ A defect in neither direction

`MusicAlbum.kt:430` emits **eight `<th>` for nine body cells**. The eighth, blank, one lands over the
play control and the Files glyph column has no header at all. Visible in the 1280 px frames. One
cell to fix; it is in the build brief in `round.css` and it is not a direction to pick.

## 3 · A series’ episode row

### ⚠ The previous round drew the wrong row, and this one measured the right one first

`.ep`, `.ep-row`, `.ep-meta`, `.ep-thumb`, `.ep-body` and `.ep-flags` are `detail.css`’s vocabulary
for the `design/app/series-*.html` **mockups**; the live Kotlin uses none of them. The shipped row is
`.ep-toggle-row` (`MediaDetail.kt:1861`) and every part of it carries an inline `style=`. This
harness draws it character for character.

### What it does at phone width

| episode | parts + gaps | box | parts cut off by the card | row height |
|---|---:|---:|---:|---:|
| S03E10 | 471 | 313 | **3** | 108 |
| S03E09 | 476 | 313 | **3** | 95 |
| S03E08 *(48-char title)* | 617 | 313 | **5** | 139 |
| S03E07 *(two badges)* | 692 | 313 | **4** | 77 |

At 412 px it is 2, 2, 5 and 4 parts cut. **The brief’s hypothesis is right**: the fixed parts add up
to more than the card, and the card’s `overflow: hidden` cuts the right end — the language chip, the
track chips, the badges and the `›`.

**And the symptom the previous round reported belongs to a different element.** The row’s only part
with no `flex: none` and no `min-width` is *added {date}*, so it is the one that shrinks: 90 px to
42 px, which sets *added · 21 · Nov · 2026* one word per line and takes the row from 77 px tall on a
desktop to 108 on a phone. The title is `flex: none` with a 240 px cap and keeps every pixel it asks
for — which is part of why nothing is left for the chips. On S03E08 the title takes its full 240 px
and the row draws **nothing but the still, the code and the title**: no date, no language, no chips,
no badges, no chevron (`episode-eptoday-375-closed-*.png`).

### The direction

Two lines, as the brief suggests: the still, the code, the title and the `›` on line 1; *added*, the
language chip, the track chips and the badges on line 2. One element is added — `.ep-line2` — and it
is `display: contents` above 640 px, so above the phone tier the row is the same seven flex items it
is today.

**Nothing is cut, on any of the four rows, at either width.** Row heights: 153 / 121 / 153 / 152 at
375 px (today 108 / 95 / 139 / 77, with 3–5 parts missing from each) and 121 / 121 / 153 / 127 at
412. At 1280 px every card is **pixel-identical to today** — 77 / 58 / 139 / 77.

### The open state, drawn — and the one defect in it

The brief asks for the open body, and measuring said it was fine: the file row’s filename takes a
line of its own (`wf.css:246` wraps every `.row` at this width) and reports
`scrollWidth = clientWidth = 313 px`, so nothing overflows by any number this round could read.

**The picture says otherwise.** At 375 px the shipped name reads
`…Winter.Mooring.1080p` / `DL.DDP5.1.H.264-standin.mkv` — **the segment `WEB-` is not drawn at all.**
The line broke after `1080p.`, the next segment was wider than the box, and the card’s
`overflow: hidden` cut it; an overflowing *inline* box does not grow its block’s `scrollWidth`, which
is why the measurement was blind to it. At 412 px it happens to fit. The filename of the file you are
looking at is the one string on that panel that has to be exact. `overflow-wrap: anywhere` on
`.ep-fn` fixes it, and the direction’s frames show the whole name at both widths.

## 4 · 1280 px — the frames that prove desktop did not move (FR-6)

Measured the way DEB-8246 measured it: `#page-content`, element by element, only elements that
actually render, the two lists asserted to be the same shape before a single width is compared.
Direction B’s `.mu-fold` and the episode row’s `.ep-line2` are `display: contents`, so they generate
no box and appear in neither list — which is what keeps the two pages comparable at all.

| page | elements changing width | document | page height |
|---|---|---|---|
| album (header C + table B) | **0 of 324** | 1280 → 1280 | 1464 → 1464 |
| series’ episodes tab (row A) | **0 of 125** | 1280 → 1280 | 800 → 800 |

Not one element, not one pixel, on either page. The episode cards are identical card for card as
well (§ 3).

`document.documentElement.scrollWidth` is 375 on every 375 px frame and 412 on every 412 px frame,
all 86, today included (FR-7).

## 5 · The CSS, and every inline `style=` that blocks it

`round.css` is the whole proposal, written as the promotion it would be, with a `SHIP AS` line on
every block and the build brief at the end. Two things in it are load-bearing and easy to lose:

1. **`music.css:217` already carries a `@media (max-width: 720px)` rule for `.mu-pb`.** A media query
   adds no specificity, so section 1’s rules win only because they come LATER in the file. They are
   written to go at the end of `music.css`. This is DEB-8285’s lesson from the other side.
2. **Section 3 does nothing until the Kotlin’s inline styles are gone.** The build brief lists
   sixteen rows of them. Two notes in it that a build would otherwise get wrong:
   - `MediaDetail.kt:1874`’s `display:none` STAYS inline — the toggle at `:2693` reads and writes
     `body.style.display`, so a class that owned `display` would be fought on the first click.
   - `MediaDetail.kt:1999` (`buildMultiEpisodeRow`) carries the same inline row and is **not** in
     this round. It keeps its inline styles; a half-converted `.ep-toggle-row` would take the phone
     rules with none of the classes.

Sections 1A, 2A and 2B need **no markup change whatsoever**.

## 6 · Eleven defects the pictures caught — ten in this round’s own drawing, one in the shipped page

None is visible in markup and no fence can see any of them. Each is fixed, and `round.css` carries
the reason beside the rule.

1. **The shipped open body loses `WEB-` from the filename at 375 px** (§ 3). The one defect here that
   is not mine: the measurement said `scrollWidth = clientWidth` and the picture said a segment was
   missing.
2. **The episode title broke its own line.** With `flex: 1 1 auto` the title’s basis is its text
   width, so a long one is wider than line 1 has left and flex breaks the line *before* it: S03E08
   drew the still and the code on line 1, the title alone on line 2 and the `›` alone on line 3,
   227 px tall with a blank band in the middle. `flex-basis: 0` fixes it; nothing else does.
3. **Direction C clipped its release line mid-phrase.** `flex-wrap: nowrap` stops the LINE wrapping
   and does nothing about the spans on it, which shrank and wrapped their own text: the clipped line
   read *2016 · 13 · 48* with *11 of* and *min* clipped out of the middle of their own phrases.
   `flex: none` + `white-space: nowrap` on the children.
4. **C′’s caret was a white tile.** It carries a surface so the text can run under it, and `--fill`
   is `#ffffff` against a `#eef0f6` page in the light theme. It carries `--bg` and fades into it.
5. **C′’s mask ate its own caret.** A `mask-image` applies to an element AND its descendants, and the
   caret sits exactly where the fade is, so it was faded to nothing — and no `z-index` escapes a
   mask. The mask goes; the caret is the better cue anyway.
6. **Direction A drew a pale slab down the left of the table.** `.mu-tbl` sits on the page, not in a
   card, so pinned cells filled with `--fill` read as two columns of a different colour in both
   themes. They carry `--bg`.
7. **Direction A cut the gap row’s stripe off after 34 px.** `tr.gap`’s *not in library · 2 tracks*
   cell IS the second cell, so it was pinned and filled too. Gap and divider rows are excluded.
8. **Direction A’s `--warn-soft` row started at the third column.** The pinning selector carries two
   `:not()`s, which makes it more specific than a plain `tr.off > td:nth-child(1)`, so the row state
   lost and row 4 read as two different rows. The `:not()` chain is repeated — and that it has to be
   is this direction’s cost, stated twice over.
9. **Direction B lost the gap row’s stripe entirely.** The stripe is on the CELL and B nulls the cell
   backgrounds, so *6–7 · not in library* drew as two words of dim italic on the page. The stripe
   moves to the row, same angle, same period, same tokens.
10. **Direction B spent a whole third line on one tick.** Left at the end of line 2 the Files glyph
    did not fit beside the gain, so every ordinary row took a third line for a 22 px box. It ends
    line 1 beside the play control — which is its neighbour in the shipped DOM anyway — and at 412 px
    that alone takes the table from 1210 px to 1075.
11. **…and then the glyph fell to the start of line 2 at 375 px.** With the title at `flex-basis: 60%`
    line 1 wanted 369 px of a 339 px row, so the glyph wrapped and read as a stray tick in front of
    the format. 50 % is the largest basis that keeps all five of line 1’s cells on line 1 at both
    phone widths.

## 7 · Seen at phone width, not fixed here

- **The album at 375 × 667 with a banner showing is not reachable from the header** (§ 1). 59–91 px
  would have to come from the drift banner, which is DEB-8242’s. **This is the round’s one open
  question.**
- **The Tracks table has eight `<th>` for nine body cells** (§ 2). Not a direction; a one-cell fix.
- **The disc header row wears the “not in library” stripe.** `alTracks` (`MusicAlbum.kt:416`) gives
  the disc header `class="gap"`, so it inherits the 135° stripe that means a hole in the album. True
  today at every width, and both directions reproduce it rather than quietly changing it
  (`tracks-tblb-375-discs-*.png`).
- **The shipped episode row is already under pressure at 1280 px**, in the Seasons & episodes tab
  where the 220 px rail leaves a 720 px card: *added 7 Nov 2026* is two lines and *added 31 Oct 2026*
  is three, on the desktop page. Nothing is cut there, so it is not a defect — but it is the same
  squeeze, 500 px earlier than the phone tier, and it is where a fifth track chip would start cutting.
- **The selection bar wraps to two lines at 375 px.** `.mu-selbar`’s *✕ clear* takes a line of its
  own. Shipped behaviour, unchanged by either direction.
- **`no direct play` unbalances direction B’s line 1.** On an MP3 row the play cell is a 59 px phrase
  rather than a 28 px button, so it wraps and the Files glyph follows it into line 2. Legible, and
  the only row shape in B that is not symmetrical.

## 8 · Frames

86 PNGs in `png/`, 2× on the phone frames and 1× at 1280, named
`<page>-<direction>-<width>-<state>-<theme>.png` as the brief asks, so the owner’s card can be built
from the names alone.

- `<page>` — `album` (the header), `tracks` (the Tracks table), `episode` (the episode row).
- `<direction>` — `headtoday` / `heada` / `headb` / `headc` / `headc2`; `tbltoday` / `tbla` / `tblb`;
  `eptoday` / `epa`.
- `<state>` — `first` (viewport-clipped, the first screen), `full` (the whole page), `fold` (the
  *Details* disclosure open), `nobanner` (the same first screen with no banner showing), `panel` (the
  Tracks panel alone), `sel` (a song selected — `.mu-selbar` and `.vr-selecting`), `discs` (the disc
  header rows instead of the gap row), `closed` / `open` (the four episode cards, and the fourth one
  open), `row` (one episode card, magnified).

Three things about the frames a reader should know rather than wonder about:

- **The `panel`, `sel`, `discs`, `closed`, `open` and `row` frames are ELEMENT shots**, because the
  subjects are 78 px and 108 px tall inside a 2 600 px page and a thumbnail strip of full-page frames
  is exactly how a round ships a defect nobody saw. The phone topbar is `position: fixed` and painted
  over them, so it is hidden for element shots only.
- **`.mu-selbar` is `position: sticky`**, so in the `sel` element shots it is painted once, at its
  sticky position, which lands it over the third row with a blank band where it sits in the flow. It
  does not do that in a browser.
- **No frame made an off-host request**, and no frame’s document is wider than its viewport.

## 9 · What this round did not carry

- `real-markup.html` omits the album’s *Singles & B-sides* block and its flag cards, and on the
  series page everything above the Seasons & episodes tab that DEB-8246 already measured, so the
  `full` frames are shorter than the live page. None of them is a `.mu-pb`, a `.mu-tbl` or an
  `.ep-toggle-row`.
- The stand-in album is the brief’s: *Harbour Lights at Dusk* by *The Saltmarsh Choir*, 11 songs held
  of a 13-track release (so tracks 6–7 draw a gap row and the header carries the partial-album note),
  one re-encoding track. **The official-album and *held:* lines are drawn only under `?official=1`**
  and are not in any frame: `alHead` emits them only for an album with a chosen official tracklist
  (FR-305-12) and the brief’s album has none. With them on, today’s header is 585 px rather than 507
  and the tab strip ends at y 1116 — the heavier album is 78 px worse and no direction changes rank.
- The lyrics glyph is a `♪` where the shipped row has `MU_LYR`’s inline SVG, and the Files glyph is
  the shipped `.ft-g` markup with a stand-in verdict. Neither changes a width in this report.
- The episode still is a `data:` SVG, not the live `<img src="$TMDB_IMG_LG…">`: the render has no
  network. The element and its two shipped declarations are the real ones.
- `tests/` was not run and no Kotlin was touched. The build brief in `round.css` is what a build
  would follow.

Nothing named in `design/PROCESS.md`’s never-landed list turned up in this round’s inputs.
