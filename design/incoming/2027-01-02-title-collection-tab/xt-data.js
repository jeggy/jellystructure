/* ================================================================================================
   xt-data.js — the one array every picture in this round is drawn from (PROCESS.md: derive every
   number from one array). The stand-ins are the brief's, exactly, and all invented. Nothing here is
   from a library.

   Three titles and one artist:
     FILM    The Glass Harbour (2021), 128 min, four extras
     SERIES  Saltwind, two seasons; one series extra, one in Season 1, two in Season 2
     ARTIST  Kestrel Lane: Live at Harbour Hall (2010, 97 min, two extras) and
             Unplugged at the Lighthouse (2014, 62 min, none)

   `p` is the progress as a fraction (only on a started extra), `w` marks a played one, `pic` is the
   picture's stand-in hue pair (null = no picture: the plain card with the kind's icon).
   ================================================================================================ */
(function () {
  'use strict';
  var X = {};

  /* ---- the nine kinds (FR-7), each with its icon. The label is the English source; da/fo below ---- */
  X.KINDS = ['trailer', 'featurette', 'behind', 'deleted', 'interview', 'scene', 'short', 'clip', 'extra'];

  /* ---- words: English source, Danish and Faroese DRAFTS. A key that already ships in i18n/*.json
     carries its key and the shipped text, which wins (SKILL-house § Words). ------------------------- */
  X.WORDS = {
    /* new */
    'xt.tab':               { en: 'Extras', da: 'Ekstramateriale', fo: 'Eykatilfar' },
    'xt.kind.trailer':      { en: 'Trailer', da: 'Trailer', fo: 'Trailer' },
    'xt.kind.featurette':   { en: 'Featurette', da: 'Featurette', fo: 'Stuttmynd um gerðina' },
    'xt.kind.behind':       { en: 'Behind the scenes', da: 'Bag kulisserne', fo: 'Aftanfyri kulissurnar' },
    'xt.kind.deleted':      { en: 'Deleted scene', da: 'Slettet scene', fo: 'Strikað sena' },
    'xt.kind.interview':    { en: 'Interview', da: 'Interview', fo: 'Samrøða' },
    'xt.kind.scene':        { en: 'Scene', da: 'Scene', fo: 'Sena' },
    'xt.kind.short':        { en: 'Short', da: 'Kortfilm', fo: 'Stuttmynd' },
    'xt.kind.clip':         { en: 'Clip', da: 'Klip', fo: 'Brot' },
    'xt.kind.extra':        { en: 'Extra', da: 'Ekstra', fo: 'Eyka' },
    'xt.card_a11y':         { en: '{name}, {kind}, {min} minutes', da: '{name}, {kind}, {min} minutter', fo: '{name}, {kind}, {min} minuttir' },
    'xt.card_a11y_started': { en: '{pct} percent watched', da: '{pct} procent set', fo: '{pct} prosent sæddur' },
    'xt.more_for':          { en: 'More for {title}', da: 'Mere til {title}', fo: 'Meira til {title}' },
    'xt.sheet_extras':      { en: 'Extras', da: 'Ekstramateriale', fo: 'Eykatilfar' },
    /* shipped — the shipped text wins */
    'action.play':          { en: 'Play', da: 'Afspil', fo: 'Spæl', shipped: true },
    'action.watched':       { en: 'Watched', da: 'Set', fo: 'Sætt', shipped: true },
    'detail.details':       { en: 'Details', shipped: true },
    'detail.episodes':      { en: 'Episodes', da: 'Episoder', fo: 'Partar', shipped: true },
    'detail.cast':          { en: 'Cast & Crew', da: 'Medvirkende', fo: 'Leikarar og framleiðsla', shipped: true },
    'section.related':      { en: 'More Like This', da: 'Mere som dette', fo: 'Meira líkt hesum', shipped: true },
    'detail.season_n':      { en: 'Season {n}', shipped: true },
    'music.videos':         { en: 'Videos', da: 'Videoer', fo: 'Sjónbond', shipped: true },
    'music.play_all':       { en: 'Play all', da: 'Afspil alle', fo: 'Spæl øll', shipped: true },
    'ed.n_extras':          { en: '+ {n} extras', da: '+ {n} ekstra', fo: '+ {n} eyka', shipped: true }
  };
  /* Danish "Details": no shipped da text; the tab row draft uses this one */
  X.DA_DETAILS = 'Detaljer';

  X.t = function (key, args, lang) {
    var w = X.WORDS[key], s = (w && (w[lang || 'en'] || w.en)) || key;
    if (args) Object.keys(args).forEach(function (k) { s = s.split('{' + k + '}').join(args[k]); });
    return s;
  };
  X.kind = function (k, lang) { return X.t('xt.kind.' + k, null, lang); };

  /* ---- the film ------------------------------------------------------------------------------ */
  X.FILM = {
    id: 'glass-harbour', kind: 'film', name: 'The Glass Harbour', logo: ['The Glass', 'Harbour'],
    year: 2021, dur: 128,
    tabs: ['details', 'extras', 'cast', 'related'],
    groups: [{ head: null, items: [
      { id: 'gh-making',  name: 'Making The Glass Harbour', kind: 'behind',  min: 24, p: 0.40, pic: [212, 268] },
      { id: 'gh-deleted', name: 'Deleted scenes',           kind: 'deleted', min: 9,           pic: [190, 230] },
      { id: 'gh-trailer', name: 'Theatrical trailer',       kind: 'trailer', min: 2,  w: true, pic: [24, 330] },
      { id: 'gh-talk',    name: 'A conversation with the director about the harbour scenes and the long winter shoot',
                                                            kind: 'interview', min: 17,      pic: null }
    ] }]
  };

  /* ---- the series: series extras first, then one heading per season, named as the Episodes tab
     names the season (detail.season_n) ------------------------------------------------------------ */
  X.SERIES = {
    id: 'saltwind', kind: 'series', name: 'Saltwind', logo: ['Salt', 'wind'], seasons: 2,
    tabs: ['episodes', 'details', 'extras', 'cast', 'related'],
    groups: [
      { head: 'series', items: [ { id: 'sw-inside', name: 'Inside Saltwind', kind: 'featurette', min: 12, pic: [168, 200] } ] },
      { head: 1, items: [ { id: 'sw-gag', name: 'Gag reel', kind: 'clip', min: 6, pic: [36, 12] } ] },
      { head: 2, items: [
        { id: 'sw-storm', name: 'Shooting the storm', kind: 'behind', min: 14, pic: [222, 250] },
        { id: 'sw-bonus', name: 'Bonus', kind: 'extra', min: 3, pic: null }
      ] }
    ]
  };

  /* ---- the artist and its two concerts (music videos) ------------------------------------------ */
  X.ARTIST = {
    id: 'kestrel-lane', name: 'Kestrel Lane', hue: 18,
    concerts: [
      { id: 'kl-harbour', name: 'Live at Harbour Hall', year: 2010, min: 97, pic: [16, 300],
        extras: [
          { id: 'kl-road',  name: 'On the road', kind: 'extra', min: 80, pic: [200, 160] },
          { id: 'kl-check', name: 'Soundcheck',  kind: 'clip',  min: 11, pic: [40, 64] }
        ] },
      { id: 'kl-light', name: 'Unplugged at the Lighthouse', year: 2014, min: 62, pic: [186, 220], extras: [] }
    ]
  };

  /* ---- TV themes: the Kotlin's tokens (fo-data.js THEMES, the focus round, c8b4aadeb) ----------- */
  X.THEMES = {
    aurora:   { bg: '#0a0c13', sv: '#1b2031', card: '#161a28', accent: '#7b6ef0', accentDim: '#3c2c8a', onAccentDim: '#ffffff',
                text: '#f3f4fb', soft: '#aeb4cb', dim: '#6b7290', ring: '#8e82ff' },
    midnight: { bg: '#04101a', sv: '#0e2533', card: '#0a1c28', accent: '#19d6c6', accentDim: '#0a3d38', onAccentDim: '#ffffff',
                text: '#eafcff', soft: '#9fc2cf', dim: '#5a7d8a', ring: '#28e6d6' },
    noir:     { bg: '#080807', sv: '#1f1c15', card: '#16140f', accent: '#f5b542', accentDim: '#7a5b1f', onAccentDim: '#ffffff',
                text: '#f7f3ea', soft: '#c7bfae', dim: '#807868', ring: '#ffcf6b' }
  };
  X.FACE_INK = '#0a0c13';
  X.WATCHED = '#2dd49a';

  /* ---- minutes as the app writes them ---------------------------------------------------------- */
  X.mins = function (m) { return m + ' min'; };
  X.hm = function (m) { var h = Math.floor(m / 60), r = m % 60; return h ? h + ' h ' + r + ' min' : r + ' min'; };

  window.XT = X;
}());
