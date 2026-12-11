# The admin on a phone — two overflows

Design round, product design, drawn in this repository. Light theme only: neither option changes a
colour.

Source of the brief: the mobile audit's two phone overflows on the Samsung TV requests page and on
Ravilo → Layout's hero-item row.

- `frames.html` — every frame, parameterised by `?w=375|412|1280` and `&today=1`
- `overflows-data.js` — every number, string and date in one place
- `overflows-kit.js` — the builders; the markup is the shipped markup
- `overflows-round.css` — the canvas, and the two hero rules with their shippable form beside them
- `Phone Overflows - Directions.html` — what is fixed, the options, the comparison, the states, the
  decided rows, the new string
- `png/` — 24 pictures: 12 the brief named, 6 `today` frames, 6 measurement readouts

## How it was rendered

Six runs, because a media query reads the **viewport** and not the element, and because the frames
that overflow cannot share a document with the frames whose width is being measured.

```
scripts/render-design.sh --html design/incoming/2026-12-11-phone-overflows/frames.html \
  --query '?w=375'  --viewport 375x1400  --all .rnd-shot
  … and ?w=375&today=1, ?w=412, ?w=412&today=1, ?w=1280, ?w=1280&today=1
  (1280 renders at --viewport 1280x1000)
```

Every PNG was `identify`-ed; all 24 are 8-bit sRGB at the width their name claims. The phone frames
are the viewport exactly (375 / 412). The 1280 frames are **1032 px** — the content column the
admin's `248px minmax(0, 1fr)` shell leaves at a 1280 viewport. The sidebar is out of scope and is
not drawn.

## The measurement

`document.documentElement.scrollWidth`, per phone frame, as the brief asked — **and it only means
something because `.rnd-frame` in this round has no `overflow: hidden`.** Earlier rounds clip the
frame, which is right when a picture is the whole deliverable; here a clipped frame would swallow the
inner overflow instead of propagating it, every reading would be 375, and the number would prove
nothing. So the frame bleeds, the overflow is visible in the `today` pictures, and the readings are:

| run | `documentElement.scrollWidth` | verdict |
|---|---|---|
| `?w=375` — samsung-a, samsung-b, hero-a, hero-b | **375 px** | = viewport. Nothing overflows. |
| `?w=412` — samsung-a, samsung-b, hero-a, hero-b | **412 px** | = viewport. Nothing overflows. |
| `?w=375&today=1` | 459 px | 84 px wider than the viewport |
| `?w=412&today=1` | 459 px | 47 px wider than the viewport |
| `?w=1280` and `?w=1280&today=1` | 1280 px | = viewport |

Per frame, the right edge of the widest descendant against the frame's own right edge:

| frame | 375 | 412 | 1032 |
|---|---|---|---|
| samsung · today | **459 px · 84 past** | **459 px · 47 past** | fits |
| samsung · A | fits | fits | fits |
| samsung · B | fits | fits | fits |
| hero · today | **378 px · 3 past** | fits | fits |
| hero · A | fits | fits | fits |
| hero · B | fits | fits | fits |

Both defects reproduce, within a pixel or ten of the brief's own figures (the brief says 469 px and
2 px; measured here, 459 px and 3 px, against a drawn content column rather than the live page).

## 1 · Samsung TV requests — what heads a viewer's block

**Both options ship zero lines of CSS.** `.wrap-any` is already in `design/app/app.css:124` as
`overflow-wrap: anywhere; min-width: 0`, and it is enough for both. A is markup plus a server-side
name lookup; B is markup only. That was not obvious from the brief, which reads as though a rule were
needed, and it is the single biggest thing to know about this half of the round.

- **A (recommended).** Heading is always a name; the one account Jellyfin no longer has reads
  **Removed viewer**, with the raw id under it in a `tiny muted` monospace line that wraps anywhere.
  The three blocks are Ada (named from a paired device, two TVs), Bruno (named from the Jellyfin
  account, one TV — and the picture's point is that you cannot tell the two apart) and the removed
  viewer (one Withdrawn row, fold open).
- **B.** Today's heading kept; it only stops setting the page's width. At 375 and 412 the id wraps to
  two lines and the page fits. At 1032 it is one line and the frame is identical to today.

In both, the card's `Requester:` line repeats the heading and the DUID `<code>` carries the wrap
class.

## 2 · Ravilo → Layout — the hero-item row

**Scoped to the hero row, and the brief asked: yes.** Every selector is `.cfg-row.hero-row`, and
`hero-row` is added by `renderHeroes()` and by nothing else. Collection rows, Top 10, the builders
and `.cf-sysrow` match no selector in this round and do not move. `hero-row`, `hero-ctl` and
`hero-state` were each checked against `wf.css` and against every `hero-`/`cfg-` name in
`design/app/` and `src/wasmJsMain/` before being used; all three are free.

**A (recommended)** — ship:

```css
.cfg-row.hero-row .hero-ctl { display: flex; align-items: center; gap: 12px; flex: none; }

@media (max-width: 640px) {
  .cfg-row.hero-row { flex-wrap: wrap; row-gap: 10px; }
  .cfg-row.hero-row .hero-ctl { flex-basis: 100%; justify-content: flex-end; }
}
```

plus one wrapper div in `renderHeroes()` around the four controls, and `hero-row` on the row. It is
the idiom `wf.css` already uses one screen away: `.cfg-row.hascond { flex-wrap: wrap }` with
`.cw-cond { flex-basis: 100% }` is how the Continue-Watching sub-row takes a line of its own
(`wf.css:665`). The title column needs no change — `flex: 1` is already `1 1 0%`, so its hypothetical
main size is zero and it stays on line one.

**B** — ship:

```css
@media (max-width: 640px) { .cfg-row.hero-row .hero-state { display: none; } }
```

plus `hero-row` on the row and `hero-state` on the show/hidden span.

### What the pictures say, in numbers

Hero row 1, measured against the `.cfg-row` box. *controls at* is the `✎` button's top relative to
the row, so `y+31` is one line and `y+86` is two.

| frame | title col | controls at | row height |
|---|---|---|---|
| today · 375 | **0 px** | y+49 | 125 px |
| **A · 375** | **141 px** | y+86 | 126 px |
| B · 375 | **0 px** | y+49 | 125 px |
| today · 412 | **0 px** | y+49 | 125 px |
| **A · 412** | **178 px** | y+86 | 126 px |
| B · 412 | **34 px** | y+40 | 107 px |
| today · 1032 | 570 px | y+31 | 88 px |
| **A · 1032** | 570 px | y+31 | 88 px |
| B · 1032 | 570 px | y+31 | 88 px |

**The desktop row does not move**, and that is a measurement rather than a look: all three options
read 570 / y+31 / 88 at 1032. A raster diff of `hero-a-1280.png` against `hero-today-1280.png`
reports ~91 000 differing pixels and means nothing — the frames sit at different fractional y in
their two runs and Chromium rasterises their text a pixel apart. That is why the geometry readout
exists.

## What only the pictures showed

1. **Option B does not solve the hero overflow it was asked to solve.** At 375 the title column is
   still **0 px**: the title renders as nothing at all, the meta line breaks into three
   (*Film / · / 2024*), and the `✎` button — transparent background — is drawn **over** the meta
   text. The three geometry numbers are today's. Hiding the word buys the 3 px of viewport overflow
   and nothing else. At 412 the column reaches 34 px, which shows `Ex…`. B is drawn as asked and
   reported as what it is.
2. **The hero badge is ellipsised away before the title is.** `.nm` carries the title *and* the badge
   behind one `white-space: nowrap; text-overflow: ellipsis`, so in option A at 375 row 1 reads
   *Example Film A …* and the *New* badge is gone. At 412 it survives. Fixing it means letting the
   title wrap at phone width, and the ellipsis is an **inline** style in `renderHeroes()` — an inline
   style beats a stylesheet, so it is a markup change, it is outside this brief, and it is not drawn.
   Open question below.
3. **The account id line in option A renders at ≈10.8 px** — `.tiny` (.8rem) multiplied by `code`'s
   .84em. Legible, fits on one line at 375, and it is the page's own idiom for a secondary technical
   line, so it is drawn as the brief asked. Dropping `.tiny` would give ≈13.4 px and still fit.
4. **A `.badge` with no modifier draws as plain bold text, not as a badge.** The *1 requested* /
   *1 ready* counts beside every heading look like unstyled text at every width. That is deliberate
   shipped behaviour (`wf.css`, the `.badge.flat` comment) and this round changes nothing about it —
   noted because it is the first thing a reviewer will ask about the headings.
5. **The brief's `469 px` is `459 px` here.** The 10 px is the difference between the live page and a
   drawn 375 px content column; the defect and its cause are the same.

## What the brief got wrong or left out

- **"the DUID `<code>` must wrap too"** is a guard, not a fix. The spec caps a DUID at
  `[A-Z0-9]{8,32}`, and 32 monospace characters at `code`'s .84em fit inside a 375 px card with room
  to spare. The class is applied in both options and changes nothing today. Nothing in this round
  exercises it.
- **The dates, the release tag and the decider were not named.** Four neutral stand-ins are tabled in
  `overflows-data.js` with a header saying so. If any of them matters, name it and the round
  re-renders in a minute.
- **"the row ends 2 px past the edge"** — measured, 3 px. Same defect.
- **Option B on the hero row cannot do what the brief says it does.** The brief: *"It fits today by a
  few pixels."* It fits the viewport; the row does not fit its card, and the title column is zero.

## New strings

One, and only option A needs it. Danish and Faroese are **drafts** and want a reading before they
ship — no shipped `i18n` key carries a noun for a viewer, so there was nothing to match.

| key | EN | DA (draft) | FO (draft) |
|---|---|---|---|
| `samsung_requests.removed_viewer` | Removed viewer | Fjernet seer | Burturtikin áskoðari |

## Canvas concessions, and the one thing that is not a concession

- **`--blur: none` on every frame.** `backdrop-filter` *is* production CSS (`--blur` on every `.card`
  and `.box`) and it breaks the screenshot render. `--card-bg` is left at its shipped
  `rgba(255,255,255,.74)`, so a card here is the shipped translucency over the shipped wash with the
  blur switched off — one concession, not two. The live admin keeps its glass.
- **`body.wf-body::before` is `position: fixed`**, so in a document holding five frames the aurora
  would paint once behind all of them. `.rnd-frame::before` redraws the same three radial gradients
  inside each frame, at the light theme's lower weight.
- **No `overflow: hidden` on the frame** — not a concession but the measurement requirement; see
  above.
- No `content-visibility`, no `filter: blur`, no infinite animation anywhere. No network reference of
  any kind: the three faces resolve to `design/app/fonts/` through the linked production CSS.

## Open, and going to Bárður

1. **The hero badge at 375.** Let the title wrap at phone width instead of ellipsising, which would
   keep the badge? It needs the ellipsis moved from an inline style into a class in
   `renderHeroes()` — a new brief, not a change to this one.
2. **≈10.8 px for the account id line**, or one step up to ≈13.4 px by dropping `.tiny`?
3. **The four tabled stand-ins** (three dates, the decider) — name them, or let them stand.
4. **Option B on the hero row is reported as not solving its problem.** If the card still wants two
   options for the owner to pick between, the second one is worth re-briefing rather than shipping as
   drawn.

Nothing in this round's inputs was a file that never lands under `design/` — no `STATUS.md`, no
`specs/`, no `scripts/`, no repo-root file. No task id and no phase number appears in any drawing,
any class name, any string or any file name.
