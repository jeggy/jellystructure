# Settings → Metadata's age ratings and Settings → AI fit a phone

Task: DEB-8241

> Found by the admin-on-a-phone audit (DEB-8238, 2026-12-11). That task's rule is that every gap goes through
> idea → design → build → QA. The owner's bar for this one: *"Both tabs fit at 375 px. The certification chips read
> as a row or a wrapped line, not a column. Reorder and remove stay reachable with a thumb. Desktop is unchanged."*

## Scope

Admin frontend only. The files are `Settings.kt` (`renderAgeRatingCascade()`), `SettingsAi.kt`
(`aiJobCardHtml()`), new `rcp-*` and `aim-*` classes in `design/app/wf.css`, and a Playwright test. There is no
backend change, no wire change, no migration, and no Ravilo client change.

This file supersedes nothing. The age-rating region cascade editor shipped with legacy phase 106, whose spec
was pruned from the tree (read it at `d3b24ab8^:specs/requirements/phase-106-age-rating-region-cascade.md`).
Everything it promises (an ordered list, the top region shown by default, reorder, remove, add from the catalog)
still holds; this file adds only how the editor lays out when it is narrow. Phase 270 (the AI tab) promises the
job card's controls, not their layout, so it is not amended.

**Drawing of record:** `design/incoming/2026-12-11-settings-cards-on-a-phone/` (DEB-8247): option C for the
age-rating row, and the one AI-card layout. The production classes are in `settings-phone-round.css`, §2–§4;
the `rnd-*` classes are canvas only and promote to nothing. Where the drawing and this file disagree, this file
wins.

### What is wrong today (measured on the demo backend, release 1.78)

- **Age ratings is 566 px wide at both 412 and 375.** `.rc-item` is a single flex row in which nothing may wrap:
  `.rc-name`, `.rc-sys`, `.rc-top-tag` and `.rc-actions` are all `flex: none; white-space: nowrap`. The only
  element that can shrink is `.rc-scale`, a wrapping flex box, so it shrinks to its widest chip and the codes
  stack into a column. ▲ ▼ ✕ end up past the right edge, and mobile Chrome zooms the whole page out.
- **AI is 392 px wide at 375.** The model `<select>` is inline `width:340px;max-width:100%`. Its `.field` is
  sized by its own content, so `100%` resolves back to 340 px and the select never shrinks.
- **Desktop also breaks in a narrow window.** A browser window between about 732 px (sidebar as a drawer) and
  1020 px (sidebar as a column) also cannot fit the widest row. It collapses the same way.

## Requirements

**FR-1 — Both tabs fit a phone.** At a 375 × 667 and a 412 × 915 viewport, with the cascade in the stand-in
order below, `document.documentElement.scrollWidth` equals the viewport width on `#/settings?tab=metadata` and on
`#/settings?tab=ai`. No element of either card reaches past the right edge of its card.

**FR-2 — The age-rating row switches on the list's own width, not the viewport's.** `.rc-list` is a size
container (`container-type: inline-size`). The narrow layout (FR-3) applies while the list is narrower than the
**switch width**. The switch width is the widest row any one of the ten catalog regions makes **when it is first
in the cascade** (it then also carries *shown by default*), at max-content, rounded up to the next 10 px. The
build measures all ten, writes the per-region figures in a comment beside the query, and uses the maximum. The
round measured 662 px for `GB` first; `NL` first, with six codes, may be wider, which is why all ten are
measured. A region added to the catalog later is measured the same way. Never a viewport media query: the same
viewport gives the list very different widths with the sidebar as a column and as a drawer.

**FR-3 — The narrow row: two lines and a ⋯ menu (option C).**
- **Line 1:** the ordinal (`.rc-ord`, filled on the first row as today), the code chip, the region name, and a
  single **⋯** button at the right edge. The name is never cut short or ellipsised; with the ⋯ alone on line 1,
  every name in the catalog fits on one line at 375.
- **Line 2,** indented under the code chip (32 px): the rating board, the code chips as a row that wraps as a
  line (never a column), and *shown by default* on the first row.
- **The ⋯ button** is the shipped `.rc-btn` at **44 × 44 px**, `title="More actions"`.
- **The grip ⠿ is hidden and the row does not advertise drag** (`cursor: default`). HTML drag is not a touch
  control, so on the narrow row the menu is how a region moves. The `draggable` attribute and its handlers stay;
  they are harmless.
- **▲ ▼ ✕ (`.rc-actions`) are hidden** on the narrow row. The menu replaces them.

**FR-4 — The ⋯ menu.** It is the shipped popover: `.menu-wrap` / `.menu-btn` / `.menu` / `.menu-item` with
`.mi-ic`, wired by `muWireMenus()` (`MusicUi.kt`), so it opens and closes exactly as the admin's other ⋯ menus
do (a choice, an outside tap or Esc closes it). Each render of the list re-wires its menus. It
holds four items, each at least 44 px tall, in this order:

| Item | Glyph | Does | Disabled when |
|---|---|---|---|
| Move to top | ⤒ | moves the region to position 1 | the region is first |
| Move up | ▲ | swaps it with the one above (the shipped ▲) | the region is first |
| Move down | ▼ | swaps it with the one below (the shipped ▼) | the region is last |
| Remove | ✕ | removes it (the shipped ✕), in `--bad` | never |

*Move to top* is the one new action. It is a reorder exactly like the others: it only edits the in-page cascade,
which reaches the server on **Save** as today. A disabled item looks like the shipped `.rc-btn.dis` (faded) and
does nothing on a tap. The popover paints over the rows below it: `container-type` makes `.rc-list` a stacking
context, so the list itself is lifted while a menu in it is open (`.rc-list:has(.rcp-more.open)
{ position: relative; z-index: 30 }`).

**FR-5 — Desktop is unchanged, pixel for pixel.** At or above the switch width, the row is today's row: the same
children in the same order (grip · ordinal · code · name · board · codes · *shown by default* · ▲ ▼ ✕), the same
gaps, the same 24 px buttons, the same drag. The ⋯ button is not shown. One DOM serves both layouts: the row's
children are wrapped in `.rcp-head` (grip, ordinal, code, name, ⋯) and `.rcp-meta` (board, codes, tag), which
are `display: contents` with an `order` on each child above the switch width (round CSS §2). The round's
identity check found 0.00 px difference for every child of every row, and the build must keep that.

**FR-6 — The AI job card on a phone.** Each job card's control row (Model, Effort, Monthly limit, and on
Auto-fetch, Steps per investigation) is a size container. While the card is narrower than one line of controls
(340 + 120 + 110 + two 14 px gaps = 598 px):
- **Model** takes the card's full width. The closed select cuts its own text short with the browser's ellipsis.
  The option text is unchanged (`Claude Opus 5 · $5 / $25 per M tokens`), and the open list is the phone's own
  picker showing the full text.
- **Effort, Monthly limit and Steps** sit two to a line, each half the line. On Auto-fetch, *Steps* is alone
  on its line at half width, not stretched.

Above 598 px the card is today's card: Model 340 px, Effort 120 px, Monthly limit and Steps 110 px, on one
wrapping line as now.

**FR-7 — The AI card's widths move out of inline styles.** The `width:` values in `aiJobCardHtml()` cannot be
beaten from a stylesheet without `!important`, so they move unchanged into `.aim-row .aim-model` (340 px,
`max-width: 100%`), `.aim-effort` (120 px), `.aim-limit` and `.aim-steps` (110 px). The element ids, the Effort
field's Haiku show/hide (FR-270-3) and every listener stay as they are.

**FR-8 — Wording.** Only *Move to top* and *More actions* are new. *shown by default*, *Move up*, *Move down*,
*Remove* and the card's hint text (which still says *Reorder with ▲▼*, true of the desktop row and of the menu's
glyphs) are unchanged.

**FR-9 — Fenced.** Every new `rcp-*` and `aim-*` rule in `wf.css`, and the `container-type` on `.rc-list`, are
listed in `scripts/check-mobile-css.sh`.

**FR-10 — Tests.** A Playwright spec, `tests/e2e/settings-on-a-phone.spec.ts`:
- at 375 × 667 and 412 × 915, FR-1's `scrollWidth` check on both tabs;
- on the narrow row, the ⋯ is ≥ 44 × 44, opens the menu, and *Move to top* on row 3 makes it row 1 (ordinal 1,
  *shown by default*). On row 1, *Move to top* and *Move up* are disabled;
- at 1280 × 800, the first row's children have the same boxes as on the build's parent commit (recorded as
  fixed numbers in the test), the ⋯ is not displayed, and ▲ ▼ ✕ are;
- at 1280 × 800 on the AI tab, the Model select is 340 px wide.

## Amendment 2026-12-12 (DEB-8267) — what the build measured

The build ran the spec against the real Settings page and found two premises that do not hold. Neither changes a requirement; both change
what "desktop" means in FR-5, FR-6 and FR-10.

- **Settings' content column is narrow.** Settings is a three-column page (nav · content · `config.toml` preview). The age-rating list is
  **418 px at a 1280 window, 578 at 1440, 738 at 1600 and 866 at 1920**; the AI card's control row is the same width. The "1020 px with the
  sidebar as a column" figure was the round's rig, not this page. Because FR-2 and FR-6 answer to the list's and the card's *own* width,
  the narrow row and the stacked controls apply to a 1280 window, and the shipped row and the 340 px Model select are what a window of
  about **1580 px and up** (age ratings, switch 680 px) and **1460 px and up** (AI card, 598 px) draws. FR-5's "pixel for pixel" holds at
  and above those widths. A 1280 window used to draw a row that did not fit its 418 px list; it now draws option C's two lines.
  FR-10's two "at 1280 × 800" checks therefore run at **1920 × 1080**, and a 1280 check asserts only that both cards fit their column and
  that the row is one layout or the other, never half of each.
- **`detail.css` repeats `.menu-wrap` / `.menu-item`.** It loads after `wf.css`, so the promoted `.rcp-more { display: none }` (one class)
  lost to `.menu-wrap { display: inline-flex }` on source order and drew the ⋯ on a wide desktop row, against FR-5. The ⋯ and menu rules are
  `.rc-item .rcp-…` (two classes) and are fenced as such in `scripts/check-mobile-css.sh`.

## Amendment 2026-12-13 (DEB-8306, owner) — a mouse keeps ▲ ▼ ✕ and drag on the narrow row

Round DEB-8306 drew the real three-column page at 1280 and 1440 and showed what the 12-12 amendment implies: on a laptop the narrow row
took away one-click reorder and drag. At 1440 the pre-build row had fit, so for that window this was a straight loss. The owner picked
`pointer` (decision `a2ddfb8b`, 2026-12-13). This amends FR-3, FR-5, FR-9 and FR-10, and corrects two figures above.

**FR-3a — On a fine pointer, the narrow row keeps the desktop controls.** While FR-3's narrow layout applies **and** the primary pointer is
fine (`@media (pointer: fine)`: a mouse or trackpad), line 1 is **grip ⠿ · ordinal · code · name · ▲ ▼ ✕**. ▲ ▼ ✕ are the shipped 24 px
`.rc-btn`s at the right edge, with the shipped `.dis` states. The ⋯ is not shown, and the row is draggable and shows the grab cursor as on
desktop. Line 2 is unchanged from FR-3: board, codes as a wrapping row, *shown by default*. On a coarse pointer (a phone, a tablet) FR-3
and FR-4 are unchanged: the ⋯, no grip, no ▲ ▼ ✕. Every catalog name stays on one line beside the three buttons at the narrowest list
the page gives a laptop (418 px). The widest, *United Kingdom* first, needs 268 px. The CSS is the eight rules in
`design/incoming/2026-12-12-settings-cards-at-laptop-widths/`, with no new class and no Kotlin. They sit after `wf.css`'s
`@container rclist` block, because they answer rules of equal specificity inside it.

**FR-5, as amended.** Above the switch width nothing changes. Below it, a fine pointer draws FR-3a and a coarse pointer draws FR-3.

**FR-9, as amended.** The FR-3a rules are fenced in `scripts/check-mobile-css.sh` like the rest.

**FR-10, as amended.** The phone checks run with touch emulation (`hasTouch: true, isMobile: true`), so the page sees a coarse pointer
there. Without it, desktop Chromium reports a fine pointer and FR-3a applies. A new check at a 1280 × 800 window with a fine pointer
asserts that the first row is two lines, ▲ ▼ ✕ are displayed, the ⋯ is not, and ▲ on row 3 makes it row 2.

**Corrected figures.** Measured over whole window widths in DEB-8306, the narrow row applies below a **1542 px** window, not "about
1580", and the stacked AI controls below a **1494 px** window, not "about 1460". The AI figure was off because an `inline-size` query reads
`.aim-box`'s content box, so its own padding and border come off before the 598 px test. No rule depends on either window figure; the
switch widths (680 px list, 598 px card) are what the CSS carries.

## Amendment 2026-12-14 (DEB-8253) — the rating codes read at 4.5 : 1

The codes on each row (`.rc-scale span`: `U`, `PG`, `12A` …) are drawn in `--ink-dim` on `--fill-2`. `--ink-dim` is a translucent
ink, so it composites to **2.47 : 1** on dark and **1.74 : 1** on light, where the codes very nearly vanish. That is below AA's 4.5 : 1
for text this size, at every width. The editor's original drawing, `design/app/settings.html`, drew them in `--ink-soft`: the production
rule drifted from it. This is the same defect DEB-6348 fixed on the processing surfaces, and it takes the same ink.

**FR-11 — The rating codes are `--ink-soft`.** The one `color` declaration in the `.rc-scale span` rule in `design/app/wf.css` changes
from `var(--ink-dim)` to `var(--ink-soft)`. Nothing else in that rule changes: the chip keeps `--fill-2`, its font, size, padding and radius.
That gives **5.95 : 1** dark (`#9aa0b4` on `#20242f`) and **5.47 : 1** light (`#5d6378` on `#f3f5fa`). The chip's background is opaque,
so a top row's `--hi-soft` tint under it changes neither figure. `--ink-dim` itself is not touched: it is admin-wide. The grip ⠿
(`.rc-grip`) is a non-text control on a separate question and also stays as it is. The rule is fenced in `scripts/check-mobile-css.sh`, as
DEB-6348's were, because no layout check would notice a regression to `--ink-dim`.

**FR-5, as amended again.** The codes' colour is the one thing on a desktop row that changes. Every position, size, gap and order that
FR-5 pins stays as it is, and so does the 0.00 px identity check.

No picture was drawn. The change is one declaration, moving to the ink the drawing already used and that `.rc-sys` beside it already uses,
and the contrast is a measured figure.

## Amendment 2026-12-25 (DEB-8785) — Settings → Downloads fits a phone too

The audit row DEB-8785 recorded four admin pages wider than a 412 px phone on prod pin `v1.79`: Ravilo → Layout at 1909 px, Settings →
Downloads at 603, Processing ▸ Subtitles at 438, and the Dashboard at 452. QA read all four again on DEB-10580 (prod, 2026-12-24,
412 × 915 and 375 × 667, touch on). Layout, Subtitles and the Dashboard fit at both widths, so nothing is built for them, and the retest
of this amendment reads all four again. **Downloads is 580 px wide at both widths.** It has two separate causes, and each one is enough on
its own to widen the page:

- **The Realtime ingest card, in its configured state.** The webhook address is a `span.mono.tiny` in a wrapping flex row. It is
  119 characters with no space (`overflow-wrap: normal`), so it has no break point and runs 545 px into a 342 px card. The page's
  content column is 418 px at a 1280 window (12-12 amendment), so a laptop draws the same overflow.
- **The qBittorrent path mappings.** Each mapping row is an inline `display:flex;gap:6px` row holding two `<input style="flex:1">`. An
  input's `min-width: auto` resolves to its intrinsic width of 221 px, so neither input ever shrinks, and the row needs about 515 px.

Downloads joins this file because it sits in the same Settings content column, and no other spec promises it a width.

**FR-12 — Settings → Downloads fits a phone.** At 375 × 667 and 412 × 915, with two path mappings and the ingest card in its configured
state with a 119-character address that has no space, `document.documentElement.scrollWidth` equals the viewport width on
`#/settings?tab=downloads`. No element of `#sect-crossseed` or `#sect-ingest` reaches past its card's right edge.

**FR-13 — The ingest address breaks anywhere.** The address `<span>` in `renderIngestCard()`'s configured branch (`Settings.kt`) gains
the class `ing-url`, and `design/app/wf.css` gets `.ing-url { overflow-wrap: anywhere; min-width: 0; }`. The address breaks across lines
at any character. It is never ellipsised or cut short, because the admin reads it to check what Jellyfin has been told. Its text, font and
size stay as they are, and so does *Test delivery now* beside it, which drops to the next line when the address leaves it no room (the row
already wraps).

**FR-14 — The path-mapping inputs shrink.** The mapping row's inline style in `renderQbPathMappings()` (`Settings.kt`) moves unchanged into
`.qbm-row { display: flex; gap: 6px; align-items: center; margin-bottom: 6px; }`. The inputs lose their inline `flex:1` to
`.qbm-row .input { flex: 1; min-width: 0; }`, and the ✕ loses its inline `flex-shrink:0` to `.qbm-row .qb-remove-mapping { flex: none; }`.
At 412 each input is about 134 px wide and scrolls its own text, as any input does. The arrow, the ✕ and its 44 px target (DEB-8244 FR-2)
are unchanged. The classes `qb-local`, `qb-remote` and `qb-remove-mapping`, the `data-qb-mapping` and `data-idx` attributes, and every
listener stay as they are, because saving reads them. At a 1920 window the row is narrower than its column, so the inputs grow exactly as
before. The `min-width` only acts when the row is overfull.

**FR-15 — Fenced.** The `.ing-url` rule and the three `.qbm-row` rules are listed in `scripts/check-mobile-css.sh`, like FR-9's.

**FR-16 — Tests.** `tests/e2e/settings-on-a-phone.spec.ts` gains a Downloads case:
- the stand-in is set up in the page only, and nothing presses Save. `**/api/settings/ingest-status` is routed to a configured status
  (reachable, plugin installed, no restart pending, destination configured) whose `destinationUrl` is
  `https://jellystructure.example/api/ingest/jellyfin?token=` padded with `x` to 119 characters. Two mappings are added with
  `#qb-add-mapping` and filled with `/srv/downloads/complete` → `/downloads/complete` and `/srv/downloads/incomplete` →
  `/downloads/incomplete`;
- at 375 × 667 and 412 × 915, FR-12's `scrollWidth` check, and the `.ing-url` and each `.qbm-row` end inside their card;
- at 1920 × 1080, the two inputs in a mapping row are equal in width and the row is one line.

Against the old code the phone checks fail and the 1920 check passes.

No picture was drawn. Both fixes keep the shipped look and only let it narrow. Neither changes a desktop row, and the change is four
declarations and two class names. The checkbox findings that came in on DEB-8785 were built under DEB-8244 FR-2 on DEB-10483, so they
are not in this amendment.

## Stand-in order for tests and QA

`GB, US, SE, NL, DK`: the round's cascade. It holds the longest name (*United Kingdom*), the longest board
(*Statens medieråd*) and the most codes (`NL`, six). Real catalog values only; none of it is household data.

## Owner decisions (2026-12-11, DEB-8241)

Asked in the Decisions tab with the round's pictures inline on DEB-8241.

- **The narrow row is option C, two lines and a ⋯ menu** (decision `c73b87c4`). Option A (▲ ▼ ✕ on line 1 at
  44 px) left the name 61 px at 375 and broke *Netherlands* and *Denmark* mid-word. Option B (a labelled action
  strip) came out four lines tall. Both were turned down.
- **The AI card is built as drawn** (decision `03b4c068`).
- **2026-12-13: a mouse or trackpad keeps ▲ ▼ ✕ and drag on the narrow row** (`pointer`, decision `a2ddfb8b`; FR-3a). `built`, the
  ⋯ menu on laptops too, was turned down.

## Non-goals

- **The code chips' contrast**, at first. It was kept out of the original FRs because FR-5 promised desktop does not
  change. It came in later as FR-11, in the 2026-12-14 amendment (DEB-8253).
- **The house tap size and *+ Add region*'s height** (~30 px). Those belong to DEB-8244 and its round. If that
  round settles a size other than 44 px before this is built, the ⋯ and the menu items take that size.
- **The Settings tab list and the Save button on a phone** belong to DEB-8240.
- **The per-title cascade trace card** on a title's page (`.rc-trace` in `detail.css`) is a different surface.
