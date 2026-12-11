# Settings saves from anywhere on a phone, and never loses an edit silently

Task: DEB-8240

> Found in the admin's mobile audit (DEB-8238, 2026-12-11). On a phone, Settings opens on an eight-row tab
> list, and its only Save button sits at the top of a page that is about 6,300 px tall on Connections.
> Leaving the page at any width throws unsaved edits away without a word.

## Scope

Admin frontend only: `ui/Settings.kt`, `ui/SettingsProcessing.kt`, the route handler in `Main.kt` (for the
leave guard), and new `set-*` classes in `design/app/wf.css` (`app.css` only for the scan dock's offset).
No backend, no wire, no Ravilo client. `PUT /api/config` and what it accepts are unchanged.

The design is the round in `design/incoming/2026-12-11-settings-on-a-phone/` (DEB-8249, commit
`fc0392688`), **direction A**. The directions doc there lists the build pitfalls the round found. The
round's `settings-save-round.css` is where the classes are ported from, but **not its canvas concessions**:
`--blur: none`, `position: absolute` on the drawer, dock and dialog, and the `rnd-*` classes are there only so
the frames render.

**Owner decisions, 2026-12-11 (Decisions bundle `e1ec718c`):**
- *Which design?* **A · Save bar.**
- *Should desktop get the unsaved-changes protection too?* **Every width.** FR-2's edited mark and FR-5's leave
  guard therefore apply on desktop too. Everything else here is phone-only, and desktop layout does not move.

The rail that introduced the tabs (Phase 55) was pruned from the tree. This spec now owns the Settings shell's
tab picker, Save placement and unsaved-change behaviour.

**Today, for the record.** One Save sends all eight tabs: `readForm()` builds the whole `AppConfig`, and the
tabs only hide panels (`.set-section[data-tab]`, `.tab-show`). An edit on one tab stays unsent while you look at
another. Only Processing says so, with its `pf-dirty` note. There is no `beforeunload` and no route guard.
The result line `#settings-msg` sits at the top of the page.

**On the constitution's "the frontend renders server-pushed state only".** FR-2 compares the admin's own unsent
edits with the config the server last sent. That is not a server fact accumulated locally, so it is not what
that rule forbids. Processing's `pf-dirty` (`draft != saved`) has shipped the same comparison since DEB-1664.
No counter or status is derived.

## Requirements

### FR-1 — On a phone, the tabs take one row

At `max-width: 640px`, the eight tabs (Connections · Libraries · Processing · Metadata · Download tools ·
Notifications · AI · Advanced) are one horizontally scrolling strip of chips. Rules:
- The strip sits below the `.page-sub` line, where the rail starts on desktop.
- Each chip is ≥ 44 px tall and keeps its red `nav-badge` count.
- The current tab's chip is scrolled into view when the page opens and whenever the tab changes, with a
  44 px lead-in so the edge fade doesn't cover it.
- Each edge fades only while there is more strip past that edge.
- **No `scroll-snap-type`.** The round found that a snap container re-snaps after a programmatic `scrollLeft`
  and eats the strip's own padding.
- The strip does not stick. Choosing a tab scrolls the page to the top of that tab's content.

Above 640 px the rail is the shipped one, untouched.

### FR-2 — Settings knows what is unsaved, per tab

Settings keeps the config the server last sent (on load, and after every successful save). A tab is
**unsaved** when any value that Save would send from it differs from that config. This covers every input,
select and textarea, plus the state that isn't an `<input>`:
- the toggles drawn as `<span class="toggle">`;
- the qBittorrent path mappings;
- Processing's `draft`;
- the Metadata providers that Save sends after the config.

Typing a value back to what was saved makes it clean again. Secret fields left at their `(unchanged)`
placeholder are clean. Controls that act at once instead of through Save (*+ Create key*, *Revoke*,
*Check*, *Test*, the scan buttons) never make a tab unsaved.

At **every width**, a field whose value differs carries the amber edited mark (`.set-edited`, an inset bar in
`--warn`). Desktop gets it too (owner, every width).

### FR-3 — On a phone, a save bar appears whenever something is unsaved

At `max-width: 640px`, while any tab is unsaved, a bar sits at the bottom of the screen:
- a `--warn` dot;
- a sentence in `--ink`;
- **Discard** and **Save** buttons, each ≥ 44 px tall.

**The sentence:**
- If the only unsaved tab is the one you are on: *Unsaved changes*.
- Otherwise it names the other unsaved tabs, never the current one: *Unsaved changes on Download tools*, or
  *Unsaved changes on Connections and Download tools*. Three or more tabs are joined with commas and a final
  *and*.
- Each tab name is a link that switches to that tab (FR-1's scroll-to-top applies).

**Save** in the bar does exactly what the page-bar Save does. **Discard** puts every tab's values back to the
config the server last sent, without asking, and the bar goes.

**How it sits on the page:**
- `position: sticky; bottom: 0` at the end of the page content, **not** `position: fixed`, so it reserves its
  own room and never covers the last card.
- `z-index: 85`: above `#dock-stack` (80), below the drawer's backdrop (90) and the drawer (95).

When nothing is unsaved there is no bar, and Save is where it is today, at the top. Above 640 px there is never
a bar.

### FR-4 — The result appears where Save was pressed

On a phone, after a Save:
- **Success:** the bar shows *Saved.* in the shipped `.badge.ok`, centred, with no buttons. After 3 seconds,
  with nothing unsaved, the bar goes. An edit during those 3 seconds brings back FR-3's bar.
- **Refusal:** the bar shows the server's own words in `.badge.bad`, e.g. *Ravilo Web address: That does not
  look like a web address*, and keeps Discard and Save, because the change is still unsaved. The refused field
  keeps its red hint, as today. If that field also carries the amber edited mark, both marks stay: they are two
  different facts.
- **Partial success:** *Saved, except the Metadata providers — couldn't save those.* follows the refusal form.
  The providers card stays unsaved.

`#settings-msg` at the top behaves as today, at every width.

### FR-5 — Leaving with unsaved changes asks first (every width)

While any tab is unsaved, any navigation that leaves `#/settings` is stopped first, and an in-page dialog asks.
That includes a sidebar or drawer link, the command palette, and the browser's back or forward button.

**The dialog:**
- Title: *Leave Settings without saving?*
- Body: *{Tabs} have changes that have not been sent to the server. Leaving loses them.* Here {Tabs} names
  every unsaved tab, the current one included, joined as in FR-3. With exactly one tab it reads *… has
  changes …*.
- Buttons, each ≥ 44 px tall on a phone: **Keep editing** (primary) and **Leave without saving** (the
  bad-coloured ghost button).

**What each answer does:**
- **Keep editing** leaves the admin on Settings with the URL unchanged and every edit intact.
- **Leave without saving** completes the navigation they asked for.

**Details:**
- Switching tabs inside Settings never asks.
- When the drawer is open beneath the dialog, the dialog's scrim is the only scrim. They don't stack.
- A reload or a closed browser tab with unsaved changes gets the browser's own `beforeunload` prompt, whose
  wording the page can't set.
- With nothing unsaved, nothing ever asks.

### FR-6 — On a phone, the bar replaces Processing's own note

At `max-width: 640px`, Processing's *Changes on this tab apply when you press Save.* (`pf-dirty`) is hidden,
because FR-3's bar says the same thing and more. Above 640 px the note is unchanged.

### FR-7 — The scan dock clears the bar

While the bar is up on a phone, `#dock-stack` rises by the bar's measured height. The height is published as a
custom property by the code that shows the bar, so the offset can't drift from it. The bar owns the bottom
edge.

### FR-8 — Desktop does not move

Above 640 px, the Settings layout is pixel-identical to today's. The round measured Δ 0.00 px on twelve children
(`settings-desktop-identical.png`). The only desktop changes are FR-2's edited mark and FR-5's dialog, both by
owner decision.

### FR-9 — Four shipped defects on this page, fixed with it

1. **The refusal hint is readable in both themes.** The red hint that the save handler writes under a refused
   field (today an inline `style="color:var(--bad)"`, 2.64:1 on the light card) becomes a class. That class
   uses the bad ink `.badge.bad` already uses (light `#ad3528`, DEB-8198), and it reaches 4.5:1 in both
   themes. The leave dialog's *Leave without saving* uses the same ink.
2. **Hints outside a `.field` are styled.** `.hint` is styled only as `.field .hint` (`wf.css:309`). The
   Notifications card's `div.hint` and the API keys card's `p.hint` render at full body size in the default
   ink. They take the same size and `--ink-soft` as a field's hint.
3. **On a phone, *Test connections* doesn't push Save onto a row of its own.** At ≤ 640 px the button reads
   *Test connections* plus its red count pill. The *— issues found* suffix that `applyConnFails` adds is
   dropped at that width, because the pill already says it. Above 640 px it is unchanged.
4. **No double bottom padding.** On Settings at ≤ 640 px, `.app-main2`'s 120 px bottom padding doesn't stack
   with the bar. When the bar is up, the last card ends no more than 24 px above it.

### FR-10 — The look lives in `wf.css`

New classes are named `set-*`, ported from the round. The round checked each name against the repository:
`set-tabwrap`, `set-tabs`, `set-tab`, `set-head`, `set-bar`, `set-barmsg`, `set-bartext`, `set-bardot`,
`set-barlink`, `set-baracts`, `set-barbtn`, `set-barsave`, `set-leave*`, `set-edited`, and the rest the build
needs from that list. Inline styles on the elements this spec touches move into those classes. No new colour
token: the bar is `--fill-2` behind `--ink` with a `--line-2` top edge, and the marks are `--warn`. Body text
and the bar's sentence reach 4.5:1 in both themes, and no text a reader needs is in `--ink-dim`.

The new controls start at 44 px. DEB-8244 sets the admin-wide touch size later, and these controls follow it if
it differs.

## Acceptance

- `tests/e2e/settings-save-bar.spec.ts` (Playwright, the repo's harness beside `settings-processing.spec.ts`; the name
  `settings-on-a-phone.spec.ts` was taken by DEB-8241's spec).

  At **412×915** and **375×667**:
  - the strip is one row with the current chip in view;
  - no bar appears on a clean page;
  - editing the Bazarr URL on Download tools and switching to Notifications shows
    *Unsaved changes on Download tools*, and its link returns to Download tools;
  - Save from the bar shows *Saved.* and sends one `PUT /api/config`;
  - a refused save shows the server's words in the bar and keeps the bar up;
  - Discard restores the field and the bar goes;
  - with an unsaved edit, clicking a drawer link shows the dialog. *Keep editing* keeps the URL and the value;
    *Leave without saving* navigates.

  At **1280×900**:
  - the bounding boxes of the page bar, rail and first card match today's;
  - an edited field carries the mark;
  - the leave dialog fires.
- `scripts/check-mobile-css.sh` registers the strip's no-snap rule and the bar's `position: sticky`, so a later
  CSS sweep can't drop them unnoticed.
- QA: the Pixel 7 in Chrome against the prod admin at portrait width, plus a desktop browser check that the wide
  layout didn't move.
