/* ================================================================================================
   tl-phone.js — the phone frames (Pixel 9, 412 × 915), built from tl-data.js.

   The bezel, status bar, app bar and bottom bar are the shipped phone mockup's own classes
   (../../ravilo/mobile/ravilo-phone.css: .phone .screen .statusbar .scroll .appbar .brand .wm .bnav
   .bn .bnind). Everything this round adds is under .tlp and named tlp-*.

   The page scrolls for real: each band is a <section> whose heading is position:sticky under the app
   bar, and K.scrollTo() sets scrollTop after layout, so a "mid-scroll" frame is the browser's own
   sticky behaviour, not a drawing of it.

   spec: lang, order, group, otd, scroll ('top' | '<band key>+<px>'), pop ('group' | null),
         scrub (true: option B, the year scrubber, engaged)
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TL, K = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var CHEV = '<svg' + st + '><path d="M6 9.5l6 6 6-6"/></svg>';
  var CHECK = '<svg' + st + ' stroke-width="2.8"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>';
  var uid = 0;

  var STATUS = '<div class="statusbar"><span>20:14</span><span class="ic">' +
    '<svg width="17" height="12" viewBox="0 0 17 12" fill="currentColor"><rect x="0" y="7" width="3" height="5" rx="1"/><rect x="4.5" y="4.5" width="3" height="7.5" rx="1"/><rect x="9" y="2" width="3" height="10" rx="1"/><rect x="13.5" y="0" width="3" height="12" rx="1"/></svg>' +
    '<svg width="25" height="12" viewBox="0 0 25 12" fill="none"><rect x="1" y="1" width="20" height="10" rx="3" stroke="currentColor" stroke-opacity=".5"/><rect x="2.5" y="2.5" width="15" height="7" rx="1.5" fill="currentColor"/></svg></span></div>';

  /* the Ravilo mark: its gradient id is minted from a counter (PROCESS.md, "two traps") */
  function brand() {
    var id = 'tlpj' + (++uid);
    return '<div class="brand"><svg class="mark" viewBox="12 20 76 76" aria-hidden="true"><defs><linearGradient id="' + id + '" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="var(--accent)"/><stop offset="1" stop-color="var(--accent-2)"/></linearGradient></defs>' +
      '<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#' + id + ')"/><g stroke="url(#' + id + ')" stroke-width="4.5" stroke-linecap="round" fill="none"><path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/><path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/></g></svg><span class="wm">Ravilo</span></div>';
  }
  var NAV = [
    ['home', '<svg viewBox="0 0 24 24"><path d="M4 11l8-7 8 7"/><path d="M6 10v9h12v-9"/></svg>', 'Home'],
    ['library', '<svg viewBox="0 0 24 24"><rect x="3" y="4" width="13" height="16" rx="2"/><path d="M19 6v14M7 8h5M7 12h5"/></svg>', 'Library'],
    ['search', '<svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="M20.5 20.5l-4.2-4.2"/></svg>', 'Search'],
    ['discover', '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M15.5 8.5l-2 5-5 2 2-5z"/></svg>', 'Discover']
  ];
  var NAV_L = { en: ['Home', 'Library', 'Search', 'Discover', 'Profile'], da: ['Hjem', 'Bibliotek', 'Søg', 'Opdag', 'Profil'], fo: ['Heim', 'Savn', 'Leita', 'Uppdaga', 'Vangi'] };
  function bnav(lang) {
    var L = NAV_L[lang], h = '<nav class="bnav"><div class="brow"><i class="bnind" style="transform:translateX(13px)"></i>';
    NAV.forEach(function (n, i) { h += '<button class="bn' + (i === 0 ? ' on' : '') + '"><span class="p">' + n[1] + '</span><b>' + esc(L[i]) + '</b></button>'; });
    h += '<button class="bn"><span class="p"><span class="avatar sm">' + esc(S.VIEWER.initial) + '</span></span><b>' + esc(L[4]) + '</b></button>';
    return h + '</div><div class="bnsafe"></div></nav>';
  }

  function pic(v) {
    if (!v.pic) return '<div class="pic fb" style="background:linear-gradient(180deg,hsl(' + S.hue(v.t) + ',38%,22%),var(--card))"><span>' + esc(v.t) + '</span></div>';
    return '<div class="pic sc-' + v.pic + '"></div>';
  }
  function tile(lang, it, otd) {
    var v = it.v, watched = v.watched && it.pct == null;
    var cap = it.pct != null ? S.T(lang, 'minLeft', { n: Math.round(v.min * (100 - it.pct) / 100) }) : S.caption(lang, v, otd);
    var h = '<div class="tlp-tile' + (watched ? ' watched' : '') + '"><div class="art">' + pic(v);
    if (watched) h += '<div class="dim"></div><span class="wb" aria-hidden="true">' + CHECK + '</span>';
    if (it.pct != null) h += '<div class="pb"><i style="width:' + it.pct + '%"></i></div>';
    return h + '</div><div class="tt">' + esc(v.t) + '</div><div class="cap">' + esc(cap) + '</div></div>';
  }
  function chip(id, text, open) { return '<button class="tlp-chip' + (open ? ' open' : '') + '" data-chip="' + id + '"><span>' + esc(text) + '</span>' + CHEV + '</button>'; }

  function page(spec) {
    var L = spec.lang, h = '<div class="tlp">';
    h += '<div class="tlp-hdr"><h1>' + esc(S.COLLECTION) + '</h1><div class="tlp-chips">' +
      chip('order', S.T(L, 'order') + ': ' + S.T(L, spec.order), spec.pop === 'order') +
      chip('group', S.T(L, 'group') + ': ' + S.T(L, spec.group), spec.pop === 'group') + '</div></div>';
    /* Continue watching: a row, as on Home */
    h += '<div class="tlp-rh">' + esc(S.T(L, 'continue')) + '</div><div class="tlp-track">';
    S.CONTINUE.forEach(function (c) { h += tile(L, { v: S.byTitle(c.t), pct: c.pct }); });
    h += '</div>';
    var bands = [];
    if (spec.otd) bands.push({ key: 'otd', label: S.T(L, 'onThisDay'), items: S.onThisDay(), otd: true });
    bands = bands.concat(S.bands(L, spec.order, spec.group));
    bands.forEach(function (b) {
      h += '<section class="tlp-band" data-key="' + b.key + '">';
      if (b.label != null) h += '<div class="tlp-bh"><b>' + esc(b.label) + '</b><span>· ' + esc(S.count(L, b.items.length)) + '</span></div>';
      h += '<div class="tlp-grid">';
      b.items.forEach(function (v) { h += tile(L, { v: v }, b.otd); });
      h += '</div></section>';
    });
    return h + '</div>';
  }

  function popover(spec) {
    var L = spec.lang, h = '<div class="tlp-pop" data-under="' + spec.pop + '">';
    function sample(g) { return g === 'none' ? null : S.label(L, g, g === 'year' ? 2019 : g === 'five' ? 2015 : 2010); }
    S.GROUPS.forEach(function (g) {
      var on = spec.group === g, sub = sample(g);
      h += '<div class="opt' + (on ? ' on' : '') + '"><span class="mk">' + (on ? CHECK : '') + '</span><span class="lb"><b>' + esc(S.T(L, g)) + '</b>' + (sub ? '<small>' + esc(sub) + '</small>' : '') + '</span></div>';
    });
    return h + '</div>';
  }

  /* option B: a thin year scrubber on the right edge, shown engaged (the thumb held) */
  function scrubber(spec) {
    var b = S.bands(spec.lang, spec.order, spec.group), h = '<div class="tlp-scrub"><div class="rail">';
    b.forEach(function (x, i) { h += '<i style="top:' + (i / (b.length - 1) * 100) + '%"></i>'; });
    var cur = 2; /* 2015–2019, the band the frame is scrolled to */
    h += '<u style="top:' + (cur / (b.length - 1) * 100) + '%"></u></div>';
    h += '<div class="bub" style="top:' + (cur / (b.length - 1) * 100) + '%">' + esc(b[cur].label) + '</div>';
    h += '<div class="ends"><span>' + esc(b[0].label.split('–')[1] || b[0].label) + '</span><span>' + esc(S.T(spec.lang, 'undated')) + '</span></div>';
    return h + '</div>';
  }

  K.frame = function (spec) {
    var h = '<div class="frame phf" id="' + spec.id + '" lang="' + spec.lang + '"><div class="phone"><div class="punch"></div><div class="screen">';
    h += STATUS + '<div class="scroll"><div class="appbar">' + brand() + '<span class="tlp-ctx">· ' + esc(S.COLLECTION) + '</span><span class="sp"></span></div>' + page(spec) + '</div>';
    h += bnav(spec.lang);
    if (spec.pop) h += popover(spec);
    if (spec.scrub) h += scrubber(spec);
    if (S.CHECK) h += '<div class="check">' + esc(S.CHECK) + '</div>';
    return h + '</div></div></div>';
  };

  /* after insertion: sticky offset = the app bar's height; scroll; hang the list under its chip */
  K.after = function (root, specs) {
    specs.forEach(function (spec) {
      var f = root.querySelector('#' + spec.id); if (!f) return;
      var sc = f.querySelector('.scroll'), ab = f.querySelector('.appbar');
      Array.prototype.forEach.call(f.querySelectorAll('.tlp-bh'), function (e) { e.style.top = ab.offsetHeight + 'px'; });
      if (spec.scroll && spec.scroll !== 'top') {
        var p = spec.scroll.split('+'), sec = f.querySelector('[data-key="' + p[0] + '"]');
        sc.scrollTop = sec.offsetTop - ab.offsetHeight + (+p[1] || 0);
      }
      var pop = f.querySelector('.tlp-pop');
      if (pop) {
        var c = f.querySelector('[data-chip="' + pop.getAttribute('data-under') + '"]'), scr = f.querySelector('.screen');
        var sr = scr.getBoundingClientRect(), cr = c.getBoundingClientRect();
        pop.style.left = Math.min(Math.round(cr.left - sr.left), 412 - 260 - 12) + 'px';
        pop.style.top = Math.round(cr.bottom - sr.top + 8) + 'px';
      }
    });
  };

  var D = { lang: 'en', order: 'newest', group: 'five' };
  function f(o) { var r = {}; for (var k in D) r[k] = D[k]; for (var j in o) r[j] = o[j]; return r; }
  K.FRAMES = [
    f({ id: 'phone-01-default', scroll: 'top' }),
    f({ id: 'phone-02-mid-scroll-stuck', scroll: 'b-2015+150' }),
    f({ id: 'phone-03-group-list-open', scroll: 'top', pop: 'group' }),
    f({ id: 'phone-04-on-this-day', otd: true, scroll: 'top' }),
    f({ id: 'phone-B-05-year-scrubber', scroll: 'b-2015+150', scrub: true }),
    f({ id: 'phone-06-faroese', lang: 'fo', otd: true, scroll: 'top' }),
    f({ id: 'phone-07-daylight', scroll: 'b-2015+150', skin: 'daylight' })
  ];
  window.TLPH = K;
})();
