# Phase R374 — The Home hero has no focus border

> Owner, 2026-10-04: *"Recently we've started seeing a border around the carousel when it's in focus, this makes it
> ugly. Let's remove this border again, just like there was no border some days ago."*

## Scope

Written 2026-10-04 from the owner's direction. Client only (`ravilo-ui` commonMain) plus the design mockup; no
string, DTO, backend or config change. **Reverses R350 FR-R350-8's first bullet only** (the Home hero's inset ring).
The other rings FR-R350-8 added stay: a focused `RaviloButton`, the synopsis and the trailer overlay's Close. The
2026-12-26 amendment at the end adds a focus mark on a TV that is not a border; FR-R374-1 still holds.

## What changed, and when

R350 (built 2026-10-02, commit `4010f445`) found that Home opened with focus on the hero and nothing marked it, and
added the design's `.hero-hit.focused` inset ring: a 2 dp `colors.focusRing` border drawn over the whole hero while
it holds focus (`HeroCarousel.kt:119`, `:189-190`, `:381`). Home opens with focus on the hero, so this border is
the first thing every viewer sees on a TV, and it frames the backdrop like a selected tile. Before R350 the hero had
no focused state, and the owner prefers that.

## Requirements

### FR-R374-1 — No border on the hero
`HeroCarouselContent` draws no border, ring or outline when the hero is focused, on any platform (TV, desktop on
the keyboard, phone). Remove the `heroFocused` state, its `onFocused`/`onBlurred` callbacks on `dpadFocusable`, the
`matchParentSize().border(...)` box and `HERO_FOCUS_RING_TAG`. Focus behaviour is unchanged: the hero is still
the focus target on arrival (R53); Left/Right still change the slide, and Up/Down/OK do what they do today.

The same `HeroCarousel` renders a channel's hero (`ChannelScreen.kt`), so that loses the border too.

### FR-R374-2 — The other R350 rings stay
`RaviloButton`'s ring, `DetailSynopsis`'s ring and the trailer's Close ring are untouched. Those are small targets,
where a ring is what shows focus; the hero is the whole top of the screen.

### FR-R374-3 — The design mockup follows
`design/ravilo/ravilo.css:340` (`.hero-hit.focused { box-shadow: inset 0 0 0 4px var(--ring); }`) is removed (or
set to `box-shadow: none`), so the mockup and the app agree. That is a design-side edit; it goes back with the next
design export.

### FR-R374-4 — Tests
See *Tests* below.

## Acceptance

1. On the TV, Home opens with focus on the hero and no border around the carousel; Left/Right change the slide, Down
   goes to the first row, Up goes to the app bar, as before.
2. A channel's hero shows no border either.
3. A focused button on a detail page, the synopsis and the trailer's Close still show their rings.
4. `HeroNoFocusRingTest` is green (see *Tests*).

## Tests

- **`HeroNoFocusRingTest`** (`HeroFocusRingTest` renamed, `androidUnitTest/…/components/`, same
  `@Config(sdk = [34], qualifiers = "w960dp-h540dp")` and setup): the hero takes focus on arrival (a focused node
  holds the stand-in's title) and no node tagged `"hero-focus-ring"` exists (the literal, since the constant goes);
  Down → `"below"` focused; with two heroes, Right moves to slide 2 and the hero keeps focus, still with no ring.
- **Unchanged and still green:** `SeriesDetailFocusTest`'s "desktop — keyboard to Resume, Enter, Esc — Resume is
  focused again and draws its ring" (a `RaviloButton`'s ring, FR-2).
- **TV only (manual, D-pad on the TV):** acceptance 1–3, including a channel's hero, the synopsis and the trailer's
  Close. FR-3's mockup by eye.

## Build notes (2026-10-04)

Built as specified, client only.
- `HeroCarousel.kt`: the `heroFocused` state, the hero's `onFocused`/`onBlurred` callbacks, the
  `matchParentSize().border(…)` box and `HERO_FOCUS_RING_TAG` are gone. The hero is still the arrival focus target
  and keeps its Left/Right/Up/Down/OK. `ChannelScreen`'s hero is the same composable, so it loses the ring too.
  `RaviloButton`, `DetailSynopsis` and the trailer's Close are untouched (FR-2).
- `design/ravilo/ravilo.css`: `.hero-hit.focused` is `box-shadow: none` with an R374 note (FR-3).
- Tests: `HeroFocusRingTest` renamed `HeroNoFocusRingTest` (Robolectric, `w960dp-h540dp`): the hero takes focus on
  arrival holding the stand-in's title, no `"hero-focus-ring"` node, Down → `"below"`; with two heroes Right pages to
  slide 2 and the hero keeps focus, still no ring. Green.
- Device only: acceptance 1–3 on the TV (no border on Home's or a channel's hero; the button, synopsis and Close
  rings still drawn).

## Amendment 2026-12-26 (DEB-10684) — on a TV, the current page pill counts down while the remote is on the hero

> Owner, on the Decisions tab: on 2026-12-25, *show that the remote is on the hero, without a border*; on
> 2026-12-26, from the pictures of the round `design/incoming/2026-12-25-tv-hero-focus-mark/`, option **A — the
> current dot counts down to the next slide** (over arrows beside the dots, the dots waking, and the words dimming).

QA on `lab-tv` (DEB-10667) could not tell where the remote was when Home opened: focus lands on the hero, and since
this phase nothing marks it. FR-R374-1 stands. The hero draws no border, ring, outline, inset shadow or glow, on any
platform. What follows adds a mark that is none of those, **on a TV only**. The desktop layout
(`isDesktopLayout`) and the phone are unchanged.

### FR-R374-5 — While the hero has focus, the current pill counts down to the next slide

Applies while the hero holds focus **and** it advances on its own (`heroAutoAdvances`: an interval above 0, two
slides or more, no reduced motion).

- **The pill becomes a countdown, at its own size.** The current slide's pill keeps its 28 × 8 dp size, shape and
  place. Its fill becomes a track, `textSecondary` at alpha 0.6. (At the dots' own 0.35 the track measured
  1.4–2.3 : 1 in the round and vanished.) On the track, an accent bar the pill's full width grows from its left
  edge by a horizontal scale, 0 → 1, linear, over the interval. Full is the moment of the auto-advance.
- **It shows the real count.** Arriving on Home 3 s into a 7 s interval shows the bar 43 % full, not empty. The bar
  follows the advance count exactly:
  - when the count stops, the bar holds (the hero off screen, a page over Home, the app hidden, per the rules that
    stop the count);
  - when the interval restarts, the bar starts again from empty (Left, Right, a dot, Back to a title opened from the
    hero);
  - after an auto-advance, the new slide's pill starts empty.
- **Focus leaves, the pill is solid again.** When focus leaves the hero, the pill snaps to today's solid accent pill
  with no animation. The other dots never change: `textSecondary` at 0.35.
- **Nothing moves.** No dot changes size or place because of focus. The slide-to-slide dot tween
  (`HERO_DOT_TWEEN_MS`) is unchanged.
- **Accepted cost.** For about a second after each advance the pill is nearly all track, which is also the
  1,500 ms in which OK still opens the slide before (`readable-touchable-and-speakable.md` FR-7, amendment
  2026-12-25). The owner chose A with this shown to him (frame `tv-hero-focus-mark-a-atv-03-grace.png`). The grace rule is not changed.

### FR-R374-6 — A focused hero that does not advance wakes its dots

When the hero has focus and has two slides or more but does not advance (the interval is 0, or reduced motion is on,
FR-7), there is no countdown to show. Instead:

- every dot goes to full ink (the others `textSecondary` at alpha 1, the current one accent);
- the dot group scales 1.25× from its right edge, a transform only, so no dot crosses the gutter and nothing else
  moves;
- the change is a 300 ms transform, and a cut under reduced motion.

When focus leaves, the dots are today's.

### FR-R374-7 — A focused one-slide hero shows the OK hint

With one slide there are no dots. While the hero has focus, the dots' place shows a key hint, right-aligned on the
dots' right inset and centred on their row:

- a keycap reading `OK`, 10 sp bold, with a 2 dp inset outline in the ink colour, radius 5 dp and padding 2 × 6 dp.
  `OK` is the remote key's printed label drawn as a glyph, the way `↵` is in `player.rail_hint`;
- then `action.more_info` (*More Info*, *Mere info*, *Meira kunning*) at 13 sp in the ink colour, 7 dp after the
  keycap.

The hint fades in and out over 250 ms (opacity), and cuts under reduced motion. With focus elsewhere nothing shows.
The outline is on the keycap, not on the hero.

### FR-R374-8 — Invisible to a screen reader, and nothing new on the wire

The bar, the woken dots and the hint are decorative and stay out of the semantics tree. The hero's node and its
announcement are unchanged. No new string, no DTO or config change, and no new focus stop: the hero stays one target.

### FR-R374-9 — Tests

- `HeroNoFocusRingTest` stays green: no `"hero-focus-ring"` node in any state.
- **New, Robolectric at `w960dp-h540dp`, on the test clock:** two slides, 7 s interval.
  - The focused hero at 3 s has a `"hero-countdown"` node whose fraction is 0.43 ± 0.02.
  - After Down, there is no countdown node and the pill is solid.
  - After Right, the fraction restarts from 0.
  - With an interval of 0, a `"hero-dots-awake"` node shows while focused and is gone after Down.
  - With one slide, a `"hero-key-hint"` node shows while focused and is gone after Down.
- **New, desktop (`:ravilo-ui:desktopTest`):** the desktop layout's focused hero has none of the three nodes.
- **QA on `lab-tv`** (demo backend): on arrival the bar fills and the slide changes when it is full; Down makes the
  pill solid; Up again resumes the count; reduced motion on the set shows the woken dots; contrast of the bar on
  the bright *Big Buck Bunny* slide.

## Amendment 2026-12-28 (DEB-11324) — the buttons' ring goes too

FR-R374-1 holds: the hero still draws nothing. FR-R374-2's list of rings that stay is cut down:

- **`RaviloButton`'s ring goes on the TV.** A focused button is a white face with a dark label and nothing outside it
  ([`one-focus-look-on-the-tv-white-face-no-ring.md`](one-focus-look-on-the-tv-white-face-no-ring.md), FR-2).
- **`DetailSynopsis`'s ring and the trailer's *Close* ring go** the same way (FR-5 and FR-2 there).
- **The desktop app keeps its ring inside the control.**
