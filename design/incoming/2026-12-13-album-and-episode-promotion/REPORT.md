# The promotion rig — the album header, the album's Tracks table and a series' episode row

What this directory is: the DEB-8292 round's own harness, re-pointed at the **promoted production
CSS** and carrying the **scope classes** the spec added. There is no `round.css` here. If a frame
below looks like the round's, it is `design/app/music.css` and `design/app/detail.css` doing it.

`?promoted=0` withholds every scope class and FR-9's ninth `<th>`; `?promoted=1` puts them in. The
CSS is identical in both states, which is what makes the control frames evidence: a rule that needs
its scope class cannot reach a page that does not carry one.

## What was promoted

| Spec | Into | Scope |
|---|---|---|
| FR-7 · header **C** (thumbnail + *Details* fold + the match chip's second line) | end of `music.css` | `.mu-pb.al-pb`; `.mu-fold` / `.mu-foldb` / `.mu-foldx` bare, as drawn |
| FR-8 · Tracks **B**, a row per track | end of `music.css` | `.mu-tbl.al-trk`, `.mu-scroll.al-trkbox` |
| FR-10 · a disc header is not a gap | `music.css` | `.mu-tbl tr.disc td` at every width; `.mu-tbl.al-trk tr.disc` one line at ≤ 640 px |
| FR-11 · the episode row takes two lines | `detail.css`, after the `.ep-*` cluster | the class block bare; the phone rules `.ep-toggle-row.ep-one …` |
| FR-14 · the guards | `scripts/check-mobile-css.sh` | three `check` lines, each naming DEB-8271 and its FR |

**C′ and Tracks A are not promoted.** `.mu-foldx { display: none }` lands as the brief asks, so C′'s
caret can never draw if the markup ever appears.

## One departure from the brief, and why

**`.ep-chev` is promoted as `.ep-toggle-row .ep-chev`, not bare.** The round's `SHIP AS` line is
bare, and bare it would have lost: `detail.css:394` already declares `.ep-chev` at `1.1rem` for the
`.ep` accordion in `design/app/series-*.html`, and it is **later in the file** than the block the
brief places "beside `.ep-added`". A bare rule there loses the cascade on the very declaration it is
reproducing — this is DEB-8285's trap from the other side. Scoping it to the row wins regardless of
source order **and** leaves the mockups' chevrons at `1.1rem`, which a winning bare rule would have
shrunk. Every other declaration is character for character as drawn. Flagged here rather than
decided silently.

Nothing else changed. The disc header's cell takes the gap row's treatment exactly (`flex: 1 1 auto;
min-width: 0`) and no padding of its own — FR-10 asks for weight, ink and one line, and nothing more.

## The gate's three questions

**1 · `git diff --stat` shows no deletion in a production file.** `music.css` and `detail.css` are
additions only; `check-mobile-css.sh` gains three `check` lines beside the DEB-8271 rows already
there. (FR-7's and FR-8's lines are in the `music.css` section rather than beside FR-11's: `$MUSICCSS`
is assigned further down the script and `set -u` would have failed on a forward reference.)

**2 · The promoted frames match the round's.** `episode-epa-*` is **byte-identical** to the round's
twelve `episode-epa-*` frames. `tracks-tblb-*` and `album-headc-*` differ only in text
rasterisation — measured in one browser run, the round's harness and this one report the same
`#al-panel` height (1440.42 px), the same twelve row heights, the same header height (226.63 px),
cover (96 px), release line (21.59 px) and tab-strip y (716). Nothing moved.

**3 · The artist header and the Songs list are unchanged.** All **twelve** control frames —
`artist-{today,promoted}` and `songs-{today,promoted}` at 375, 412 and 1280 in both themes — are
**pixel-identical** (`compare -metric AE` = 0). Element by element: 0 of 49 and 0 of 88 elements
change width at 375 px and at 1280 px, with identical page heights. The artist circle stays 160 px,
the Songs list keeps its eight `<th>` and its 448 px of table past the right edge. The scoping held.

## What the frames say

- **FR-7.** The header goes from **507 px to 227 px** at 375 px (FR-15 asks for ≤ 240). Cover 96 px,
  release line one line with the 28 px fade, *Convert…* and the match chip's `release: …` folded,
  *Details* a 44 px target. Open: everything back, including the folder path.
- **FR-12, exactly as the owner accepted it.** At **412 × 915 with the banner** the tab strip ends at
  723 of 915 — on the first screen. At **375 × 667 with no banner**, 517 of 667 — on the first screen.
  At **375 × 667 with the banner**, 758 of 667 — 91 px below, and that is the accepted case.
- **FR-8.** `.mu-scroll` goes from 762 px of content in a 339 px box to **339 in 339**: nothing past
  the edge, nine cells on two lines (three at 375 px when the gain will not fit — the accepted case).
  The gap row keeps its 135° stripe, moved to the `<tr>`; `tr.off` and `tr.vr-on` wash the whole row.
- **FR-9.** The only visible change at 1280 px, and the picture is one row of pixels: the header
  row's bottom rule now runs across the Files-glyph column (x 1200–1242) where it used to stop short.
  42 differing pixels on the whole page, and that is all of them.
- **FR-10.** *Disc 1* / *Disc 2* lose the striped *not in library* background and read as weight-600
  soft ink on one line. Today's frame beside it shows the stripe they used to wear.
- **FR-11.** All four cards: **nothing cut** at either phone width (today cuts 2–5 parts per row), the
  `›` drawn on every row as a 44 px target, *added {date}* back to its full 119–125 px from the 42 px
  it was being squeezed to. In the open body the filename is drawn in full — today's 375 px frame
  loses the `WEB-` segment outright, and `scrollWidth` never saw it.
- **FR-13.** At 1280 px: 0 of 324 album elements and 0 of 125 episode elements change width, page
  heights identical, and `episode-epa-1280-closed-*` is pixel-identical to today's. The only
  difference anywhere is FR-9's `<th>`.

## Open, and not this change's to close

- The Kotlin is Sjúrður's and Emmy5's: until `MusicAlbum.kt` and `MediaDetail.kt` add the classes and
  drop the inline styles listed in the round's build brief, **this CSS changes nothing on the live
  page**. Inline style beats a stylesheet; `?promoted=0` is what the live page looks like until then.
- `buildMultiEpisodeRow` keeps its inline styles and today's phone behaviour. It is a non-goal in the
  spec and the `ep-one` scope is what keeps the phone rules off it.
- The Songs list still scrolls sideways at 375 px with no sign that it does. FR-8's non-goals name it.
