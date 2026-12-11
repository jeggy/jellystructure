# Settings on a phone — the tabs in one row and Save within reach

Design round for **DEB-8249**, briefed by Bárður, source investigation **DEB-8240**. Product design:
it lands under `design/incoming/2026-12-11-settings-on-a-phone/`.

Three directions drawn at **412×915** and **375×667**, both themes, with **1280×900** proved
unchanged. **62 PNGs**, every one opened and looked at one at a time, several magnified.

---

## The recommendation

**Option A — the tab strip and the save bar.** It is Bárður's lean and the pictures hold it up, but
not for the reason the brief leads with. A is the only one of the three that can say **which tab**
holds the unsaved change, and that is the question the page actually raises: one Save sends all
eight tabs, so an edit on Download tools sits unsent while you read Notifications. B and C can say
*something is unsaved* (C) or nothing at all (B). A says *Unsaved changes on **Download tools***,
and the tab name is a link that takes you there.

A is also the only one that holds the whole of **R1**. R1 asks that every tab's red count still
shows; a closed native `<select>` paints only the selected option, so in B and C a count on a tab
you are not on is invisible. `settings-b-other-tab-412-dark.png` is a phone with two failing
connections and an unsaved Bazarr URL, and it shows neither.

**Where A is weaker than the other two, stated plainly:** its bar appears only when something is
unsaved, so when the page is clean Save is where it is today — at the top. R2 reads unconditionally
(*from any scroll position on any tab*), and A meets it only where there is something to save.
Pressing Save on an unchanged page is a no-op today, so I do not think that is a real gap, but it is
a gap against the letter of R2 and it is Bárður's to judge, not mine to define away.

---

## The numbers (measured off the frames, not modelled)

`settings-headroom-412.png` · `settings-headroom-375.png` — **diagnostics, not pictures for the owner.**

| | A · bar | B · sticky header | C · floating |
|---|---|---|---|
| sticky top, 412 | 54 px | **219 px** | 54 px |
| sticky top, 375 | 54 px | **276 px** | 54 px |
| sticky bottom | 96 px (only when dirty) | — | — |
| floating | — | — | 56 px |
| **screen left for the page, 412** | 765 px · 84 % | 696 px · 76 % | 861 px · 94 % |
| **screen left for the page, 375** | 517 px · 78 % | **391 px · 59 %** | 613 px · 92 % |

**The brief asked what B costs on a 375×667 screen. It is 276 px — 41 % of the phone, permanently,
before a single field.** At that width the shipped page bar wraps to three rows (the h1, then the
failing *Test connections* button, then Save on a line of its own) and the picker goes under it.
`settings-b-scrolled-375-dark.png`.

**The tab strip**, both widths: eight chips laid end to end are **932 px**. At 412, 410 px is on the
screen and **3 chips** are fully visible; reaching the last tab is **522 px of scroll**. At 375 it is
373 px, 3 chips, **559 px**.

---

## Contrast — R8

`settings-contrast.png` — eighteen pairs, both themes, WCAG 2.1, every translucent token composited
down its chain first (a `--hi-soft` or a `--ok-soft` number read straight off the token means
nothing). **No `--ink-dim` anywhere in the round.**

Everything this round adds passes in both themes. Lowest is **4.56 : 1**. The bar's sentence is
`--ink` at 11.85 : 1 dark and 15.92 : 1 light — it is the sentence that stops work being lost, so it
does not recede to `--ink-soft`, even though `--ink-soft` would have passed at 5.95 / 5.47.

**One FAIL, and it is the shipped page's, not this round's.** The field's refusal hint is a literal
`<span style="color:var(--bad)">` written by `Settings.kt`'s save handler, and `--bad` is `#ff6f61`
in *both* themes — the light theme overrides `--ink`, `--fill` and the rest, but not the four status
hues. On a light card that is **2.64 : 1**. R4 asks for the field to be marked "the way it does
today", so the frames draw today's ink and the readout puts the number on the record.
**The fix is one line and it is DEB-7909's family rather than this round's:** `#ad3528`, the
light-theme bad ink DEB-8198 measured and landed on `.badge.bad` on 2026-12-11, reused. Bárður's
call where it goes.

The round hit the same thing in its own markup — *Leave without saving* is the only place here that
puts `--bad` on an ink rather than in a `.badge` — and it read **2.37 : 1** on light in the first
render. It now carries `#ad3528` in light, 5.50 : 1. **Nothing but the instrument would have caught
either one.**

---

## R5 — desktop unchanged, proved rather than promised

`settings-desktop-identical.png`.

The 1280 frames render from **the same markup the phone frames use**. Above 640 px the strip, the
picker, the bar and the floating Save are `display: none` — absent, not restyled, so they contribute
no box, no margin and no stacking context — and `.set-head`, the one new wrapper, is given no
position, margin, padding, border or background, so the margin collapse between `.pagebar`'s 8 px
bottom and `.page-sub`'s 2 px top resolves to the same 8 px it does today.

The instrument lays the **shipped** flat markup out in a column of exactly the round's width and
compares twelve children:

> 12 children: Δx, Δy, Δwidth and Δheight are **0.00 px** everywhere.
> The strip, the picker, the bar and the floating Save are **absent**, not restyled.
> Desktop is unchanged.

---

## What only the pictures showed

Seven, and no fence can see any of them.

1. **Option A had no tab picker at all.** §2 of the round's stylesheet hides every picker above the
   phone tier and option A never turned its own one back on. Sixteen frames came back answering R1
   by not drawing it.
2. **The strip did not scroll to its own current chip.** State 3 came back with the admin on
   *Notifications* and the strip showing *Connections* highlighted, with the tab they were actually
   looking at 522 px off to the right. A picture of a tab picker that does not show the current tab
   is a picture of a different direction. The build must scroll the active chip into view.
3. **`scroll-snap-type` dissolved the current chip's own left edge — and this one was only visible
   at 4×.** A snap container re-snaps *after* a programmatic `scrollLeft`, and with
   `scroll-snap-align: start` on every chip it aligned chip 1's start to the scrollport's start,
   eating the strip's 18 px `padding-left` and landing it at `scrollLeft 18`. The left fade's "is
   there anything past this edge?" test read 18 > 2 as *yes*, and the **current** chip was drawn with
   its first letter, its border and its fill fading into the page. At 1× it looked like a soft edge.
4. **Two scrims stacked.** The drawer's `.nav-backdrop` and the dialog's `.pair-back` are both ~0.65
   black, and state 6 came back with an open drawer nobody could read. When the guard is up, the
   guard's scrim is the page's scrim.
5. **`.pair-back` and `.nav-backdrop` carry a *literal* `backdrop-filter: blur(…)`**, not
   `var(--blur)`, so the frame-level `--blur: none` did not reach them and the render was fighting a
   blur the canvas rules forbid.
6. **The strip read better below the `.page-sub` line**, where the rail sits on desktop, than under
   the page bar — the sub line otherwise separates a tab from its own content.
7. **The `rnd-tapped` highlight leaked into the 1280 frame**, so *Users & devices* sat there hovered
   in a picture whose whole job is to be the page exactly as it is today.

---

## Findings about the shipped page — for DEB-8240's list, not for this round

Drawn faithfully and reported rather than quietly fixed.

- **`.hint` is styled only inside `.field`** (`wf.css:309`). The Notifications card's
  `<div class="hint">` and the API-keys card's `<p class="hint">` are therefore **completely
  unstyled** — full body size, default ink. On a phone it is glaring: see *Fires once per scan if any
  items remain unmatched* in `settings-a-other-tab-412-dark.png`, set larger than the label above it.
- **The field refusal ink fails 4.5 : 1 on light** — 2.64 : 1, above.
- **The scan dock is 340 px wide at `right: 24`.** At 375 that leaves **11 px** of page beside it and
  it reads as a sheet rather than a dock (`settings-b-dock-375-light.png`). I deliberately did **not**
  narrow it: it would have hidden the collision these frames exist to show, and the dock is not this
  round's to change.
- **`applyConnFails` rewrites the page bar's button to "Test connections — issues found"** whenever
  anything is failing, which is 31 characters in a `.btn.sm`. At 412 it takes a whole row; at 375 it
  takes a row and pushes Save onto another. Every frame but the Processing one is in that state, so
  it is what the page bar on a phone actually looks like most of the time.
- **`.app-main2` keeps `padding-bottom: 120px` at phone widths.** With a sticky bar at the end of the
  page reserving its own room on top of that, the bottom of a tab is ~200 px of nothing
  (`settings-a-scrolled-412-dark.png`). Worth a look when the bar lands.
- **The drawer's tap/hover highlight (`--fill-3`) is nearly invisible in the light theme** —
  `#eceff6` on a white-ish drawer (`settings-a-leave-drawer-412-light.png`).

---

## Open questions for Bárður

1. **R2's letter versus A's conditional bar.** When the page is clean, A has no bottom Save. Is that
   acceptable, or does A's bar need a clean state (e.g. a quiet *Nothing to save* row)? My lean: leave
   it conditional — a permanent bar for a button that does nothing is B's cost without B's benefit.
2. **The leave guard at every width.** Drawn at every width, which is the brief's lean and mine.
   The owner's to confirm; it is the one decision in this round he was told he would get.
3. **The edited-field marker is phone-only.** The amber inset bar on an unsaved field
   (`.set-edited`) is scoped to ≤ 640 px because a border colour is a pixel and R5 asks for a
   pixel-identical desktop. It is useful at every width and carrying it there is one line — but it
   costs the round its proof. Which way?
4. **Where the field-refusal ink fix goes** — here, or a row of its own beside DEB-7909.
5. **A stand-in for the scan dock's current-file line.** The brief names none, so `#dock-file` is
   drawn **empty** and no filename was invented. A real dock mid-scan always has one; if a picture
   needs it, the stand-in has to come from the brief.
6. **The refused field carries two marks at once** — the amber *unsaved* border and the red refusal
   hint. They are two different facts (it is still unsaved, *and* it was refused) and I drew both.
   If one is wanted, say which.

---

## Decisions taken in the drawing, with reasons

All six are in the directions doc's table. In short: **strip, not `<select>`** (R1's counts); **the
picker does not stick** (sticking it is option B, and option B costs 41 % of a 375 screen); **the
leave guard at every width**; **the bar replaces Processing's own note on a phone**; **the bar owns
the bottom edge and the dock rises above it**; and **the bar does not name the tab you are already
standing on**, so that a name in it always means *somewhere else*.

---

## New classes

Every one checked against the whole repository with `git grep -w` before use — `set-section` and
`set-pagebar` already exist, so `set-` is an established prefix here and a collision inside it was a
live possibility:

`set-tabwrap` `set-tabwrap-l` `set-tabwrap-r` `set-tabs` `set-tab` · `set-pickwrap` `set-pick` ·
`set-head` · `set-bar` `set-barmsg` `set-bartext` `set-bardot` `set-barlink` `set-baracts`
`set-barbtn` `set-barsave` · `set-fab` `set-fabdirty` `set-fablbl` · `set-leave` `set-leavecard`
`set-leavebody` `set-leaveacts` `set-leavestay` `set-leavego` · `set-rail` `set-body` `set-edited`
`set-editedfield` `set-pfnote` `set-pfdirty` `set-dirty` `set-opt-a|b|c`.

**No new colour value.** The bar is `--fill-2` behind `--ink` with a `--line-2` top edge; the dirty
dot, the edited field and the unsaved tag are `--warn`, which is the shipped semantic for
dirty/mixed; the results are the shipped `.badge.ok` and `.badge.bad` including DEB-8198's
light-theme inks. The one value written as a hex is `#ad3528`, and it is not new either — it is
DEB-8198's measured light-theme bad ink, reused.

---

## Canvas concessions (PROCESS.md)

- **`--blur: none` on every frame**, plus `backdrop-filter: none` on `.pair-back` and
  `.nav-backdrop`, which carry a *literal* blur rather than `var(--blur)`. `backdrop-filter` **is**
  production CSS (`--blur` on every `.card` and `.box`, and the 54 px top bar's own `blur(8px)`) and
  it breaks the screenshot render. **The live admin keeps its glass.**
- **The aurora field** is `body.wf-body::before`, which is `position: fixed` and would paint once
  behind sixty-two frames. `.rnd-frame::before` redraws the same three radial gradients inside each.
- **`position: fixed` → `absolute`** for the drawer, the nav backdrop, `#dock-stack` and the leave
  dialog. Same offsets; a different containing block. `#dock-stack` is an *id* in `app.css`, so the
  override is written `.rnd-frame #dock-stack` — a class would simply have lost to it.
- Every SVG gradient id is **minted from a counter**.
- The frames are **real scrolling windows**: `.rnd-screen` is `overflow-y: auto` at the device's exact
  screen size, so every `position: sticky` in the pictures is the shipped rule resolving against a
  real scrollport. No transforms, no negative margins.

---

## Dropped, and why

- **The Music providers card** (`#sect-musicprov`, also `data-tab="connections"`) is in the shipped
  Connections tab and the brief's card list does not name it. Not drawn; it changes nothing about any
  direction, and the brief's list is the brief's list.
- **The Chromecast card is drawn in its shipped *off* state** (switch + one paragraph). Its
  on-but-unregistered state is five registration steps long and none of it is about this round.
- **The API-keys reference `<details>` is drawn closed**, as it ships.
- Nothing arrived in this round's inputs that belongs to the never-landed list — no `STATUS.md`,
  nothing under `specs/`, `scripts/` or `.github/`, no `CLAUDE.md`, no `i18n/*.json`.
- **No network reference of any kind.** Every `http`/`https` literal in the round was read: they are
  `media.example.net`, `watch.example.net`, `10.0.0.20`/`10.0.0.21` and `cast.google.com` — the
  brief's stand-ins and one shipped product link. No library title, no real host, no key.

---

## The files

| | |
|---|---|
| `frames.html` | every frame, parameterised `?w=375\|412\|1280&theme=dark\|light` |
| `settings-save-data.js` | one array per fact — tabs, stand-ins, the bar's words, the nine features, the sidebar, the strings |
| `settings-save-kit.js` | the builders; one page, three options, no second markup path |
| `settings-save-round.css` | `set-*` production candidates, `rnd-*` canvas furniture |
| `Settings On A Phone - Directions.html` | the directions doc |
| `png/` | 58 option frames + 2 desktop + 4 diagnostics |

Rendered with `scripts/render-design.sh`, six runs — three widths × two themes. `identify` run on
all 62: every phone frame is exactly 412×915 or 375×667 and both desktop frames are 1280×900.

**The four diagnostics are not among the owner's pictures:** `settings-contrast.png`,
`settings-headroom-412.png`, `settings-headroom-375.png`, `settings-desktop-identical.png`.
