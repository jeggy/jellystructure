# Ravilo · Users & devices — design round

**Brief:** make the admin's *Users & devices* page beautiful to look at, with nothing lost.
**Kind:** product design (the admin ships to every instance), so it lands under `design/incoming/`.
**Recommendation:** direction **A — person cards, calm at rest**.

The brief stood alone: the question, the surface, the spec excerpts, the stand-in data named
exactly, the states, and the three open decisions each with a lean. It carried no phase number and
no task id, and nothing in the drawing does either. Nothing on the never-lands list turned up in its
inputs.

---

## What the round produced

| File | What it is |
|---|---|
| `users-data.js` | Every number, date, title and count in every picture, in one array. |
| `users-kit.js` | The markup each direction produces — what the Kotlin gets ported from — plus the eight FR-4 glyphs. |
| `users-round.css` | The `usr-*` rules for promotion into `wf.css`, and the `rnd-*` canvas furniture that promotes to nothing. |
| `frames.html` | Every frame, parameterised by `?w=` and `?theme=`. |
| `Users and Devices - Directions.html` | The directions doc: what is fixed, the three directions, how they compare, every state, the decisions, the new strings. |
| `png/` | 36 PNGs. |

Rendered with `scripts/render-design.sh` in four passes — 1440 and 390, each in both themes —
because a media query reads the **viewport**, not the element: a 390 frame rendered in a 1440
viewport would draw the desktop layout at 390 px wide and prove nothing. `identify` run over all 36.

The frames **link** `../../app/wf.css` and `../../app/app.css` rather than copying them, so every
token, badge, button, radius and font in the pictures is the production one and the three faces
resolve to `design/app/fonts/` with no network reference anywhere in the round.

---

## The three directions, one line each

- **A — person cards, calm at rest.** *Gives:* the calmest page; every FR-2 warning readable at rest
  **with its full sentence**; 17 % shorter than today for the same two people. *Costs:* a device's
  technical lines are one click away.
- **B — roster first.** *Gives:* by far the most compact page — 725 px against today's 1694 — and the
  only direction that still reads with twenty people. *Costs:* **FR-2** — a warning column holds
  badges, not sentences, so *38 reconnects in the last hour* and the Play-track hint are a click
  away; and at 390 px the column heads vanish, so every value needs its own label and the
  compactness advantage goes with them.
- **C — the ledger card.** *Gives:* the strongest page rhythm, and every technical fact with no click
  at all. *Costs:* **it is taller than the page being complained about** — 1899 px against today's
  1694, 2309 px for one person at 390 — and the identity column runs ~500 px empty for a person with
  five devices.

| | Today | **A** | B | C |
|---|---|---|---|---|
| Height, two people, 1440 | 1694 px | **1410 px (−17 %)** | 725 px (−57 %) | 1899 px (+12 %) |
| Height at 390, one person | 1861 px | **1503 px** | 1001 px | 2309 px |
| FR-2 sentences at rest | yes | **yes** | **no — badge only** | yes |
| New `usr-*` classes | — | **55** | 63 | 58 |

---

## Contrast, measured, both themes (FR-7)

Against the composited card surface — `#282c39` dark, `#fbfbfd` light. Threshold 4.5:1.

| What | Dark | Light |
|---|---|---|
| Body text `--ink` | 10.65 ✓ | 16.79 ✓ |
| **Quiet text `--ink-soft`** (`usr-mt`, `usr-lb`, every meta line) | **5.35 ✓** | **5.77 ✓** |
| Playing, `--acc-ink` on the accent strip | 6.57 ✓ | 5.36 ✓ |
| Warning strip ink on its tint | 5.59 ✓ | 5.07 ✓ |
| `connected` badge on its tint, **with `usr-lift`** | 5.39 ✓ | 4.79 ✓ |
| `--ink-dim` — **not used for any text in any direction** | 2.43 ✗ | 1.75 ✗ |

### Two findings about shipped `wf.css` — for Bárður, not fixed wholesale here

1. **`.badge` misses 4.5:1 on its own `-soft` tint.** Light theme: `ok` 3.80, `info` 3.78, `warn`
   4.21, `bad` 4.44. Dark: `bad` 4.10. FR-2 names the `connected`, `quality`, `admin` and
   `restricted` badges as text that must read without opening anything, so **every direction in this
   round would have failed FR-7 on the badges alone.** Fixed here with a `.usr-lift` **modifier**
   (ok `#0f7852`, warn `#8a5e05`, info `#1b6f9f`, bad `#ad3528` light; bad `#ff8a7e` dark), and
   deliberately *not* by editing `.badge` — that class is shared by every page in the admin and
   deepening it everywhere is a cross-page change this round has no mandate for. **If you want the
   whole admin fixed, that is its own task.**
2. **`--ink-dim` is used for text a reader needs on this page.** `.vh-note` (*current*, *already on
   it when history began*), `.vh-foot`, and `.ses-tbl tr.usr-hd td` (Playing now's column heads and
   the *Ended today* fold row). At 2.43:1 / 1.75:1 these were the faintest thing in the opened frame.
   Moved to `--ink-soft` in this round. Nothing else about Playing now is touched — its table, its
   fold and its remote are exactly as shipped.

---

## What only the pictures showed

Seven defects, none of which any fence can see. All fixed and re-rendered.

1. **`display:flex` on a line of running text ate its spaces** — the summary line rendered
   "5devices · 1connected". A flex container wraps each run of text between its element children in
   an anonymous flex item and drops the whitespace at the run's edges. `.usr-p-sum` and `.usr-intro`
   are blocks now.
2. **The access-warning pill lost all its styling in direction B** — the rule was scoped
   `.usr-p-acc .usr-acc-w`, and B puts the same warning in a roster cell, so Óli's row read
   *"All librariesa device is still on an older policy"* as plain text. An FR-2 line losing its
   treatment entirely in one direction. Unscoped.
3. **The key/value grid printed its own label as its value** — "PICTURE IT CAN TAKE / picture it can
   take · …". The shipped sentence's prefix became the key, so it is stripped from the value.
   Nothing is lost; the words are the label now.
4. **The version history and the table column heads were near-invisible** — finding 2 above, found by
   opening `users-a-open-dark.png`, not by measuring.
5. **B at 390 dropped its column heads and left the values unlabelled** — a bare "—" that means
   nothing. Round 9's trap exactly. Each value carries its own label now, which is itself the finding
   that B is no more compact than A at phone width.
6. **A dangling separator** — a wrapped "▶ title" left its "·" stranded at the end of the line above.
   The separator lives inside the item it precedes now.
7. **The glyph sheet's PNG was silently overwritten** — its element id carried no width, so the 390
   pass overwrote the 1440 pass's file with a two-column copy. Caught by `identify`. It renders once,
   at 1440, now.

One judgement was also decided by a picture rather than in advance: **the card's status rail shows a
warning in preference to something playing.** Jónas is both at once, and on an admin page the
question the rail answers is "who needs attention". Nothing is lost by losing the rail — the playing
state is the accent strip on the row and the ▶ in the summary, both louder.

**The status rail itself came out of drawing direction C** and is strictly A's gain too, so A carries
it. That is the one thing C contributed to the recommendation.

---

## FR by FR

- **FR-1 — nothing is lost.** Every line today's page shows is on the page in all three directions.
  What moved went behind a fold opened on purpose: the technical lines (A, B), and the second half of
  the explaining paragraph behind *How this page works ▾*. *Revoke*, *Sign out everywhere*,
  *Refresh*, *Invite a viewer* and every Playing now control keep their behaviour and their place.
- **FR-2 — a warning is never folded away.** Held in **A and C**. **B fails it** as drawn, and that is
  reported as B's defining cost rather than designed around.
- **FR-3 — a person reads at a glance.** One summary line per person: *N devices · N connected ·
  ▶ what they are watching*, with the access line under it. All three directions.
- **FR-4 — a device says what it is.** Eight line glyphs, one stroke weight, `currentColor`, no fill,
  no gradient and therefore no SVG id. **TV and Tizen are deliberately close** — both are a flat
  screen and the honest difference is the stand — and they are never asked to carry the distinction
  alone, because the word is beside the glyph on every row. The glyph sheet is one picture per theme.
- **FR-5 — the shipped rules stay.** Three devices and three web sessions shown with the rest behind
  one line; *Recently watched* and *Recommended for …* folds opened on purpose; *Ended today* closed;
  the photo-or-initials chip extended by a size modifier, not replaced.
- **FR-6 — the look lives in `wf.css`.** Classes, not inline `style=`. 66 new `usr-*` names, **every
  one checked against `wf.css` and against every `usr-`/`ud-` name in `design/app` and
  `src/wasmJsMain`: zero collisions.** Two shipped names are extended rather than replaced.
- **FR-7 — both themes, every width, legible.** Measured above. Both the dark and the light theme are
  drawn for every frame, and 390 px is a real render in a 390 viewport.
- **FR-8 — server-pushed state only.** Nothing is derived and nothing is charted. The counts in the
  summary line are computed in `users-data.js` from the device array the server already sends —
  which is the same arithmetic `refreshUsersList` already does for the bar.

---

## The three decisions, with my recommendation

1. **The direction → A.** The only one that is both calmer than today *and* keeps every warning
   sentence readable at rest.
2. **Technical lines → behind *Details*.** Drawing it both ways settled it: at rest (C) the page
   grows 35 % over A and 12 % over *today*, and density is what prompted the brief.
3. **The `kids` badge → drop it.** The access line already says *max rating 12* for the same policy,
   and the badge names a concept the product does not have. Drawn both ways on Marit's card
   (`users-a-kids-*`, `users-a-nokids-*`).

---

## Open questions for Bárður

1. **The `.badge` contrast shortfall is admin-wide, not this page's.** This round fixes it behind a
   `usr-lift` modifier on this page only. Do you want a task for the shared class?
2. **A second *Invite a viewer* button** appears in the empty state of a person with no Ravilo
   devices (Sara Poulsen). It is the same action the bar already carries, not a new one, and the
   house rule asks an empty state to be an invitation rather than an apology — but the spec's
   non-goals say "no new action". **Flagging rather than deciding:** drop it if you read that as a
   new control.
3. **Four `created` dates are mine.** The brief names `created` for *Living room TV* only, and FR-1
   keeps "created · last seen" on every device row, so the slot had to hold something in four other
   rows. They are marked `createdSupplied: 1` in `users-data.js`, carry no meaning, and nothing reads
   them. Correct them if it matters; sending the brief back for four dates did not seem proportionate.
4. **The admin frontend has no translation layer.** `i18n/*.json` is the Ravilo *client's* string set
   (1361 keys); every string on this page is an English literal in `RaviloUsers.kt`. The Danish and
   Faroese drafts are in the directions doc because the house rule asks for them, but **there is
   nowhere for them to land today.**
5. **Playing now's table still scrolls sideways at 390 px** (`overflow-x: auto`, `min-width: 760px`).
   That is shipped behaviour and the brief put the table out of scope, so I did not touch it — but it
   is the weakest thing on the narrow page and it is visible in `users-*-narrow-*`.
6. **Loading, error and offline are not drawn.** They are unchanged from today and the brief did not
   name them. Say if you want them.

---

## Canvas concessions (declared, per `PROCESS.md`)

- **`--blur: none` on every frame.** `backdrop-filter` *is* production CSS — `--blur` on every
  `.card` — and it breaks the screenshot render. The glass is approximated with an opaque surface;
  **the live admin keeps its glass.**
- **The aurora field is redrawn per frame.** `body.wf-body::before` is `position: fixed`, so in a
  document holding nine frames it would paint once behind all of them. `.rnd-frame::before` repeats
  the same three radial gradients inside each frame, so each picture carries the wash the real page
  has.
- No `content-visibility`, no `filter: blur`, no infinite animations, no network reference.
- The sidebar is drawn in the 1440 frames only so the content column has its true width
  (1440 − 248 − 76 = 1116). It is the shipped `.app-side`; it is not in scope and is not changed.
