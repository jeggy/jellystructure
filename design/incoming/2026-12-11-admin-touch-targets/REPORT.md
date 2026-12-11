# The admin on a touch screen — round report

Drawn in this repository under `design/incoming/2026-12-11-admin-touch-targets/`, rendered with
`scripts/render-design.sh` in Docker, every PNG looked at magnified before this was written.
The brief's two options were both drawn; no third option beats them, so there is no C.

**Recommended: option A.** B is drawn in full and is a reasonable pick if the tag page's height is the
thing that decides it.

---

## 1 · The files

| file | what it is |
|---|---|
| `frames.html` | every frame, parameterised `?w=375\|412\|1280&theme=dark\|light&opt=a\|b` |
| `touch-data.js` | every string and number in the round, in one object |
| `touch-kit.js` | the builders — **shipped markup only**, no option knows the rule exists |
| `touch-round.css` | §1 canvas (`rnd-*`), §2 the rule (option A), §3 option B's four declarations |
| `The Admin On A Touch Screen - Directions.html` | the directions doc, self-contained |
| `png/` | 40 pictures + 8 diagnostics |

`wf.css`, `app.css`, `dashboard.css` and `metadata.css` are **linked, not copied**, so every token,
component, radius and face in these pictures is the shipped one and the three families resolve to
`design/app/fonts/` with no network reference.

### How the rule is drawn

Every touch declaration lives under a **frame class**, `.tt-touch` (and `.tt-touch-b` for B), never
under a width breakpoint — `render-design.sh` cannot emulate `pointer: coarse`, and a width
breakpoint would give a 1280 px touch screen the small targets and a 375 px desktop window the big
ones. **The build moves `touch-round.css` §2 and §3 under `@media (pointer: coarse)` verbatim and
drops the `.tt-touch` prefix.** Nothing else about the blocks changes.

They are written as overrides of the shipped classes — `.btn`, `.btn.sm`, `.chip`, `.tabs2`,
`.input`, `.toggle`, `.usr-fold-btn`, `#logout-btn`, `.usr-ctl-lbl`, `.seg`, `.seg-pill` — with no
parallel component set anywhere.

---

## 2 · The pictures

### Option A — recommended (light and dark)

| frame | 375 | 412 | 1280 |
|---|---|---|---|
| specimen | — | `touch-a-specimen-412-{light,dark}` | `touch-a-specimen-1280-{light,dark}` |
| dash | `touch-a-dash-375-{light,dark}` | `touch-a-dash-412-{light,dark}` | `touch-a-dash-1280-{light,dark}` |
| tags | `touch-a-tags-375-{light,dark}` | `touch-a-tags-412-{light,dark}` | `touch-a-tags-1280-{light,dark}` |
| users | `touch-a-users-375-{light,dark}` | `touch-a-users-412-{light,dark}` | — |
| form | `touch-a-form-375-{light,dark}` | `touch-a-form-412-{light,dark}` | — |
| drawer | `touch-a-drawer-375-{light,dark}` | — | — |

26 PNGs.

### Option B — dark only

`touch-b-specimen-412-dark`, `touch-b-specimen-1280-dark`, `touch-b-dash-{375,412,1280}-dark`,
`touch-b-tags-{375,412,1280}-dark`, `touch-b-users-{375,412}-dark`, `touch-b-form-{375,412}-dark`,
`touch-b-drawer-375-dark`, and the brief's extra frame **`touch-b-tags-412-hit-dark`** with every hit
area drawn as a dashed outline. 14 PNGs.

### Diagnostics — not the owner's pictures

`touch-diag-specimen` is not a file: the specimen writes its numbers into itself. The eight
diagnostics are `touch-diag-width-{375,412,1280}-dark`, `touch-diag-tagsheight-{375,412}-dark`,
`touch-diag-devicerow-375-dark`, `touch-diag-contrast-412-dark` and
`touch-diag-desktop-1280-dark`. They are named `touch-diag-*` so the owner's card cannot pick one up
by mistake.

---

## 3 · Every control, measured

From `touch-a-specimen-412-dark` / `touch-b-specimen-412-dark`, measured on the **hit area** after the
faces loaded, at a 412 px viewport. `box → hit` means the drawn box and the hit area differ.

| control | mouse (shipped) | touch (A) | touch (B) |
|---|---|---|---|
| `.btn` | 38 | 44 | 44 |
| `.btn.primary` | 38 | 44 | 44 |
| `.btn.sm` | 28 | 44 | 44 |
| `.btn.sm.ghost` | 28 | 44 | 44 |
| `.btn.sm` icon-only ✎ | 36 × 28 | 44 × 44 | 44 × 44 |
| `.btn.sm` icon-only ✕ | 34 × 28 | 44 × 44 | 44 × 44 |
| `.chip` | 28.7 | 44 | 36 → 44 |
| `.chip.act` | 28.7 | 44 | 36 → 44 |
| `.chip.ghost` (*+ Add*) | 28.7 | 44 | 36 → 44 |
| `.seg span` | 31.7 | 44 | 44 |
| `.seg-pill button` | 29 | 44 | 44 |
| `.tabs2 .on` | 41.6 | 44 | 44 |
| `.input` (empty, a `<span class="input ph">`) | 41.6 | 44 | 44 |
| `.input` (filled, a real `<input>`) | 38 | 44 | 44 |
| `.input` (focused) | 38 | 44 | 44 |
| `select.input` | 40 | 44 | 44 |
| `.toggle` | 25 | 25 → 44 | 25 → 44 |
| checkbox + label | 38.4 at 1280, 57.6 at 412 (the label wraps) | 57.6, box 22 × 22 | 57.6, box 22 × 22 |
| `.usr-fold-btn` | 20.5 | 44 | 44 |

**Two of the brief's numbers I could not reproduce, and one I can explain:**

- **`.tabs2` measures 41.6 px, not 26.** `getBoundingClientRect()` on a `.tabs2 span` at 412 gives
  41.6 px: 21.6 px of line box, 18 px of padding, 2 px of border. Vertical padding on an inline-level
  element paints and takes taps, so 41.6 is the real hit height. It is still under 44 and the rule
  still raises it, so nothing in the round turns on this — but the brief's table says 26 px and I
  cannot get that number out of the shipped declarations by any measurement I tried.
- **The icon-only buttons measure 36 × 28 and 34 × 28, not 29 × 26.** The difference is the glyph:
  ✎ (U+270E) and ✕ (U+2715) in Sora at `.8rem`. Same conclusion either way.
- **`.input` has two different heights depending on the element.** `.input` sets `display: flex`, which
  a real `<input>` ignores (38 px, its `min-height`) and a `<span class="input ph">` does not (41.6 px,
  its line box plus padding). Both are drawn in the specimen, which is why that row appears twice.

---

## 4 · The questions the brief asked

### Do ✎ ✕ at 44 px fit a device row at 375? — **Yes, and the shipped CSS is why.**

`touch-diag-devicerow-375-dark`: `wf.css`'s own `@media (max-width: 640px)` already moves
`.usr-d-act` to `grid-column: 2; grid-row: 2`, so at 375 **the device row's actions are on a line of
their own** and take nothing at all from the name.

| row | actions | sit on | row | actions | name column | name needs | lines |
|---|---|---|---|---|---|---|---|
| alex · Living-room TV | ✎ ✕ (icon-only) | own line | 335 | 265 | 265 | 114 | 1 |
| sam · Phone | *Revoke* (labelled) | own line | 335 | 265 | 265 | 46 | 1 |

Nothing wraps, nothing is shrunk, and the row grows by the difference between a 26 px action line and
a 44 px one.

**One correction to the brief, though:** the Ravilo users page has **no ✎ and no ✕ on a device row**.
`RaviloUsers.kt` draws a labelled *Revoke* (`.btn.sm.ghost`). The frames carry both — alex's row has
the icon-only pair the brief asked about, sam's has the action that actually ships — and both are
measured above. The ✎ on a row elsewhere in the admin is `RaviloConfig.kt`'s hero-row edit, which is
`.btn.sm.ghost` with an inline `padding: 4px 8px`; see finding 5 below.

### The tag page's height at 412 — and the shipped baseline

Neither option's own frame shows the shipped cloud at a phone width, so the diagnostic measures a
third one: the same 24 chips, the same cloud width, no round class.

| | 375 cloud | 375 lines | 412 cloud | 412 lines | line pitch |
|---|---|---|---|---|---|
| shipped (mouse) | 272 px | 8 | 237 px | 7 | 34.7 px |
| **option A** | 460 px | 9 | 408 px | 8 | 52 px |
| **option B** | 344 px | 8 | 344 px | 8 | 44 px |

Whole frames at 412: A is **744 px**, B is **680 px**; at 375, A is **796 px** and B is **680 px**.

**Extrapolating to the real page's ~190 tags** (lines scale with the count; A's chips are 6 px wider,
so it fits slightly fewer per line): at 412 the cloud is roughly 1 900 px shipped, **3 300 px under A**
and **2 800 px under B**. So A is about +75 % and B about +45 % — the brief's "roughly doubles" is the
right order for A, slightly pessimistic.

B's other win is visible in a picture rather than a table: at 375 the Dashboard's four domain chips
stay on **one line** under B and take **two** under A (`touch-a-dash-375-dark` against
`touch-b-dash-375-dark`), and B keeps the shipped line count on the tag page at 375.

### Does `.chip` already use `::before` / `::after`? — **No.**

Grepped across `design/**/*.css` and `src/wasmJsMain`: there is no `.chip::before` and no
`.chip::after` anywhere in the repository. Option B's hit area is free to be `::after`.

**`.toggle` is the opposite case, and it decided a declaration.** `.toggle::after` is the knob
(`wf.css`), so the switch's 44 px hit area has to be `::before`. If the build ever moves the knob, that
rule moves with it.

### Shipped-class collisions

`tt-touch`, `tt-touch-b`, `btn-ico` and every `rnd-*` name were grepped across `design/**/*.css`,
`design/**/*.html` and `src/wasmJsMain` before being used. **Nothing matches `.tt-` or `btn-ico`
anywhere in the repository.** The near misses, all harmless because they are different class tokens:
`.tt` (scoped `.tksup .tk-row .tt` in `support.css`, `.rv-t .tt` in `continue-hidden-tags.css`) and
`.ttl` (`app.css`, `music.css`, `versions.css`).

### Dim ink below 4.5 : 1 — **one, reported and not fixed**

`touch-diag-contrast-412-dark` composites every quiet ink the round draws over the surface it sits on,
in both themes (several are translucent, so the token cannot be read directly). Thirty-three of the
thirty-four pairs pass. The one failure:

> **`.ov-fix.k-here` — *ONE CLICK HERE* on the Dashboard — is 1.91 : 1 in the light theme.**
> `--ok` (`rgb(45,212,154)`) on `--fill`. It is 7.49 : 1 in dark. It is 10 px, uppercase, 700 weight,
> so 4.5 : 1 applies. Visible in `touch-a-dash-412-light.png`, where the label is barely there.

The round changes no colour, as the brief says. **This is a separate defect and wants its own task.**

---

## 5 · What the build needs that the brief's list did not name

These are findings, not decisions. Each one is a place where the rule as written cannot reach the
control unless the Kotlin changes too.

1. **An icon-only button needs a marker class.** An icon-only `.btn.sm.ghost` carries nothing today
   that distinguishes it from a labelled one, and `44 × 44` needs a width, not only a height. The round
   draws `.btn-ico`. *Lean: add the class where an icon-only button is drawn.* **Open — Bárður's.**
2. **Three inline styles block the rule outright**, because no stylesheet can override a `style=`
   attribute:
   - `Shell.kt`'s *Sign out* (`<a id="logout-btn" style="color:…;font-size:.76rem">`),
   - `Metadata.kt`'s tag cloud container (`style="…gap:6px"`),
   - the `<select class="input">`s that set `font-size: .83–.85rem` inline — **these are exactly the
     ones that make iOS zoom**, so the 16 px clause is a no-op on them until the inline size goes.
3. **`dashboard.css` sizes the Dashboard's row buttons smaller still** — `.ov-act .btn.sm { padding: 4px 10px; font-size: .76rem }`,
   which measures **24 px**. It is *page* CSS and loads after `app.css`, so the rule has to name that
   selector (it does, in §2) **and the build's `@media (pointer: coarse)` block has to come after the
   page stylesheets.** A block added to `wf.css` alone would leave the Dashboard's own actions at 24 px.
4. **The *Other tags* cloud is not `.chip`.** `Metadata.kt` draws each one as an `<a>` with
   `padding: 4px 10px; border-radius: 99px` set inline — a chip in everything but the class. Unless
   those pills gain the class (or the rule is repeated for them), **the admin's biggest chip surface
   keeps its 29 px targets under either option.** The frames draw them as `.chip`, which is the thing
   the rule reaches.
5. **Three controls the brief's table did not list are the same defect**, and the round covers them:
   `.usr-det-btn` (*Details ▾*, 18 px), `.usr-plusn` (*+ N devices*), and the shell's own
   `.app-side a.nav` (40 px), `.cmdk-pill` (36 px) and `.group-label.group-toggle` (22 px) — the last
   three are what the drawer frame is made of.
6. **`#logout-btn` needs `flex: 1`, not only `width`.** Its parent is `.status .row`, a flex container,
   so an anchor sized by its content is a 44 px-tall stripe 52 px wide. **This was visible only in the
   PNG** — the hairline above it stopped three quarters of the way across the status box.
7. **The shipped `.input` has no focus style at all.** The only `:focus` rule in `wf.css` is
   `.code-inputs input:focus`. The focused field in the pictures borrows that declaration through a
   canvas class, so a focused 16 px field could be drawn; **the rule proposes no focus style**, and the
   gap is a separate defect.

---

## 6 · "The mouse is unchanged", checked rather than claimed

`touch-diag-desktop-1280-dark` holds both halves:

- **Zero elements** inside the six 1280 frames carry `.tt-touch` or `.tt-touch-b`.
- The specimen's two columns at 1280 are the same mouse column drawn twice: **Δheight and Δwidth are
  0.00 px across all 19 rows.**

And the strongest form of the claim: **`touch-a-{specimen,dash,tags}-1280-dark.png` and
`touch-b-…-1280-dark.png` are byte-identical** (`md5sum`). The two options produce the same desktop
because above the touch rule neither of them exists.

### No phone frame scrolls sideways

`touch-diag-width-{375,412,1280}-dark`: for every frame in the round, `scrollWidth` equals the frame's
content box. 375 frames: **offset 375, client 373 (the canvas frame's own 1 px border), scroll 373.**
412 frames: **412 / 410 / 410.** 1280 frames: **1280 / 1278 / 1278**; the two specimen sheets are
878 / 876 / 876 at 412 and 1094 / 1092 / 1092 at 1280, because a specimen is a sheet, not a phone.

`identify` reports whole pixels on all 48 files. The page frames are the phone's own width by
definition (375 / 412 / 1280); the sheets and the diagnostics are `width: max-content`; and every
frame's height is rounded up to a whole pixel after the faces load — see the next section for why
that is not cosmetic.

---

## 7 · What only the pictures showed

Four defects were found by opening the PNGs, and no fence could have seen any of them.

1. **The aurora's dither made two identical frames differ in 56 000 pixels.** A's and B's 1280 frames
   are the same markup through the same rules, and they came out different. Chromium dithers a radial
   gradient against the device pixel grid, so `.rnd-frame::before` paints differently depending on
   where the frame sits in the document — and B's frames sat lower, because B's phone frames above
   them are shorter. Fixed twice over: every frame's height is rounded up to a whole pixel, and each
   option is rendered in **its own run** (`?opt=a` / `?opt=b`) so the same frame sits at the same
   y in both. The 1280 PNGs are now byte-identical.
2. **The drawer's *Sign out* was a stripe, not a row** (finding 6 above).
3. **The specimen sheet's control column was too narrow at 412** and the `.seg` ran under its own
   measurement. The sheet's columns are 412 px now.
4. **`.usr-ic` was an empty box.** The device rows were drawn without the platform glyph, so every
   user row carried what reads as a broken icon. Three line glyphs (TV, phone, browser) were added.

---

## 8 · Canvas concessions, and the one thing the brief asked that I did differently

Three, all of them `PROCESS.md`'s:

- **`--blur: none` on every frame.** `backdrop-filter` is production CSS (`--blur` on every `.card`
  and `.box`) and it breaks the screenshot render. The live admin keeps its glass.
- **The aurora is redrawn per frame** (`.rnd-frame::before`) because `body.wf-body::before` is
  `position: fixed` and would paint once behind thirty frames.
- **The open drawer is `absolute`, not `fixed`.** `app.css` gives it `position: fixed`, which escapes a
  frame's `overflow: hidden` entirely. Its 274 px width, padding and shadow are the shipped ones, and
  the frame's height is measured from the drawer rather than guessed.

And one deliberate departure: **the brief asked for `width: max-content` on the frames.** The specimen
sheets and the diagnostics are `max-content`; the six page frames are a hard 375, 412 or 1280, because
a phone frame *is* the phone and a `max-content` page frame would be a page as wide as its widest line
rather than a picture of a 375 px screen. The intent behind the ask — whole-pixel dimensions from
`identify` — is met by the height rounding above, and `identify` reports integers on all 48 files.

Two more notes on fidelity, so nothing in a picture is mistaken for a proposal:

- The Dashboard's attention rows carry a poster slot. **The shipped `.ov-row` has no thumbnail**; the
  brief asked for the three rows as the shipped empty `.imgslot`, so the slot is the brief's shape
  drawn with the shipped component.
- The empty strip to the right of *System* in the drawer is the **shipped** `.seg` at `width: 100%`
  with non-flexing children. It is not the rule and not a drawing error.

---

## 9 · What was dropped

Nothing arrived in the round's inputs that must never land under `design/` — no `STATUS.md`, nothing
from `specs/research-reports/`, nothing from `scripts/`, no `CLAUDE.md`. The commit carries design
files only. No task id and no phase number appears in any drawing, any file name or any rendered
pixel.

---

## 10 · Still open — for Bárður

1. **The marker class for icon-only buttons** (`.btn-ico`, or another name). Lean: add it.
2. **Segmented controls stay contiguous**, breaking clause 2 on purpose: `.seg`'s children share
   borders and `.seg-pill`'s sit 3 px apart inside one pill. Lean: exempt them — Apple's own segmented
   control is contiguous, and every one of its segments is 44 px tall here.
3. **Who moves the three inline styles** (finding 2) and **whether the *Other tags* pills gain
   `.chip`** (finding 4). Neither is a design decision, but neither can be left implicit: the rule is
   partly a no-op without them.
4. **`.ov-fix.k-here` at 1.91 : 1 in the light theme** wants a task of its own. Not fixed here.
