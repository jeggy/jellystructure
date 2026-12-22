/* ================================================================================================
   dl-data.js — what this round adds to round 2's data (../2026-12-22-title-page-tabs/tp-data.js,
   loaded first and unchanged): the download strings, every one already shipped, the download state
   of each drawn episode and film, the glyphs the download controls draw, and today's labels.

   The brief's states, exact: Nordvest S02E02 downloaded, S02E03 downloading. The percent is CANVAS.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP, K = window.TPKit;

  /* ---- strings: all `shipped` — i18n/*.json today, da and fo copied from there ------------------ */
  var add = {
    dl:            { src: 'shipped', key: 'download.action', en: 'Download', da: 'Hent', fo: 'Tak niður' },
    dl_queued:     { src: 'shipped', key: 'download.queued', en: 'Queued', da: 'I kø', fo: 'Í bíðirøð' },
    dl_done:       { src: 'shipped', key: 'download.downloaded', en: 'Downloaded', da: 'Hentet', fo: 'Tikið niður' },
    dl_retry:      { src: 'shipped', key: 'download.retry', en: 'Retry', da: 'Prøv igen', fo: 'Royn aftur' },
    dl_season:     { src: 'shipped', key: 'download.season', en: 'Download season', da: 'Hent sæson', fo: 'Tak røðina niður' },
    dl_wifi:       { src: 'shipped', key: 'download.waiting_wifi', en: 'Waiting for Wi-Fi', da: 'Venter på Wi-Fi', fo: 'Bíðar eftir Wi-Fi' },
    dl_ep_a11y:    { src: 'shipped', key: 'download.episode_a11y', en: 'Download {code}', da: 'Hent {code}', fo: 'Tak {code} niður' },
    dl_failed:     { src: 'shipped', key: 'download.failed', en: 'The download didn’t finish', da: 'Hentningen blev ikke færdig', fo: 'Niðurtakið gjørdist ikki liðugt' },
    pct:           { src: 'shipped', key: '(DownloadUi: "{n} %")', en: '{n} %', da: '{n} %', fo: '{n} %' },
    /* today's page, drawn in frames 1 and 2 */
    synopsis_more: { src: 'shipped', key: 'detail.synopsis_more', en: '▾ more', da: '▾ mere', fo: '▾ meira' },
    eps_head_cnt:  { src: 'shipped', key: '(code: "{w} / {n} " + action.watched, lowercased)', en: '{w} / {n} watched', da: '{w} / {n} set', fo: '{w} / {n} sætt' },
    resume_short:  { src: 'shipped', key: 'action.resume', en: 'Resume', da: 'Fortsæt', fo: 'Halt fram' }
  };
  for (var k in add) S.STR[k] = add[k];

  /* ---- the brief's download states ----------------------------------------------------------- */
  /* Nordvest Season 2: E2 downloaded, E3 downloading (CANVAS: 42 %). Nothing else on the phone. */
  S.DL = { 's2e2': { st: 'done' }, 's2e3': { st: 'running', pct: 42 } };
  S.dlOf = function (s, e) { return S.DL['s' + s + 'e' + e.n] || { st: 'none' }; };
  /* the film's control, per frame: none | queued | running | done | failed */
  S.FILM_DL = { st: 'none' };

  /* today's certificate badge: region + code on its tier's colour (CertBadge.kt) */
  S.CERT = { '16': { region: 'DK', bg: '#E0792F', ink: '#fff' }, '12': { region: 'DK', bg: '#D69A2A', ink: '#1A1204' } };   /* tier 3, tier 2 */

  /* ---- glyphs: 24-box, round stroke, as round 2's K.I ------------------------------------------ */
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  K.I.dl      = '<svg' + st + '><path d="M12 4v11M7 10.5l5 5 5-5M5 20h14"/></svg>';                    /* today's arrow into a line */
  K.I.dlDone  = '<svg' + st + ' stroke-width="2.6"><path d="M12 4v11M7 10.5l5 5 5-5M5 20h14"/></svg>';
  K.I.dlSeason= '<svg' + st + '><path d="M12 3.5v9M8 9l4 4 4-4"/><path d="M4 15.5v3a1.5 1.5 0 0 0 1.5 1.5h13a1.5 1.5 0 0 0 1.5-1.5v-3"/></svg>';
  K.I.clock   = '<svg' + st + '><circle cx="12" cy="12" r="8"/><path d="M12 8v4.5l3 2"/></svg>';
  K.I.warn    = '<svg' + st + '><path d="M12 4 2.8 19.5h18.4z"/><path d="M12 10v4.2"/><circle cx="12" cy="17" r=".6" fill="currentColor"/></svg>';
})();
