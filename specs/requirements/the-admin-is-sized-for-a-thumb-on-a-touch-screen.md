# The admin is sized for a thumb on a touch screen

Task: DEB-8244

> From the mobile audit (DEB-8238), measured at 412 px: `.btn.sm` is 28 px tall, a filter chip 29 px, a
> fold toggle 20 px, *Sign out* 52 × 18 px, a checkbox 13 × 13 px. Text fields use 13.4–14.4 px type, so
> iOS Safari zooms the page on focus.

## Scope

Admin frontend only: one touch tier in the shared admin CSS (`design/app/wf.css`, `design/app/app.css`), the
inline styles in the admin's Kotlin that stop it from reaching a control, and one guard line in
`scripts/check-mobile-css.sh`. No backend, no wire, no Ravilo client. Every admin page changes on a touch
screen. With a mouse, nothing changes.

Drawn in round DEB-8250 (`design/incoming/2026-12-11-admin-touch-targets/`: `touch-round.css` §2–§3 and
`REPORT.md`). The owner picked option **B** for chips on 2026-12-11 (decision `5ea34cdf`). The rules below are
that round's `.tt-touch` / `.tt-touch-b` rules, with the prefix dropped and moved under the media query. The
round's `rnd-*` classes are canvas scaffolding and promote to nothing.

This spec sets the admin's house size. Where the sibling phone rounds (DEB-8245 to DEB-8248) drew 44 px as a
stand-in, FR-1 is now the rule they cite.

## Requirements

**FR-1 — The touch tier.** Every rule in this spec lives in one `@media (pointer: coarse)` block. It is keyed
on the pointer, never on a width: a narrow desktop window keeps mouse density, and a tablet or a landscape
phone wider than 980 px gets touch sizes. `any-pointer` is not used, so a touch-screen laptop with a mouse
keeps the desktop. The block must win over every page stylesheet that sizes a control. `dashboard.css`'s
`.ov-act .btn.sm` (24 px) loads after `app.css`, so the block comes after the page CSS in load order, or
matches its specificity.

**FR-2 — 44 px targets.** Under FR-1, every tappable control's hit area is at least 44 px tall. Icon-only
controls are 44 × 44. Each value is a `min-height`, never a `height`: 44 is a floor, and a label that wraps may
grow. Using the shipped padding unless stated:

| Control | Touch rule |
|---|---|
| `.btn` | `min-height: 44px` |
| `.btn.sm`, and `.ov-act .btn.sm` | `min-height: 44px; padding: 5px 13px` |
| `.btn.btn-ico` (FR-3) | `width: 44px; min-width: 44px; padding: 0; justify-content: center; font-size: 1rem` |
| `.tabs2 a`, `.tabs2 span` | `min-height: 44px; display: inline-flex; align-items: center; padding: 0 6px` |
| `.usr-fold-btn` on its own line, `.usr-plusn` | `min-height: 44px` (fold button: `display: inline-flex; align-items: center`) |
| `.usr-intro .usr-fold-btn` | as above, plus `margin-left: 8px; vertical-align: middle` |
| `.seg span`, `.seg-pill button` | `min-height: 44px` (`.seg span`: `display: inline-flex; align-items: center`) |
| `.theme-seg button` | `height: 44px` |
| `.app-side a.nav`, `.app-side .group-label.group-toggle`, `.cmdk-pill` | `min-height: 44px` |
| `.toggle` | look unchanged (44 × 25). A `::before` hit area 44 px tall, centred vertically: `content: ''; position: absolute; left: 0; right: 0; top: 50%; transform: translateY(-50%); height: 44px`. It must be `::before`, because `.toggle::after` is the knob. |
| `.usr-ctl-lbl` with its checkbox | label `min-height: 44px; gap: 10px`; the box `width: 22px; height: 22px; flex: none; margin: 0`. The whole label is the target. |
| `#logout-btn` (*Sign out*) | a full-width row: `display: flex; flex: 1; align-items: center; min-height: 44px; margin: 4px -12px -11px; padding: 0 12px; border-top: 1px solid var(--line); font-size: .9rem; color: var(--ink-soft)`. Needs FR-6. |

**FR-3 — Icon-only buttons are marked.** Every `.btn` whose only content is a glyph (✎ ✕ ▲ ▼ ⋯ and the like)
carries the class `btn-ico` in the Kotlin that draws it. That includes the hero-row ✎ in `RaviloConfig.kt`. The
class has no rule outside the touch tier.

**FR-4 — Chips: 36 px to see, 44 px to hit** (owner's pick, option B). Under FR-1, `.chip` is
`min-height: 36px; padding: 4px 12px; position: relative`. A `.chip::after` carries the hit area:
`content: ''; position: absolute; left: -4px; right: -4px; top: 50%; transform: translateY(-50%); height: 44px`.
`.chip` has no `::before` or `::after` anywhere today; if one is ever added, this rule moves with it. The rule
reaches every chip that carries the class: the Dashboard's `.ov-chips`, Live TV's `.fchip`, and the Metadata
tag cloud (FR-6).

**FR-5 — 8 px between neighbours.** Under FR-1, adjacent targets are at least 8 px apart, in both directions
where they wrap: `.ov-chips { gap: 8px }`, the Metadata tag cloud `gap: 8px` (FR-6), `.usr-d-act { gap: 8px }`,
and `.usr-foot { gap: 8px 18px }`. With FR-4's 4 px overhang, neighbouring chips' hit areas meet and never
overlap. **Exception:** a segmented control's segments (`.seg`, `.seg-pill`, `.theme-seg`) stay contiguous,
each one 44 px tall.

**FR-6 — Inline styles that block the tier move out of the Kotlin.** No stylesheet can beat a `style=`
attribute, so each of these declarations moves into a class in the shared CSS, with its desktop value
unchanged:
- `Shell.kt`'s `#logout-btn`: `color:var(--ink-soft); font-size:.76rem`.
- `Metadata.kt`'s tag-cloud container `gap:6px`. The *Other tags* pills in `Metadata.kt`, drawn today as an
  `<a>` with inline `padding: 4px 10px; border-radius: 99px`, take the `.chip` class, so FR-4 reaches them.
- Every `<select class="input">` / `<input class="input">` with an inline `font-size` (the sort selects in
  `Metadata.kt`, `MusicLibrary.kt`, `AudiobookLibrary.kt` and the rest; grep `class="input"[^>]*font-size`).
- `RaviloConfig.kt`'s hero-row ✎ `padding: 4px 8px`.

The build greps for others of the same kind in `src/wasmJsMain`, and lists in its commit what it moved.

**FR-7 — Fields do not zoom.** Under FR-1, `.input`, `.select` and `select.input` are `font-size: 16px;
min-height: 44px`, and `select.input` adds `max-width: 100%; text-overflow: ellipsis`. A long option cuts its
text short; it never widens the card. Labels, hints and `.mono` keep their sizes. If a field still carries an
inline `font-size` after FR-6, the field rule may use `!important` for `font-size` only.

**FR-8 — A fold toggle inside a line of text keeps the line's spacing.** A toggle that sits in running text,
like *Details ▾* on a device row, does not become a 44 px box. A 44 px inline box opens a gap in the middle of
"last seen 2 h ago" (round frame `touch-a-users-375`). Instead it gets FR-4's treatment: `position: relative`
and a `::after` hit area 44 px tall, centred on the text. Today this is `.usr-det-btn`. Toggles on their own
line follow FR-2.

**FR-9 — The mouse is unchanged.** With `pointer: fine`, every admin page at 1280 px renders as before this
spec, pixel for pixel. FR-3's class and FR-6's moved declarations draw nothing different on the desktop.

**FR-10 — A fence.** `scripts/check-mobile-css.sh` gains one line that fails if the `@media (pointer: coarse)`
block, or its `.chip::after` hit area, disappears from the shared CSS.

**Amendment 2026-12-19 (DEB-9366, found on DEB-9361) — FR-4's overlay must not take the control inside the
chip.** `.chip::after` is a positioned 44 px box painted over the whole chip, so a control drawn inside a chip
and not itself positioned sits under it: a tap on the ✕ of a tag chip or a genre chip on a title page lands on
the overlay and does nothing (`document.elementFromPoint` at the ✕'s centre returns the chip; at 1280 px it
returns the ✕). FR-4 therefore adds a second rule, the one DEB-8784 already gave `.cw-chip .x`: a ✕ inside a
`.chip` (`.rm` — the title page's `.tag-rm` and the Jellyfin collections' member ✕ — and `.genre-rm`) is `position: relative; z-index: 1` with its own centred 44 × 44 `::after`, so
it paints above the chip's overlay and is the target. The chip keeps its look. The mouse is unchanged (FR-9).
Proved by `tests/e2e/title-chips-on-a-phone.spec.ts`: every control inside a `.chip` on the pages the suite opens is the
`elementFromPoint` at its centre at 412 px touch, a tap on a tag or genre ✕ removes the chip and sends one `PATCH`, and the
same holds with a mouse at 1280 px.

## Acceptance

1. On the Pixel 7 in Chrome, portrait, on the prod admin: Dashboard, Metadata → Tags, Live TV, Users & devices,
   Ravilo → Layout, Settings → Connections and Playing now. Every control listed in FR-2, FR-4 and FR-8 measures
   a hit area of at least 44 px (`getBoundingClientRect`, plus the pseudo-element for chips, the switch and
   inline toggles). The Dashboard's row buttons are checked by name (FR-1).
2. Focusing any text field or select does not change the page's zoom. On Chrome this is checked as a computed
   `font-size` of at least 16 px on every `.input`, `.select` and `select.input`, since the zoom itself is iOS
   behaviour.
3. No phone page is wider than the screen because of this change (`document.documentElement.scrollWidth` equals
   the viewport at 412 and at 375).
4. On a desktop browser with a mouse at 1280 px, the same pages look as they did before the build (FR-9).
5. `scripts/check-mobile-css.sh` passes, and fails if the touch block is removed (FR-10).

## Not in scope

- Colour. The round found *ONE CLICK HERE* (`.ov-fix.k-here`) at 1.91 : 1 in the light theme. That is
  DEB-8258.
- A focus style for `.input`. There is none today; that is DEB-8259.
- Page layouts at phone width: DEB-8239 to DEB-8243, each with its own round.
