# Settings on a phone — round report

**To:** Bárður. **Drawn:** 2026-12-11. **Kind:** product design (every jellystructure instance ships
these two cards), so it lands under `design/incoming/`.

Two Settings cards drawn at 375 and 412 against the shipped `wf.css` and `app.css`, with desktop at
1280 proved unchanged. Three directions for the age-rating row, one layout for the AI card.

---

## The PNG list

**Age ratings — option A (two lines, actions top-right).** Light and dark.

- `ratingrow-a-375.png`, `ratingrow-a-375-light.png`
- `ratingrow-a-412.png`, `ratingrow-a-412-light.png`

**Age ratings — option B (three lines, labelled action strip).** Dark only, as briefed.

- `ratingrow-b-375.png`, `ratingrow-b-412.png`

**Age ratings — option C (two lines and a ⋯ menu).** Dark only, as briefed.

- `ratingrow-c-375.png`, `ratingrow-c-412.png`, `ratingrow-c-375-menu.png`

**Desktop, 1280.** Light and dark. One frame serves all three options, because all three produce the
same desktop row.

- `ratingrow-a-1280.png`, `ratingrow-a-1280-light.png`

**The AI card.** Light and dark at every width.

- `aimodel-375.png`, `aimodel-375-light.png`
- `aimodel-412.png`, `aimodel-412-light.png`
- `aimodel-1280.png`, `aimodel-1280-light.png`

**Diagnostics — not the owner's pictures, and not for his card.** They are in the tree because the
numbers below are claims and these are what check them.

- `ratingrow-threshold.png` — the `.rc-list` width each shipped row needs, and the chips' contrast
- `ratingrow-threshold-proof.png` — the same number as a picture: 662 px fits, 661 does not
- `ratingrow-desktop-identical.png` — every child of every row against the shipped markup
- `ratingrow-fit-375.png`, `ratingrow-fit-412.png` — what option A's line 1 actually gives the name

**Naming.** The brief named the files without a theme and two renders cannot share one name, so dark
— the admin's default — keeps the bare name the brief asked for and the light render adds `-light`.
The owner's card can be built from the bare names alone.

---

## Does option A fit at 375 with 44 px buttons?

**No — and it does not fit at 412 either.** This is the round's main finding and it bears on the
choice, so it is first.

After three 44 px buttons and the gaps, the region name is left **61 px at 375** and **98 px at 412**:

| Region | name needs | at 375 (gets 61) | at 412 (gets 98) |
|---|---|---|---|
| United Kingdom | 121.0 px | **3 lines** | **2 lines** |
| United States | 99.0 px | **2 lines** | **2 lines — by one pixel** |
| Sweden | 59.0 px | 1 line | 1 line |
| Netherlands | 90.0 px | **2 lines** | 1 line |
| Denmark | 66.0 px | **2 lines** | 1 line |

*Netherlands* and *Denmark* are single words with nowhere to break, so they break mid-word. The brief
said draw what really happens rather than shrink the buttons or cut the name short, so that is what
`ratingrow-a-375.png` shows.

**Option B is four lines, not three, at both widths.** *▲ Move up* + *▼ Move down* + *✕ Remove* need
about 340 px; the row has 279 at 375 and 316 at 412, so *Remove* wraps to a line of its own. The
wording is fixed, so there is no shorter label available. At 375 the first row also loses *shown by
default* to a second line.

**Option C is the only direction drawn here in which every row is two lines at 375**, with no name
wrapped at either width. Replacing three 44 px buttons with one returns 88 px to line 1, which is
more than any name in the catalog needs.

The owner is being asked to pick, so that is as far as this goes: the brief recommends A, the
pictures say what each one costs, and the choice is his.

---

## The list width at which the desktop row stops fitting

**662 px.** Measured in the 1280 frame itself (`ratingrow-threshold.png`) and then proved as a
picture (`ratingrow-threshold-proof.png`): at a `.rc-list` width of 662 the widest row is the shipped
row; at 661 the `18` chip drops to a second line.

| Region | `.rc-list` needs |
|---|---|
| United Kingdom | 661.8 px |
| United States | 522.0 px |
| Netherlands | 537.0 px |
| Sweden | 509.0 px |
| Denmark | 467.0 px |

Equivalent viewports on today's shell: **1020 px** with the sidebar as a column, **732 px** with it as
a drawer. The round's CSS carries 662 and not either of those, because a shell change moves them and
does not move it.

**One thing for a spec rather than a drawing.** 662 is what *United Kingdom* with BBFC's five codes
needs. It is a property of the cascade, not of the component: an operator whose cascade holds a
longer region or board name will still see that row collapse between its own figure and 662. A
drawing cannot settle whether the threshold should be the catalog's worst case, a generous round
number, or computed. Yours.

---

## Shipped-class collisions

**None.** `rcp-*` and `aim-*` were grepped against all of `design/app/*.css` and
`src/wasmJsMain/**` before use; neither prefix exists anywhere in the repository. The `rc-*` family
is shared with `detail.css`'s unrelated `.rc-trace` / `.rc-tr`, so the check was done by grep rather
than by memory — this is the round-9 lesson and it still applies.

The round **reuses** shipped classes rather than cloning them: `.rc-item`, `.rc-ord`, `.rc-cc`,
`.rc-name`, `.rc-sys`, `.rc-scale`, `.rc-top-tag`, `.rc-actions`, `.rc-btn`, and the shipped popover
`.menu-wrap` / `.menu` / `.menu-item` for option C. `.cert` is not reused for the codes, as the brief
required.

---

## The chips' measured contrast

`--ink-dim` is translucent, so its contrast cannot be read off the token — it has to be composited
over `--fill-2` first. Computed from `getComputedStyle` in both themes, WCAG 2.1:

| Theme | `--ink-dim` | on `--fill-2` | effective ink | contrast | 4.5:1 |
|---|---|---|---|---|---|
| dark | `rgba(221, 225, 236, 0.32)` | `rgb(32, 36, 47)` | `#5c606b` | **2.48:1** | FAIL |
| light | `rgba(15, 17, 26, 0.25)` | `rgb(243, 245, 250)` | `#babcc2` | **1.74:1** | FAIL |

**Every direction in this round keeps that colour**, as the brief said to. It is visible in
`ratingrow-a-375-light.png`, where the certification codes are very nearly not there. Raising it is a
token-level change across every page that uses `--ink-dim`, which a layout round has no mandate for.
Filed with you as its own defect.

---

## What the build has to do, and one part of it is not CSS

1. **The age-rating row: CSS only.** The Kotlin keeps one render path. The row gains two wrapper
   spans (`.rcp-head`, `.rcp-meta`) around children it already emits in that order, and above the
   threshold those wrappers are `display: contents` with an `order` on each child. The desktop row
   then comes out byte for byte as today's.

   `ratingrow-desktop-identical.png` is the check: every child of every row compared against the
   shipped flat markup at the same list width. **Δx and Δwidth are 0.00 px everywhere, 8 children ×
   5 rows.**

2. **The AI card: a markup change as well.** The three control widths are inline in `SettingsAi.kt`
   (`width:340px;max-width:100%`, `width:120px`, `width:110px`) and an inline width cannot be beaten
   from a stylesheet without `!important`. They must move, unchanged, into
   `.aim-row .aim-model` / `.aim-effort` / `.aim-limit` / `.aim-steps`. This is the one thing in the
   round that cannot be skipped: without it the phone layout is unreachable. The 1280 frame renders
   through those rules with those numbers, and the same check confirms 340 / 120 / 110 / 110.

3. **One production consequence of the container query.** `container-type: inline-size` applies
   layout containment, which makes `.rc-list` its own stacking context. The shipped card-level lift
   (`:is(.card, .box, …):has(.menu-wrap.open, …)` in `wf.css`) therefore no longer reaches option C's
   popover on its own; the list needs lifting too. The round carries
   `.rc-list:has(.rcp-more.open) { position: relative; z-index: 30 }` for it. Only option C needs it.

   The same containment means `.rc-list` stops contributing its content width to layout. Harmless in
   production — it is a block in a card and takes its width from the card — but it is real, and it is
   what broke this round's first measuring rig.

---

## Dropped, and what the pictures showed that the markup did not

Nothing arrived in the round's inputs that is not allowed under `design/` — no `STATUS.md`, nothing
under `specs/research-reports/`, nothing under `scripts/`, no `CLAUDE.md`.

Five defects were found only by looking at the renders, in this order:

1. **Every option put ▲▼✕ on a line of their own.** `.rc-item` had been made a flex *column*, so
   `.rc-actions` — a sibling of the two wrappers — could never sit beside the head.
2. **With the row back to a wrapping flex, the buttons still wrapped.** A flex container decides where
   a line breaks from each item's *hypothetical* size and only then shrinks what is on the line, so
   `flex: 1 1 auto` on the head put its 175 px max-content on the line and broke it. `flex: 1 1 0`
   is the fix, and it is the one load-bearing declaration in the phone block.
3. **Then they wrapped anyway**, because the desktop rule `.rc-item > .rc-actions { order: 8 }`
   out-specifies a bare `.rc-actions` inside the container query. A container query changes nothing
   about the cascade.
4. **Option C's ⋯ sorted to the far left of the row**, before the ordinal: the head's other children
   carry `order: 1–4` for the desktop restore and those values apply once the head is a real flex
   container, so the ⋯ kept the initial `order: 0`.
5. **Every measurement in the round was about a tenth too small**, because it ran before Sora loaded
   and the fallback face is narrower. It reported *"Denmark fits at 375"* about a row the picture
   plainly showed breaking. The instrument now runs inside `document.fonts.ready`.

The round originally had a separate `measure.html` that modelled the phone shell from the box model.
It was wrong by eleven pixels about `.app-main2` as well as by the font, and the frames are what
disagreed with it. It is gone: the instrument now measures the cards that are actually in
`frames.html`, at the real viewport, after the real media and container queries.

---

## Canvas concessions (unchanged from every round)

- `--blur: none` on every frame. `backdrop-filter` **is** production CSS — `--blur` on every `.card`
  and `.box` — and it breaks the screenshot render. The glass is approximated with an opaque surface;
  the live admin keeps its glass.
- The aurora is `body.wf-body::before`, `position: fixed`, which in a document of a dozen frames
  would paint once behind all of them. `.rnd-frame::before` redraws the same three radials inside
  each frame.
- `.rc-list.rnd-nocq` exists only so the threshold-proof frame can draw the shipped row at 661 px
  without the container query switching it. Canvas only; it promotes to nothing, as does every
  `rnd-*`.

No network reference of any kind. The three faces resolve to `design/app/fonts/`.

---

## States

Drawn: both themes for the recommended option and the AI card; dark for B and C as briefed; the
longest string in the catalog at both phone widths (that is the whole of the A finding); the first
row's `.top` state; the disabled `▲` on row 1 and `▼` on row 5; option C's popover open.

Not drawn, and none of them is in this round's scope: loading, empty (the shipped card has its own
"No regions added" line), error, offline, and the admin has no Danish or Faroese — `i18n/*.json` is
Ravilo's.

---

## Open, for you

1. **The choice itself.** A as briefed does not meet the brief's own "both tabs fit at 375" bar; C
   does. The pictures are above; the pick is the owner's.
2. **Option B drops the ordinal.** The brief's line 1 for B is *code · name · shown by default* and
   does not list it, while A and C keep it. Drawn as briefed. Deliberate?
3. **The threshold is per-cascade, not per-component** (above). Needs a spec line, not a drawing.
4. **`--ink-dim` on the code chips** fails 4.5:1 in both themes, badly in light. Separate defect.
5. **`+ Add region` is about 30 px tall**, under the 44 this round uses for the row actions. The
   brief said leave it as it is, so it is as it is. Worth a line in DEB-8244.
6. **Option B's *Remove* is the only bold thing in its row.** The most destructive action is the one
   the eye lands on first. A judgement, not a defect — raised before it is picked.
