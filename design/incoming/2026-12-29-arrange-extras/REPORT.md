# Arrange extras — round report

Admin, product design. Drawn through the shipped `wf.css`, `app.css`, `music.css` and `dashboard.css`
(linked, not copied), rendered at 1440 and 412 (×2) in both themes: 18 PNGs, named
`arrange-extras-<direction>-<state>.png`. Every title, file, runtime and count comes from `xa-data.js`.
Signals, default kinds, default names and resulting paths are *computed* from that data by FR-11/FR-12's
rules in `xa-kit.js`, not typed by hand.

## Directions

- **A · a card per title (recommended, all six frames).** Each title is a quiet panel inside the shipped
  modal, with its own reason line and its own Apply in its foot. It holds at 412.
- **B · one table (drawn once, for comparison).** It's denser, but *becomes* turns into a select, the
  refusal and the folder-of-its-own line have nowhere to go, Apply sits on a header row away from its rows,
  and it can't hold at 412.

## The three leans, as drawn

1. **A card per title.** Drawn as recommended. See B for the cost of the alternative.
2. **The kind picker is a native `<select class="input">`**, as the admin's other pickers are. An open
   native list never reaches a screenshot, so frame 3's open list is a drawn stand-in for Chromium's popup
   (`.xar-list`, canvas only).
3. **Leave it is the third option of one `.seg`** (*An extra · The main title · Leave it*). When it is
   picked, the kind and name fields go away and one quiet line says *"Stays where it is. It isn't proposed
   again unless the file changes."* There is no strike and no fade, and the title's Apply stays live,
   because it records the dismissal.

## Shipped classes reused, and the classes added

Reused: `.mu-modal` + `.card` (LooseFilmsUi's shell), `.seg`, `select.input`, `.field .input.rec-bad` +
`.rec-err`, `.badge flat|info|warn|ok|bad`, `.btn primary` + wf.css's own `.btn:disabled`, `.dot`,
`.ov-row` (the Dashboard row is pure dashboard.css), `.wf-table`, `.tabs2`, the Trailer card's markup.
**The title page's Extras card uses no new CSS (FR-9).**

Added, all under `.xa` (the modal's card) in `xa-round.css`, because nothing shipped fits:

- `.xa-t`: the per-title panel. `.xa-th`: its head. `.xa-owner`: the *belongs to* picker.
- `.xa-row`: the candidate row grid (tick, file, controls, the resulting path underneath). `.xa-file`,
  `.xa-path`, `.xa-meta`, `.xa-sig`, `.xa-ctl`, `.xa-name`, `.xa-to`, `.xa-gap` (the dashed *name* slot in
  the live path, warn when empty, bad when refused).
- `.xa-ctx` / `.xa-why`: the title's own video, another title's video, and the folder-of-its-own line.
- `.xa-tf`: the foot. `.xa-whynot`: the disabled reason.
- `.xa-res`, `.xa-steps`, `.xa-y`, `.xa-q`, `.xa-missw`: the result block.
- `.mu-modal.xa-modal .card { max-width: 1120px }`: the shipped modal is 520 px (`music.css`), or 780 px
  under `.ed-modal`. That's too narrow for three controls per row.
- An empty required name gets the **warn** edge (`--warn`), not `.rec-bad`'s red: it isn't an error yet.
  A refused name keeps the shipped red.

The light-theme inks are wf.css's own (`#8a5e05`, `#0f7852`, `#ad3528`), and the round adds no token.
Promotion would be a scoped block. Which served file it goes in, and its `SCOPED_FILES` row if it's a new
file, is the builder's call.

## Things I found that Bárður should know

1. **The brief says `wf.css` has no disabled rule. It has one:** `.btn:disabled, .btn[disabled]`
   (opacity .5, wf.css:308–314), which needs a real `<button disabled>`. LooseFilmsUi draws its buttons as
   `<span class="btn">`, and a span can't be disabled. The round draws `<button class="btn primary"
   disabled>` with the reason beside it in full ink (*"Name both videos to apply"*, linked by
   `aria-describedby`), plus one added line, `.xa .xa-tf .btn:disabled { border-style: dashed }`, to match
   processing.css's `.btn.dis`. On the gradient primary that dashed border hardly shows, so the reason text
   is what carries it.
2. **LooseFilmsUi's state pills are unstyled in production.** It emits `class="pill ok|warn|bad"`, and no
   served CSS defines `.pill`. This round uses `.badge` instead. That's a production defect for whoever
   owns phase 316, not something this round fixes.
3. **The stand-in data contradicts FR-11 on one signal.** The brief gives `title_t01.mkv` (80 min) the
   *much shorter* signal, but the longest video in `Kestrel Lane/` is 97 min, and 80 isn't under half of
   that. Because the signals are computed, the picture shows `title_t01` with *disc-rip name* only and
   `title_t02` (11 min) with both. Either the brief's runtime or the rule needs a word.
4. **Where the refusal row sits.** The brief puts `Bonus/interview.mkv` "under a film whose Radarr file it
   is" but names only three titles. I drew it inside **The Glass Harbour**'s card, where Radarr has the
   interview as the film's file (a mis-import, which is why it's refused). If it was meant to be a fourth
   film, it needs a name.
5. **What the Dashboard count counts.** I counted candidates that default to *an extra*, so the
   proposed main title `A1_t00` doesn't count, and the refused interview does. That gives
   **6 videos · 3 titles**, against the spec's example of 5 · 3. The spec should say which rule it means.
6. **Sizes weren't in the brief.** They're runtime × one rate per library (`RATE` in `xa-data.js`), so
   they can't disagree with the runtimes.
7. **Leave it vs unticked.** A row can be unticked (do nothing this time) or set to *Leave it* (never
   propose it again). I drew both because the spec has both, but an operator may not see the difference.
   One option is to drop the tick and keep only *Leave it*.
8. **Partly done has no way to look again.** The frame shows the state and History →, nothing more. A
   *Check again* button would be new behaviour, so I didn't draw it.
9. **The kind labels' Faroese** (and the strings in the directions doc) are drafts.

## What I saw only in the PNGs, and fixed

- The folder-of-its-own sentence broke into five flex columns (`display: flex` on a sentence holding `<b>`
  and `<code>`).
- *These belong to* wrapped onto three lines in the head.
- The required placeholder was cut off (*"…should s"*), so the name column is wider now.
- *Behind the scenes* collided with the select's chevron at 160 px, so the kind column is 174 px now.
- A refused name drew its path as `…/behind the scenes/Backstage/Encore.mkv`, which reads as a subfolder.
  The refused name is now marked in red inside the path.
- After Apply, the intro still said *"Nothing has been changed yet"*, and the *belongs to* picker stayed
  on a title that had already moved.
- Direction B said *"Name both videos"* on a title with one empty name.
- At 412 the → was orphaned above its path, and Apply's label sat at the left of a full-width button.
- The canvas trailer thumbnail's ▶ sat in the corner.

## Accessibility (from `probe.mjs`, DOM-measured)

**Contrast**, composited over the title panel (`--fill-2`):

| ink | dark | light |
|---|---|---|
| meta, folder, why line, leave-it line, resulting path, signals, foot | 5.95 | 5.47 |
| *Required*, the empty *name* slot, *Partly done*, *hasn't found it* | 8.54 | 5.23 |
| `.rec-err`, *Won't move* | 6.78 | 5.80 |
| ✓, *Moved* | 8.12 | 5.03 |
| `.seg` unselected / selected | 5.95 / 8.85 | 5.47 / 6.10 |
| the disabled reason | 11.85 | 15.92 |

**Sizes.** The smallest text is 11.52 px (`.badge`, the signal chips, shipped size). The smallest
control is the checkbox: 16 px at 1440, and 24 px on the phone frames under the coarse stand-in. **The
builder should wrap it in a `<label>` with a 44 px hit area on coarse pointers.** Under coarse, the
selects, inputs, `.seg` options and buttons are 44 px. No frame scrolls sideways.

**Names.** `.seg` is a `radiogroup` named *"<file> becomes"*. The checkbox is *"Include <file>"*, the kind
select *"Kind"*, the name input *"Name"* (`aria-required`, and `aria-invalid` when refused), and the
owner select *"Which title these belong to"*. Disabled Apply points at its reason through
`aria-describedby`.

**Reading order** per card: head → context lines → rows (file, signals, becomes, kind, name, resulting
path) → foot.

**Motion.** There is none. The resulting path changes in place, with no transition.

## Canvas concessions

`--blur: none`. The modal is absolute against the frame, with no max-height, so the frame grows to the
card instead of scrolling. The dashed outline on the Dashboard row is canvas only. The open native list
is a stand-in. `(pointer: coarse)` is repeated as `.xar-coarse`.

## Dropped from the inputs

There was nothing to drop. The brief carried no phase number, no `STATUS.md`, and no `specs/` or
`scripts/` file.

## Follow-up pass — one table (direction B, owner decision `334abeb8`)

`frames-table.html` draws B in A's states, from the same `xa-data.js` (unchanged) and the same builders
(`K.table` in `xa-kit.js`, which replaces the old comparison table): as it opens, *Leave it* chosen,
editing, and the results. Each is drawn at 1440 and 412, in both themes: 16 PNGs named
`arrange-extras-table-[phone-]<state>[-light].png`. The *folder of its own* line and the disabled Apply
are visible in the as-it-opens frame. The old one-frame comparison is dropped from `frames.html`.

The table has **five columns: File · Becomes · Kind · Name · Goes to**. The tick column is gone, as FR-12
now says. Each title is its own `<tbody>`, which runs: a header row → the title's own video and another
title's, as read-only rows → its candidate rows → a foot row.

### The four answers

1. **A refusal goes on its own row.** The row keeps its File cell, and **Becomes, Kind, Name and Goes to
   merge into one cell** (`colspan="4"`) holding `.badge bad` *Won't move* and the reason in full ink. A
   refused row has no controls, so there is nothing to lose. After Apply the row stays listed the same way.
2. **The *folder of its own* line is a full-width note row right under the title's own video.** The
   title's own video is a read-only row of the table: `.badge info` *The title* under Becomes, and its
   move (`→ <folder>/<title>/<file>`) under Goes to. The header row shows the folder change too
   (`Kestrel Lane/ → Kestrel Lane/Live at Harbour Hall/`). Cabin summer's *no title here yet* line uses
   the same note row, directly under the header.
3. **Apply sits in a foot row right under the title's last row, not on the header.** The foot holds
   what Apply will do (*"3 files move on the same disk. Nothing is copied."*) on the left, then the
   disabled reason in full ink, then Apply, on the right. It is the same foot markup as A's (`.xa-tf`,
   `.xa-whynot`, `aria-describedby`). The header row keeps the title, its library, *These belong to* and
   the folder. After Apply the foot says *Undo is in the title's History* · History →, and a partly done
   title adds **Check again** there.
4. **At 412 it is the same `<table>`, reflowed.** At 640 px and under, every table element is
   `display: block`. Each title becomes a bordered group, and each row becomes a stack: the file, then the
   `.seg` across the full width, then Kind, Name and Goes to, each under a small label (`data-l`,
   in the column-head style). The column heads stay for a screen reader only, and Apply runs the full
   width. **The build must set `role="table"`, `rowgroup`, `row`, `cell` and `columnheader` explicitly**,
   because `display: block` drops a table's implicit roles in some engines.

***Becomes* kept the `.seg`** at both widths (*An extra · The main title · Leave it*). At 1440 it sits in
a 286 px column. At 412 it runs the full width at 44 px, with each option a third.

### What it cost, and what changed against A

- **The modal is 1200 px wide, not A's 1120** (`.mu-modal.xa-modal.xb-modal .card`). That makes room
  for five columns with the placeholder whole. The column widths are fixed: Becomes 286, Kind 180,
  Name 262, Goes to 19%, and File gets the rest.
- **File and Goes to are relative to the title's folder**, which the header row carries: `Making of.mkv`
  in File, and `…/behind the scenes/Making of.mkv` in Goes to. Otherwise every row repeats the folder,
  and Goes to wraps over three lines.
- **A done row keeps its kind under Becomes**, with `✓ …/path` from Kind onwards. That lines up with the
  title's own row, which shows its badge under Becomes and its path from Kind onwards.
- **A stopped title keeps its rows editable**, with its result row above them and its Apply live.

### What I saw only in the PNGs, and fixed

- The name placeholder was cut off at 200 px, and still lost its last word at 240 px. Now 262 px.
- With the whole path in File, *Goes to* wrapped over three lines.
- On the results frame, done rows started their path under Becomes, while the title's row started under
  Kind.
- *Stopped* and the *no title here yet* note under it touched.
- A narrower File column wrapped *much shorter (11 of 97 min)* onto two lines inside its badge. The badge
  is `nowrap` now, and the column is wider.
- *Behind the scenes* touched the select's chevron at 170 px. Now 180 px.
- At 412 the *proposed* badge dropped onto its own line under the owner picker. They share one line now.
- At 412 the open kind list's canvas stand-in shrank the select to its text.

### Still open

- The disabled Apply on the gradient primary still barely reads as disabled at `.5` opacity in either
  theme, as A's did. The full-ink reason beside it carries the state.
- The inks and type sizes are A's classes, which `probe.mjs` measured above. I did not re-run the probe
  for B. Under `.xar-coarse`, B's controls are the same 44 px.
- Points 3, 4 and 5 of *Things I found* above (the stand-in's 80-minute rip, whose film the interview
  belongs to, and what the Dashboard count counts) are unchanged by this pass.

---

## Pass: one table, the folder-of-its-own line and 412 px

This is the short pass on the owner's pick, **one table** (decision `334abeb8`). It is drawn as FR-12's 2026-12-30
amendment rules it: no tick column, *Becomes* a `<select class="input">`, each title's Apply right-aligned on its
header row with the disabled reason beside it, a refused row with no controls, and the dashed `name` slot in *Goes to*.
There are four frames: `arrange-extras-onetable-1440`, `-1440-light`, `-412`, `-412-light`. They render from
`frames-onetable.html` + `xa-onetable.js` + `xa-onetable.css`, with `xa-data.js` unchanged. The Kestrel Lane concert's
row is derived from its existing `role: 'title'` file and `ownFolder`. The state shown is the `leave` edits:
A2_t01 is set to *Leave it*, both Kestrel Lane rips are unnamed, and the interview is refused.

1. **The folder-of-its-own line is a full-width sub-row (`tr.xa-own`)** directly under the title's header row. It
   sits on the header's `--fill-2`, in `--ink`, with an info dot: *"Gets a folder of its own: Jellyfin only finds
   extras beside a video that has one."* The header row has no bottom rule, so the line reads as part of the header.
   The concert's own row comes next: `Kestrel Lane - Live at Harbour Hall.mkv`, *Becomes* **The main title**,
   *Goes to* `Kestrel Lane/Live at Harbour Hall/Kestrel Lane - Live at Harbour Hall.mkv`. The extras' paths below it
   carry the same new folder.
2. **At 412 (the admin's `max-width: 640px` tier)** the table goes `display: block`, and the column heads hide.
   - Each file row is a block. The file name, meta and signals come first. Then *Becomes*, *Kind*, *Name* and *Goes
     to*, a line each, with the column label in a 74 px column to the left. The label comes from the cell's
     `data-label`, printed by `::before`.
   - An empty cell takes no line. So a *Leave it* row shows only *Becomes* and *Goes to*, and a refused row shows only
     *Goes to*.
   - The title header stacks: the title, the library badge, the folder, the reason, then Apply full width on its own
     line. The folder line follows it.
   - Under the coarse pointer, selects and inputs are 44 px. No frame scrolls sideways.
   - **The `check-mobile-css.sh` line:** `.xa .xa-tbl tr.xa-fr td:not(.xa-fc)::before { content: attr(data-label)`.
     It is the rule that makes a row a labelled stack. Without it, the 412 table is unlabelled boxes.
     `.xa .xa-tbl tr.xa-fr td:not(.xa-fc):empty { display: none; }` is worth a second line.
   - Every selector sits under `.xa .xa-tbl`, so the block promotes into `wf.css` scoped and touches no other
     `.wf-table`.

**Seen only in the PNGs, and fixed:** the header row's bottom rule cut the folder line off from its title. At 412,
`td:empty` lost to `td:not(.xa-fc)` on specificity, so empty cells still printed *KIND* and *NAME*. The refused row's
reason fell into the 74 px label column, one word per line. It is now one item with its badge.

**For Bárður:**
- **The concert's own row has no select.** It is Jellyfin's title already, and setting it to *An extra* or *Leave
  it* would mean something FR-12 does not define. It reads *The main title* as plain text, with *Jellyfin's title*
  in its meta. Cabin summer's proposed main title, `A1_t00`, keeps its select. If the builder should offer a select
  here too, that needs a rule.
- **The table drops two things the cards carried:** the *These belong to* picker for a folder with two concerts, and
  the *Another title — not touched* context line for `Unplugged at the Lighthouse`. The brief didn't ask for them. If
  either should stay, it is one more sub-row of the same kind as `tr.xa-own`.
- **There is a disabled Apply in the light theme.** wf.css's `.btn:disabled` at opacity .5 leaves white on a pale
  gradient, so the reason in full ink carries it, as in the first round.
- **The briefs overlap:** DEB-11749, filed a minute earlier, asks for B in all of A's states, *Becomes* as a `.seg` if
  possible. A second run is drawing it in this folder (`frames-table.html`, `arrange-extras-table-*`). This pass
  follows the newer amendment (a select) and keeps to its own files, so neither run overwrote the other. Which one
  FR-12 takes is yours.

**Contrast:** the inks are the first round's (table above): labels and meta are `--ink-soft` (5.95 dark / 5.47
light), and the folder line, the reason and *The main title* are full `--ink`. No new ink.
