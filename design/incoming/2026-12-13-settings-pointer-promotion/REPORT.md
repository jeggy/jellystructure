# FR-3a promoted — a mouse keeps ▲ ▼ ✕ and the drag handle on the narrow age-rating row

Promotion from Bárður, out of DEB-8241. Owner decision 2026-12-13 (`a2ddfb8b`); the spec is the
2026-12-13 amendment in `specs/requirements/settings-age-ratings-and-ai-fit-a-phone.md` (`eb0bd7b12`),
FR-3a. Source round: `design/incoming/2026-12-12-settings-cards-at-laptop-widths/` (DEB-8306).

This is the promotion commit, not a design round: **one hand-made edit to `design/app/wf.css`,
plus this rig.** Nothing was deleted, no file was copied over another, and no `scripts/` file and no
Kotlin was touched — `check-mobile-css.sh`'s line per promoted rule is Sjúrður's follow-up, as the
task says.

## What landed, selector for selector

Eight rules, in one `@container rclist (max-width: 679px) { @media (pointer: fine) { … } }` block
**appended after** wf.css's existing `@container rclist` block and **before** `.rcp-mi.dis`:

| selector | declarations |
|---|---|
| `.rc-item` | `cursor: grab` |
| `.rc-item:active .rc-grip, .rc-item .rc-grip` | `display: inline` |
| `.rc-item .rcp-more` | `display: none` |
| `.rc-item > .rc-actions` | `display: flex; order: 2` |
| `.rc-item .rc-btn` | `width: 24px; height: 24px; border-radius: 6px; font-size: .74rem; line-height: normal` |
| `.rc-item` | `padding: 10px 12px` |
| `.rcp-head` | `min-height: 0` |

Both things the source round's report asked the promoter to keep are kept: the **child combinator**
in `.rc-item > .rc-actions` (a bare `.rc-actions` loses to the desktop restore's `order: 8` and the
buttons land on a third line) and the **restated `.rc-item:active .rc-grip`** (the heavier of the
pair that hides the grip is the one that has to be answered).

Two names are not the round's. `.rc-item .rcp-more` carries the two-class lift DEB-8267 put on every
`.rcp-*` rule, because **detail.css loads after wf.css** and repeats `.menu-wrap` at one class; the
round already wrote it that way and the rig below proves it still wins in the real order. And
`.rc-item .rc-btn` is the one deliberate specificity lift, called out in the comment: the narrow
block's 44 px square is a bare `.rc-btn`.

**Every stylesheet `src/wasmJsMain/resources/index.html` links after `wf.css` was read.** detail.css
is the only one that carries a `.rc-*`, `.rcp-*`, `.menu-wrap`, `.menu-btn` or `.menu-item` selector
at all (`app.css`, `seeding.css`, `metadata.css`, `segments.css`, `music.css`, `suggestions.css`,
`dashboard.css`, `versions.css`, `editions.css`, `support.css`, `processing.css`, `ai.css` carry
none), so the rig links `wf.css`, `app.css`, `detail.css` and nothing else.

## The rig

`frames.html` links the three production stylesheets **in the page's own order and no round
stylesheet at all** — the source round linked `laptop-pointer.css` for its `pointer` frames, and
that is exactly the difference between a re-render and a check. `data.js` is a verbatim copy of the
round's `laptop-data.js`; `canvas.css` is the round's canvas furniture with its one non-cosmetic
rule (`.rnd-nocq`, which switched the container query off for the `before` pictures) removed,
because this rig draws no `before`.

Each frame carries a readout that prints what `matchMedia` answered and compares ten computed
declarations against the layout that pointer should produce — so a picture rendered under the wrong
pointer **fails its own table** instead of passing quietly.

## The pictures

| | 1280 window (mouse) | 375 (coarse) |
|---|---|---|
| dark | `ratingrow-pointer-1280.png` | `ratingrow-pointer-375.png` |
| light | `ratingrow-pointer-1280-light.png` | — |

Diagnostics, not the owner's pictures: `…-readout.png` and `…-rows.png` for each.

Both 1280 readouts say `(pointer: fine) true` and **every declaration as FR-3a asks: yes**. The 375
readout says `(pointer: fine) false`, `(pointer: coarse) true`, and every declaration is the
**shipped option C** — 44 px ⋯, no ▲ ▼ ✕, no grip. All five rows keep their region name on one
line at both widths, with the buttons on line 1; row heights are 73.0 / 71.0 px at 1280 against
111.7 / 85.8 at 375.

## What only the picture showed

**The first 375 render drew the mouse layout on a phone — and its own readout, in the same PNG,
said `coarse`.** Grip and ▲ ▼ ✕ on a 375 px row with no ⋯: the exact opposite of what FR-3a does,
and it would have been reported as proof that the promotion was safe.

The cause is in the tooling, not in the CSS:

- **An element screenshot resets the pointer emulation.** Measured in this image in one run:
  before `locator('#…').screenshot()`, `(pointer: fine) = false` and `.rc-actions display = none`;
  immediately after, `(pointer: fine) = TRUE` and `display = flex`. `locator.screenshot()` and
  `page.screenshot({ fullPage: true })` both re-issue device metrics **without** the mobile flag and
  paint the capture in that state. A plain viewport screenshot does not. `render-coarse.mjs`
  therefore hides every other element, sizes the viewport to the target and shoots the viewport —
  and asserts the pointer again *after* every capture.
- **`clip` is not the way out either:** under `isMobile: true` Chromium applies a page scale factor
  and the clip rectangle is not in the element's coordinate space. The attempt wrote the whole
  document into a frame-sized PNG.
- **A mobile-emulated render needs the production `<meta name="viewport">`.** Without it Chromium
  lays out at 980 px and scales the page to fit; the 375 frame came back laid out at 980 and shrunk
  to 38 %. The rig now carries `index.html` line 5 verbatim.

Two smaller things the magnified pictures settled, neither a defect in the promotion:

- `.rc-grip` computes to `display: block`, not the `inline` FR-3a declares, because `.rcp-head` is a
  real flex container in this layout and a flex item is blockified. `inline` is still the right
  declaration — it is the shipped desktop value, where the head is `display: contents`.
- `.rc-list` reads **416.0 px** here against the round's 418.0. The 2 px is the rig frame's own
  `border: 1px` under global `box-sizing: border-box`; the round measured an unbordered off-canvas
  probe. Either figure is far below the 680 px switch.

And one thing that is shipped and outside this promotion, seen at 6× in the light frame: **the drag
grip and the code chips are the faintest marks on a light-theme row** — `var(--ink-dim)` on
`var(--fill-2)`. The source round raised the same class (its item 9) and it is still worth its own
look some day. The ⋯'s own faintness (its item 7) is unchanged on touch.

## The gate

1. `git diff --stat` — **one production file, `design/app/wf.css`, additions only, no deletion.**
2. `check-css-scoping.sh` green. `check-mobile-css.sh` green; **no line was added to it**, because
   the task assigns that, and the Kotlin tests, to Sjúrður's follow-up. The gate's item 2 is
   therefore **open against that task, not met here** — flagged, not skipped.
3. `check-deanonymization.sh` green on the staged tree.
4. Name check: nothing under `specs/`, `scripts/`, `.github/`, no `*.gradle.kts`, no `i18n/*.json`,
   no `STATUS.md`, no `CLAUDE.md`. Nothing arrived in the inputs that had to be dropped.
5. No new page-scoped CSS, so no `SCOPED_FILES` row is due.

Every string literal in the rig was read. The only addresses are the Docker service names
`jellyfin` and `radarr` and `localhost`, all inherited from the source round's invented
`config.toml` preview; no library title, no filename, no real host, no key, no network reference.

## Still open

- **`check-mobile-css.sh` needs a line per promoted rule** (the promotion gate's item 2). Left
  against DEB-8241's follow-up with the Kotlin tests, per this task — the same item DEB-8241's own
  promotion left against DEB-8265.
- **FR-5's "pixel for pixel above the switch width"** still needs the sentence for what a mouse
  draws below it. Bárður's; the source round raised it as a condition of adopting `pointer`.
- **An element screenshot resetting the pointer emulation** is a trap in `scripts/render-design.mjs`
  the moment that script grows a touch flag. `render-coarse.mjs` is a prototype beside this round,
  per PROCESS.md; the permanent script is the engineer's.
