# TV focus — the picture edge on a light poster · REPORT

The owner kept one 3 dp line in the theme's `focusRing` inside a focused picture's edge and asked for it to be
visible on near-white artwork (decision `6d117981`). This round draws three ways to do that and recommends one.
The kit is the picture-edge round's (`fo-data.js`, `fo-kit.js`, `fo-round.css`, `frames.html` read from
`f1b0b8398`), with two changes that apply to every frame: a focused control fills with the ring and takes the
`#0a0c13` ink (FR-13, as shipped), and the directions' rules sit in the block headed *THIS ROUND* at the foot of
`fo-round.css`. Nothing else in the kit moved. The growth (1.10), the timing (150 ms) and the resting label are
the same in every frame.

**Frames** (`frames.html?set=light`, `png/tv-edge-light-<direction>-<theme>-<frame>.png`), in aurora, midnight,
noir and graphite, for each direction and for the edge as it ships (`ships-`):

- `01-home-poster-near-white`: Home, with focus on *Glasberget* (the near-white poster).
- `06-film-last-column-near-black`: Film, with focus on *Phantom Circuit* (the near-black poster in the last
  column).
- `system`: five stops in focus at once (the near-white and near-black posters, See all, a chip and Play), so the
  controls' FR-13 fill and the pictures' line can be read together. The frame says that a real screen holds one.

That makes 48 stills, plus `png/tv-edge-light-<direction>-zoom.png`: the top-left corner of each focused poster
at 3×, cut from those stills by `zoom.py`, which sits beside the round. The stage, the viewer (Eyð), the language
(fo), the host `jf.example.net` and the gradient stand-ins are the same as in the picture-edge round.

## `ringDeep` — one number per theme, computed rather than picked

Directions *probe* and *fixed* use a deeper shade of the ring. It keeps the ring's own hue and saturation and is
darkened in HLS until it is ≥ 3.2 : 1 on every stop of the near-white stand-in (`fo-data.js` THEMES):

| Theme | ring (`focusRing`) | ringDeep | ringDeep vs ring |
|---|---|---|---|
| aurora | `#8e82ff` | `#6b5cff` | 1.48 |
| midnight | `#28e6d6` | `#0f847a` | 2.91 |
| noir | `#ffcf6b` | `#9e6b00` | 3.16 |
| graphite | `#4f8ef0` | `#2070ec` | 1.41 |

## The directions

### 1 · probe — the deeper shade, only where the artwork under the edge is light (recommended)

When a poster's bitmap loads, probe its outer band once: the 3 dp the line covers plus about 3 dp inside it, as
the brief's DEB-11472 logo-transparency probe does. If the ring is under 3 : 1 against that band and `ringDeep`
is higher, the line is drawn in `ringDeep`. Every other picture keeps the ring.

- **What it gives:** 3.21–4.19 : 1 on the near-white poster in all four themes. The near-black poster is
  unchanged (6.0–13.9 : 1): frame 6 matches the shipped frame pixel for pixel, apart from text antialiasing. The
  line is still one line in the theme's own hue.
- **What it costs:** a probe at load, and a second token per theme. On a light poster the line's outside meets
  the page at 3.72–4.35 : 1 where it used to be 5.2–13.7, but the poster itself is ≈ 15 : 1 against the page, so
  its shape stays unmistakable. In the `system` frame, a light poster's line is a darker shade of the same
  colour as the controls' fill beside it. In aurora and graphite the two shades are close (1.4–1.5 : 1); in
  midnight and noir they are clearly two (2.9–3.2). Noir's `#9e6b00` reads as bronze, close to the dim amber of
  a selected chip.

### 2 · shade — the ring as it is, over a dark shade just inside it

On every focused picture, one inset shadow sits under the line: `rgba(5,6,8,.82)`, 10 dp spread, 20 dp blur.
The line stays the ring.

- **What it gives:** 3.82–5.63 : 1 in midnight and noir on the near-white poster (measured off the PNG, the line
  against the shaded ground just inside it). Nothing is lost on the near-black poster, because the shade
  disappears into dark artwork.
- **What it costs: it fails where it was meant to help, and it reads as a second edge.** In aurora and graphite
  the shade pulls the near-white poster down to a mid-grey with about the same lightness as the purple and blue
  rings, so the line drops to 1.84–2.66 : 1, below what ships (2.18–2.96). To reach 3 : 1 there, the shade
  would have to be near-black at the line, which makes it a black band. Even at this strength it reads as a
  grey picture frame inside the coloured line on a light poster, and it darkens the artwork's own title. On a
  near-black poster a faint inner rectangle shows. **Not recommended.**

### 3 · fixed — the deeper shade on every picture, in midnight and noir only

`ringDeep` replaces the ring on every focused picture in midnight and noir, with no probe. Aurora and graphite
ship unchanged.

- **What it gives:** 3.21–4.19 : 1 on the near-white poster in midnight and noir, and no probe to build.
- **What it costs:** the near-black poster loses most of its line: 12.4–12.9 → 4.26–4.44 in midnight, and
  13.3–13.9 → 4.22–4.40 in noir. Aurora and graphite stay at 2.18–2.96 : 1 on the near-white poster, so this
  direction **misses the brief's ≥ 3 : 1 target in two themes.** In the `system` frame, every focused picture in
  midnight and noir is a darker colour than every focused control, so the two kinds of focus split into two
  colours. Noir's bronze edge on dark artwork sits next to the selected chips' dim amber.

## Contrast, per theme

The line is opaque. Unless a column says *PNG*, the ranges run over the three stops of the stand-in gradients
(near-white `#f6f4ee → #ebe7dd → #ddd8cc`, near-black `#0c0d10 → #08090b → #050607`). The *PNG* column was
sampled off the render at three heights, just inside the line. Target: ≥ 3 : 1 on near-white, no loss on
near-black.

| Theme | ships · W | ships · B | probe · W | probe · B | shade · W (PNG) | shade · B | fixed · W | fixed · B |
|---|---|---|---|---|---|---|---|---|
| aurora | 2.18–2.81 | 6.28–6.55 | **3.21–4.15** | 6.28–6.55 | 1.94–2.66 | ≥ 6.28 | 2.18–2.81 | 6.28–6.55 |
| midnight | 1.10–1.43 | 12.38–12.92 | **3.21–4.15** | 12.38–12.92 | 3.82–5.30 | ≥ 12.38 | 3.21–4.15 | *4.26–4.44* |
| noir | 1.03–1.33 | 13.32–13.90 | **3.24–4.19** | 13.32–13.90 | 4.11–5.63 | ≥ 13.32 | 3.24–4.19 | *4.22–4.40* |
| graphite | 2.29–2.96 | 5.98–6.24 | **3.22–4.16** | 5.98–6.24 | 1.84–2.53 | ≥ 5.98 | 2.29–2.96 | 5.98–6.24 |

The line against the page beside the picture: the ring is 6.31 / 12.23 / 13.73 / 5.23 (aurora / midnight / noir /
graphite), and `ringDeep` is 4.28 / 4.21 / 4.35 / 3.72. The dimmest text on these frames is the resting caption's
second line (`dim` on `bg`), and no direction changes it.

## Seen only in the pictures

1. Shade's grey frame and the near-black poster's faint inner rectangle only showed up in the render. In the
   CSS they are one shadow.
2. At 1×, the shipped teal and amber lines on the near-white poster are not invisible: their outside meets the
   dark page at 12–14 : 1. What fails is the line against the poster. The poster's bright edge and the bright
   line merge into one wider light shape, so the mark reads as growth plus a halo, not as a line.
3. Noir's `ringDeep` (`#9e6b00`) and the selected chip's `accentDim` (`#7a5b1f`) read as related browns. With
   probe this only happens on light posters; with fixed it happens on every picture.
4. In the first render, *Glasberget*'s caption ran into the button row on the `system` frame, and See all crossed
   the right gutter. Both were fixed (buttons moved to the chip row, See all grows from its right edge) before
   the stills were kept.

## Open, for Bárður

- **The pick between the three.** This round recommends probe.
- **What counts as "light".** This round draws the rule as *the ring is under 3 : 1 against the edge band, and
  `ringDeep` is higher*. A mid-tone edge (band luminance about 0.2–0.45) reaches 3 : 1 in neither shade. The
  round does not draw that case. Growth and the page carry it there, as they do today.
- **The Samsung app.** `screen.css` writes literal colours and the floor has no custom properties. A probe there
  would need canvas pixel access to a poster, which a cross-origin image may refuse. Whether the Samsung app
  gets probe, or a fixed fallback, is a build question I'm leaving open rather than deciding.
- The top-bar avatar, controls, the player and the desktop are out of scope and not drawn.

## Accessibility

- **Contrast:** the table above.
- **Reduced motion:** no new motion. The line or the shade arrives with the 1.10 growth on the same 150 ms, and
  under reduced motion the picture is at its end state.
- **Names and sizes:** no new controls, no new strings and no new targets. The `system` frame's note is canvas
  annotation and not a product string, so it has no da/fo draft.

## Fences

Run on the staged directory before the commit. See the commit message and the task comment.
