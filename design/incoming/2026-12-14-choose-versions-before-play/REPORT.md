# Choose which versions play before Play all — design round report

Round: `design/incoming/2026-12-14-choose-versions-before-play/`
Surfaces: Ravilo music mode on the **phone** (412 dp, plus one 360 dp frame) and on the **desktop**
(1280, inside the real page shell). The TV, the receiver and Ravilo Web have no music artist or
album page, so none of them is in this round.
Kind: **product design** — it ships in every instance, so it lands under `design/incoming/`.

20 PNGs in `png/`: 13 phone (`choose-versions-phone-*`), 7 desktop (`choose-versions-desk-*`).
Sources: `data.js`, `round.css`, `frames-phone.html`, `frames-desktop.html`, `directions.html`.
Every count in every picture is computed from `data.js` by the spec's own two functions — FR-3's row
list and FR-4's filter — so no two pictures can disagree with each other or with this report.

---

## 1. What was picked, for each of the four open points

| # | Open point | Picked | Why |
|---|---|---|---|
| 1 | The ⋯ in a menu row | **C2 — the ⋯ with a hairline before it** (your lean, the divider half) | It is the same 1 px `--line-2` divider the **Play all \| ▾** control directly above already draws between its two halves. The question is not what the glyph means but *where the row stops*, and only the hairline answers it. |
| 2 | The tick | **Rounded-square checkbox**, 22 px, radius 6 (your lean) | Filled-vs-outline is the clearest two-state mark at this size, and five of them read as one column. The switch alternative is drawn in `c3-switch` and is worse for two reasons visible in the picture. |
| 2b | Dimming an unticked chip | **No** | At .42 the chip is close to unreadable, and the chip is the row's *name*. It also repeats what the tick already says, and costs the type's colour — the only thing tying the row to the song rows it filters. `c4-dim-chip` is the argument. |
| 3 | Where the count sits | **Your lean, taken unchanged** | Chip, then `9 songs` in dim meta, then the tick at the trailing edge. Nothing in the pictures argued against it. |
| 4 | The desktop's form | **Popover under the Play all ▾ control**, 320 px (your lean) | It opens where the ⋯ that opened it was and leaves the page readable. The centred dialog is drawn in `c5-dialog-desk`: it dims the whole window, sidebar included, for a five-row list, and loses the line back to the control. |

No third option was invented for any of the four.

**On your question for point 1 — does the ⋯ read as "more of this row", or get confused with a play
target?** As "more of this row", in both C1 and C2. The glyph is the one the song row already uses
for its own overflow menu, so it carries that meaning in from everywhere else in music mode. The
real risk is the other one you named — that the thumb does not know the row has two targets — and
that is what C2 fixes.

---

## 2. What broke, and what only the picture showed

Four defects. Every one of them was invisible in the markup.

1. **The ⋯ took the whole row and every label collapsed to nothing** (first render, state 1). The
   shipped `.re-menu button` sets `width: 100%` — specificity (0,1,1). A bare `.cv-dots { width:
   48px }` is (0,1,0) and **loses**. Both children are now addressed as `.re-menu .cv-row > .cv-*`.
   Same trap, same fix, on `.dx-pam .mi`. This is the specificity cousin of the promoted-rule
   source-order trap: a round that links production CSS inherits production's specificity too.
2. **The unticked box was effectively invisible.** `--line-2` at 1.5 px measures about **1.6:1** on
   `--bg-2`. Magnified 3×, the first render's unticked rows read as rows with *nothing* on them
   rather than as rows that are *off* — and the box is the only sign a type is off. Now `--ink-dim`,
   which holds in daylight as well as in the four dark skins.
3. **The primary button scrolled out of sight.** `.mp-sheet` is `max-height: 78%; overflow-y: auto`,
   so a long popup scrolls as one block. At ten types on a 360 × 780 phone the count line *and* the
   button both landed below the fold — round 8's defect exactly, a sheet covering the very button
   its own sentence tells the reader to press, with the added harm that *Nothing left to play* would
   be invisible at the moment it mattered. The sheet is now a flex column: heading, count line and
   button fixed, **only the type list scrolls** (`stress-ten-types`).
4. **The centred-dialog frame rendered as overlapping fragments.** Its rows were scoped to
   `.cv-pop` and the dialog is `.cv-dlg`, so none of the row rules applied. Both containers now
   share one `.cv-body`, which also makes the comparison honest: the two frames differ in the
   container and in nothing else.

**Two good properties confirmed by looking, worth keeping on purpose:**

- On the phone the sheet is anchored at `bottom: 0`, so it grows **upward**: when the answer
  arrives the rows appear above and the **button does not move**. Compare `s04-popup-loading` with
  `s02-popup-first`.
- The focus ring is drawn **inset** (`outline-offset: -2px`). An outside ring on the first or last
  row of a popover with `overflow: hidden` is clipped on one side, which round 11 shipped once as
  two stray hairlines. `s11` shows one ring, on one row.

---

## 3. Measured

| Thing | Value | Note |
|---|---|---|
| ⋯ target, phone | **48 × 52 dp** | Beside the label's own target, never overlapping it. A 34 px glyph with a 48 px `::after` would reach 7 px into the label on each side; two overlapping targets on one row is what FR-1's second sentence exists to prevent. |
| Menu row height | **52 dp**, unchanged | The ⋯ adds no height. |
| ⋯ glyph on `--card-2` | ≈ **3.0:1** | `--ink-dim` #6b7290 on #1b2031. Above 3:1 for a non-text control, and deliberately secondary — your lean's "dim ink". |
| Unticked box, before | ≈ **1.6:1** | `--line-2`. Rejected. |
| Unticked box, now | ≈ **3.4:1** | `--ink-dim`. |
| Type row height | **56 dp** | `.mp-row` unchanged. |
| Sheet cap | **78 %** of the screen | Shipped. The list scrolls inside it. |
| Desktop popover | **320 px**, rows **36 px** | `.dx-pam` widened; the dialog alternative is 340 px, `.dx-dlg`'s own width. |
| Longest chip, Danish | **Mellemspil** | Fits at 360 dp with room to spare (`s09`). |

---

## 4. The round's own states

Drawn: 1–9 on the phone exactly as the brief names them, 10 and 11 on the desktop, plus the ten-type
stress list, the desktop pairs of states 2, 4, 7 and 8, and one frame each for the three rejected
alternatives.

**Skipped, named rather than quietly left out:**

- **Error** and **offline** — FR-3 routes a failed request to the row's existing toast and *closes*
  the popup, so there is no error state inside the popup to draw.
- **10-foot focus** — the TV has no music artist or album page (R380 FR-R380-9).
- **Faroese** — drawn in neither frame. Danish is the longer of the two for every string in this
  round, and the Faroese drafts are in `directions.html` and in the spec. Say if you want it drawn.

---

## 5. Nothing was dropped from the inputs

No `STATUS.md`, nothing from `specs/research-reports/`, nothing under `scripts/`, no `CLAUDE.md`
turned up in this round's inputs, so nothing was dropped. The owner's screenshot on DEB-8577 was
**not** copied into the round, as the brief required; the artist page here is rebuilt from the
shipped builders with the invented stand-ins. No cover art, no artist photograph: the wordmark
fallback and the initials circle throughout. No network reference in anything that lands.

---

## 6. Drawn from the spec, because the mockup does not have it today

Two things, both flagged here so nobody reads them as existing reference:

- **The artist page's ▾ and its four order rows**, on both surfaces. The mockup's artist page has a
  plain *Play all* + *Shuffle* pair (`ravilo-music.js:273`, `ravilo-desktop.js:189`); the split with
  a ▾ exists on the **album** page and on the library meta rows. The shipped Compose app has it on
  the artist page — your screenshot is of exactly that — so it is drawn in the album page's own
  `.re-split` shape on the phone, and on the desktop out of `.bt`'s 38 px geometry rather than by
  dropping the 28 px page-head pill into a 38 px action row.
- **The popup**, which is what the round is for.

Everything else is the production markup with the stand-ins swapped in.

---

## 7. Where the spec or the brief reads wrong

Five, in the order they cost time.

1. **"the music mode's busy ring" (FR-3, Loading) — the music mode has no ring.** Its busy
   indicator is `.mp-pulse`, **three dots** (`ravilo-music-player.js:75`, `ravilo-books.js:79`).
   `.mp-spin` is a ring, but it belongs to the cast remote, not to music. Drawn as the three dots.
   Worth an amendment wording it as *the music mode's busy indicator*.
   **And on the desktop there is no busy indicator of any kind** — the desktop mockup has none. One
   is introduced here (`.cv-pulse`), the phone's dots at the window's smaller scale, rather than a
   fourth shape being invented.
2. **The stand-in numbers do not reconcile.** The brief's four releases sum to exactly 52 songs
   *and* include ten all-Live tracks and five all-Remix ones — which cannot also be an artist set of
   52 with **Live 9** and **Remix 5**. The FR-3 counts are what FR-3 governs, so those are what is
   drawn (9 / 5 / 2 / 2 / 4, 19 songs with a type and 33 without), and the release list is used only
   as the artist page's album grid. Nothing in the pictures depends on the discrepancy, but the
   acceptance tests might.
3. **`--ring` is not defined on the phone or on the desktop.** It lives in `ravilo.css` — the TV —
   and in the daylight phone skin alone, so `var(--ring, var(--accent))` falls back to `--accent`
   everywhere FR-7's ring is actually drawn. The picture shows the consequence: **the focus ring and
   the ticked checkboxes are the same purple**, so a keyboard user tabbing down the list sees
   purple on purple. The fix is one line in each stylesheet — define `--ring` / `--ring-glow` as the
   TV does, so a ring is never the colour of a selected control. Not this round's file to edit.
4. **The album page's ▾ already runs off the bottom of a 412 × 915 phone**, and the round makes it
   visible (`s05-album-menu`): four rows plus a separator is 231 px, and at the album page's resting
   scroll the last row lands under the bottom bar. **The ⋯ adds no height, so this is today's menu,
   not a regression** — but *Shuffle + extras* is the row the ⋯ is being added to, so it is worth a
   fix in the same piece of work: flip the menu above the control when it will not fit below, or
   scroll it into view on open.
5. **FR-3 is silent on the count line in the "no version at all" state.** It says the sentence
   stands in place of the *type rows*; it does not say whether the count line goes with them. Drawn
   with the line present and reading *11 of 11 songs* — the layout stays stable, and a popup with no
   number at all looked broken. Flagging it rather than deciding it.

**One string disagreement, reported and not fixed in the drawing** (the shipped table wins): the
spec's Faroese draft for `music.filter.count` is *{n} av {m} sangum*, while the shipped
`music.songs_n` is *{n} løg*. Two lines of the same popup would call a song two different words.
The shipped word is *løg*.

---

## 8. Still open — what I need from you

1. **Pick the four**, or overrule any of them: C2, the checkbox, no chip dimming, the popover.
2. **Should the count line show in the "no version" state?** (§ 7.5) — my drawing says yes.
3. **Faroese frames** — drawn or not?
4. **§ 7.4, the album ▾ running under the bottom bar** — in this piece of work, or a row of its own?
5. **§ 7.3, defining `--ring` on the phone and the desktop** — a one-line fix in two production
   stylesheets, which is not mine to make.

Nothing here needs an owner decision that you have not already arranged; 2–5 are engineering calls
or routing calls, and 1 is the pictures.
