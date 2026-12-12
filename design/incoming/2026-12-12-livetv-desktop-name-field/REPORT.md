# Live TV's desktop lineup — the channel name field

Round `2026-12-12-livetv-desktop-name-field`. A design fix, briefed by Bárður: 147's B9 gained a
bullet on 2026-12-12 (`250213c91`) asking for **at least 200 px of channel name field at every width
above 640 px**, and for **641–1279 to scroll in the shape it has at 1280** rather than be crushed to
a minimum first. The rest of B9 still stands: at 1280 and wider the table fits its card.

**There are no directions in this round and so there is no directions doc.** The brief did not ask
for a choice and the owner is not being asked to pick one: it asked for the CSS that meets a bullet
already in the spec. What a directions doc would have carried — what is fixed, what was tried, what
it costs, what is still open — is in this file, and the before/after is a pair of rendered pictures
rather than a prose claim. The other two things PROCESS.md asks a round to come home with are here
in full: the PNGs, one per named state, and the HTML/CSS the frames render from.

## What the shipped page does, measured

`ltvn-before-1280-dark.png` / `-light.png` are `main` at `435f89141` at a 1280 window — the round's
own stylesheet and markup both dropped, so it is the page as it ships. Every channel name in it is
clipped: *Northwind*, *Harbour N…*, *Radio T*, *Lightho*.

| column | declared | rendered | what is in it |
| --- | --- | --- | --- |
| Order | 44 | **68** | a 22 px ▲▼ pair — the word *ORDER* sets the column |
| In Ravilo | 64 | **90** | a 44 px switch — `In&nbsp;Ravilo` has no wrap point in it |
| # | 60 | 60 | four mono characters, 35 px |
| Channel | — | **174** | a 46 px logo, an 11 px gap, and the name field: **97 px** |
| Type | 130 | 130 | a two-option menu holding the word *Radio*, 110 px wide |
| Category | 130 | 130 | a 110 px text field |
| Guide | 90 | 90 | the *no guide* badge, 64 px |
| Status | 160 | **178** | *Remove from layout* is 158 px and overruns the declaration |

Table 920 px, card content 922 px. **97 px of name field — 75 px on a radio row**, where the
broadcast mark and its air take 22 px of the same cell. Three of the eight columns are sized by
something that is not a control: two by their own heading word, one by a button that ignores the
width the markup gave it. That is where the room is, and the brief's estimate of ~86 px was close:
measured, it is 98 px between the eight columns' intrinsic minimum (828 px) and what this round
leaves them (730 px).

## What the round does

**The table's geometry stops being emergent and becomes declared.** `table-layout: fixed` above
640 px makes the column widths authoritative instead of advisory, the seven measured minima are
declared in `wf.css` where a media query can reach them instead of inline in the Kotlin, and the
Channel column — the only one left without a width — absorbs everything else. Four levers, in the
order of what they cost:

1. **The Type select is 70 px, not 110.** `.catinput` is one class on two different controls: a
   Category field someone types a new word into, and a Type menu that can only ever say *TV* or
   *Radio*. Free: 32 px.
2. **The cell gutters are 8 px above 640, not 10.** Eight columns × two sides is the biggest single
   win on the row, and 2 px off a gutter in a dense eight-column table is not a change anyone reads
   as one. 28 px, of which the Channel cell gives 4 back.
3. **The header row's tracking is .05em, not .1em.** Size, case, weight, ink and the words are
   untouched; only the letter-spacing halves, and only on this one header row. 7 px — and it is
   what the two columns whose heading word is wider than their control cost.
4. **Nothing is taken from the Category field.** It keeps its shipped 110 px. It is the other field
   on the row someone types into, and this round exists to stop starving exactly that.

The seven numbers are the columns' measured intrinsic minima with no guard pixel in any of them,
because under fixed layout a pixel added to any of the seven is a pixel taken out of the name field.
`#` is the one deliberate exception: the stand-in data's one-digit numbers would fit 30 px, and it
is declared 51 px — 35 px of content, which is what the shipped `.cnum { width: 54px }` at the
shipped gutter was already sized for — because a channel number is up to four characters on a real
lineup and **stand-in data must not set a production width**.

## The measurements

| | name field | radio row | table | card content | verdict |
| --- | --- | --- | --- | --- | --- |
| **1280** `ltvn-fit-1280-*` | **205 px** | 183 px | 920 px | 922 px | fits, nothing to scroll |
| **1024** `ltvn-scroll-1024-*` | **205 px** | 183 px | 920 px | 666 px | scrolls in the box, the page does not widen |
| **1440** `ltvn-wide-1440-*` | **365 px** | 343 px | 1080 px | 1082 px | fits; the extra all goes to Channel |
| **375** `ltvn-a-375-*` | 166 px | — | 303 px | 305 px | the phone card, untouched |
| 1280 before `ltvn-before-1280-*` | 97 px | 75 px | 920 px | 922 px | the page as it ships |

Columns at 1280 and at 1024, identical because of the minimum: Order 61 · In Ravilo 64 · # 51 ·
**Channel 278** · Type 86 · Category 126 · Guide 80 · Status 174 = 920. The *Remove from layout*
button is 158 × 28 px at every width — its column is 174 px so it is never squeezed, and a squeezed
`.btn` spills its own label past its border (`.btn` is `white-space: nowrap`).

**The phone is provably untouched.** Every rule is inside `@media (min-width: 641px)`, and the same
page rendered at 375 with the round's stylesheet present and absent is **0 differing pixels in both
themes**. `ltvn-a-375-dark.png` differs from the previous round's `ltvp-a-375-dark.png` by a diffuse
dither pattern with every element in the same place: the frame sits at a different offset under a
different caption, which re-dithers the dark canvas's radial gradients. The light pair differs by
one pixel, which is the same cause with weaker gradients under it.

## The exact Kotlin change — for the build follow-up

Two deletions in `src/wasmJsMain/kotlin/dev/jellystructure/ui/LiveTv.kt`, line 109, neither a word of
text. **No `!important` anywhere in this round**, which is why they are needed: a stylesheet cannot
answer an inline width, and under `table-layout: fixed` the first row's widths are the whole
geometry.

1. **Delete every inline width on the eight `<th>`.** All seven of them — Order 44, In Ravilo 64,
   # 60, Type 130, Category 130, Guide 90, Status 160. Channel has none today and gains none.
2. **`In&nbsp;Ravilo` becomes `In Ravilo`.** The non-breaking space is the only reason that heading
   cannot wrap, and a heading that cannot wrap is a heading that dictates a column. Wrapped, it is
   two lines over its switch and the header row grows from 34 px to 51 px — the one thing in this
   change that is visible as a change.

So the line becomes:

```kotlin
<thead><tr><th>Order</th><th>In Ravilo</th><th>#</th><th>Channel</th><th>Type</th><th>Category</th><th>Guide</th><th>Status</th></tr></thead>
```

Until it lands, the promoted CSS is inert in the three places the inline widths still win, and the
shipped page keeps its 97 px field: this round and that change are one fix in two commits.

**The fence lines are the build follow-up's too**, in `scripts/check-mobile-css.sh`, beside the
DEB-8273 block at line 373 — this seat does not write `scripts/`, and the previous round's lines
landed with the build for the same reason (`435f89141`), after a sweep that added them early turned
`main` red (`a26505176`):

```sh
check "$WF" "Live TV lineup: the desktop column widths are declared, not emergent (147 B9)" \
  ".lineup { table-layout: fixed; }"
check "$WF" "Live TV lineup: the Type select is 70 px, not the Category field's 110 (147 B9)" \
  ".lineup select.catinput { width: 70px; }"
check "$WF" "Live TV lineup: the Channel column's width is what the other seven leave (147 B9)" \
  ".lineup thead th:nth-child(8) { width: 174px; }"
check "$WF" "Live TV lineup: 641-1279 scrolls in the shape the table has at 1280 (147 B9)" \
  ".ltv-tablebox > .lineup { min-width: 920px; }"
```

## What only the pictures showed

- **The *Remove from layout* button is 158 px, not 147.** The first run of the readout measured
  before the webfonts resolved and reported a page nobody sees; a column budgeted from it would have
  clipped the button's label on the one row that has one. The readout now waits for
  `document.fonts.ready`, and `measure.mjs` with it.
- **`In&nbsp;Ravilo` was in the stand-in data too**, as a literal U+00A0 — faithfully, since that is
  what the Kotlin emits. The first proposal "replaced the space" and changed nothing at all; the
  header row stayed 34 px and the heading quietly overran its column instead of wrapping. The
  picture is what showed it.
- **At 1024 the table is cut by the card's edge with no fade and no scrollbar** in a headless
  render — mid-column, mid-word. That is the shipped `.ltv-tablebox` from DEB-8273 (option C's edge
  fade and swipe hint were drawn and not picked), and the brief says not to touch the fade, so this
  round does not. Noting it because the cut is what an operator at 1024 actually sees.

## Open, for Bárður

1. **A radio row's name field is 183 px, not 205.** The broadcast mark and its 7 px of air sit
   *inside* the Channel cell, so they come out of the same 278 px. The column gives every row the
   same 205 px slot and a radio row spends 22 px of it on the mark. My reading is that B9's *at
   least 200 px* is about the slot the column gives the field, and that this meets it; if it is
   meant to be the input element on every row, the 22 px has to come from somewhere and the only
   candidates left are the Category field (110 → 88) or the Status column, which cannot give. **This
   is a one-line answer in the spec, not another round** — tell me which reading and I will match it.
2. **The seven widths carry no slack by construction.** If a future string, font or control makes a
   column want one more pixel it overruns by that pixel rather than reflowing the row. That is the
   deliberate trade for the name field, and it is the thing to re-measure if the header row's words,
   the Type menu's options or the *Remove from layout* label ever change.

## What was dropped from the inputs

Nothing. The brief carried no `STATUS.md`, nothing from `specs/research-reports/`, nothing from
`scripts/`, no `CLAUDE.md`, no phase number and no task id inside the drawing. No network reference
of any kind is in this round: `frames.html` links `../../app/wf.css` and `../../app/app.css`
directly, so the tokens and the three self-hosted woff2 are the production ones. Nothing in the
stand-in data names a real broadcaster, host, address or key.

## The files

| file | what it is |
| --- | --- |
| `frames.html` | the frames, linking the production stylesheets. `?w=375 / 1024 / 1280 / 1440`, `?th=shipped` for the before, `?css=wf` to drop the round's own stylesheet after promotion |
| `name-field-round.css` | **the proposal**, and nothing else — what `wf.css` gains |
| `round-canvas.css` | the backdrop, the captions and the readout. No `.lineup` or `.ltv-*` rule |
| `lineup-kit.js` | the previous round's kit; two changes, both in `head()` — the shipped `<th>` widths (Type 130, which the build landed over the round's 86) and the `window.LTV_TH` switch between the shipped header row and the proposed one |
| `lineup-data.js` | the previous round's data file, unchanged: nine invented channels, one array |
| `measure.mjs` | the round's measuring prototype. Renders nothing; reads the numbers and the per-column intrinsic budget while they are being tuned. `scripts/render-design.sh` renders the pictures |
| `png/` | 15 PNGs: five states × dark, light and a measurement readout |
