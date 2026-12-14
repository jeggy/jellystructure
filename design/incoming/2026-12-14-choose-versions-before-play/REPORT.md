# Choose which versions play before Play all — design round report

Round: `design/incoming/2026-12-14-choose-versions-before-play/`
Surfaces: Ravilo music mode on the **phone** (412 dp, plus one 360 dp frame) and on the **desktop**
(1280, inside the real page shell). The TV, the receiver and Ravilo Web have no music artist or
album page, so none of them is in this round.
Kind: **product design** — it ships in every instance, so it lands under `design/incoming/`.

25 PNGs in `png/`: 16 phone (`choose-versions-phone-*`), 9 desktop (`choose-versions-desk-*`).
**§ 9 is the first follow-up; § 10 is the *No version* redraw (D8) and is the current state of the
round.**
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

Drawn: 1–9 on the phone exactly as the brief names them, 10, 11 and 12 on the desktop, plus the
ten-type stress list, the desktop pairs of states 2, 4, 6, 7 and 8 (`sNNd`), and one frame each for
the three rejected alternatives.

**Skipped, named rather than quietly left out:**

- **Error** and **offline** — FR-3 routes a failed request to the row's existing toast and *closes*
  the popup, so there is no error state inside the popup to draw.
- **10-foot focus** — the TV has no music artist or album page (R380 FR-R380-9).
- **Faroese** — drawn in neither frame. Danish is the longer of the two for every string in this
  round, and the Faroese drafts are in `directions.html` and in the spec. **Decided: no Faroese
  frames** (D7), and the drafts now use the shipped *løg*.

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

Five, in the order they cost time. **Four of them are now settled** — see § 9: 7.3 (the ring),
7.4 (the album ▾ under the bottom bar) and 7.5 (the count line) were answered as D7 and are drawn;
7.1's wording went into FR-3. 7.2 is still a note for whoever writes the acceptance tests.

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

**All five were answered on 2026-12-14 (D7 and the follow-up brief); § 9 is what was drawn for them.**
Kept as written, because it is the record of what the first round left open.

1. **Pick the four**, or overrule any of them: C2, the checkbox, no chip dimming, the popover.
2. **Should the count line show in the "no version" state?** (§ 7.5) — my drawing says yes.
3. **Faroese frames** — drawn or not?
4. **§ 7.4, the album ▾ running under the bottom bar** — in this piece of work, or a row of its own?
5. **§ 7.3, defining `--ring` on the phone and the desktop** — a one-line fix in two production
   stylesheets, which is not mine to make.

Nothing here needs an owner decision that you have not already arranged; 2–5 are engineering calls
or routing calls, and 1 is the pictures.

---

## 9. The follow-up — three frames, 2026-12-14

Answers to § 8 arrived as D7 in the spec (`124f6bc21`) and as a brief for three frames. Same round
folder, same stylesheets, same stand-ins, same four picks. Nothing else in the round changed.

**1 · State 12 — the desktop album page, missed in the first round.** The brief gained it at 13:20Z
while the round was being drawn, after the owner's *"it needs to support both on mobile and desktop
screens"*. Two frames, not one: `s12-album-menu-desk` (*Low Tide Radio*, **Play album ▾** open — Play
album · Shuffle, a separator, Play album + extras · Shuffle + extras, each with its C2 ⋯) and
`s06d-popover-shuffle-extras-desk` (state 6 as the popover: Demo 1, Acoustic 1, Interlude 2, *14 of
14 songs*, button *Shuffle*). Both are built from the same `albumPage` and the same `popover` as the
other desktop frames, so nothing new was drawn to make the album page work.

- **Nothing flips on the desktop.** The window has room below the control for a four-row menu, which
  is why FR-1's flip is written as the phone's rule.
- **The page meta reads *12 songs* and the popover reads *14 of 14*.** That is right, not a
  disagreement: *+ extras* is a larger set than the album, and both numbers come from `data.js`.

**2 · `s05-album-menu` redrawn — the phone's menu opens above the control.** FR-1's last bullet, and
one new rule: `.re-menu.cv-up { top: auto; bottom: calc(100% + 8px) }`. The same box, the same rows,
the same 8 px gap, anchored to the control's top edge instead of its bottom. Every row and every ⋯ is
now clear of the bottom bar, *Shuffle + extras* included.

- **Seen only in the picture: the flipped menu covers the album's title, artist and song count.** The
  page identity is gone from the screen for as long as the menu is open. It is inherent to opening
  upward at this scroll position and FR-1 chooses the flip, so it is drawn as specified — but it is
  the cost, and the popup's own heading carrying the album's name under the row label (§ 3b) is what
  pays it back one step later.
- **The third case, scrolling, is not drawn.** A menu that fits neither way needs about seven rows at
  52 dp; no page in the product has more than four. FR-1 still wants the behaviour written down, and
  the shipped `.mp-sheet` treatment is what it should be.

**3 · `s11-popover-focus-remix` redrawn — the ring is no longer the tick's accent.** The desktop
stylesheets define no `--ring` at all, so every desktop `var(--ring, var(--accent))` resolved to the
colour a ticked checkbox is filled with. **The round now defines `--ring: var(--accent-2)` on
`.dx-win`, in `round.css` only** — aurora `#3fb6f5`, midnight `#2a8cf0`, noir `#e0792f`, against the
accents `#7b6ef0`, `#19d6c6`, `#f5b542`.

Why that value and not another: it is the ink the desktop shell **already outlines with**
(`.po/.al/.ls/.ar:hover .a { outline: 2px solid var(--accent-2) }`, `ravilo-desktop.css:44-45`), and
it is the only skin token that is never a selected-state fill in any skin. The ring measures ≈ 7.1 : 1
against the popover's row (`#3fb6f5` on `--card-2` `#1b2031`), 2 px, still inset.

- **One watch item.** `--accent-2` in aurora is `#3fb6f5`, which is also the **Instrumental** chip's
  hue. No set in this round has an Instrumental song, so no picture shows them together; if one did,
  it would be a 2 px stroke around a whole 36 px row against a filled 44 px pill, not the
  accent-on-accent confusion this replaces. Worth knowing before the ring is promoted.
- **It is one declaration and it reaches every desktop ring**, not only this popover: `.dx-pa`'s
  buttons and the menu's ⋯ gain the same separation. Promoting it is a one-line hand edit in
  `ravilo-desktop.css`, which is not this round's file to make. The **phone** still has no `--ring`
  outside the daylight skin; the brief asked only for the desktop and nothing here changes the phone.

**The four desktop "extra" frames were renamed.** The first round numbered them `s12`–`s15`, and the
brief then gave *state 12* a different meaning. A frame is now `sNNd` — *the desktop pair of phone
state NN* — so `s12-popover-first-desk` → `s02d-popover-first-desk`, `s13` → `s04d`, `s14` → `s08d`,
`s15` → `s07d`. The brief's own desktop states keep their numbers: 10, 11, 12. The pictures are
unchanged; the names on DEB-8580's comment are the old ones.

**Everything else in `png/` is byte-identical** except `c5-dialog-desk`, which draws the same focused
row and therefore the same new ring.

---

## 10. The redraw — a *No version* row, 2026-12-14

The owner, on this round's pictures (D8): *"show clearly that some songs have no version (basically
all normal songs) and these should also be possible to check/uncheck."* The spec was revised at
`c548af6a5` and the round redrawn in the same folder, with the same stylesheets, the same stand-ins
and the same four picks. **25 PNGs now: 16 phone, 9 desktop.** Three are new.

### 10a · How *No version* reads — your lean, taken

**Plain words, in the chips' slot, with a hairline under the row.** Sora 14 px 600 in `--ink`
(13.5 px on the desktop popover), no fill, no border, no hue. The typed rows are a column of small
coloured pills; this one is the only label in the popup that is *words*, so the difference is the
first thing the popup says and it needs no second signal to say it. The hairline is the round's own
menu separator — 1 px `--line-2` with 6 px of air (5 px on the desktop) — and the row below it drops
its own `.mp-row` border, so the group break is **one** line rather than two 6 px apart.

The alternative is drawn and it loses: **`c6-none-chip`**, the neutral outline chip, using the
shipped `.rv-vm` — the version strip's own hueless *"+2"* overflow mark — and therefore no new rule
at all. The picture is the argument. At chip size, chip weight and chip radius inside a column of
chips, a chip is a badge, whatever colour it is or is not; it reads as an eleventh badge, a badge for
not having a badge, and the hairline is then the only thing saying otherwise. Exactly the risk you
named.

**First, not last** — the spec's order, and the pictures agree rather than argue. It is 33 of 52 on
the artist and 10 of 14 on the album, the largest row in the list every time; and on the phone only
the list scrolls, so last would put the biggest group below the fold in the eleven-row case. The
admin's Version facet lists it last, but that is a facet in a filter sidebar, not the first thing a
viewer reads before pressing *Play*.

### 10b · ⚠ The number the brief asks for in state 13 is not the number FR-4 computes

**This is the one thing in the redraw that needs an answer before the Kotlin.**

The brief's state 13 — *No version* and every type but *Live* unticked — says **9 of 52**. Every
number in this round is computed from `data.js` by the spec's own two functions, and FR-4 computes
**6**. The two differ because FR-4 has two readings and the brief uses both:

- **FR-4 as written** (its last bullet): *"A song with two types is left out when either one is
  unticked"*, and *"Session unticked leaves out only songs with `session`"*. Under that, with only
  *Live* ticked, the one *Live + Acoustic* song is out (Acoustic is unticked) and both Session-only
  songs are out (Session is unticked). **6 of 52.**
- **The reading the brief's 9 needs**, and the one the spec's own acceptance list states — *"Untick
  No version and every type but Live… Only songs with a Live or Session chip play"* — is that a song
  plays when **at least one** of its types is ticked, with Session matching Live (FR-292-4).
  **9 of 52.**

**The brief's own two states need opposite rules.** State 3 (*Live, Remix, Interlude* unticked) is
given as **34 of 52**, which only the as-written reading produces; under the any-one-ticked reading
the same ticks give **37**, because the *Live + Acoustic* song and the two Session songs would come
back. So this is not a typo in one number — one of the two rules has to go, and both states move
with it.

`s13-popup-only-live` is drawn **as FR-4 is written (6 of 52)**, like every other frame in the round,
and `c7-only-live-any-reading` is the identical popup under the other reading (**9 of 52**) so the
two can be compared directly. **Which rule is right is a spec call, not mine.** What the picture adds
is that under the as-written reading the popup contradicts itself on screen: the *Live* row says
*9 songs* and the count line four rows below says *6*.

My reading of the owner's ask, for what it is worth as information rather than a decision: he asked
for *"only the live songs"*, and the *Live* row's own count of 9 is the number he would be looking
at. But that is the thing to put to whoever owns FR-4.

### 10c · What else only the pictures showed

1. **The desktop group hairline would have drawn twice.** `.cv-gap + .cv-tr { border-top: 0 }` is
   (0,2,1); `.dx-win .cv-body .cv-tr`'s own border is (0,3,1) and **wins**, so the break rendered as
   two lines 5 px apart in the popover while the phone showed one. Now scoped as
   `.dx-win .cv-body .cv-gap + .cv-tr`. **Third time this round has lost to production specificity**
   — the ⋯ in § 2.1, `.dx-pam .mi`, and now this. It is the standing cost of linking production CSS
   instead of copying it, and still the right trade.
2. **Every emphasised phrase in a caption was being drawn as an uppercase monospace heading.**
   `.cv-cap b` matched the frame-id line *and* every inline `<b>` in the caption's sentence, so a
   two-line caption broke into four with two headings in it — on every frame in the round, since the
   first render. Fixed to `.cv-cap > b`. Canvas only, never promoted, but it is what the owner and
   you read under each picture.
3. **The "no version at all" state got simpler, not more complex.** It needed a branch, a sentence, a
   string and a CSS block; it is now the ordinary list holding one row. `.cv-nov` is deleted,
   `music.filter.none` is gone from `data.js` and from the directions doc, and `s07`/`s07d` draw a
   popup noticeably shorter than the one they replace. **One fewer state and one fewer string than
   the first round drew.**
4. **Eleven rows still leave the button in sight.** `stress-ten-types` now holds all ten types *plus*
   *No version*. The sheet's flex column (§ 2.3 / `round.css` § 3c) does its job: seven rows are
   visible, the list scrolls, and the count line and the button do not move. The *No version* row is
   at the top of the scrolling list, so it scrolls away like any other row — which is right, since it
   is the ticks and the count line that carry the state, not the row's presence on screen.
5. **360 dp Danish holds.** *Ingen version* (13 characters at 14 px) is now the longest label in the
   list, longer than *Mellemspil*'s chip. Six rows, the count line and the button all fit in a
   360 × 780 frame with no scroll at all (`s09`).
6. **The unticked *No version* row keeps its full ink** (`s13`), which is the same call as "no chip
   dimming" (§ 1, point 2b): the label is the row's name and the tick is the state.

### 10d · Frames

**New:** `s13-popup-only-live`, `c6-none-chip`, `c7-only-live-any-reading`.
**Redrawn with the new row:** `s02`, `s02d`, `s03`, `s06`, `s06d`, `s07`, `s07d`, `s09`, `s11`,
`c3-switch`, `c4-dim-chip`, `c5-dialog-desk`, `stress-ten-types`.
**Unchanged in substance** (re-rendered, captions only): `s01`, `s05`, `s08`, `s08d`, `s10`, `s12`,
`c1`, `s04`, `s04d`. *Harbour Sessions* is all Live, so it has no *No version* row and state 8 is
untouched — though since D8 the artist set **can** be emptied too, which `s08d`'s caption now says.

### 10e · Still open

1. **§ 10b — 6 or 9.** The only blocking one. FR-4's last bullet and the acceptance list disagree,
   and the brief's own states 3 and 13 need opposite answers.
2. **The chip alternative**, if you or the owner want it over the plain text — `c6-none-chip` is the
   picture.

Nothing was dropped from the redraw's inputs: no `STATUS.md`, nothing under `specs/research-reports/`,
`scripts/` or `CLAUDE.md` turned up in them. No network reference in anything that lands. Still a
**product design** round, still under `design/incoming/`.
