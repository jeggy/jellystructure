# TV focus — one look · REPORT

> **Adopted and pruned to this file, 2026-12-28.** The rule is
> `specs/ravilo/requirements/one-focus-look-on-the-tv-white-face-no-ring.md`. It is promoted into the TV
> reference as the *ONE FOCUS LOOK ON THE TV* block at the foot of `design/ravilo/ravilo.css` (scoped to
> `#stage`), with the 2026-12-28 addendum below (a secondary button rests on `text` at 14 %, no edge), and
> into `design/SKILL-house.md`'s focus paragraph. **The picture answer** is the owner's (2026-12-28): neither
> drawn option but a's edge in the theme's ring colour; it is drawn and measured in
> `design/incoming/2026-12-28-tv-focus-picture-edge/` and promoted with the rest. Every source, frame and
> PNG this report cites — both of its picture answers included — is read from `39e484864`.

A product-design round. It takes the owner's pick on DEB-9778, **white face, no ring**, from the player
(the second pass) to every other screen of the TV app. It is not a pick-a-direction round: the look is
decided. What it adds is the rule for each kind of focus stop, the rule on the real screens, and the one
place the owner still has to pick — what a picture does.

**Files.** `TV Focus - One Look.html` (the page to read, component sheet first) · `frames.html` +
`fo-data.js` + `fo-kit.js` + `fo-round.css` (every still; links `../../ravilo/ravilo.css` and
`../../ravilo/ravilo-data.js`, copies nothing) · `motion.html` + `motion.mjs` (the recordings) ·
`measure.mjs` (every number in this report) · `png/` (52 stills and 3 motion strips). The six `.webp`
recordings are attached to the task, not committed.

**Stage.** 1920 × 1080, 1 dp = 2 px, sizes read from the Kotlin (`ravilo-ui/.../ui/`), not from the
mockup in `design/ravilo/` (its `.tile`, `.btn`, `.navitem` have drifted, so no component of it is
used). Aurora unless a file says otherwise. Viewer Eyð, language fo. Hosts `example.net` only. Artwork
is gradient stand-ins; *Glasberget* is the near-white poster and *Phantom Circuit* the near-black one.

## The decision for the owner: what a picture does in focus

Both answers grow the picture 1.10. Drawn as pairs on the same screen with the same focus: frames 1
(the near-white poster on Home), 6 (the near-black poster in the grid's last column), 18 (an episode card,
a cast face) and 4 (the top-bar avatar), and on the pictures sheet.

- **b · white caption — recommended.** The picture lifts on a shadow; the label under it becomes a white
  plate with dark text. No line anywhere. *Gives:* the rule with no exception — the white face is still
  the one mark of focus, and it never stands on artwork, so it reads the same on any poster (plate vs page
  15.2–18.2 : 1 in all four themes). *Costs:* labels sit 12 px in from the picture's edge at rest too (so
  the plate never moves them), which leaves a long title 24 px less before it ellipsises (*Phantom Circ…*);
  and the shadow is invisible on a dark page, so on a near-black poster the plate alone carries focus.
- **a · white edge.** One 3 dp white line flush inside the picture's own edge, no gap, no glow. *Gives:*
  the cheapest build (today's ring, recoloured and with the glow removed) and a mark that is on the
  picture itself. *Costs:* it is a ring on a rule that says no ring; on the near-white poster it is
  1.10–1.17 : 1 against the picture (the line's outer side still meets the page at 15–18 : 1, and the
  grown silhouette carries it).

**The brief's premise needed one correction.** It expected b to need an answer for "a poster in a
library row" with no label. There is none: the library grid uses the same `Tile` as Home
(`BrowseScreen.kt:524`), and every `Tile` draws its title underneath (`Tile.kt:333-354`). The only
picture on the TV with no label is the **40 dp top-bar avatar**. Under b it becomes a white disc with the
viewer's initial in dark ink — the menu it opens shows the picture. Under a it takes the white line.

## The rule — one line per kind of focus stop

| Kind | At rest | In focus | Selected | Selected, in focus | Grows | Today | Samsung family → |
|---|---|---|---|---|---|---|---|
| **Primary button** | Fill `primaryRest` (the theme's dim accent), label `onAccentDim` | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone | — | — | 1.05 | 6 | 2 → W |
| **Secondary button** | No fill; a 1 dp edge in `textSecondary` at 40 %, drawn inside | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone — the edge goes, nothing is drawn outside | — | — | 1.05 | 7 | 2 → W |
| **Destructive button (Sign out)** | Fill `#e0393a`, label white | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone | — | — | 1.05 | 16 | 2 → W |
| **Round icon button (top bar Search)** | No fill, glyph in `text` | White disc, glyph `#0a0c13`; nothing outside the circle | — | — | 1.05 | 20 | 4 → W |
| **Text link (Search › Clear)** | Word in `accent`, no fill | A white face appears behind the word (8 dp × 4 dp padding, radius 8 dp), word `#0a0c13`; no underline | — | — | 1.05 | 23 | 3 → W |
| **Home hero buttons (on the picture)** | As primary / secondary, over the hero's scrim | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone, plus a 12 dp shadow under the face — the one place a face stands on a picture. The hero itself draws nothing (R374) | — | — | 1.05 | 6, 7 | 2 → W |
| **Chip that filters (genre, facet, Coming Soon, TV guide category)** | Fill `surfaceVariant`, label `textSecondary` | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone | Fill `accentDim`, label `onAccentDim` SemiBold, a ✓ before the word | White face, label and ✓ `#0a0c13`, SemiBold | 1.05 | 18 | — → W |
| **Chip that leads somewhere (genre on a title page)** | Fill `text` at 6 %, label `textSecondary`; the lead chip `accent` at 22 % with its 1 dp edge | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone; the › arrow fades in | — | — | 1.05 | 19 | — → W |
| **Season pill** | Fill `surfaceVariant`, label `textSecondary` | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone | Fill `accentDim`, label `onAccentDim` SemiBold, a 3 dp bar under the word in `onAccentDim` | White face, label and bar `#0a0c13` | 1.05 | 5 | — → W |
| **Top-nav tab** | No fill, label `textSecondary` | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone | Label `text` SemiBold and a 3 dp `accent` bar under the word | White face, label and bar `#0a0c13` | 1.05 | 22 | 4 → W |
| **Segment (Discover)** | No fill inside the strip, label `textSecondary` | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone | Label `text` SemiBold and a 3 dp `accent` bar under the word | White face, label and bar `#0a0c13` | 1.05 | 22 | 4 → W |
| **Date in the Coming Soon strip** | Fill `surfaceVariant`; weekday and month `textSecondary`, day `text`, count `accent` | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone; every line `#0a0c13`, the count too | — | — | 1.05 | 22 | — → W |
| **List row (profile menu, popover, sign-out choice)** | No fill, label `textSecondary` | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone; the row does not grow | A radio: 11 dp ring and dot in `accent`, label `text` | White face, label and radio `#0a0c13` | none | 17 | 4 → W |
| **Row with a switch** | Fill `surfaceVariant`; switch On = `accentDim` pill, word and knob on the right; Off = outlined pill, word and knob on the left | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone; the switch redrawn in `#0a0c13`: On filled, Off outlined. On and Off differ by fill, position and word | — | — | none | 16 | 2 → W |
| **Row with a choice of pills (theme, quality)** | Pill fill `surfaceVariant`, label `textSecondary` | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone on the pill; the row has no face of its own | Fill `accentDim`, label `onAccentDim` SemiBold, a ✓ before the word | White face, label and ✓ `#0a0c13` | 1.05 | 18 | 2 → W |
| **Row that opens a dialog** | Fill `surfaceVariant`, label `text`, › in `textSecondary` | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone; › `#0a0c13` | — | — | none | 16, 17 | 2 → W |
| **Text field (sign-in, server address)** | Fill `surfaceVariant`, text `text`, placeholder `textSecondary` | White face, text `#0a0c13`, placeholder at 60 %, a 2 dp caret in `accentDim` | — | — | none | 16 | 5 → W |
| **Search field** | Fill `surfaceVariant`, glyph and text as the field | As the text field; the glyph `#0a0c13` | — | — | none | 16 | 3 → W |
| **Poster tile** | The picture; title under it in `textSecondary` Medium | a · 3 dp white line flush inside the picture's own edge · b · the picture lifts on a shadow, the title under it becomes a white plate with dark text | — | — | 1.10 | 1 | 1 → P |
| **Landscape tile with progress** | The still, progress bar on its foot; title and the time left under it | As the poster; the progress bar stays as it is | — | — | 1.10 | 1 | 1 → P |
| **Square tile** | As the poster | As the poster | — | — | 1.10 | 1 | 1 → P |
| **See all tile** | Fill `card`, → in `accent`, words in `text` | White face, arrow and words `#0a0c13`. It sits in a row of pictures, so it grows as they do | — | — | 1.10 | 1 | 1 → W |
| **Episode card** | The still; title and meta under it | As the poster; in b the title and meta are one plate | — | — | 1.10 | 4 | 1 → P |
| **Cast face** | The photo in a circle; name and role under it | a · 3 dp white line inside the circle · b · name and role on a white plate, centred | — | — | 1.10 | 3 | 1 → P |
| **Profile avatar (Who's watching)** | The picture in a circle; name under it | As the cast face | — | — | 1.10 | 16 | 6 → P |
| **Top-bar avatar** | The picture in a 40 dp circle; no label | a · 3 dp white line inside the circle · b · it has no label to turn white, so the disc itself becomes a white face with the initial in `#0a0c13` | — | — | 1.05 | 20 | 4 → P |
| **Channel card** | Fill `accent` at 28 % over `card`; logo and name in `text` | White face; name, number and a re-inked logo `#0a0c13` | — | — | 1.05 | 2 | 1 → W |
| **Studio / Network card (logo plate)** | The logo plate at rest is `#7e818c` — no longer the near-white `#e8eaf0`, because white now means focus. The logo keeps its dark ink | The plate turns white; the logo is already dark | — | — | 1.05 | 14 | — → W |
| **Genre card** | Fill `surfaceVariant`, name `text` | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone | — | — | 1.05 | 14 | — → W |
| **Apps tile** | The app's banner; name under it | As the poster | — | — | 1.10 | 15 | — → P |
| **Coming Soon card** | The backdrop; title and time under it | As the poster | — | — | 1.10 | 1 | 1 → P |
| **TV guide cell** | Fill `surfaceVariant`; airing now `accentDim` with a 3 dp progress bar and the word *Nú* | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone; the bar and *Nú* `#0a0c13`. Cells abut, so none grows | — | — | none | 16 | — → W |
| **Synopsis block** | Text `textSecondary`, no face (the face's padding is reserved so nothing moves) | A white face behind the block, text `#0a0c13`, *More* `#0a0c13` SemiBold | — | — | none | 21 | — → W |
| **Dialog buttons (Sign out)** | Cancel: fill `surfaceVariant`, label `text`. Confirm: fill `#e0393a`, label white | White face (`text`), label `#0a0c13`; the resting edge, if any, is gone | — | — | 1.05 | 16 | 2 → W |

**Grows**: three values where there were nine. **1.10** for anything in a row of pictures (the See-all
tile too, so a row grows evenly); **1.05** for controls; **none** for rows, cells and fields that fill a
column or a grid (a settings row grown 5 % would move 32 dp). One more rule the pictures forced:
**whatever rests on the gutter grows away from it** (`transform-origin` on that edge) — the hero's
*Spæl* grew 5 px past the 48 dp gutter, and the grid's first and last columns 15.5 px. Frame 6 shows the
last-column poster grown and still inside it, with the grid running gutter to gutter as it ships.

**Selected is never colour alone**, in two marks: a **3 dp bar** under the word for *where you are*
(top-nav tab, Discover segment, season pill), a **✓** for *what you chose* (filter chip, theme or
quality pill), and the shipped **radio** for a one-of list row. In focus each mark turns `#0a0c13` on the
white face. The season pill takes the bar, not the ✓, because a ✓ on a season already means *watched*.

**Three resting looks the rule forces to change** (each because white now means "the remote is here"):

1. **Selected chips and pills rest on the dim accent, not the accent** (genre/facet, Coming Soon, TV-guide
   category, season, theme). Beside the white face, noir's amber and midnight's teal are under 3 : 1; the
   dim accent is 5.7–11.4 : 1 from it. It is the token the primary button already rests on.
2. **The Studios / Networks logo plate rests at `#7e818c`**, not the near-white `#e8eaf0`
   (`TaxonomyScreen.kt:303`) — a wall of near-white plates was a wall of things that look focused. The
   logos keep their dark ink (4.27 : 1 on the new plate); focus turns the plate white (3.47–3.67 : 1 from
   rest). This amends R308 FR-R308-1's one-ground-per-wall plate colour, not the rule that there is one.
3. **Noir's `onAccentDim` becomes white.** The shipped value is `onAccent` (`#08070a`), which is
   **3.20 : 1** on noir's `#7a5b1f` — so noir's resting primary button label is already under 4.5 : 1
   today (shipped gap). With selected chips on the dim accent it would spread; white is 6.28 : 1.

Nothing else on the TV path is white at rest (checked in the Kotlin): the nav tab and Discover segment
fill white only in focus. **Outside this round's screens:** the 72 dp play button in
`OneRemoteMusic.kt:423` is a solid `text` circle at rest — under this rule it needs a different resting
fill. Not drawn (music is not in the brief).

## The count

| | Today (brief's count) | After the rule |
|---|---|---|
| Distinct focus looks | 23 | **2** — the white face, and the picture answer (b: the white plate; a: the white line) |
| Growth amounts | 9 (1.012 … 1.136) | **2** (1.05, 1.10), and none for rows/cells/fields |
| Glow sizes | 6 (12–24 dp) | **0**. One shadow, only under a face or picture that stands on a picture (hero buttons; b's lifted picture) |
| Edge widths | 3 (1, 2, 3 dp) + 3 gaps | **0** under b; **1** (3 dp, no gap) under a |
| Motion systems | 2 (200 ms fade; springs in 8 components) | **1**: 150 ms, *arrive* curve |

## Contrast, per theme (`measure.mjs`, from the same `fo-data.js` the pictures use)

| Pair | aurora | midnight | noir | graphite |
|---|---|---|---|---|
| face vs page | 17.81 | 18.16 | 18.09 | 15.21 |
| face vs chip at rest (surfaceVariant) | 14.75 | 14.92 | 15.35 | 11.40 |
| face vs selected rest (accentDim) | 9.97 | 11.43 | 5.67 | 10.14 |
| face vs secondary at rest (page) | 17.81 | 18.16 | 18.09 | 15.21 |
| face vs danger at rest #e0393a | 3.98 | 4.13 | 3.94 | 3.90 |
| face vs logo plate at rest #7e818c | 3.54 | 3.67 | 3.51 | 3.47 |
| logo ink #1b1e2b on plate at rest | 4.27 | 4.27 | 4.27 | 4.27 |
| dark label on face | 17.81 | 18.48 | 17.64 | 17.47 |
| label 72 % on face (second line) | 7.69 | 7.84 | 7.64 | 7.65 |
| caret accentDim on face | 9.97 | 11.43 | 5.67 | 10.14 |
| caret accent on face (the lean) | 3.59 | 1.73 | 1.64 | 2.91 |
| onAccentDim on accentDim (selected label) | 10.94 | 12.09 | 6.28 | 11.34 |
| shipped onAccentDim on accentDim | 10.94 | 12.09 | 3.20 | 11.34 |
| shipped focused primary: onAccent on accent | 3.94 | 10.49 | 11.07 | 3.25 |
| accent bar (selected tab) vs page | 4.96 | 10.49 | 11.04 | 5.23 |
| secondary edge at rest (soft 40 %) vs page | 2.40 | 2.53 | 2.53 | 2.44 |
| a · white edge vs page | 17.81 | 18.16 | 18.09 | 15.21 |
| a · white edge vs near-white poster | 1.13 | 1.17 | 1.12 | 1.10 |
| a · white edge vs near-black poster | 18.16 | 18.84 | 17.99 | 17.82 |
| b · plate vs page | 17.81 | 18.16 | 18.09 | 15.21 |
| b · plate text | 17.81 | 18.48 | 17.64 | 17.47 |
| b · near-white poster vs page (the grown silhouette) | 15.82 | 15.54 | 16.23 | 13.77 |
| b · near-black poster vs page | 1.02 | 1.04 | 1.01 | 1.17 |
| guide: face vs airing-now cell (accentDim) | 9.97 | 11.43 | 5.67 | 10.14 |
| guide: face vs cell at rest | 14.75 | 14.92 | 15.35 | 11.40 |

Read: every focused face is ≥ 3.47 : 1 from its own resting look and ≥ 15.2 : 1 from the page; the dark
label is ≥ 17.47 : 1 on the face; the second line at 72 % is ≥ 7.64 : 1. **The primary button's focused
label failure is gone by construction** (shipped: white on the accent, 3.94 aurora / 3.25 graphite; now
dark on white, 17.5+). Two rows under a floor:

- **The caret.** The brief's lean was the accent; on a white face it is 3.59 aurora but 1.73 midnight,
  1.64 noir, 2.91 graphite. The caret takes the **dim accent** instead (5.67–11.43). Drawn on frames
  7 and 16.
- **The secondary button's resting edge** (`textSecondary` at 40 %) is 2.40–2.53 : 1 against the page —
  under the 3 : 1 for a control's boundary. A shipped gap; the rule removes the edge in focus and does not
  fix it at rest. Bárður's call whether to lift it to 55 % (≈ 3.4 : 1) in the same work.
- **Airing now beside a white cell** (frame 12): the white cell is 5.67–11.43 : 1 from the airing-now
  cell beside it and 11.4–15.4 from a resting cell; *Nú* and the progress bar stay on the airing cell, so
  it still reads as now.
- Picture subtitles under tiles (year, time left) are the shipped `textDim`, under 4.5 : 1 on the page —
  the known gap in `SKILL-house.md`, untouched.

## Sizes (`measure.mjs`, from the DOM of every screen frame)

- **Smallest text: 20 px** (10 sp), the date strip's weekday and month (`UpcomingScreen.kt:385-420`) —
  on the 20 px caption floor. At *Screen scale 85 %* it renders at 18.5 px, which is the setting working.
- **Smallest focus target: 137 × 56 px** (≈ 68 × 28 dp), Search › *Reinsa*. The TV has no touch floor;
  the house table's TV row says "the 4 px ring stays", which this rule replaces (wording below).

## The spec lines this amends

| Spec | Line | Becomes |
|---|---|---|
| `focus-rings-and-loaded-content-fade-in.md` | FR-1 *One focus ring, and it eases* | One focus look — a white face, a dark label — and it eases (150 ms, *arrive*) |
| same | FR-2 scale and glow on the button spring | Scale 1.05 on the same 150 ms curve; no glow; no spring |
| same | FR-7 web draws focus only after a key press | **Stays** |
| `phase-R350-d-pad-first-class.md` | FR-R350-8 *Every focusable thing shows it is focused* | **Stays**; the outside ring the button code cites it for goes |
| `phase-R374-the-home-hero-has-no-focus-border.md` | FR-R374-1 | **Stays** — the hero draws nothing; its buttons are white faces with a shadow |
| `tv-screen-scale-and-slim-header.md` | FR-11 the round bar buttons' ring 2 dp outside the circle | Search: a white disc. Avatar: the picture answer (b: a white disc with the initial; a: the 3 dp line inside) |
| `phase-R223-detail-focus-scroll-bugs.md` | FR-R223-1 a focused season pill is always visibly focused | **Stays** — focused is white whether selected or not; the bar tells selected |
| `phase-R298-focus-is-drawn-only-where-a-remote-drives-it.md` | FR-R298-1 | **Stays** |
| `ravilo-on-samsung-looks-like-ravilo-on-android-tv.md` | FR-3 tile ring, glow, scale 1.10 | Scale 1.10 stays; ring and glow go; the picture answer |
| same | FR-4 buttons and settings keep their own look | They take the white face, as on Android TV |
| `ravilo-on-a-samsung-tv-is-a-full-app.md` | FR-28 *Focus is the app's focus ring* | *Focus is the app's focus look* |
| `phase-R365-…-2026-10-04-sweep.md` | Search *Clear* gets a ring and an underline | A white face behind the word; no ring, no underline |
| `phase-R349-the-focused-field-stays-above-the-keyboard.md` | the server-address field's ring | The field's white face; where it stands is unchanged |
| R308 | FR-R308-1 the light logo plate | The plate rests at `#7e818c`, white in focus |

### New wording for `SKILL-house.md`'s focus paragraph (proposed; the file is Bárður's to change)

> - **Focus is a class, not a pseudo-class.** Everything focusable gets `.focused`, driven by the app's
>   own focus engine, because a D-pad has no hover and no `:focus-visible` to lean on. **There is one
>   focus look: the face turns white (`var(--ink)`) and its label dark (`#0a0c13`); nothing is drawn round
>   it and nothing glows.** A resting edge is an inset shadow, so focus replaces it — never two strokes.
>   Controls grow 1.05, anything in a row of pictures 1.10, rows, cells and fields not at all; whatever
>   rests on the gutter grows away from it. A picture has no face: its label becomes the white plate
>   [or: it takes one 3 dp white line flush inside its edge — whichever the owner picks]. No control is
>   white at rest, and selected is a ✓, a bar or a radio as well as a fill. A third treatment needs a
>   reason in the report.

And the minimum-sizes table's TV target cell, "the 4 px ring stays", becomes "the white face stays".

## Samsung (`ravilo-screen/wgt/screen.css`)

Each kind's family today → after is in the rule table's last column (1 tiles · 2 flush ring + lightened
face · 3 box-shadow ring · 4 white inversion · 5 border colour · 6 profile ring; **W** = white face,
**P** = the picture answer). All six families collapse into W and P; family 4 (`.shell-nav
.shell-target.focused { background: #fff; color: #0a0c13 }`) is already the rule. **What the floor cannot
draw:** custom properties (Chromium 49+) — `screen.css` already writes literal aurora values and has no
themes, so the floor frames (1, 5, 13, 14) write the rule in literals in one block (`fo-round.css`,
THE FLOOR) to show it needs nothing more. No grid, no flex `gap`, no mask, no blur, no backdrop-filter
anywhere in the round. The only floor difference drawn is the profile menu's and dialog's glass, which is
flat everywhere in this round anyway.

## Desktop and web (keyboard focus) — what carries, nothing drawn

They draw a 2 dp ring inside, no growth, after a key press (R337, FR-7). **What carries as is:** one
treatment, no glow, no spring, the ✓/bar/radio marks for selected, the dim-accent selected fill, the
studio plate. **What needs its own drawing:** the white face itself. The computer's primary button
`.bt.pri` rests on `text` — white at rest (`RaviloButton.kt:105`, `SeededBrowseScreen.kt:968` active
chip) — so "white means focus" cannot hold there without restyling those resting looks; and a pointer has
hover, which a white face would have to share. Recommendation: leave the computer's ring until a round
draws those two.

## Motion

| Motion | Duration · curve | What happens | Reduced |
|---|---|---|---|
| Focus moves to a control or row | 150 ms · *arrive* | The face that loses focus fades back to its resting fill as the next fills white and grows to its amount | Jumps to its end value |
| Focus moves to a picture | 150 ms · *arrive* | Grows to 1.10; the plate (b) or line (a) fills in on the same curve; b's shadow comes with the growth | Jumps to its end value |
| A row or page scrolls to the focus | 300 ms · *arrive* (unchanged) | Focus does not wait for it | A cut |
| A dialog opens | 200 ms · *arrive* | Scrim and card fade in, the card rises 12 px; focus lands on the safe button already white | A cut |

No picture tile needed a different number: at 150 ms the 1.10 growth reads as a settle, not a jump
(motion strip *posters*). Was: springs on scale and ring width in eight components, a 200 ms ring fade
elsewhere, 120 ms on the tabs. Recordings: `tv-focus-motion-posters.webp` (b), `…-posters-a.webp`,
`…-settings.webp`, each with a `-reduced` twin; exact to the millisecond (the clock is stepped), but how
it *feels* is judged on a set.

## Findings outside the rule

- **The TV's Sign-out dialog asks "Sign out of this phone?"** — `SettingsScreen.kt:486` uses
  `profile.signout_title` on every non-desktop platform (fo *Rita út av hesi telefonini?*). Drawn as it
  ships on frame 14. Needs a TV string.
- **TV Settings has no left-hand list** (the brief's frame 13 assumed one); it is one column. Frame 13
  puts the focus on a row that opens a dialog (*Rita út*), a switch row, and a theme pill. On the TV the
  account actions are buttons today; the sheet draws them as the row the brief named — either takes the
  same face.
- **The Coming Soon date strip has no selected state** (`UpcomingScreen.kt:385-420`), so its selected
  cells are empty on the sheet.
- **The switch is a word pill, not a switch** (`SettingsScreen.kt:1923-1975`). The rule adds a knob, so
  On and Off differ by fill, position and word; in focus it is redrawn in `#0a0c13` (On filled, Off an
  outline).

## Kinds drawn, and skipped

**Drawn** (34 kinds, sheet + screens): primary, secondary, destructive, round icon, text link, hero
buttons; filter chip, genre chip, season pill, tab, segment, date; list row, switch row, pill row, row
that opens; text field, search field; poster, landscape with progress, square, See-all, episode card,
cast face, profile avatar, top-bar avatar, channel card, studio/network card, genre card, Apps tile,
Coming Soon card; TV-guide cell, synopsis, dialog buttons. **Frames:** all 18 of the brief (1, 6, 18 as
a/b pairs; 4 avatar as a pair too), 3 themes × frames 1/5/13, the floor × 1/5/13/14, 2 motions × 2.

**Skipped:** the player (the second pass) and the title page (DEB-9839); the trailer *Close*, person
*More/Close*, sort/filter popover rows, Live TV channel list, *Watch live*, empty-state action, speaker
panel — each is one of the drawn kinds and takes its row of the rule; the update toast's and install
card's buttons, which draw no focus today by omission — under the rule they are buttons and get the white
face; music. **House states not drawn** (a focus round): loading, empty, error, offline. Longest strings:
the whole round is in Faroese; the one overflow is the b plate's ellipsis above.

## Words

No new product string. *Skíggjaknappaborð* (On-screen keyboard, frame 7) is a canvas label marking the
keyboard's place, not UI. Every word on a screen is a shipped key (`fo-data.js` STR names each). Row
titles (*Newly Added*, *Continue Watching*, *Nordic Noir*) and genre names come from the server and are
the corpus's. Screen-reader names do not change: the rule changes paint, not what a node is called;
selected is already spoken.

## Addendum, 2026-12-28 — a secondary button with no edge at rest

A narrow redraw, not a new direction. The owner, with a photo of the title page's hero row (Resume ·
Shuffle · My List · More): the buttons *still have the ugly bordering*. The rule above removed the ring in
focus but kept the secondary's resting edge (1 dp `textSecondary` at 40 %, 2.40–2.53 : 1 against the
page). It goes: **a secondary button rests on a soft fill, `text` at 14 %, no edge, its label in `text`**
— one fill becomes another in focus, and nothing is ever a stroke.

**Drawn** (`png/tv-focus-rest-*`, set `rest` in `frames.html`, `SCR.title` in `fo-kit.js`): the title
page's hero as the TV lays it out (`TitlePageTabs.kt` with `SeriesTabsPage.kt:385-428`; the backdrop
under `DetailHeroScrims`' three layers, `HeroScrims.kt`), at rest and with focus on *Blanda*, at 12, 14
and 16 % over *Glasberget*'s near-white backdrop and *Phantom Circuit*'s near-black one; the four themes
at 14 % on both; the Samsung floor at 14 %; the button sheet (`sheet-01-buttons`) and the Home hero
frames (2, 3, 4) redrawn with the new resting fill. *Phantom Circuit* is a film in the corpus; it is
drawn with the series row so both backdrops carry *Blanda* — as a film the same slot is a secondary too.

**The pick: 14 %.** Read magnified, row against row: at 12 % the fill on the near-black backdrop is
1.32 : 1 from the page and nearly goes, so a resting row reads as loose words; at 16 % on the near-white,
where the tint lets the picture through past the middle of the row, *Meira* rises to a light grey that
starts to look lit beside the white face. 14 % is the one value that holds a visible shape on the dark
backdrop and stays quiet on the light one. It is the spec's number, so FR-2 and the token stand.

**Measured on the rendered pixels** (`measure-rest.mjs` gives each button's box; the fill is read off the
PNG, because it is the translucent `text` over the backdrop *and* the scrims, which only the picture
composites). Label `text` on the resting fill · fill vs the page beside it:

| | Glasberget (near-white) | Phantom Circuit (near-black) |
|---|---|---|
| 12 % | 7.78–10.98 : 1 · 1.27–1.37 | 13.43–13.61 : 1 · 1.31–1.33 |
| **14 %** (aurora) | **7.43–10.33 : 1 · 1.33–1.44** | **12.72–12.90 : 1 · 1.38–1.40** |
| 16 % | 6.98–9.71 : 1 · 1.42–1.53 | 11.85–12.04 : 1 · 1.48–1.50 |
| 14 %, midnight | 7.34–8.75 · 1.37–1.41 | 12.76–12.93 · 1.41–1.44 |
| 14 %, noir | 7.73–9.22 · 1.33–1.39 | 13.29–13.46 · 1.34–1.36 |
| 14 %, graphite | 6.14–7.18 · 1.31–1.37 | 10.66–10.77 · 1.47–1.48 |
| 14 %, Samsung floor | 7.43–8.86 · 1.33–1.38 | 12.72–12.91 · 1.39–1.40 |

The range runs left to right along the row: the lowest is always *Meira*, the button furthest into the
picture. **Every label is ≥ 6.14 : 1 on its fill** (graphite, *Meira*, near-white), over the 4.5 : 1
floor in every theme at every value. The focused face is 15.0–15.7 : 1 from the page on the near-white
backdrop and 17.9–18.4 on the near-black (graphite 12.3 / 15.7); the dark label on it is 17.5–18.5.

**The fill against the page is 1.3–1.5 : 1, and that is the point of a soft fill.** It is under 3 : 1, as
the old edge was. Nothing depends on it: the label (≥ 6.14 : 1) is what says *this is a button*, the row
of words is a row of buttons by position, and focus is told by the white face (≥ 12.3 : 1 from the page),
not by the resting shape. The tvOS and Netflix buttons rest the same way. A boundary at 3 : 1 would need
the fill at about 40 %, which is no longer soft and sits halfway to the face.

**What only the pictures showed.** (1) The fill is not one grey along the row: the title page's
`detailTint` holds 74 % page to 35 % of the width and lets go to 30 % at 62 %, so over a light picture
each button to the right sits on a little more picture: at 14 % *Meira*'s fill is lighter (its label
7.43 : 1 where *Blanda*'s is 10.33) and stands out less from the lighter page round it (1.33 : 1 where
*Blanda* is 1.44). A flat value cannot even that out and should not try; the step is small and reads as
the picture.
(2) Over the near-black backdrop the three values differ by about one level of grey in eight bits
(rgb 37 → 41 → 46); on a set with its own black level 12 % may drop out entirely, which is one more reason
not to go lower. (3) The shipped secondary label at rest is `textSecondary`; the spec makes it `text`, and
the pictures need it — on the soft fill a `textSecondary` label reads as disabled.

**The Samsung floor.** `screen.css`' `.detail-btn` already rests on `rgba(255,255,255,.12)` with no edge —
the floor was nearer the rule than the Compose build. At the pick it becomes one literal,
`rgba(243,244,251,.14)` (aurora's `text`, as the floor writes every colour), label `#F3F4FB`. Its
`.detail-btn.focused { background: rgba(255,255,255,.22) }` and the `::after` ring are the rule's white
face, as the rule table already says (family 2 → W).

**Changed in the round's sources:** `fo-round.css` `.fo-btn.sec` (the soft fill, from `--rest-a`), the
title page's progress line and *More*'s minimum width, the floor literal, and a `.td-rest` rule so the
today strip still shows what ships at rest; `fo-data.js` `REST_FILLS`, `REST_PICK`, `TITLE_PAGES`, the
`rest` frames, two shipped keys (`nav.my_list`, `detail.resume_episode`) and the secondary's rule row;
`fo-kit.js` `SCR.title`, a shuffle glyph and the hero sample (now the secondary on the picture). No new
product string. The other PNGs were not re-rendered: a fresh render of them differs only by
anti-aliasing (a few dozen pixels a frame).

## Fences

Run on the staged directory before the commit — see the commit and the task comment.
