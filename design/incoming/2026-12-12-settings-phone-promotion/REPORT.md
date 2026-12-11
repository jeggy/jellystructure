# The promotion rig — Settings on a phone

Task: DEB-8265. Promotes §2–§4 of
`design/incoming/2026-12-11-settings-cards-on-a-phone/settings-phone-round.css` (DEB-8247) into
`design/app/wf.css`, against `specs/requirements/settings-age-ratings-and-ai-fit-a-phone.md`
(DEB-8241, FR-2 … FR-7).

This directory is **not a design round**. Nothing here is drawn and nothing here is a direction to
pick. It is the instrument that settles the two things the round left open, and the proof that the
rules behave the same way after they are inside `wf.css` as they did in a stylesheet that loaded
after it.

## Why the rig links no round stylesheet

`frames.html` links `../../app/wf.css` and `../../app/app.css` and nothing else bar its own `rnd-*`
canvas furniture. Every picture here is therefore drawn by the promoted rules, in the order they sit
in the production file. A round's own stylesheet always loads last and so can never show an ordering
defect; this rig can, and it found one — see below.

## 1 · The switch width (FR-2), measured over all ten regions

Each of the ten regions in `CertificationCatalog.REGIONS`
(`src/commonMain/kotlin/dev/jellystructure/resolver/CertificationResolver.kt`) put **first in the
cascade**, so it also carries *shown by default*, which is the widest a given region's row can be.
The `.rc-list` width its row needs at `max-content`, after `document.fonts.ready`:

| region | board | codes | `.rc-list` needs |
|---|---|---|---|
| **NL · Netherlands** | Kijkwijzer | 6 | **679.8 px** |
| US · United States | MPA | 5 | 664.8 px |
| NO · Norway | Medietilsynet | 6 | 662.8 px |
| GB · United Kingdom | BBFC | 5 | 661.8 px |
| SE · Sweden | Statens medieråd | 4 | 651.8 px |
| IE · Ireland | IFCO | 6 | 617.8 px |
| DK · Denmark | Medierådet | 4 | 609.8 px |
| DE · Germany | FSK | 5 | 591.8 px |
| IS · Iceland | SMÁÍS | 5 | 590.8 px |
| FR · France | CNC | 5 | 585.8 px |

**Widest 679.8 px → the switch width is 680 px** (FR-2 rounds up to the next 10 px), and the
promoted query is `@container rclist (max-width: 679px)`.

**The round measured one region and it was not the widest.** It put GB first and read 661.8 px — a
figure this rig reproduces to the tenth, which is the cross-check that the two instruments agree.
*Netherlands* needs 18 px more. The longest **name** is not the widest **row**: Kijkwijzer's six
code chips beat BBFC's five, and *United Kingdom*'s extra letters do not make it back.

`ratingrow-switch-proof.png` draws the NL row in a list of exactly 680 px and again at 679 px: above,
the shipped desktop row; below, the two-line row with the ⋯. One pixel is the whole switch.

## 2 · A disabled menu item (FR-4)

`.rcp-mi.dis { opacity: .3; pointer-events: none; }` — the shipped `.rc-btn.dis` pair verbatim, so a
disabled *Move up* in the menu and a disabled ▲ on the desktop row read as the same state. It sits
**outside** the container query: the state belongs to the item, not to the width.

`pointer-events: none` is doing real work here and not only echoing the shipped rule. `.rcp-mi` is
also `.menu-item`, which carries a `:hover` fill — without it a disabled item would light up under a
finger and read as a live target.

Rendered on row 1, where *Move to top* and *Move up* are both disabled, in both themes:
`ratingrow-menu-row1-375.png` and `ratingrow-menu-row1-375-light.png`.

## 3 · What the pictures showed that the markup did not

**The promotion had to go at the END of `wf.css`, and that is not where the rules belong.** Three of
them have to beat a shared-component rule of the *same specificity*: `.rcp-more { display: none }`
against `.menu-wrap { display: inline-flex }`, and `.rcp-mi`'s `align-items`/`padding` against
`.menu-item`'s. Those live at ~634–645, **after** the `.rc-*` block at ~515. A promotion written
beside `.rc-item`, which is where a reader would look for it, loses on source order and draws the ⋯
on the desktop row — the one thing FR-5 forbids. The round never met this, because its stylesheet
loaded after the whole of `wf.css`. Moving the `.menu` block is not on the table (every page shares
it) and `!important` is not a scope, so the block goes last and the comment above it says to keep it
there. `ratingrow-desktop-1280.png` is the picture that settles it: grip · ordinal · code · name ·
board · chips · *shown by default* · ▲▼✕ at 24 px, and no ⋯.

## 4 · What was dropped from the round, and why

| Dropped | Why |
|---|---|
| `.rcp-b`, `.rcp-strip`, `.rcp-lbl`, `.rcp-lbl-btn`, `.rcp-rm` | Option B. The owner picked C (2026-12-11, `c73b87c4`). |
| `.rcp-g` | Only option B's labelled button needed a glyph wrapper. |
| `.rcp-c` on every option-C selector | Production has only C, so there is no option class. The rules keep their effect by source order instead, which the pictures check. |
| `.rc-item > .rcp-head > .rc-top-tag { order: 7 }` | Option B carried the tag in the head; C carries it in `.rcp-meta`, and that half of the pair is promoted. |
| `.rc-item > .rc-actions { order: 2 }`, `.rc-actions { gap … margin-left … }` in the narrow block | Dead once ▲▼✕ are `display: none` below the switch width. |
| every `rnd-*` rule | Canvas furniture, in both rounds. Promotes to nothing. |

## 5 · Out of this seat's hands

- **`scripts/check-mobile-css.sh` is untouched** — the task reserves FR-9's fence lines for Sjúrður,
  and `scripts/` is not this seat's tree either way. That leaves the promotion gate's point 2
  (*a new line in the fence for every hand-authored rule*) **open against the build task, not
  against this commit.** It is the one gate item this promotion does not close by itself.
- **No Kotlin.** FR-7's move of the three widths out of `SettingsAi.kt`'s inline styles is the
  build's, and until it happens the inline `width:340px` still wins over `.aim-row .aim-model` in
  the live admin. The CSS is correct and inert until the markup changes; that is the one thing in
  this promotion that does nothing on its own.

## The pictures

| file | what it is |
|---|---|
| `ratingrow-menu-row1-375.png`, `…-light.png` | **The frame DEB-8265 asks for.** Row 1's ⋯ open, *Move to top* and *Move up* disabled. |
| `aimodel-375.png`, `…-light.png` | FR-6 from `wf.css` alone: Model full width and ellipsised, the rest two to a line, *Steps* not stretched. |
| `ratingrow-desktop-1280.png` | FR-5: the shipped row, no ⋯. |
| `aimodel-1280.png` | FR-6 above the card's switch: 340 / 120 / 110 / 110 on one line. |
| `ratingrow-switch-width.png` | Diagnostic. The ten figures above. |
| `ratingrow-switch-proof.png` | Diagnostic. 680 px vs 679 px, as a picture. |
| `aimodel-desktop-identical.png` | Diagnostic. Δ 0.00 px on all four AI controls against the inline widths. |

Every one was opened and magnified before this was written.
