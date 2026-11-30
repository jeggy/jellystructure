# A feature name and its interval, and the two affordances

Round `processing-name-interval`, revision 1 · 2026-11-30. Brief from Bárður on DEB-6397, following
round `processing-dim-legibility` (DEB-6348). Product design; admin only.

**This round draws nothing new.** It is a before/after on `design/app/processing.css`, measured at
eight widths in both themes.

**The short version.** Item 2 is done and is in the pictures. Item 1 is not the defect the brief
describes: **with the nine shipped feature names, the production stylesheet and the real shell, a
feature name cannot be painted over its interval at any width from 1440 px down to 641 px** — I
measured every one of them. What I can reproduce is the frame next door to it: at **1024 px the
longest name fills its column with 0.9 px to spare**, and the only thing between its last letter and
the interval's first is the row's own 14 px gutter. The fix I am recommending makes the overlap
impossible rather than improbable, and changes no pixel of today's layout. That last sentence is a
measured claim, not a hope, and it is the main thing for you to decide about.

## What is in the round

| file | what it is |
|---|---|
| `frames.html` | the frame registry. Links `wf.css`, `app.css` and **the production `processing.css`**, so the pictures are the shipped file. `?w=` is `1440` / `1280` / `1024` / `760` / `phone`; `?v=after` appends `name-interval.css`; `?gap=…` is carried by the `-gap` frames only. |
| `name-interval.css` | the proposed change and nothing else: three production selectors restated with one declaration changed. At promotion each is edited **in place** and this file becomes a no-op. It is the round's record of what changed, not a file to copy. |
| `canvas.css` | the canvas chrome, from round `processing-dim-legibility`, **with two corrections** (below). |
| `pf-data.js`, `pf-surfaces.js`, `pf-surfaces2.js` | round 9 revision 1's builders and stand-in data, unchanged. The nine names in them are the nine in `config/Processing.kt`, character for character; `Recommendations & suggestions` is the longest at 29. |
| `measure.mjs` | the round's own measuring prototype — not a script for the repo. It reports, per row and width, where the name's last glyph is, where the interval's first glyph is, and the gap; and it composites the two affordances' contrast through every translucent ancestor. Its header carries the command. |
| `measurements.txt` | its full output, before and after. Every number below is from it. |
| `png/before/`, `png/after/` | 33 frames each. |
| `png/trial/` | two directions drawn and **rejected** (below). |

## 1 · A long feature name and its interval

### What the geometry actually is

`.pf-head` is `44px minmax(0, 1.25fr) minmax(0, 1fr) auto 26px`. The name column is a share of the
free space with no floor under it, and `.pf-name` is `min-width: 0`, so the box shrinks with the
track and a word too wide for it is painted outside it. Your reading of the CSS is right. What the
measurement adds is **when** that can happen: the name wraps at its spaces, so nothing is painted
outside the column until the column is narrower than the name's longest *word* — `Recommendations`,
154.0 px — not until it is narrower than the whole name, 273.0 px.

The name column, measured, with the nine rows and the production stylesheet:

| viewport | sidebar | name column | the longest name | wrapped to | gap to the interval |
|---|---|---|---|---|---|
| 1440 | yes | 505.0 | 273.0 | 1 line | 246.0 |
| 1280 | yes | 416.1 | 273.0 | 1 line | 157.1 |
| **1024** | yes | **273.9** | **273.0** | **1 line** | **14.9** |
| 990 | yes | 255.0 | 273.0 | 2 lines | 101.0 |
| 900 | no | 342.8 | 273.0 | 1 line | 83.8 |
| 808 | no | 291.7 | 273.0 | 1 line | 32.7 |
| 760 | no | 265.0 | 273.0 | 2 lines | 111.0 |
| 641 | no | 198.9 | 273.0 | 2 lines | 44.9 |

The column gets **wider** below 980 px, because that is where `app.css` turns the sidebar into a
drawer and the page gets its 248 px back. So the pinch is not at the bottom of the range: the
narrowest the name column ever gets is **255 px at 981 px**, and the tightest the name ever is
against its interval is **1024 px, with 0.9 px of slack**. For the word itself to go outside the
column the column would have to fall under 154 px, which needs about 277 px of free space — a
viewport under about 600 px, where the row has stacked since round 9. **It does not happen.**

### So what did Óluva see

I cannot reproduce an overlap, and I would rather say so than draw a fix to a picture I invented.
Three readings, in the order I would bet on them:

1. **1024 px, read as "no gap".** `ni-before-set-gap-1024.png`, magnified, is a name running hard up
   to its column edge with one gutter between it and `weekly, Monday 04:00`. At 15.7 px type a
   14.9 px gutter is under one em. "Ends at x ≈ 700 and the interval starts at x ≈ 698" is two
   pixels of overlap rather than fifteen of gap, so this is not an exact match — but it is the only
   thing on these surfaces that looks like the complaint. A 1280 px window at 125 % display scaling
   is a 1024 px CSS viewport, which is where this sits.
2. **A row whose cell held something other than one of the nine names.** The name cell is
   `${f.name}${why}`, and `.pf-why` is a server-sent `reason`. A reason containing one unbreakable
   token — a path, a host, a library name — is painted outside the column **at any width today**,
   1440 included. This is the one mechanism that produces her coordinates, and the fix below covers
   it. I have not drawn it: the string would be a stand-in, and a stand-in the brief does not name
   is not mine to invent.
3. **The name drawn wider than Sora draws it** — a webfont that had not loaded. This widens the
   name but not past its column, because it still wraps; it would narrow the 1024 gutter to nothing
   without crossing it.

**What would settle it in one line of prod QA:** the window width *and* the display scaling, and
whether the rendered family on `.pf-name` is Sora. If you want it, that is a question for Óluva, not
a round.

### The fix

```css
.pfx .pf-head { grid-template-columns: 44px minmax(min-content, 1.25fr) minmax(min-content, 1fr) auto 26px; }
```

Your first option, and the right one. `min-content` is a floor of exactly the right size — the
column still shrinks, but never below the longest word in it, so a word is never painted outside its
own column at any width, for any name, and for any `reason` sentence under it. The interval column
takes the same floor in the same declaration: it has the same zero minimum and the same
`min-width: 0`, so it has always been able to spill its first word into the state chip, and fixing
one track while leaving its neighbour would be fixing the report rather than the defect.

**It changes nothing that is drawn today.** The geometry from `measure.mjs` is identical before and
after, to the tenth of a pixel, at all eight widths and in both themes — the floor is never reached
by any of the nine names. It is insurance against a class of failure, not a change to a picture, and
you should weigh it as that.

### Drawn and rejected

Both are in `png/trial/`, and both were an attempt to give the 1024 px row visible air rather than
one gutter.

- **`minmax(min-content, 1.1fr)`** — `ni-trial-ratio-1.1-*`. Gives 104 px of gap at 1024, but it
  buys it by **wrapping a name that fits on one line**. The air is the wrap, not room.
- **`minmax(min-content, 1.4fr)`** — `ni-trial-ratio-1.4-*`. Better: the name stays on one line and
  gains 28.6 px of clear air at 1024. But it takes that width from the interval, which carries the
  sentences, and at 1280 px it costs a cell a line — **the page is 20 px taller**
  (`ni-trial-ratio-1.4-set-1280.png`). Buying air for a name that already fits, by making a row
  taller at the commonest desktop width, is the wrong way round.

So the 1024 px row keeps its 14 px gutter, before and after. If you read that as "touching" and want
it opened, the lever left is the row's own `gap` or the chip column, and that is a bigger drawing
than this brief — say so and I will draw it.

## 2 · The two affordances

```css
.pfx .pf-chev { color: var(--ink-soft); }
.pfx .sd-two .pick .go { color: var(--ink-soft); }
```

Composited through every translucent ancestor, on the surface each one actually sits on:

| | surface | light before | light after | dark before | dark after |
|---|---|---|---|---|---|
| `.pf-chev` — the ⌄ that says a Settings row opens | a `.card` over `--bg` | 1.75 | **5.77** | 2.43 | **5.35** |
| `.pick .go` — the › that says a row opens a screen | `--fill` | 1.75 | **5.96** | 2.44 | **5.49** |
| `.pick.on .go` — the same ›, on a selected row | `--hi-soft` over `--fill` | 1.75 | **4.95** | 2.44 | **4.53** |

Neither is a new value. `.pf-row.open .pf-chev` was **already** `--ink-soft`, so a closed row's
chevron now reads at the same strength as an open one's and the rotation is left to say which it is
— which is all it was ever doing. The floor across both is 4.53 : 1, on the selected row's tint in
the dark theme. `.lane .dot` and `.tick.lock` are untouched, as you ruled.

One frame is new in the set for this: **`dlg-phone-collapsed`** (dark and light). It is the desktop
dialog at 412, where `processing.css`'s own media query collapses the two panes — not the drill-in —
and it is the only frame in the package with a **selected** row, so it is the one place
`.pick.on .go` on the `--hi-soft` tint can be measured rather than predicted. It is.

## What I saw only in the pictures

Three, and two of them were mine.

- **The measurement overlay lied, and the picture is what caught it.** The `-gap` frames draw the gap
  into the frame. The first render had them computed at parse time — before Sora loaded — so every
  number was taken in the fallback face and was wrong by up to 45 px, while the rule beside it, which
  is a column edge, was right. The numbers looked plausible. They are now computed behind
  `document.fonts.ready`.
- **The canvas kept the sidebar at widths where the real admin has none,** and it changed the
  finding. Round 9's canvas only dropped `.fr-side` for `.frame.ph`, because every desktop frame it
  ever drew was 1440 px. At 760 and 641 that is a 248 px column the shipped page does not have, and
  the first pass of this round reported an overlap of 12.8 px at 760 px and nine rows wider than
  their card at 641 px — all of it an artefact of my own frame. `canvas.css` now carries app.css's
  `max-width: 980px` drawer rule. **Everything in the table above is from after that correction.**
  (Also corrected: `.fr-main` carried `padding: 26px 30px` where `.app-main2` is `32px 38px` with a
  1240 px cap — sixteen pixels of content width, which is nothing to a contrast round and everything
  to this one.)
- **The interval column is not a column.** At 1440 (`ni-after-set-off-1440.png`) the intervals start
  at x ≈ 885, 870 and 820 on different rows, because the state chip is an `auto` track that sizes
  itself to its own text and every row's chip is a different width. Five things in a row that look
  like columns, and two of them do not line up from row to row. Not introduced here, not changed
  here, and not something a reader can name — but it is why the row reads as slightly loose at every
  width, and it is the thing I would look at if this row is ever opened properly.

## Dropped from the round's inputs

Nothing. The brief named no file that may not land under `design/`.

## Still open — for you, not the owner

1. **Is the floor worth promoting given it changes nothing today?** My answer is yes — it is one
   declaration, it cannot regress anything (proved at eight widths), and it closes the only way this
   row can break. But it is a change to a shipped file that no picture shows, so it is yours.
2. **The 1024 px gutter.** 14.9 px, before and after, and both ways of widening it cost more than
   they give. If Óluva's report *is* this frame, the round has measured it and not fixed it, and you
   should know that before you close the task.
3. **One line of prod QA would settle where her 1280 px reading came from:** window width, display
   scaling, and the rendered font family on `.pf-name`. Reading 2 above — an unbreakable token in a
   server-sent `reason` — is the only mechanism I found that produces an overlap on a real width, and
   if that is what she hit, the fix already covers it and the round's story is simply shorter.
4. **A stand-in for a long `reason`,** if you want that state drawn. The brief has to name it; I will
   not invent one.
