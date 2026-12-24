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
