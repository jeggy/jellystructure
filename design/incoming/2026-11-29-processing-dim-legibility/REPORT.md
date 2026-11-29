# Legible dim text on the processing surfaces

Round `processing-dim-legibility`, revision 1 · 2026-11-29. Brief from Bárður on DEB-6348, from
Óluva's prod QA on DEB-6334. Product design; admin only.

**This round draws nothing new.** It is a before/after on `design/app/processing.css` — the file
promoted in DEB-2193 — measured and repainted so that every reason, count and label on the four
processing surfaces clears 4.5 : 1 in both themes.

## What is in the round

| file | what it is |
|---|---|
| `frames.html` | the frame registry. Links `wf.css`, `app.css` and **the production `processing.css`**, so the pictures are the shipped file rather than a mockup of it. `?v=after` appends `dim-legibility.css`; `?v=before` does not. |
| `dim-legibility.css` | the proposed change, and nothing else: existing production selectors restated with one declaration changed. At promotion each declaration is edited **in place** in `design/app/processing.css` and this file becomes a no-op. It is the round's record of what changed, not a file to copy. |
| `canvas.css` | the canvas chrome only — the five things the DEB-2193 promotion deliberately left behind, plus one scrim substitution. Lifted verbatim from round 9's own CSS. |
| `pf-data.js`, `pf-surfaces.js`, `pf-surfaces2.js` | round 9 revision 1's builders and its stand-in data, copied so this round is self-contained, with the three markup changes listed below. |
| `png/before/`, `png/after/` | 40 frames each. |

Rendered with the repo's own script, four passes:

```sh
for v in before after; do
  scripts/render-design.sh --html design/incoming/2026-11-29-processing-dim-legibility/frames.html \
    --query "?w=desktop&v=$v" --viewport 1440x1000 --all .frame \
    --out design/incoming/2026-11-29-processing-dim-legibility/png/$v --prefix "dim-$v-"
  scripts/render-design.sh --html design/incoming/2026-11-29-processing-dim-legibility/frames.html \
    --query "?w=phone&v=$v" --viewport 412x915 --all .frame \
    --out design/incoming/2026-11-29-processing-dim-legibility/png/$v --prefix "dim-$v-"
done
```

## What changed in the CSS

Two kinds of change, both inside `processing.css`. **`--ink-dim` itself is untouched** — it is an
admin-wide token in `wf.css` and changing it is a separate question.

### 1 · Fifteen rules that colour information text: `--ink-dim` → `--ink-soft`

`--ink-soft` is what `.wf-table th` and `.sc-cols` already use for the same kind of label, so this is
the house value rather than a new one.

| rule | light before | light after | dark before | dark after |
|---|---|---|---|---|
| `.pf-name .pf-why` — a feature's reason (FR-11) | 1.75 | **5.77** | 2.43 | **5.35** |
| `.pf-row.off .pf-name` / `.pf-when` | 1.75 | **5.77** | 2.43 | **5.35** |
| `.pf-age > span:first-child` — RELEASED THIS YEAR … | 1.75 | **5.77** | 2.43 | **5.35** |
| `.sd-two .pick .c` — *n of m*, an unselected row | 1.75 | **5.96** | 2.44 | **5.49** |
| `.sd-two .pick .c` — *n of m*, the selected row | 1.73 | **4.95** | 2.30 | **4.53** |
| `.sd-two .pick.off .n` / `.c` | 1.73 | **4.95** | 2.30 | **4.53** |
| `.sd-pane-head .c` — *3 of 3 ticked* | 1.75 | **5.96** | 2.44 | **5.49** |
| `.sd-none` | 1.75 | **5.96** | 2.44 | **5.49** |
| `.sched th` — FEATURE · EVERY · LAST RAN · NEXT · WAITING | 1.75 | **5.77** | 2.43 | **5.35** |
| `.sched tr.off td` | 1.75 | **5.77** | 2.43 | **5.35** |
| `.sched-card .kv dt` — the 412 px keys | 1.75 | **5.77** | 2.43 | **5.35** |
| `.logbox .run` — a run line in History | 1.75 | **5.77** | 2.43 | **5.35** |
| `.pf-stale` — values as old as the last push (FR-7.4) | 1.75 | **5.77** | 2.43 | **5.35** |
| `.pf-menu .mh` — *What to refresh* · *Run now, for this …* | 1.75 | **5.96** | 2.44 | **5.49** |
| `.chk-row .when b` — LAST RAN / NEXT DUE | 1.75 | **5.77** | 2.43 | **5.35** |

Measured on the surface each rule actually sits on: a `.card` over `--bg` for the Settings rows,
Activity's cards and the Checks card; `--fill` for the dialog, the menu and the popover; `--hi-soft`
over `--fill` for a selected row in the left pane. **The floor is 4.53 : 1** — the selected row's own
tint in the dark theme, which is the one place with little headroom left.

### 2 · Three rules that dim a whole container, which no colour can fix

`opacity` multiplies every descendant and is applied after the colour, so a reason sentence inside a
`.55` container cannot be lifted by repainting it. The dimming moves off the container and onto the
name, which is what the owner's shown-and-disabled rule is about: a disabled thing looks disabled,
and its reason reads.

| rule | light before | light after | dark before | dark after |
|---|---|---|---|---|
| `.menu-item.dis` — the reason (`.mi-sub`) | 2.34 | **5.96** | 2.69 | **5.49** |
| `.menu-item.dis` — the item name | 3.89 | **5.96** | 4.41 | **5.49** |
| `.sd-parts.off` — a part's reason (`.tiny.muted`) | 2.34 | **5.96** | 2.69 | **5.49** |
| `.sd-parts.off` — a part name (`.sd-one .n`) | 3.89 | **5.96** | 4.41 | **5.49** |
| `.pf-row.inert` — the reason (`.pf-why`) | 1.48 | **5.77** | 1.89 | **5.35** |
| `.pf-row.inert` — the feature name | 6.76 | **5.77** | 6.30 | **5.35** |

**One number goes down on purpose.** An unmapped feature's name was `--ink` at `.72`; it becomes
`--ink-soft` because the row draws no switch at all, so the name is now the only thing carrying the
recession the container opacity used to carry. 5.77 : 1 is still well over AA.

`.pick.off`, `.menu-item.dis` and `.sd-parts.off` keep every other signal they had: the empty or
dimmed tick, the suppressed hover, the *Off in Settings →* link, the flat badge, the off switch.

### What deliberately stays as it is

- **`.btn.dis`, `.toggle.dis`, `.rr.dis`** — untouched. Their own label or glyph is the text of an
  inactive component, which WCAG 1.4.3 exempts, and the reason that explains each of them is a
  *sibling* (`.pf-pop`, the row's own line) and outside the opacity. The owner's decision on how a
  disabled control looks is not touched.
- **`.pf-chev`, `.tick.lock`, `.lane .dot`, `.sd-two .pick .go`** — the four you listed as
  decoration. Checked individually and left dim. See the open question below.
- **`--ink-dim` in `wf.css`** — not touched, as asked.

## What I saw only in the pictures

- **The first render had no menu at all.** Round 9 drew Refresh ▾ as `.mi` inside a bare
  `.menu-wrap`; the DEB-2193 promotion dropped both and rode `wf.css`'s shipped `.menu-item` /
  `.mi-sub` / `.menu`, so the production selector is `.pfx .menu.pf-menu` under a `.menu-wrap.open`.
  With the round's own markup the menu drew in flow with no surface, no shadow and no position, and
  stretched the Refresh button into a 300 px gradient slab. Three class names in the builder, and
  nothing a fence could have seen. **If anything else ever renders round 9's markup against the
  promoted CSS, this is the trap.**
- **`.pfx` cannot go on the same element as `data-theme`.** The seven light-theme rules in
  `processing.css` are `[data-theme="light"] .pfx …`, a descendant selector. Put both on the frame
  and all seven silently stop matching and the light pictures become a lie. `.pfx` is on a wrapper
  inside the frame.
- **An off Schedule row never dimmed its own feature name.** `.pfx .sched .f { color: var(--ink) }`
  outranks `.pfx .sched tr.off td`, so in `act-sched` the off row's name has always been drawn at
  full strength while every other cell in that row was at 1.75 : 1. The fix makes the rest of the row
  match it rather than the other way round. Not a defect I introduced, and not one I changed —
  flagging it because the row now reads as a whole for the first time.
- At 412 px the Checks card hides `.chk-row .when` entirely and folds the values into `.when-ph`,
  which carries no uppercase label — so `title-phone` is byte-identical before and after. That is
  correct, not a miss.

## Six frames added to round 9's registry

Each because a rule that changes was not pictured in the theme or the state where it fails. Nothing
else was added, and no string was invented.

| id | why |
|---|---|
| `title-film-menu-dis` | `.menu-item.dis` — **the state Óluva reported**, which round 9 never drew. Its sentence is the round's own `POP.general`, already drawn on the same feature's card-level control in `title-film-pop`. |
| `title-film-menu-dis-light` | the same, in the theme the report is about. |
| `title-phone-menu-dis` | the same at 412 px, where the sentence wraps to three lines. |
| `set-off-light` | `.pf-row.off` and `.pf-row.inert` in the light theme. |
| `dlg-off-light` | `.sd-parts.off` in the light theme. |
| `act-sched-light` | `.sched th` in the light theme. Round 9 drew no light frame for Activity or the dialog at all. |

## Dropped from the round's inputs

Nothing. The brief named no file that may not land under `design/`.

## Still open — one question, for you, not the owner

Four things in `processing.css` are **non-text** and stay dim, exactly as you classified them. I
checked each one and they are all below the 3 : 1 that WCAG 1.4.11 asks of a non-text indicator:

| | light | dark |
|---|---|---|
| `.pf-chev` — the ⌄ that says a Settings row opens | 1.75 | 2.43 |
| `.tick.lock` — the ✓ that says a feature always runs | 1.73 | 2.35 |
| `.lane .dot` — the idle state dot in Queued work | 1.75 | 2.43 |
| `.sd-two .pick .go` — the › that says a row opens a screen | 1.75 | 2.44 |

Each one's meaning is also written in a sentence or a count beside it, so nothing is unreadable. But
`.pf-chev` and `.go` are affordances rather than decoration — they are the only thing saying a row
opens — and whether that makes them non-text *controls* is a drawing decision, not a legibility fix.
Raising all four to `--ink-soft` is one line each and I have not drawn it. **Say the word and it is
the next revision.** I have not taken it to the owner.

Everything else in the brief is in the pictures.
