# The upcoming-episode badge is never cut off · REPORT

The owner's rule (2026-12-28): the badge that says when the next episode comes is **never cut off, in any
language, on any client**. Today's spec (`the-upcoming-badge-names-the-day.md`, FR-5) relied on the
ellipsis, and the ellipsis is the bug. This round finds where the badge goes and what shape it takes so
that it always fits.

Product design, landed under `design/incoming/`. Stand-ins: viewer Eyð, language fo, host `example.net`.
The posters are gradient stand-ins named from the kit's corpus (`fo-data.js` of
`2026-12-28-tv-focus-picture-edge`): Glasberget is the near-white poster and Phantom Circuit the
near-black one. The owner's screenshot on DEB-11489 was not opened into this tree and nothing from it is
drawn. No real title, no filename.

**Files.** `ub-data.js` holds every number and word: surfaces, themes, strings, states, options and
frames. `ub-kit.js` builds the frames, and after layout it marks every badge whose text is still clipped
with a red dashed edge, then writes the count into the frame header. So each picture reports its own
failures. `ub-round.css` holds the tile and badge rules, measured from `Tile.kt` and `screen.css` rather
than from the mockup. `frames.html` renders all 31 frames, and `?set=` / `?id=` pick a subset.
`../../ravilo/ravilo.css` (fonts and reset only) and `../../ravilo/ravilo-data.js` are linked, not copied.

Every frame has `zoom: 2`, so 1 dp is 2 PNG px and the TV frames are the 1920 × 1080 stage.

## The finding that decides it

The measurements are in `ub-widths-measured.png`, taken from the DOM in Sora Bold with the badge's own
6 dp padding and 5 + 4 dp dot:

| | one line | two lines (the day over the code) |
|---|---|---|
| `22. Des • S2026E145`, 10 sp | **124 dp** | 69.5 dp |
| `28. Des • S2026E366`, 10 sp | **127 dp** | 72.5 dp |
| `Skjótt • S12E104`, 10 sp | 104 dp | 54 dp |
| `22. Des • S2026E145`, 11 sp (TV) | **135 dp** | 75 dp |

The widest one-line string is 124–138 dp. The phone's whole poster is 116 dp, with **100 dp inside the
inset**. So no placement holds the longest string on one line on the phone. Not A, not C, not anything
else, short of going below 10 sp (which the brief rules out). **Every option has to break the badge into
two lines somewhere.** The real question is where the badge sits, and whether it breaks *always* or
*only when it must*.

Two more widths the brief's table did not carry:

- **TV, Compact content size.** `UiDensity.COMPACT` scales the poster by 0.82 but leaves the badge
  alone, so a 127 dp poster leaves **81 dp** beside the ✓ at 11 sp. That is the narrowest TV case, not
  the 109 dp in the brief.
- **Samsung** gives a badge 70 % of the tile, which is **108.5 dp**: narrower than the Android TV's
  139 dp. Today it cuts `22. Des • S2026E145` on every tile, ✓ or not (4 of 30 on its sheet).

## The options

`compare-longest-string.png` shows every option with the longest string in the tightest state on each
surface. Below is how many badges each option cut on its five-string sheets:

| | TV | Mac | Phone | Samsung |
|---|---|---|---|---|
| **Today** | 3 / 30 | 6 / 30 | **19 / 35** | 4 / 30 |
| A · its own line | 0 | 0 | 0 | 0 |
| B · two lines when needed | 0 | 0 | 0 | 0 |
| C · a ribbon across the foot | 0 | 0 | 0 | 0 |
| **D · the stacked tag** | 0 | 0 | 0 | 0 |

The zeros come from the sheets' five strings. With a daily show's widest codes (`S2026E366`,
`S2028E388`), **B still cuts beside the ✓ on the phone** (71–72.5 dp in 70 dp). D holds them because its
padding is 4 dp (below).

### D · The stacked tag — recommended

**Always the day over the code.** Same pill, same 10 / 11 sp Bold, same dot; the line break replaces
the `•` separator. The ✓ keeps its corner. Nothing is measured and nothing switches: it is one shape on
all four surfaces. The pill's padding across is **4 dp instead of 6** so that the widest daily-show code
fits beside the ✓ on the phone.

- **What it gives:** it never cuts, and rows stay even, because every badge in a row is the same height
  (B's are not: compare `b-tv-row-aurora.png`). `Tile.kt` and `screen.css` say the same thing in a few
  lines (two block lines in a pill). It is no more of the poster than today's long one-line pill:
  ~34 × 62 dp on the TV, against today's ~20 × 100 dp.
- **What it costs:** on the TV, where a short weekday would fit on one line, the badge is two lines
  anyway. It is a different look from what ships.

### B · Two lines when needed

One line where it fits; otherwise the day goes over the code and the `•` goes. The ✓ keeps its corner.

- **Gives:** on wide tiles the badge looks as it does today.
- **Costs:**
  - The badge changes shape tile by tile, so one row mixes one-line and two-line badges
    (`b-tv-row-aurora.png`: Ley and Hós on one line, 22. Des and Skjótt on two).
  - It has to measure, and that is a real problem on Samsung. Plain CSS can wrap with `flex-wrap`, but
    the pill then stays as wide as its 70 % box instead of hugging the text, and hiding the separator at a
    line break needs the clipped-separator trick.
  - At 6 dp padding it cuts the widest daily codes beside the ✓ on the phone.

### A · Its own line

The badge takes the whole top width; the ✓ moves to bottom-end.

- **Gives:** the one-line badge fits on the TV, Mac and Samsung (139 / 122 / 139 dp).
- **Costs:**
  - On the phone the whole width is still 100 dp, so the long strings break anyway (`a-sheet-phone.png`),
    and A needs B's rule as well.
  - The ✓ goes to the bottom, where a viewer does not look for it, and it now competes with the poster's
    own title art.
  - On Samsung the quality badge sits bottom-right (`screen.css .badge-quality`), so A also has to move
    it to bottom-left, where `Tile.kt` already puts it.

### C · A ribbon across the foot

A full-width accent strip above the progress bar. The top corners keep ✓, NEW and the episode badge.

- **Gives:** the top corners are free, and on Continue the two pills no longer share a row.
- **Costs:**
  - It covers the foot of the poster, which is where a poster's title art usually sits.
  - It pushes the quality badge and the downloaded chip up onto it.
  - On the phone it still breaks into two lines (`c-sheet-phone.png`, the daily show), and a two-line
    ribbon covers a fifth of a 174 dp poster.
  - On the focused TV poster the grown ribbon meets the caption (`c-tv-row-aurora.png`).

## Continue Watching

Continue tiles are always landscape (`HomeScreen.kt:401`): 256 × 144 dp on the TV and the phone, and
236 × 133 dp on the Mac. That leaves room for both pills in every option. The episode badge `S17:E8` is
45.8 dp (49.3 at 11 sp).

- **Today:** the upcoming badge is pushed to top-end and keeps its width.
- **B and D:** the episode badge keeps its width, and the upcoming badge takes the rest of the row,
  top-end, right-aligned. Under D it is a two-line tag, so the two pills differ in shape as well as
  colour.
- **A:** the upcoming badge goes on a second line under `S17:E8`.
- **C:** the upcoming badge goes into the ribbon.

The poster-width Continue the brief imagines does not exist in the code, so the sheets draw the real
landscape tile.

## What may shrink, and what never does

- **The text never goes below 10 sp** (11 sp, 22 stage px, on the TV). D keeps today's sizes exactly.
- **The code is never broken.** `S2026E145` is one line, and D's tag is never narrower than its code.
- **The `•` separator goes** whenever the badge is two lines. The line break says the same thing.
- **The dot stays.** It is what tells the upcoming badge apart from Continue's dark episode pill, and
  line 1 (the day) is never the wider line except for `22. Des`, which still fits.
- **The padding across** goes 6 → 4 dp under D. Nothing else shrinks.

## Narrowest width the recommendation holds

**D holds the longest string at 67–68.5 dp** (`S2028E388` / `S2026E366` at 10 sp with 4 dp padding).
The tightest room on any client is **70 dp**, on the phone grid beside the ✓, which leaves 1.5 dp to
spare. On the TV at Compact (81 dp, 11 sp) it holds at 74 dp. `22. Des • S2026E145` needs 65.5 dp on the
phone and 71 dp on the TV at Compact.

**For the engineer:** 1.5 dp is thin. Compose's text metrics may differ from Chromium's by a percent.
If a 9-character code ever measures over the line in Compose, the fix is the corner row's 6 dp gap, not
the text size.

## The TV, the remote, Samsung

- The badge is not focusable and does not change size on focus. A focused poster grows 1.10 and its
  badges grow with it (answer e: one 3 dp `focusRing` line inside the edge).
- On the grown poster the tag reads as before (`d-tv-row-aurora.png`, `d-tv-row-noir.png`). The grown
  second poster stays inside its own slot: 7.75 dp each side, nowhere near the 48 dp gutter. The first
  poster in a row grows from its left edge (DEB-11329).
- **Samsung** can draw D in plain CSS:

  ```css
  .badge-upcoming { display: inline-block; padding: 6px 8px; }
  .badge-upcoming .w, .badge-upcoming .c { display: block; white-space: nowrap; }
  ```

  It uses no `gap`, no grid and no custom property. The `max-width: 70%` and the ellipsis rules come off
  `.tile-badge` for this badge. The dot (a 10 px circle) is new on Samsung, so the two clients read the
  same.
- Samsung still shows `Skjótt • {code}` rather than the day; that is the separate gap Sjúrður closes in
  the same build. The Samsung sheets draw the day strings, because that is what Samsung will be showing
  when this ships.

## Contrast (measured on the tokens)

| pair | ratio | note |
|---|---|---|
| white label on aurora accent `#7b6ef0` | **3.94** | under 4.5 at 10–11 sp: a shipped gap, unchanged by this round |
| white label on noir accent `#f5b542` (**shipped**) | **1.81** | the shipped badge writes white on every theme; on noir it is unreadable |
| `#08070a` (noir onAccent) on `#f5b542` | 11.07 | what this round draws (house rule: a label on an accent picks its ink per fill) |
| aurora pill vs near-white poster | 3.58 | ≥ 3 : 1 boundary holds |
| aurora pill vs near-white poster, watched-dimmed | **1.35** | the pill's edge melts into a dimmed light poster; the label still reads |
| aurora pill vs near-black poster | 4.93 | |
| noir pill vs near-white poster | **1.65** | the amber pill on a light poster has no edge |
| noir pill vs near-black poster | 10.71 | |
| white ✓ on `#2dd49a` | 1.91 | shipped gap, listed in DEB-5838 |
| episode pill (black 60 %) label over near-white | 6.07 | |

**For Bárður:** the noir ink is a real defect in what ships today, separate from the cut-off: white on
amber is 1.81 : 1. This round draws `onAccent`. Whether that rides with this fix or gets its own FR is
yours to decide. The pill's edge on a light poster (1.35–1.65) is the same problem the focus round found
for the ring; this round does not draw a fix for it.

## Sizes, motion, names

- **Smallest text:** 10 sp (badge, phone/Mac/web, 20 px at 2×) and 11 sp on the TV (22 stage px). Both
  meet the badge floor (TV 20 px). Measured from the DOM in `ub-widths-measured.png`.
- **No targets:** the badge is not interactive.
- **Motion:** none new. The badge grows with its poster's focus growth. Under reduced motion it jumps to
  its end value, as the poster does.
- **Names:** no new control. The screen-reader label stays the tile's (`tileA11yLabel`: title, detail,
  watched). It does not read the badge today; whether it should is out of this round.

## Words

No new strings. D uses `wd.abbr.*`, `date.day_month`, `month.*` and `tile.badge_soon`'s word as shipped,
and stops drawing `tile.badge_upcoming`'s `•`. Under D, **the order of `{when}` and `{label}` comes from
the layout (day above, code below), not from the template**. The template's note says *"Reorder as your
language needs"*. For en, da and fo the day comes first anyway. For a future language that writes the
code first, the template would need a sibling key (`tile.badge_upcoming_order`). That is Bárður's call;
no string is changed here.

## States drawn and skipped

**Drawn:**
- On the sheets, each option on each of the four surfaces with five strings (fo weekday, fo date, fo
  soon with a three-digit episode, fo daily show, en weekday) × upcoming only · + ✓ · + progress ·
  + 4K HDR · Continue · + ✓ + downloaded (phone only).
- A TV Home row (aurora) for every option and for today, and noir for D.
- D on the phone grid (412 dp) and the Mac window (1280 × 720 dp), and today on the phone grid.
- A widths table with 14 strings (en/da/fo, including the two widest daily codes).
- The comparison frame.

**Skipped:**
- midnight and graphite (aurora and noir are the two the brief asked for; noir is the one where the
  accent inverts).
- Light phone skins: the badge sits on artwork, which stays dark.
- Loading, empty, error and offline: a badge has none; the tile's placeholder draws no badge.
- The Chromecast receiver, out of scope.
- A separate directions HTML: `compare-longest-string.png` and this report carry the comparison. Say if
  you want it as a file.

## Dropped from the inputs

Nothing. The brief named no `STATUS.md`, `specs/`, `scripts/` or `CLAUDE.md` input.

## Recommendation

**D · The stacked tag.** Always the day over the code, at today's sizes, with the dot and without the
separator. The pill's padding across is 4 dp. The ✓ keeps its corner.

- **On Continue:** `S17:E8` keeps top-start and the tag sits top-end, right-aligned, in the rest of the
  row.
- **Narrowest width:** the longest string holds at **67–68.5 dp**, against 70 dp, the tightest room on
  any client (phone grid beside the ✓). That is 1.5 dp to spare. The TV holds it at 74 dp of 81 even at
  Compact.
- **One rule on every surface:** `Tile.kt` and `screen.css` both draw two block lines in a pill.

## Fences

Run on the staged directory before the commit: see the commit and the task comment.
