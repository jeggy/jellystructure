# TV focus — a picture's edge in the theme's colour · REPORT

> **Adopted 2026-12-28 (FR-7, promoted in `fd90c6a5f`) and pruned to this file 2026-12-29**, with the colour-fill
> round whose kit carried it unchanged (`design/incoming/2026-12-29-tv-focus-colour-fill/`). Answer **e** is the
> *PICTURES* part of the *ONE FOCUS LOOK ON THE TV* block in `design/ravilo/ravilo.css`. Every source, frame and
> PNG this report cites is read from `f1b0b8398`.

A narrow redraw on the one-focus-look round (`design/incoming/2026-12-22-tv-focus-one-look/`, pruned to its
REPORT.md; this kit is its `fo-data.js`, `fo-kit.js`, `fo-round.css` and `frames.html` from `39e484864`, with
one answer added). The owner answered the picture pick on 2026-12-28: *"Theme coloured edge is prefered here
instead of white."* So a picture in focus grows 1.10 and draws **one 3 dp line in the theme's `focusRing`
colour**, flush inside its own edge (inside the circle for a face), no gap, no glow, nothing outside, and its
label stays as it rests. In the kit this is answer **e** (`.pe`, the block headed *e · THE OWNER'S ANSWER* in
`fo-round.css`); a and b stay in the kit as they were drawn.

**Drawn** (`png/tv-focus-edge-<theme>-…`, `frames.html?set=edge`), in aurora, midnight, noir and graphite:
frame 1 (Home, focus on *Glasberget*, the near-white poster), frame 6 (Film, focus on *Phantom Circuit*, the
near-black poster in the last column, grown from its right edge so it stays inside the gutter), frame 18 (a
cast face) and frame 4 (the top-bar avatar). 16 stills. Stage, viewer, language and hosts as the round.

## The line, per theme

Contrast of the line (the theme's `focusRing`, opaque) against the picture under it and against the page
beside it. The posters are the round's gradient stand-ins (`#f6f4ee → #ebe7dd → #ddd8cc` and
`#0c0d10 → #08090b → #050607`), so each range runs over the gradient's three stops. The avatar row is read off
the rendered PNG, sampled just inside the line on Eyð's picture (`linear-gradient(145deg,#7b6ef0,#3fb6f5)`).

| Theme · ring | vs near-white poster | vs near-black poster | vs page | vs Eyð's avatar |
|---|---|---|---|---|
| aurora `#8e82ff` | 2.18–2.81 | 6.28–6.55 | 6.31 | **1.01–1.17** |
| midnight `#28e6d6` | **1.10–1.43** | 12.38–12.92 | 12.23 | 1.69–2.25 |
| noir `#ffcf6b` | **1.03–1.33** | 13.32–13.90 | 13.73 | 1.81–2.42 |
| graphite `#4f8ef0` | 2.29–2.96 | 5.98–6.24 | 5.23 | **1.01–1.23** |

## Findings for the owner (the colour is not changed)

1. **On a near-white poster the line is under 3 : 1 in every theme, and it is gone in two.** Midnight's teal
   (1.10–1.43) and noir's amber (1.03–1.33) are the poster's own lightness; in the picture the amber reads as a
   faint warm rim and the teal as a tint. Aurora and graphite hold a visible line at 2.2–3.0. On those posters
   what carries focus is the 1.10 growth and the line's outer side against the page (5.2–13.7 : 1): the poster
   gets bigger and a coloured hairline meets the dark page around it. That is what option a was shown to cost
   on the white edge too (1.10–1.17 there).
2. **On the top-bar avatar the line disappears in aurora and graphite** (1.01–1.23). A viewer's avatar is drawn
   in the theme's own accent gradient, and the ring colour is that accent, so the line lands on its own colour.
   The 1.05 growth is all that is left. Midnight and noir hold 1.7–2.4. A photo avatar would vary.
3. **On a near-black poster every theme's line is clear** (6.0–13.9 : 1), which is the case the white face
   could not reach.
4. The label staying as it rests (FR-7) means a focused tile's title is the resting `textSecondary`; the
   frames show that nothing else on the tile changes.

The fix for 1 and 2 would be a colour or a second mark, which is the owner's to choose; this round does not
draw one.

## Promoted

Into `design/ravilo/ravilo.css`' *ONE FOCUS LOOK ON THE TV* block (pictures: grow 1.10, an `outline` 6 px
in `--ring` with a −6 px offset so it paints over an `<img>` and follows the radius; the avatar grows 1.05;
labels keep their resting ink; See all is a white face), and into `design/SKILL-house.md`'s focus paragraph,
the picture sentence no longer bracketed.

## Fences

Run on the staged directory before the commit — see the commit and the task comment.
