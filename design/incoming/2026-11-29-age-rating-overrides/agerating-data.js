/* agerating-data.js — every number, code, title and count this round draws.
   ONE data file for all three surfaces (the title page's card, the phone width, the
   Metadata → Age ratings section), so "do these pictures agree with each other?" is
   something a reviewer can check rather than trust.

   Everything here is invented stand-in data named exactly as the brief names it, except
   the five country scales and the tier function, which are the product's own:

   - REGIONS' codes are the catalog's scales, verbatim from the brief's table.
   - tierFor() is a transcription of CertificationResolver.tierFor (commonMain), so the
     `.cert lvl-N` colour on every chip in every picture is the one production would give
     that code. It is not a lookup table written by hand beside it.
   - resolve() is a transcription of CertificationResolver.resolve: the first cascade region
     the title's raw TMDB map has a code for wins, and there is no fallback outside the
     cascade. A picture that shows a resolution shows this function's answer.

   The age map is the brief's stand-in map, with 6 and 9 deliberately absent so state (f)
   can be drawn. Nothing in this file knows about an override: an override is a parameter
   the kit applies on top, which is also how the server would hold it. */
window.AR = (function () {
  'use strict';

  /* ------------------------------------------------------------------ the catalog's scales */
  var REGIONS = {
    DK: { name: 'Denmark', system: 'Medierådet', codes: ['A', '7', '11', '15'] },
    SE: { name: 'Sweden', system: 'Statens medieråd', codes: ['Btl', '7', '11', '15'] },
    NO: { name: 'Norway', system: 'Medietilsynet', codes: ['A', '6', '9', '12', '15', '18'] },
    US: { name: 'United States', system: 'MPA', codes: ['G', 'PG', 'PG-13', 'R', 'NC-17'] },
    GB: { name: 'United Kingdom', system: 'BBFC', codes: ['U', 'PG', '12', '15', '18'] },
    /* not on the cascade; drawn only as "TMDB also has" */
    FR: { name: 'France', system: 'CNC', codes: ['U', '10', '12', '16', '18'] },
    IT: { name: 'Italy', system: 'Revisione cinematografica', codes: ['T', '6+', '14+', '18+'] }
  };

  /* the stand-in cascade, Settings → Metadata → Age ratings */
  var CASCADE = ['DK', 'SE', 'NO', 'US', 'GB'];

  /* the stand-in age map. 6 and 9 are deliberately missing. */
  var AGEMAP = {
    'A': 0, 'Btl': 0, 'U': 0, 'G': 0,
    '7': 7, 'PG': 7,
    '11': 11,
    '12': 12, '12A': 12,
    'PG-13': 13,
    '15': 15,
    'R': 17,
    '18': 18, 'NC-17': 18
  };

  /* ------------------------------------------------------- the product's own two functions */

  /* CertificationResolver.tierFor, transcribed. Decides the .cert lvl-N colour. */
  function tierFor(code) {
    var NAMED = {
      'A': 0, 'U': 0, 'G': 0, 'AL': 0, 'L': 0, 'AA': 0, 'AAA': 0,
      'TV-Y': 0, 'TV-G': 0, 'BTL': 0, 'NR': 0,
      'PG': 1, 'TV-PG': 1,
      'TV-Y7': 2, '12A': 2,
      'PG-13': 3, 'TV-14': 3,
      'R': 4, 'NC-17': 4, 'TV-MA': 4, 'R18': 4
    };
    var up = String(code).trim().toUpperCase();
    if (Object.prototype.hasOwnProperty.call(NAMED, up)) return NAMED[up];
    var digits = up.match(/^\d+/);
    if (digits) {
      var n = parseInt(digits[0], 10);
      if (n <= 5) return 0;
      if (n <= 8) return 1;
      if (n <= 12) return 2;
      if (n <= 15) return 3;
      return 4;
    }
    return 2;
  }

  /* CertificationResolver.resolve, transcribed: first cascade region TMDB has a code for,
     no fallback outside the cascade. Returns null for "no rating". */
  function resolve(tmdb) {
    for (var i = 0; i < CASCADE.length; i++) {
      var code = tmdb[CASCADE[i]];
      if (code) return { region: CASCADE[i], code: code, tier: tierFor(code) };
    }
    return null;
  }

  /* The walk itself, for the card's trace box: one row per cascade region. */
  function trace(tmdb) {
    var used = false;
    return CASCADE.map(function (rg) {
      if (used) return { region: rg, outcome: 'rest' };
      if (tmdb[rg]) { used = true; return { region: rg, outcome: 'use', code: tmdb[rg], tier: tierFor(tmdb[rg]) }; }
      return { region: rg, outcome: 'skip' };
    });
  }

  /* What TMDB holds that the cascade cannot reach — the shipped "TMDB also has" line. */
  function outside(tmdb) {
    return Object.keys(tmdb).filter(function (rg) { return CASCADE.indexOf(rg) < 0; }).sort();
  }

  /* The age the map gives a code, or null when the code has no row — which the brief's
     own words call a gate value: no row means the title is treated as 18. */
  function ageFor(code) {
    return Object.prototype.hasOwnProperty.call(AGEMAP, code) ? AGEMAP[code] : null;
  }

  /* How an age reads in Ravilo. 0 is the only one with a name of its own. */
  function ageLabel(age) {
    if (age === null) return 'treated as 18';
    return age === 0 ? 'all ages' : age + ' and over';
  }

  /* ---------------------------------------------------------------------------- the titles */
  var T = {
    lostKite: { nm: 'Pebble &amp; Fern: The Lost Kite', yr: 2002, kind: 'movie', tmdb: {} },
    nightPirates: { nm: 'Pebble &amp; Fern and the Night Pirates', yr: 2005, kind: 'movie', tmdb: { DK: 'A' } },
    aquarium: { nm: 'The Aquarium Night Shift', yr: 2019, kind: 'movie', tmdb: { US: 'PG-13', GB: '12A' } },
    kelp: { nm: 'Kelp &amp; Kettle', yr: '2018–2020', kind: 'series', tmdb: {} },
    fjord: { nm: 'Fjord of Small Bells', yr: 2021, kind: 'movie', tmdb: { FR: 'U' } },
    tidewater: { nm: 'Tidewater Notes', yr: 2019, kind: 'movie', tmdb: {} }
  };

  /* The collection and the studio the bulk-by-scope option selects. */
  var COLLECTION = 'Pebble &amp; Fern Collection';
  var STUDIO = 'Little Harbour Studio';

  /* ------------------------------------------------- the 23 titles that resolve to no rating
     The seven Pebble &amp; Fern films, then the four the brief names, then thirteen more.
     `tmdb` is the raw map, so every row's REASON is derived by resolve()/outside() below and
     not written out by hand: a row saying "outside your cascade" is a row whose raw map has
     a code the cascade cannot reach. */
  var UNRATED = [
    { nm: 'Pebble &amp; Fern Sing Along', yr: 2001, kind: 'movie', tmdb: {}, pf: 1 },
    { nm: 'Pebble &amp; Fern: The Lost Kite', yr: 2002, kind: 'movie', tmdb: {}, pf: 1 },
    { nm: 'Pebble &amp; Fern: Snow on the Hill', yr: 2003, kind: 'movie', tmdb: {}, pf: 1 },
    { nm: 'Pebble &amp; Fern and the Night Pirates', yr: 2005, kind: 'movie', tmdb: {}, pf: 1 },
    { nm: 'Pebble &amp; Fern: The Lighthouse Picnic', yr: 2012, kind: 'movie', tmdb: {}, pf: 1 },
    { nm: 'Pebble &amp; Fern: Rain Day', yr: 2013, kind: 'movie', tmdb: {}, pf: 1 },
    { nm: 'Pebble &amp; Fern: The Lantern Fair', yr: 2014, kind: 'movie', tmdb: {}, pf: 1 },
    { nm: 'Tidewater Notes', yr: 2019, kind: 'movie', tmdb: {} },
    { nm: 'Kelp &amp; Kettle', yr: '2018–2020', kind: 'series', tmdb: {} },
    { nm: 'Fjord of Small Bells', yr: 2021, kind: 'movie', tmdb: { FR: 'U' } },
    { nm: 'Barnacle Opera', yr: 2016, kind: 'movie', tmdb: {} },
    { nm: 'Nine Buckets of Fog', yr: 2011, kind: 'movie', tmdb: {} },
    { nm: 'The Gull Who Counted', yr: 2014, kind: 'movie', tmdb: {} },
    { nm: 'Mittens for a Lighthouse', yr: 2008, kind: 'movie', tmdb: {} },
    { nm: 'Grandmother&rsquo;s Radio Hour', yr: '2017–2019', kind: 'series', tmdb: {} },
    { nm: 'Cod, Comma, Cod', yr: 2020, kind: 'movie', tmdb: {} },
    { nm: 'Saltwater Lullaby', yr: 2004, kind: 'movie', tmdb: {} },
    { nm: 'The Unremarkable Whale', yr: 2015, kind: 'movie', tmdb: {} },
    { nm: 'Puffin Postal Service', yr: '2015–2016', kind: 'series', tmdb: {} },
    { nm: 'Teapot Mountain', yr: 2010, kind: 'movie', tmdb: {} },
    { nm: 'Four Socks and a Storm', yr: 2019, kind: 'movie', tmdb: {} },
    { nm: 'The Very Slow Elevator', yr: 2013, kind: 'movie', tmdb: { IT: 'T' } },
    { nm: 'Hedgehog Weather Report', yr: '2021–', kind: 'series', tmdb: {} }
  ];

  var LIBRARY_TOTAL = 412;

  /* ------------------------------------------------------------------- the ladder's numbers
     One row per mapped certification with the count of library items carrying it, so the
     ladder's chips ("0+ · 4 certs · 74 items") are a sum of this list and not three
     hand-written numbers. 384 mapped + 5 on an unmapped code + 23 with no rating = 412. */
  var CERTS = [
    { v: 'A', sys: 'Denmark', n: 30 }, { v: 'Btl', sys: 'Sweden', n: 9 },
    { v: 'U', sys: 'BBFC', n: 23 }, { v: 'G', sys: 'MPA', n: 12 },
    { v: '7', sys: 'Denmark', n: 56 }, { v: 'PG', sys: 'MPA', n: 48 },
    { v: '11', sys: 'Denmark', n: 37 },
    { v: '12', sys: 'BBFC', n: 29 }, { v: '12A', sys: 'BBFC', n: 8 },
    { v: 'PG-13', sys: 'MPA', n: 61 },
    { v: '15', sys: 'Denmark', n: 44 },
    { v: 'R', sys: 'MPA', n: 19 },
    { v: '18', sys: 'BBFC', n: 6 }, { v: 'NC-17', sys: 'MPA', n: 2 }
  ];
  /* the two codes seen in the library that the map has no row for — the tab's existing
     "Unmapped certifications" list, and the reason state (f) can happen at all */
  var UNMAPPED = [{ v: '9', sys: 'Norway', n: 2 }, { v: '6', sys: 'Norway', n: 3 }];

  /* The ladder, built from CERTS + AGEMAP. `extra` is overrides counted into a rung. */
  function ladder(extra) {
    var byAge = {};
    CERTS.forEach(function (c) {
      var a = AGEMAP[c.v];
      (byAge[a] = byAge[a] || { certs: 0, items: 0, extra: 0 });
      byAge[a].certs++; byAge[a].items += c.n;
    });
    if (extra) { byAge[extra.age].items += extra.n; byAge[extra.age].extra = extra.n; }
    return Object.keys(byAge).map(Number).sort(function (a, b) { return a - b; })
      .map(function (a) {
        return { age: a, certs: byAge[a].certs, items: byAge[a].items, extra: byAge[a].extra };
      });
  }

  /* ------------------------------------------------------------- who set an override, and when */
  var SET_BY = 'admin';
  var SET_WHEN = '29 Nov 2026';

  /* A deterministic poster stand-in: no artwork file is loaded, so no picture in this round
     can be a capture of anything. The gradient is a hash of the title and stays dark in both
     themes, because a poster is a picture and not a surface. */
  function grad(s) {
    var h = 0;
    for (var i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) >>> 0;
    var a = h % 360, b = (a + 38) % 360;
    return 'linear-gradient(150deg, hsl(' + a + ' 40% 34%), hsl(' + b + ' 36% 17%))';
  }
  function initials(s) {
    return s.replace(/&amp;|&rsquo;/g, ' ').split(/\s+/).filter(Boolean)
      .slice(0, 2).map(function (w) { return w[0].toUpperCase(); }).join('');
  }

  return {
    REGIONS: REGIONS, CASCADE: CASCADE, AGEMAP: AGEMAP, T: T, UNRATED: UNRATED,
    CERTS: CERTS, UNMAPPED: UNMAPPED, LIBRARY_TOTAL: LIBRARY_TOTAL,
    COLLECTION: COLLECTION, STUDIO: STUDIO, SET_BY: SET_BY, SET_WHEN: SET_WHEN,
    tierFor: tierFor, resolve: resolve, trace: trace, outside: outside,
    ageFor: ageFor, ageLabel: ageLabel, ladder: ladder, grad: grad, initials: initials
  };
})();
