# The phone's primary button, not full width — round 4

Product design, small. The owner picked round 3's phone as drawn, but not its gutter-to-gutter primary
button. This round draws only that button's width and placement. Everything else on the page is round 3's
page as picked: aurora, with Nordvest and Cannery Lights.

> **Pruned at adoption, 2026-12-22.** The owner picked **B** (decision `5fcbecb2` on DEB-10128). B's line, its
> two-line fallback and the minutes line were promoted by hand into `design/ravilo/mobile/ravilo-phone.css`
> (DEB-10131) as `.dpline`, `.dpri`, `.dpri.two`, `.dpib` and `.dmins`, replacing the full-width `.dpri` and the
> worded `.dirow`/`.dib`; the film's Download in its five states is `.dpib.dl`, drawn on DEB-10131's strip. A's
> and C's rules were not promoted. Every source file and PNG this report names was removed in the same commit;
> the PNGs are on DEB-10128. **Read any of them from commit `bf4e0c92b`.**

## What is here

- **14 PNGs** in `png/`, named `title-page-phone-primary-<nn>-<direction>-<state>.png` and rendered at 2×.
  The command is
  `scripts/render-design.sh --html design/incoming/2026-12-22-title-page-phone-primary/frames.html --viewport 412x915 --scale 2 --all '#frames > *' --prefix title-page-phone-`.
- **The kit.** Round 2 and round 3 were pruned to their REPORT.md when they were adopted (`fe5d3e75e`). Their
  six kit files are **restored unchanged** beside this round:
  - from `e7042b2bd`: `tp-data.js`, `tp-kit.js`, `tp-phone.css`;
  - from `a8ec5829c`: `dl-data.js`, `dl-phone.js`, `dl-phone.css`.

  Frame 01 is therefore round 3's frame 3, byte for byte.
- **This round's own files:**
  - `primary.js` builds round 3's page with the kit's own builder, then rearranges only the primary button
    and the icon row. It also runs the label rules after layout, once Sora has loaded, and measures the
    DOM.
  - `primary.css` holds the three directions and the canvas strip. It loads last.
  - `frames.html` links `design/ravilo/mobile/ravilo-phone.css` and `flags.css`; it does not copy them.

| # | file | what it shows |
|---|---|---|
| 01 | `01-round3-as-picked` | Round 3's frame 3, unchanged: the series resuming, 412 dp, with today's full-width button. This is the comparison. |
| 02 | `02-a-series-resuming` | A, series resuming, 412 dp. |
| 03 | `03-a-series-resuming-360-da` | A, 360 dp, Danish, with the longest label. |
| 04 | `04-a-film-play` | A, the film at *Play*, 412 dp, downloads allowed (four icons). |
| 05 | `05-b-series-resuming` | B, series resuming, 412 dp. |
| 06 | `06-b-series-resuming-360-da` | B, 360 dp, Danish. |
| 07 | `07-b-film-play` | B, the film at *Play*, 412 dp, downloads allowed. |
| 08 | `08-b-more-sheet` | B, with More opened, to show where Trailer has gone. |
| 09 | `09-c-series-resuming` | C, series resuming, 412 dp. |
| 10 | `10-c-series-resuming-360-da` | C, 360 dp, Danish. |
| 11 | `11-c-film-play` | C, the film at *Play*, 412 dp, downloads allowed. |
| 12–14 | `12-a-widths`, `13-b-widths`, `14-c-widths` | Each direction's button alone, in ten states: shortest and longest labels, 412 and 360 dp, en, da and fo. The film resuming and a finished series are included as well. Each row shows the button's width as measured from the DOM, and whether its label fits. |

## The three directions

### A — the button hugs its label, at the left gutter (recommended)

- The button is as wide as its label: padding of 20 dp before the icon and 24 dp after the label.
- It is never narrower than 168 dp, so *Play* is not a stub.
- **The cap.** Past 248 dp the minutes leave the button. 248 dp is two thirds of the 412 dp content width,
  which is also C's width at 412.
  - The minutes go to a 13 sp line directly under the button (*32 min left*), in textSecondary.
  - The progress line stays inside the button.
  - A label with no minutes in it (*Byrja av nýggjum · S01E01*) is allowed past the cap, so its episode code
    is never cut.
- The icon row stays under the button. It is left-aligned with the button, at 84 dp a column, and the columns
  shrink to fit at 360 with four items.

### B — Play shares its line with the icons

- One line holds the primary button, then 52 dp icon buttons with no words, each with its spoken name:
  - My List and More for a series;
  - My List, Download and More for a film.
- **Trailer moves into More.** With three icons beside it, the button would be 140 dp at 360, which is too
  narrow for *Fortsæt · S02E03*. Frame 08 shows Trailer as More's first row.
- The minutes always go under the line. The progress line stays inside the button.
- **Fallback.** A label that still does not fit beside the icons takes C's two lines: the verb above, the code
  below. The only case is the Faroese *Byrja av nýggjum / S01E01* at 360.

### C — a fixed two thirds of the width, centred

- The button is 66.7 % of the content width (248 dp at 412, 213 dp at 360), centred over the icon row, which
  stays centred as it is today.
- **The label breaks at its first ` · ` into two lines inside the button:**
  - the verb at 15 sp / 600;
  - the code and the minutes at 13 sp / 500 (*S02E03 · 32 min left*);
  - the progress line underneath both.
- A label with no `·` in it (*Play*) stays on one line.

## Widths, from the DOM (strips 12–14)

| label | A 412 | A 360 | B 412 | B 360 | C 412 | C 360 |
|---|---|---|---|---|---|---|
| *Play* (shortest, en) | 168 | 168 | 192 | 140 | 248 | 213 |
| *Afspil* (da) | — | 168 | — | 140 | — | 213 |
| *Resume · S02E03 · 32 min left* | 198 ¹ | 198 ¹ | 252 ² | 200 ² | 248 | 213 |
| *Fortsæt · S02E03 · 32 min tilbage* (longest, da) | 196 ¹ | 196 ¹ | 252 ² | 200 ² | 248 | 213 |
| *Halt fram · S02E03 · 32 min eftir* (fo) | — | 205 ¹ | — | 200 ² ³ | — | 213 |
| *Fortsæt · 71 min tilbage* (film, da) | — | 242 | — | 140 ² | — | 213 |
| *Byrja av nýggjum · S01E01* (fo) | — | 265 | — | 200 ³ | — | 213 |

1. The minutes are under the button, because the whole label would be wider than 248 dp: 294 dp in English
   at 412 and 318 dp in Danish at 360.
2. In B the minutes are always under the line.
3. On two lines, the verb above the code.

**The episode code is never cut** in any direction, at either width, in any of the three languages. The
minutes only move.

## Smallest text and target (measured from the DOM, printed on each strip)

| | smallest text | smallest target |
|---|---|---|
| A | 13 sp (the minutes line, the icon-row words) | 82 × 62 dp (an icon-row column at 360) |
| B | 13 sp (the minutes line, the second line of the fallback) | 52 × 52 dp (the icon buttons) |
| C | 13 sp (the label's second line, the icon-row words) | 80 × 62 dp (an icon-row column at 360) |

The primary button is 52 dp tall in every direction.

## Contrast (aurora)

- The button label, dark ink `#0A0C13` on the accent `#7B6EF0`, is **4.96 : 1**. This includes C's 13 sp
  second line, which is the same ink on the same fill. It is the dimmest text in every frame, the same figure
  as rounds 2 and 3.
- The minutes line, textSecondary `#AEB4CB` on `#0A0C13`, is **9.5 : 1**.
- B's icon glyphs, `#F3F4FB` on the 12 % fill (`#27292F`), are **13.3 : 1**.
  - The fill itself against the page is only 1.34 : 1. That is the same treatment as round 3's season-line
    buttons, which the owner has taken. The glyph is what identifies the control.

## CSS that replaces `.dpri` (A), for promotion

The rules go into `design/ravilo/mobile/ravilo-phone.css`, under the page's own names:

```css
.dpri{ width:max-content; min-width:168px; max-width:100%; box-sizing:border-box; padding:0 24px 0 20px; }
.dpri svg{ flex:none; }
.dpri.tight .m{ display:none; }                 /* the minutes, when the button would pass 248 dp */
.dpmin{ margin-top:6px; font-size:13px; line-height:18px; color:var(--ink-soft); white-space:nowrap; }
.dirow{ justify-content:flex-start; margin-left:-8px; }
.dib{ flex:0 1 84px; }
```

**The rule, for the Kotlin:**
- Measure the full label.
- If the button holding it would be wider than 248 dp, and the label has a minutes part, show the label
  without the minutes and put `fd.min_left` on the line under the button.
- The button is still never wider than the content width.

The B and C rules are in `primary.css` (`.pr-line`/`.pr-ib`, and `.dir-c`) if either is picked.

## Recommendation: A

- **It is the smallest change from what the owner picked.**
  - The icon row keeps its words and its four items.
  - Trailer stays where it was.
  - The minutes stay in view.
  - Only the bar becomes a button.
- **It is narrow where the owner looks most.**
  - The button is 168–205 dp for every label with a code or minutes: 41–56 % of the width at 412.
  - Its left edge sits on the same gutter as the logo, the meta line and the synopsis above it.
- **B reads as the most modern of the three, but it costs the most.** Trailer goes into More, three controls
  lose their words, and the group of controls still spans the screen from gutter to gutter, even though the
  button itself does not.
- **C keeps the row as it is today, but it is the weakest of the three.** Its centred button sits under
  left-aligned text, and its 52 dp button carries two lines of text plus the progress line, which is tight.
  It is also fixed at 248 dp even for *Play*.

## Where a direction departs from FR-4 or from the pick

1. **A:** the minutes move under the button whenever the label passes 248 dp. That covers every resuming
   series label in all three languages. The label inside the button becomes *Resume · S02E03*, and its
   spoken name stays the whole of FR-4's label.
2. **B:** the minutes are always under the line. Trailer moves from the icon row into More, which is a
   change to round 2's icon row and to FR-18. The icon row's words are dropped.
3. **C:** FR-4's label is shown on two lines. No word changes.
4. **The button's width changes from title to title in A** (168 dp for *Play*, 198 dp for *Resume ·
   S02E03*). The page does not jump, because the button is drawn once with its label.

## Strings

**There is no new string.** The minutes line is `fd.min_left`, which already ships:
- en: *{n} min left*
- da: *{n} min tilbage*
- fo: *{n} min eftir*

Every other word is FR-4's, from the restored kit.

## What only the pictures showed (fixed before this report)

1. **Hugging alone did not solve the problem for the longest labels.** With A's first rule (hug, and drop
   the minutes only when the label does not fit), the Danish longest label ran from gutter to gutter at 360
   (318 dp of 320), and the English one was 294 dp at 412. That is where the 248 dp cap comes from.
2. **Measuring before the font loaded put a clipped label on the page.** The label rules first ran before
   Sora had loaded, so B's Faroese *Halt fram · S02E03* measured as fitting and then rendered with *S02E0* cut
   off. The rules now wait for the font.
3. **B's Faroese *Byrja av nýggjum · S01E01* cut its code and squeezed its icon to nothing.** Hence the
   two-line fallback, and `flex: none` on the icon.
4. **C's second line ran into the progress line,** and its ` · ` lost the space in front of it. Both are
   fixed.
5. **A tint on Trailer in B's More sheet looked like a selected row.** It was removed.

## Open, for Bárður

1. **The pick: A, B or C.**
2. **If A: is 248 dp the right cap?** A higher cap keeps the minutes inside the button more often, but the
   button gets wider. At 412 it would take 294 dp to keep *Resume · S02E03 · 32 min left* whole.
3. **If B:** moving Trailer into More needs a line in FR-18. Today's phone shows Trailer as a word.

## Skipped

- Graphite and daylight. The button is `--accent` with `--accent-ink`, as promoted.
- *Play on {device}*, *Play again* and *Play newest · {day} · {time}*. These have no minutes, so in A they
  follow the no-minutes rule and may run past 248 dp. *Play newest* with its date, and *Play on* with a long
  device name, can be longer than anything drawn here. **Not measured; a fifth round only if the owner
  picks A and wants those bounded.**
- Loading and offline.
