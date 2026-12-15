# The person page as a profile — round report

Brief: Bárður, 2026-12-14 (DEB-8656). Source spec:
`specs/ravilo/requirements/the-person-page-shows-who-they-are.md` (`c51a56a31`).
**Product design round**, so it lands under `design/incoming/`.

Three TV directions, two phone directions, Tizen and one desktop frame. **49 PNGs, every one
looked at.** Nothing is promoted by this commit.

> **Pruned at adoption, 2026-12-15.** The owner picked *C · Header photo* on the TV, with the photo
> as a **2:3 portrait** (70 × 104 px, 8 px corners: the circle's box at the circle's height), and
> *P2 · Compact* on the phone. Both were promoted by hand: C's line and its opened panel into
> `design/ravilo/ravilo.css` and the person mode of `design/ravilo/ravilo-browse.js` (its strings in
> `ravilo-i18n.js`), and P2 with its sheet into `design/ravilo/mobile/ravilo-phone.css`. The archive
> draws no Tizen surface, so the Tizen flat treatment is written down beside the TV rules rather
> than drawn. Everything this report's *The package* table lists below — the directions doc, the
> frames, the data file, `pp-round.css`, the measurements and the 49 PNGs — was removed in the same
> commit, as `PROCESS.md`'s *The archive and the prune at adoption* says. **Read any of them from
> commit `b0dc4dc9e`**, which is also what the spec and the build slices cite. A and P1 were not
> picked and leave with the prune.

## My pick

**A · Collapsing band, with P1 · Photo band on the phone, and the photo as a 2:3 portrait.**

| | Gives | Costs |
|---|---|---|
| **A · Collapsing band** *(my pick, and the brief's lean)* | The whole profile on arrival **and** the first poster row on screen at the same time — the only direction that does both; all 309 px come back the moment the viewer browses. | One moving part, 220 ms, which is the only thing here that can be got wrong on a slow panel. |
| **B · Side column** | Costs the first grid row nothing, ever, and the profile stays readable while browsing. | Spends two of six columns on the profile **permanently**, on every person page — against an ask that was for the header to take *less* room. The page's top-left is empty, which no other page does. |
| **C · Header photo** | 65 px, one line, no motion, nothing new to build. | It is not a profile view. Everything that distinguishes one person from another is behind a control, so a dead person with no biography looks identical to a working actor. |
| **P1 · Photo band** *(my pick, and the lean)* | It is the "nice profile view" that was asked for. | 500 px of a 915 px screen before the facet bar — paid once, on the first scroll. |
| **P2 · Compact** | Twice as much library on the first screen (grid at y 414 against y 827). | A 96 dp thumbnail beside two lines of grey is a list row, not a profile. |
| **Decision 3 — portrait or circle** | **Portrait.** The circle is already what the cast face is; a 2:3 portrait is what makes the page read as a profile rather than as a bigger avatar. `person-profile-a-arrival-circle.png` is the circle, drawn beside it so the difference is a picture and not an argument. | — |

## The package

| File | What it is |
|---|---|
| `directions.html` | the self-contained directions doc — what is fixed, the five directions, how they compare, every state A + P1 holds, the decided rows, the strings |
| `pp-data.js` | **the one array** — every string, date and px in every picture |
| `pp-kit.js` | the builders: the portrait, the fallback, the cluster, the facts, the grid, the Seerr row |
| `pp-round.css` | the proposal; every class `pp-` prefixed except where a frame reuses a shipped one |
| `frames-tv.html` · `pp-tv.js` | the 31 TV and Tizen frames |
| `frames-phone.html` · `pp-phone.js` | the 17 phone frames (`?theme=light` renders the two light ones) |
| `frames-desktop.html` · `pp-desktop.js` | the one 1280 × 800 frame inside the real window shell |
| `measure.mjs` → `measurements.txt` | the geometry, measured rather than asserted |
| `render-all.sh` | the render loop — a prototype beside its round; the permanent renderer is the engineer's |
| `png/` | 49 frames |

```sh
design/incoming/2026-12-14-person-profile/render-all.sh
```

## FR by FR, measured

Numbers from `measurements.txt`, in TV stage px. **The TV stage px is the Tizen px** and both are
the Android TV dp doubled, so dp is the px halved and **FR-5's Tizen clause costs nothing** — every
number carries to `screen.css` unchanged.

**The baseline.** `design/ravilo/ravilo.css` draws a 92 px app bar; the shipped bar is 60 dp
(120 px) and DEB-7398 measured this page against 120. These frames draw the **product**: app bar
120, header block y 120 → 223, facet bar y 223, first grid row y 301.

**FR-5 — the TV, on arrival.**

| | Facet bar | First grid row | Row 1 bottom | Cost over DEB-7398 | Grid columns |
|---|---|---|---|---|---|
| Shipped today | y 223 | y 301 | — | — | 6 × 279 |
| **A** | y 532 | y 610 | y 1061 | 309 px, only while focus is on row 1 | 6 × 279 |
| **B** | y 223 | y 301 | y 757 | 0 px vertically; **2 of 6 columns, always** | 4 × 282 |
| **C** | y 288 | y 366 | y 817 | 65 px, always | 6 × 279 |

A does better than the FR asks: not only the *top* of the first row is on screen but the whole row,
its labels included, ending at y 1061 of 1080.

**FR-5 — A collapsed is DEB-7398's header, to the pixel.** Facet bar y 223, grid y 301, with a
64 px round photo *inside* the existing 71 px line box, so the line's height does not change.

**FR-4 — the profile never moves the grid.** The facet bar's y in every A state —
loading, arrived, failed, died, no photo — is **532**, identically. On the phone every P1 state is
**767** and every P2 state **354**. A gets this free (the band's height comes from the photo, not
the text); **the phone has to be told**, and that is the round's one substantive layout decision
beyond the look — see *Open for Bárður*, 1.

**FR-7 / the strings.** Three, in all three languages, drawn on the TV and the phone. *More* is
**not a new word**: it is the shipped `music.more` / `music.less`. The facet bar, the sort and the
count in the Danish and Faroese frames are the shipped strings lifted key by key out of
`i18n/*.json`, so those pictures are real pages rather than an English frame with a translated name
over it. Months are tabled in `pp-data.js`: **Chromium has no Faroese locale** and
`toLocaleDateString` falls back to English in silence.

**FR-1 contrast, as rendered on the aurora page colour:** name and *More* 17.81 : 1; cluster, facts
and biography 9.48 : 1. The loading skeleton's fill is 1.21 : 1 — correct for a placeholder, and
the same reservation the 2026-12-04 round raised: at three metres it reads as *nothing there*
rather than *something coming*. There is still no skeleton token anywhere in `design/ravilo/`.

**Safe area.** Zero text nodes outside the 64 px gutter in any of the 31 TV frames; zero nodes
outside the screen in any of the 17 phone frames. Two measured exceptions, both about the
**shipped** focus treatment rather than this round's drawing — see *Findings for Bárður*, 1.

## What only the pictures and the measurements showed

Eleven, none of which any fence can see. This is the lane's one human check and it paid again.

1. **The whole TV grid rendered at 210 px columns in a 1792 px row.** `ravilo.css:1098` gives
   `.tile.poster` `flex: 0 0 210px`, and in a flex row **the flex-basis beats an inline `width`
   outright**. The markup said 279 and the picture said 210. Fixed by using the shipped
   `.grid-row > .tile.poster` exactly as it ships, which sizes columns with `flex: 1 1 0` and a
   `max-width` cap. *Carry this to the build: a direction that wants another column count changes
   the cap, never the width.*
2. **The quiet cluster read `◂ Nordvest·Detective·24 titles`, in three different sizes.**
   `ravilo.css`'s spacing and size rules for the cluster are scoped to `.browsehead`, which A and B
   draw the cluster *outside*. Without the mirror rules the breadcrumb came out at 19 px, the count
   at 18 and the role at 26, with no space around either `·`.
3. **The "light theme" phone frames came out dark.** `ravilo-phone.css` declares its themes on
   `html[data-skin]` / `html[data-appearance]`, so the wrapper `<div>` carrying those attributes got
   nothing at all. Nothing in the file names would have said so. The light frames are now their own
   render of the page with the attributes on the document (`?theme=light`).
4. **The opened biography was clipped mid-sentence** against a `max-height`, in the one view whose
   whole job is to show the text *whole* — the same shape as the round-9 dialog that cut its own
   ninth feature off. The panel now fits the 1 400-character stand-in entire; a longer one scrolls
   and `Close` keeps the panel's foot.
5. **FR-4 was broken on the phone, by 57 px**, and only the measurement showed it: loading 694,
   arrived 751.5, failed 617. Fixed with a reserved 150 px box — and then **still** broken by 8 px,
   because the first child's `margin-top` *collapsed out of* the reserve. Three rounds of raising
   `min-height` moved both states together and never closed the gap; `display: flow-root` did. The
   box was never the problem.
6. **The mid-transition frame was the open state at 45 % opacity** and read as a rendering accident,
   not a motion. It is now a real interpolation: band height, photo box, corner radius, name size
   and grid y are each the midpoint of the two end states.
7. **`More` was drawn on Jónas Hjalmarsson's page**, whose one-sentence biography is fully on
   screen. A *More* that opens the same sentence again is a dead control at three metres. It is now
   drawn only when the clamp actually cuts the text.
8. **B put `More` below the fold.** With the photo leading the column the name sat 750 px down the
   screen and the profile's only focus stop was off-screen entirely. The name now leads the column.
9. **A focused `More` at the gutter painted 7 px outside `raviloHPad`** in B, where the column
   starts at the gutter — the thing `SKILL-house.md` calls specifically bad against overscan. It
   grows from its left edge now instead of symmetrically.
10. **The Seerr row's posters had no styling at all** — the box rules were written as
    `.pp-phgrid .pp-pa`, so in the Seerr track every title spilled outside its tile and the `Seerr`
    tag wrapped under its own heading (`.seerrtag` is a TV class and the phone page does not link
    that file). Also: the Seerr frame was unscrolled, so a row 1 472 px down showed nothing at all.
11. **The expanded phone biography ran all four paragraphs into one wall** — the breaks were in the
    markup and nowhere in the picture.

Two more, smaller: the first render clipped the band into the grid (the stage is a flex column and
the page is taller than 1080 — every child needs `flex: none`); and the phone band at 300 px
cover-cropped a 2:3 portrait down to a head on a stalk, which is why the band is 500 px.

## Findings for Bárður, not fixed here

1. **The focused Sort pill paints outside the gutter on every browse page today.** Measured:
   `.fsort.focused` reaches **x 1868.7** against the 1856 px limit — 12.7 px outside — because
   `margin-left: auto` pins it to `raviloHPad` and the shipped focus treatment is
   `scale(1.05)` plus a 4 px ring. The first facet pill does the same at the left edge. This is not
   this round's doing and not this round's surface; it is the same defect class as 9 above, and it
   is on the page in `person-profile-a-focus-sort.png` and `-a-focus-facet.png`. Worth its own row.
2. **The cast face draws two initials; FR-1 says one.** `ravilo-app.js:628` draws
   `R.initials(name)` — *JH* — while FR-1 says the photo's box gets "their initial". The frames draw
   one letter, as the spec says. If the two are meant to match, one of them needs a line.
3. **The brief's grid arithmetic is two short.** It asks for the lead eight titles "then the rest of
   the 24 from `pool.nordic`/`pool.drama`"; those pools hold 20 between them. The last four come
   from `pool.scifi` in its own order — the same corpus file, and the pool the brief itself takes
   *Drift 7* from.
4. **The brief gives data set 5 no dates, no place and no biography.** Those are drawn empty rather
   than invented, which makes that frame a second *no facts* state as well as the longest-string
   one. If the owner should see a long name *with* a full profile, that is one line back to me.
5. **Tizen cannot use `aspect-ratio`.** These frames get the 2:3 poster from `ravilo.css`, which is
   today's Chromium. `screen.css` on Chromium 47–56 needs the percentage-padding form, and the
   band's heights in px. Nothing else in the picked direction needs anything Tizen lacks: no blur,
   no `backdrop-filter`, no mask, no `aspect-ratio` of mine, and the one circle is a
   `border-radius`.
6. **A wrapped cluster on a 360 px phone starts its second line with `·`.** Each separator now
   travels with the part that follows it, so none can dangle at the end of a line (the 2026-12-04
   round's orphan-separator defect, which this round had too). The trade is a leading `·` on the
   wrapped line. It never dangles; it is visible in `person-profile-p1-longest-360.png`.

## Open for Bárður, before the owner's card

1. **FR-2 and FR-4 pull in opposite directions on the phone, and the pick has to say which wins.**
   FR-2: "a fact TMDB does not have leaves **no gap**". FR-4: the space the facts and the biography
   take "does not depend on whether the answer has arrived". On the TV there is no conflict — A's
   band is as tall as its photo either way. On the phone there is: holding FR-4 means reserving
   150 px under the band in **every** state, so a person with no biography and no dates leaves that
   much blank (`person-profile-p1-died.png`, `-p1-failed.png`, `-p1-longest-412.png`). I have drawn
   FR-4's reading, because it is the one FR-4 states in so many words and because a grid that jumps
   when an answer lands is the thing the FR exists to stop. If the owner would rather the phone
   settle to its natural height once the answer is in, that is a different pick and a dated
   amendment, not a redraw.

## Scope and inputs

- Nothing from `specs/research-reports/`, `scripts/`, `STATUS.md` or `CLAUDE.md` was in the inputs,
  so nothing was dropped.
- **No phase number and no task id in any drawn file.**
- **No photograph of anybody, and no picture taken from the web.** The three portraits are SVG
  silhouettes on tonal gradients, drawn in `pp-kit.js` from three palettes in `pp-data.js`. There is
  **no image file in this round at all** — every poster is a CSS gradient from the corpus's own
  colour hash — so there is nothing here that could be mistaken for a capture.
- The people are the brief's five; Sigrun Restorff and Marin Klett are already in the mockup's own
  `PEOPLE` list (`ravilo-browse.js:38`), so the corpus does not drift. The titles are
  `design/ravilo/ravilo-data.js`'s invented pools. The owner's phone screenshot on DEB-8652 was read
  for the problem only; nothing from it is anywhere in this round.
- **Two network references, both read before landing**, both the Google Fonts `<link>` that the
  shipped mockup host pages already carry (`Ravilo Mobile.html` line 25, `Ravilo Desktop.html`
  line 7): `frames-phone.html` and `frames-desktop.html` need it because `ravilo-phone.css` and
  `desktop-directions.css` carry no font `@import` of their own, and `render-design.sh` answers it
  from `design/app/fonts/` (DEB-2922). `frames-tv.html` has none — `ravilo.css` carries its own.
  A mockup that loads Google Fonts lands as received; no production file gains one. No other
  `http` literal, no IP literal, no hostname but `fonts.googleapis.com` and the pinned
  `mcr.microsoft.com` Playwright image, and none of `passkey` / `announce` / `api_key` / `token=`.
- The frames re-declare two things the product gets from its own JavaScript, both with their reasons
  in `pp-round.css`: the 120 px app bar (the mockup's `.appbar` has drifted to 92), and the desktop
  shell's three `backdrop-filter` surfaces drawn flat, because a canvas may not carry one. **The
  live desktop keeps its glass.**

## States drawn, and skipped

**Drawn:** loading; arrival beside loading as an FR-4 proof; failed / older server / nothing known;
all five data sets; the long biography opened whole; the longest name at 1920, 412 and 360; Danish
and Faroese; the singular count; 10-foot focus on every focusable in every TV frame (a poster, a
facet pill, the Sort pill, *More*, and the view's *Close*); the light phone theme for both phone
directions; the Seerr overflow row; Tizen arrival, collapsed and the biography view; and the
desktop at 1280 × 800.

**Skipped, and reportable as such:** **empty** — a person page always carries at least the title the
viewer came from, so its grid is never empty, and the empty case here is the *facts*, which is data
set 4; **offline** — FR-6 leaves the page's own offline behaviour unchanged and this round adds
nothing to it; **the midnight, noir, graphite and daylight TV skins** — nothing this round draws
carries a hardcoded colour or an opacity, so every value resolves through the skin's own tokens, but
that is an argument and not a picture, and a QA look at noir (which inverts the accent to amber) is
cheaper than four more frames.
