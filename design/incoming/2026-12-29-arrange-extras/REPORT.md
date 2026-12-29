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
