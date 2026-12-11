# The admin title page on a phone — film, series and album

Task: DEB-8246 · drawn, rendered and measured 2026-12-11 · source DEB-8242 · product design, so it
lands under `design/incoming/`.

Three decided treatments and **two header options**, on three pages at 412 × 915 and 375 × 667.
Desktop at 1280 px does not move, and the round measures that rather than asserting it.

The package: `directions.html` (what the pictures mean), `real-markup.html` + `round.css` +
`render.mjs` (what they render from), and 60 PNGs in `png/`.

---

## 1 · How this was measured

`real-markup.html` is the **shipped markup** of all three pages — every element copied out of today's
Kotlin with the brief's stand-in values — not `media.html`, not a capture. It re-copies the harness of
the 2026-10-22 round (`2026-10-22-admin-detail-390`) from today's sources; that round's own list of
mockup-vs-shipped divergences still holds and §6 adds to it. The production stylesheets are linked,
never copied.

`?opt=today` is the page exactly as it ships. `?opt=1` / `?opt=2` apply `round.css`, which is the
promotion written as the diff it would be.

`render.mjs` is a prototype beside the round, not a replacement for `scripts/render-design.sh`: that
script cannot pin a theme, cannot take a viewport-clipped shot (the `first` frames are the whole
point here), and does not measure. Run from the repo root — the command is in its header comment.

**No frame made an off-host request. No frame's document is wider than its viewport.**

## 2 · `document.documentElement.scrollWidth`

**412 on every 412 px frame and 375 on every 375 px frame — all 60, today included**, on all three
pages and both options. This is not where today's defect is: DEB-2145 fixed the sideways scroll on
this page in October and it has stayed fixed. Today's defect is that the page uses half the width,
not that it overflows it.

## 3 · The first screen

y of the title, y of the primary button, and whether the tab strip is above the fold.

| Page · width | | tab strip y | lines | above the fold | primary y | page height |
|---|---|---:|---:|:---:|---:|---:|
| **Film · 412** | today | 646 | 2 | yes | 355 | 3166 |
| | option 1 | 550 | 1 | yes | 307 | 2934 |
| | option 2 | 492 | 1 | yes | 867 *(bar)* | 2876 |
| **Film · 375** | today | 643 | 2 | **no** | 394 | 3181 |
| | option 1 | 583 | 1 | yes | 340 | 2985 |
| | option 2 | 525 | 1 | yes | 619 *(bar)* | 2927 |
| **Series · 412** | today | 724 | 2 | yes | 332 | 3572 |
| | option 1 | 564 | 1 | yes | 280 | 3239 |
| | option 2 | 506 | 1 | yes | 867 *(bar)* | 3181 |
| **Series · 375** | today | 658 | 2 | **no** | 328 | 3524 |
| | option 1 | 600 | 1 | yes | 280 | 3293 |
| | option 2 | 542 | 1 | yes | 619 *(bar)* | 3235 |
| **Album · 412** | today | 914 | 2 | **no** | 203 | 1838 |
| | option 1 | 847 | 1 | yes | 167 | 1723 |
| | option 2 | 785 | 1 | yes | 863 *(bar)* | 1661 |
| **Album · 375** | today | 985 | 2 | **no** | 213 | 1929 |
| | option 1 | 877 | 1 | **no** | 176 | 1772 |
| | option 2 | 815 | 1 | **no** | 615 *(bar)* | 1711 |

The **title** is at y 114 on the film and series under either option (117 today — the `h2` takes the
1.45 rem the `h1` already has at this width), and at y 119 / 129 on the album, unchanged.

**The brief's specific question — is the tab strip above the fold at 375 × 667 with a banner showing?**
Today: no, on all three pages. Option 1: yes on the film and the series, **no on the album**. Option 2:
the same, 58 px higher.

**The album at 375 is the one page and width neither option reaches.** Its header is the cover, the
artist, the release line, the match chip and the folder path — about 700 px of page before the banner
even starts. Nothing the header question can decide moves that; it needs a treatment for `alHead`
itself, which this round was not asked for, and it is listed in §7 rather than invented here.

**The series' Seasons & episodes tab** (decided item A only, no header change): page height
**2120 → 1857 px** at 412, and the two cards go from 220 px to the full 376 px.

## 4 · 1280 px — the frame that proves desktop did not move

Measured the way DEB-2145's round did, element by element, `opt=today` against `opt=1`, counting only
elements that actually render (every dropdown is `display:none` until opened, which is what makes the
two lists line up; the walk asserts they are the same shape before comparing a single width).

| Page | elements changing width | document |
|---|---|---|
| Film | **0 of 165** | 1280 → 1280 |
| Series | **0 of 188** | 1280 → 1280 |
| Album | **3 of 183** | 1280 → 1280 |

The album's three are the same element at three nesting levels, **1 px**, and they are one
declaration: the album's banner carries an inline `gap:13px` and the shared `.pnote` uses the 12 px
`.mu-note` and every other banner in the tree use. Keeping 13 px would have moved the film and the
series instead. The target was 0 and this is the one place it was not reached; it is a deliberate
unification, which is what decision B asks for, and it is stated rather than rounded away.

Page height at 1280 moves by 1 px on the film and the series — the banner's padding goes from the
inline `10px 14px` to the shared `12px 14px` and its radius from 6 px to the shared 10 px, which is
the same unification seen from the side.

**Three near-misses the element diff caught that looking never would have**, all in my own proposal,
all now fixed and recorded in `round.css` beside the rules they caused:

1. `.pnote` first took `.mu-note`'s `font-size: .82rem`. The album's banner is a `.note` at `.9rem`,
   so its lead sentence measured **517 → 477 px** at 1280.
2. With `.9rem` set, the banners' ✕ inherited it and went **12 → 11 px** on every page. It is now an
   explicit `1rem` — which is what `#nfo-perm-banner` already writes on its own ✕ inline.
3. `.pnote` set `font-family: 'Sora', sans-serif` where the body says
   `'Sora', system-ui, -apple-system, sans-serif`. The two resolve a glyph Sora lacks to different
   fonts, and the film banner's `○ Not saved yet` badge measured **113.52 → 108.97 px**.

## 5 · The CSS, and every inline `style=` that blocks it

`round.css` is the whole proposal, written as the promotion it would be, with the blocking inline
styles named in a comment beside each rule. The summary:

**`detail.css` — decision A.** `.det-rail { width: 220px; flex: none }` and
`.det-poster-img { width: 100%; height: auto; border-radius: 4px }` reproduce today's inline styles
exactly, then at ≤ 640 px the rail takes `width: auto; flex: 1 1 100%` and the poster image caps at
150 px.

**`wf.css` — decision B.** A new shared `.pnote` (`.mu-note`'s box, `.note`'s type), plus a phone
block that turns it into a two-column grid: badge row 1 left, ✕ row 1 right, sentence spanning row 2.
The same phone block names `.mu-note`, so the album's flag cards and *Unmatched* / *Needs you* notes
get it with no markup change at all. `.mu-note`'s desktop rules are not touched — `music.css` loads
after `wf.css` and already owns them.

**`app.css` — decision C.** `.tabs2` at ≤ 640 px: `flex-wrap: nowrap`, `overflow-x: auto`, hidden
scrollbar, a 28 px right-edge mask, `flex: none; white-space: nowrap` on the tabs.

**`app.css` — the header**, scoped in the round by `body.o1` / `body.o2` so one render draws both; a
promotion drops that scope.

### The build brief — what has to change in the Kotlin

Inline style beats any stylesheet, so a rule whose blocker is not removed in the same commit does
nothing at all.

| Where | Today | Becomes |
|---|---|---|
| `MediaDetail.kt:594` `leftRailHtml` | `class="col" style="width:220px;flex:none;"` | `class="col det-rail"` |
| `MediaDetail.kt:595` the poster card | `class="card"` | `class="card det-poster"` |
| `MediaDetail.kt:352` / `:360` `posterHtml` | `style="width:100%;height:auto;border-radius:4px;"` | `class="det-poster-img"` |
| `MediaDetail.kt:1611` `votingCard` | `class="card" style="width:220px;flex:none;"` | `class="card"` |
| `MediaDetail.kt:1628` `newestEpisodeCard` | `class="override" style="width:220px;flex:none;"` | `class="override"` |
| `MediaDetail.kt:1740` the episodes-tab rail | `class="col" style="width:220px;flex:none;gap:14px;"` | `class="col det-rail" style="gap:14px;"` |
| `MediaDetail.kt:823` `#missing-banner` | inline flex + `--bad-soft` wrapper | `class="pnote red"`, body `class="t"` |
| `MediaDetail.kt:3167` the drift banner | inline flex + `--warn-soft` wrapper | `class="pnote w"`, body `class="t"` |
| `MediaDetail.kt:3173` its button row | `style="display:flex;gap:8px;margin-top:10px;flex-wrap:wrap;"` | `class="pill-row"` |
| `MediaDetail.kt:4982` `#nfo-perm-banner`'s ✕ | `style="margin-left:auto;…;flex-shrink:0"` | `class="x"` |
| `MediaDetail.kt:846` `#jf-lock-banner` | inline flex, `align-items:center` | `class="pnote red"` |
| `MusicAlbum.kt:231` the album drift note | `class="note"` + inline `display:flex;gap:13px;…` | `class="pnote w"` |
| `MusicAlbum.kt:234` *Locked in Jellyfin* | `class="note red"` + the same inline flex | `class="pnote red"` |
| every banner's sentence wrapper | `style="flex:1;min-width:200px"` / `min-width:0` | `class="t"` |
| `MediaDetail.kt:777` / `:788` / `:792` | `id="links-menu"` etc. | `+ pb-links` / `pb-refresh` / `pb-repull` |
| `MusicAlbum.kt:127` / `:136` / `:141` | three bare `menu-wrap`s | `+ pb-links` / `pb-repull` / `pb-more pb-desk` |

`style="flex:1;min-width:200px"` is the specific declaration that keeps the desktop three-part banner
layout alive at 390 px — it is what stops the sentence column collapsing, and equally what stops it
wrapping. It has to go for B to work at all.

**New markup (Option 1 and Option 2 both):** a `⋯` menu after the save split, with three `.pb-sect`
sections in the shipped `.menu` / `.menu-item` / `.mi-sub` vocabulary. ⚠ `pfx`/`pf-menu` go on the
**Refresh section**, never on the `⋯` menu itself — see §6.

**New Kotlin (decision C), three lines after the strip is painted:**

```kotlin
val strip = document.querySelector(".tabs2") ?: return
val on = strip.querySelector(".on") ?: return
strip.scrollLeft = on.offsetLeft - (strip.clientWidth - on.offsetWidth) / 2
```

⚠ **Not `on.scrollIntoView(…)`.** `scrollIntoView` scrolls every ancestor that needs it, including
the page. Drawn that way first, the album at 375 × 667 opened scrolled half way down its own cover
with the header off the screen. It is in a frame; `scrollLeft` moves the strip and nothing else.

**One existing behaviour to carry over.** `MediaDetail.kt:3431–3437` fits the Refresh menu inside a
412 px screen by measuring `#refresh-menu-body`'s own parent. Once that list lives inside `⋯`, the
parent it measures is no longer the element it sits in. Under this round the phone `⋯` menu is
pinned to the viewport (`position: fixed`) and needs no fitting at all, which also answers the open
question `processing.css:470` leaves in a comment — *"whether it should flip to `right: 0` instead is
a drawing"*. This is the drawing: at ≤ 640 px it does not flip, it pins.

## 6 · Six defects the pictures caught, all in this round's own drawing

None of them is visible in markup and no fence can see any of them. Each is fixed, and `round.css`
carries the reason beside the rule.

1. **The album's `⋯` drew to the *left* of the primary**, the film's and series' to the right — the
   same control in two places on two pages, because `MusicAlbum.kt` emits its `⋯` before its save
   split and `MediaDetail.kt` emits the new one after. Fixed with `order: 1`, no Kotlin reorder.
2. **Every External-links and Re-pull label was pushed hard right** with its `↗` stranded in the
   margin. `pfx`/`pf-menu` on the `⋯` menu brought
   `.pfx .pf-menu .menu-item { display: grid; grid-template-columns: minmax(0,1fr) auto }` with it,
   which claimed the shipped two-span `.menu-item`s too. Those classes now scope to the Refresh
   section alone.
3. **`.mi-sub` lines ran off the right edge** of the capped `⋯` menu — *"Ask Jellyfin to re-read the
   album; the next scan brings the c…"*, 389 px of text in a 325 px box. A shipped `.menu-item` is
   `white-space: nowrap` (wf.css:641) so a desktop dropdown can size to its widest line;
   `min-width: 0` on the text span alone does **not** fix it. `processing.css:329` already undoes the
   same declaration for the same reason.
4. **The `⋯` menu ran off the bottom of the screen** with the Re-pull section unreachable, and no
   `max-height` fixes that without knowing where the button landed. It is now pinned to the
   bottom-right of the viewport and scrolls.
5. **`⋯` was invisible.** `.btn.sm.ghost` is transparent with no border; beside a full-bleed primary
   it read as three dots floating in the margin, in both themes. It takes the plain `.btn` surface at
   this width.
6. **`scrollIntoView` scrolled the page**, not the strip — §5.

Plus the three 1280 px near-misses in §4, which the element diff caught and looking would not have.

## 7 · Seen at phone width, not fixed here

Each is real, each is outside this round's question, and none is touched.

- **The album at 375 keeps its tab strip below the fold** under either option (§3). `alHead` is ~700 px
  of page. A treatment for it is a round.
- **The album's Tracks table keeps all eight desktop columns** and scrolls sideways inside `.mu-scroll`
  with nothing saying it does — *Lyrics* and *Gain* are simply off the right edge at both widths. The
  document does not scroll; the table does, silently.
- **An episode row's title reads one word per line.** `.ep-row` keeps its desktop columns, so
  *The Long Tide* is three lines and *Kettle of Terns* two, at 412 as well as 375. Decision A gives
  the row the full width and it still does this.
- **The season picker wraps its `›` onto a line of its own.** `.season-head` at 412: title, `‹`, the
  picker, then `›` alone on the next line.
- **`.ts-row`'s relative half is barely legible in the light theme.** *"· 3 weeks ago"* is `.ago` in
  `--ink-dim`, which is `rgba(15,17,26,.25)` in light. This is exactly the defect DEB-2921 fixed for
  `.ep-added` one class over (`detail.css:375`); `.ago` has the same problem on the Newest-episode card.
- **The Series-language card's summary ends on a dangling `·`.** `30 episodes · 60 tracks total ·`
  then the *untagged — use Episodes tab* badge wraps to the next line, at full width too.
- **The album's `.backrow` centres `‹ Library` against a two-line breadcrumb** at 375, so the button
  floats beside the breadcrumb's midline.
- **Two banner buttons wrap to two lines at 375** inside the new stacked banner (*Review differences*
  and *Re-assert NFO → Jellyfin*). That is `.pill-row` doing what it is for; it is noted because the
  decision says "the buttons in one row under it" and at 375 that row wraps.

## 8 · Frames

60 PNGs in `png/`, 2× scale on the phone frames, 1× at 1280, named
`titlephone-<option>-<page>-<width>-<state>-<theme>.png` as the brief asks, so the owner's card can
be built from the names.

- `<option>` — `today` (the page as it ships, dark only), `opt1` (recommended, light **and** dark),
  `opt2` (dark only).
- `<page>` — `film`, `series`, `album`, plus `series-episodes` for the Seasons & episodes tab at 412.
- `<state>` — `first` (viewport-clipped, the first screen only), `full` (the whole page), `menu`
  (the `⋯` open), `dock` (Option 2's bar with the scan dock on screen).

⚠ **One rendering artefact, in the Option 2 `full` frames only.** A full-page screenshot paints a
`position: fixed` element once, at its first-screen position, so the action bar appears part way down
the long image — over the Poster card on the film, over the Series-language card on the series. The
bar does not move in a browser; compare the `first` frames, which is what the question is about.

## 9 · What this round did not carry

`real-markup.html` omits the film's IMDb-rating card, the resolver trace, the age-rating trace,
`#jc-section` and the eight `display:none` banner mounts that are not the one under test, so the
`full` frames are shorter than the live page. None of them is a `.pagebar`, a `.det-rail`, a shown
banner or a `.tabs2`, so none changes a number above. Listed rather than smoothed over.

The Refresh menu's four items are stand-ins: that list is server-pushed (`MediaDetail.kt:3417`). The
*shape* in the frames — a `.mh` header, `.menu-item` with `.mi-sub`, a disabled item with its reason,
a `skips n` badge, a `.mfoot` — is the shipped one.

**One place the brief and the shipped code disagree, drawn as the brief says.** The brief gives the
Language-voting card *EN 52/60, DA 6/60*, and gives the series 30 episodes. On the live page that
card's denominator is the **episode count** (`buildEpisodesTab`: `val total = item.episodes.size`),
not the track count — so with 30 episodes the live page would say *x/30*. The 60 comes from the
rail's Series-language card, which does count tracks. The brief's figures are drawn as given, a `? 2/60`
row is added so the card's own rows sum to its denominator, and the mismatch is recorded here: it
changes no measurement in this report, and which number that card should show is not mine to decide.

Nothing named in `design/PROCESS.md`'s never-landed list turned up in this round's inputs.
