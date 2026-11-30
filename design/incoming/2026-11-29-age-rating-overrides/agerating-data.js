/* agerating-data.js — every number, code, title and count this round draws.
   ONE data file for all three surfaces (the title page's card, the phone width, the
   Metadata → Age ratings section), so "do these pictures agree with each other?" is
   something a reviewer can check rather than trust.

   Revision 2 (2026-11-30) follows the owner's answer: the operator sets a BARE AGE 0–18,
   not a region and a code. An age set here therefore has a KIND the server decides when
   saving — `gap` (*until TMDB rates it*) or `replace` (*replaces TMDB*) — and the age a
   title actually has is a function of the kind and of what TMDB holds NOW. That function is
   `effective()` below and it is the only place in the round that decides which age is used:
   no picture writes a precedence out by hand.

   Everything here is invented stand-in data named exactly as the brief names it, except
   the five country scales and the tier function, which are the product's own:

   - REGIONS' codes are the catalog's scales, verbatim from the brief's table.
   - tierFor() is a transcription of CertificationResolver.tierFor (commonMain), so the
     `.cert lvl-N` colour on every chip in every picture is the one production would give
     that code. It is not a lookup table written by hand beside it.
   - resolve() is a transcription of CertificationResolver.resolve: the first cascade region
     the title's raw TMDB map has a code for wins, and there is no fallback outside the
     cascade. A picture that shows a resolution shows this function's answer.

   The age map keeps 6 and 9 unmapped, which is now not a card state of its own but the
   reason FR-2's last paragraph exists: a code that resolves but has no row in the map is
   NOT a TMDB rating, so an age set until TMDB rates it keeps applying. tmdbRating() is
   where that distinction lives. */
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
     no fallback outside the cascade. Returns null for "the cascade resolves nothing". */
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

  /* The age the map gives a code, or null when the code has no row. */
  function ageFor(code) {
    return Object.prototype.hasOwnProperty.call(AGEMAP, code) ? AGEMAP[code] : null;
  }

  /* "A TMDB RATING", in the spec's own words: the cascade resolves a code AND that code has
     a row in the age map. A code that resolves but is unmapped is NOT a TMDB rating — that
     is the distinction FR-2's last paragraph turns on, and the reason mapping a code is what
     lets TMDB take over. Returns {region, code, age} or null. */
  function tmdbRating(tmdb) {
    var r = resolve(tmdb);
    if (!r) return null;
    var a = ageFor(r.code);
    if (a === null) return null;
    return { region: r.region, code: r.code, age: a, tier: r.tier };
  }

  /* FR-1's two kinds of age set here. The SERVER decides which, when saving: `gap` if the
     title had no TMDB rating at that moment, `replace` if it had one. The operator never
     picks it, and nothing in this round lets a picture claim a kind the state would not
     produce — kindAtSave() is what the frames call. */
  var GAP = 'gap', REPLACE = 'replace';
  function kindAtSave(tmdb) { return tmdbRating(tmdb) ? REPLACE : GAP; }

  /* FR-2's table, as one function. `set` is {age, kind, who, when} or null; `tmdb` is the
     title's raw map AS IT IS NOW. Returns which age the title has, where it comes from, and
     whether a stored age is sitting unused because TMDB took over.

       { age, source: 'tmdb'|'set_here'|'none', tookOver: bool, tmdb: <rating|null> }  */
  function effective(tmdb, set) {
    var t = tmdbRating(tmdb);
    if (!set) {
      return t ? { age: t.age, source: 'tmdb', tookOver: false, tmdb: t }
               : { age: 18, source: 'none', tookOver: false, tmdb: null };
    }
    if (set.kind === REPLACE) return { age: set.age, source: 'set_here', tookOver: false, tmdb: t };
    /* kind `gap`: TMDB wins as soon as it has a rating */
    if (t) return { age: t.age, source: 'tmdb', tookOver: true, tmdb: t };
    return { age: set.age, source: 'set_here', tookOver: false, tmdb: null };
  }

  /* How an age reads in Ravilo. 0 is the only one with a name of its own. */
  function ageLabel(age) {
    return age === 0 ? 'all ages' : age + ' and over';
  }

  /* ---------------------------------------------------------------------------- the titles
     The four the brief names, plus the two the first round drew. `set` is the age held in
     jellystructure where a state needs one, and its KIND is never written out: the frames
     build it with kindAtSave() against the TMDB map the title had AT THAT MOMENT, which for
     nightPirates is deliberately not the map it has now. */
  var T = {
    /* no TMDB rating at all — the gap case */
    lostKite: { nm: 'Pebble &amp; Fern: The Lost Kite', yr: 2002, kind: 'movie', tmdb: {} },
    /* TMDB has US PG-13 (13) via the cascade — the replace case */
    aquarium: { nm: 'The Aquarium Night Shift', yr: 2019, kind: 'movie', tmdb: { US: 'PG-13', GB: '12A' } },
    /* had NOTHING when 7 was set; TMDB has since gained DK A (0) — the took-over case.
       `was` is the map it had at save time, so the kind in the picture is derived. */
    nightPirates: {
      nm: 'Pebble &amp; Fern and the Night Pirates', yr: 2005, kind: 'movie',
      tmdb: { DK: 'A' }, was: {}
    },
    /* a series, for the same card on the series page */
    kelp: { nm: 'Kelp &amp; Kettle', yr: '2018–2020', kind: 'series', tmdb: {} },
    /* TMDB holds only a country off the cascade */
    fjord: { nm: 'Fjord of Small Bells', yr: 2021, kind: 'movie', tmdb: { FR: 'U' } }
  };

  var SET_BY = 'admin';
  var SET_WHEN = '29 Nov 2026';

  /* The age set here in each state that holds one, with its kind DERIVED from the map the
     title had when it was saved. */
  var SET = {
    lostKite: { age: 0, kind: kindAtSave(T.lostKite.tmdb), who: SET_BY, when: SET_WHEN },
    aquarium: { age: 7, kind: kindAtSave(T.aquarium.tmdb), who: SET_BY, when: SET_WHEN },
    nightPirates: { age: 7, kind: kindAtSave(T.nightPirates.was), who: SET_BY, when: SET_WHEN },
    kelp: { age: 0, kind: kindAtSave(T.kelp.tmdb), who: SET_BY, when: SET_WHEN }
  };

  /* ------------------------------------------------- the titles that resolve to no rating

     PROD HAS 148 OF THESE, not 23 — which is the whole reason the selection bar has to stay
     in view while scrolling, so the list in the pictures is 148 rows long.

     The first 23 are named one by one, because they are the rows a reader actually reads in
     a picture: the seven Pebble & Fern films the bulk frames tick, then the ones the brief
     names. The remaining 125 are MINTED from invented word pools by gen() below rather than
     typed out — a long list of hand-typed titles is 125 more chances to type something real
     into a public repository, and a generated one cannot name anything the household owns.
     Every row's REASON is still derived by resolve()/outside(): a row saying "outside your
     cascade" is a row whose raw map has a code the cascade cannot reach. */
  var NAMED = [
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

  /* 125 more, minted. A tiny LCG so the set is identical in every render and every theme:
     two frames of the same list must not differ by a row. */
  function gen(n) {
    var ADJ = ['Quiet', 'Salted', 'Wandering', 'Patient', 'Folded', 'Northern', 'Hollow', 'Brittle',
               'Borrowed', 'Tidy', 'Crooked', 'Lantern', 'Woollen', 'Second-hand', 'Sleepless'];
    var NOUN = ['Harbour', 'Ferry', 'Kettle', 'Postman', 'Orchard', 'Gull', 'Sweater', 'Bakery',
                'Rowboat', 'Mitten', 'Cellar', 'Lamplighter', 'Pier', 'Weathervane', 'Chandlery',
                'Doorbell', 'Ledger', 'Hedgerow', 'Beacon', 'Marsh'];
    var TAIL = ['in Winter', 'at Low Tide', 'on a Tuesday', 'and the Long Walk', 'Again',
                'of Small Hours', 'in Translation', 'and Nothing Else', 'by Post', 'at Eleven'];
    var seed = 20261130, out = [];
    /* the HIGH bits, not `seed % m`: an LCG's low bits have a very short period, and the
       first render of this list came back with `Ledger in Winter`, `Ledger in Winter II`,
       `Tidy Ledger`, `The Ledger Again` and `Ledger on a Tuesday` within ten rows of each
       other, which reads as a bug in the list rather than as a library */
    function r(m) { seed = (seed * 1103515245 + 12345) % 2147483648; return Math.floor(seed / 65536) % m; }
    for (var i = 0; i < n; i++) {
      var shape = r(3), nm;
      if (shape === 0) nm = ADJ[r(ADJ.length)] + ' ' + NOUN[r(NOUN.length)];
      else if (shape === 1) nm = 'The ' + NOUN[r(NOUN.length)] + ' ' + TAIL[r(TAIL.length)];
      else nm = NOUN[r(NOUN.length)] + ' ' + TAIL[r(TAIL.length)];
      var isSeries = r(7) === 0;
      var y = 1978 + r(46);
      /* roughly one row in twelve holds a code only an off-cascade country gave it */
      var off = r(12) === 0;
      out.push({
        nm: nm + (r(5) === 0 ? ' II' : ''),
        yr: isSeries ? (y + '–' + (y + 2 + r(3))) : y,
        kind: isSeries ? 'series' : 'movie',
        tmdb: off ? (r(2) ? { FR: '10' } : { IT: '6+' }) : {}
      });
    }
    return out;
  }

  var UNRATED = NAMED.concat(gen(125));          /* 148 rows */

  /* 384 mapped + 5 on an unmapped code + 148 with no rating */
  var LIBRARY_TOTAL = 537;

  /* ------------------------------------------------------------------- the ladder's numbers
     One row per mapped certification with the count of library items carrying it, so the
     ladder's chips ("0+ · 4 certs · 74 items") are a sum of this list and not three
     hand-written numbers. */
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
     "Unmapped certifications" list, and the reason FR-2's last paragraph is needed */
  var UNMAPPED = [{ v: '9', sys: 'Norway', n: 2 }, { v: '6', sys: 'Norway', n: 3 }];

  /* The ladder, built from CERTS + AGEMAP. `extra` is ages set here counted into a rung. */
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
    REGIONS: REGIONS, CASCADE: CASCADE, AGEMAP: AGEMAP, T: T, SET: SET, UNRATED: UNRATED,
    CERTS: CERTS, UNMAPPED: UNMAPPED, LIBRARY_TOTAL: LIBRARY_TOTAL,
    SET_BY: SET_BY, SET_WHEN: SET_WHEN, GAP: GAP, REPLACE: REPLACE,
    tierFor: tierFor, resolve: resolve, trace: trace, outside: outside, ageFor: ageFor,
    tmdbRating: tmdbRating, kindAtSave: kindAtSave, effective: effective,
    ageLabel: ageLabel, ladder: ladder, grad: grad, initials: initials
  };
})();
