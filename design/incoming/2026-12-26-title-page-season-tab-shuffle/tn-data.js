/* ================================================================================================
   tn-data.js — what round 5 adds to round 2's data (tp-data.js, loaded first and unchanged) and
   round 3's (dl-data.js). Every number and word round 5 draws that the earlier rounds did not.

   THE BRIEF'S VALUES, exact:
     · Nordvest: 2 audio languages, 3 subtitle languages (one of them with an SDH track too)
     · Cannery Lights: 3 audio languages, 14 subtitle languages, so +N shows
     · a title with one audio track and no subtitles: Lundin og vinir (Faroese only)
     · the hero's cap: 4 audio flags, 5 subtitle flags, then +N (R239 FR-1: N counts every language)
     · the phone's episode list: the UP NEXT episode (S02E03), a downloaded one (S02E02), one
       downloading at 40 % (S02E04), and the Coming 3 January row at the end
   NORDVEST'S SEASONS. The brief says "3 seasons". The corpus (ravilo-data.js) holds two seasons in
   the library and S03E01 Heimferð airing 3 January 2027 — which is exactly what puts the brief's
   "Coming 3 January" row at the end of Season 2. The round keeps the corpus; every press count is
   the same for any series of two or more seasons.
   CANVAS (no requirement): the language order inside each list, the eleven More Like This titles
   and the ten Cast & Crew names added so a grid has a third row. All invented.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP;

  /* ---- §2 the flags ------------------------------------------------------------------------- */
  S.FLAG_CAP = { audio: 4, subs: 5 };
  /* names in the viewer's language (R247); cc is flags.css's code; no cc = a language with no flag
     (Tamil has none, permanently: R239's scope) */
  var L = {
    fo: { name: 'Faroese', cc: 'fo' }, en: { name: 'English', cc: 'gb' }, da: { name: 'Danish', cc: 'dk' },
    no: { name: 'Norwegian', cc: 'no' }, sv: { name: 'Swedish', cc: 'se' }, fi: { name: 'Finnish', cc: 'fi' },
    is: { name: 'Icelandic', cc: 'is' }, de: { name: 'German', cc: 'de' }, fr: { name: 'French', cc: 'fr' },
    es: { name: 'Spanish', cc: 'es' }, nl: { name: 'Dutch', cc: 'nl' }, pl: { name: 'Polish', cc: 'pl' },
    ta: { name: 'Tamil', cc: null }, it: { name: 'Italian', cc: 'it' }, pt: { name: 'Portuguese', cc: 'pt' }
  };
  function list(codes) { return codes.map(function (c) { var sdh = /\+sdh$/.test(c), k = c.replace('+sdh', ''); return { name: L[k].name, cc: L[k].cc, sdh: sdh }; }); }
  S.LANGS = L;
  var NV_AUDIO = list(['fo', 'en']), NV_SUBS = list(['fo', 'da', 'en', 'en+sdh']);
  [S.SERIES, S.CUT, S.FINISHED].forEach(function (t) { t.audioL = NV_AUDIO; t.subsL = NV_SUBS; });
  S.FILM.audioL = list(['en', 'da', 'no']);
  /* 14 languages; Tamil (no flag) is the twelfth, so it is inside +N and counted there */
  S.FILM.subsL = list(['en', 'da', 'no', 'sv', 'fi', 'is', 'de', 'fr', 'es', 'nl', 'pl', 'ta', 'it', 'pt']);
  S.ONE.audioL = list(['fo']); S.ONE.subsL = [];
  /* the fourth case the report names (R239 FR-2): subtitles exist, none with a flag */
  S.NOFLAG = JSON.parse(JSON.stringify(S.FILM)); S.NOFLAG.id = 'noflag';
  S.NOFLAG.audioL = list(['en']); S.NOFLAG.subsL = list(['ta']);

  /* ---- §4 the grids --------------------------------------------------------------------------- */
  S.GRID_N = 6;
  S.RELATED = S.RELATED.concat(['Saltvindur', 'Myrkatíð', 'Kaldi fjørðurin', 'Vetrarljós', 'Seinasta ferðin', 'Útoyggin',
    'Glerhavið', 'Stormnætur', 'Bláa húsið', 'Norðanfyri', 'Fuglakletturin']);
  S.SERIES.cast = S.SERIES.cast.concat([
    { n: 'Rógvi Hansen', r: 'Fisherman' }, { n: 'Ása Lamhauge', r: 'Doctor' }, { n: 'Niels Brimnes', r: 'Mayor' },
    { n: 'Turið Joensen', r: 'Teacher' }, { n: 'Hallur Dam', r: 'Director' }, { n: 'Kristin Vang', r: 'Writer' },
    { n: 'Jens Poulsen', r: 'Composer' }, { n: 'Marjun Dahl', r: 'Cinematographer' }, { n: 'Óli Nolsøe', r: 'Editor' },
    { n: 'Sunneva Ellefsen', r: 'Producer' }]);

  /* ---- §5 the motion ------------------------------------------------------------------------- */
  S.SLIDE = 120;          /* TV px the content travels; the phone's is 48 dp (tn-phone.js) */
  S.DUR = 220;            /* ms, under FR-11's 250 */

  /* ---- §6 P1: the episode list's download states --------------------------------------------- */
  S.DL = { 's2e2': { st: 'done' }, 's2e4': { st: 'running', pct: 40 } };

  /* ---- strings --------------------------------------------------------------------------------- */
  var add = {
    flags_more_a11y: { src: 'new', key: 'detail.languages_more_a11y', en: 'and {n} more', da: 'og {n} mere', fo: 'og {n} afturat' },
    seasons_tab_a11y:{ src: 'new', key: '(B only) detail.season_tab_a11y', en: 'Season {n}, episodes, opens a list of seasons', da: 'Sæson {n}, afsnit, åbner en liste over sæsoner', fo: 'Sesong {n}, partar, letur ein lista við sesongum upp' }
  };
  for (var k in add) S.STR[k] = add[k];
  /* +N is the number and a plus sign: no string */
})();
