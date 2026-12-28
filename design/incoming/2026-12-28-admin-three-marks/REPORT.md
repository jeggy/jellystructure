# Three admin marks — report

A focused field; the scan dock and the drawer on a phone; a hidden channel row on the desktop
lineup. Product design, admin. Drawn through the shipped `wf.css`, `app.css` and `dashboard.css`
(linked, not copied). Every frame in light and dark. 70 PNGs, rendered with
`scripts/render-design.sh` and measured from the DOM with `probe.mjs` (Chromium 149, the repo's
Playwright image, `--network none`).

Files: `frames.html` (every frame, `?w=375|412|1280&theme=light|dark`), `marks-data.js` (every
stand-in), `marks-kit.js` (the shipped markup), `marks-round.css` (canvas `rnd-*` plus each option's
candidate rules), `probe.mjs` (the measurements), `Three Admin Marks - Directions.html`.

How an option is drawn: one class on the frame's child (`.m3-fa`, `.m3-db`, …), and every candidate
rule is `:where(.m3-xx) <shipped selector>`, so it has the specificity it would have in
`wf.css`/`app.css`. The build drops the `:where()`. There are no parallel classes. `.rnd-f` stands for
keyboard focus and `.rnd-hov` for the pointer or finger. Both are (0,1,0), the same as the
pseudo-class each one stands for.

## Recommendations, in one line each

| part | recommended | build |
|---|---|---|
| focus | **B, a 2 px ring** (the brief leaned A) | CSS only |
| `:focus` or `:focus-visible` | `:focus-visible` (the reason in the brief does not hold; see Q1) | CSS only |
| dock | **A, starting collapsed** | CSS, plus one Kotlin line |
| drawer | **c**: b, plus the current row's bar unclipped | CSS only |
| lineup | **A, the phone's mark carried over** | CSS only |

## Part 1 · focus

**A** is the code-inputs look: a `--hi` border, a 3 px `--hi-soft` halo and `outline: none`. **B** is a
`--hi` border plus `box-shadow: 0 0 0 1px var(--hi)`, which is 2 px of `--hi` with no halo. Both are
drawn at every width.

PNGs:
- A: `marks-focus-a-specimen-{1280,412}`, `marks-focus-a-form-{1280,412}`,
  `marks-focus-a-filter-1280`, each `-light` and `-dark`.
- B: `marks-focus-b-specimen-{1280,412}`, `marks-focus-b-form-{1280,412}`,
  `marks-focus-b-filter-1280`, each `-light` and `-dark`.

**Why B over A.**
- B is 2 px of at least 3:1 all the way round in both themes. A's halo is 1.21 (dark) and 1.20
  (light) against a card, so it adds nothing you can measure, and in the light pictures A is visibly
  the weaker ring.
- The case for A was "already shipped once", and that turns out to be weak: **no element in the
  admin uses `.code-inputs`.** It is not in `src/` and it is not in any `design/app` page. The rule
  ships, but nothing uses it, so there is no live look for B to break.
- B's specimen moves `.code-inputs` and the lineup's two fields to match. A's specimen moves the
  lineup's two fields too (they gain the halo), because without that A's "one focus look" is not
  true.

**Q1 · `:focus` or `:focus-visible`.** The probe clicks the specimen's select with the mouse. In
Chromium 149 a **mouse-clicked `<select>` matches `:focus-visible`**, both in the round's page and on
an empty test page. So the reason the brief gave (that a clicked select doesn't ring) does not hold
here: the select rings while its list is open, and the specimen draws exactly that. Text inputs and
textareas match on a mouse click too. In this engine, then, `:focus-visible` and `:focus` look the
same for every field in this round. I still recommend `:focus-visible`: it costs nothing, and an
engine that applies the narrower rule gets it for free. I measured Chromium only, not Firefox or
WebKit.

**Q2 · an error field that takes focus.** No rule is needed for `.rec-bad`. `.field .input.rec-bad`
is (0,3,0) and the focus rule is (0,2,0), so the red border and halo already win, and focus adds
nothing. The specimen shows this. It holds only while the focus rule stays (0,2,0).
`.sch .input.bad` *does* need one line. It sets a red border and no shadow, so A's halo or B's ring
would draw `--hi` beside the red. The candidate takes the shadow off a focused `.sch …bad` field.

**Q3 · hover.** Left alone, as the brief asks: `.input:hover` still draws nothing. One build note
comes out of it. `.input:hover` is also (0,2,0), so **the focus rule must sit after it in `wf.css`**.
If it sits before, a field the pointer rests on while it has focus loses its focus border.

**The read-only `div.input`.** All seven boxes have no tabindex, so neither pseudo-class can match
them. They need no `:not(div)`, and the specimen shows them unchanged. The probe confirms it: after
a click, `focus: false` and `focusVisible: false`.

## Part 2 · the dock (≤ 640 px; desktop unchanged)

**Shipped defect, found while drawing: `#dock-stack` does not exist.** Shell.kt's `injectDock()`
appends `div#ambient-dock.dock` straight to `<body>`. No element in `src/` has ever had the id
`dock-stack`. So the `#dock-stack` rules in `app.css`, and `body.set-has-bar #dock-stack` in
`wf.css` (the rise above the save bar), match nothing. On a phone with the save bar up, the dock sits
**under** the bar: the dock is z-index 80 and the bar is 85. `marks-dock-now-settings-bar-375-*`
shows it. Both options aim the rise at `.dock` instead. That is CSS only:
`body.set-has-bar .dock { bottom: calc(12px + var(--set-bar-h, 0px) + 12px) }` for A, and
`24px + …` for B.

PNGs (each in `-light` and `-dark`):
- `marks-dock-{now,a,a-collapsed,b}-dash-375`
- `marks-dock-{now,a,a-collapsed,b}-dash-412`
- `marks-dock-{now,a,a-collapsed,b}-settings-bar-375`

The phone frames repeat the shipped `(pointer: coarse)` rules (see the canvas notes), so the dock's
chip is 36 px, as it is on a phone.

| | height at 375 | page left at 375 × 812 | vs the 120 px bottom padding |
|---|---|---|---|
| shipped | 150 | 11 px beside it; 638 px above it | 150 + 24 = 174, so 54 px of the page's end is under it |
| **A** | **150** | 12 px each side; 650 px above it | 150 + 12 = 162: **over 120**, so the last 42 px of the page sit under it |
| **A, collapsed** | **51** | 749 px above it | 51 + 12 = 63, fits |
| **B** | **47** | **108 px beside it** (145 at 412); 741 px above it | 47 + 24 = 71, fits |

With the save bar up (96 px): A rises to 120 px from the frame's bottom, A collapsed to 120, and B to
132. None of them overlaps the bar.

- **A** is CSS only, but expanded it is taller than the room the page leaves for it.
- **A, collapsed** is A plus **one Kotlin line**: below 640 px, `injectDock` starts the element as
  `dock collapsed` with the toggle reading ⌃. Every control is still one tap away.
- **B** needs **a Kotlin change**: below 640, a tap on the pill navigates to `/activity`, because the
  body's *open console ↗* is gone. B also loses the progress bar, and the toggle is hidden with the
  body it toggled. In `settings-bar` the pill sits over *Test connections*.

**Recommendation: A collapsed.** It is the smallest strip that keeps every control, and it fits the
page's padding. B is close in size, but it removes the bar and changes what a tap does.

Not fixed, and reported: the ⌄ toggle is a `.kbd` about 20 px across. That is under the 44 px touch
floor, and the coarse tier does not reach it.

## Part 2 · the drawer (light only; dark unchanged)

PNGs (each in `-light` and `-dark`): `marks-drawer-{now,a,b,c}-drawer-375` and
`marks-drawer-{now,a,b,c}-drawer-1280`.

- **a**: the tapped row becomes `rgba(20,22,32,.12)` in light. That is the theme's own ink, the ink
  `--line` and `--line-2` are made of. It composites to 1.28:1 over both the drawer's top and its
  foot, against dark's 1.25 / 1.43. Text on it is `--ink`, at 12.45:1.
- **b**: a, plus the current row's `--hi-soft` lifted from .16 to .26 in light, which is 1.34:1. In a,
  the tapped row out-fills the current one (1.28 against 1.19).
- **c**: b, plus `.app-side .nav-group-items { overflow: visible }`. **Shipped defect:** the current
  row's 3 × 22 px gradient bar sits at `left: -14px`, and the group's `overflow: hidden` clips it. So
  for 8 of the 11 rows, every row inside *Setup* and *Ravilo*, *Settings* among them, the bar is never
  drawn, in either theme. The brief's measurement ("carried mainly by the bar") assumes the bar is
  there. A collapsed group is `display: none`, so the clip does no work. c is CSS only and fixes it in
  every theme. **Recommended.**

Also reported: prod never sets `data-dir`, so the aurora gradient on `.app-side` is mockup-only, and
the live drawer is flat `--fill-2`. Both ends were measured anyway. The same 1.06 light hover sits on
`.group-label.group-toggle:hover`. It is not drawn here; the build may want the same line.

## Part 3 · the lineup (> 640 px; the phone unchanged)

PNGs (each in `-light` and `-dark`):
- shipped: `marks-lineup-now-lineup-9-1280`
- A: `marks-lineup-a-lineup-9-1280`, `marks-lineup-a-lineup-40-1280`
- B: `marks-lineup-b-lineup-9-1280`, `marks-lineup-b-lineup-40-1280`

Both options remove the fade.

- **A**: a hidden row gets a 3 px dashed `--ink-soft` rule (5 px on, 4 px off) on its first cell.
  - It is drawn as a background, not a border, because under `border-collapse` a border would shift
    every row's first column.
  - A new-and-hidden row carries the rule as well, at full strength, as the phone's dashed card edge
    does.
  - A removed row gets a solid 3 px rule. In light the rule must be the light bad ink `#ad3528`
    (5.56:1), not `--bad` (2.40:1 on the wash).
  - `.ltv-gone-say` is shown above 640 too. Its cost: the Status cell wraps the badge over
    *Remove from layout*, and that row grows by about 15 px.
- **B**: `--ink-soft` on the number, the name and the category, and a grayscale logo, all under
  `:not(.new)`. At 40 rows the switch is the only strong cue, and the dimmer text barely separates
  the rows. In B, the removed row is today's wash at full ink, which is 1.15 / 1.10 against the card.
- **A is recommended:** at 40 rows the dashed column picks the hidden rows out at a glance, in both
  themes.

## Contrast, re-measured

Every value is dark / light. A translucent colour is composited over the real surface: the card is
`--card-bg` over `--bg` (#282c39 / #fbfbfd).

**Part 1 · focus**

| pair | dark | light |
|---|---|---|
| resting `--line-2` edge vs field / vs card | 1.56 / 1.40 | 1.40 / 1.47 |
| `--hi` vs field | 3.93 | 3.61 |
| `--hi` vs card | 3.53 | 3.81 |
| `--hi` vs page | 4.50 | 3.46 |
| A's halo over card | 1.21 | 1.20 |
| A's halo vs `--hi` | 2.92 | 3.17 |
| `.rec-bad` `--bad` edge vs field | 5.68 | **2.50** |
| placeholder (UA default `#757575`; `wf.css` has no `::placeholder`) | **3.36** | **4.22** |

B's ring is `--hi`, so it carries the `--hi` numbers above, at 2 px instead of 1.

**Part 2 · drawer**

| pair | dark | light |
|---|---|---|
| hover `--fill-3` vs top / foot (shipped) | 1.25 / 1.43 | 1.06 / 1.01 |
| current `--hi-soft` (shipped) | 1.22 | 1.19 |
| a: light hover vs top / foot | — | **1.28 / 1.28** |
| a: ink on the light hover | — | 12.45 |
| b: light current vs top / foot | — | **1.34 / 1.33** |
| b: `--acc-ink` icon on it | — | 4.55 |
| b: ink on it | — | 11.86 |

**Part 3 · lineup**

| pair | dark | light |
|---|---|---|
| shipped hidden name (.5 fade) | 4.07 | 3.22 |
| shipped *Hidden* (.5 fade) | 2.43 | 2.12 |
| shipped removed name (.55 fade) | 4.60 | 3.84 |
| full ink on a field | 11.85 | 15.92 |
| *Hidden* in `--ink-soft` on the card | 5.35 | 5.77 |
| `--ink-soft` on the hovered row | **4.42** | 4.80 |
| A: dashed rule vs card | 5.35 | 5.77 |
| A: dashed rule vs hovered row | 4.42 | 4.80 |
| A: removed rule vs wash | 4.44 (`--bad`) | 5.56 (`#ad3528`; `--bad` would be 2.40) |
| A: `.badge.bad` ink on the wash | **4.26** | 4.87 |
| B: name / category in `--ink-soft` on a field | 5.95 | 5.47 |
| B: number in `--ink-soft` on the card | 5.35 | 5.77 |
| B: number in `--ink-soft` on the hovered row | **4.42** | 4.80 |
| removed wash vs card | 1.15 | 1.10 |

My shipped-fade numbers differ from the 12-11 lineup round's (4.41 / 2.96 and 2.55 / 2.08). I
composited the faded `<td>` over `--card-bg`-over-`--bg`, and its figures look taken over another
surface. Either way, all four are under 4.5.

## Dim inks and marks found (reported, not fixed)

1. The placeholder is the UA default: 3.36 (dark) / 4.22 (light) on a field.
2. `--ink-soft` on the lineup's hover tint is 4.42 in dark. That is *Shown* / *Hidden* on the hovered
   row, and the number in B.
3. `.badge.bad` on the removed wash is 4.26 in dark. This is shipped on the phone's removed card
   today.
4. `--bad` used as an edge in light is under 3:1:
   - `.rec-bad` border, 2.50
   - `.sch .bad` border, 2.50
   - the phone's removed card edge, 2.40 on its wash
   - against a card, 2.64

## Shipped defects found

1. `#dock-stack` is not in the DOM. The dock never rises above the save bar; it sits under it (above).
2. `.nav-group-items { overflow: hidden }` clips the current row's bar for 8 of the 11 rows (above).
3. `.code-inputs` has no element anywhere.
4. `data-dir` is never set in prod. The aurora drawer gradient is mockup-only.
5. The shipped dock shows only the file's basename (`substringAfterLast('/')`). The drawing carries
   the brief's full path. Either way it is one ellipsised line, so the height is unaffected.

## Class names and collisions

New names: `.m3-fa`, `.m3-fb`, `.m3-da`, `.m3-db`, `.m3-wa`, `.m3-wb`, `.m3-wc`, `.m3-la`, `.m3-lb`
(option scopes), and the canvas classes `rnd-*` (`rnd-in`, `rnd-f`, `rnd-hov`, `rnd-clicked`,
`rnd-coarse`, `rnd-setbar`, `rnd-cut`, `rnd-mini`, `rnd-spec`, `rnd-srow`, …). Every one was grepped
as a whole word across `design/**` (`incoming/` excluded) and `src/wasmJsMain` (`.css`, `.kt`, `.js`,
`.html`). **No collisions.** None of them promotes: the build writes the shipped selectors without the
scope.

## Canvas concessions

- `--blur: none`, and the dock painted with the flat `--card-bg`-over-`--bg` colour (#282c39 /
  #fbfbfd). Without its blur, the 74 % surface let the page's text read through. The live dock keeps
  its glass.
- `fixed` and `sticky` (the dock, the drawer, the top bar, the save bar) are `absolute` against the
  frame, which stands for the phone's screen.
- `(pointer: coarse)` cannot fire headless. The phone frames carry `.rnd-coarse`, which repeats the
  shipped coarse block's rules for the controls drawn, at the same values.
- Nav icons are empty slots, as in the touch-targets round.
- The phone specimen's one-cell lineup table is kept out of the phone card layout.
- Frame heights are rounded up to whole pixels (the shipped line height is 1.5). Every phone frame's
  `scrollWidth` equals its width (probe: 70 / 70).

## States, words, motion

- **Drawn:** each part's own states. Focused, error-focused, clicked and read-only fields. The dock
  expanded, collapsed and as a pill, with and without the save bar. The drawer's tapped and current
  rows. Lineup rows that are shown, hidden, new-and-hidden, removed and hovered.
- **Skipped:** loading, empty, offline and the longest string. They don't apply to these marks. No
  string changes, so there is no Danish or Faroese to add.
- **Words:** none are new. All are shipped or stand-ins.
- **Motion:** the shipped `transition: border-color .2s, box-shadow .2s` on fields, unchanged. Under
  reduced motion it jumps to its end value.

## Inputs

Nothing in the brief or the inputs was dropped. There was no `STATUS.md`, `specs/` or `scripts/`
content. No prod or demo capture was used: every value comes from the brief's stand-ins.
