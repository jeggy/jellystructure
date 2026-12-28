# A focused admin field shows a ring

Task: DEB-8259

> Found in round DEB-8250: the shipped `.input` and `.select` have no focus style at all. Their resting edge
> (`--line-2`) is 1.56 : 1 against the field in dark and 1.40 : 1 in light. A keyboard or touch user gets no sign of
> which field is active beyond the browser default, and `outline` is the only thing the browser draws.

## Scope

Admin frontend only. A few rules in `design/app/wf.css`. No Kotlin, no backend, no wire, no Ravilo client. Applies at
every width and in both themes.

Drawn in round DEB-11440 (`design/incoming/2026-12-28-admin-three-marks/`: `marks-round.css` §2 and `REPORT.md`).
The rules below are that round's `:where(.m3-fb)` rules, with the `:where()` and the still-picture class `.rnd-f`
dropped. The round's `rnd-*` classes are canvas scaffolding and promote to nothing.

The look is option **B**, the round's recommendation. It is the owner's decision `37a1dc5c` (bundle `0473aa21`,
open until 2027-01-04). If no answer has come by then, B is built as written here. If he picks A instead, FR-1's and
FR-2's `box-shadow` becomes `0 0 0 3px var(--hi-soft)` through a dated amendment here, before the build.

## Requirements

**FR-1 — The ring.** A focused text field or select has a 2 px accent ring: its own 1 px border in `--hi`, plus a
1 px `--hi` shadow outside it. There is no halo, and no change of size or position.

```css
.input:focus-visible, .select:focus-visible { outline: none; border-color: var(--hi); box-shadow: 0 0 0 1px var(--hi); }
```

- **The selector is `:focus-visible`.** Browsers match it whenever a text field takes focus, mouse included. In
  Chromium 149 (measured by the round) it also matches a select opened with the mouse.
- **The rule stays (0,2,0), and sits after `.input:hover` in `wf.css`**, which is the same specificity. Placed before
  it, a hovered field that has focus would lose its border colour. Never write it as `.field .input:focus-visible`:
  FR-3 depends on the error rule outranking it.
- **Measured, dark / light:** `--hi` is 3.93 / 3.61 against the field (`--fill-2`), 3.53 / 3.81 against a card, and
  4.50 / 3.46 against the page. That is at least 3 : 1 on both sides of a 2 px ring, everywhere.
- It applies to `<input class="input">`, `<select class="input">`, `<select class="select">` and
  `<textarea class="input">`, including the compact `.sch` fields.

**FR-2 — One focus look.** The admin's two other focus rules take the same ring:
- `.code-inputs input:focus`: its `box-shadow` becomes `0 0 0 1px var(--hi)` (border unchanged).
- `.lineup .catinput:focus, .lineup .nameinput:focus` gain `box-shadow: 0 0 0 1px var(--hi)`.

**FR-3 — An error is never hidden by focus.**
- `.field .input.rec-bad` (red border and red halo) is (0,3,0), so it already outranks FR-1. A focused error field
  stays red, and focus adds nothing. No rule is needed. The build must not raise FR-1's specificity.
- `.sch .input.bad` and `.sch .select.bad` set a red border and no shadow, so FR-1's ring would land beside the red.
  One rule takes the ring off: `.sch .input.bad:focus-visible, .sch .select.bad:focus-visible { box-shadow: none; }`.

**FR-4 — Read-only boxes do not change.** The seven read-only `<div class="input">` boxes (a copied token, a file
path, a language) have no `tabindex` and can never match FR-1. None gains one.

**FR-5 — Nothing else moves.** Hover is unchanged (`.input:hover` still sets the resting colour). No size, padding,
font or colour of a field at rest changes.

## Acceptance

1. In a desktop browser at 1280 px, in both themes: pressing Tab into *Public URL* on Settings → Connections gives a
   computed `border-color` of `--hi` and a `box-shadow` of `0 0 0 1px` `--hi`. Clicking into it gives the same.
2. With the pointer resting on that focused field, the ring is still drawn (FR-1's order).
3. A `.rec-bad` field that takes focus keeps its red border and red halo. A `.bad` schedule field that takes focus
   keeps its red border and has no shadow.
4. On a phone (412 px, touch), tapping a field draws the same ring, and the field keeps its 44 px and 16 px type from
   [`the-admin-is-sized-for-a-thumb-on-a-touch-screen.md`](the-admin-is-sized-for-a-thumb-on-a-touch-screen.md).
5. No `div.input` is focusable (`tabIndex` is -1 on each one).
6. The checks in `tests/e2e/` that cover Settings still pass.

## Not in scope

These were found by the round and are reported, not fixed here:
- The input placeholder is the browser's default `#757575`, at 3.36 : 1 in dark and 4.22 : 1 in light.
- `--bad` used as an edge in light (`.rec-bad`, `.sch .bad`) is 2.50 : 1.
