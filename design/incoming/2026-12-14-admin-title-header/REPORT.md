# A title page's header — Pull from TMDB and Save & sync as the two visible actions

Task: DEB-8586 · drawn, rendered and measured 2026-12-14 · source DEB-8583 · **product design**, so it
lands under `design/incoming/`.

Three options on the film and the series, desktop and phone, plus **`today`** — the page exactly as it
ships — rendered beside them at every width so the comparison is a picture and not a recollection.

The package: `directions.html` (what the pictures mean), `real-markup.html` + `round.css` +
`render.mjs` (what they render from), and **50 PNGs** in `png/`.

**Recommendation: Option 1.** It is the only one of the three that puts both actions on the first
screen at every width *and* keeps every other action reachable without a sideways scroll.

---

## 1 · How this was measured

`real-markup.html` is the **shipped markup** of the header — every element copied out of today's
Kotlin with the brief's stand-in values. It re-copies the DEB-8246 harness
(`design/incoming/2026-12-11-admin-title-page-phone/`) from **today's** sources, which matters: that
round's promotion has since landed, so `today` here already has `pb-links` / `pfx pb-refresh` /
`pb-repull` / `pb-more` and `.pnote` banners. `?opt=today` links no round CSS at all.

`render.mjs` is a prototype beside the round, not a replacement for `scripts/render-design.sh`: that
script cannot pin a theme, cannot clip a shot to the viewport, cannot emulate a coarse pointer, and
does not measure. **Every frame in this round is clipped to the first screen**, because that is the
whole question.

**The phone frames emulate a touch pointer** (`hasTouch`), so DEB-8244's `@media (pointer: coarse)`
tier applies and the buttons are 44 px. The DEB-8246 round's frames predate that tier and did not set
it; these do, and the two rounds' phone frames are therefore not pixel-comparable.

**No frame made an off-host request.**

## 2 · `document.documentElement.scrollWidth`

The brief asks for it at 412 and 375 for every option. A frame set cannot answer that — the state
that overflows is not always the one worth a picture — so `render.mjs` sweeps **every option × both
pages × all seven states × 412 and 375**, 112 combinations:

| | 412 | 375 |
|---|---|---|
| `today` | 412 on all 14 | 375 on all 14 |
| **Option 1** | **412 on all 14** | **375 on all 14** |
| Option 2 | 412 on all 14 | 375 on all 14 |
| Option 3 | 412 on all 14 | 375 on all 14 |

**It did not start that way.** Option 1's `nomatch` state at 412 measured **413** and clipped the ⋯
at the right edge — §6.3. The sweep is what found it; none of the 50 pictures covers that state at
that width in that theme.

### The header's height, and where the two actions are

| Option | 1280 | 1024 | 412 | 375 | *Pull from TMDB* y @412 | *Save & sync* y @412 |
|---|---:|---:|---:|---:|---:|---:|
| `today` (film) | 129 | 170 | 332 | 332 | **not in the header** | 364 |
| **Option 1 (film)** | **126** | 160 | **277** | **277** | **309** | **309** |
| Option 1 (series) | **79** | — | **222** | — | 254 | 254 |
| Option 2 (film) | 141 | 211 | 279 | 279 | 311 | 311 |
| Option 3 (film) | 129 | 177 | 332 | 332 | **not in the header** | 364 |

At 375 × 667 under Option 1 both buttons sit at **y = 309**, 358 px above the fold. Under `today` and
Option 3 *Pull from TMDB* has no y at all at phone width: it is an item inside the ⋯.

**Option 1's header is 3 px shorter than today's at 1280 and 55 px shorter at 412**, while carrying
one more visible button. The series at 1280 is the clearest case: **79 px against today's 129**, and
it is the one frame that draws the brief's sketch exactly — `‹ Library · Title …… [Pull from TMDB]
[Save & sync ▾] [⋯]` on one row, facts on the next.

## 3 · Clicks and taps from page load

**The click counts are nearly identical across the options. That is the point, and it is why the
right-hand column matters more than the numbers.** The difference this round makes is not depth, it
is whether the thing is *visible* and whether reaching it costs a scroll.

### 1280 px

| | `today` | Opt 1 | Opt 2 | Opt 3 |
|---|:--:|:--:|:--:|:--:|
| Pull from TMDB | 2 (*Re-pull ▾ → From TMDB*) | **1** | **1** | **1** |
| Save & sync | 1 | 1 | 1 | 1 |
| Save → disk | 2 | 2 | 2 | 2 |
| Refresh → Metadata & artwork | 2 | 2 | 2 | 2 |
| From Jellyfin… | 2 | 2 *(+ a scroll inside ⋯)* | **1** | 2 |
| Open in Jellyfin | 2 | 2 | 2 | 2 |
| **visible without opening anything** | Refresh, Save & sync | **Pull from TMDB, Save & sync** | Pull from TMDB, Save & sync, Refresh, Links, From Jellyfin… | Pull from TMDB, Save & sync, Refresh, Links |

### 412 px

| | `today` | Opt 1 | Opt 2 | Opt 3 |
|---|:--:|:--:|:--:|:--:|
| Pull from TMDB | 2 **+ a scroll to the bottom of the ⋯** | **1** | **1** | 2 (first item of ⋯) |
| Save & sync | 1 | 1 | 1 | 1 |
| Save → disk | 2 | 2 | 2 | 2 |
| Refresh → Metadata & artwork | 2 | 2 | **2 + a sideways scroll** | 2 |
| From Jellyfin… | 2 | 2 | **1 + a sideways scroll** | 2 |
| Open in Jellyfin | 2 | 2 | **2 + a sideways scroll** | 2 |
| **visible without opening anything** | Save & sync | **Pull from TMDB, Save & sync** | Pull from TMDB, Save & sync *(the rest is off the right edge)* | Save & sync |

Today at 412 is the owner's sentence, measured: *From TMDB* is the **last item** of a ⋯ that is
728 px tall in a 915 px screen, under five External-links items and six Refresh items, and its
sub-line is cut by the menu's own bottom edge. The frame `titlehead-today-film-412-menu-dark.png`
shows it.

## 4 · The facts line

At 1280 it is **one line, 28 px tall**, on both the film and the series. At 412 it is **three lines,
88 px** on the film and **two, 59 px** on the series.

**The brief asks for at most two at 412, and with every fact visible that is not reachable.** The
arithmetic, measured rather than estimated — the seven facts at 412 are 109 + 94 + 194 + 54 + 111 +
41 + 164 = 767 px of content in a 380 px line. Two lines needs ≈ 700 after gaps. Three is the floor.

**The one exception this round proposes**, and the only thing in the round that moves a visible fact:
at ≤ 640 px the seeding pill drops its `.sd-sub` — **`· 2 trackers`** — and keeps `2 torrents ·
paused`, which is the state that matters on a title page (it is what blocks a track edit). The
tracker count is one tap away in the Seeding tab, where the whole cross-seed table lives. That is
74 px of a 380 px line for a number that changes nothing you can do here. It takes the line from four
rows to three.

**A second exception would reach two lines and I do not propose it:** dropping the `AUDIO` and
`SUBTITLES` word labels (96 px) leaves two flag groups with nothing to tell them apart. If Bárður
wants two lines, that is the decision to take, and it is his.

**Nothing else moves behind a tap or a hover.** What changes is loudness: a fact that is not a
warning loses its pill — no fill, no border, no horizontal padding, `--ink-soft` ink — and colour is
left on exactly three things: *No TMDB match*, *🔒 Match locked* and the seeding pill.

**Two deliberate exceptions to the quieting, both named rather than smoothed over:**
- **The `.cert` chip keeps its colour.** Its tier colour (`lvl-0`…`lvl-4`) is a shipped signal and
  its three declarations are guarded by `check-mobile-css.sh` after DEB-6461. Quieting it would mean
  overriding a guarded component to make a line look calmer.
- **The IMDb wordmark keeps its yellow.** It is a brand mark and the pill is a *link to imdb.com*,
  which the brief says stays. The pill *around* it goes.

**One fact is added:** `🔒 Match locked`, beside the match state, in the `locked` state only. Today a
locked match is visible only as a greyed Re-pull item's reason and in the Identity card — and it is
the reason the round's main button is disabled, so it has to be a fact. An addition, not a removal.

## 5 · The CSS, and the build brief

`round.css` is the whole proposal, written as the promotion it would be, with the reason beside every
rule. **All of it is the `.pb-*` block in `design/app/app.css`**, directly under the DEB-8242 (FR-5)
block it extends. **Nothing belongs in `wf.css`:** every selector is about a title page's header, and
`.pagebar` is every page's header — the same reason FR-5's rules are keyed on `:has(.pb-more)`.

Unscoped in `round.css` = the promotion as written (`.pb-facts`, `.pb-why`, `.pb-tmdb`, the label
swap). The `body.o1` / `o2` / `o3` scopes exist only so one render draws three options.

### What has to change in the Kotlin — `MediaDetail.kt`, the `.pagebar` block at ≈ 790

An inline `style=` beats any stylesheet, so a rule whose blocker is not removed in the same commit
does nothing. There are **no blocking inline styles in this header** except `#size-pill`'s
`font-size:.75rem` and `#seeding-pill`'s `display`/`cursor`, and neither is blocked by anything
proposed here. The work is structural:

| # | Today | Becomes |
|---|---|---|
| 1 | the seven chips are seven direct `.pagebar` children | **one `<div class="pb-facts">` wrapping all seven**, emitted *after* the actions. This is the whole reason the header can be two rows. |
| 2 | `<span class="menu-wrap pb-repull" id="repull-menu">` + its two items | the two items stay in the ⋯ (`repullItemsHtml(item, withIds = …)` already draws them twice); the menu-wrap goes |
| 3 | — | **new**: `<button class="btn pb-tmdb repull-tmdb" id="repull-btn">` with `<span class="mi-ic">⟲</span>` and the two labels. It carries **`repull-tmdb`**, the class the existing handler is already wired to, so the handler is reused. The `id` moves here and is **removed from the menu copy** — no id twice (DEB-8242 FR-5). |
| 4 | — | **new**: `<div class="pb-acts">` wrapping *Pull from TMDB*, the save split and the ⋯. §6.1 is why. |
| 5 | — | **new**: `<div class="pb-why" id="pb-why">` after `.pb-acts`, rendered only when a control is disabled, carrying the same sentence as that control's `title=` |
| 6 | `<span class="menu-wrap pb-links" id="links-menu">` and `<span class="menu-wrap pfx pb-refresh" id="refresh-menu">` | both go; their items are already drawn inside the ⋯ (`externalLinksItemsHtml`, the Refresh section). **`#refresh-menu-body` moves inside the ⋯'s Refresh section** — see the warning below. |
| 7 | `Save & sync to Jellyfin ↻` as a text node | `<span class="pb-lab-full">Save &amp; sync to Jellyfin ↻</span><span class="pb-lab-min">Save &amp; sync ↻</span>` (CSS cannot change text) |
| 8 | the *no match* case has no button | `Find TMDB match…` / `Find match…`, wired to the existing *Find / fix match…* dialog — **owner's open question, §8** |
| 9 | `app.css`'s FR-5 block | `.pagebar > .pb-more:not(.pb-desk) { display: none }` and `.pb-more .pb-sect { display: none }` are **deleted**; `.pagebar > .pb-more { order: 1 }` becomes `order: 2` on `.pb-acts`' children. Four FR-5 selectors are re-keyed one level in because ⋯ now lives inside `.pb-acts` — they are written out in `round.css` beside the reason. |

⚠ **Two things the build must not get wrong, both already paid for once:**
- **`pfx` / `pf-menu` go on the ⋯'s Refresh SECTION, never on the ⋯ menu itself** — the ⚠ at the end
  of app.css's `.pb-*` block, and the reason every External-links label once drew pushed hard right.
- **`MediaDetail.kt:3431–3437` fits the Refresh menu by measuring `#refresh-menu-body`'s own parent.**
  Once that list lives inside the ⋯ its parent is no longer the element it sits in. At ≤ 640 px the ⋯
  is pinned to the viewport and needs no fitting; at ≥ 641 px this round caps it instead
  (`max-height: calc(100vh - 170px)`), so **that measuring code can go**.

## 6 · Seven defects the pictures and the measurements caught, all in this round's own drawing

None is visible in markup and no fence can see any of them. Each is fixed, and `round.css` carries
the reason beside the rule.

1. **The three actions drew as two separate groups at 1280.** Left as three `.pagebar` children, the
   `.spacer` pushed *Pull from TMDB* to the right edge and *Save & sync* + ⋯ wrapped to a line of
   their own **at the left**, reading as two unrelated controls. Fixed with the `.pb-acts` wrapper,
   which wraps as a unit and keeps `margin-left: auto`.
2. **The reason sentence drew as three columns at 412.** `.pb-why` was a flex row, so every text run
   around the link became its own anonymous flex item: *"The match is locked, so a pull would change
   nothing — use"* · *"Find / fix match…"* · *"to re-enable it."*, each wrapping in its own column.
   A sentence with a link in it is a paragraph. `display: block`.
3. **`nomatch` at 412 scrolled the page sideways by 1 px** and clipped the ⋯. A `.btn` is
   `white-space: nowrap`, so its min-content width *is* its label and `flex-shrink` cannot touch it.
   Fixed by a shorter phone label (*Find match…*) plus `flex-wrap` and a row gap as the net that
   stops the next long label doing it again.
4. **A disabled primary did not look disabled** — and this one is a defect in the page *as it ships*:
   there is **no `:disabled` rule anywhere in `wf.css` or `app.css`**, so today's *Save & sync to
   Jellyfin ↻*, disabled because NFO writing is unavailable, keeps its full gradient and its purple
   glow. Fixed for this header; whether `wf.css` should carry `.btn:disabled` for the whole admin is
   in §8.
5. **The desktop ⋯ opened 224 px wide** and wrapped *Metadata & artwork* over two lines.
   `.pb-more .menu-item { white-space: normal }` is in app.css **outside any media query** — FR-5
   needed it inside the phone's capped ⋯ — so with `.menu`'s `min-width: 224px` and nothing pushing,
   that is exactly the width it took. A floor and a ceiling at ≥ 641 px.
6. **The ⋯ ran off the bottom at 1280 × 800** with the Re-pull section unreachable — the same defect
   FR-5 fixed one width down, and the same answer: a cap and a scroll.
7. **At 375 the ⋯ dropped onto a row of its own**, 44 px of screen for three dots. The row needed
   373 px of min-content in 339. The `⟲` glyph is the one thing in it that carries no meaning (the
   label says what the button does), so at ≤ 400 px it goes; the gap and the side paddings tighten at
   every phone width, because at **412 the row measured 376 px of content in a 376 px line** — it fit
   by nothing at all, and the first translated label would have wrapped it.

**Plus one in Option 2, which is why it is not the recommendation** — see §7.

**And two harness races, written down because the build has the same two:** `round.css` is appended
as a `<link>`, so anything that reads layout or computed style on first run answers for the page
*without* the round. It silently gave Option 2 no edge fade at all and opened Option 3's Refresh menu
instead of its ⋯. **The two `more-l`/`more-r` lines in the Kotlin have to run after layout** for the
same reason.

## 7 · Option 2 and Option 3, and what each one costs

**Option 2 — the toolbar.** On desktop it is the most honest of the three: nothing is hidden, and at
1280 the header is 141 px. Two things stop it being the recommendation, and both are drawn:

- **At 412 and 375 the toolbar is a sideways scroll, and the two actions you keep are the only two
  you can see.** *Refresh*, *External links* and *From Jellyfin…* are past the right edge behind the
  fade. That is the same hiding the owner complained about, moved onto a different control.
- ⚠ **A dropdown opened from inside a sideways-scrolling strip is off-screen and masked.** The
  `menu` frame at 412 has the Refresh menu **open** and you cannot see it: it is positioned at
  x = 373 of a 412 px screen and clipped by the toolbar's own `mask-image`. A menu cannot live inside
  a scroll container without being lifted to the viewport the way FR-5 lifts the ⋯ — which would
  mean rebuilding, inside Option 2, the thing Option 1 already has.
- **Removing the ⋯ silently turns FR-5 off.** Every phone rule the DEB-8242 promotion wrote is keyed
  on `.pagebar:has(.pb-more)`. With no ⋯ in the document, the title came back at 2 rem over two wide
  lines and the `.spacer` ate the line again. Re-keyed on `.pb-tools` in this round; a promotion of
  Option 2 would have to **change that selector in app.css**, which is a change to shipped behaviour
  on three pages.
- It also overflowed the document at 1024 px until `flex-wrap: wrap` was added for the pointer
  widths.

**Option 3 — the minimum.** It does what it promises and nothing more. *Pull from TMDB* becomes a
real button at 1280 and *Refresh* stops being a second primary. But **the phone is unchanged**:
the header is still 332 px of chips, *Pull from TMDB* is still an item in the ⋯ (first, now, instead
of last), and the chip wall the owner called cluttered is untouched at every width. Its header at
1024 is the tallest of the three (177 px) because the chips still interleave with the actions.

## 8 · What is still open — for Bárður, not decided here

1. **The owner's question (his, from the investigation): a title with no TMDB match.** Drawn both
   ways at 412, light and dark: `…-412-nomatch-…` is **Find TMDB match…**, live, opening the existing
   *Find / fix match…* dialog; `…-412-nomatch-disabled-…` is **Pull from TMDB**, disabled, with its
   reason under the row. The first is the recommendation and the investigation's; both are pictures
   now, so the card can show them side by side.
2. **The facts line is three lines at 412, not two** (§4), with one proposed exception. Accept three,
   or take the second exception (the `AUDIO` / `SUBTITLES` labels)?
3. **Should `wf.css` gain a `.btn:disabled`?** There is none today, which means every disabled button
   in the admin paints as live — not only this header (§6.4). This round fixes it inside `.pb-acts`
   only. A system-wide rule is a change to every page and is not a design round's call.
4. **Option 1's ⋯ needs a scroll to reach *From Jellyfin…* at 1280 × 800** — the menu is 630 px capped
   and the three sections want about 700. The alternative is re-ordering the sections (Re-pull above
   Refresh), which contradicts the brief's stated order. Left as the brief says, and flagged.
5. **The spec impact the investigation already lists** is unchanged by what was drawn: a new
   `<slug>.md`, a dated amendment to `an-admin-title-page-on-a-phone-uses-the-whole-width.md` FR-5
   (the phone action row, the ⋯ order **and the four re-keyed selectors**), a dated amendment to
   `processing-runs-as-nine-features.md` FR-10.1 (*Refresh ▾ in the title's header* moves into ⋯),
   and new `check-mobile-css.sh` lines for every rule in `round.css`.

## 9 · Seen in the header, not fixed here

Each is real, each is outside this round's question, and none is touched.

- **`.imdb-votes` (`12K`) is `--ink-dim`**, which is ~1.75 : 1 on the light theme — the same defect
  class DEB-2921 fixed for `.ep-added` and DEB-8271 FR-2 for `.ts-v .ago`. It is now the dimmest thing
  on a line whose whole job is to be readable at a glance. One declaration, one `[data-theme="light"]`
  override, and it belongs to whoever owns `.imdb-pill`.
- **`.af-label` has the same problem** and this round *does* quiet it inside `.pb-facts` only
  (`--ink-dim` → `--ink-soft`). Outside the facts line it is unchanged.
- **The owner's screenshot shows the seeding pill running off the right edge at ~1360 px. I could not
  reproduce an overflow:** at 1280 with the brief's data the pill *wraps* to the next line and
  `scrollWidth` stays 1280. Either his window was narrower than the pill's wrap point allows, or his
  pill is longer than the stand-in (more trackers, an active seed). It is a real symptom with a cause
  this round did not find, and Option 1 removes the conditions for it either way.
- **The title is an `h2` with no `.pagebar` rule above 640 px.** `.pagebar h1 { font-size: 2rem }`
  does not reach it, so it arrives at the browser default and a long title fills the row on its own —
  which is why the actions take a second row at 1280 on the *film* and not on the *series*. FR-5
  already drops it to 1.45 rem at ≤ 640; above that it is unowned.
- **The Refresh menu's contents are server-pushed** (`MediaDetail.kt:3417`). The round draws
  processing FR-10.1's list for a title; the *shape* is the shipped one.

## 10 · Frames

50 PNGs in `png/`, 2× on the phone frames, 1× at 1280 and 1024, every one clipped to the first
screen, named `titlehead-<option>-<page>-<width>-<state>-<theme>.png` as the brief asks, so the
owner's card is built from the names.

- `<option>` — `today` (the page as it ships, dark), `opt1` (recommended, **light and dark**),
  `opt2`, `opt3` (dark).
- `<page>` — `film`, `series`.
- `<state>` — `normal`, `locked`, `nomatch`, `nomatch-disabled`, `pulling`, `nfooff`, `menu`.

**What `menu` opens is the menu that answers "where did everything else go", and it differs by
option** — `today` at 1280 opens **Re-pull ▾**, because that is where *Pull from TMDB* lives today and
it is the two clicks the owner is comparing against; `today` at 412 opens the shipped ⋯; Options 1
and 3 open their ⋯; **Option 2 opens Refresh ▾ from its toolbar, and the picture shows nothing,
which is the finding** (§7).

## 11 · What this round did not carry

`real-markup.html` omits the left rail, the Metadata column, the Trailer / Checks / Timestamps cards
and the eight `display:none` banner mounts that are not the one under test. The tab strip and one
banner are kept, because they are what the header pushes down. Nothing omitted is a `.pagebar` child
or changes a measurement above.

The film keeps its IMDb rating and year in the `nomatch` frames, which a genuinely unmatched title
might not have. That is deliberate: holding the data identical is what makes the states comparable.

Nothing named in `design/PROCESS.md`'s never-landed list turned up in this round's inputs.
