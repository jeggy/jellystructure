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
- **The face is no longer white (amended 2026-12-29, DEB-11467, FR-13).** The owner, after seeing the white face in
  QA: *"I feel that this white color is not so beautiful"*. From the colour-fill round he picked **B-flat** (decision
  `4107261e`): the face fills with the theme's `focusRing` colour, and the ink stays dark. FR-13 says which lines of
  FR-1 to FR-11 change. Where an FR below says *white face* or *white*, read *the face* as FR-13 defines it. The rest of
  the rule (no outline at rest, nothing outside the face, the growth, the motion, the pictures' line) is unchanged.
- **Two kinds leave the colour face (amended 2027-01-01, DEB-11932, FR-14).** The owner, from photos of Android TV:
  Home's channel card keeps its own colours in focus and takes a picture's line, grown 1.10; the Search page's field is
  white in focus in every theme. FR-14 says exactly what changes. Every other kind keeps FR-13's face.
- **A button is white in focus again (amended 2027-01-01, DEB-12066, FR-15).** The owner, reading v1.89's release note
  on FR-13: *"I changed my opinion on this. The buttons should be white when in focus."* Every button takes FR-1's white
  face again; the destructive button keeps its red. FR-15 lists the buttons. Chips, pills, tabs, rows, fields, cards and
  the player keep FR-13's face.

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

Both went to the owner on 2026-12-28 with the pictures (bundle `49eaa5fe`). He answered at 11:18Z. The answers were
recorded here on 2026-12-29, after piece 3 had been built as written:
- **The top-bar avatar keeps the theme-coloured line** (decision `7ea2a9a1`, *Keep the theme-coloured line*). It is
  built that way; nothing changes.
- **A near-white poster gets a drawn fix** (decision `6d117981`, *Have Rannvá draw a fix for light posters*). Rannvá
  drew three directions (DEB-11699, `design/incoming/2026-12-29-tv-picture-edge-light-poster/`, `REPORT.md`, commit
  `2f4a3b5e3`). The owner picked **Probe** from the pictures, shown inline (decision `499309a3`, 2026-12-29). The
  other two were *Fixed*, a deeper line in midnight and noir only, and keeping the line as it ships. *A shade under
  the line* was drawn and failed: it read as a second edge.

**Amended 2026-12-29 (DEB-11324): on light artwork the line takes a deeper shade of the theme colour.**

- **`ringDeep`, one token per theme.** It keeps the ring's hue and saturation, darkened until it is ≥ 3.2 : 1 on the
  near-white stand-in:

  | Theme | `focusRing` | `ringDeep` |
  |---|---|---|
  | aurora | `#8e82ff` | `#6b5cff` |
  | midnight | `#28e6d6` | `#0f847a` |
  | noir | `#ffcf6b` | `#9e6b00` |
  | graphite | `#4f8ef0` | `#2070ec` |

  Only a picture's line uses it. A focused control's face (FR-13) stays `focusRing`.
- **The probe, once per loaded picture.** When a picture's bitmap has loaded, read its outer band once: the 3 dp the
  line covers plus about 3 dp inside it, all the way round. Take the band's relative luminance. If `focusRing` is
  under 3 : 1 against that band, and `ringDeep` contrasts more, the line is `ringDeep`. Otherwise it is `focusRing`.
  - It follows the DEB-11472 logo probe (FR-5's amendment): one place, decided at load, kept with the picture, never
    re-run per frame or per focus move.
  - Until the bitmap has loaded, and for a picture with no bitmap (a gradient stand-in, a missing poster), the line
    is `focusRing`.
  - The choice is made before the picture can take focus, so the line never changes colour while it is focused.
- **A mid-tone edge** (band luminance about 0.2–0.45) reaches 3 : 1 in neither shade. It takes whichever contrasts
  more, and the 1.10 growth and the page carry the focus, as they do today.
- **Everything else in this FR is unchanged:** one 3 dp line flush inside the edge, no glow, nothing outside, the
  150 ms, the resting label. A dark poster looks exactly as it ships.
- **The top-bar avatar does not probe.** It keeps `focusRing` (decision `7ea2a9a1`).
- **Samsung (FR-11).** The same rule in `ravilo-screen`. The probe draws the loaded poster small onto a canvas and reads
  its band. If the browser refuses the pixels (a cross-origin image taints the canvas), or the read throws, the tile
  keeps the shipped ring, `#8e82ff`. The deeper line is one extra class, with aurora's literal `#6b5cff`, on the tile's
  `::after` ring. Nothing here is beyond the Chromium 49 floor.
- **Verification:**
  - A unit test of the decision: a near-white band → `ringDeep`, a near-black band → `focusRing`, and a mid-tone band
    → the higher-contrast one, in every theme.
  - A contrast test: every theme's `ringDeep` is ≥ 3 : 1 on `#ebe7dd`.
  - A test that the probe runs once per bitmap.
  - QA photographs a light poster and a dark one, focused, in midnight and noir, on Android TV and the lab Tizen
    emulator.

**Amended 2027-01-01 (DEB-11986, found by QA row DEB-11738): the probe reads on Android.** On Android TV (`1.89-67`, the
lab Google TV) a white-edged poster kept `focusRing` in midnight and noir, while Ravilo Web drew `ringDeep` as this FR
says. Coil's default bitmap on Android is hardware-backed, a software canvas refuses to draw one, and the probe's
`runCatching` turned the refusal into *no reading*, which is `focusRing`. The rule above is unchanged; what changes is
the reading's input:

- **The probe never reads a hardware bitmap.** Where the loaded image is a hardware-backed bitmap, the probe reads a
  software copy of it, made once at load beside the read itself (`readablePainter`). What the tile draws is the loaded
  bitmap as before, and nothing is copied for a picture that asks for no reading. Desktop and Web decode into software
  bitmaps and are unchanged.
- **The logo probe (FR-5's amendment, DEB-11472) shares that input**, so a wordmark on Android is judged by its real
  transparency and is re-inked as FR-5 says; until now the same refusal made every logo read *not a mark*.
- **Verification:** an Android unit test (`ReadablePainterTest`, Robolectric native graphics) reads the band of a
  near-white and a near-black bitmap and the logo kind of a clear and an opaque one through `readablePainter`, and
  asserts a software bitmap keeps its own painter. **It cannot reproduce the refusal:** Robolectric answers
  `copy(HARDWARE)` with an ARGB_8888 bitmap, so the hardware path itself is proved on the device. QA's DEB-11738
  Android TV leg reads the line's pixels on a white-edged poster and a dark one in midnight and noir; a real TV panel
  is the check the emulator's software GPU could not make.

**Amended 2027-01-02 (DEB-12101, found by QA row DEB-11738): a mid-light edge leans to `ringDeep`.** On the Stue TV (Sony,
`1.89-90`, which has DEB-11986's read) Noir kept the bright amber `#ffcf6b` on a beige poster and a pale misty blue-grey
one, in the Home row and the Movies grid, while the same two posters drew `ringDeep` in aurora and midnight and the
misty one drew `#9e6b00` on Ravilo Web. Both sit in the mid-tone band above, where the rule is *whichever contrasts
more*; the two shades swap at a band luminance of 0.355 in noir (0.342 in midnight, 0.229 in aurora), so a reading a
few hundredths lower on the panel than on the Web tips noir to the amber on a pale edge, the case this FR exists for.
The reading itself could not be compared from here (no device, and the pictures are library titles), so the rule is made
less knife-edge instead of guessed at:

- **Where `focusRing` is under 3 : 1 on the band, `ringDeep` wins unless the ring contrasts more than 1.5 times as much
  as it does** (`PictureEdge.DEEP_BIAS`). In noir and midnight that moves the swap from about 0.35 down to about 0.27, and
  in aurora and graphite from about 0.23 to about 0.18. A band the ring already reaches 3 : 1 on keeps `focusRing`
  exactly as before (a dark poster draws as it ships), and a near-white band still takes `ringDeep`.
- **Only the Compose clients change** (Android TV, Ravilo Web, desktop). The Samsung rule (`ScreenPictureEdge.deep`, aurora
  only) is unchanged: nothing was found there.
- **Verification:** `PictureEdgeTest` gains noir and midnight at a band of 0.30 and 0.34 → `ringDeep`, a band the ring
  reaches 3 : 1 on → `focusRing`, and the mid-tone expectation is restated with the bias. The drawn line on the panel is
  QA's retest on DEB-12101: Noir, a beige and a pale misty poster read `#9e6b00`, a white-edged one still `#9e6b00`, a
  dark one still `#ffcf6b`.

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

### FR-13 — Amended 2026-12-29 (DEB-11467): the face fills with the theme's focus colour, not white

*The owner, on DEB-11467 (2026-12-28), while the white face was in QA (DEB-11423): "I feel that this white color is not
so beautiful. Can't we still have nice borders and highlighting without too much just white stuff."* Shown every
focus design we had, he answered: *"I just very much hated the two bordered design in the todays design. I think I like
the 'B · Colour' designs the most, let's explore going this direction."* Rannvá drew B on every TV control (round
DEB-11474, `design/incoming/2026-12-29-tv-focus-colour-fill/`, `REPORT.md`, commit `c8b4aadeb`). From its pictures,
shown inline, the owner picked **B-flat** (decision `4107261e`, 2026-12-28). B-glow and keeping the white face were the
other two options.

**What changes:**

- **The face (FR-1).** In focus a face fills with the theme's **`focusRing`**: aurora `#8E82FF`, midnight `#28E6D6`,
  noir `#FFCF6B`, graphite `#4F8EF0` (graphite's is its accent). It is the same colour as a picture's line (FR-7), so a
  control and a picture in focus are one colour in each theme. The label, glyph, ✓, bar and radio stay **`faceInk`,
  `#0a0c13`**: 6.31 / 12.45 / 13.39 / 6.01 : 1 on the fill. A white label would fail on every theme's accent
  (1.81–3.94 : 1). **No glow, no lift**: the fill and FR-1's growth are the whole look.
- **A second line on the face** (a meta line, a count) is **`faceInk` at full strength**, set apart by size and weight
  only. At 72 % it measures 4.17 : 1 on aurora's fill and 4.03 on graphite's, under 4.5.
- **The label changes colour in one step, halfway through the 150 ms**, while the fill eases. A fade makes the fill
  and the label pass through the same lightness, and the label disappears for about a frame (round finding 1). Under
  `LocalReducedMotion` both still jump.
- **The one shadow (FR-1)** stays: a face that stands on a picture (the title page's and Home's hero buttons) adds the
  12 dp shadow in focus.
- **Selected keeps its resting look (FR-3, FR-4):** `accentDim`, with its ✓, bar or radio. The `focusRing` fill is
  3.54 / 7.70 / 4.30 / 3.49 : 1 from `accentDim`, so *selected, in focus* differs from *selected* in every theme. The
  theme's plain accent would be 2.78 : 1 in aurora. That is why the fill is `focusRing` and not the accent.
- **Fields (FR-4).** In focus, the placeholder is `faceInk` at full strength, not 60 % (60 % is 3.18–3.26 : 1 on
  aurora's and graphite's fill). The caret is `faceInk` too, and it says whether anything has been typed.
- **The switch row (FR-4).** In focus the switch is redrawn in `faceInk` as before. On's word, drawn on the `faceInk`
  pill, takes the fill colour.
- **The destructive button (FR-2)**, Settings' *Sign out* and its dialog's confirm, **never takes the theme colour**.
  At rest it is red at 24 % (`#e0393a` at 24 % alpha) with its label in `#ffa29c` (5.95–7.52 : 1). In focus it fills
  **`#ff6b6b`** with a `faceInk` label (7.04 : 1), 5.00–5.22 : 1 from rest (graphite 4.13). A red that turns purple
  reads as a different button, and a solid red beside a focused *Cancel* gives the dialog two strong colours to tell
  apart.
- **The Studio and Network logo plate (FR-5)** rests at **`#E8EAF0`** on the TV again: white no longer means focus.
  In focus the plate fills with `focusRing` and the logo keeps its dark ink. R308's 2026-12-28 amendment is withdrawn
  in its own file. *Under a floor, accepted:* the focused plate against the resting plate is 2.57 / 1.30 / 1.21 /
  2.70 : 1. The grey plate does no better (1.19–2.66). In midnight and noir the change from no colour to a strong one,
  and the 1.05 growth, carry it.
- **FR-8 becomes *No control rests in its theme's `focusRing` on the TV*.** Small marks keep the accent family (the
  progress bars, the selected tab's bar, *now*, the Coming Soon count). None of them is a face. The remote's play
  circle (FR-8's amendment) rests on `primaryRest` as written, and its focus is this face.
- **Samsung (FR-11).** Family W becomes the colour face, written as aurora's literals: `background: #8e82ff;
  color: #0a0c13`. The buttons' existing `::before` fade layer carries it. The destructive button and the plate are as
  above. Nothing here is beyond the Chromium 49 floor.

**What does not change:** FR-2's soft resting fill with no edge, nothing drawn outside a face, the growth (1.05, 1.10
and none), whatever rests on the gutter grows away from it, 150 ms on `EASE`, `rememberFocusVisual()`, FR-6 (noir's
`onAccentDim` stays white, because that is a contrast fix and not part of the white rule), FR-7's pictures, and the
desktop app.

**The player is unchanged.** The Calm player keeps its own white face (`a-calmer-video-player-behind-an-experimental-setting.md`,
FR-4). Over plain white video, `focusRing` is 2.69 : 1 against the player's row in aurora and 2.56 in graphite, under
that FR's 3 : 1. Whether the player follows anyway is open with the owner (decision `66c88285`). Until he answers, it
stays white.

*Amended 2026-12-31 (DEB-11467):* **the player follows.** The owner answered decision `66c88285` with *Player follows the
new look* (2026-12-29). The player takes this face in the theme's `focusRing`, and its 3 : 1 floor over white video still
holds. Both are written in the player's own spec, `a-calmer-video-player-behind-an-experimental-setting.md`, FR-24.

**Verification (adds to § Verification):**
- The shared face's focused fill is the active theme's `focusRing` (one test per theme). The label, a second line, a
  field's placeholder and the caret are `faceInk`.
- A contrast test over every theme's tokens: `faceInk` on `focusRing` is 4.5 : 1 or better, and `focusRing` against
  `accentDim` is 3 : 1 or better.
- The destructive button at rest and in focus draws no theme colour.
- Under a test clock, the label's colour is the resting one before the 75 ms midpoint and `faceInk` from it, with no
  value in between.
- On QA's device, the photographs DEB-11423 lists, retaken: the same stops, each with the colour face in place of white.

**Design side:** Rannvá promotes B-flat into the TV reference (the *ONE FOCUS LOOK ON THE TV* block of
`design/ravilo/ravilo.css`) and into `design/SKILL-house.md`'s focus paragraph, and prunes the round per
`design/PROCESS.md`.

### FR-14 — Amended 2027-01-01 (DEB-11932): the channel card keeps its colours, and the search field is white

*The owner, on DEB-11932 (2027-01-01), with photos of Android TV: "In search, i would the input field to be white in all
themes. And for collections, i dont like this effect when its in focus. Rather just have a border and maybe (if you think
it would be good) that it grows 1.1 upon focus etc."* His "collections" are Home's first rail: the channel cards
(`ChannelCard.kt`), drawn from `feed.channels`. In his photo the focused card has lost its brand colour to aurora's
`focusRing` face, and its logo is re-inked dark. His search photo shows the field filled with aurora's `focusRing`
while he types.

**The channel card is a picture in focus (replaces FR-5's *Channel card* line, FR-13's face on it, and FR-5's
DEB-11472 amendment for the card).**

- **At rest it is unchanged:** its brand fill (or `accent` at 28 % over `card` when it has no `brandColor`), its logo in
  its own colours, its watermark and its name.
- **In focus it takes FR-7's look, not a face.** It keeps its brand fill, its logo and its name exactly as they rest: no
  face fill and no re-inking. It draws **one 3 dp line** flush inside its own edge, on its 13 dp corner radius, with no
  gap, no glow and nothing outside the card. The line is permanent and only its alpha moves.
- **It grows 1.10.** The owner offered 1.1 as a suggestion. We take it, because 1.10 is what every picture in a row
  grows (FR-1), so the rail and the rows under it grow alike. The first card grows away from the gutter (FR-1). The
  motion is 150 ms on `EASE` with no spring, and under `LocalReducedMotion` it jumps.
- **The line's shade follows FR-7's amended rule, read from the card's own fill instead of a bitmap.** The fill is known
  from `brandColor` before the card can take focus, so the choice is made once per card and never per frame or per
  focus move. The band is the fill's relative luminance: the mean of its stops' luminance, or of the `accent` wash over
  `card` when there is no `brandColor`. If `focusRing` is under 3 : 1 against it and `ringDeep` contrasts more, the line
  is `ringDeep`. Otherwise it is `focusRing`. The logo is not read, because the line lies on the fill at the card's
  edge.
- **Under a floor, accepted as FR-7 accepts it:** a mid-tone brand fill (luminance about 0.2–0.45) reaches 3 : 1 in
  neither shade. It takes whichever contrasts more, and the 1.10 growth carries the focus.
- **The guide's channel cell is unchanged.** It keeps FR-5's face and the DEB-11472 logo probe. The probe stays where it
  lives. The channel card no longer calls it.
- **The phone and the desktop are unchanged.** FR-9's count still holds, at two looks: the channel card moves from the
  face to the picture answer.
- **Samsung (FR-11).** `.home-channel.focused` loses its `#8e82ff` background and its logo's `brightness(0)` filter.
  It keeps its inline brand colour, takes the tiles' `::after` line (`box-shadow: inset 0 0 0 6px #8e82ff` on the card's
  26 px radius, opacity 0 → 1 over 0.15 s) and grows by `transform: scale(1.1)`. The shade rule is the same, computed
  from the inline brand colour: on a light fill the card takes the existing `.ring-deep` class, `#6b5cff`. It uses
  aurora's literals only, with nothing beyond the Chromium 49 floor.

**The Search page's field is white in focus (replaces FR-4's *search field* and FR-13's *Fields* for that field only).**

- **In focus its face is `#FFFFFF` in every theme,** not the theme's `focusRing`. The field keeps focus while the
  keyboard is up, so this is what the viewer sees the whole time they type. The text, the glyph and the caret are
  `faceInk`. The placeholder is `faceInk` at 60 %, which is 5.2 : 1 on white. The 150 ms ease, the ink's one step at
  the midpoint (FR-13), no growth and nothing outside the face all stay as they are.
- **At rest it is unchanged:** `surfaceVariant`, the text in `text`, the placeholder in `textSecondary`. When focus
  moves down to the results, the field turns back to grey. That is how the viewer sees that the remote has left it.
- **Every other text field** (sign-in, server address) keeps FR-13's `focusRing` face, because the owner named search
  only. *Clear* beside the field keeps its face (FR-3).
- **Samsung (FR-11).** `.search-field.focused` becomes `background: #fff; color: #0a0c13; caret-color: #0a0c13`, with
  its placeholder at `rgba(10,12,19,.6)`.

**Verification (adds to § Verification):**
- `:ravilo-ui:desktopTest`, the channel card on the TV layout:
  - Focused, the pixel at its centre is its brand fill, the same as at rest, and its logo is not tinted.
  - A 3 dp line is inside its edge, its scale is 1.10, and nothing is drawn outside its grown bounds.
  - The shade decision, as a unit test in every theme: a `#FFFFFF` fill takes `ringDeep` in midnight and noir, and a
    near-black fill takes `focusRing`. It is decided once per card.
- `:ravilo-ui:desktopTest`, the search field on the TV layout, one case per theme: focused, it fills `#FFFFFF` with
  `faceInk` text. At rest it is `surfaceVariant`. The sign-in field in focus is still `focusRing`.
- FR-9's source scan stays green.
- A Playwright case on the screen app checks four things. A focused `.home-channel` keeps its inline background, its
  `img` has no filter, its `::after` is at opacity 1 and it is scaled 1.1. A focused `.search-field` is
  `rgb(255, 255, 255)`.
- **QA** photographs two things:
  - Home's rail with a card focused, one dark brand card and one light one, in aurora and midnight.
  - Search with the keyboard up, in every theme the TV offers.

  Both go on a `TV`-type Android TV device (any free one per the board), on Ravilo Web in a wide window after one arrow
  key, and on the lab Tizen emulator.

**Design side:** no round, because the owner said what he wants and both looks already exist (FR-7's line, a white face).
Rannvá brings the TV reference's channel card and search field in line with this FR in the *ONE FOCUS LOOK ON THE TV*
block of `design/ravilo/ravilo.css`.

### FR-15 — Amended 2027-01-01 (DEB-12066): a button is white in focus again

*The owner, on DEB-12066 (2027-01-01), quoting v1.89's release note ("A button in focus fills with the theme's colour
instead of white, with a dark label."): "I changed my opinion on this. The buttons should be white when in focus."* He
named buttons only, as he named the search field only in FR-14, so this FR changes buttons only. Asked whether chips,
tabs and rows should follow, he answered *Just the buttons* (decision `f142d7f4`, 2027-01-01).

**Which stops are buttons.** Exactly the kinds FR-2 lists, and the two that FR-3 and FR-8 draw as FR-2's button:

- every `RaviloButton` on the TV layout, primary, secondary (`GHOST`) and `NEUTRAL`: the title pages' hero row, the More
  menu, Discover's detail page, Home, Apps, TV sign-in, the error retry, and a dialog's *Cancel* and non-destructive
  confirm;
- the buttons drawn outside `RaviloButton` that FR-2 names: the trailer's *Close*, the person page's *More*, and the
  update toast's and install card's buttons;
- the *Surprise me* pill in the bar (FR-3: *as a secondary button*);
- the remote's play circle (FR-8's amendment: *it takes FR-2's primary button*).

**What changes (replaces FR-13's *The face* for these stops only).**

- **In focus the face is the theme's `text`**, as FR-1 wrote it and as `6d312a9b9` (DEB-11327) built it: aurora
  `#F3F4FB`, midnight `#EAFCFF`, noir `#F7F3EA`, graphite `#F2F2F4`. The label, glyph and progress bar are `faceInk`,
  `#0a0c13`, 17.5 : 1 or better. In **Daylight** the face is its dark `text`, `#15171F`, and its `faceInk` is its page
  white, `#FBFBFD`, as DEB-11327 built it: a white face on a white page would show nothing.
- **Everything else on the button stays as it ships:** the resting looks (FR-2's soft fill with no edge,
  `primaryRest`, `surfaceVariant`), the 1.05 growth away from the gutter, the 150 ms on `EASE`, nothing outside the
  face, the 12 dp shadow on a button that stands on a picture, a second line in `faceInk` at full strength, and the
  label's one step at the midpoint (FR-13). The step stays because a white label over a fill that is turning white has
  the same problem FR-13's round found.
- **The destructive button keeps FR-13's red** (*Sign out* and its dialog's confirm): red at 24 % at rest, `#ff6b6b` in
  focus with a `faceInk` label. It never took the theme's colour, so the sentence the owner quoted never described it.

**What does not change.** Every other kind keeps FR-13's `focusRing` face: chips, pills, the top-nav tabs and the
Discover segment, the top bar's round Search button (it sits among the tabs and is drawn as one of them), the text link
*Clear*, list and settings rows, the sign-in and server fields, the See-all tile, the guide's cells, the Studio and
Network plate, and the synopsis block. The search field stays white (FR-14), the channel card and every picture keep
their line (FR-7, FR-14), and the player keeps FR-24 of `a-calmer-video-player-behind-an-experimental-setting.md`. The
phone and the desktop are unchanged. FR-8 still holds: no button rests white or in `focusRing`. FR-9's count still holds,
at two looks: the face, in `text` on a button and the search field and in `focusRing` elsewhere, and the picture line.

**Samsung (FR-11).** The same buttons turn `#fff` with a `#0a0c13` label, as `415627b69` (DEB-11331) drew them:
`.detail-btn::before`'s background, `.auth-button:focus` (split from `.profile-choice`, which is a choice row and keeps
`#8e82ff`), and `.person-more.focused` and `.person-close.focused`. Any other Samsung rule that draws one of the buttons
listed above follows them. Nothing here is beyond the Chromium 49 floor.

**Verification (adds to § Verification).** Each check reads the drawn pixels, not only the colour values (the repository
rule since DEB-11932).

- `:ravilo-ui:desktopTest`, in each of the five themes, after the 150 ms has settled:
  - a focused `RaviloButton` in each of `PRIMARY`, `GHOST` and `NEUTRAL`: a pixel on the face clear of the label is the
    theme's `text`, and a pixel on the label is `faceInk`;
  - a focused `DESTRUCTIVE` button's face pixel is `#ff6b6b`;
  - in the same test, a focused filter chip's face pixel is still the theme's `focusRing`, so the change stays on
    buttons.
- The film title page's hero row, on the TV layout, in aurora and noir: focus each button in turn and read its face
  pixel as the theme's `text`. Nothing is painted outside the grown face.
- The trailer's *Close*, the person page's *More*, the update toast's and install card's buttons, the *Surprise me*
  pill and the remote's play circle, each focused in aurora: its face pixel is `text`.
- The Playwright case on the screen app reads computed colours and painted pixels: a focused `.detail-btn`, `.auth-button`
  and `.person-more` are `rgb(255, 255, 255)` with a `#0a0c13` label. A focused `.tl-chip` and `.profile-choice` are
  still `rgb(142, 130, 255)`.
- **QA** photographs the title page's hero row with focus on each button in turn (Resume or Play, Shuffle or *Another
  one*, My List, the trailer, More), and a genre chip focused on the same page, in aurora and noir. This runs on a
  `TV`-type Android TV device (any free one per the board), on Ravilo Web in a wide window after one arrow key, and on
  the lab Tizen emulator. Each button shows a white face with a dark label, and the chip keeps the theme's colour.

**Design side:** no round: the white button is FR-1's look, already drawn and shipped until v1.88. Rannvá brings the TV
reference's buttons back to the white face in the *ONE FOCUS LOOK ON THE TV* block of `design/ravilo/ravilo.css`, and
`design/SKILL-house.md`'s focus paragraph says which kinds are white.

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
