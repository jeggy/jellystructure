# TV focus as a colour fill (direction B) · REPORT

> **Adopted and pruned to this file, 2026-12-29.** The owner picked **B-flat** (decision `4107261e`, 2026-12-28).
> It is FR-13 of `specs/ravilo/requirements/one-focus-look-on-the-tv-white-face-no-ring.md` (`b4a00da50`), and it is
> promoted into the TV reference's *ONE FOCUS LOOK ON THE TV* block at the foot of `design/ravilo/ravilo.css`
> (scoped to `#stage`) and into `design/SKILL-house.md`'s focus paragraph. Two lines differ from this round, both
> measured by Bárður: a **second line on a face** is `#0a0c13` at full strength (72 % is 4.17 / 4.03 : 1 on aurora /
> graphite), and the label switches colour at the **75 ms** midpoint, not 60 ms. B-glow, the deeper fill, *selected
> neutral* and the destructive button's *accent* and *bright* answers were not adopted. **The player is not part of
> this:** it keeps its white face while its question is open with the owner (decision `66c88285`). Every source,
> frame and PNG this report cites is read from `c8b4aadeb`. Where the text below says *nothing here is adopted*, it
> describes the round as reported.

An exploration round on the owner's 2026-12-28 answer: *"I just very much hated the two bordered design… I think I
like the 'B · Colour' designs the most, let's explore going this direction"*, the pick being **"B for controls: the
theme's colour fills the face, no glow; posters keep the coloured line"**. Nothing here is adopted, and no spec is
amended. The white face (`one-focus-look-on-the-tv-white-face-no-ring.md`) stays on `main` and is the *Today* column
in every sheet.

This kit is the `2026-12-28-tv-focus-picture-edge` kit (the white-face kit plus answer **e**) with B added, and
nothing removed. B is **one value**: `--face`, the colour a face fills with in focus. The white face's FOCUS
block draws B unchanged. Everything it turned `#0a0c13` stays `#0a0c13`. B adds only the glow, the caret and the
three resting looks it changes (the destructive button, the logo plate, and *selected* drawn neutral). These sit in
the `B · COLOUR FILL` block of `fo-round.css`, and every value comes from `S.B` in `fo-data.js`. Pictures take
answer **e** on every frame: grow 1.10, one 3 dp `focusRing` line flush inside, no glow.

**What stays decided, and is drawn as decided, not as an option:** never two edges, so nothing outside a face; a
button has no outline at rest (secondary = `text` at 14 %); the pictures keep e; growth is 1.05 for a control, 1.10
in a row of pictures, none for a row, cell or field; the gutter edge grows away from the gutter; 150 ms on the
*arrive* curve, no spring.

## The recommendation

1. **B-flat.** Fill and growth only. It is what the owner picked in words, it matches the pictures (e has no
   glow), and it costs nothing on Samsung. B-glow reads well (frames `glow-*`, and the glow never makes a second
   edge, even at 5×), but it adds a second thing that moves, and it tints whatever sits above a face (the section
   label over the theme pills on frame 13). It also needs the `::before` trick on Tizen (below).
2. **The label is dark `#0a0c13`.** A white label fails in every theme on the accent (1.81–3.94). The deeper fill
   that gets white to 4.6 : 1 sinks to 3.67–4.33 against the page and 1.36–2.61 against `accentDim`, so selected and
   focused become the same colour (`sheet-label`).
3. **The fill is the theme's `focusRing`, not its accent.** This is my answer to *selected vs focused*. `focusRing`
   is the theme's own brighter accent (aurora `#8e82ff`, midnight `#28e6d6`, noir `#ffcf6b`, graphite = its accent
   `#4f8ef0`). It is already the colour of the pictures' line (answer e), so **a control and a picture in focus are
   the same colour**: one focus colour per theme. It lifts aurora's *selected, in focus* from 2.78 to **3.54 : 1**
   and noir's from 3.46 to 4.30. The label rises with it (aurora 4.96 → 6.31). Selected keeps resting on
   `accentDim` with its ✓ / bar, as it ships. The fallback, if the owner wants the accent itself as the fill, is
   **selected rests neutral** (`surfaceVariant`, the ✓ or bar in the accent, the label in `text` SemiBold): 3.92–9.37
   : 1 (`sheet-selected`, answer b). That option leaves the primary button at 2.78 in aurora, because a primary is
   not a selection and keeps its dim fill.
4. **The destructive button rests on a red tint and fills solid red.** It rests on red at 24 % with a `#ffa29c`
   label and fills `#ff6b6b` with a dark label in focus (5.00–5.22 : 1 from rest; graphite 4.13). It never takes the
   theme colour. See Q5.
5. **The logo plate goes back to `#e8eaf0`**, with a finding (Q4).
6. **The player keeps its white face.** B fails the Calm player's own floor over white video in aurora and graphite
   (Q6).

## The questions

### Q1 · The label on the fill — `sheet-label`

| theme | dark on accent | **dark on focusRing** | white on accent | white on a deeper accent (deep · vs page · vs accentDim) |
|---|---|---|---|---|
| aurora | 4.96 | **6.31** | 3.94 | `#7064da` 4.64 · 4.21 · **2.36** |
| midnight | 10.68 | **12.45** | 1.83 | `#0f8379` 4.62 · 4.15 · **2.61** |
| noir | 10.76 | **13.39** | 1.81 | `#956e28` 4.63 · 4.33 · **1.36** |
| graphite | 6.01 | **6.01** | 3.25 | `#4174c5` 4.64 · 3.67 · **2.45** |

The deeper fill is drawn, as the brief asked. It looks heavier and duller, and in noir the brown fill is the same
colour as the selected fill (1.36). I would not use it.

### Q2 · Selected vs focused — `sheet-selected`, `neutral-aurora-*`, `accent-aurora-*`

The focused face against the same control selected and at rest:

| theme | a · accentDim rest, accent fill (the brief) | b · neutral rest, accent fill | **c · accentDim rest, focusRing fill (lean)** |
|---|---|---|---|
| aurora | **2.78** | 4.11 (primary still 2.78) | **3.54** |
| midnight | 6.60 | 8.62 | **7.70** |
| noir | 3.46 | 9.37 | **4.30** |
| graphite | 3.49 | 3.92 (primary 3.49) | **3.49** |

In graphite, a and c are the same picture (its `focusRing` is its accent). c changes nothing at rest and passes in
all four themes. b passes for chips and pills but leaves the primary button, and its *selected* is then told apart by a
✓ and a weight alone, which is weaker from three metres (compare `flat-aurora-13-settings-theme` with
`neutral-aurora-13-settings-theme`).

### Q3 · Glow or no glow

B-glow on every key state: `glow-*` frames and the B-glow column of each `sheet-<theme>`. It rises 2 dp and throws
`0 0 14 dp` of its own fill at 50 %, with **no spread**, so it starts under the face and fades from it. Magnified
5×, it is a gradient with no band and **never reads as a second edge**. Its reach is 14 dp, inside the 48 dp gutter.
Guide cells abut, so they glow without lifting. The player's bar glows only at its knob.

**Samsung (Tizen) cost.** Pictures keep e, which has no glow, so a focus move along a full row of tiles costs
exactly what it costs today: a `transform` on two tiles. The glow lives on controls only. What it costs there: an
animated blurred `box-shadow` is repainted on every frame of the 150 ms, over the shadow's whole area, on both the
face that gains focus and the face that loses it. Tizen's older engines (the floor is Chromium 47) raster that in
software. **On a quick run down a settings column or along a chip row that is a risk of dropped frames, and on
the oldest sets a likely one.** If B-glow is chosen, the shadow belongs on a `::before` layer that is always painted
and only fades its `opacity`. That layer is composited, so the move costs a fade, not a repaint, and it is the same
pattern DEB-11331 already uses for Samsung's buttons. I have no device access, so this is a reading of the engine,
not a measurement on a set. B-flat needs none of this: it is a `background` change, exactly what the white face
does now.

### Q4 · What white still means

Under B, white no longer means focus, so:

- **The logo plate goes back to near-white `#e8eaf0`** (R308 as it was). That undoes FR-R308-1's amendment.
  The plate then fills with the focus colour, and the logo keeps its dark ink (13.78 : 1 on `#e8eaf0`).
  **Finding: no plate passes 3 : 1 against the focused plate in every theme.** Near-white is 2.57 / 1.30 / 1.21 /
  2.70 (aurora / midnight / noir / graphite); the kept grey `#7e818c` is 1.26 / 2.48 / 2.66 / 1.19. What carries the
  near-white plate in midnight and noir is the change from no colour to a strong one, and the growth. Under the white
  face this pair was 3.51–3.67. Both rows are on each `sheet-<theme>` (*Studio / Network plate* and *…kept grey*).
- **The rule "no control is white at rest" lapses.** Its replacement is "no control rests in its theme's `focusRing`".
  Today only small marks rest in the accent family (the progress bars, the selected tab's bar, *Nú*, the Coming Soon
  count, the Apps *Pinned* tag), and none of them is a face.
- **The caret** goes from `accentDim` (the white-face round's fix) to the label's `#0a0c13`. On a colour fill
  `accentDim` is 3.54 in aurora, and the dark ink is 6.01+.
- **What B does not undo: noir's `onAccentDim` stays white.** That change was a contrast fix and not part of the
  white rule (shipped `#08070a` is 3.20 : 1 on `#7a5b1f`, white is 6.28). The desktop app's 2 dp ring is out of
  scope and unchanged.

### Q5 · The destructive button — `sheet-danger`, frames 14

| answer | Sign out in focus vs at rest | label |
|---|---|---|
| Today, the white face | 3.90–4.13 | 17.47+ |
| the theme's focus colour | **1.34–2.99** | 6.01+ |
| rests `#e0393a`, fills `#ff6b6b` | **1.57** | 7.04 |
| **rests on red 24 %, fills `#ff6b6b` (lean)** | **5.00–5.22** (graphite 4.13) | 7.04; at rest `#ffa29c` on the tint 5.95–7.52 |

A red that turns purple reads like a different button, and in aurora and graphite the purple is no lighter than the
red (1.41, 1.34). Brightening a solid red barely changes it (1.57). The tint answer gives the button the same shape
as everything else in B: it rests soft and fills solid in focus. It also removes a second saturated fill from the
dialog. Frame 14 shows why that matters: with *Stay signed in* in focus beside a solid `#e0393a`, two strong colours
sit side by side, and the remote user has to work out which one is the cursor. The tint's boundary against the
dialog is 1.25 : 1. It is a soft fill like the secondary button, read by its label.

### Q6 · The player — `*-p1-player-bar`, `*-p2-player-button`, `*-p3-player-tracks`

Drawn under B: the bar in focus (it thickens and the knob grows; under B the played part and the knob take the focus
colour), *Ljóð & undirtekstir* in focus, and the tracks panel with *English* in focus. Shown in B-flat, B-glow, the
title's colour (`title-*`, the player round's series blue `#5b8def`), noir and midnight, and today's white face.

| over plain white video | aurora | midnight | noir | graphite |
|---|---|---|---|---|
| focusRing vs a player button at rest | 4.65 | 9.16 | 9.85 | 4.42 |
| **focusRing vs the row's page (under the shade)** | **2.69** | 5.31 | 5.71 | **2.56** |
| white face vs a button at rest | 14.38 | 14.38 | 14.38 | 14.38 |

**Recommendation: the player keeps its white face.** FR-4 of the Calm player spec requires ≥ 3 : 1 against the page
over plain white video. B misses that in aurora and graphite, and the white face clears it by a wide margin. Video is
the one surface whose background the app does not choose. **If the owner wants the player to follow anyway, use the
theme's colour, not the title's.** A title's colour comes from its artwork, and the round's two problem posters show
what that does: a near-white title gives a near-white fill, and a near-black title gives one the dark label cannot
sit on. The theme colour is one known value per theme, and its numbers are in the table above. The title's blue
happens to pass (6.05 label, 3.23 vs white video), but that is one blue, not a rule.

## What is drawn

All PNGs are under `png/`, named `tv-focus-fill-<look>-<theme>-<frame>`. *look* is `flat` / `glow` (B), `white`
(today), `accent` (the accent as the fill, for comparison), `neutral` (Q2 answer b) or `title` (the title's colour).

- **Component sheets**, one per theme: `sheet-aurora`, `sheet-midnight`, `sheet-noir`, `sheet-graphite`. One row
  per kind in the white-face rule table: primary, secondary, destructive, round icon, text link, hero buttons on the
  picture, filter chip, the chip that leads, the lead chip, season pill, top-nav tab, segment, date strip, list row
  with radio, switch row, choice pills, the row that opens a dialog, text field, search field, See-all tile, channel
  card, studio plate (near-white, and kept grey), genre card, guide cell, guide cell airing, synopsis block, dialog
  buttons. Columns: at rest (B) · today's white focus · B-flat · B-glow · selected · selected in focus, with each
  focus cell's fill-vs-rest and label numbers under it.
- **The three question sheets:** `sheet-label` (Q1), `sheet-selected` (Q2), `sheet-danger` (Q5).
- **Screens**, aurora, B-flat and B-glow, at the white-face round's frame numbers: 1 Home poster (Glasberget, the
  near-white, answer e), 2 Home hero *Spæl* and *Meira kunning*, 3 top-nav tab, 5 Film chip (selected, and
  unselected), 7 Search field, 12 guide cell, airing cell and category, 13 Settings switch and theme pills, 14
  sign-out dialog (Stay, and Sign out), 16 sign-in field, 18 series episode, season pill and cast. The other three
  themes on frames 2, 5 and 13 (theme pills and switch). Today's white face on 2, 5, 13 and 14 for comparison.
- **Player**, P1–P3 as above.
- **Motion:** `motion-flat`, `motion-glow`. Rest → focus → rest for the secondary button, the selected chip, the
  primary and a switch row. Each cell is the real CSS transition stopped with the Web Animations API at 0, 38, 75,
  113 and 150 ms and back. Reduced motion is the first and fifth cell, a cut.

## Findings the pictures showed

1. **At about 38 ms of a focus change the label disappears** (`motion-*`, second and sixth cells). The fill gets
   lighter as the label gets darker, so for about a frame both are the same lightness. The white face goes through
   the same crossover by the same arithmetic. It was not drawn in this round. Fix in the build: switch the label's colour in one step at the midpoint (`transition: color 0s 60ms`)
   instead of fading it. The fill fades and the label jumps.
2. **A focused field's placeholder at 60 % fails on the fill:** aurora 3.26, graphite 3.18, midnight 4.46 (4.5
   needed for 16 sp). Under B the placeholder takes the full `#0a0c13`, and the caret says whether anything has been
   typed.
3. **The glow tints what is directly above a face** (frame 13: the ÚTSJÓND label over the theme pills). It is mild,
   and one more reason for B-flat.
4. **In noir, B reads close to the white face,** because noir's `focusRing` (`#ffcf6b`) is nearly as light as its
   `text`. Noir changes the least under B (`flat-noir-*`). The same lightness is why its picture line nearly vanishes
   on a near-white poster (1.18, unchanged).
5. **Graphite's `focusRing` is its accent**, so in graphite the lean and the brief's accent are one picture.

## Contrast — `measure.mjs` (from `fo-data.js`, the same data the pictures use)

`node design/incoming/2026-12-29-tv-focus-colour-fill/measure.mjs` prints the full table. The rows that matter:

| Pair | aurora | midnight | noir | graphite |
|---|---|---|---|---|
| dark label on focusRing | 6.31 | 12.45 | 13.39 | 6.01 |
| focusRing vs page | 6.31 | 12.23 | 13.73 | 5.23 |
| focusRing vs dialog surface | 5.60 | 11.06 | 12.61 | 4.40 |
| vs secondary at rest (`text` 14 %) | 4.49 | 8.49 | 9.99 | 3.49 |
| vs `surfaceVariant` (chip, row, field, cell) | 5.23 | 10.05 | 11.65 | 3.92 |
| vs primary at rest / selected (`accentDim`) | 3.54 | 7.70 | 4.30 | 3.49 |
| vs channel card | 4.26 | 6.28 | 7.32 | 3.11 |
| vs See all (`card`) | 6.09 | 11.78 | 13.40 | 4.76 |
| switch word (focusRing) on its `#0a0c13` pill | 6.31 | 12.45 | 13.39 | 6.01 |
| destructive `#ff6b6b` vs its tint at rest | 5.00 | 5.13 | 5.22 | 4.13 |
| `#ffa29c` label on the tint | 7.20 | 7.39 | 7.52 | 5.95 |

### Under a floor

- **The logo plate in focus against itself at rest:** 1.21–2.70 with `#e8eaf0`, 1.19–2.66 with `#7e818c` (Q4).
- **The player over plain white video, focus vs the page:** aurora 2.69, graphite 2.56 (Q6).
- **A focused placeholder at 60 %:** aurora 3.26, graphite 3.18, midnight 4.46 (finding 2).
- **The destructive button's answers *accent* (1.34–2.99) and *bright* (1.57)**. These are drawn and not
  recommended.
- **The brief's own accent fill, aurora, selected in focus:** 2.78. Fixed by the lean (3.54).
- **The deeper fill with a white label:** 1.36–2.61 against selected.
- **The red tint's boundary at rest:** 1.25. It is a soft fill read by its label, like the secondary button.
- Unchanged and already known: the picture line on a near-white poster in midnight / noir (1.27 / 1.18).

## Samsung (`ravilo-screen/wgt/screen.css`)

B-flat maps onto the same six families the white face collapsed into W and P (DEB-11331): W becomes "fill with
`focusRing`, label `#0a0c13`". `screen.css` has no themes and writes aurora's values as literals, so W becomes
`background: #8e82ff; color: #0a0c13`. P (pictures) is already the e line. The buttons' existing `::before` fade
layer carries the fill unchanged. Nothing B-flat needs is beyond the floor: no custom properties, no grid, no
`gap`, no blur. B-glow: see Q3.

## Strings

No new strings. The player's words are shipped keys (`player.audio_subs`, `player.next`, `player.ends_at`,
`player.tab_audio`, `player.tab_subtitles`, `off`). The TV sign-out dialog still says *Rita út av hesi telefonini?*
(the white-face round's finding, not fixed here).

## Stage and stand-ins

1920 × 1080, 1 dp = 2 px, sizes from the Kotlin as in the white-face kit. Viewer Eyð, language fo, host
`jf.example.net`. Artwork is gradient stand-ins. *Glasberget* is the near-white poster and *Phantom Circuit* the
near-black one, and the other names come from `fo-data.js` and `ravilo-data.js`. Linked, not copied:
`../../ravilo/ravilo.css`, `../../ravilo/ravilo-data.js`. Rendered with `scripts/render-design.sh --viewport
2560x1200 --all '.fo-frame, .fo-sheet' --prefix tv-focus-fill-`.

Nothing was dropped from the round's inputs: no `STATUS.md`, no `specs/`, no `scripts/`, no `CLAUDE.md`.

## Fences

Run on the staged directory before the commit. The result is in the commit message and the task comment.
