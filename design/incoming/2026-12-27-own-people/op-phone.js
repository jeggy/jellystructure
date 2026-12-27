/* ================================================================================================
   op-phone.js — the phone frames (Pixel 9, 412 × 915), built from op-data.js.

   The bezel, status bar, app bar, bottom bar and the bottom sheet are the shipped phone mockup's own
   classes (../../ravilo/mobile/ravilo-phone.css: .phone .screen .statusbar .scroll .appbar .bnav
   .sheet-scrim .psheet .grab), and the Timeline page is the Timeline round's promoted .tlp-* rules.
   The person page's header is the shipped P2 · Compact (.pphead .pph-photo .pph-name .pph-meta).
   What this round adds is .tlp-face, .tlp-faces, .tlp-clear, .tlp-nomatch, .tlp-sheet and, for option
   B only, .tlp-strip.

   The page scrolls for real: each band's heading is position:sticky under the app bar.

   spec: lang, order, group, picked [ids], sheet (true: the People sheet is open), strip (true: option B),
         scroll ('top' | '<band key>+<px>'), view ('person'), person
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TL, K = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var CHEV = '<svg' + st + '><path d="M6 9.5l6 6 6-6"/></svg>';
  var CHECK = '<svg' + st + ' stroke-width="2.8"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>';
  var X = '<svg' + st + ' stroke-width="2.6"><path d="M6.5 6.5l11 11M17.5 6.5l-11 11"/></svg>';
  var BACK = '<svg' + st + '><path d="M15 5l-7 7 7 7"/></svg>';
  var uid = 0;

  var SIL = '<svg viewBox="0 0 100 100" preserveAspectRatio="xMidYMid slice" aria-hidden="true"><g class="sil"><circle cx="50" cy="40" r="19"/><path d="M14 100c2-22 18-34 36-34s34 12 36 34z"/></g></svg>';
  function face(p) {
    if (p.photo) return '<i class="tlp-face ph-' + p.photo + '" role="img" aria-label="' + esc(p.name) + '">' + SIL + '</i>';
    return '<i class="tlp-face ini" role="img" aria-label="' + esc(p.name) + '">' + esc(p.name.charAt(0)) + '</i>';
  }

  var STATUS = '<div class="statusbar"><span>20:14</span><span class="ic">' +
    '<svg width="17" height="12" viewBox="0 0 17 12" fill="currentColor"><rect x="0" y="7" width="3" height="5" rx="1"/><rect x="4.5" y="4.5" width="3" height="7.5" rx="1"/><rect x="9" y="2" width="3" height="10" rx="1"/><rect x="13.5" y="0" width="3" height="12" rx="1"/></svg>' +
    '<svg width="25" height="12" viewBox="0 0 25 12" fill="none"><rect x="1" y="1" width="20" height="10" rx="3" stroke="currentColor" stroke-opacity=".5"/><rect x="2.5" y="2.5" width="15" height="7" rx="1.5" fill="currentColor"/></svg></span></div>';
  /* the Ravilo mark: its gradient id is minted from a counter (PROCESS.md, "two traps") */
  function brand() {
    var id = 'opj' + (++uid);
    return '<div class="brand"><svg class="mark" viewBox="12 20 76 76" aria-hidden="true"><defs><linearGradient id="' + id + '" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="var(--accent)"/><stop offset="1" stop-color="var(--accent-2)"/></linearGradient></defs>' +
      '<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#' + id + ')"/><g stroke="url(#' + id + ')" stroke-width="4.5" stroke-linecap="round" fill="none"><path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/><path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/></g></svg><span class="wm">Ravilo</span></div>';
  }
  var NAV = [
    '<svg viewBox="0 0 24 24"><path d="M4 11l8-7 8 7"/><path d="M6 10v9h12v-9"/></svg>',
    '<svg viewBox="0 0 24 24"><rect x="3" y="4" width="13" height="16" rx="2"/><path d="M19 6v14M7 8h5M7 12h5"/></svg>',
    '<svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="M20.5 20.5l-4.2-4.2"/></svg>',
    '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M15.5 8.5l-2 5-5 2 2-5z"/></svg>'
  ];
  var NAV_L = { en: ['Home', 'Library', 'Search', 'Discover', 'Profile'], da: ['Hjem', 'Bibliotek', 'Søg', 'Opdag', 'Profil'], fo: ['Heim', 'Savn', 'Leita', 'Uppdaga', 'Vangi'] };
  function bnav(lang) {
    var L = NAV_L[lang], h = '<nav class="bnav"><div class="brow"><i class="bnind" style="transform:translateX(13px)"></i>';
    NAV.forEach(function (n, i) { h += '<button class="bn' + (i === 0 ? ' on' : '') + '"><span class="p">' + n + '</span><b>' + esc(L[i]) + '</b></button>'; });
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
    if (watched) h += '<span class="wb" aria-hidden="true">' + CHECK + '</span>';
    if (it.pct != null) h += '<div class="pb"><i style="width:' + it.pct + '%"></i></div>';
    return h + '</div><div class="tt">' + esc(v.t) + '</div><div class="cap">' + esc(cap) + '</div></div>';
  }
  function chip(id, inner, open, cls, label) { return '<button class="tlp-chip' + (cls || '') + (open ? ' open' : '') + '" data-chip="' + id + '"' + (label ? ' aria-label="' + esc(label) + '"' : '') + '>' + inner + '</button>'; }
  function peopleLabel(picked) {
    var ns = picked.map(function (id) { return S.person(id).name; });
    return ns.length <= 2 ? ns.join(', ') : ns.slice(0, 2).join(', ') + ' +' + (ns.length - 2);
  }

  function header(spec) {
    var L = spec.lang, picked = spec.picked || [];
    var h = '<div class="tlp-hdr"><h1>' + esc(S.COLLECTION) + '</h1><div class="tlp-chips">' +
      chip('order', '<span>' + esc(S.T(L, 'order') + ': ' + S.T(L, spec.order)) + '</span>' + CHEV) +
      chip('group', '<span>' + esc(S.T(L, 'group') + ': ' + S.T(L, spec.group)) + '</span>' + CHEV);
    if (!spec.strip) {
      if (picked.length) {
        h += chip('people', '<span class="tlp-faces">' + picked.map(function (id) { return face(S.person(id)); }).join('') + '</span><span>' + esc(peopleLabel(picked)) + '</span>' + CHEV, spec.sheet, ' picked', S.T(L, 'people') + ': ' + picked.map(function (id) { return S.person(id).name; }).join(', '));
        h += chip('clear', X + '<span>' + esc(S.T(L, 'clear')) + '</span>', false, ' tlp-clear', S.T(L, 'clear') + ' ' + S.T(L, 'people').toLowerCase());
      } else h += chip('people', '<span>' + esc(S.T(L, 'people')) + '</span>' + CHEV, spec.sheet);
    }
    h += '</div></div>';
    if (spec.strip) {   /* option B: the face strip, a tap toggles; Clear closes the strip's row */
      h += '<div class="tlp-strip">';
      S.PEOPLE.forEach(function (p) {
        var on = picked.indexOf(p.id) >= 0;
        h += '<button class="tlp-sf' + (on ? ' on' : '') + '" aria-pressed="' + on + '"><span class="ring">' + face(p) + (on ? '<span class="ok">' + CHECK + '</span>' : '') + '</span><b>' + esc(p.name) + '</b></button>';
      });
      if (picked.length) h += '<button class="tlp-sf clr"><span class="ring">' + X + '</span><b>' + esc(S.T(L, 'clear')) + '</b></button>';
      h += '</div>';
    }
    return h;
  }

  function page(spec) {
    var L = spec.lang, h = '<div class="tlp">' + header(spec);
    h += '<div class="tlp-rh">' + esc(S.T(L, 'continue')) + '</div><div class="tlp-track">';
    S.CONTINUE.forEach(function (c) { h += tile(L, { v: S.byTitle(c.t), pct: c.pct }); });
    h += '</div>';
    var bands = S.bandsOf(L, spec.order, spec.group, spec.picked);
    if (!bands.length && spec.picked && spec.picked.length) h += '<p class="tlp-nomatch" role="status">' + esc(S.T(L, 'noMatch')) + '</p>';
    bands.forEach(function (b) {
      h += '<section class="tlp-band" data-key="' + b.key + '"><div class="tlp-bh">' + (b.person ? face(b.person) : '') + '<b>' + esc(b.label) + '</b><span>· ' + esc(S.count(L, b.items.length)) + '</span></div><div class="tlp-grid">';
      b.items.forEach(function (v) { h += tile(L, { v: v }); });
      h += '</div></section>';
    });
    return h + '</div>';
  }

  /* the People sheet (FR-14, phone): the shipped bottom sheet; a tap toggles and the page behind
     updates at once, so the page under the scrim is already the filtered one */
  function sheet(spec) {
    var L = spec.lang, picked = spec.picked || [];
    var h = '<div class="sheet-scrim on"></div><div class="psheet on tlp-sheet"><div class="grab"></div><h4>' + esc(S.T(L, 'people')) + '</h4>';
    S.PEOPLE.forEach(function (p) {
      var on = picked.indexOf(p.id) >= 0;
      h += '<button class="tlp-prow' + (on ? ' on' : '') + '" role="checkbox" aria-checked="' + on + '">' + face(p) +
        '<span class="tx"><b>' + esc(p.name) + '</b><small>' + esc(S.count(L, p.count)) + '</small></span><span class="box">' + (on ? CHECK : '') + '</span></button>';
    });
    return h + '</div>';
  }

  function personPage(spec) {
    var L = spec.lang, p = S.byName(spec.person);
    var vids = S.VIDEOS.filter(function (v) { return v.ppl.indexOf(p.id) >= 0; }).sort(function (a, b) { return a.t.localeCompare(b.t); });
    var h = '<div class="pphead"><div class="pph-photo">' + (p.photo ? '<span class="ph-' + p.photo + '" style="position:absolute;inset:0">' + SIL + '</span>' : '<span class="pph-ini">' + esc(p.name.charAt(0)) + '</span>') + '</div>' +
      '<div class="pph-col"><div class="pph-name">' + esc(p.name) + '</div><div class="pph-meta"><span class="part">◂ ' + esc(S.COLLECTION) + '</span><span class="part">· ' + esc(S.STR_SHIPPED[L].titles.replace('{count}', vids.length)) + '</span></div></div></div>';
    h += '<div class="op-pgrid">';
    vids.forEach(function (v) { h += '<div class="op-pt"><div class="pp">' + pic(v) + '</div><div class="t">' + esc(v.t) + '</div></div>'; });
    return h + '</div>';
  }

  K.frame = function (spec) {
    var h = '<div class="frame phf" id="' + spec.id + '" lang="' + spec.lang + '"><div class="phone"><div class="punch"></div><div class="screen">';
    var ab = spec.view === 'person'
      ? '<div class="appbar"><span class="op-back">' + BACK + '</span><span class="tlp-ctx" style="color:var(--ink);font-weight:600">' + esc(spec.person) + '</span><span class="sp"></span></div>'
      : '<div class="appbar">' + brand() + '<span class="tlp-ctx">· ' + esc(S.COLLECTION) + '</span><span class="sp"></span></div>';
    h += STATUS + '<div class="scroll">' + ab + (spec.view === 'person' ? personPage(spec) : page(spec)) + '</div>' + bnav(spec.lang);
    if (spec.sheet) h += sheet(spec);
    if (S.CHECK) h += '<div class="check">' + esc(S.CHECK) + '</div>';
    return h + '</div></div></div>';
  };

  K.after = function (root, specs) {
    specs.forEach(function (spec) {
      var f = root.querySelector('#' + spec.id); if (!f) return;
      var sc = f.querySelector('.scroll'), ab = f.querySelector('.appbar');
      Array.prototype.forEach.call(f.querySelectorAll('.tlp-bh'), function (e) { e.style.top = ab.offsetHeight + 'px'; });
      if (spec.scroll && spec.scroll !== 'top') {
        var p = spec.scroll.split('+'), sec = f.querySelector('[data-key="' + p[0] + '"]');
        if (sec) sc.scrollTop = sec.offsetTop - ab.offsetHeight + (+p[1] || 0);
      }
    });
  };

  var D = { lang: 'en', order: 'newest', group: 'five', picked: [] };
  function f(o) { var r = {}; for (var k in D) r[k] = D[k]; for (var j in o) r[j] = o[j]; return r; }
  var AB = [-1, -2];
  K.FRAMES = [
    f({ id: 'phone-A-01-people', scroll: 'top' }),
    f({ id: 'phone-A-02-picker-sheet', scroll: 'top', picked: AB, sheet: true }),
    f({ id: 'phone-A-03-filtered', scroll: 'top', picked: AB }),
    f({ id: 'phone-B-04-face-strip', scroll: 'top', picked: AB, strip: true }),
    f({ id: 'phone-05-own-person-page', view: 'person', person: 'Anna' }),
    f({ id: 'phone-06-group-by-people', group: 'people', scroll: 'p2+0' }),
    f({ id: 'phone-A-07-no-match', scroll: 'top', picked: [-3, -4] }),
    f({ id: 'phone-A-08-faroese-filtered', lang: 'fo', scroll: 'top', picked: AB }),
    f({ id: 'phone-A-09-daylight-sheet', scroll: 'top', picked: AB, sheet: true, skin: 'daylight' })
  ];
  window.OPPH = K;
})();
