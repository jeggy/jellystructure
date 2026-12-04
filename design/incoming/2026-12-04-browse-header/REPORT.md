# The browse page's header on one line — round report

Brief: Bárður, 2026-12-04. Source spec: `specs/ravilo/requirements/the-browse-page-header-is-one-line.md`
(`c1ba355af`). Product design round, so it lands under `design/incoming/`.

Three directions, 47 PNGs, every one looked at. Nothing is promoted by this commit.

> **Pruned at adoption, 2026-12-04.** The owner picked *B · Split* and the phone wrap; both were
> promoted by hand into `design/ravilo/ravilo.css` and `design/ravilo/mobile/ravilo-phone.css`, and
> everything this report's *The package* table lists below — the directions doc, the frames, the
> data file, `bh-header.css`, the measurements and the 47 PNGs — was removed in the same commit, as
> `PROCESS.md`'s *The archive and the prune at adoption* says. **Read any of them from commit
> `f0e6bceed`**, which is also what the spec cites.

## The package

| File | What it is |
|---|---|
| `directions.html` | the self-contained directions doc — what is fixed, the three directions, how they compare, every state C holds, decision 2, the strings |
| `frames.html` | the renderer; one frame per invocation, `?opt=`, `?s=`, `?st=`, `?wrap=1` |
| `bh-data.js` | the one array — every string and number in every picture |
| `bh-build.js` | builds one frame |
| `bh-header.css` | **the proposal**: the three directions, all three tiers |
| `bh-today.css` | the shipped three-line header, for comparison only |
| `bh-frames.css` | frame chrome for the render; not part of the proposal |
| `measure.mjs` | the geometry in `measurements.txt` |
| `render-all.sh` | the render loop (a prototype beside its round; the permanent renderer is the engineer's) |
| `png/` | 47 frames |

Commands:

```sh
design/incoming/2026-12-04-browse-header/render-all.sh

docker run --rm -v "$PWD":/work -w /work \
  -v "$HOME/.cache/ms-playwright":/ms-playwright-host -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host \
  -e HOME=/tmp --user "$(id -u):$(id -g)" --network none \
  mcr.microsoft.com/playwright:v1.45.0-noble \
  node design/incoming/2026-12-04-browse-header/measure.mjs
```

## The three directions, and my pick

**A · Lead-in** — `◂ Home › Nordic Noir   24 titles`. The brief's example and the lean.
*Gives:* the least to argue with; two steps of hierarchy and nothing to decode at three metres.
*Costs:* the count stays small grey print — the one number the viewer came for is the smallest
thing on the line.

**B · Split** — title left, `◂ Home · 24 titles` pinned at the right gutter.
*Gives:* one fixed place for the count on every page, aligned with the sort pill below it.
*Costs:* the breadcrumb ends up to the **right** of the title it leads into, and at 1920 the count
is up to 1 700 px from its title — a sofa viewer has to sweep the whole set to pair them.

**C · Set** — `◂ Home │ Nordic Noir │ **24** titles`, between hairline rules, with the count's
numeral in the display face at 34 px and its word quiet at 24 px. **My pick.**
*Gives:* the rules make the three strings one object rather than three to scan; the numeral is the
only one of the three that makes the count legible from the sofa; it keeps the breadcrumb leading
in and the count beside its title.
*Costs:* two more marks on the line than today.

A is the safe fallback if C reads as too much on a real panel — that is a judgement only the TV can
settle, and it is a QA look, not a redraw.

**Decision 2 (the phone's long title): my lean is one line, the title ellipsising** — consistent
with every other client and with FR-4. Flagging the cost plainly: 376 px of content leaves an
ellipsised breadcrumb about two syllables, so on the phone it drops outright rather than
ellipsising, and the one-line phone loses the breadcrumb on exactly the pages where it earns its
place. The wrapping alternative keeps breadcrumb, count and the whole title and spends one line on
the surface with the least height to spare. Both are drawn for all three directions.

## FR by FR, measured

Numbers from `measurements.txt`. TV stage pixels; **the TV stage pixel is the Tizen pixel** — both
are the Android TV dp doubled — so dp is the pixel halved and **FR-7 costs nothing**: every number
carries to `screen.css` unchanged.

**FR-3 — the space comes back.** Identical for all three directions, because all three are one line:

| Page | Today | One line | Saved |
|---|---|---|---|
| A row's *See all* / Discover value | 177.6 px | 103 px | **74.6 px · 37.3 dp** |
| Person page | 216.8 px | 103 px | **113.8 px · 56.9 dp** |
| Movies tab (no breadcrumb) | 138.4 px | 103 px | **35.4 px · 17.7 dp** |

The facet bar moves from y 297.6 to y 223 and the first grid row from y 375.6 to y 301 on a seeded
page. Both the baseline and all three directions use the same 64 px gutter and the same 32 px gap to
the facet bar, so the saving is the removed lines and nothing smuggled in beside them.

**FR-4 — give-way, and a finding.** Drawn in both stages (`-long`, `-long-dropped`): the breadcrumb
ellipsises, then drops, then the title ellipsises; the count is whole in every frame.

The finding is the **right edge**. On a 1920 stage the content box ends at 1856. A and C originally
let the title shrink until the count's last glyph landed *exactly* on 1856 — inside `raviloHPad`, so
not a safe-area break, but with zero optical room against a TV's overscan, which `SKILL-house.md`
calls specifically bad (R205, R250). All three now reserve **24 px (12 dp)** of trailing clearance,
except B, where the cluster is pinned to the gutter on every page by design and moving it would
break its alignment with the sort pill. **That clearance should be in the spec**, not left to the
build: the title's ellipsis point is pulled in so the count keeps 12 dp off the gutter.

**FR-5 — loading does not move the grid.** Holds in all three: block height 103 px and the facet bar
at y 223, loading and loaded alike. The count's box keeps a non-breaking space so the line box is
set by the font in both states and the skeleton is painted inside it.

**FR-6 — every language.** No new string. English, Danish and Faroese drawn on the TV, from the
shipped `browse.titles` / `browse.title_one` lifted key-by-key out of `i18n/*.json`. The singular is
drawn too. Every separator is a glyph or a mark. The facet bar's labels in the Faroese and Danish
frames are the shipped ones as well, so those pictures are real rather than an English bar with a
translated title over it.

**FR-1 contrast, as rendered:** every quiet part 9.48 : 1 on the aurora page colour; C's numeral
17.81 : 1.

## What only the pictures and the measurements showed

Six defects, none of which any fence can see. Listed because this is the lane's one human check.

1. **C's count read `24titles`.** The numeral and the word are set at different sizes, and the
   string's own space, pulled back by a negative margin, closed up entirely. Found at 2×.
2. **My tier class `phone` collided with the production `.phone`.** `ravilo-phone.css` uses it for
   the 412 × 915 device bezel — `height: 915px` and all — so the header inherited the screen's
   height, its grid rows stretched to fill it, and the facet bar and the entire poster grid were
   pushed below the fold. This is the class-collision cost `PROCESS.md` warns is the price of
   linking production CSS instead of copying it, and it is still the right trade: it was a real
   collision found in a real render. Every class this round invents is now namespaced.
3. **The phone frames rendered in the browser's default serif.** `ravilo.css` carries the font
   `@import`; `ravilo-phone.css` does **not** — the phone mockup's fonts come from a `<link>` in its
   host page (`Ravilo Mobile.html`, line 25). `frames.html` now emits the same link for the phone
   surface, answered from `design/app/fonts/` by the renderer.
4. **Three orphan separators, one per direction**, all in the breadcrumb-dropped state: C left a
   hairline rule hanging at the left gutter with nothing to divide; B left its middot leading the
   cluster (`· 132 titles`); and C's phone wrap layout left two rules dangling in the empty space
   under the breadcrumb. All three found by looking, two of them only in the dropped state nobody
   would think to open.
5. **My own measurement lied twice before it was right.** A `Range` reports a text node's
   *unclipped* extent, so the ellipsised title's hidden tail read as the rightmost thing on the line
   and made every long frame look like it overflowed the gutter by 58 px. And my `today` baseline's
   loading box was an `overflow: hidden` inline-block, whose baseline comes from its bottom margin
   edge — it grew the line by 5 px and would have inflated the saving I reported. Both fixed, both
   worth saying out loud: a number from a canvas is only as good as what it actually measured.

## Findings for Bárður, not fixed here

1. **The mockup and the build disagree about this header today.**
   `design/ravilo/ravilo.css` already puts the count to the right of the header block
   (`.browsehead .gridcount { margin-left: auto }`), which is R187 FR-RV-BROWSE1-3 as written — and
   the Compose build never did it, drawing the count as a third line instead. So the reference file
   draws something close to direction **B** today while the product draws the stacked header. The
   `today` frames are the **build**, per the brief's table and the spec's *Today* section.
2. **The mockup's breadcrumb repeats the page title.** `.crumb` draws `◂ Home · <b>Nordic Noir</b>`,
   so the reference header says the title twice — which also sits oddly beside R365 FR-R365-7. Not
   drawn that way here and not a thing this round changes; worth its own row.
3. **The mockup's quiet parts are two stops too dark.** `.crumb` and `.gridcount` in
   `design/ravilo/ravilo.css` are `--ink-dim` — 4.13 : 1 aurora, 4.33 : 1 midnight, 4.58 : 1 noir,
   all under the brief's TV floor. The **product** is fine: the brief's own table gives the quiet
   lines as `textSecondary` / `#AEB4CB`, which is `--ink-soft` at 9.48 : 1. So this is a defect in
   the reference file, not in prod, and it is a one-line fix whenever that file is next opened.
4. **The loading skeleton has no token.** There is no skeleton style anywhere in `design/ravilo/`;
   the shipped one is DEB-6709's, in Compose. I drew it as `--card-2`, which is about 1.4 : 1
   against the page — correct for a placeholder, but at three metres it reads as *nothing there*
   rather than *something coming*. Whether the TV skeleton should be lighter is a real question and
   I have not answered it.
5. **The brief's note about a CSP is out of date.** It says the `ravilo.css` Google Fonts `@import`
   breaks `render-design.sh` on TV frames and needs a `file:`-only CSP in `frames.html`. It does
   not: DEB-2922 made the renderer answer that request from `design/app/fonts/`, and
   `scripts/render-design.sh --help` says so in its own header. No round needs a CSP meta. Worth
   correcting wherever the brief template carries it.

## Scope and inputs

- Nothing from `specs/research-reports/`, `scripts/`, `STATUS.md` or `CLAUDE.md` was in the inputs,
  so nothing was dropped.
- The owner's screenshot on DEB-7398 was read for the problem only. No title, filename or row name
  from it is anywhere in this round. The grid's art is flat CSS gradients with invented names already
  in `design/ravilo/ravilo-data.js` — there is no image file in the round at all, so there is nothing
  that could be mistaken for a capture.
- No phase number and no task id in any drawn file.
- The frames re-declare exactly two things the product gets from its own JavaScript: `#stage`'s
  `translate(-50%, -50%) scale(1)`, and `#fit`'s picker-strip padding. Both are in `bh-frames.css`
  with their reasons. A desktop tier for the chrome *around* the header is there too — the Mac's own
  shell is not this round's subject, so read the Mac frames for the header and nothing else.

## States drawn, and skipped

Drawn: loading, the longest string in both give-way stages, Danish and Faroese, the singular, the
no-breadcrumb page, the person page, and three surfaces.

**Skipped, and reportable as such:** empty, error and offline — the header draws the same line in all
three and none of them is this round's subject; the midnight, noir, graphite and daylight skins — no
direction uses a hardcoded colour or an opacity, so all of them resolve through the skin's own
tokens, but that is an argument and not a picture; and 10-foot focus, because the header is not
focusable and this round adds nothing focusable to it.
