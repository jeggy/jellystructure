/* ================================================================================================
   cx-data.js — the one array every picture in this round is drawn from (PROCESS.md: derive every
   number from one array). Loads after xt-data.js (the Extras round's file, copied unchanged) and
   adds to window.XT. The stand-ins are the brief's, exactly, and all invented: no library title.

   Four collections, as the server would send them (FR-1 to FR-3): members in release order, the
   opened title kept in its place, the collections smallest first.
     TRILOGY  Harbour Lights Trilogy (3)
     RAINY    Rainy Sunday Films (8)
     RAINY14  Rainy Sunday Films with six more (14) — the long case
     SALT     Saltwind and Friends (4) — on a series' page

   A member: `y` year, `w` watched, `p` progress as a fraction, `pic` the stand-in poster:
   [sky hue, sea hue, lamp x in %, lamp y in %] (generated art, never a real poster).
   ================================================================================================ */
(function () {
  'use strict';
  var X = window.XT;

  /* ---- titles ---------------------------------------------------------------------------------- */
  var T = {
    hl:      { id: 'hl',      name: 'Harbour Lights',            y: 2009, w: true,  pic: [214, 222, 70, 38] },
    under:   { id: 'under',   name: 'Harbour Lights: Undertow',  y: 2012, p: 0.40,  pic: [262, 212, 30, 44] },
    land:    { id: 'land',    name: 'Harbour Lights: Landfall',  y: 2016,           pic: [24, 200, 62, 30] },
    paper:   { id: 'paper',   name: 'Paper Boats',               y: 1998,           pic: [196, 188, 24, 52] },
    orchard: { id: 'orchard', name: 'The Quiet Orchard',         y: 2003,           pic: [96, 150, 74, 40] },
    lamp:    { id: 'lamp',    name: 'Lamplight',                 y: 2007,           pic: [34, 236, 50, 34] },
    kettle:  { id: 'kettle',  name: 'A Kettle for Two',          y: 2011,           pic: [14, 204, 30, 30] },
    thaw:    { id: 'thaw',    name: 'Northern Thaw',             y: 2014,           pic: [186, 206, 68, 46] },
    fog:     { id: 'fog',     name: 'Fog Over Vesturvík',        y: 2018,           pic: [220, 226, 40, 40] },
    ferry:   { id: 'ferry',   name: 'The Last Ferry Home',       y: 2021, w: true,  pic: [300, 218, 76, 36] },
    sill:    { id: 'sill',    name: 'Windowsill',                y: 1994,           pic: [44, 214, 22, 30] },
    gull:    { id: 'gull',    name: 'Gull Song',                 y: 1996,           pic: [200, 196, 60, 28] },
    market:  { id: 'market',  name: 'Harbour Market',            y: 2000,           pic: [18, 212, 40, 48] },
    slow:    { id: 'slow',    name: 'Slow Tide',                 y: 2005,           pic: [232, 190, 80, 42] },
    cinn:    { id: 'cinn',    name: 'Cinnamon Weather',          y: 2016,           pic: [8, 228, 34, 36] },
    fair:    { id: 'fair',    name: 'Fair Winds',                y: 2023,           pic: [176, 210, 56, 26] },
    salt:    { id: 'salt',    name: 'Saltwind',                  y: 2015, series: true, pic: [170, 204, 66, 40] },
    cross:   { id: 'cross',   name: 'Saltwind: The Crossing',    y: 2019,           pic: [192, 214, 28, 34] },
    tide:    { id: 'tide',    name: 'Tidewater',                 y: 2020, series: true, pic: [150, 190, 44, 50] },
    low:     { id: 'low',     name: 'Low Tide',                  y: 2022,           pic: [38, 200, 72, 44] }
  };
  X.T = T;
  function byYear(a, b) { return a.y - b.y; }
  function coll(id, name, keys) { return { id: id, name: name, items: keys.map(function (k) { return T[k]; }).sort(byYear) }; }

  X.C = {
    TRILOGY: coll('trilogy', 'Harbour Lights Trilogy', ['hl', 'under', 'land']),
    RAINY:   coll('rainy', 'Rainy Sunday Films', ['under', 'paper', 'orchard', 'lamp', 'kettle', 'thaw', 'fog', 'ferry']),
    RAINY14: coll('rainy', 'Rainy Sunday Films', ['under', 'paper', 'orchard', 'lamp', 'kettle', 'thaw', 'fog', 'ferry', 'sill', 'gull', 'market', 'slow', 'cinn', 'fair']),
    SALT:    coll('saltf', 'Saltwind and Friends', ['salt', 'cross', 'tide', 'low'])
  };

  /* ---- the pages: the opened title, its hero and its collections (FR-2's order: smallest first) --- */
  X.PAGES = {
    under:  { id: 'under', kind: 'film', name: 'Harbour Lights: Undertow', logo: ['Harbour Lights', 'Undertow'], year: 2012, dur: 112, extras: true },
    paper:  { id: 'paper', kind: 'film', name: 'Paper Boats', logo: ['Paper', 'Boats'], year: 1998, dur: 94, extras: true },
    salt:   { id: 'salt', kind: 'series', name: 'Saltwind', logo: ['Salt', 'wind'], year: 2015, seasons: 2, extras: true }
  };

  /* ---- words: en, with da and fo DRAFTS. Shipped keys carry the shipped text, which wins. -------- */
  var W = {
    'detail.collection':            { en: 'Collection', da: 'Samling', fo: 'Savn' },
    'detail.collections':           { en: 'Collections', da: 'Samlinger', fo: 'Søvn' },
    'detail.collection_this_title': { en: 'This title', da: 'Denne titel', fo: 'Hetta heitið' },
    'detail.collection_count':      { en: '{n} titles', da: '{n} titler', fo: '{n} heiti' },
    'detail.collection_count_a11y': { en: '{name}, {n} titles', da: '{name}, {n} titler', fo: '{name}, {n} heiti' },
    /* the tab row in Danish: Details ships da/fo (drafts in i18n/*.json); Extras is the Extras round's draft */
    'detail.details':               { en: 'Details', da: 'Detaljer', fo: 'Smálutir', shipped: true },
    'detail.extras':                { en: 'Extras', da: 'Ekstramateriale', fo: 'Eykatilfar' }
  };
  Object.keys(W).forEach(function (k) { X.WORDS[k] = W[k]; });
  X.WORDS['detail.season_n'] = { en: 'Season {n}', da: 'Sæson {n}', fo: 'Sesong {n}', shipped: true };

  /* ---- the TV grid (tabs spec FR-24; TitleGrid.kt): 278 px tile, 10 px padding, 12 px apart, six
     across in the 1728 px column; a 258 × 387 poster, its title at 26 px; rows 20 px apart -------- */
  X.G = { tile: 278, pad: 10, gap: 12, cols: 6, pw: 258, ph: 387, cap: 12 + 34, rowGap: 20, mark: 34, head: 76, top: 24, foot: 24, win: 850 };

  /* ---- progress and watched (Colors.kt): fill = the theme accent, track = the accent at 20 %; the
     ✓ is badgeWatched on a 24 dp disc; a watched poster rests dimmed by black at 38 % (R142) ------- */
  X.PROGRESS = { aurora: ['#7b6ef0', 'rgba(123,110,240,.2)'], noir: ['#f5b542', 'rgba(245,181,66,.2)'] };
  X.RADIUS = { aurora: 24, noir: 12 };   /* tileRadius 12 dp / 6 dp, in stage px */
}());
