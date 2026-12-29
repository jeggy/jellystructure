# The scan dock and the drawer hold up on a phone

Task: DEB-8256

> Found in round DEB-8249: the scan dock is 340 px wide and leaves 11 px of page beside it at 375, so it reads as a
> sheet over the content. In the light theme, the drawer's tapped row (`--fill-3`) is 1.06 : 1 against the drawer.
> Round DEB-11440 found two more problems on the same surfaces. The dock never rises above the Settings save bar.
> The current row's accent bar is clipped for 8 of the 11 nav rows.

## Scope

Admin frontend only: `design/app/app.css` and `design/app/wf.css`, one line in `Shell.kt` (`injectDock`), one test
in `tests/e2e/settings-save-bar.spec.ts`, and one guard line in `scripts/check-mobile-css.sh`. No backend, no wire,
no Ravilo client.
- FR-1 to FR-4 change a phone (≤ 640 px) only.
- FR-5 and FR-6 change the sidebar at every width, because the drawer is the sidebar.

Drawn in round DEB-11440 (`design/incoming/2026-12-28-admin-three-marks/`: `marks-round.css` §3–§4 and
`REPORT.md`). The rules below are that round's `:where(.m3-da)` and `:where(.m3-wc)` rules, with the `:where()`
dropped. The phone dock is the round's **A, starting collapsed**, and the drawer its option **c**.

The owner picked the collapsed strip on 2026-12-28 (decision `2e237032`, bundle `0473aa21`), so FR-2 and FR-3 are
built as written. The drawer (FR-5, FR-6) and the rise (FR-1) were not part of that decision.

## Requirements

**FR-1 — The dock rises above the save bar, on the element that exists.** This restores FR-7 of
[`settings-saves-from-anywhere-and-never-loses-an-edit.md`](settings-saves-from-anywhere-and-never-loses-an-edit.md)
(*"the scan dock clears the bar"*).
- The shipped rule is `body.set-has-bar #dock-stack { … }`, and nothing in the admin renders `#dock-stack`.
  `Shell.kt`'s `injectDock()` appends `div#ambient-dock.dock` straight to `<body>`.
- The result is that with the bar up on a phone, the dock sits under it (z 80 under the bar's 85).
- The rise moves to the dock itself, in the same `≤ 640 px` block of `wf.css` that holds the shipped rule:
  `body.set-has-bar .dock { bottom: calc(12px + var(--set-bar-h, 0px) + 12px); }`. This is FR-2's 12 px edge, plus
  the bar's measured height, plus a 12 px gap. At (0,2,1) it outranks FR-2's `.dock`.
- The `#dock-stack` rules in `app.css` (`#dock-stack`, `#dock-stack > .dock`) style nothing and are deleted with it.
- **The test changes too.** FR-7's test in `tests/e2e/settings-save-bar.spec.ts` builds its own `div#dock-stack`
  and measures that, which is why it passed over a dead selector. It is rewritten to measure the real
  `#ambient-dock`: show it first (`style.display = ""`), check `bottom` at rest, then with the bar up.
- `check-mobile-css.sh`'s guard line for the rise moves to the new rule.

**FR-2 — On a phone, the dock is a strip across the bottom.** At `max-width: 640px`:
`.dock { left: 12px; right: 12px; bottom: 12px; width: auto; }`. Every control stays: the head row, the progress
bar, the current file, the scanned chip and *open console ↗*. Above 640 px, the dock is unchanged: 340 px, 24 px from
the corner.

**FR-3 — On a phone, the dock starts collapsed.**
- In `injectDock()`, when `window.matchMedia("(max-width: 640px)").matches` at injection, the dock is created as
  `dock collapsed` and the toggle reads `⌃`. This is the glyph the existing toggle handler gives a collapsed dock.
- Collapsed, the strip is one head row. That is inside the 120 px of bottom padding a phone page already keeps for
  the dock, so nothing on the page sits under it.
- *Amendment 2026-12-29 (DEB-8256):* the 51 px and 150 px first written here are the heights with a mouse pointer
  (50.8 and 140.3, measured). Under the touch tier FR-4's 44 px toggle sets the head row, so the strip is **72 px**
  collapsed at 375 and 412, measured in CI's Chromium with `hasTouch`. Expanded it is **152 px** with the current-file line
  empty and about 171 px with a file name showing. 12 + 72 = 84 px is still
  inside the 120 px of bottom padding. FR-4 is unchanged; only the numbers are corrected.
- The toggle works as it does today, and the state is not remembered.

**FR-4 — The toggle is thumb-sized.** Under the admin's touch tier (`@media (pointer: coarse)`, FR-1 of
[`the-admin-is-sized-for-a-thumb-on-a-touch-screen.md`](the-admin-is-sized-for-a-thumb-on-a-touch-screen.md)):
`.dock .dock-head .toggle-dock { display: inline-flex; align-items: center; justify-content: center; min-width: 44px; min-height: 44px; }`.
Today it is a `.kbd` about 20 px across, and on a collapsed phone dock it is the only way in. The inline
`padding: 0 4px` stays.

**FR-5 — In light, the drawer's tapped row and current row can be seen.** Light theme only; dark is unchanged.
```css
[data-theme="light"] .app-side a.nav:hover  { background: rgba(20,22,32,.12); }
[data-theme="light"] .app-side a.nav.active { background: rgba(123,110,240,.26); }
```
- The tapped row (`:hover`, which is what a tap leaves on a phone) is 1.28 : 1 against the drawer's top and its
  foot. Dark's is 1.25 / 1.43.
- The current row's fill is 1.34 : 1, so it still out-fills a tapped row. It also keeps its bar, weight, ink and
  icon colour.
- `20,22,32` is the ink `--line` and `--line-2` are already made of, so this adds no new colour.

**FR-6 — The current row's bar is never clipped.** `.app-side .nav-group-items { overflow: visible; }`. The bar
(`a.nav.active::before`, at `left: -14px`) was clipped for every row inside a group: Metadata, Settings, Layout,
Live TV, Requests, Users & devices and Preferences. Only Dashboard, Library and Activity showed it. A collapsed group
is `display: none`, so the clip did no work. This holds in both themes and at every width.

## Acceptance

1. At 375 and 412 px, touch, both themes, with a scan running: on the Dashboard, the dock is a 72 px strip (touch; 51 px with a mouse) 12 px
   from each side and the bottom. Tapping ⌃ expands it to every control, and tapping ⌄ collapses it. The toggle's
   hit area is at least 44 × 44. `scrollWidth` equals the viewport.
2. On Settings at 375, with an unsaved edit, the dock's bottom is `12 + bar height + 12` px, above the bar, and it
   drops back when the bar goes. The rewritten FR-7 test proves this on `#ambient-dock`.
3. At 1280 px with a mouse, the dock is 340 px wide, 24 px from the corner, and starts expanded, as before.
4. In light, at 375 and 1280: a tapped or hovered nav row and the current row are both visibly filled, and the
   current one more so. In dark, both look as before.
5. With *Settings* current (inside the *Setup* group), its accent bar is drawn at the drawer's left edge, in both
   themes.
6. `scripts/check-mobile-css.sh` passes.
