# Play counts, option A — D4 (the row's meta line) and D5 (the worded desktop cell)

Task: DEB-8543 · drawn, rendered and measured 2026-12-14 · **product design**, so it lands under
`design/incoming/`. A short follow-up to DEB-8515 (`design/incoming/2026-12-14-music-play-counts/`,
`fdd1a8243`), which the owner answered with option A.

Surfaces: the phone's album page (412 dp and 360 dp) and the desktop window at 1280. Aurora and
midnight. The package: `frames-phone.html`, `frames-desktop.html`, `data.js` (**every number in
every picture, once**), `round.css` (fenced: the new rules above, the canvas-only block below),
`measure.mjs` (every number this report states), and **18 PNGs** in `png/`.

**Every PNG was opened one at a time and magnified before this report was written.** Two of the
five findings below are things only the pictures showed, and one of them was a defect in my own
first render.

---

## 1 · What the frames say

**D4 costs the song title nothing, in every language, at both widths.** `measure.mjs` § 1, the
rendered width of each title on the album page, D4 against today:

| | 1 Harbour Static | 2 Rope and Tide | 3 Slow Weather | 4 Quay Lights | 5 Nine Winters | 6 Low Tide Radio |
|---|---:|---:|---:|---:|---:|---:|
| today, 412 dp | 111 | 108 | 105 | 90 | 100 | 115 |
| **D4, 412 dp** | **111** | **108** | **105** | **90** | **100** | **115** |
| today, 360 dp | 111 | 108 | 105 | 90 | 100 | 115 |
| **D4, 360 dp** | **111** | **108** | **105** | **90** | **100** | **115** |

Not one title is cut, and not one moves. Compare that with DEB-8515's F1, which took *Slow Weather*
to 46 px at 360 dp and erased the chipped row's title outright.

**And it costs no height.** `measure.mjs` § 2: every row in every frame measures **54 px**, the
shipped `.mu-tr` minimum, whether it is one line or two. 15 px title + 2 px gap + 12 px meta = 37 px
inside 54.

**The credit gives way and the count never does** (`measure.mjs` § 3):

| frame | row | the meta line | credit | count |
|---|---|---|---|---|
| 412 en | Harbour Static | `feat. Ása & the Gulls · 214 plays` | whole | whole, 58 px |
| 412 en | Slow Weather | `12 plays` | — | whole, 50 px |
| **360 en** | Harbour Static | `feat. Ása & the … · 214 plays` | **ellipsized** | whole |
| **412 da** | Harbour Static | `feat. Ása & the Gu… · 214 afspilninger` | **ellipsized** | whole, 100 px |
| 412 fo | Harbour Static | `feat. Ása & the Gulls · spælt 214 ferðir` | whole | whole, 97 px |

Danish is the string that bites first: it ellipsizes the credit at 412 dp, the wide phone. Faroese
is 3 px shorter than Danish and holds at 412. Under DEB-8515's F1 the same Danish string took the
chipped row down to one character of its **title** — the difference between the two placements is
the whole of D4.

**D5's column, measured** (`measure.mjs` § 4; the sample is `9,999 plays` in the list's language,
as spec FR-5 requires, plus 2 px so a five-digit count is not flush to the cell edge):

| language | sample | column | the title column it costs on Browse ▸ Songs at 1280 |
|---|---|---:|---|
| English | `9,999 plays` | **78 px** | 267 → 221 px |
| Danish | `9.999 afspilninger` | **122 px** | 267 → 203 px |
| Faroese | `spælt 9.999 ferðir` | 120 px | not drawn |

On the album page the column costs the title 681 → 570 px, which is nothing it needs. On Browse ▸
Songs the title column **does** give way, 46 px in English and 64 px in Danish — that is FR-5's own
"the title column gives way", and no title in the frames is cut by it. The empty cells keep the
width in every frame, so the two figures on the album page line up over four blanks.

---

## 2 · The frames

| id | what it is |
|---|---|
| `d4-album-412` | **Frame 1.** The album page under D4. Track 1 joins credit and count; track 3 takes the count alone; track 5 has a credit and no plays, so its line is today's; tracks 2, 4 and 6 are one line. |
| `d4-album-360` | **Frame 2.** The same at 360 dp. The tightest row is track 3 — *Slow Weather*, Remix chip, lyrics mark, 5:12, ⋯, `12 plays` under it. |
| `d5-album-desk-1280` | **Frame 3.** The desktop album page under D5. |
| `d5-songs-desk-1280` | **Frame 4.** Browse ▸ Songs, *Most played*, no header, the word in every cell. Replaces DEB-8515's `*-songs-desk`. |
| `d4-album-da-412` · `d4-album-fo-412` | **Frame 5.** Danish and Faroese, the spec's strings. |
| `today-album-412` · `today-album-360` · `today-album-desk-1280` | Controls with no counts, so § 1's "costs the title nothing" is a diff and not a claim. |
| `d5-songs-desk-da-1280` | The Danish column, so "one width per list, in that list's language" is a picture. |
| `today-songs-desk-1280` · `mockup-album-412` | The two divergences in § 5, drawn. Information for you — not frames to build from. |

Aurora and midnight for the six state frames; the controls and the two divergence frames are drawn
once, in aurora, because they are not skin states.

---

## 3 · How D4 is built, so the Compose port is not a guess

The shipped tracklist **already has a two-line form** — `.t.re-t2` + `.re-tl`, the *from the single
…* row in Singles & B-sides (`ravilo-music.css:428-430`). D4 reuses it rather than minting a second
two-line shape; `round.css` names the rules `.pc-two` / `.pc-tl` only so the round's additions are
greppable. In the port they are the same row.

Four cases, all four visible in frame 1:

| the row has | draws |
|---|---|
| a credit **and** a count | `feat. Ása & the Gulls · 214 plays` — one meta line, the credit ellipsizing |
| a count, no credit | `214 plays` alone, as a new meta line |
| a credit, no count | today's meta line, untouched |
| neither | one line, untouched |

Three details that are not visible in the markup:

- **The meta line is `--ink-soft`, as a whole line.** DEB-8515 measured `--ink-dim` at 4.13 : 1 on
  aurora and 4.33 on midnight — under AA for 12 px text. Lifting only the number inside a dim line
  would make a two-tone line, so the whole line lifts. I sampled the three meta lines in
  `d4-album-412`: all three peak at exactly the same value, so the credit-only line, the joined line
  and the count-only line are one colour. The playing row's **title** keeps its accent; its meta
  line does not.
- **The separator is its own element, not a character inside the count.** It has to disappear with
  the credit and it must not be what the ellipsis eats.
- **The version chip hangs off the title line, not the row.** `.rv-vb`'s `margin-left: auto`
  (`ravilo-music.css:398`) would otherwise drop the chip to the meta line's baseline.

---

## 4 · How D5 is built

A right-aligned cell carrying the word, in its own column, between the version chips and the lyrics
mark. `--pc-col` is set per list from a measurement of `9,999 plays` in that list's language — not a
constant, and not one constant across languages (spec FR-5). An empty cell keeps the width; a `null`
from an old server is an empty cell too.

**The Browse ▸ Songs frame has no header row at all**, which is the change the brief asked for and
is what the product does (`MusicBrowseScreen.kt:562` goes from the page title straight to the rows).
One thing that falls out of it and is worth having: with no `.hd`, the striping starts on row 1.
DEB-8515 filed "the striping starts on row 2" as a shipped condition — it was the header counting as
`:nth-child(1)`, and dropping the header ends it. Compare `d5-songs-desk-1280` with
`today-songs-desk-1280`.

---

## 5 · What broke, and what I saw only in the pictures

**Mine, found and fixed before the final render:**

1. **The sort pill painted as a half-page black triangle.** I carried the pill's markup over from
   DEB-8515 and not its CSS, so the inline chevron `<svg>` had no intrinsic size and filled the page
   head. Nothing but the picture would have caught it — the markup is correct. `round.css` now
   carries DEB-8515's `.pc-sort` block unchanged.

**The round's findings:**

2. **The mockup draws a `feat.` credit inline in the title; the product does not, and has not for
   some time.** `ravilo-music.js:232` `trRow` appends `<small>feat. …</small>` inside `.rv-tt`;
   `MusicCommon.kt:292` passes it as the row's `subtitle`, built by `songCreditLine`
   (`MusicCommon.kt:149`). `mockup-album-412` draws the mockup's version: *Harbour Static* gets
   227 px of the 233 px it wants, and *Nine Winters* 219 px — the credit eats the title, which is
   exactly what D4 exists to stop. **Every other frame in this round draws the product**, because
   these pictures are what the client slice is reviewed against. The mockup under `design/ravilo/`
   is behind the client here; whether it is caught up is yours, and it is not this round's.
3. **The desktop mockup and the desktop client disagree in three more places**, all of which change
   how frames 3 and 4 should be read against a build:
   - the mockup's Browse ▸ Songs has a `.hd` header and separate **Artist** and **Album** columns;
     the client has neither — its title column carries a second line with the artists
     (`MusicCommon.kt:292`). The frames keep the mockup's columns, because the brief asked me to
     drop the header and word the cells, not to redraw the page.
   - the client's desktop row has a **lyrics mark** between the chips and the length
     (`MusicCommon.kt:304`) and a `⋯` button; the mockup has neither. I drew the lyrics mark,
     because D5 places the count *before* it and it has to be seen beside it. The `⋯` is not drawn.
   - the client's lengths are **not** a right-aligned fixed column — `fmtLen` is a bare `Text` after
     a spacer (`MusicCommon.kt:305`), so with the lyrics mark on some rows only, the lengths do not
     line up down the list. The CSS has `.du{text-align:right}` in a 60 px column and the frames
     show lengths that line up. If FR-5's "the figures line up down it" is to be true of the counts,
     the port needs a real fixed-width cell, not a `Text` after a spacer. **One line of work the
     spec does not currently ask for.**
4. **The gap before the ` · ` is up to one character wider than the gap after it, but only while the
   credit is ellipsized.** Visible at 3× in `d4-album-360` and `d4-album-da-412`.
   `text-overflow: ellipsis` truncates at a character boundary inside a box that is already the full
   available width, so the slack sits between the ellipsis and the next element. It is inherent to
   an ellipsized meta line and the Compose row will do the same; recorded rather than worked around.
5. **The playing row's count is semibold while its colour is the quiet one.** `.trk .tr.now` sets
   `font-weight: 600` and the cell sets its own colour, so `214 plays` on row 1 of frames 3 and 4 is
   heavier than the rows under it. The shipped `Length` cell already behaves this way, so the count
   is following its neighbour rather than inventing anything — but it is in the pictures and someone
   will ask.

**Shipped, seen in passing, not this round's:** `--ink-dim` on the desktop striped row (track
number, length) still fails AA in all four skins. DEB-8515 measured it; the spec puts it out of
scope.

**Nothing was dropped from this round's inputs** — the brief carried no `STATUS.md`, nothing under
`specs/research-reports/`, nothing under `scripts/`, and no phase number or task id to be drawn.

---

## 6 · Two things I changed in the stand-ins, both from the brief

- **Track 1 gained the credit `feat. Ása & the Gulls`**, so the joined meta line could be drawn
  (brief, frame 1). The album still totals **226** (214 + 12), so none of DEB-8515's card frames is
  contradicted. **Track 5 (*Nine Winters*) gained a credit and no plays**, which is mine and not the
  brief's: without it nothing in the set shows the fourth case — a credit whose row has no count —
  and that is the row a reviewer will otherwise think is a bug.
- **The Faroese strings are the spec's**, `spælt {n} ferðir` / `spælt 1 ferð`, replacing DEB-8515's
  draft `{n} spæl`. A shipped string beats a design file.

---

## 7 · What is still open, for you

1. **The mockup is behind the client** on the `feat.` credit (§ 5.2) and on three desktop details
   (§ 5.3). Catching `design/ravilo/` up is a piece of work, not a round; I have not touched it.
2. **FR-5 says the figures line up down the column; the client's desktop row cannot do that today**
   (§ 5.3, third bullet). Worth a line in the spec's build step 3 before Sjúrður starts.
3. **The desktop sort pill is still not in the mockup** — DEB-8515's § 4.3, unchanged. It is in the
   client (`MusicBrowseScreen.kt:311`), which the frames follow.

---

## Canvas notes

- `round.css` is fenced: the new rules above, the canvas-only block below, and the canvas block is
  never promoted. It carries the self-hosted `@font-face` set (`design/app/fonts/`), undoes the
  phone CSS's single-screen `html,body{height:100%;overflow:hidden}`, and adds `.phone.w360`
  because the shipped bezel is Pixel 9 412×915 only.
- **`backdrop-filter` is flattened on `.mside` and `.gl`.** It is production CSS on the desktop
  sidebar and the toolbar pills; it breaks the screenshot render. The live window keeps its glass.
- No network reference anywhere in the round: `scripts/render-design.sh` runs with `--network none`
  and every run is green.
- Every SVG `id` is minted from a counter — a document with many frames hides most of them, and
  Chromium will not resolve a paint server defined inside a `display:none` subtree.
- Covers are the **wordmark fallback** throughout: no cover art, no real cover, invented titles only.
