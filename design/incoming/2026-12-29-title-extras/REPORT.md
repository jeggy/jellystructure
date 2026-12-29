# A title's extras: the Extras tab, and where a concert's extras go in music mode

Product design. Two questions:

1. How the **Extras** tab looks and moves on a title page: the TV (it stands for Samsung too), the
   phone, and the computer and web.
2. **In music mode** (phone and computer), where a concert's extras go. The round draws FR-8's three
   candidates, **A**, **B** and **C**, all to the same finish, so the owner can pick.

27 PNGs in `png/`, all prefixed `title-extras-`. Every name, kind and minute in them comes from
`xt-data.js`. The stand-ins are the brief's, exactly. TV frames are drawn at 1920 × 1080 and measured
at 1920. Phone frames are 412 dp, and computer frames 1440 px, both rendered at 2×.

## Where I landed on each open decision

**Where the tab goes: after Details, as the brief leans.** The order is Details · **Extras** · Cast &
Crew · More Like This on a film, with Episodes first on a series (`tv-tabs-01`, `phone-01`, `desk-01`).
Three reasons:
- An extra is about this title, as Details is. Cast & Crew and More Like This lead away from it.
- A film opens on Details, so Extras is one Right away.
- When a title has no extras, the tab is not drawn and the row closes up. Nobody's muscle memory for
  Cast & Crew moves, because Extras is never between two tabs that are always there.

On the phone the row already scrolls sideways, and Extras sits where a thumb is already looking. In
Danish, *Ekstramateriale* is the row's longest word and pushes *Mere som dette* off the right edge
(`phone-04`). That is the shipped sideways scroll doing its job, not a break.

**Card layout on the TV: a grid that runs downwards, four across (the lean).** Each card is 396 × 223,
with the label under it. Both layouts are drawn:
- **Grid** (`tv-grid-01…06`): four extras fill one row. A fifth starts a second row, and Down goes there,
  as it does on Cast & Crew and More Like This. All four cards of a typical film are on screen at
  once, with no scrolling.
- **Row** (`tv-row-01…02`): three across at 533 × 300, with the fourth peeking, like the Episodes row.
  The pictures are bigger, but the fourth extra is hidden until you scroll to it, and the long-name
  card pushes the first card off the left (`tv-row-02`).

For 2–4 extras the row reads no better, and the two layouts differ only in how much is hidden. The
grid matches the two tabs beside it, so one tab row has one way of moving. **Grid.** The cards are
48 apart, not 40: a card grown 1.10 from the gutter is 40 px wider, and at 40 apart it touched its
neighbour's label. My first render showed exactly that.

**Music mode: A, as the brief leans.** All three are drawn to the same finish:
- **A, a small page** (`music-a-*`). The row stays one card per concert. The concert with extras adds
  one line under its card, **+ 2 extras ›**. The › says that a tap opens a page, so the card does not
  play. The page holds the picture, *Play*, and the extras as the phone's Extras list (or the
  computer's grid). It has room for ten extras as easily as two.
  **Cost:** one more tap before Play, and only for a concert that has extras.
- **B, beside the concert** (`music-b-*`). The concert and its extras sit in one tray, and each extra
  is a smaller card named under its picture. Play is still one tap.
  **Cost:** on the phone the tray fills the screen, and *Unplugged at the Lighthouse* is pushed past the
  edge (`b-phone-01`; you have to scroll to see it, `b-phone-02`). An artist with three concerts with
  extras each gets a Videos row that is mostly extras. The row stops being a list of concerts.
- **C, a More sheet** (`music-c-*`). A tap still plays, and a ⋯ on the card opens a sheet (phone) or a
  menu (computer) with *Play* and the extras.
  **Cost:** the ⋯ is the only sign that extras exist, apart from the **+ 2 extras** line. On the phone it
  is a 32 dp mark on a picture, and its 48 dp target covers part of the picture. Nobody opens a sheet
  to look for something they don't know is there.

A keeps the row honest and scales. C is the closest second: Play stays one tap. B is the one I would not pick.

## Frames

| PNG | What it shows |
|---|---|
| `tv-tabs-01-opened` | The film's page as it opens: Play in focus (the B-flat face), Details open, Extras after it in the tab row. Details' own content is drawn as blocks and tagged: it is not this round's |
| `tv-tabs-02-extras-tab` | Hero folded, focus on the Extras tab (the face fills, the bar turns dark). The four cards rest under it |
| `tv-grid-01-first-card-started` | Down from the tab: the first card, which is the started one, in focus. It grows 1.10 from the gutter and takes a 3 dp line, and its bar stays in sight |
| `tv-grid-02-played-card` | Focus on *Theatrical trailer*, with the watched ✓ |
| `tv-grid-03-no-picture-long-name` | Focus on the plain card (Interview's icon) with the long name clamped at two lines. The last column grows from the right gutter |
| `tv-grid-04-noir` | Frame 01 in noir: amber line, amber bar |
| `tv-grid-05-series-first-card` | *Saltwind*: the series heading, then *Season 1*. Focus on *Inside Saltwind* |
| `tv-grid-06-series-season-2` | Focus on *Bonus* (kind Extra, no picture). The window has scrolled so *Season 2*'s heading is at its top (see open questions) |
| `tv-row-01-first-card-started`, `tv-row-02-no-picture-long-name` | The row layout, for comparison |
| `tv-kinds-sheet` | The nine kinds: the plain card each draws when there is no picture, with its label in en · da · fo |
| `phone-01-film-top` | The phone page at the top, Extras open: a list, a 16:9 thumbnail and the words beside it |
| `phone-02-film-scrolled` | All four extras, with the long name at two lines |
| `phone-03-series-scrolled` | *Saltwind* with its three headings |
| `phone-04-film-top-danish` | The same page in Danish: the longest tab word, the kinds in Danish |
| `desk-01-film-pointer-on-card` | 1440: the grid with the pointer on *Deleted scenes*. The picture lightens, a play disc appears and the name underlines |
| `music-a-phone-01-row`, `music-a-phone-02-small-page` | A on the phone: the row, then the small page |
| `music-a-desk-01-row`, `music-a-desk-02-small-page` | A on the computer |
| `music-b-phone-01-row`, `music-b-phone-02-row-scrolled`, `music-b-desk-01-row` | B |
| `music-c-phone-01-row`, `music-c-phone-02-more-sheet`, `music-c-desk-01-row`, `music-c-desk-02-more-menu` | C |

## What the card is

- **The picture** is 16:9. With no picture, it is a plain card in `surfaceVariant` with the kind's icon
  in `textSecondary`, at 30 % of its width.
- **The marks on the picture:**
  - started: a 3 dp bar, inset 10 dp from the edges, accent on white at 30 %;
  - played: the house's watched ✓, green disc and dark tick, top right.

  The bar is inset on purpose. Flush along the foot, as I first drew it, the focus line covered it
  exactly, and FR-7 says the bar stays as it is.
- **The label under the picture:** the name at two lines at most, then *Kind · n min*. On the TV both
  are `textSecondary`, the name 30 px and the kind line 26 px. In focus the name turns SemiBold, as the
  episode card's does, and keeps its colour, because FR-7 says the label stays as it rests.
- **Focus on the TV is FR-13 over FR-7, as shipping.** The brief asks for the focused card in the
  focus colour, and that is what is drawn: a picture grows 1.10 and takes one 3 dp line in `focusRing`,
  flush inside its edge. The plain card is in a picture's place, so it takes the same line, not a
  filled face. The tab and the hero buttons are faces, so they fill. A control and a picture in focus
  are one colour.
- **Phone:** a list row 102 dp tall. The whole row is the target, the thumbnail is 152 × 86, the name
  15 sp SemiBold on two lines, the kind line 13 sp. Headings are 17 sp Space Grotesk, as `mu-sec`.
- **Computer:** a grid with cards at least 240 wide (four across at 1440), names 14 px. The hover look
  is the mouse's extra. The whole card is the target either way, and the keyboard keeps R337's 2 dp
  ring, which this round does not draw.

## Motion, and its reduced variant

| Motion | Normal | Reduced |
|---|---|---|
| Focus on a card, a tab or a button | 150 ms on `EASE`: growth, line or fill. The label changes in one step at 75 ms | Jumps to its end |
| The grid scrolling to a row or section | The window glides (the tab window's existing scroll) | Becomes a cut |
| Hover on the computer | 150 ms lift of 3 %, the disc fades in | Jumps to its end |
| A's small page, C's sheet | The phone's pushed page and sheet, as shipped | Become a cut |

## Contrast (measured from the DOM by `measure.mjs`)

| Skin | Pair | Ratio |
|---|---|---|
| aurora | the card's name and kind line (`textSecondary` on the page) | 9.48 |
| aurora | a resting tab | 9.48 |
| aurora | the focused tab's label, and the focused Play's (`#0a0c13` on `#8e82ff`) | 6.31 |
| aurora | a season heading | 17.81 |
| aurora | the plain card's icon on `surfaceVariant` | 7.85 |
| noir | the name and kind line | 10.96 |
| noir | the plain card's icon | 9.30 |
| phone | the row's kind line, a resting tab | 9.48 |
| phone (music) | **+ 2 extras** | 17.81 |
| phone (music) | B's extra kind line | 8.38 |
| phone (music) | the sheet's *Extras* label | 8.40 |
| computer | the card's kind line, a resting tab | 9.48 |
| computer (music) | the menu's kind line | 9.14 |

The focus line against the picture is FR-7's, measured on 2026-12-28. I did not re-measure it.

**Shipped gaps, named and not copied:**
- `.mu-vt .s` (the concert's *Concert film · 2010*) is `--ink-dim`, at **4.13 : 1**.
- The shipped duration chip on a music video is 11 px, under the phone's 13 sp floor. B's extras use
  the same chip, so a concert and its extras match.

## Sizes (from the DOM)

- **TV:** the smallest text is the top bar's clock, 24 px (shipped). On a card it is the kind line,
  26 px. The smallest target is the tab, 70 px tall.
- **Phone:** the smallest text is 13 sp, apart from the shipped 11 px music chip above. Every target
  is at least 48 dp: the tab row is 48, a list row 102. C's ⋯ is drawn at 32 dp and its hit area is
  48 dp (in the CSS).
- **Computer:** the smallest text is 12.5 px. The smallest button is 44 px.

## Names and reading order (screen readers)

- **An extra's card** speaks one sentence: *"Making The Glass Harbour, Behind the scenes, 24 minutes,
  40 percent watched"*. A played card adds *"Watched"*.
- **C's ⋯** reads *"More for Live at Harbour Hall"*.
- **A's card** reads *"Live at Harbour Hall, 1 h 37 min, + 2 extras"*.
- **The plain card's icon** is decorative and hidden from the tree.
- **Reading order:**
  - the title page, top to bottom: Extras tab, then each heading followed by its cards, left to right;
  - A's page: back, title, meta, Play, Extras, the extras;
  - C's sheet and menu: title, Play, Extras, the extras.

## Words (new keys; en · da · fo; the da and fo are drafts)

| Key | en | da | fo |
|---|---|---|---|
| `xt.tab` | Extras | Ekstramateriale | Eykatilfar |
| `xt.kind.trailer` | Trailer | Trailer | Trailer |
| `xt.kind.featurette` | Featurette | Featurette | Stuttmynd um gerðina |
| `xt.kind.behind` | Behind the scenes | Bag kulisserne | Aftanfyri kulissurnar |
| `xt.kind.deleted` | Deleted scene | Slettet scene | Strikað sena |
| `xt.kind.interview` | Interview | Interview | Samrøða |
| `xt.kind.scene` | Scene | Scene | Sena |
| `xt.kind.short` | Short | Kortfilm | Stuttmynd |
| `xt.kind.clip` | Clip | Klip | Brot |
| `xt.kind.extra` | Extra | Ekstra | Eyka |
| `xt.card_a11y` | {name}, {kind}, {min} minutes | {name}, {kind}, {min} minutter | {name}, {kind}, {min} minuttir |
| `xt.card_a11y_started` | {pct} percent watched | {pct} procent set | {pct} prosent sæddur |
| `xt.more_for` | More for {title} | Mere til {title} | Meira til {title} |

Reused as shipped: `action.play`, `action.watched`, `detail.details`, `detail.episodes`,
`detail.cast`, `section.related`, `detail.season_n`, `music.videos`, `music.play_all`,
`ed.n_extras` (*+ {n} extras*). `detail.details` has no shipped Danish, so the Danish frame uses the
draft *Detaljer*.

**A clash to know about:** `ed.extras` already ships *Extras / Ekstra / Eyka*, meaning an album's bonus
**songs**. A's **+ 2 extras** reuses `ed.n_extras` because it means the same thing: bonus material
with the main work. But the tab is a new key, so that Danish can say *Ekstramateriale* (bonus video),
which the music *Ekstra* does not. The Faroese draft *Eykatilfar* is mine and needs a Faroese reader.

## States: drawn and skipped

| State | Drawn? |
|---|---|
| The round's own states (started, played, no picture, long name, series headings, a concert with extras next to one without) | Drawn |
| 10-foot focus (tab, every card kind, hero button) | Drawn |
| Danish | Drawn (phone tab row and kinds) |
| Faroese | In the kinds sheet only |
| Longest string | Drawn: the long name, clamped at two lines on every surface; *Ekstramateriale* |
| Empty | Not drawn on purpose: FR-7 says the tab is not drawn without an extra. For a concert, FR-8 says it plays straight |
| Loading, error, offline | Skipped. The tab arrives with the title's detail (FR-9's additive field), so it loads, fails and goes offline with the page, which is unchanged. The player's states are the film player's |
| Samsung floor | Not a separate frame. The TV frames use no grid and no flex `gap`, so the same CSS holds; the Samsung focus is FR-11's family **P** |

## Canvas concessions

- The linked stylesheets set `html`/`body` to 100 % height with overflow hidden, for their own apps.
  The round undoes that.
- `.mu-dback` carries `backdrop-filter`, which breaks the render. It is drawn as a flat scrim at the
  same alpha.
- The phone's bottom bar and the sheet are `absolute` to the frame.
- Music mode is aurora only: `ravilo-music.css` re-skins noir and midnight on the root, so another skin
  would need its own file. The brief's second theme is the TV film frame in noir.
- The yellow tags (*unchanged, not drawn*, and the row note) are canvas furniture and promote to
  nothing.

## What I saw only in the PNGs (and fixed before reporting)

1. The focused first card, grown 1.10 from the gutter, met the second card and ran its name into the
   neighbour's label. Fixed by spacing the cards 48 apart (and the row's 64 apart).
2. The started card's progress bar disappeared in focus: the 3 dp focus line covered it exactly. The
   bar is now inset.
3. The series window scrolled *Gag reel* in without its *Season 1* heading, so the card read as
   belonging to nothing. It is now drawn as: a section's heading travels with it (open question 1).
4. In C's sheet and menu, a `.row` class collided with the shipped CSS and opened a 50 px gap above
   *Play*. Renamed it `xt-srow`.
5. The computer's menu was not anchored to its ⋯. It now opens under the ⋯, leftwards over the next card.
6. In the row layout, the last card grew past the right gutter. It now grows from the right edge.
7. The phone's tab row was 47 dp, 1 under the floor. It is now 48.

## Open questions for Bárður

1. **How the TV window scrolls between season headings.** A series with one or two extras per season
   is tall and sparse: every section is a heading plus one grid row, and two sections do not fit in
   the tab window. DEB-10671's rule ("scroll only as far as the focused row needs") scrolls a card in
   without its heading. I drew a heading travelling with its row: the window scrolls so the focused
   section's heading is at its top, even past the end of the content (`tv-grid-06`). That would be a
   line in the spec.
2. **The words of the series heading.** I used the series' own name (*Saltwind*), because FR-7 only
   names the season headings. The alternatives are *The series*, or no heading for series extras when
   season ones follow. A series with only series extras draws no heading at all.
3. **The hero's Trailer button when the trailer is a local extra.** *Theatrical trailer* is an extra
   on this film, and the hero still has a *Trailer* button. Should the button play that extra, and is
   it then also on the Extras tab? The spec does not say. Both are drawn as they are today.
4. **A synopsis and the flags line** were not in the stand-ins, so the hero is drawn without them. The
   hero is unchanged and is not this round's.
5. **`detail.details` has no shipped Danish**, and the frame's *Detaljer* is a draft. *Eykatilfar*
   (Faroese, the tab) is a draft that needs a Faroese reader.

Nothing in the inputs was a `STATUS.md`, a `specs/research-reports/` file, a `scripts/` file or a
`CLAUDE.md`. No phase number and no task id appear in any drawing or file name.
