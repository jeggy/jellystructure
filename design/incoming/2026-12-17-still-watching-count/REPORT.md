# The still-watching count as a number — a switch and a stepper on five layouts

Product design round, briefed by Bárður. The spec it draws is the *Amendment 2026-12-17* (FR-5a) in
`specs/ravilo/requirements/the-still-watching-ask-is-a-viewer-setting.md`. One direction for every state, plus a
second treatment for the TV's focused state only, as the brief allowed. **24 PNGs**, every one opened and looked at
one at a time; the stepper's ends and the Mac stepper magnified ×3–×4.

## Files

| File | What |
|---|---|
| `directions.html` | the directions doc: what is fixed → A and B → compared → every state → decided rows → strings |
| `count-data.js` | the one array every frame is drawn from (states, counts, en and fo strings) |
| `count-kit.js` | the switch row, the count row, the glyphs, the status bar, the number pad |
| `frames.html` + `count-round.css` | Android TV and phone; links `../../ravilo/mobile/ravilo-phone.css` |
| `desk.html` + `desk-round.css` | Mac and Linux; links `../../ravilo/desktop-directions.css` |
| `samsung.html` + `samsung-round.css` | Samsung; links the **shipped** `../../../ravilo-screen/wgt/screen.css` |
| `png/` | `still-watching-count-<direction>-<surface>-<state>.png` |

Rendered with `scripts/render-design.sh`: `frames.html` at 1980×1200 (`--all .frame`), `desk.html` at 1320×1400
`--scale 2`, `samsung.html` once per state at 1920×1080 (`--query '?f=<id>' --element '#shell'`). No off-host request.

## The recommendation: A — the same − n + everywhere

A viewer who lands on the count needs to see that Left and Right do something here. A puts **a key on the left and a
key on the right of the number**, lit when the row has focus, and fills the one just pressed with the accent for
200 ms — so the frame after a Right shows *which* key the Right pressed. The same − n + is the phone's control, sized
for touch, which is invariant 8's one component sized per class. − and + also say which way is *more*; ‹ › does not.

**B** swaps the keys for ◀ ▶ in the ring's colour while focused. It is the familiar TV value spinner and it is
defensible, but the TV and the phone stop being one picture, and at three metres the arrows are the smallest thing on
the row. **I prefer A.**

## States drawn (brief's numbering)

| # | TV | Samsung | Phone | Mac | Linux |
|---|---|---|---|---|---|
| 1 on, 10 | `A-tv-on-10` | `A-samsung-on-10` | `A-phone-on-10` | `A-mac-on-10` | `A-linux-on-10` |
| 2 off | `A-tv-off` | `A-samsung-off` | `A-phone-off` | `A-mac-off` | `A-linux-off` |
| 3 focused / after Right | `A-tv-focused-10`, `A-tv-focused-right-17`, `B-tv-focused-10`, `B-tv-focused-right-17` | `A-samsung-focused-10`, `A-samsung-focused-right-17` | | | |
| 4 typing 17 | | | `A-phone-typing-17` | | |
| 5 ends 1 / 99 | | | | `A-mac-1`, `A-mac-99` | `A-linux-1`, `A-linux-99` |
| 6 Faroese | `A-tv-fo-focused-10` | | | | |
| extra: at 1 | `A-tv-focused-1` | | `A-phone-1` | | |

The two extras show the disabled − on the D-pad and touch layouts, which the brief did not ask for but FR-5a requires.

## Departures from the brief, and why

1. **The TV's count label is 15 sp, not 16 sp.** The brief says "title 16 sp". The 16 sp was the old free-standing
   title above the four pills. In this layout the label sits inside a row that is a ToggleRow's box, directly under
   two ToggleRows whose labels are 15 sp; a 16 next to two 15s reads as a mistake. **Bárður's call** — 16 is one
   number in `count-round.css` (`.cr-row .cr-l`) if he wants it.
2. **The Mac is drawn in the 600 px Settings window, not a 1280 page with a 418 px column.** `DesktopSettingsPanel` is
   its own window (the 74 pt tab bar, Playback tab); the 418 px column is the *admin's* Settings page. The window is the
   real shell.
3. **The line under the count sits outside the row** on the TV, phone, Samsung and Mac, as every switch's line does
   today; on Linux it is the AdwRow's subtitle, as the shipped combo row had it.

## Seen only in the PNGs

- **The fonts did not load on the first render.** `ravilo-phone.css` names Sora and Space Grotesk but loads neither;
  the first TV render was in the fallback face. The round now points `@font-face` at `design/app/fonts/` (referenced,
  not copied).
- **The Mac/Linux windows rendered at their content's width** (704–1070 px at ×2) because `.frame`'s `max-content`
  beat `.setw`'s 600 px. Fixed; all eight are 1200 px wide at ×2.
- **The GNOME headings rendered regular weight** in the first stack (the container's Noto Sans has no bold); the
  stack now falls to the same face as the Mac's.
- The phone's typing frame first left the language pills half under the status bar; it now scrolls the Playback
  header to the top.

## Contrast (Aurora; measured on the tokens, alpha composited over what is actually behind)

| Pair | Ratio | Floor |
|---|---|---|
| TV/phone label (textSecondary) on the row | 7.85 | 4.5 ✓ |
| number (text) on the row | 14.75 | 4.5 ✓ |
| key glyph at rest on its plate | 6.20 | 3 ✓ |
| key glyph focused | 8.88 | 3 ✓ |
| white glyph on the accent (just pressed) | 3.94 | 3 ✓ |
| focus ring vs the row / vs the page | 5.23 / 6.31 | 3 ✓ |
| B's arrows (ring colour) on the row | 5.23 | 3 ✓ |
| Samsung number on its row / key glyph rest / focused | 14.93 / 6.27 / 6.95 | ✓ |
| Mac field number / stepper arrow | 13.42 / 6.72 | ✓ |
| Linux − + glyph on its button | 12.62 | 3 ✓ |
| **key plate vs the row** (TV/phone 1.27, Linux 1.25) | below 3 | control boundary |
| **Mac field outline vs the row** | 1.64 | control boundary |
| disabled glyph | 2.10 | exempt (disabled) |
| shipped, not new: Samsung `#set-still-watching-sub`, Mac note (textDim on page) | 4.13 | 4.5 ✗ |
| shipped, not new: Linux subtitle (textDim on card) | 3.66 | 4.5 ✗ |

**Open:** the key plates and the Mac field outline sit below the house's 3 : 1 for a control's boundary. The glyph
carries the control (6.2 : 1 and up), the plate is the same fg .08 tint the shipped pills and desk chips use, and the
TV/Samsung row is one target whose ring is 5.2 : 1. If Bárður wants the floor met literally, a 1 dp fg .24 hairline on
the plate (≈ 1.9 : 1) is not enough either; it would take an outline near textDim. I have not drawn that.
The three textDim lines are the shipped gap `SKILL-house.md` already lists; the round does not copy them anywhere new
(the TV and phone line is textSecondary, 9.48 : 1).

## Reduced motion

One motion: the key just used fills with the accent for 200 ms (`transition: opacity`, as the Samsung ring's fade).
**Reduced: it jumps to its end value** — the fill shows and clears as a cut. B's 3 dp nudge **does not run**. The
number changes as a cut in both.

## Names (TalkBack, VoiceOver, Orca)

| Control | Name | Key | en / da / fo |
|---|---|---|---|
| the switch | its label | `settings.still_watching` | shipped |
| the count (TV, Samsung: one node) | label + value, Left/Right adjust | `settings.still_watching_count` | Episodes before asking / Episoder før der spørges / Partar áðrenn spurt verður |
| − (phone, Mac ▼, Linux) | | `settings.still_watching_fewer` | Fewer / Færre / Færri |
| + (phone, Mac ▲, Linux) | | `settings.still_watching_more` | More / Flere / Fleiri |

The count speaks its value (a slider/spinbutton, 1–99). The glyphs are decorative inside their named buttons.
**Reading order:** Autoplay next episode → Ask if I'm still watching → Episodes before asking (−, the number, +) → the
line under it → the next section.

## Sizes (from the CSS each frame renders from)

| Surface | Smallest new text | Smallest new target | Floor |
|---|---|---|---|
| TV | 26 px stage (the line, 13 sp); label 30, number 36 | the row (one target), ring 4 px | 24 px to act ✓ |
| Phone | 13 sp (the line) | − / + 48 × 48 dp hit, 36 drawn | 13 sp, 48 dp ✓ |
| Samsung | 24 px (shipped line); label 30, number 36 | the row | ✓ |
| Mac | 12 px note (shipped); field 13 px | stepper half 15 × 12 (drawn = target, `NSStepper`'s own) | mouse ✓ |
| Linux | 12 px subtitle (shipped) | − / + 32 × 32 | mouse ✓ |

These are the declared values, not a DOM measurement: this round wrote no measuring script. `(pointer: coarse)` is
not involved — the phone frames are Compose's sizes drawn at 1 px per dp.

## Not landed

Nothing from outside this repository was used. No `STATUS.md`, `specs/`, `scripts/` or `CLAUDE.md` in the inputs.
The stand-in names are *Sam* and `ravilo.example`. No phase number and no task id anywhere in the drawings.
