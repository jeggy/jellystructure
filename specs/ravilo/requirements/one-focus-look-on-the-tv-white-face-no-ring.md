# One focus look on the TV: a white face, no ring, and no outline at rest

Task: DEB-11324

## The ask

The owner, on DEB-9778 (2026-12-21): *"also borders have been an issue. When something is in focus the border becomes
double in a weird not modern and proper design way."* He then picked **white face, no ring** in the Decisions tab
(decision `78299d7c`), **on every screen**. The new player draws it (`a-calmer-video-player-behind-an-experimental-setting.md`,
FR-4). Nothing else does.

The owner again, on DEB-11083 (2026-12-28), with a photo of the TV title page: *"These buttons still have the ugly
bordering and double focus bordering. How can we make this feel way more nice?"* The photo shows the hero row Resume ·
Shuffle · My List · More. Each secondary button has a hard outline at rest. The focused one draws a blue ring outside
its own outline, so focus reads as two borders.

Rannvá's round DEB-9945 (`design/incoming/2026-12-22-tv-focus-one-look/`, `REPORT.md`, commit `6c37b1a73`) drew the
rule for every kind of TV focus stop. This spec adopts that rule, with one change the owner's second message asks for
(FR-2): **a button has no outline at rest at all.**

## Scope

- **Applies to** `LayoutFamily.TV`: Android TV, and Ravilo Web in a computer's browser, where focus shows after a key
  press (`focus-rings-and-loaded-content-fade-in.md`, FR-7). The Samsung app (`ravilo-screen/wgt/screen.css`) follows
  in FR-11.
- **Unchanged:** the phone, which draws no focus (R298), and keeps its resting looks. The desktop app
  (`LayoutFamily.DESKTOP`) keeps its 2 dp ring inside the control. Its primary button rests white, and a mouse has
  hover, so the white face needs a round of its own there (round `REPORT.md`, § Desktop and web). The new player is
  unchanged: it already draws this look.
- **No wire change, no new string, no new dependency.** No focus stop is added or removed, and no D-pad path changes.
- **Amends, in their own files (2026-12-28):** `focus-rings-and-loaded-content-fade-in.md` FR-1 and FR-2;
  R374 FR-R374-2; `tv-screen-scale-and-slim-header.md` FR-11; R349 FR-R349-5's and FR-R349-7's rings; R365 FR-R365-1's *Clear* (its ring and underline);
  R308 FR-R308-1's plate colour; `ravilo-on-samsung-looks-like-ravilo-on-android-tv.md` FR-3 and FR-4;
  `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-28's *Focus is the app's focus ring*.
- **Still holds, unamended:** R350 FR-R350-8 (every focus stop shows focus, now by the face), R374 FR-R374-1 (the hero
  draws nothing), R223 FR-R223-1 (a focused season pill is visibly focused whether selected or not), R298 FR-R298-1,
  `focus-rings-and-loaded-content-fade-in.md` FR-3, FR-4 and FR-7.
- **The picture answer is the owner's** (2026-12-28, on this task, from the round's pictures shown inline): *"Theme
  coloured edge is prefered here instead of white."* A picture takes option a's edge in the theme's ring colour (FR-7).
  The card that asked (decision `e9ec2279`) was withdrawn as answered.

## Requirements

### FR-1 — One focus look: the face turns white, the label dark

Every focus stop on the TV that has a face of its own draws, in focus:

- **a white face** (the theme's `text`, as the round measured it) and its label, glyph, ✓, bar or radio in **`faceInk`,
  `#0a0c13`**. A second line on the face (a meta line, a count) is `faceInk` at 72 %;
- **nothing outside the face.** No ring, no outset, no glow, no lift, no second stroke. A resting edge, where one is
  left (FR-2), is drawn inside the face and is gone in focus, so there is never more than one edge;
- **growth by kind:** **1.05** for a control, **1.10** for anything in a row of pictures (the See-all tile too, so a
  row grows evenly), **none** for a row, a cell or a field that fills a column or a grid (a settings row grown 5 %
  would move 32 dp);
- **whatever rests on the page's gutter grows away from it.** Its transform origin is on that edge, so the first and
  last column, and the hero's first button, never grow past the gutter;
- **motion:** 150 ms on the player's curve (`CALM_FOCUS_MS`, `EASE`), in both directions, for the face, the ink and the
  growth together. No spring. Under `LocalReducedMotion` each value jumps to its end. The animated values are read in
  the draw phase only (`focus-rings-and-loaded-content-fade-in.md`, FR-3 still holds);
- **gated by `rememberFocusVisual()`**, as today, so a phone and a mouse on the web draw no face.

**One shared modifier draws it.** The player's face is private to it (`PlayerCalmChrome.kt` `CalmFace`, with copies in
`PlayerCalmSlot.kt` and `PlayerCalmTracksPanel.kt`). The face moves into `ui/focus/`, and every kind below uses it. The
player may adopt it later. That is a refactor, not part of this spec.

**The one shadow.** A face that stands on a picture (the title page's hero buttons over the backdrop) adds a 12 dp
shadow under the face in focus. Nothing else casts one.

### FR-2 — A button has no outline at rest

The round kept a 1 dp edge (`textSecondary` at 40 %) on a secondary button at rest. The owner calls the edge itself
ugly, and it was under the 3 : 1 a control's boundary needs anyway (2.40–2.53 : 1, round § Contrast). So:

- **A secondary button at rest** is a soft fill: **`text` at 14 %**, no edge, its label in `text`. The tvOS and
  Netflix buttons rest this way. Over the title page's backdrop the fill sits on the hero's scrim, as the buttons do
  today. *Checked 2026-12-28 in Rannvá's narrow redraw (DEB-11332, `39e484864`):* 12 % drops out on a near-black
  backdrop, and 16 % starts to look lit on a near-white one. 14 % stands. The label on the fill is ≥ 6.14 : 1 in all
  four themes, with graphite's *More* over a near-white backdrop the lowest. The fill is 1.3–1.5 : 1 from the page:
  the label says it is a button, and the white face says it has focus. The label must be `text`: the shipped
  `textSecondary` on a soft fill reads as disabled.
- **A primary button at rest** is unchanged: `primaryRest`, the theme's dim accent, label `onAccentDim`.
- **In focus both** are FR-1's white face, grown 1.05, with nothing outside it. The primary button's focused label
  failure is gone by construction: today it is white on the accent, 3.94 : 1 on aurora and 3.25 on graphite. It
  becomes dark on white, 17.5 : 1 or better.
- **Every TV button takes this.** It is drawn in `RaviloButton`'s TV branch, so every site on the TV layout follows at
  once: the title pages' hero row, the More menu, Discover's detail page, Home, Apps, TV sign-in and the error retry.
  A TV button drawn outside `RaviloButton` takes the same face in the piece that owns its kind: the trailer's *Close*,
  the person page's *More*, and the update toast's and install card's buttons. Those last two draw no focus today, by
  omission.
- **A destructive button** (TV Settings' *Sign out*, and the confirm in its dialog) rests on `#e0393a` with a white
  label, and takes the white face in focus. The dialog's *Cancel* rests on `surfaceVariant`.

### FR-3 — Chips, pills, tabs and the top bar

Each takes FR-1's face in focus, with the growth and the resting look below. *Selected is never colour alone*: a
**3 dp bar** under the word marks *where you are*, a **✓** before the word marks *what you chose*, and in focus each
mark turns `faceInk`.

| Kind | At rest | Selected | Grows |
|---|---|---|---|
| Chip that filters (genre, facet, Coming Soon, TV-guide category) | `surfaceVariant`, label `textSecondary` | `accentDim`, label `onAccentDim` SemiBold, a ✓ before the word | 1.05 |
| Chip that leads somewhere (genre on a title page) | `text` at 6 %, label `textSecondary`; the lead chip `accent` at 22 % with its 1 dp edge, gone in focus; the › arrow fades in on focus | — | 1.05 |
| Season pill | `surfaceVariant`, label `textSecondary` | `accentDim`, label `onAccentDim` SemiBold, a 3 dp bar under the word. **A bar, not a ✓**: a ✓ on a season already means *watched* | 1.05 |
| Top-nav tab, and the Discover segment | No fill, label `textSecondary` | Label `text` SemiBold, a 3 dp `accent` bar under the word | 1.05 |
| Date in the Coming Soon strip | `surfaceVariant`; weekday and month `textSecondary`, day `text`, count `accent`. In focus every line is `faceInk`, the count too | — (the strip has none today) | 1.05 |
| Round icon button (the top bar's Search) | No fill, glyph `text`. In focus a white disc, the glyph `faceInk`, nothing outside the circle | — | 1.05 |
| Text link (Search › *Clear*) | The word in `accent`, no fill. In focus a white face behind the word (8 × 4 dp padding, radius 8 dp), the word `faceInk`, no underline | — | 1.05 |
| *Surprise me* pill in the bar | As a secondary button (FR-2) | — | 1.05 |

**Selected chips and pills rest on the dim accent, not the accent.** Beside a white face, noir's amber and midnight's
teal are under 3 : 1 from it, while the dim accent is 5.7–11.4 : 1. It is the token the primary button already rests on.

### FR-4 — Rows, fields and dialogs

None of these grows. Each takes FR-1's face across its whole row in focus.

- **A list row** (profile menu, popover, the sign-out choice): no fill at rest, label `textSecondary`. Selected is a
  radio: an 11 dp ring and dot in `accent`, label `text`. In focus the radio is `faceInk`.
- **A row with a switch:** `surfaceVariant` at rest. The switch gets a knob. On is an `accentDim` pill with the word
  and the knob on the right, and Off is an outlined pill with the word and the knob on the left, so On and Off differ by
  fill, position and word. In focus the switch is redrawn in `faceInk`, On filled and Off outlined.
- **A row with a choice of pills** (theme, quality): the row has no face of its own. Each pill is FR-3's filter chip,
  with the ✓ when chosen, and grows 1.05.
- **A row that opens a dialog:** `surfaceVariant`, label `text`, › in `textSecondary`. In focus the › is `faceInk`.
- **A text field** (sign-in, server address) and **the search field:** `surfaceVariant`, text `text`, placeholder
  `textSecondary`. In focus there is a white face, the text and glyph in `faceInk`, the placeholder at 60 %, and a 2 dp
  caret in **`accentDim`**. *Not the accent*: on white the accent is 1.64–3.59 : 1, and the dim accent 5.67–11.43.
- **A dialog** opens over 200 ms (scrim and card fade in, the card rises 12 dp), a cut under reduced motion, and focus
  lands on the safe button already white.

  **Amended 2026-12-28 (DEB-11470).** "The safe button" is for a dialog that is only buttons (*Cancel* · confirm). The
  **sign-out choice** is the exception, because R340 FR-R340-3 gives it a default: focus lands on the chosen radio row,
  *Only {name}*, already white, and not on *Cancel*. That is safe as well as the default: OK on the row only chooses it
  and signs nobody out, and the confirm button is a separate press. Back still cancels (FR-R340-5 is unchanged).

### FR-5 — Cards and cells that are not pictures

- **Channel card:** `accent` at 28 % over `card`, logo and name in `text`. In focus a white face, with the name, the
  number and a re-inked logo in `faceInk`. Grows 1.05.
- **Studio and Network card:** **the logo plate rests at `#7e818c` on the TV**, not the near-white `#e8eaf0`. A wall
  of near-white plates looks like a wall of focused things. The logos keep their dark ink (4.27 : 1 on the new plate),
  and focus turns the plate white (3.47–3.67 : 1 from rest). Grows 1.05. The phone and the desktop keep `#e8eaf0`
  (R308's amendment).
- **Genre card:** `surfaceVariant`, name `text`. Grows 1.05.
- **TV-guide cell:** `surfaceVariant`. The airing cell is `accentDim`, with its 3 dp progress bar and the word for
  *now*. In focus the face, bar and word are `faceInk`. Cells abut, so none grows.
- **Synopsis block** (where it is still a focus stop): text `textSecondary`, no face at rest. The face's padding is
  reserved, so nothing moves. In focus a white face behind the block, the text `faceInk`, and *More* `faceInk`
  SemiBold. Does not grow.

**Amended 2026-12-28 (DEB-11472).** *A re-inked logo is a logo with a transparent ground; an opaque one keeps its
colour.* A tint over an opaque logo fills its whole box, so a red tile became a plain `faceInk` square on the white face
(found on Stue TV, the guide's channel column; the Channel card has the same defect). Both places now probe the loaded
picture: drawn small, if **30 % or more of it is transparent** (alpha under half) it is a wordmark or a mark and is
re-inked in `faceInk` as above; otherwise (a tile, a badge, a disc with its corners) it keeps its own colours on the
white face. Until the picture has loaded it is not inked. This also settles the **guide's channel cell**: its number,
name and category are `faceInk` as written, and its logo follows this rule. The probe lives in one place and is
the only decision: no per-channel flag and nothing on the wire.

**Amended 2026-12-28 (DEB-11472).** *A re-inked logo is a logo with a transparent ground; an opaque one keeps its
colour.* A tint over an opaque logo fills its whole box, so a red tile became a plain `faceInk` square on the white face
(found on Stue TV, the guide's channel column; the Channel card has the same defect). Both places now probe the loaded
picture: drawn small, if **30 % or more of it is transparent** (alpha under half) it is a wordmark or a mark and is
re-inked in `faceInk` as above; otherwise (a tile, a badge, a disc with its corners) it keeps its own colours on the
white face. Until the picture has loaded it is not inked. This also settles the **guide's channel cell**: its number,
name and category are `faceInk` as written, and its logo follows this rule. The probe lives in one place and is
the only decision: no per-channel flag and nothing on the wire.

### FR-6 — Noir's label on the dim accent is white

`NoirColors.onAccentDim` becomes white. It is `onAccent` today (`#08070a`), which is 3.20 : 1 on noir's `#7a5b1f`, so
noir's resting primary label is already under 4.5 : 1. With selected chips on the dim accent (FR-3), the gap would
spread. White is 6.28 : 1. This is a theme token, so it holds on every layout that draws the dim accent.

### FR-7 — A picture in focus takes one edge in the theme's colour

*The owner's answer, 2026-12-28, on DEB-11324, to the round's two drawn options (b · white caption, recommended; a ·
white edge): "Theme coloured edge is prefered here instead of white." So it is option a's edge, in the theme's colour.*

A poster, landscape, square, episode card, cast face, profile avatar, Apps tile or Coming Soon card has no face to
turn white. In focus it:

- grows **1.10** over FR-1's 150 ms on `EASE`, with no spring;
- draws **one 3 dp line in the theme's `focusRing` colour**, flush inside the picture's own edge on its corner radius
  (inside the circle for a face), with **no gap, no glow and nothing outside the picture**. Aurora's is `#8E82FF`,
  midnight's `#28E6D6`, noir's `#FFCF6B`, graphite's `#4F8EF0`;
- keeps its label under it as it rests: the title in `textSecondary` Medium, unchanged, with no plate. A progress bar
  on the picture stays as it is.

The line is permanent and only its alpha animates (the focus-ring spec's FR-1 rule), so focus never adds or removes a
modifier. It is today's `Tile` ring with the glow, the spring and the 0 → 3 dp width animation taken out.

**The top-bar avatar** is the one picture with no label. It takes the same line inside its 40 dp circle, and grows
1.05. **The See-all tile** is not a picture: it is `card` with its → in `accent` and its words in `text`. It takes the
white face, and grows 1.10 with its row.

*Measured 2026-12-28 (DEB-11332, `f1b0b8398`).* On a near-black poster every theme's line is clear (6.0–13.9 : 1).
There are two places where it is not:
- **On a near-white poster** the line is 2.2–3.0 : 1 in aurora and graphite, and **1.03–1.43 : 1 in midnight and
  noir**. Focus there is carried by the 1.10 growth and by the line's outer side against the page.
- **On the top-bar avatar in aurora and graphite** it is 1.01–1.23 : 1: the avatar is drawn in the theme's own
  accent gradient, which is the ring colour.

Both went to the owner on 2026-12-28 with the pictures. Until he answers, this FR is built as written.

### FR-8 — No control is white at rest on the TV

White means *the remote is here*. On the TV layout nothing is `text`-filled or near-white at rest. That is why R308's
plate (FR-5) moves. The music player's 72 dp play circle (`OneRemoteMusic.kt`) is a solid `text` circle at rest and
breaks this. It is not drawn, so it stays as it is, and it is filed as its own row after this spec's pieces.

*Amended 2026-12-28 (DEB-11424): what the remote's play circle rests as.* Android TV never draws the remote: it never
casts, and the session bars need a phone or a computer. Ravilo Web on a wide window is `LayoutFamily.TV` and can open
it, through the Screens sheet, for a song, a book or a film playing somewhere else. The film remote's circle
(`OneRemoteScreen.kt`, 64 or 80 dp) is the same solid `text` circle as the music remote's 72 dp one, and it is reached
the same way. So both follow this FR. The circle is the remote's primary control, so it takes FR-2's primary button:

- **At rest** on the TV layout it is `primaryRest` (the theme's dim accent). The ▶/❚❚ glyph and the busy mark are
  `onAccentDim`, which FR-6 already holds at 4.5 : 1 or better in every theme. It has no edge.
- **In focus** it is FR-1's white face, a circle with nothing outside it. The glyph and the busy mark are `faceInk`,
  it grows 1.05 from its centre, it eases over 150 ms on `EASE`, and it casts no shadow, because it stands on the
  page and not on a picture.
- **Disabled and dimmed** stay as they are: the transport row's 0.4 and 0.5 alpha apply over the new fill.
- **The phone and the desktop are unchanged.** There the circle stays `text` with the glyph in `background`. A phone
  shows no focus, so a white circle there says *primary* and not *focus*.
- **Out of scope:** the remote's other controls (the glyph buttons, the skips, the footer) show no focus on the TV
  layout today. That is a gap against R350 FR-R350-8 and not part of this amendment.

### FR-9 — Counted, not guessed

On the TV layout, after FR-1 to FR-7: **two** focus looks (the face, and the picture answer), **two** growth amounts
(1.05, 1.10) plus none, **no** glow under a control, and **one** motion (150 ms). `focusScaleGlow` and the
`BUTTON_FOCUS_SCALE` spring are not used on the TV layout outside the old player behind its switch.

### FR-10 — The title page, the most-seen surface, is the first proof

On the film and series title pages (`MovieTabsPage.kt`, `SeriesTabsPage.kt`), the hero row at rest shows the primary
on the dim accent and every other button as FR-2's soft fill. No button has an outline. With focus on any one button,
that button alone is white with a dark label and a shadow, grown 5 % away from the gutter, and **nothing is drawn
outside it**.

### FR-11 — Samsung follows

`ravilo-screen/wgt/screen.css` draws its own copy of every kind above. Its six focus families (1 tiles · 2 flush
ring and lightened face · 3 box-shadow ring · 4 white inversion · 5 border colour · 6 profile ring; round `REPORT.md`,
§ Samsung) collapse into two: **W**, the white face (family 4, `.shell-nav .shell-target.focused`, is already it),
and **P**, the picture answer (FR-7). Each kind's family today and after is in the round's rule table, last column.

- Written as literal aurora values, in one block, as `screen.css` already writes them. No custom properties, grid,
  flex `gap`, mask, blur or backdrop-filter (Chromium 49+).
- Motion by `opacity` and `transform` only (FR-R264-7). The 0.2 s ease becomes 0.15 s.
- `.detail-btn` at rest is already the soft fill (`rgba(255,255,255,.12)`). Its value follows FR-2's number. Its
  outside `::after` ring goes.

### FR-12 — The design side

Rannvá's, in one narrow addition to her round, and no new direction:

- Redraw only the **resting secondary button** at 12, 14 and 16 % on the title page hero, over a near-white and a
  near-black backdrop and on the four themes, and on the round's button sheet. She names the value. FR-2 and FR-11 take
  it.
- Land the round's proposed focus paragraph in `design/SKILL-house.md` (round `REPORT.md`, § New wording), with
  FR-2's *no edge at rest* in place of *a resting edge is an inset shadow*. The picture sentence is FR-7's: *one 3 dp
  line in the theme's ring colour flush inside its edge*.
- Promote the round into the TV mockup and prune `design/incoming/2026-12-22-tv-focus-one-look/` at adoption, per
  `design/PROCESS.md`.

## Build order

One piece per row, each `blocked` by the one before it on the same seat.

1. **The face and every button** (FR-1, FR-2, FR-6, FR-10). The shared modifier, the `faceInk` token and the secondary
   resting token, `RaviloButton`'s TV branch, the title pages' hero shadow, noir's `onAccentDim`, and the destructive
   button. This fixes the owner's photo on Android TV and Ravilo Web.
2. **Chips, pills, tabs and the top bar** (FR-3). Home's bar is the next most-seen surface.
3. **Pictures** (FR-7, the theme-coloured edge), with the See-all tile. In parallel with piece 2.
4. **Rows, fields, dialogs, cards and cells** (FR-4, FR-5, FR-8's count, FR-9).
5. **Samsung** (FR-11).
6. **The remote's play circle** (FR-8's amendment, DEB-11424). It needs nothing from pieces 2 to 5 except the shared
   face.

## Verification

**Automated (`:ravilo-ui:desktopTest`):**
- **FR-1:** the shared modifier, under a test clock: face, ink and scale move over 150 ms and reach their end in the
  first frame under `LocalReducedMotion`. With `LocalFocusVisible` false nothing is drawn.
- **FR-2:** a `RaviloButton` on the TV layout, primary and secondary, at rest and focused. Nothing is drawn outside its
  bounds (the walk tests' `focusRingShown` semantics becomes the face's), there is no resting stroke on the secondary,
  and the focused label is `faceInk`. The desktop branch is unchanged.
- **FR-3/FR-4:** one test per kind that has a selected state: the ✓, the bar or the radio is present when selected,
  and is `faceInk` in focus.
- **FR-6:** noir's `onAccentDim` on `accentDim` is 4.5 : 1 or better (a contrast test over every theme's token pair).
- **FR-9:** a source scan, the way the house guards are written: no `focusScaleGlow` and no `outset =` on a
  `focusRing` call reached by the TV layout outside the old player.
- **FR-8 (amended):** the remote's play circle on the TV layout rests on `primaryRest` with an `onAccentDim` glyph, and
  in focus is `text` with a `faceInk` glyph. On the phone layout it is `text` with a `background` glyph, as before.
- `FocusRecompositionTest` stays green (FR-3 of the focus-ring spec).

**Samsung (FR-11):** a Playwright case on the screen app: a focused `.detail-btn` has a white background and no
visible `::after`, and a resting one has no border.

**On a device (QA, one leg per piece; the test plan goes with the piece).** The proof the owner asked for is a
photo-like check of **the title page hero, with focus on each button in turn**: Resume (or Play), Shuffle or *Another
one*, My List, the trailer, More. Each shows one white face with a dark label, nothing round it, and no outline on the
others. Film and series pages, aurora and noir, on a `TV`-type Android TV device (any free one per the board) and Ravilo
Web on a wide window after one arrow key. Pieces 2 to 4 add Home's bar, a library row, Settings and the guide. Piece 5
runs on the lab Tizen emulator. The phone check: no button looks different on a Pixel.
