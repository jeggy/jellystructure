# Small rows on an admin title page hold together

Task: DEB-8271

> Rannvá, 2026-12-11, the admin title page round (DEB-8246, `design/incoming/2026-12-11-admin-title-page-phone/REPORT.md`
> §7): *"Seen at phone width, not fixed here. Each is real, each is outside this round's question, and none is
> touched."* DEB-8242's spec lists them as non-goals and says each one is triaged separately. This spec covers the
> four that can be fixed without a drawing.

## Scope

Admin frontend only: a series' Seasons & episodes tab and its Overview (`MediaDetail.kt`), and the album, artist and
audiobook pages' back row. The CSS goes into `design/app/wf.css`, `detail.css` and `app.css`, and the guard lines into
`scripts/check-mobile-css.sh`. No backend, no wire, no Ravilo client.

The page is assumed to be as DEB-8242 left it (`an-admin-title-page-on-a-phone-uses-the-whole-width.md`, built in
`c084df79e`). Its FR-6 (desktop does not move) and FR-7 (no page scrolls sideways) still hold.

**What triage decided for each item in §7** (Bárður, 2026-12-12):

| §7 item | Decision |
|---|---|
| The album header at 375 px is about 700 px tall | Needs a design round: DEB-8292 |
| The album's Tracks table scrolls sideways without any sign that it does | Needs a design round: DEB-8292 |
| An episode row at phone width | Needs a design round: DEB-8292. The §7 frame drew an invented `.ep-row`, not the shipped `.ep-toggle-row`, so the round measures the shipped row first. |
| The season picker's `›` wraps onto a line of its own | FR-1 |
| `.ts-row`'s `.ago` in the light theme | FR-2 |
| The Series-language summary ends on a dangling `·` | FR-3 |
| The album's `‹ Library` is centred against a two-line crumb | FR-4 |
| Two banner buttons wrap at 375 px | No change. DEB-8242 FR-3 allows it: *"at 375 px two buttons may take two lines"*. |

When the owner has picked from DEB-8292's pictures, the FRs for its three items are added to this file.

## Requirements

**FR-1 — The season stepper never splits.** In the season head of a series' Seasons & episodes tab, the three
stepper parts are `‹` (`#sp-prev`), the picker (the `position:relative` span that holds `#sp-btn` and `#sp-menu`) and
`›` (`#sp-next`). They are wrapped, in that order, in one `<span class="sp-group">`. The group does not wrap:

```css
.sp-group { display: inline-flex; align-items: center; gap: 12px; flex: none; }
```

This rule goes in `wf.css`, beside `.season-head`. When the season head does not fit on one line, the heading
(`#season-title`), the group and *Expand all issues* may each take a line of their own, but `‹`, the picker and `›`
always stay together on one line. The 12 px gap is the season head's own, so above 640 px the three parts sit exactly
where they sit today. No element id changes. The single-season head (no picker) is unchanged.

**FR-2 — The relative time in a timestamp row reads in the light theme.** `.ts-v .ago` is the *"· 3 weeks ago"* half
of a `.ts-row`, on the Timestamps card and the Newest-episode card. In the light theme it draws in `--ink-soft`:

```css
[data-theme="light"] .ts-v .ago { color: var(--ink-soft); }
```

This rule goes in `detail.css` beside `.ts-v .ago`, with a comment naming DEB-2921. The reason: in the light theme
`--ink-dim` is `rgba(15,17,26,.25)`, which reads about 1.75:1 on the card. `--ink-soft` reads about 5.9:1. This is
the rule DEB-2921 gave `.ep-added` (`detail.css`, after `.ep-added`), applied one class over, and like that rule it
leaves the dark theme byte-identical. The absolute date beside it stays `--ink`, so the two halves still read as
two weights.

**FR-3 — The Series-language summary never ends on its separator.** When a series has an untagged track, the summary
line on the Series-language card reads *n episodes · m tracks total · [untagged — use Episodes tab]*. The `·` before
the badge and the badge are one unit. The Kotlin wraps them in `<span class="sl-untagged">`, and `detail.css` has:

```css
.sl-untagged { white-space: nowrap; }
```

When the line wraps, the `·` moves to the next line with the badge, so no line ends on a `·`. This holds at every
width. A series with no untagged track draws the line exactly as today.

**FR-4 — `‹ Library` lines up with the first line of the breadcrumb.** At ≤ 640 px, `.backrow` aligns its two children
on their first baseline:

```css
@media (max-width: 640px) { .backrow { align-items: baseline; } }
```

This rule goes in `app.css`, directly after the `.backrow` rule. The button's label then shares a line with the
breadcrumb's first line, so when the breadcrumb takes two lines the button no longer floats beside its midline.
`.backrow` is drawn on the album, artist, audiobook and audiobook-author pages, and the rule applies to all four.
Above 640 px `.backrow` stays `align-items: center`.

**FR-5 — The phone rules are guarded.** `scripts/check-mobile-css.sh` gets one `check` line for FR-1's `.sp-group`
rule (`$WF`) and one for FR-4's rule (`$APP`), each with a comment naming DEB-8271 and the FR, as DEB-8242's lines
do. FR-2 and FR-3 are not phone rules and get no guard line.

**FR-6 — An end-to-end test proves it.** A new Playwright spec, `tests/e2e/title-page-small-rows.spec.ts`, mocks its
data the way `tests/e2e/title-page-on-a-phone.spec.ts` does. It checks these at 375 × 667 and 412 × 915:
- a series with at least two seasons, on its Seasons & episodes tab: the tops of `#sp-prev`, `#sp-btn` and `#sp-next`
  are within 2 px of each other;
- a series with an untagged track, on its Overview tab: `.sl-untagged` exists, its text starts with `·`, and it is
  one line box (`getClientRects().length === 1`);
- in the light theme, the computed colour of `.ts-v .ago` equals the computed colour of `.ts-k`, which is
  `--ink-soft`;
- an album whose stand-in title is long enough that `.crumb` takes two lines at 375 px: the vertical centre of the
  `‹ Library` button is at least 4 px above the vertical centre of `.crumb`;
- on every page above, `document.documentElement.scrollWidth` equals the viewport width.

At 1280 × 800 it checks that:
- `#sp-prev`, `#sp-btn` and `#sp-next` are on one line;
- `.backrow`'s computed `align-items` is `center`;
- in the dark theme, `.ts-v .ago` still has the colour it had before.

## Acceptance

A QA seat on the **Pixel 7** (Chrome, prod admin, portrait) opens a series with more than one season and an untagged
track, and an album whose breadcrumb wraps:
- on the series' Seasons & episodes tab, `‹`, the picker and `›` are on one line (FR-1);
- in the light theme, the *"· n days ago"* on the Timestamps card is readable at arm's length (FR-2);
- on the series' Overview tab, the Series-language summary does not end a line on `·` (FR-3);
- on the album, `‹ Library` sits level with the first line of the breadcrumb (FR-4).

## Non-goals

- The album header, the album's Tracks table and the episode row at phone width. They go to the round on DEB-8292.
- `--ink-dim` in the dark theme, which also misses 4.5:1 as text, and the token itself, which has about a hundred
  use sites. FR-2 follows DEB-2921 and changes the light theme only.
- The size of the stepper's `‹` / `›` as tap targets, which belongs to DEB-8244.
