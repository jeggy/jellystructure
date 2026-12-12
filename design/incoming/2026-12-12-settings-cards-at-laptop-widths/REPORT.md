# Settings at laptop widths — round report

Brief from Bárður (DEB-8306), out of DEB-8241. The age-rating row and the AI job card drawn inside
the **real** three-column Settings page at a 1280 and a 1440 window: `before` (the parent commit of
`fff385767`), `built` (today's `main`), and one proposed direction, `pointer`.

Package: `frames.html`, `laptop-data.js`, `laptop-canvas.css`, `laptop-pointer.css`,
`Settings At Laptop Widths - Directions.html`, `png/`.

## The pictures

**For the owner — eight frames.**

| | 1280 | 1440 |
|---|---|---|
| `before` (dark) | `laptop-before-1280.png` | `laptop-before-1440.png` |
| `before` (light) | `laptop-before-1280-light.png` | `laptop-before-1440-light.png` |
| `built` | `laptop-built-1280.png` | `laptop-built-1440.png` |
| `pointer` *(recommended)* | `laptop-pointer-1280.png` | `laptop-pointer-1440.png` |

The AI job card, 1280, no option asked for: `laptop-ai-before-1280.png`,
`laptop-ai-built-1280.png`.

**Diagnostics, not the owner's pictures.** `laptop-columns.png`, `laptop-before-overflow.png`,
`laptop-row-height.png`, `laptop-row-height-pointer.png`, `laptop-pointer-fit.png`.

## Does `pointer` keep every name whole at 418 px?

**Yes, with 150 px to spare.** Each of the ten catalog regions was put first in the cascade (so it
also carries *shown by default* on line 2) and the narrowest `.rc-list` width at which its whole
name stays on one line beside the three 24 px buttons was bisected to the pixel, after
`document.fonts.ready`:

| | needs |
|---|---|
| GB · United Kingdom | **268 px** ← the widest |
| US · United States | 250 px |
| NL · Netherlands | 245 px |
| DE · Germany | 239 px |
| DK · Denmark | 237 px |
| SE · Sweden | 231 px |
| NO · Norway | 229 px |
| FR, IE, IS | 227 px |

The list is 418.0 px at a 1280 window. `(pointer: fine)` read `true` in the render, which the
readout prints, so the pictures are the media query's own work and not a canvas class.

## Collisions with shipped classes

**None that bite, and six deliberate overrides.** `laptop-pointer.css` introduces no new class
name: every rule is `.rc-item`, `.rc-grip`, `.rc-btn`, `.rc-actions`, `.rcp-head` or `.rcp-more`,
and each one answers a rule of **equal** specificity inside wf.css's own
`@container rclist (max-width: 679px)` block. It therefore has to come **after** that block in the
file — which is where wf.css's own comment already says this family lives, and for the same reason.
Two notes for whoever promotes it:

- `.rc-item > .rc-actions { order: 2 }` has to keep the child combinator. A bare `.rc-actions`
  loses to the desktop restore's `.rc-item > .rc-actions { order: 8 }` and the buttons land on a
  third line — the defect the source round's second render found.
- `.rc-item .rc-grip` answers wf.css's `.rc-item:active .rc-grip, .rc-grip { display: none }`. The
  heavier of that pair is the one that has to be beaten, so both selectors are restated.

`laptop-canvas.css` has exactly one rule that is not cosmetic — `.rnd-nocq { container-type: normal;
container-name: none }` — which switches the container **off** for the `before` list. That plus the
flat markup is the whole of `fff385767^`: the promotion appended 208 lines and deleted nothing
(`git show --stat fff385767`), so there is nothing else to undo.

## What the real three-column page showed that the bare-card round did not

1. **The rig reproduces DEB-8267's column widths to the tenth** — 418.0 / 578.0 / 738.0 / 866.0 at
   1280 / 1440 / 1600 / 1920. Sjúrður's figures hold.
2. **The amendment's two *window* thresholds are both wrong.** Bisected over whole window widths:
   the age-rating row is narrow until **1542 px** (the amendment says “about 1580”) and the AI card
   until **1494 px** (it says “about 1460”). The AI one is out by 34 px because an `inline-size`
   container query reads the **content** box, so `.aim-box`'s own 16 px padding and 1 px border come
   off before the 598 px question is asked. Bárður's to correct in the spec; nothing in the build
   depends on either sentence.
3. **`before` at 1280 overflows the card, not just the column.** Row 1 overruns its 418 px list by
   124 px and draws *shown by default* and ▲ ▼ ✕ **outside the card, on the page background** —
   `.rc-item` and `.card` both have `overflow: visible`. Rows 2–5 fit, by 2 px. A bare-card frame at
   922 px could not show this at all.
4. **`before` at 1440 is not broken.** Every row is one line (only row 1's chips take a second) and
   nothing overruns. So option C's two lines are a straight regression at 1440, where the flat row
   was fine — which is the part of the decision the first round's 1280 frame hid.
5. **The chips are what makes `before` tall, not the text.** `.rc-scale` is the only child that may
   shrink, so at 418 px it collapses to one chip per line and row 1 becomes 127.2 px tall against
   83.5 at 1440. The 680 px switch width is a *max-content* figure and is not what any of these rows
   actually occupy; the overflow readout labels its column *row occupies* for that reason.
6. **At 1440 `built`'s line 1 is mostly empty** — about 380 px between *United Kingdom* and the ⋯,
   because the ⋯ is pushed to the right edge of a 578 px line. It reads as a row missing its
   controls rather than a row that chose a menu.
7. **The ⋯ is the faintest thing on the row.** `var(--ink-soft)` at `.82rem` in a 44 × 44 box with
   no border; at 1× on a laptop it is three grey dots in a lot of space. Shipped, not introduced
   here, and it is the one control the row now has.
8. **The glyph in both earlier rounds' pictures was the wrong character.**
   `design/incoming/2026-12-11-settings-cards-on-a-phone/` and `…/2026-12-12-settings-phone-promotion/`
   both emit `&#10239;` (U+27FF, LONG RIGHTWARDS SQUIGGLE ARROW) for the drag grip; `Settings.kt`
   sets `"⠿"`, U+283F, `&#10303;`. The squiggle is wider, so the promotion rig's per-region table is
   a few pixels generous on every row — not enough to move the 680 px switch width, which is set by
   the chips and the *shown by default* pill, but the numbers are not exact. Only the magnified
   picture showed it: at 1× the squiggle passes for a grip. This round draws U+283F and its own
   figures are with the correct glyph.
9. **Light theme:** the code chips (`var(--ink-dim)` on `var(--fill-2)`) are very faint on the
   light `.rc-item.top` fill, in `before` and `built` alike. Shipped, outside this brief, and worth
   its own look some day.

## Canvas concessions, per PROCESS.md

`--blur: none` on every frame (the live admin keeps its glass); the aurora redrawn inside each
frame because `body::before` is `position: fixed`; the sidebar stretched to the frame because the
live rail is `height: 100vh`, which a frame does not have. Every SVG id is minted from a counter.
No `content-visibility`, no `backdrop-filter`, no blur, no animation.

## Dropped from the round's inputs

Nothing. The brief carried no `STATUS.md`, nothing under `specs/research-reports/`, nothing under
`scripts/` and no `CLAUDE.md`, and it named no phase number and no number for the drawing to carry.
Every string literal in the package was read: the `config.toml` preview column is invented and its
only addresses are the Docker service names `jellyfin` and `radarr` and `localhost`; there is no
library title, no filename, no real host, no key and no network reference anywhere in the round.

## Still open

- **The owner's choice** between `built` as it stands and `pointer`. Bárður's card.
- **The amendment's 1580 / 1460** → 1542 / 1494.
- **If `pointer` is adopted:** FR-5's “pixel for pixel above the switch width” needs a sentence for
  what a mouse draws below it, and `check-mobile-css.sh` needs a line per promoted rule (the
  promotion gate's item that DEB-8241's own promotion left against DEB-8265).

## Rendering

`scripts/render-design.sh`, six runs, all at `--viewport 1540x2000 --all '.rnd-frame,.rnd-read'`:

```
?w=1280&opt=ab              ?w=1280&opt=ab&theme=light     ?w=1280&opt=pointer
?w=1440&opt=ab              ?w=1440&opt=ab&theme=light     ?w=1440&opt=pointer
?w=1280&ai=1
```

The render viewport is **not** the window width: each frame carries its own width and every
viewport media query this page answers to (980 px sidebar → drawer, 640 px rail → tab strip) is far
below both, so one viewport wide enough to hold a 1440 px frame gives frames identical to six
separate runs. The switch itself is a container query and reads the list, not the viewport.
