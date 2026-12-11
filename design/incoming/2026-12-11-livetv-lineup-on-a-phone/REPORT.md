# Live TV's channel lineup on a phone — round report

Admin round on **Ravilo · Live TV** (`#/livetv`) at 375 and 412 px, with the shipped page at 1280
beside it. Product design, so it lands under `design/incoming/`. Three options drawn far enough to
choose between; `Live TV Lineup on a Phone - Directions.html` beside this file is the full
directions doc, and `png/` holds all 29 pictures.

## The recommendation: A — a card per channel

**Option A, and not narrowly.** It is the only one of the three that costs *nothing* in Kotlin and
loses *nothing* on the phone:

- **Not one element, class or attribute is added to `renderLineupBody`.** A is one
  `@media (max-width: 640px)` block and nothing else. There is no second renderer, no phone branch,
  and desktop cannot move because nothing it reads has changed. B needs two elements per row plus a
  fold; C needs two wrappers and still loses most of a row.
- **All five row states read without opening anything** — *hidden*, *✦ New since sync*, *No longer
  in Jellyfin*, the radio mark, *no guide* — and so do the number, the logo, the category and the
  type. C shows two of the five; the other three are off the right edge on every row.
- **One tap changes a category.** B costs two (open the channel, then the field); C costs a swipe
  and then a tap in a box that is scrolling under the thumb.
- **It costs height, and the brief already knew that.** 2100 px for nine channels against B's 1148.
  That is the trade, and it is the right one at this scale: an admin lineup is read and edited, not
  scanned for a title, and a list a thumb can work is worth two screens of scroll.

**If height turns out to matter** — a household with forty channels, which is a real lineup — B is
the one to go back to, not C. B's closed line is honest, its editor is roomy (a 279 px name field
against A's 166), and its cost is a fold, not a second page. It is drawn fully here, including row 5
open, so that choice can be made from pictures rather than from this paragraph.

**C is drawn as asked and loses.** Not because it is ugly: because at 375 the table needs 1086 px,
the Channel column starts 225 px into the box, and the three columns that carry the states the brief
requires are off-screen on all nine rows. The cheapest build is the one where every edit begins by
swiping to find the row you are editing.

## Measured `scrollWidth`, per phone frame

Every phone frame: `document.documentElement.scrollWidth` **equals the viewport**. The frames
deliberately do not clip (`.rnd-frame` has no `overflow: hidden`), so an overflow would propagate
and be visible; the readouts are rendered as PNGs of their own, so the numbers are evidence rather
than a claim. Taken *before* the readout element is appended, so the readout cannot pollute what it
reports.

| frame | viewport | `documentElement.scrollWidth` | |
|---|---|---|---|
| `lineup-page-375-top-*` | 375 | **375** | OK |
| `lineup-page-412-top-*` | 412 | **412** | OK |
| `lineup-a-375-*` | 375 | **375** | OK |
| `lineup-a-412-*` | 412 | **412** | OK |
| `lineup-b-375-*` | 375 | **375** | OK |
| `lineup-b-412-*` | 412 | **412** | OK |
| `lineup-b-375-open-*` | 375 | **375** | OK |
| `lineup-c-375-*` | 375 | **375** | OK |
| `lineup-c-412-*` | 412 | **412** | OK |
| `lineup-desktop-1280-*` | 1280 | 1280 (page) — **frame 1032 → 1052** | **shipped overflow, see below** |

Each frame's own `offsetWidth / scrollWidth` is 375/373 and 412/410 (the frame's 1 px border); no
frame has inner overflow at any phone width in either theme.

### The rest of the numbers

| at 375 px | A | B | C |
|---|---|---|---|
| nine channels, lineup card height | 2100 px | **1148 px** (1451 px with row 5 open) | 1079 px |
| one channel | 303 × 172 px | 303 × 77 px | 1084 × 65 px |
| name field | 166 px | 166 px closed, 279 px open | 186 px (starts 225 px off-screen) |
| category field | 145 px | 279 px, in the editor | 231 px, off-screen |
| scroll box | — | — | 303 visible / 1086 content = **3.58 screens** |

At 412 the card inner width is 342 px instead of 305: name 203 px, category 182 px, A's card still
172 px tall; C is 3.19 screens.

Shared, both widths: every lineup text field and select **16 px** and **≥ 44 px tall**; each ▲▼
button **44 × 44**; each filter chip **44 px** tall; the toggle **25 px painted / 45 px hit area**;
the Guide card **337 px at 375, 374 px at 412** (the column), against its shipped inline 340 px.

## The faded hidden row, measured in both themes

Over the row's own surface, with the shipped `.lineup tr.off td { opacity: .5 }`:

| | dark | light |
|---|---|---|
| the name, at `.5` | **4.41:1** | **2.96:1** |
| the muted word *Hidden*, at `.5` | **2.55:1** | **2.08:1** |
| the name, unfaded | 11.84:1 | 15.68:1 |
| the muted word, unfaded | 5.94:1 | 5.47:1 |

**There is no opacity that rescues it.** Raising `.5` to `.62` carries the name (4.72:1 light) and
still leaves *Hidden* at 3.18:1 dark and 2.56:1 light, because the row also carries `--ink-soft`
secondary text that starts at 5.9:1 and has no headroom to give.

So on a phone **a hidden channel is marked, not dimmed**: the fade is dropped in the shared phone
tier and each option says *hidden* with a surface instead — A and B with an unfilled, dashed card,
C with a 3 px left edge on the first cell. Every ink in the lineup then reads at its shipped
contrast at every width. `wf.css:1085`'s fenced `.lineup tr.off.new td { opacity: 1 }` (FR-12) is
untouched and stays load-bearing above 640; below it it becomes redundant rather than wrong, and
what tells a new channel from a merely hidden one there is the badge it already has.

## New strings

- **A — none.** A and C leave the shipped hint exactly as it is: neither changes how ordering works,
  so there is nothing new to say.
- **B — one:** *"Tap a channel to edit it · toggle to show it in Ravilo · ▲▼ and the category are in
  the editor. Hidden channels stay in Jellyfin — they just don't appear on the TV."* Plus the
  editor's field labels *Name*, *Type*, *Category* and its *Done* button.
- **C — one:** *"Swipe the table sideways to reach Category, Guide and Status →"*.

## New class names

All checked against `design/app/wf.css`, `design/app/app.css`, `design/app/*.html` and
`src/wasmJsMain/` before use; none was taken.

| class | option | what it is |
|---|---|---|
| `ltv-guidecard` | **shared** | the Guide card's width — 340 px above 640, the column below it |
| `ltv-gone-say` | **shared** | the *No longer in Jellyfin* badge, phone-only |
| `ltv-ro` | B | the read-only channel name on a closed line |
| `ltv-ed` | B | the open channel's editor row |
| `ltv-edgrid` | B | the editor's column of fields |
| `ltv-edf` | B | one labelled field in the editor |
| `ltv-edrow` | B | the editor's bottom row — order · remove · *Done* |
| `ltv-isopen` | B | the open channel's own line |
| `ltv-hint-desk`, `ltv-hint-phone` | B | the two hint wordings |
| `ltv-scroll` | C | the positioned wrapper carrying the edge fade |
| `ltv-scroll-in` | C | the box that scrolls sideways |
| `ltv-swipe` | C | the line that says which way to swipe |

`rnd-*` and `ltvo-*` are canvas furniture and the option selector. **Both promote to nothing**; every
rule under an `ltvo-` ancestor names its shippable form in a `SHIP AS:` comment beside it.

## Two markup changes all three options need

Neither belongs to any option's cost, and both are drawn in every frame:

1. **The Guide card's width moves to a class.** Shipped it is `style="width:340px"`, and a media
   query cannot answer an inline style without an `!important`, which a round does not hand a
   promotion. `class="card ltv-guidecard"` instead; 340 px above 640, the column below it.
2. **An unavailable channel gains a phone-only badge.** `renderLineupBody` puts *either* the status
   badge *or* the *Remove from layout* button in the Status cell
   (`actions = if (c.unavailable) <button> else statusCellHtml(c)`), so today the only cue that
   Jellyfin has lost a channel is the row's red tint — read on a desktop under a Status heading, and
   on a phone under nothing at all. `<span class="badge bad ltv-gone-say">` before the button,
   `display: none` above 640 so desktop does not move.

## What the pictures found that the brief did not ask for

Five things, each seen only by opening a render. None of them is changed by this round beyond the
phone tier; they are raised for Bárður to route.

1. **The shipped lineup table overflows its card at every desktop width below ~1400 px.** At 1280
   the table needs **1045 px** inside the **922 px** the card has, and the Status column runs off
   the right edge — visible in `lineup-desktop-1280-dark/light.png`, which is the shipped page with
   the brief's own stand-ins. The largest single cause is that `<input>` with no `size` attribute
   asks a table for twenty characters' worth of column **whatever `flex: 1; min-width: 0` says**:
   with `size="4"` on the name fields the same table measures 920 px and fits exactly. Second cause:
   the `<th>` widths disagree with their own content — Type is declared `86px` and its `<select>` is
   `110px` wide plus 20 px of cell padding, so that column is 130 px. The crossover is about a
   1400 px viewport (`1045 + 32 + 248 + 76`), which is most laptops. **Its own row, and a small
   one** — a `size` attribute, or `width: 0` on `.nameinput`, is most of it.
2. **The shipped hidden-row fade fails 4.5:1 in both themes on the desktop too** (the table above).
   This round only fixes it below 640, because desktop does not move. Worth a row.
3. **The Guide card is 1 px wider than the column it sits in at 375** — the shipped inline 340 px
   against a 339 px content column (375 − the 18 px `.app-main2` padding either side). Fixed here
   by the shared `ltv-guidecard` change.
4. **The Guide card's hint renders at full body size.** `<span class="hint">` sits *outside* a
   `.field`, and `wf.css` only styles `.field .hint` — so the sentence *"How often jellystructure
   re-pulls now/next…"* is 16 px `--ink` and is the loudest text in its own card, at every width.
   Clearly visible in `lineup-page-375-top-*.png`. Not changed here: it would move desktop. One
   line to fix, somebody's row.
5. **The hint sentence opens with the word *Drag*** — *"Drag order with ▲▼"* — and nothing drags at
   any width, on a phone or on a desktop. Left exactly as shipped by A and C on purpose (changing it
   is not this question), but it is wrong wherever it is read.

## How it was drawn

- `frames.html`, parameterised: `?w=375|412|1280`, `&opt=top|a|b|c`, `&open=5`. The viewport is the
  parameter that matters — a media query reads the viewport, not the element — so each width is its
  own `render-design.sh` run at the matching `--viewport`, and **one option per run, both themes in
  it**: two frames of the same option at the same width cannot disagree about width, so dark and
  light share a readout, and different options never do.
- `../../app/wf.css` and `../../app/app.css` are **linked, not copied**. Every token, badge, chip,
  toggle, button, radius and face in every picture is the shipped one, and the three faces resolve
  to `design/app/fonts/` with no copy and no network reference of any kind.
- `lineup-round.css` reproduces the page-local `<style>` block from `renderLiveTvFull` character for
  character (section 2) so the 1280 frame is the shipped page, then adds the shared phone tier
  (section 3) and the three options (section 4). Every phone rule is inside the admin's existing
  `@media (max-width: 640px)`; **no third breakpoint** is added anywhere.
- **One canvas concession:** `--blur: none` on every frame. `backdrop-filter` is production CSS
  (`--blur` on every `.card`) and it breaks the screenshot render; `--card-bg` is left at its
  shipped value, so a card here is the shipped translucency over the shipped wash with the blur off.
  The live admin keeps its glass.
- The render commands:

```sh
scripts/render-design.sh --html design/incoming/2026-12-11-livetv-lineup-on-a-phone/frames.html \
  --query '?w=375&opt=a' --viewport 375x2600 --all '.rnd-frame, .rnd-measure'
  … and ?w=375|412 × opt=top|a|b|c, plus ?w=375&opt=b&open=5
  (1280 renders at --viewport 1280x1400, with no &opt=)
```

## Defects the look-at-every-PNG pass caught

Eight, all in the round's own drawing, all fixed before this report; each is recorded in a comment
beside the rule that fixes it, because none of them is visible in the markup and no fence can see
any of them.

1. **Nine cards disagreeing about where their fields start.** Every `<tr>` is its own grid, so A's
   `auto` first column was sized by *that* card's content: the `no guide` badge is 17 px wider than
   `EPG`, and rows 4 and 6 drew their name field, category field and Type select 17 px right of
   every other card's. Fixed with a fixed `68px` column.
2. **`# 1` with a space in it.** The `#` is a `::before` on a flex cell, so the cell's 8 px gap
   landed between the prefix and the number and it read as two things. `gap: 0`.
3. **The unavailable row's wash drawn as four pink blocks.** The shipped `tr.removed td` background
   paints *cells*, and a grid's cells are sized to their content. Found in the light render; in dark
   it is faint enough to miss at 1×. The card carries the wash now; option C keeps both shipped
   rules, because option C keeps the table.
4. **Option B's longest name on a line of its own, below the logo, un-indented.** `.row` wraps at
   this width and a flex line wraps on an item's *content* size, not its minimum: 290 px of channel
   name took its own line. `flex: 1 1 0` on `.ltv-ro`.
5. **Option B's open editor wearing a dashed border** — row 5 is a hidden channel, and `tr.off`'s
   dashed edge carried into the lit line. A dashed box around the thing you are editing reads as a
   drop zone.
6. **Option C's edge fade invisible in the light theme.** It ended in `--bg`, which is the page, not
   the near-white card the table sits on — leaving C with no cue at all that there was more to the
   right, in the one theme where it needs one most. It ends in `--fill` now.
7. **Option C's rows 117 px tall.** `.ord` ships as a column and at 44 × 44 that is 96 px on every
   one of nine rows. Side by side in the table: 65 px rows, and 52 px more width in a box that is
   already 3.4 screens wide.
8. **A `0 × 0 px` tap target in a readout.** `.ord` is hidden on B's closed line and a
   `display: none` element measures zero, which read as a defect rather than as "not on this line".

## Dropped from the round's inputs

Nothing. The brief carried no `STATUS.md`, nothing under `specs/research-reports/`, nothing under
`scripts/`, and no `CLAUDE.md`. It named no phase number and no task id as something the drawing
must carry, and no task id or number appears anywhere in the drawing or in any file name.

Nothing was screenshotted or copied from prod or from the demo instance. Every channel name, number,
category and initials chip is the brief's invented stand-in set, drawn as the shipped initials chip;
no real broadcaster's name or logo appears. The one timezone in the schedule control is `UTC`, a
deliberately neutral stand-in, because the real one names where an instance is.

## Still open, for Bárður

1. **Which option.** A is recommended; the pictures for all three are on the task.
2. **The five findings above** — particularly the desktop overflow, which is a shipped defect at
   every desktop width below about 1400 px and is not this round's to fix.
3. **Whether the shared phone tier lands with whichever option is picked, or separately.** It is
   independent of the choice: the Guide card, the banner, the search field, the filter chips, the
   Source card's readings, the 16 px fields, the 44 px targets and the fade decision are all needed
   whichever of the three is built.
