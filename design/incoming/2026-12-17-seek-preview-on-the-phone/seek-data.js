/* seek-data.js — every number in every picture of this round comes from here.
 *
 * The stand-in title, its duration, the playing position, the three drag positions and the cast
 * target are the brief's, exactly. The pictures are stand-in stills: a generated dark landscape per
 * moment (sky, a low sun or moon, three ridges, sometimes water), never a frame from a library. A
 * moment is one 10 s tile of a 10 x 10 sheet, so two times inside the same 10 s share a picture,
 * which is what the product does.
 */
(function () {
  'use strict';

  var D = {
    series: 'Northbound',
    se: 'S2 · E5',
    episode: 'The Long Crossing',
    durationS: 44 * 60 + 12,          // 44:12
    playingS: 18 * 60 + 4,            // 18:04
    castTarget: 'Living room TV',

    /* the drag positions the brief names */
    drags: { left: 41, mid: 21 * 60 + 30, right: 43 * 60 + 50 },
    /* a chain of three double-taps on the right half: +10 s each (R244 FR-R244-5) */
    tapStepS: 10, tapCount: 3,

    /* the sheet: 10 x 10 tiles of 320 x 180 px at one tile per 10 s (DEB-5849) */
    sheet: { cols: 10, rows: 10, tileW: 320, tileH: 180, everyS: 10 },
    /* Pixel 9 */
    density: 2.625,
    portrait: { w: 412, h: 915 },
    landscape: { w: 915, h: 412 },

    /* the tile on the phone — the open decision's two sizes */
    tile: {
      portrait: { w: 160, h: 90 },
      landscape: { w: 200, h: 112 },
      landscapeSmall: { w: 160, h: 90 }
    }
  };

  D.tapS = D.tapStepS * D.tapCount;                 // +30
  D.tapTargetS = D.playingS + D.tapS;               // 18:34

  /* m:ss under an hour, h:mm:ss over — PlayerHandsetChrome.hmsLabel, exactly */
  D.hms = function (s) {
    s = Math.max(0, Math.floor(s));
    var h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), x = s % 60;
    var p = function (n) { return (n < 10 ? '0' : '') + n; };
    return h > 0 ? h + ':' + p(m) + ':' + p(x) : m + ':' + p(x);
  };
  D.frac = function (s) { return Math.min(1, Math.max(0, s / D.durationS)); };
  D.tileIndex = function (s) { return Math.floor(s / D.sheet.everyS); };

  /* the stand-in stills, one per tile index. Hues are dusk-to-night; nothing here is a real frame. */
  var LOOKS = [
    { sky: ['#13233f', '#3a4f78', '#c98a6a'], orb: '#ffd9a8', orbY: 64, water: false },  // dawn on a ridge
    { sky: ['#0a1426', '#1d3557', '#4f7d96'], orb: '#e8f1ff', orbY: 30, water: true },   // night, moon on water
    { sky: ['#1a1030', '#4a2950', '#e0784a'], orb: '#ffcf7a', orbY: 70, water: true },   // last light on the sea
    { sky: ['#0d1b2a', '#274060', '#7fa6b8'], orb: '#f4f8ff', orbY: 40, water: false }   // grey morning, fjord
  ];
  function lcg(seed) { var s = (seed * 9301 + 49297) % 233280; return function () { s = (s * 9301 + 49297) % 233280; return s / 233280; }; }
  D.look = function (s) {
    var i = D.tileIndex(s), r = lcg(i + 7);
    var base = LOOKS[Math.floor(s / 240) % LOOKS.length];   // a "shot" lasts four minutes; tiles inside it vary
    var ridges = [0, 1, 2].map(function (k) {
      var pts = [], n = 7 + k * 2, top = 46 + k * 11;
      for (var j = 0; j <= n; j++) pts.push([Math.round(j / n * 1000) / 10, Math.round((top + (r() - .5) * (22 - k * 5)) * 10) / 10]);
      return pts;
    });
    return { sky: base.sky, orb: base.orb, orbX: 18 + Math.round(r() * 64), orbY: base.orbY, water: base.water, ridges: ridges };
  };

  window.SEEK = D;
})();
