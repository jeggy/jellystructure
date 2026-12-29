# Every admin badge reads at 4.5:1 in both themes

Task: DEB-7909

> Rannvá, 2026-12-07, Users & devices round (DEB-7904, `design/incoming/2026-12-07-users-and-devices/REPORT.md`,
> finding 1): *"`.badge` misses 4.5:1 on its own `-soft` tint. Light theme: `ok` 3.80, `info` 3.78, `warn` 4.21,
> `bad` 4.44. Dark: `bad` 4.10. […] If you want the whole admin fixed, that is its own task."*

## Scope

Admin frontend only: the shared `.badge` rules in `design/app/wf.css`, the `usr-lift` modifier that worked around
them on one page, the class names in `RaviloUsers.kt`, and the guard line in `scripts/check-mobile-css.sh`. No
backend, no wire, no Ravilo client. Every admin page that draws a `.ok`, `.info`, `.warn` or `.bad` badge changes
colour slightly in the light theme, and every `.bad` badge in the dark one.

No new design round: the inks below were drawn and measured in the Users & devices round, and have been
shipped on that page since DEB-7938 (`the-users-and-devices-page-reads-at-a-glance.md`, FR-17). This spec moves
them from one page's modifier to the shared class.

## Requirements

**FR-1 — The shared badge ink.** `.badge.ok`, `.badge.info`, `.badge.warn` and `.badge.bad` in `design/app/wf.css`
draw their text at these colours. Background tint, border, size and weight do not change.

| Badge | Dark theme | Light theme |
|---|---|---|
| `ok` | `var(--ok)`, unchanged | `#0f7852` (was `#128a5f`) |
| `info` | `var(--info)`, unchanged | `#1b6f9f` (was `#1f7fb8`) |
| `warn` | `var(--warn)`, unchanged | `#8a5e05` (was `#9a6a06`) |
| `bad` | `#ff8a7e` (was `var(--bad)`) | `#ad3528` (was `#c23b2d`) |

Measured by the round against its own `-soft` tint composited over a `.card` (`#282c39` dark, `#fbfbfd` light),
dark / light: ok 5.39 / 4.79, info 4.65 / 4.73, warn 5.59 / 5.07, bad 4.90 / 5.30. All are at least 4.5:1. The
dark `bad` is a rule of its own on `.badge.bad`. The token `--bad` itself does not change, because it is also a
border, a dot and a fill elsewhere.

The comment above the light-theme rules carries the before/after measurement, so the next person can see why
the values are what they are.

**FR-2 — `usr-lift` retires.** With FR-1 the modifier gives nothing the shared class does not. Its five rules and
their FR-17 comment block leave `design/app/wf.css`. `RaviloUsers.kt` drops `usr-lift` from each badge it draws, so
every one is a plain `badge ok|info|warn`. The `.usr-lift` line in `scripts/check-mobile-css.sh` becomes a guard on
FR-1's light `ok` rule in `wf.css`. The guard's label says the shared badge ink reaches 4.5:1. The Users & devices
page looks exactly as it does today.

**FR-3 — Nothing else is re-tinted.** `.badge.flat` and bare `.badge` keep their inks. Text that echoes the old
light values on other surfaces is not a badge on its own tint, and none of it was measured as failing:
`.cv-*` and the age-rating card in `detail.css`, `metadata.css`'s `.age-chip`, `processing.css`'s `.pfx` lines,
`ai.css`'s `.afx` lines, `app.css`'s `.stat.alert`, and `wf.css`'s `.inv-copy.done` and `.aiq-held`. All of it is
out of scope. If a later round measures one of them short, that is its own task.

## Non-goals

- The mockup-only copies of `.badge` in `design/app/continue-hidden-tags.css` and
  `design/app/ai-suggestions-directions.css` are not served (`syncDesignAssets` does not include them). The same
  holds for the inert `usr-lift` class names in `design/app/ravilo-users.html` and the round's incoming files.
  Those are Rannvá's to tidy when she next opens them.
- No change to the `--ok`, `--info`, `--warn` or `--bad` tokens, and no light-theme token set.

## Amendment — 2026-12-24 (DEB-8258): the Dashboard's fix labels read at 4.5:1

Rannvá's contrast check in the touch-targets round (DEB-8250, `touch-diag-contrast-412-dark`) measured the
Dashboard's *ONE CLICK HERE* label short. It is not a badge, so FR-3 left it out. It is the same 10 px uppercase
text as the badges, though, and this file is where the admin's small-text inks are decided, so it joins them here.

Each Dashboard attention row carries one `.ov-fix` label (`dashboard.css`, drawn by `Dashboard.kt`). Measured
against `--fill` (`#ffffff` light, `#262a37` dark), dark / light:

| Label | Class | Ink today | Contrast today |
|---|---|---|---|
| *One click here* | `.ov-fix.k-here` | `var(--ok)` | 7.49 / **1.91** |
| *For information* | `.ov-fix.k-info` | `var(--ink-dim)` | **2.44** / **1.75** |
| *Open the item* | `.ov-fix.k-open` (base `.ov-fix`) | `var(--ink-soft)` | 5.49 / 5.96 |
| *Change on the host / in …* | `.ov-fix.k-else` | `var(--acc-ink)` | 8.16 / 6.66 |

**FR-4 — *One click here* takes the light `ok` badge ink.** In the light theme only, `.ov-fix.k-here` is
`#0f7852`, FR-1's light `ok`: 5.48:1 on `#ffffff`, 5.03:1 on `--fill-2` (`#f3f5fa`). The rule is
`[data-theme="light"] .ov-fix.k-here { color: #0f7852; }` in `design/app/dashboard.css`, beside the existing
`.ov-fix` rules, with a one-line comment giving the before and after. The dark theme keeps `var(--ok)`.

**FR-5 — *For information* is drawn in `--ink-soft`.** `.ov-fix.k-info` drops `var(--ink-dim)`, a 25–32 %
alpha ink meant for disabled glyphs, and is drawn in `var(--ink-soft)` in both themes: 5.49 / 5.96. It then reads
like *Open the item*. Both are neutral labels, and the row's severity dot still tells them apart. A label nobody
can read was not a distinction worth keeping.

**FR-6 — A fence.** `scripts/check-mobile-css.sh` gains a `dashboard.css` check on FR-4's rule, labelled
*Dashboard: One click here reads at 4.5:1 in light (DEB-8258)*.

`k-open` and `k-else` already pass and do not change. Nothing changes on a desktop or a phone except those two
labels' colour. No Kotlin, no backend, no wire.

**Verification.** `scripts/check-mobile-css.sh` passes, and fails with FR-4's rule removed. In a desktop browser on
the prod admin's Dashboard, in both themes, the computed `color` of a `.ov-fix.k-here` and of a `.ov-fix.k-info`
row is as above. A Dashboard with no *For information* row at the time is fine: FR-5 is then checked on the
stylesheet.

## Amendment — 2026-12-29 (DEB-11446): a placeholder, a hovered lineup row, the bad badge on a wash, and the light bad edge

Rannvá's contrast check in the three-marks round (DEB-11440, report of 2026-12-28) found four shipped colours below
their floor, outside that round's scope. None needs a new look: each is a measured value in an existing rule. They
join this file because it is where the admin's inks are decided. Text floor 4.5 : 1; an edge is non-text, 3 : 1.

Measured composited as drawn: a field is `--fill-2` (`#20242f` dark, `#f3f5fa` light); a `.card` is `--card-bg` over
`--bg` (`#282c39` dark, `#fbfbfd` light); the lineup's hover tint and the unavailable row's `--bad` 10 % wash lie
over that card, and `.badge.bad`'s own `--bad-soft` tint lies over the wash. Dark / light:

| What | Rule today | Today | After |
|---|---|---|---|
| A field's placeholder | none: the browser's `#757575` | **3.36** / **4.22** | 5.95 / 5.47 |
| `--ink-soft` on a hovered lineup row | `.lineup tr:hover td { background: var(--hi-soft) }` (16 %) | **4.42** / 4.80 | 4.64 / 5.03 |
| `.badge.bad` on the unavailable row's wash | `#ff8a7e` / `#ad3528` (FR-1) | **4.26** / 4.87 | 5.05 / 4.87 |
| `--bad` as a field's or card's edge | `var(--bad)` (`#ff6f61`) | 5.68 / **2.50** | 5.68 / 5.80 |

**FR-7 — A placeholder is drawn in `--ink-soft`.** `design/app/wf.css` gains, after the `.input, .select` rules,
`::placeholder { color: var(--ink-soft); opacity: 1; }`. It is global because the admin is the only page that loads
`wf.css`, and every field that shows a placeholder (`.input`, the lineup's inputs, `.code-inputs`) then reads the
same. The `opacity: 1` undoes Firefox's own placeholder fade. On `--fill` (`#262a37` / `#ffffff`) it is 5.49 / 5.96.
It is the same ink `.input.ph`, the drawn placeholder, already uses.

**FR-8 — A hovered lineup row is tinted at 12 %.** `.lineup tr:hover td` draws `rgba(123,110,240,.12)` instead of
`var(--hi-soft)`, in both themes. The `--hi-soft` token does not change, because chips, segments and selected rows
use it under `--acc-ink`, which passes. The row still visibly answers the pointer: it is the accent at three
quarters of its old strength. B11's dashed rule on a hidden row (147, DEB-8330) still outranks this rule.

**FR-9 — The bad badge on the unavailable row is lighter in dark.** `.lineup tr.removed .badge.bad { color: #ffa29c; }`
in the dark theme: 5.05 : 1 on the wash, the TV's red label colour (DEB-11504). A light-theme rule,
`[data-theme="light"] .lineup tr.removed .badge.bad`, keeps FR-1's `#ad3528` so the dark value never reaches light.
It covers the phone's card (B7, *No longer in Jellyfin*) and, after DEB-8330, the same badge on the desktop row
(B11). FR-1's shared `#ff8a7e` is unchanged everywhere else.

**FR-10 — In light, a bad edge is `#ad3528`.** FR-1's light bad ink becomes the light bad edge, 5.80 : 1 on a field
and 6.12 on a card. In `design/app/wf.css`:
- `[data-theme="light"] .field .input.rec-bad { border-color: #ad3528; }`, after the shipped `.field .input.rec-bad`
  rule. Its `--bad-soft` halo stays.
- `[data-theme="light"] .sch .input.bad, [data-theme="light"] .sch .select.bad { border-color: #ad3528; }`, after the
  shipped `.sch` rule.
- Inside the phone block, after B7's `.lineup tr.removed` card rule,
  `[data-theme="light"] .lineup tr.removed { border-color: #ad3528; }`. The desktop's solid rule is B11's own and
  already uses `#ad3528`.

The dark theme keeps `var(--bad)` on every edge. The `--bad` token does not change (FR-1's reason still holds).

**FR-11 — Fences.** `scripts/check-mobile-css.sh` gains three `wf.css` checks: the FR-7 `::placeholder` rule, the
FR-9 dark badge rule, and the FR-10 `.field .input.rec-bad` light rule, labelled *Admin inks at their floor
(DEB-11446)*. The shipped `.field .input.rec-bad {` check stays.

**Order.** This builds after DEB-8259 (which edits the `.input` focus and `.sch .bad` lines) and DEB-8330 (which
edits the lineup's row rules), so the three do not collide in `wf.css`.

No Kotlin, no backend, no wire, no wording. Nothing else changes colour.

**Verification.** `scripts/check-mobile-css.sh` passes, and fails with any FR-11 rule removed. In a desktop browser at
1280, both themes: the computed `color` of a Settings field's `::placeholder` is `--ink-soft`; a hovered lineup row's
`td` background is `rgba(123, 110, 240, 0.12)`; a Settings field marked invalid has `border-color` `rgb(173, 53, 40)`
in light. At 412 on the Live TV lineup, an unavailable card's *No longer in Jellyfin* is `rgb(255, 162, 156)` in
dark and its edge `rgb(173, 53, 40)` in light. A lineup with no unavailable channel at the time is fine: FR-9 and the
card edge are then checked on the stylesheet.
