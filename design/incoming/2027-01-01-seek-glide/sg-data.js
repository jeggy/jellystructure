/* The seek glide's speed mark, the phone swipe's picture, a double-tap run — every value the frames draw and
   measure.mjs measures. One file for both, so a number in REPORT.md and a pixel in a PNG cannot drift apart.

   TV sizes are dp on the 1920 × 1080 stage at 2 px a dp, read from the Kotlin as it ships:
     PlayerCalmChrome.kt  — calmMetrics(TV), CalmSeekBar (4 → 7 dp, knob 4.5 → 8, focusRing over the groove), the shelf
                            (calmShelfBrush, DEB-11753: aurora 74 %, graphite 76 %, midnight 56 %, noir 54 %),
                            CalmScrubPreview → ScrubPreviewTileOverlay(160 × 90, radius 8, gap 6, time 19 sp mono bold, 10 dp above it)
     the 2026-12-31 round's pc-data.js — the chrome's heights above the foot, the shelf's curve (copied, not linked: that round is
                            pruned at its adoption and this one must still render)
   Phone sizes are dp on a Pixel 9 (412 × 915, 2.625 px a dp):
     upright   — HandsetPlayerChrome as the mockup draws it (ravilo-mobile-player.css .mp-*), the 2026-12-17 round's .mp-trick
     sideways  — the new player's phone surface, calmMetrics(PHONE): padH 44, play 56, pill 48, times 13 sp
   The stand-in is the brief's, exactly. The stills are the 2026-12-17 round's generator (copied): sky, a low sun or moon,
   three ridges, sometimes water; one per 10 s tile of a 10 × 10 sheet of 320 × 180 px; never a frame from a library. */
(function (root) {
  'use strict';
  var D = {};

  /* ---- the stand-in ------------------------------------------------------------------------------------ */
  D.series = 'Northbound';
  D.logo = ['NORTH', 'BOUND'];          /* the wordmark, light then bold, as the player draws a series logo */
  D.se = 'S2 · E5';
  D.episode = 'The Long Crossing';
  D.durationS = 44 * 60 + 12;            /* 44:12 */
  D.playingS = 18 * 60 + 4;              /* 18:04 */
  D.clockAtPlaying = 21 * 60 + 14;       /* the wall says 21:14 at 18:04 (minutes of the day) */
  D.bufferedS = 19 * 60 + 40;

  /* FR-1's values (spec f19a79583: the ramp replaced the three steps) */
  D.STEP = { back: 10, fwd: 30 };
  D.LAND_S = 0.8;
  D.RAMP = { holdAfter: 0.4, start: 30, doubleEvery: 0.8, minTop: 240, titlePasses: 5, takeBack: 0.2 };
  D.topSpeed = function (runtimeS) { return Math.max(D.RAMP.minTop, runtimeS / D.RAMP.titlePasses); };
  D.TOP = Math.round(D.topSpeed(44 * 60 + 12));                  /* 530× on a 44:12 episode */
  /* speed after `held` seconds down (the hold begins at 0.4 s) */
  D.speedAt = function (held, top) {
    var r = Math.max(0, held - D.RAMP.holdAfter);
    return Math.min(top || D.TOP, D.RAMP.start * Math.pow(2, r / D.RAMP.doubleEvery));
  };
  /* how far up the ramp a speed is, 0 at 30×, 1 at the top — on a log scale, since the ramp doubles */
  D.rampFrac = function (x, top) { top = top || D.TOP; return Math.min(1, Math.max(0, Math.log(x / D.RAMP.start) / Math.log(top / D.RAMP.start))); };
  D.heldFor = function (x) { return D.RAMP.holdAfter + D.RAMP.doubleEvery * Math.log(x / D.RAMP.start) / Math.LN2; };

  /* the brief's new targets (Bárður, 01:42Z): from 18:04, by seconds held */
  D.TV = {
    tap:  { id: 'tap',          dir: +1, held: 0, x: 0,     to: 18 * 60 + 34 },   /* one tap, +30 s: no glide, no mark */
    h1:   { id: 'fwd-held-1s',  dir: +1, held: 1, x: 50,    to: 18 * 60 + 57 },
    h2:   { id: 'fwd-held-2s',  dir: +1, held: 2, x: 120,   to: 20 * 60 + 17 },
    h3:   { id: 'fwd-held-3s',  dir: +1, held: 3, x: 285,   to: 23 * 60 + 28 },
    h4:   { id: 'fwd-held-4s-top', dir: +1, held: 4, x: 530, to: 30 * 60 + 42, top: true },
    b2:   { id: 'back-held-2s', dir: -1, held: 2, x: 120,   to: 16 * 60 + 10 }
  };
  D.SWIPE = { fwd: { dir: +1, by: 90, to: 19 * 60 + 34 }, back: { dir: -1, by: -45, to: 17 * 60 + 19 } };
  D.SWIPE_SPAN_S = 180;                  /* FR-4: 3 minutes for the width of the video */
  D.RUN = { taps: 3, total: 90, to: 19 * 60 + 34 };

  /* ---- TV themes (theme/Colors.kt) ------------------------------------------------------------------- */
  D.THEMES = {
    aurora:   { ring: '#8e82ff', accent: '#7b6ef0', accentS: '#3fb6f5', shelf: 0.74 },
    midnight: { ring: '#28e6d6', accent: '#19d6c6', accentS: '#2a8cf0', shelf: 0.56 },
    noir:     { ring: '#ffcf6b', accent: '#f5b542', accentS: '#e0792f', shelf: 0.54 },
    graphite: { ring: '#4f8ef0', accent: '#4f8ef0', accentS: '#4f8ef0', shelf: 0.76 }
  };
  D.INK = '#0a0c13';
  D.FLOOR_ICON = 3;      /* SKILL-house: an icon that carries meaning ≥ 3 : 1 */
  D.FLOOR_TEXT = 4.5;

  /* ---- TV chrome geometry (dp above the screen's foot; pc-data.js) ------------------------------------- */
  var G = D.GEO = {
    screenW: 960, screenH: 540, gutter: 48, foot: 27, row: 44, pill: 32, play: 44, rowGap: 6, times: 16, barBand: 24,
    barFocus: 7, knobFocus: 8, shadeBand: 300,
    tileW: 160, tileH: 90, tileR: 8, tileGap: 6, timeGap: 10, timeSp: 19, timeLine: 24
  };
  G.timesBottom = G.foot + G.row + G.rowGap;              /* 77 */
  G.barMid = G.timesBottom + G.times + G.barBand / 2;     /* 105 */
  G.barTop = G.barMid + G.barBand / 2;                    /* 117 */
  G.timeBottom = G.barTop + G.tileGap;                    /* 123: the time under the tile, its foot */
  G.timeMid = G.timeBottom + G.timeLine / 2;              /* 135 */
  G.tileBottom = G.timeBottom + G.timeLine + G.timeGap;   /* 157 */
  G.tileTop = G.tileBottom + G.tileH;                     /* 247 */
  G.barW = G.screenW - 2 * G.gutter;                      /* 864 */

  /* the shipped shelf: clear at 300 dp, easing in (smoothstep) to `v` at the bar's top and holding it to the foot, never
     lighter than the old ramp (black 82 % at the foot, clear at 300) */
  D.shadeRamp = function (h) { return 0.82 * Math.max(0, 300 - h) / 300; };
  D.shade = function (theme, h) {
    var v = D.THEMES[theme].shelf, t = Math.min(1, Math.max(0, (300 - h) / (300 - G.barTop)));
    return Math.max(D.shadeRamp(h), v * t * t * (3 - 2 * t));
  };

  /* ---- the speed mark: three options for a ramp with no steps ---------------------------------------- */
  /* A · streak: one solid chevron with a white streak trailing behind it; the streak lengthens with the ramp (log scale,
       6 dp at 30× to 40 dp at the top) — continuous, as the speed is.
     B · chevrons at thresholds: ▶▶ from the start, ▶▶▶ from 100× (ten preview pictures a second: past it a viewer stops
       seeing each picture), ▶▶▶▶ at the top speed. Rising reads as 2 → 3; the top reads as 4, and nothing else shows it.
     C · number: two chevrons and the speed, "120×", as it climbs. */
  D.MARK = {
    ink: '#ffffff',
    gap: 8,                              /* dp from the time's edge */
    chev: { w: 9, h: 13, pitch: 9 },     /* each chevron 9 × 13 dp — the time's cap height at 19 sp — touching tip to base */
    thresholds: [100],                   /* B: a third chevron from 100×; a fourth only at the top */
    streak: { chevW: 9, chevH: 13, min: 6, max: 40, head: 5, tail: 1.5 },   /* A: the streak's length (dp) and its thickness at the head / the tail */
    number: { chevW: 7, chevH: 10, sp: 19, afterChev: 5 }
  };
  D.chevCount = function (x, top) { return !x ? 0 : x >= (top || D.TOP) ? 4 : x >= D.MARK.thresholds[0] ? 3 : 2; };
  D.streakLen = function (x, top) { var S = D.MARK.streak; return S.min + (S.max - S.min) * D.rampFrac(x, top); };
  /* reduced motion: A's streak moves on only at each doubling and at the top; B is already stepped; C shows the doublings */
  D.reducedSpeed = function (x, top) { top = top || D.TOP; if (x >= top) return top; var k = Math.floor(Math.log(x / D.RAMP.start) / Math.LN2 + 1e-9); return D.RAMP.start * Math.pow(2, k); };
  D.MARK_OPTIONS = ['chevrons', 'streak', 'number'];
  D.MARK_RECOMMENDED = 'chevrons';
  D.MARK_FADE_MS = 120;                  /* a new chevron appears over 120 ms; reduced motion: a cut */

  /* ---- Samsung (ravilo-screen/wgt/screen.css, px on its 1920 canvas) ----------------------------------- */
  D.SAMSUNG = {
    ring: '#8e82ff',                     /* the aurora colour face, the only theme it has */
    chip: { bg: '#ffffff', ink: '#0a0c13', fontPx: 24 },
    chev: { w: 14, h: 20, pitch: 14, gap: 10 },   /* the TV's chevron at the chip's type size (24 px, cap ≈ 17) */
    options: ['in-chip', 'beside-chip']
  };

  /* ---- the phone ----------------------------------------------------------------------------------------- */
  D.PHONE = {
    density: 2.625,
    up:   { w: 412, h: 915, vidTop: 341.5, vidH: 232 },        /* .mp-vid: 232 tall, centred */
    side: { w: 915, h: 412, padH: 44, barY: 295.5, timesY: 316, rowY: 358, stripH: 48, padTop: 10 },   /* the calm round's heights, lifted 16 dp off the gesture bar (the chrome keeps inside safeDrawing) */
    tile: { w: 160, h: 90, r: 10 },
    bubH: 32, bubGap: 6,
    finger: { tip: 46, clear: 20 },      /* a fingertip's contact is ~8–9 mm, 46 dp; the tile keeps 20 dp above it */
    /* the swipe: where the finger began and where it is now, dp from the video's left edge; the video's width is the span */
    swipe: {
      side: { y: 206, fwd: { x0: 200, x1: 657.5 }, back: { x0: 620, x1: 391.25 } },
      up:   { y: 470, fwd: { x0: 90,  x1: 296 },   back: { x0: 300, x1: 197 } }
    },
    rippleW: 0.38,
    thin: { h: 3, knob: 10, pending: 0.6 },   /* the double-tap run's thin bar: 3 dp, knob 10 dp, the pending stretch white 60 % */
    SKINS: {
      aurora:   { accent: '#7b6ef0', accentS: '#3fb6f5' },
      daylight: { accent: '#5b4ee0', accentS: '#0f73c2' },
      noir:     { accent: '#f5b542', accentS: '#e0792f' }
    }
  };
  D.SWIPE_OPTIONS = ['over-bar', 'centred-high', 'near-finger'];
  D.SWIPE_RECOMMENDED = 'centred-high';
  D.RUN_OPTIONS = ['ripple', 'ripple-bar', 'ripple-tile'];
  D.RUN_RECOMMENDED = 'ripple-bar';

  /* ---- helpers --------------------------------------------------------------------------------------------- */
  D.hms = function (s) {       /* m:ss under an hour, h:mm:ss over — hmsLabel / calmTimestamp, exactly */
    s = Math.max(0, Math.floor(s));
    var h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), x = s % 60, p = function (n) { return (n < 10 ? '0' : '') + n; };
    return h > 0 ? h + ':' + p(m) + ':' + p(x) : m + ':' + p(x);
  };
  D.frac = function (s) { return Math.min(1, Math.max(0, s / D.durationS)); };
  D.clock = function (min) { min = ((Math.round(min) % 1440) + 1440) % 1440; var p = function (n) { return (n < 10 ? '0' : '') + n; }; return p(Math.floor(min / 60)) + ':' + p(min % 60); };
  /* what is left and when it ends, from where the film will be (the chrome shows the target's while a seek is pending) */
  D.left = function (at) { return '−' + D.hms(D.durationS - at); };
  D.endsAt = function (at) { return D.clock(D.clockAtPlaying + (D.durationS - at) / 60); };
  D.tileIndex = function (s) { return Math.floor(s / 10); };

  /* the stand-in stills — the 2026-12-17 round's generator, unchanged */
  var LOOKS = [
    { sky: ['#13233f', '#3a4f78', '#c98a6a'], orb: '#ffd9a8', orbY: 64, water: false },
    { sky: ['#0a1426', '#1d3557', '#4f7d96'], orb: '#e8f1ff', orbY: 30, water: true },
    { sky: ['#1a1030', '#4a2950', '#e0784a'], orb: '#ffcf7a', orbY: 70, water: true },
    { sky: ['#0d1b2a', '#274060', '#7fa6b8'], orb: '#f4f8ff', orbY: 40, water: false }
  ];
  function lcg(seed) { var s = (seed * 9301 + 49297) % 233280; return function () { s = (s * 9301 + 49297) % 233280; return s / 233280; }; }
  D.look = function (s) {
    var i = D.tileIndex(s), r = lcg(i + 7), base = LOOKS[Math.floor(s / 240) % LOOKS.length];
    var ridges = [0, 1, 2].map(function (k) {
      var pts = [], n = 7 + k * 2, top = 46 + k * 11;
      for (var j = 0; j <= n; j++) pts.push([Math.round(j / n * 1000) / 10, Math.round((top + (r() - .5) * (22 - k * 5)) * 10) / 10]);
      return pts;
    });
    return { sky: base.sky, orb: base.orb, orbX: 18 + Math.round(r() * 64), orbY: base.orbY, water: base.water, ridges: ridges };
  };

  root.SG = D;
})(typeof window !== 'undefined' ? window : globalThis);
