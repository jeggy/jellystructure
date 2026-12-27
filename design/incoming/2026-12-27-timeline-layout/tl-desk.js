/* ================================================================================================
   tl-desk.js — the desktop frame: the Timeline page inside the real page shell.

   The shell is the shipped desktop mockup's own builder, window.DK.mac (../../ravilo/desktop-kit.js,
   styled by ../../ravilo/desktop-directions.css): the macOS window, the sidebar with its stand-in
   viewer, the toolbar with the page's title. This file supplies only the page (`.body`), built from
   tl-data.js. The page scrolls for real and its band headings are position:sticky.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TL, K = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var CHEV = '<svg class="cv"' + st + '><path d="M6 9.5l6 6 6-6"/></svg>';
  var CHECK = '<svg' + st + ' stroke-width="2.8"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>';

  function pic(v) {
    if (!v.pic) return '<div class="pic fb" style="background:linear-gradient(180deg,hsl(' + S.hue(v.t) + ',38%,22%),var(--card))"><span>' + esc(v.t) + '</span></div>';
    return '<div class="pic sc-' + v.pic + '"></div>';
  }
  function tile(L, it) {
    var v = it.v, watched = v.watched && it.pct == null;
    var cap = it.pct != null ? S.T(L, 'minLeft', { n: Math.round(v.min * (100 - it.pct) / 100) }) : S.caption(L, v);
    var h = '<div class="tld-tile' + (watched ? ' watched' : '') + '"><div class="art">' + pic(v);
    if (watched) h += '<div class="dim"></div><span class="wb" aria-hidden="true">' + CHECK + '</span>';
    if (it.pct != null) h += '<div class="pb"><i style="width:' + it.pct + '%"></i></div>';
    return h + '</div><div class="t">' + esc(v.t) + '</div><div class="s">' + esc(cap) + '</div></div>';
  }

  K.page = function (spec) {
    var L = spec.lang, h = '<div class="body tld-body"><div class="pad">';
    h += '<div class="tld-hdr"><div class="h1">' + esc(S.COLLECTION) + '</div><div class="tld-chips">' +
      '<span class="tld-chip">' + esc(S.T(L, 'order') + ': ' + S.T(L, spec.order)) + CHEV + '</span>' +
      '<span class="tld-chip">' + esc(S.T(L, 'group') + ': ' + S.T(L, spec.group)) + CHEV + '</span></div></div>';
    h += '<div class="rh"><h4>' + esc(S.T(L, 'continue')) + '</h4></div><div class="tld-row">';
    S.CONTINUE.forEach(function (c) { h += tile(L, { v: S.byTitle(c.t), pct: c.pct }); });
    h += '</div>';
    S.bands(L, spec.order, spec.group).forEach(function (b) {
      h += '<section class="tld-band">';
      if (b.label != null) h += '<div class="tld-bh"><h4>' + esc(b.label) + '</h4><span>· ' + esc(S.count(L, b.items.length)) + '</span></div>';
      h += '<div class="tld-grid">';
      b.items.forEach(function (v) { h += tile(L, { v: v }); });
      h += '</div></section>';
    });
    return h + '</div></div>';
  };

  K.frame = function (spec) {
    var win = window.DK.mac({ mode: 'films', active: null, w: 1280, cls: 'tld', tb: window.DK.macTb(esc(S.COLLECTION)), page: K.page(spec) });
    return '<div class="frame dkf" id="' + spec.id + '">' + win + (S.CHECK ? '<div class="check">' + esc(S.CHECK) + '</div>' : '') + '</div>';
  };

  K.FRAMES = [{ id: 'desktop-01-default', lang: 'en', order: 'newest', group: 'five' }];
  window.TLDK = K;
})();
