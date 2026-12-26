/* data.js — every number and every string in this round's pictures comes from here (PROCESS.md:
   "derive every number in every picture from one array"). The builders in frames.html read only
   this object; nothing in a frame is typed twice.

   STAND-INS are the brief's, exactly. Two gaps the brief left, filled and named in REPORT.md:
   - the brief names four snapshot frames for a six-tile grid. Tiles 5 and 6 reuse two of the four
     frames at another crop, at moments this file names (09:31, 11:04).
   - the four PNGs are 1920 × 1000 on disk. The brief says to label them 1920 × 1080, so they are
     labelled 1920 × 1080 and drawn `object-fit: cover` into a 16:9 box (4 % off top and bottom).

   Positions of crops and layers are fractions of the picture they sit on, the way FR-11 stores a
   style's position: a share of the picture. */
(function (global) {
  'use strict';

  var A = '../../ravilo/assets/';

  var FRAMES = {
    opening:   A + 'bbb-backdrop-opening.png',
    rodents:   A + 'bbb-backdrop-rodents.png',
    landscape: A + 'bbb-backdrop-landscape.png',
    bunny:     A + 'bbb-backdrop-bunny.png'
  };

  /* ── the items ─────────────────────────────────────────────────────────────────────────── */
  var ITEMS = {
    bbb: {
      title: 'Big Buck Bunny', year: 2008, kind: 'Film', matched: true,
      poster: A + 'big-buck-bunny-poster.jpg', posterPx: [1500, 2122],
      logo: A + 'bbb-logo.png', runtime: '09:56'
    },
    evening: {
      title: 'The Evening Hour', kind: 'Series', matched: false, seasons: 2, episodes: 24,
      feed: 'broadcaster page',
      /* its poster is the broadcaster's 16:9 page picture — so it is "Not poster-shaped" */
      poster: FRAMES.landscape, posterPx: [1920, 1080], backdrop: null, logo: null
    },
    v1: { title: 'Video V1', kind: 'Home video', runtime: '00:12:40' },
    classics: {
      name: 'Classics',
      brand: 'linear-gradient(135deg, #3b2a78 0%, #15102e 100%)',
      stops: [['#3b2a78', 0], ['#15102e', 100]], angle: 135,
      pad: [14, 20, 14, 20],          /* T R B L, padding_logo */
      tile: [224, 94]                 /* ChannelButtonSpec, the tile's ratio */
    }
  };

  /* ── snapshots: FR-2. Series snapshots carry their episode. ────────────────────────────── */
  var SHOTS = [
    { src: FRAMES.opening,   at: '00:42', ep: 'S1 E2',  px: '1920 × 1080' },
    { src: FRAMES.rodents,   at: '03:10', ep: 'S1 E5',  px: '1920 × 1080' },
    { src: FRAMES.landscape, at: '05:27', ep: 'S1 E9',  px: '1920 × 1080' },
    { src: FRAMES.bunny,     at: '07:55', ep: 'S2 E1',  px: '1920 × 1080' },
    { src: FRAMES.rodents,   at: '09:31', ep: 'S2 E6',  px: '1920 × 1080', pos: '80% 50%' },
    { src: FRAMES.bunny,     at: '11:04', ep: 'S2 E11', px: '1920 × 1080', pos: '20% 50%' }
  ];
  var SHOT_PICKED = 2;   /* the landscape at 05:27 */

  /* ── the poster draft, The Evening Hour, from the 05:27 snapshot ──────────────────────────
     A 2:3 box on a 16:9 frame is 0.375 of its width at full height: 720 × 1080 from 1920 × 1080. */
  var CROP = { x: 0.03, w: 0.375, out: '720 × 1080', from: '1080p frame' };
  var FIT  = { out: '1920 × 2880', from: '1080p frame' };
  var ENLARGED = { factor: 2, from: '720 × 1080', out: '1440 × 2160' };

  var FONTS = [
    { id: 'sg',  name: 'Space Grotesk',    fam: "'Space Grotesk'",    w: 700, note: 'The admin’s own display face' },
    { id: 'bb',  name: 'Bebas Neue',       fam: "'Bebas Neue'",       w: 400, note: 'Tall, condensed capitals' },
    { id: 'ab',  name: 'Archivo Black',    fam: "'Archivo Black'",    w: 400, note: 'Heavy grotesque' },
    { id: 'pf',  name: 'Playfair Display', fam: "'Playfair Display'", w: 700, note: 'High-contrast serif' },
    { id: 'cv',  name: 'Caveat',           fam: "'Caveat'",           w: 700, note: 'Handwritten — home videos' }
  ];

  /* Swatches: six from the picture under the crop (FR-10.1 median cut), plus white and black.
     These six were read off the 05:27 crop by eye at 64 × 64 — the build computes them. */
  var SWATCHES = ['#c8dcea', '#7fa83a', '#d6e86a', '#4a3a2c', '#c07038', '#5d7f9a', '#ffffff', '#000000'];
  var SWATCHES_CLASSICS = ['#3b2a78', '#15102e', '#8f7fe0', '#e9e4ff', '#d8b45a', '#5b4bb0', '#ffffff', '#000000'];

  /* Layers. y/h are fractions of the picture height; size is a share of the height (FR-11.1). */
  var LAYERS = {
    title: {
      name: 'The Evening Hour', text: 'The Evening Hour', font: 'bb', size: 0.088, align: 'center',
      ls: 0.02, lh: 1.0, x: 0.5, y: 0.155,
      fill: { kind: 'gradient', a: '#ffffff', b: '#f2d48a', angle: 180 },
      edge: { kind: 'shadow', color: '#000000', strength: 55 }
    },
    titlePlain: {
      name: 'The Evening Hour', text: 'The Evening Hour', font: 'bb', size: 0.088, align: 'center',
      ls: 0.02, lh: 1.0, x: 0.5, y: 0.155,
      fill: { kind: 'solid', a: '#ffffff' }, edge: { kind: 'none' }
    },
    tag: {
      name: 'Every Sunday', text: 'Every Sunday', font: 'cv', size: 0.06, align: 'center',
      ls: 0, lh: 1.1, x: 0.5, y: 0.86,
      fill: { kind: 'solid', a: '#ffffff' }, edge: { kind: 'shadow', color: '#000000', strength: 40 }
    },
    /* the house style, *Evening title*, applied: Space Grotesk 9 %, white, shadow 40 %, bottom centre */
    styled: {
      name: 'The Evening Hour', text: 'The Evening Hour', font: 'sg', size: 0.09, align: 'center',
      ls: 0, lh: 1.05, x: 0.5, y: 0.70, wrap: true,   /* wraps at the safe margin: REPORT.md, open question */
      fill: { kind: 'solid', a: '#ffffff' }, edge: { kind: 'shadow', color: '#000000', strength: 40 }
    },
    /* Big Buck Bunny backdrop: a layer the admin typed, placed bottom-left, under the TV's scrim */
    bbbLow: {
      name: 'Big Buck Bunny', text: 'Big Buck Bunny', font: 'ab', size: 0.085, align: 'left',
      ls: -0.01, lh: 1.0, x: 0.06, y: 0.70,
      fill: { kind: 'solid', a: '#ffffff' }, edge: { kind: 'outline', color: '#1d2a10', strength: 30 }
    },
    classics: {
      name: 'Classics', text: 'Classics', font: 'pf', size: 0.50, align: 'center',
      ls: 0.02, lh: 1.0, x: 0.5, y: 0.22,
      fill: { kind: 'gradient', a: '#ffffff', b: '#d8b45a', angle: 90 },
      edge: { kind: 'glow', color: '#8f7fe0', strength: 35 }
    }
  };

  /* WCAG ratios this round measured on the stand-in pixels (contrast.py beside this file). */
  /* Average under the title box #deeef0 (the sky). The gradient's worse stop is 1.21 : 1 too, but that
     layer has a shadow, so FR-10.2 shows no warning on it. */
  var CONTRAST = { titlePlain: '1.2 : 1', gradientWorse: '1.2 : 1' };

  var STYLES = [
    { name: 'Evening title', font: 'Space Grotesk', size: '9 %', fill: 'white', edge: 'shadow 40 %',
      place: 'bottom centre', tpl: '{title}' }
  ];

  /* ── Ravilo's slots: FR-9's ONE table. Each line names the file the build copies it from.
     Fractions of the target picture. The build replaces each value with the cited constant and
     ArtworkGuidesTest holds it; where this round could not read a constant it says so. ────── */
  var GUIDES = {
    poster: [
      { id: 'corner', label: 'Rounded corner', src: 'Theme Colors.kt tileRadius 12 dp of a 150 dp tile', r: 0.08 },
      { id: 'badges', label: 'Badges', src: 'Tile.kt TopStart badge row, padding 8 dp', x: 0, y: 0, w: 0.56, h: 0.13 },
      { id: 'mark', label: 'Mark', src: 'Tile.kt TopEnd RadioMarkPlate, padding 8 dp', x: 0.76, y: 0, w: 0.24, h: 0.13 },
      { id: 'progress', label: 'Progress', src: 'Tile.kt BottomStart, 4 dp bar + downloaded mark', x: 0, y: 0.9, w: 0.42, h: 0.1 }
    ],
    backdrop: [
      { id: 'tint', label: 'TV scrim', src: 'HeroScrims.kt tint 0 → .55 at 82 → 35 %', x: 0, y: 0, w: 0.55, h: 1 },
      { id: 'floor', label: 'TV floor', src: 'HeroScrims.kt homeFloor .55 → 1.0', x: 0, y: 0.55, w: 1, h: 0.45 },
      { id: 'logo', label: 'TV logo', src: 'FocusDetailScrims.kt logo box (value to read in the build)', x: 0.05, y: 0.50, w: 0.36, h: 0.24 },
      { id: 'phone', label: 'Phone hero', src: 'phone hero crop, centred (value to read in the build)', x: 0.29, y: 0, w: 0.42, h: 1 }
    ]
  };

  /* ── the Artwork tab, FR-1 / FR-14 ─────────────────────────────────────────────────────── */
  var PREVIOUS = [
    { src: FRAMES.landscape, shape: '16:9', when: '24 Dec, 21:14', what: 'Fetched' },
    { src: FRAMES.landscape, shape: '2:3', when: '25 Dec, 10:02', what: 'Made here', pos: '22% 50%', fit: true }
  ];

  var RAIL = [
    { group: 'Item artwork' },
    { label: 'Poster', sub: '2:3 · on disk', ok: true, sel: true },
    { label: 'Backdrop', sub: '16:9 · missing', ok: false },
    { label: 'Logo', sub: 'free · on disk', ok: true },
    { group: 'Season posters' },
    { label: 'Season 1', sub: 'missing', ok: false },
    { label: 'Season 2', sub: 'missing', ok: false }
  ];

  /* ── Artwork to make, FR-12 ────────────────────────────────────────────────────────────── */
  var MISSING = {
    total: 37,
    problems: ['No poster', 'Not poster-shaped', 'No backdrop', 'No logo', 'Seasons without a poster'],
    kinds: ['Films', 'Series', 'Music videos', 'Home videos'],
    rows: [
      { title: 'Video V1', kind: 'Home video', poster: null, badges: ['No poster', 'No backdrop', 'No logo'], home: true },
      { title: 'The Evening Hour', kind: 'Series · 2 seasons', poster: FRAMES.landscape, wide: true,
        badges: ['Not poster-shaped', 'No backdrop', 'No logo', '2 seasons without a poster'] },
      { title: 'Film F1', kind: 'Film', poster: null, badges: ['No poster', 'No backdrop'] },
      { title: 'Film F2', kind: 'Film', poster: null, badges: ['No logo'] },
      { title: 'Series S1', kind: 'Series · 1 season', poster: null, badges: ['No poster', '1 season without a poster'] }
    ]
  };

  var NAV = {
    pre: ['Dashboard', 'Library', 'Activity'],
    groups: [
      { label: 'Setup', items: ['Metadata', 'Settings'] },
      { label: 'Ravilo', items: ['Layout', 'Live TV', 'Requests', 'Users &amp; devices', 'Preferences'] }
    ]
  };

  var STEPS = ['Pick a picture', 'Crop and fix', 'Text'];

  global.AS = {
    FRAMES: FRAMES, ITEMS: ITEMS, SHOTS: SHOTS, SHOT_PICKED: SHOT_PICKED, CROP: CROP, FIT: FIT,
    ENLARGED: ENLARGED, FONTS: FONTS, SWATCHES: SWATCHES, SWATCHES_CLASSICS: SWATCHES_CLASSICS,
    LAYERS: LAYERS, CONTRAST: CONTRAST, STYLES: STYLES, GUIDES: GUIDES, PREVIOUS: PREVIOUS,
    RAIL: RAIL, MISSING: MISSING, NAV: NAV, STEPS: STEPS
  };
}(window));
