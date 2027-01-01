# A shade is proven by what it draws, not by the numbers it is drawn from

Task: DEB-11932

## The ask

The owner, on DEB-11932 (2027-01-01), about DEB-11934: *"DEB-11934 should be considered a major bug and we should be
careful in the future, so this kind of small bug which has huge consequences on the user experience should not happen."*

**What happened.** DEB-11753 (`6bff990a6`, 2026-12-31) made the new player's bottom shade a shelf whose depth differs
by theme (`a-calmer-video-player-behind-an-experimental-setting.md`, FR-24). `calmShelfBrush` reversed a list that was
already in the right order, so its colour stops reached Skia in descending order. Skia pins each position to be no less
than the one before, so every stop lands at the end, and it pads the rest with the first colour. On every surface the
calm chrome draws on, the soft shelf became a flat 82 % black box 300 dp tall, with a hard top edge. It shipped in
v1.89. The owner photographed it on his TV.

**Why nothing caught it.**
- **The test checked the numbers, not the picture.** `PlayerCalmColourFocusTest` checks `calmShelfAlphaAt`, the table the
  brush is built from. Every one of those assertions was true, and no test drew the brush.
- **Stop order is unchecked.** Compose passes `colorStops` to Skia unchecked, so a list in the wrong order is not an
  error anywhere. It is simply a different picture.
- **The on-device check never ran before the release.** The QA row for DEB-11753 (DEB-11763) was still `todo` when v1.89
  was cut, because the new player sits behind an experimental switch. That gate is Tróndur's, and it is raised with him
  on its own row. It is not part of this spec.

## Scope

- **Applies to** `ravilo-ui`, every layout. Tests and one shared helper; no viewer-visible change (the fix itself is
  DEB-11934).
- **No wire change, no new string, no new dependency.**

## Requirements

### FR-1 — Computed stops go through one helper that orders them

A gradient whose stops are **computed** in code (from a table, a theme, a measured fraction) builds them through one
helper in `ravilo-ui/.../theme/` (for example `orderedStops(…)`). The helper sorts by position, clamps to 0..1 and
returns the array `colorStops` takes. Order is then correct by construction, and a reversed or shuffled list draws
what it describes.

- **Today's computed sites:** `calmShelfBrush` (`PlayerCalmFocus.kt`) and the compact detail floor (`HeroScrims.kt`,
  `detailFloorStops`). Both go through the helper.
- **Not the channel card's brand fill** (`ChannelCard.kt`, `parseBrandFill`). It reproduces an authored CSS
  `linear-gradient`, and CSS's own rule for an out-of-order stop is the same clamp Skia applies. Sorting would draw
  something other than what the CSS says. It keeps its stops as parsed, with a comment that says why.
- A literal `arrayOf(0f to …, 0.28f to …, 1f to …)` with positions written in order needs no helper.

### FR-2 — A guard keeps FR-1 true

`scripts/check-gradient-stops.sh` fails on any `colorStops =` in `ravilo-ui/src` whose argument is neither a literal
`arrayOf(` nor the FR-1 helper, unless the line carries `// stops: authored CSS` (the channel card's one exception). It
also fails on a literal `arrayOf(` whose numeric positions are not in ascending order. It is listed in
`scripts/pre-push-checks.sh` without the `slow` flag, so the pre-push hook and CI both run it. It is written the way the house guards are (see
`check-theme-whites.sh`).

### FR-3 — Every full-width shade has a test that reads its pixels

For each full-width shade Ravilo draws over a picture, a `:ravilo-ui:desktopTest` draws it alone over plain white at
the TV's 960 × 540 dp and reads one column of pixels from top to bottom:

- **Which shades:**
  - the new player's top shade, its bottom shelf in every theme, and its pause wash (`PlayerCalmChrome.kt`);
  - the handset player's top and bottom shades (`PlayerHandsetChrome.kt`);
  - the old player's dim scrim and its episode-card scrim (`PlayerScreen.kt`);
  - the hero and detail scrims (`HeroScrims.kt`), light and dark.
- **No hard edge:** no two rows 1 dp apart differ by more than **8 of 255** on the grey level. The steepest intended
  ramp today, aurora's shelf from 210 to 180 dp, is about 1.5 levels per dp. DEB-11934's bug was a step of about 209
  in one row. A shade whose spec draws an intended edge names it, and the test skips that one row.
- **The spec's own numbers, read from pixels:** where a spec gives a shade a value at a height (FR-24's shelf: clear at
  300 dp, the theme's value at 117 dp, 82 % at the foot), the test reads that pixel and compares it within 2 %. This
  replaces nothing: the table tests (`calmShelfAlphaAt`) stay.

### FR-4 — The rule, written down where an engineer reads it

`CLAUDE.md` gains one line under *The rules that matter*, landed with this spec: a change to what the screen draws is
proven by a test that reads the drawn pixels, not only the numbers it is drawn from. It links this spec. The review of a piece that changes a
shade, a scrim, a gradient or a focus look checks that test is there.

## Build order

One piece. It lands after DEB-11934, whose fix it protects, and DEB-11934's own pixel test counts as the first FR-3
case.

## Verification

- `scripts/check-gradient-stops.sh` passes on `main`. Fed a copy of `PlayerCalmFocus.kt` with the `.reversed()` put
  back and the helper removed, it fails.
- The FR-3 tests pass on `main`. With `calmShelfBrush`'s `.reversed()` restored and the FR-1 helper bypassed, the
  shelf's no-hard-edge case fails. This is checked once by hand while building, and the commit message says so.
- `FocusRecompositionTest` and the existing player tests stay green.
