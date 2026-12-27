/* ================================================================================================
   op-data.js — own people and the People filter on the Timeline page (forked from the Timeline round's tl-data.js, 5298f92e2). Every title, date, count, band and string a
   picture in this round shows comes from here; the op-*.js builders draw, this file decides.

   THE STAND-INS ARE THE BRIEF'S, EXACTLY. Seventeen invented home videos in one invented collection,
   "Home movies". No title, file name or tag from any real library. Pictures are CSS gradients.

   "TODAY" IS PINNED to 27 December 2026 — On this day and "n years ago" are computed from it, so a
   picture never changes with the day it is rendered.

   THE BANDS ARE COMPUTED, never typed: S.bands(order, group) applies FR-6's rules (start years
   divisible by 5 / 10, newest-first reverses both the bands and the videos in them, ties by title,
   a year-only date sorts as 1 January and a month-only date as the 1st, Undated always last and
   ordered by title, an empty band not drawn). The brief's own 5-year list is checked against it at
   load (S.CHECK) and a mismatch is painted into every frame.
   ================================================================================================ */
(function () {
  'use strict';
  var S = {};

  S.TODAY = { y: 2026, m: 12, d: 27 };
  S.COLLECTION = 'Home movies';
  S.VIEWER = { name: 'Eyð', initial: 'E' };   /* ravilo-data.js's viewer, reused */

  /* ---- the videos: title, recorded (YYYY | YYYY-MM | YYYY-MM-DD | null), runtime in minutes ------
     pic   the stand-in scene's key in tl-round.css (`.sc-<pic>`), or null: no picture → the shipped
           title fallback (Tile.kt TileTitleFallback) */
  S.VIDEOS = [
    { t: 'Beach day',         rec: '2026-07-14', min: 12, pic: 'beach' },
    { t: 'Snow walk',         rec: '2026-01-03', min: 4,  pic: 'snow' },
    { t: 'School play',       rec: '2025-05-22', min: 38, pic: 'stage' },
    { t: 'First steps',       rec: '2024-09-02', min: 2,  pic: 'floor' },
    { t: 'Birthday party',    rec: '2023-03',    min: 22, pic: 'party' },
    { t: 'Garden harvest',    rec: '2022',       min: 9,  pic: null },
    { t: 'Lake swim',         rec: '2021-08-11', min: 6,  pic: 'lake', watched: true },
    { t: 'Christmas morning', rec: '2019-12-25', min: 47, pic: 'tree' },
    { t: 'Bike lesson',       rec: '2018-06-30', min: 3,  pic: 'road' },
    { t: 'Snowball fight',    rec: '2016-12-27', min: 8,  pic: 'snow2' },
    { t: 'Wedding dance',     rec: '2015-09-12', min: 80, pic: 'hall' },
    { t: 'Holiday drive',     rec: '2012',       min: 15, pic: 'drive' },
    { t: 'Ferry trip',        rec: '2008-07-04', min: 26, pic: 'ferry' },
    { t: 'Football match',    rec: '2004-05',    min: 52, pic: 'pitch' },
    { t: 'First tape',        rec: '1998-12-27', min: 31, pic: 'tape' },
    { t: 'Old reel 1',        rec: null,         min: 18, pic: 'reel' },
    { t: 'Old reel 2',        rec: null,         min: 11, pic: null }
  ];
  /* Continue watching holds one video, 40 % watched (the brief) */
  S.CONTINUE = [{ t: 'Wedding dance', pct: 40 }];

  S.VIDEOS.forEach(function (v) {
    if (!v.rec) { v.prec = 'none'; return; }
    var p = v.rec.split('-');
    v.y = +p[0]; v.m = p[1] ? +p[1] : null; v.d = p[2] ? +p[2] : null;
    v.prec = v.d ? 'day' : v.m ? 'month' : 'year';
    v.key = v.y * 10000 + (v.m || 1) * 100 + (v.d || 1);   /* FR-6: year-only = 1 Jan, month-only = the 1st */
  });
  S.byTitle = function (t) { for (var i = 0; i < S.VIDEOS.length; i++) if (S.VIDEOS[i].t === t) return S.VIDEOS[i]; return null; };

  /* ---- the words: en, with da and fo DRAFTS. Shipped i18n/*.json wins where a key exists (marked) -- */
  S.STR = {
    en: {
      continue: 'Continue Watching',              /* shipped row.continue */
      order: 'Order', group: 'Group',
      newest: 'Newest first', oldest: 'Oldest first',   /* shipped browse.sort.newest / .oldest */
      newestShort: 'Newest', oldestShort: 'Oldest',     /* only the combined button (open decision 3) */
      year: 'Year', five: '5 years', decade: 'Decade', none: 'None',
      undated: 'Undated', onThisDay: 'On this day',
      videos1: '{n} video', videosN: '{n} videos',
      ago1: '{n} year ago', agoN: '{n} years ago',
      min: '{n} min', hm: '{h} h {m} min',               /* shipped music.minutes / music.hours_minutes */
      minLeft: '{n} min left',                            /* shipped fd.min_left */
      empty: 'Nothing in this collection yet.',           /* shipped browse.empty_channel */
      decadeLabel: '{y}s',
      months: ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'],
      dateDay: '{d} {mon} {y}', dateMonth: '{mon} {y}',
      nav: ['Home', 'Movies', 'Series', 'Discover', 'Apps'],
      search: 'Search'
    },
    da: {
      continue: 'Fortsæt med at se',
      order: 'Rækkefølge', group: 'Gruppér',
      newest: 'Nyeste først', oldest: 'Ældste først',
      newestShort: 'Nyeste', oldestShort: 'Ældste',
      year: 'År', five: '5 år', decade: 'Årti', none: 'Ingen',
      undated: 'Udateret', onThisDay: 'På denne dag',
      videos1: '{n} video', videosN: '{n} videoer',
      ago1: 'for {n} år siden', agoN: 'for {n} år siden',
      min: '{n} min', hm: '{h} t {m} min',
      minLeft: '{n} min tilbage',
      empty: 'Intet i denne samling endnu.',
      decadeLabel: "{y}'erne",
      months: ['jan.', 'feb.', 'mar.', 'apr.', 'maj', 'jun.', 'jul.', 'aug.', 'sep.', 'okt.', 'nov.', 'dec.'],
      dateDay: '{d}. {mon} {y}', dateMonth: '{mon} {y}',
      nav: ['Hjem', 'Film', 'Serier', 'Opdag', 'Apps'],
      search: 'Søg'
    },
    fo: {
      continue: 'Halt fram at síggja',
      order: 'Raðfylgja', group: 'Bólka',
      newest: 'Nýggjast fyrst', oldest: 'Elst fyrst',
      newestShort: 'Nýggjast', oldestShort: 'Elst',
      year: 'Ár', five: '5 ár', decade: 'Áratíggju', none: 'Einki',
      undated: 'Ódagfest', onThisDay: 'Á hesum degi',
      videos1: '{n} sjónband', videosN: '{n} sjónbond',
      ago1: 'fyri {n} ári síðan', agoN: 'fyri {n} árum síðan',
      min: '{n} min', hm: '{h} t {m} min',
      minLeft: '{n} min eftir',
      empty: 'Einki í hesum savninum enn.',
      decadeLabel: '{y}-árini',
      months: ['jan.', 'feb.', 'mar.', 'apr.', 'mai', 'jun.', 'jul.', 'aug.', 'sep.', 'okt.', 'nov.', 'des.'],
      dateDay: '{d}. {mon} {y}', dateMonth: '{mon} {y}',
      nav: ['Heim', 'Filmar', 'Seriur', 'Uppdaga', 'Appir'],
      search: 'Leita'
    }
  };
  /* where a key is SHIPPED (i18n/*.json) — the report lists the rest as new */
  S.SHIPPED = { continue: 'row.continue', newest: 'browse.sort.newest', oldest: 'browse.sort.oldest',
    min: 'music.minutes', hm: 'music.hours_minutes', minLeft: 'fd.min_left', empty: 'browse.empty_channel' };

  function fill(s, o) { return String(s).replace(/\{(\w+)\}/g, function (_, k) { return o[k]; }); }
  S.T = function (lang, key, o) { var v = S.STR[lang][key]; return o ? fill(v, o) : v; };
  S.count = function (lang, n) { return S.T(lang, n === 1 ? 'videos1' : 'videosN', { n: n }); };
  S.runtime = function (lang, min) {
    var h = Math.floor(min / 60), m = min % 60;
    return h ? S.T(lang, 'hm', { h: h, m: m }) : S.T(lang, 'min', { n: m });
  };
  S.date = function (lang, v) {
    var L = S.STR[lang];
    if (v.prec === 'none') return L.undated;
    if (v.prec === 'year') return String(v.y);
    if (v.prec === 'month') return fill(L.dateMonth, { mon: L.months[v.m - 1], y: v.y });
    return fill(L.dateDay, { d: v.d, mon: L.months[v.m - 1], y: v.y });
  };
  S.yearsAgo = function (v) { return S.TODAY.y - v.y; };
  S.ago = function (lang, v) { var n = S.yearsAgo(v); return S.T(lang, n === 1 ? 'ago1' : 'agoN', { n: n }); };
  /* the caption: what the date is, then how long it runs (FR-6); On this day says how long ago (FR-9) */
  S.caption = function (lang, v, otd) { return (otd ? S.ago(lang, v) : S.date(lang, v)) + ' · ' + S.runtime(lang, v.min); };

  /* ---- the bands (FR-6) ----------------------------------------------------------------------- */
  S.GROUPS = ['year', 'five', 'decade', 'none'];
  S.ORDERS = ['newest', 'oldest'];
  function startOf(y, g) { return g === 'year' ? y : g === 'five' ? Math.floor(y / 5) * 5 : Math.floor(y / 10) * 10; }
  S.label = function (lang, g, start) {
    if (g === 'year') return String(start);
    if (g === 'five') return start + '–' + (start + 4);
    if (g === 'decade') return fill(S.STR[lang].decadeLabel, { y: start });
    return null;
  };
  S.bands = function (lang, order, group) {
    var desc = order === 'newest', dated = [], undated = [];
    S.VIDEOS.forEach(function (v) { (v.prec === 'none' ? undated : dated).push(v); });
    var byKey = {};
    dated.forEach(function (v) { var k = group === 'none' ? 'all' : startOf(v.y, group); (byKey[k] = byKey[k] || []).push(v); });
    var keys = Object.keys(byKey);
    if (group !== 'none') keys.sort(function (a, b) { return desc ? b - a : a - b; });
    var out = keys.map(function (k) {
      var items = byKey[k].slice().sort(function (a, b) { return (desc ? b.key - a.key : a.key - b.key) || a.t.localeCompare(b.t); });
      return { key: 'b-' + k, label: group === 'none' ? null : S.label(lang, group, +k), items: items };
    });
    if (undated.length) out.push({ key: 'b-undated', label: S.STR[lang].undated, undated: true,
      items: undated.slice().sort(function (a, b) { return a.t.localeCompare(b.t); }) });
    return out.filter(function (b) { return b.items.length; });
  };
  /* On this day (FR-9): day precision, today's month and day, an earlier year; newest first */
  S.onThisDay = function () {
    return S.VIDEOS.filter(function (v) { return v.prec === 'day' && v.m === S.TODAY.m && v.d === S.TODAY.d && v.y < S.TODAY.y; })
      .sort(function (a, b) { return b.key - a.key; });
  };

  /* ---- the brief's 5-year list, newest first: checked against S.bands at load ------------------- */
  S.BRIEF_FIVE = [['2025–2029', 3], ['2020–2024', 4], ['2015–2019', 4], ['2010–2014', 1], ['2005–2009', 1],
    ['2000–2004', 1], ['1995–1999', 1], ['Undated', 2]];
  S.CHECK = (function () {
    var got = S.bands('en', 'newest', 'five').map(function (b) { return [b.label, b.items.length]; });
    return JSON.stringify(got) === JSON.stringify(S.BRIEF_FIVE) ? null : 'BANDS DISAGREE WITH THE BRIEF: ' + JSON.stringify(got);
  })();

  /* ---- the shipped title fallback's hue: Kotlin's String.hashCode, unsigned, mod 360 (Tile.kt:190) -- */
  S.hue = function (s) {
    var h = 0;
    for (var i = 0; i < s.length; i++) h = (Math.imul(31, h) + s.charCodeAt(i)) | 0;
    return (h >>> 0) % 360;
  };

  /* ---- the TV themes (ravilo-ui theme/Colors.kt, as tabled by the TV focus round) ---------------- */
  S.TV = {
    aurora:   { bg: '#0a0c13', surface: '#161a28', sv: '#1b2031', text: '#f3f4fb', soft: '#aeb4cb', dim: '#6b7290', accent: '#7b6ef0', ring: '#8e82ff', glow: 'rgba(123,110,240,.55)', r: 12 },
    midnight: { bg: '#04101a', surface: '#0a1c28', sv: '#0e2533', text: '#eafcff', soft: '#9fc2cf', dim: '#5a7d8a', accent: '#19d6c6', ring: '#28e6d6', glow: 'rgba(40,230,214,.5)', r: 14 },
    noir:     { bg: '#080807', surface: '#16140f', sv: '#1f1c15', text: '#f7f3ea', soft: '#c7bfae', dim: '#807868', accent: '#f5b542', ring: '#ffcf6b', glow: 'rgba(255,207,107,.5)', r: 6 }
  };

  /* ==============================================================================================
     OWN PEOPLE (FR-10 to FR-15) — the brief's four, exactly. A negative id, as the server gives out.
     photo: a stand-in key in the round CSS (`.ph-<key>`: a flat colour and a drawn silhouette, never a
     photograph), or null: initials.
     ============================================================================================== */
  S.PEOPLE = [
    { id: -1, name: 'Anna',        photo: 'anna' },
    { id: -2, name: 'Ben',         photo: 'ben' },
    { id: -3, name: 'Clara',       photo: null },
    { id: -4, name: 'Grandpa Joe', photo: 'joe' }
  ];
  /* who is credited on what, in billing order. Fixed by the brief: Anna and Ben together on exactly
     Beach day, Lake swim, Christmas morning and Snowball fight; Clara on School play, First steps and
     Bike lesson; Grandpa Joe on Ferry trip and First tape; Anna 9, Ben 6, Clara 3, Grandpa Joe 2.
     The rest (Anna's other five, Ben's other two) is this round's choice. No video can hold three own
     people under those facts (REPORT, question 1). */
  S.CREDITS = {
    'Beach day': [-1, -2], 'Lake swim': [-1, -2], 'Christmas morning': [-1, -2], 'Snowball fight': [-1, -2],
    'Snow walk': [-1], 'Birthday party': [-1], 'Wedding dance': [-1],
    'School play': [-1, -3], 'First steps': [-1, -3], 'Bike lesson': [-2, -3],
    'Holiday drive': [-2],
    'Ferry trip': [-4], 'First tape': [-4]
  };
  S.VIDEOS.forEach(function (v) { v.ppl = S.CREDITS[v.t] || []; });
  S.person = function (id) { for (var i = 0; i < S.PEOPLE.length; i++) if (S.PEOPLE[i].id === id) return S.PEOPLE[i]; return null; };
  S.byName = function (n) { for (var i = 0; i < S.PEOPLE.length; i++) if (S.PEOPLE[i].name === n) return S.PEOPLE[i]; return null; };
  S.initials = function (p) { var w = p.name.split(/\s+/); return (w[0][0] + (w.length > 1 ? w[w.length - 1][0] : '')).toUpperCase(); };
  S.PEOPLE.forEach(function (p) { p.count = S.VIDEOS.filter(function (v) { return v.ppl.indexOf(p.id) >= 0; }).length; });
  /* timeline.people's order (FR-13): most videos first, then by name */
  S.PEOPLE.sort(function (a, b) { return (b.count - a.count) || a.name.localeCompare(b.name); });

  /* FR-14: a video stays only when it credits EVERY picked person */
  S.filter = function (picked) {
    if (!picked || !picked.length) return S.VIDEOS;
    return S.VIDEOS.filter(function (v) { return picked.every(function (id) { return v.ppl.indexOf(id) >= 0; }); });
  };

  /* bands over a given list (FR-6), plus FR-15's People grouping. Replaces S.bands, which is kept as
     the all-videos call so the brief's 5-year check below the fork still holds. */
  var bandsAll = S.bands;
  function sortDated(order) {
    var desc = order === 'newest';
    return function (a, b) {
      if (a.prec === 'none' || b.prec === 'none') return (a.prec === 'none') - (b.prec === 'none') || a.t.localeCompare(b.t);
      return (desc ? b.key - a.key : a.key - b.key) || a.t.localeCompare(b.t);
    };
  }
  S.bandsOf = function (lang, order, group, picked) {
    var list = S.filter(picked);
    if (group === 'people') {
      var out = S.PEOPLE.map(function (p) {
        return { key: 'p' + (-p.id), person: p, label: p.name,
          items: list.filter(function (v) { return v.ppl.indexOf(p.id) >= 0; }).sort(sortDated(order)) };
      });
      out.push({ key: 'p-none', label: S.STR[lang].noPeople, items: list.filter(function (v) { return !v.ppl.length; }).sort(sortDated(order)) });
      return out.filter(function (b) { return b.items.length; });
    }
    var keep = S.VIDEOS;
    S.VIDEOS = list;
    try { return bandsAll(lang, order, group); } finally { S.VIDEOS = keep; }
  };
  S.onThisDayOf = function (picked) {
    var ids = S.filter(picked);
    return S.onThisDay().filter(function (v) { return ids.indexOf(v) >= 0; });
  };
  S.GROUPS_P = ['year', 'five', 'decade', 'people', 'none'];   /* FR-15: after Decade, before None */

  /* the new words (FR-14, FR-15, FR-11/12 on the apps). da and fo are DRAFTS. */
  var NEW = {
    en: { people: 'People', clear: 'Clear', noMatch: 'No videos with all of them', noPeople: 'No people added' },
    da: { people: 'Personer', clear: 'Ryd', noMatch: 'Ingen videoer med dem alle', noPeople: 'Ingen personer tilføjet' },
    fo: { people: 'Fólk', clear: 'Reinsa', noMatch: 'Eingi sjónbond við øllum teimum', noPeople: 'Einki fólk lagt afturat' }
  };
  /* People and Clear are SHIPPED (search.people, search.clear) and taken as they are; the other two are new.
     The title page's tab names and the person page's count are shipped too: */
  S.STR_SHIPPED = {
    en: { details: 'Details', cast: 'Cast & Crew', related: 'More Like This', titles: '{count} titles' },
    da: { details: 'Detaljer', cast: 'Medvirkende', related: 'Mere som dette', titles: '{count} titler' },
    fo: { details: 'Smálutir', cast: 'Leikarar og framleiðsla', related: 'Meira líkt hesum', titles: '{count} heitir' }
  };
  Object.keys(NEW).forEach(function (l) { Object.keys(NEW[l]).forEach(function (k) { S.STR[l][k] = NEW[l][k]; }); });

  /* a picture's check: the brief's "Anna and Ben together" list, computed, painted red if it drifts */
  (function () {
    var ab = S.filter([-1, -2]).map(function (v) { return v.t; }).sort();
    var want = ['Beach day', 'Christmas morning', 'Lake swim', 'Snowball fight'];
    var counts = S.PEOPLE.map(function (p) { return p.name + ' ' + p.count; }).join(', ');
    var bad = [];
    if (JSON.stringify(ab) !== JSON.stringify(want)) bad.push('Anna+Ben = ' + ab.join(', '));
    if (counts !== 'Anna 9, Ben 6, Clara 3, Grandpa Joe 2') bad.push('counts = ' + counts);
    if (bad.length) S.CHECK = (S.CHECK ? S.CHECK + ' · ' : '') + 'PEOPLE DISAGREE WITH THE BRIEF: ' + bad.join(' · ');
  })();

  window.TL = S;
})();
