# The TV rests · REPORT

A product-design round: the resting face a TV shows after a few idle minutes on Ravilo, outside the
player. The face is the slideshow and the clock, piece B of the spec. Piece A is the idle timer, letting go of the screen and waking
on any key, and it draws nothing. TV frames only.

**Files.** `TV Rests - Directions.html` (the page to read) · `frames.html` + `tr-round.css` (every
still; links `../../ravilo/ravilo.css` for the fonts and aurora tokens, copies nothing) · `png/` (15
stills, `tv-rests-<direction>-<nn>-<state>.png`).

**Stage.** 1920 × 1080, 1 dp = 2 px, aurora. The TV edge is 48 dp (96 px), and nothing that stays on screen crosses it. The
artwork is painted stand-ins, named after titles in `ravilo-data.js` (*Nordvest*, *Midnight Sun
Patrol*, *Havets Hjarta*, *Hraðar Ljós*, *Iron Veil*). *Nordvest* and *Hraðar Ljós* stand for a title with a
logo image (drawn as a letter-spaced wordmark), and the others for a title with no logo (its name in Space
Grotesk). The clock is 24 h `HH:mm`, the same as the app bar's `ClockDisplay`.

Each direction has five states: **01 first** (the first picture, with the any-button hint for 5 s), **02 mid**
(halfway through a 3 s cross-fade, with the outgoing picture still pushed in), **03 fallback** (nothing loaded:
offline, or every picture failed), **04 clock in a corner**, and **05 clock drifting** (the same picture with
the path drawn as a pink annotation that is not on screen).

## What all three share

- **Pictures.** Backdrops Home already holds. Each one holds for 20 s with a slow push-in (scale 1.00 → 1.08)
  and a 3 s cross-fade to the next.
- **A title with no backdrop, or a backdrop that fails to load, is skipped, never shown as a gap.**
  The next picture is already loaded before the cross-fade starts. A poster is never stretched to fill
  the screen.
- **Nothing loaded at all.** The face shows the skin's own dark field, two soft colour pools moving slowly, and the clock. There is no error text, because nothing is wrong that the viewer needs to fix.
- **The hint.** "Any button takes you back" shows for the first 5 s of a rest and then fades. It is the only new
  string besides the date line.
- **OLED.** No element keeps its pixels for long. The pictures move all the time. The clock is never
  full white (60–84 % ink). In every drift mode the clock moves at ≤ 1 px per 2 s, slower than
  the eye can follow.

## The directions

- **A · Gallery (recommended, with the clock drifting).** The picture is almost untouched (90 % brightness). A small clock
  with the date line sits on a soft local shade, and the title's logo sits small and dim at low left.
  *Gives:* the library is the picture, and the clock reads like a watermark. *Costs:* the most light on an OLED
  overnight. The logo stays in one place for the 20 s a picture holds, then changes with the picture.
  - corner: top-right, fixed (04).
  - drift: a 12-min loop across the top band, never below the upper third, so it stays off the logo (05).
- **B · Caption.** A dark floor under the picture holds the title large with "Film · 2021" under it, and the clock on
  the same baseline at the right. *Gives:* the most "what is this" of the three, like a magazine cover. *Costs:*
  the floor is a fixed dark band and the caption is a big bright word. Its drift is only a ±48 / ±32 px wander
  of the whole band, the smallest move of the three, so it is the weakest on OLED.
  - corner: the caption band fixed (04).
  - drift: the band wanders inside the dashed box over 20 min, never past the 48 dp edge (05).
- **C · Night clock.** The picture is dimmed to 40 % under a vignette, the clock is 200 px light weight, and there are no titles.
  *Gives:* the kindest face to an OLED and to a dark bedroom, and it reads as a clock from across the room. *Costs:* the
  artwork becomes mood, not the subject. It is closer to a bedside clock than to a gallery.
  - corner: low left, fixed (04).
  - drift: a 30-min loop over the whole screen (05).

**Why A with drift.** The owner's pitch is artwork from the library, and A is the only direction where the
picture leads. A fixed corner is the exact OLED failure the brief names, so the corner variant is drawn for
the comparison and is not part of the recommendation. A fixed corner that hops every few minutes is a visible jump. The drift
stays out of the way: it keeps to the top band, so neither it nor the logo covers the middle of the picture.

**One combination is worth knowing about.** C's dimming can be **A's night mode** instead of a direction of its own:
A all evening, then C's 40 % dim from a set hour. That is an extra setting and an extra rule, so it is
not drawn here. It would be a later piece if the owner wants it.

## What only the PNGs showed

- The first B render put the caption at the 48 dp edge with the drift going *outward*, so a −30 px moment
  sat inside the TV's overscan (66 px). The band now rests 24 dp in and drifts inside the edge.
- The first A drift loop was too short vertically: two clock positions overlapped each other. It is now a
  wider loop.
- A painted stand-in's window lights covered the sky as well as the buildings (an artefact of the
  stand-in, not the design). Fixed.

## Open for Bárður

1. **The pick:** A, B or C, and corner or drift. My recommendation is A with drift.
2. **Date line, yes or no.** It is drawn in all three. Without it the face is the time alone.
3. **Title logos.** The brief says "maybe". The drawing assumes the logo when the title has one, and the
   name in type when it does not. Whether Home's store carries logo URLs today is for Gunnar to
   confirm. If it does not, A and B fall back to the name in type, which every frame already shows
   working.
4. **Fonts.** The house fonts are Sora 300–700 only. The clock uses 300. A lighter weight would need a new
   font file, and that is not proposed.
5. **The brief named no stand-in data and no constitution excerpts.** I used the existing corpus titles and
   the TV edge from the Kotlin. No constitution conflict found.

## New strings (drafts — the shipped `i18n/*.json` wins)

| key (suggested) | en | da | fo |
|---|---|---|---|
| `rest.hint` | Any button takes you back | Tryk på en knap for at komme tilbage | Trýst á ein knøtt fyri at koma aftur |
| `rest.date` | `EEEE d MMMM` (Tuesday 22 December) | tirsdag 22. december | týsdagur 22. desember |

The Faroese text is a draft for a native reader.
