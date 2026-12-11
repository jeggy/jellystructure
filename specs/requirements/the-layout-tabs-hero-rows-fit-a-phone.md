# Ravilo → Layout's hero rows fit a phone

Task: DEB-8243

> Found by the admin-on-a-phone audit (DEB-8238, 2026-12-11). That task's rule is that every gap goes through
> idea → design → build → QA. The owner picked option A of the round on 2026-12-11: *on a phone, the row's controls
> move to a second line*.

## Scope

Admin frontend only. It touches `RaviloConfig.kt` (`renderHeroes()`), three new `hero-*` rules in
`design/app/wf.css`, and a Playwright test. There is no backend change, no wire change, no migration and no
Ravilo client change. The Samsung TV requests half of DEB-8243 is an amendment inside
`specs/ravilo/requirements/samsung-tv-install-requests.md` (FR-13..FR-15), not part of this file.

This file supersedes nothing. The hero carousel list, its order, ✎, the show/hidden toggle and ✕ keep every
behaviour they have. This file adds only how a row lays out when the screen is narrow.

It lands after `the-admin-is-sized-for-a-thumb-on-a-touch-screen.md` (DEB-8244), which gives the row's ✎ and ✕ the
class `btn-ico`, 44 × 44 targets on a touch screen, and moves ✎'s inline padding into the CSS. This file assumes
those are in place and does not repeat them.

**Drawing of record:** `design/incoming/2026-12-11-phone-overflows/`, option A (`hero-a-375`, `hero-a-412`,
`hero-a-1280`). Where the drawing and this file disagree, this file wins.

### What is wrong today (demo backend, release 1.78)

Each hero item is one `.cfg-row`, a flex line holding, in order:
- the drag handle ⠿;
- a 92 × 52 `.hero-thumb`;
- the title column (`flex: 1; min-width: 0`), whose `.nm` ellipsises;
- ✎;
- the *show* / *hidden* word;
- the 44 × 25 `.toggle`;
- ✕.

At 375 px these fixed parts alone are wider than the row. The page is 377–378 px wide, ✕ ends past the card's edge,
and the title column has **0 px**, so the title is not shown at all.

## Requirements

**FR-1 — The row knows it is a hero row.** `renderHeroes()` adds the class `hero-row` to each item's `.cfg-row`. It
wraps ✎, the *show/hidden* word, the toggle and ✕, in that order, in one `<div class="hero-ctl">`. No other
`.cfg-row` (collection rows, Top 10, the builders, `.cf-sysrow`) gets either class. Every new selector starts with
`.cfg-row.hero-row`, so no other row can match.

**FR-2 — Desktop is unchanged.** Above 640 px, `.hero-ctl` is `display: flex; align-items: center; gap: 12px;
flex: none`, so the row is still one line. Its geometry is today's: in a 1032 px content column the title column is
570 px wide, the controls are centred on the row, and the row is 88 px tall with a tagline.

**FR-3 — On a phone the controls take a second line.** At `max-width: 640px` (the admin's existing phone break):
```css
.cfg-row.hero-row { flex-wrap: wrap; row-gap: 10px; }
.cfg-row.hero-row .hero-ctl { flex-basis: 100%; justify-content: flex-end; }
```
Line one keeps the handle, the thumb and the title column. Line two holds `.hero-ctl`, aligned right. A switched-off
row (`.off`) keeps its fade.

**FR-4 — On a phone the title is never cut away.** The title's inline style (`overflow:hidden;
text-overflow:ellipsis; white-space:nowrap` on `.nm`) moves into a class, `hero-nm`, with the same desktop
declarations. At `max-width: 640px`, `.cfg-row.hero-row .hero-nm` is `white-space: normal; overflow-wrap:
anywhere`, so a long title wraps onto more lines. The *New*-style badge after it stays visible. The tagline keeps
its one-line ellipsis.

**FR-5 — The Layout tab fits a phone.** At a 375 × 667 and a 412 × 915 viewport, with the four stand-in rows
below, `document.documentElement.scrollWidth` equals the viewport width on `#/ravilo?tab=layout`. No ✕ reaches past
its card. The title column is at least 140 px wide at 375.

Stand-in rows, as drawn:
- *Example Film A*, with the badge *New* and a tagline;
- *Example Film B*, switched off;
- *An Example Film With a Rather Long Title That Will Not Fit*;
- *Example C*.

**FR-6 — Tests.** Add a Playwright spec, `tests/e2e/hero-rows-on-a-phone.spec.ts`. With the stand-in hero list
mocked, it asserts:
- at 375 and 412: FR-5's width, ✕'s right edge inside its card, `.hero-ctl` below the title column, and the badge
  visible on the long-title row;
- at 1280: one line, with `.hero-ctl` vertically inside the title column's box.

## Out of scope

- The touch-target sizes: that is DEB-8244's spec.
- Reordering by drag on a touch screen. HTML drag does not work with a finger, which is true today and is not
  changed here.
