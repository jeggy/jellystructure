/* ================================================================================================
   tl-tv.js — every TV frame of the round, built from tl-data.js. No literal title, count or string.

   ONE STAGE: 1920 × 1080, 1 dp = 2 stage px. Every size is the shipped Kotlin's, doubled:
     gutter raviloHPad 48 dp → 96 · tile LANDSCAPE 256 × 144 dp → 512 × 288 · itemSpacing 16 → 32
     rowGap 36 → 72 · trackPadV 20 → 40 · rowHeadPadB 10 → 20 · row heading 16 sp → 32 (Space Grotesk
     SemiBold, −0.3 sp) · tile title 18 sp → 36 · tile subtitle 14 sp → 28 · app bar 60 dp → 120
     focus: TILE_FOCUS_SCALE 1.10 on the picture, a 3 dp ring in focusRing drawn inside it, a 24 dp glow
     (Tile.kt:198-200) — Home's tile, unchanged. The header controls are Browse's sort chip
     (SeededBrowseScreen.kt:1052: 18 dp radius, surfaceVariant, 14 sp, 14 × 8 dp, a 2 dp ring) and the
     list is Browse's SortPopover (:1329: 260 dp, surfaceVariant, 12 dp radius, rows 10 × 8 dp, 14 sp +
     12 sp, the focused row a white face with the page's ink, popoverRowInk).

   K.FRAMES          every frame, in order; `id` is the PNG's name
   spec:
     dir      'A' (a heading line per band) | 'B' (the spine)
     lang     'en' | 'da' | 'fo'           skin  'aurora' | 'midnight' | 'noir'
     order    'newest' | 'oldest'          group 'year' | 'five' | 'decade' | 'none'
     otd      true: On this day is showing (27 Dec)
     scroll   'top' | a row key (that row sits under the bar) | 'end'
     focus    'tile:<rowKey>:<i>' | 'chip-order' | 'chip-group' | 'chip-both' | 'opt:<i>' | 'tab:0'
     pop      null | 'group' | 'both'
     combined true: one button, Newest · 5 years
     empty    true: today's empty collection
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TL, K = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }

  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var I = {
    chev:   '<svg' + st + '><path d="M6 9.5l6 6 6-6"/></svg>',
    check:  '<svg' + st + ' stroke-width="2.8"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>',
    search: '<svg' + st + '><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/></svg>'
  };
  K.I = I;

  /* ---- geometry (stage px) ------------------------------------------------------------------- */
  var G = {
    gut: 96, barH: 120, headTop: 150, headH: 64, headGap: 40,
    tileW: 512, tileH: 288, gap: 32, scale: 1.10,
    rhH: 40, rhPad: 20, trackPad: 40, titleGap: 16, titleH: 46, capH: 36, rowGap: 72,
    safeB: 54, spineW: 284
  };
  G.trackH = G.trackPad + G.tileH + G.titleGap + G.titleH + G.capH + G.trackPad;   /* 472 */
  K.G = G;

  /* ---- the page as rows ------------------------------------------------------------------------ */
  function rowsFor(spec) {
    var L = spec.lang, rows = [];
    rows.push({ key: 'cw', label: S.T(L, 'continue'), cw: true,
      items: S.CONTINUE.map(function (c) { var v = S.byTitle(c.t); return { v: v, pct: c.pct }; }) });
    if (spec.otd) {
      var o = S.onThisDay();
      rows.push({ key: 'otd', label: S.T(L, 'onThisDay'), count: o.length, otd: true, items: o.map(function (v) { return { v: v }; }) });
    }
    S.bands(L, spec.order, spec.group).forEach(function (b) {
      rows.push({ key: b.key, label: b.label, count: b.items.length, undated: b.undated, items: b.items.map(function (v) { return { v: v }; }) });
    });
    return rows;
  }
  K.rowsFor = rowsFor;

  /* page y of each row (0 = the header's top, which sits at G.headTop when the page is at the top) */
  function layout(spec, rows) {
    var y = G.headH + G.headGap;
    rows.forEach(function (r) {
      r.y = y;
      r.headed = spec.dir === 'A' && r.label != null;
      r.trackY = y + (r.headed ? G.rhH + G.rhPad : 0);
      r.artY = r.trackY + G.trackPad;
      r.h = (r.headed ? G.rhH + G.rhPad : 0) + G.trackH;
      y += r.h + G.rowGap;
    });
    var scroll = 0;
    if (spec.scroll && spec.scroll !== 'top') {
      if (spec.scroll === 'end') { var last = rows[rows.length - 1]; scroll = last.y + last.h - (1080 - G.safeB - G.headTop); }
      else rows.forEach(function (r) { if (r.key === spec.scroll) scroll = r.y; });
    }
    return scroll;
  }

  /* ---- pieces ---------------------------------------------------------------------------------- */
  function fx(spec, name) { return spec.focus === name ? ' focused' : ''; }

  function picture(v) {
    if (!v.pic) {
      var h = S.hue(v.t);
      return '<div class="pic fb" style="background:linear-gradient(180deg,hsl(' + h + ',38%,22%),var(--surface))"><span>' + esc(v.t) + '</span></div>';
    }
    return '<div class="pic sc-' + v.pic + '"></div>';
  }

  /* one landscape tile, Home's: the picture, the title, then the caption (FR-6) */
  K.tile = function (spec, it, x, y, focused, opts) {
    opts = opts || {};
    var v = it.v, L = spec.lang;
    var cap = it.pct != null ? S.T(L, 'minLeft', { n: Math.round(v.min * (100 - it.pct) / 100) }) : S.caption(L, v, opts.otd);
    var watched = v.watched && it.pct == null;
    var h = '<div class="tile' + (focused ? ' focused' : '') + (watched ? ' watched' : '') + (opts.edge ? ' ' + opts.edge : '') + '" style="left:' + x + 'px;top:' + y + 'px">';
    h += '<div class="art">' + picture(v);
    if (watched) h += '<div class="dim"></div><span class="wbadge" aria-hidden="true">' + I.check + '</span>';
    if (it.pct != null) h += '<div class="pbar"><i style="width:' + it.pct + '%"></i></div>';
    h += '<div class="ring"></div></div>';
    h += '<div class="tt">' + esc(v.t) + '</div><div class="cap">' + esc(cap) + '</div></div>';
    return h;
  };

  function chip(spec, name, text) {
    return '<div class="chip' + fx(spec, name) + (spec.pop && (name === 'chip-' + spec.pop) ? ' open' : '') + '" data-chip="' + name + '"><span>' + esc(text) + '</span>' + I.chev + '</div>';
  }
  function header(spec) {
    var L = spec.lang, h = '<div class="hdr"><h1>' + esc(S.COLLECTION) + '</h1>';
    if (spec.combined) {
      h += chip(spec, 'chip-both', S.T(L, spec.order + 'Short') + ' · ' + S.T(L, spec.group));
    } else {
      h += chip(spec, 'chip-order', S.T(L, 'order') + ': ' + S.T(L, spec.order));
      h += chip(spec, 'chip-group', S.T(L, 'group') + ': ' + S.T(L, spec.group));
    }
    return h + '</div>';
  }

  function bar(spec) {
    var L = spec.lang, h = '<div class="bar"><div class="brand"><i></i>Ravilo</div><div class="tabs">';
    S.STR[L].nav.forEach(function (n, i) { h += '<div class="tab' + fx(spec, 'tab:' + i) + '">' + esc(n) + '</div>'; });
    h += '</div><div class="ctx">· ' + esc(S.COLLECTION) + '</div><div class="sp"></div><div class="clock">20:14</div>';
    h += '<div class="ib" aria-label="' + esc(S.T(L, 'search')) + '">' + I.search + '</div><div class="av">' + esc(S.VIEWER.initial) + '</div></div>';
    return h;
  }

  /* the choice list: Browse's SortPopover, opened under its chip */
  function popover(spec) {
    var L = spec.lang, h = '<div class="pop" data-under="chip-' + spec.pop + '">', i = 0;
    function opt(label, sub, on) {
      var name = 'opt:' + (i++);
      return '<div class="opt' + (on ? ' on' : '') + fx(spec, name) + '"><span class="mk">' + (on ? I.check : '') + '</span><span class="lb"><b>' + esc(label) + '</b>' + (sub ? '<small>' + esc(sub) + '</small>' : '') + '</span></div>';
    }
    function sample(g) { return g === 'none' ? null : S.label(L, g, g === 'year' ? 2019 : g === 'five' ? 2015 : 2010); }
    if (spec.pop === 'both') {
      h += '<div class="ph">' + esc(S.T(L, 'order')) + '</div>';
      S.ORDERS.forEach(function (o) { h += opt(S.T(L, o), null, spec.order === o); });
      h += '<div class="ph">' + esc(S.T(L, 'group')) + '</div>';
    }
    if (spec.pop === 'group' || spec.pop === 'both') S.GROUPS.forEach(function (g) { h += opt(S.T(L, g), sample(g), spec.group === g); });
    return h + '</div>';
  }

  /* ---- the Timeline page ----------------------------------------------------------------------- */
  function page(spec) {
    var L = spec.lang, rows = rowsFor(spec), scroll = layout(spec, rows), off = G.headTop - scroll;
    var x0 = spec.dir === 'B' ? G.gut + G.spineW : G.gut, h = '';
    var focusRow = null, focusCol = -1;
    if (spec.focus && spec.focus.indexOf('tile:') === 0) { var p = spec.focus.split(':'); focusRow = p[1]; focusCol = +p[2]; }
    h += '<div class="pg" style="transform:translateY(' + off + 'px)">';
    h += header(spec);
    rows.forEach(function (r) {
      if (r.headed) {
        h += '<div class="rh" style="left:' + x0 + 'px;top:' + r.y + 'px"><b>' + esc(r.label) + '</b>' + (r.count != null ? '<span>· ' + esc(S.count(L, r.count)) + '</span>' : '') + '</div>';
      }
      r.items.forEach(function (it, i) {
        var x = x0 + i * (G.tileW + G.gap);
        if (x > 1920) return;
        h += K.tile(spec, it, x, r.artY, r.key === focusRow && i === focusCol, { otd: r.otd });
      });
      if (spec.dir === 'B') {
        var cur = r.key === focusRow;
        h += '<div class="sp-lb' + (r.cw ? ' cw' : '') + (cur ? ' cur' : '') + '" style="top:' + (r.artY + 4) + 'px">' +
          (r.cw ? '' : '<i class="node"></i>') + '<b>' + esc(r.label != null ? r.label : '') + '</b>' +
          (r.count != null ? '<span>' + esc(S.count(L, r.count)) + '</span>' : '') + '</div>';
      }
    });
    h += '</div>';
    if (spec.dir === 'B') {
      var first = rows.filter(function (r) { return !r.cw; })[0];
      h += '<div class="spine" style="top:' + Math.max(G.barH, first.artY + off + 26) + 'px"></div>';
    }
    if (spec.pop) h += popover(spec);
    return h;
  }

  function emptyPage(spec) {
    return '<div class="empty">' + esc(S.T(spec.lang, 'empty')) + '</div>';
  }

  /* ---- the tile sheet: every tile state, Home's tile at 100 % -------------------------------------- */
  var SHEET = [
    ['Focused · day · minutes', { v: 'Beach day' }, true],
    ['Watched (dimmed, ✓)', { v: 'Lake swim' }],
    ['No picture · year only', { v: 'Garden harvest' }],
    ['Month only', { v: 'Birthday party' }],
    ['Year only · picture', { v: 'Holiday drive' }],
    ['Hours and minutes', { v: 'Wedding dance' }],
    ['Undated', { v: 'Old reel 1' }],
    ['Undated · no picture', { v: 'Old reel 2' }],
    ['On this day · years ago', { v: 'Snowball fight', otd: true }],
    ['Continue Watching · 40 %', { v: 'Wedding dance', pct: 40 }],
    ['Watched, focused (un-dims)', { v: 'Lake swim' }, true],
    ['Long title, focused', { v: 'Christmas morning' }]
  ];
  function sheet(spec) {
    var h = '', cols = 3, cw = 560, x0 = 120, y0 = 110, rowH = 520;
    SHEET.forEach(function (s, i) {
      var c = i % cols, r = Math.floor(i / cols), x = x0 + c * cw, y = y0 + r * rowH;
      var it = { v: S.byTitle(s[1].v), pct: s[1].pct };
      h += '<div class="sh-lb" style="left:' + x + 'px;top:' + (y - 56) + 'px">' + esc(s[0]) + '</div>';
      h += K.tile(spec, it, x, y, !!s[2], { otd: s[1].otd });
    });
    return h;
  }

  /* ---- a frame -------------------------------------------------------------------------------- */
  K.frame = function (spec) {
    var th = S.TV[spec.skin || 'aurora'];
    var vars = '--bg:' + th.bg + ';--surface:' + th.surface + ';--sv:' + th.sv + ';--text:' + th.text + ';--soft:' + th.soft + ';--dim:' + th.dim +
      ';--accent:' + th.accent + ';--ring:' + th.ring + ';--glow:' + th.glow + ';--r:' + (th.r * 2) + 'px;';
    var body = spec.sheet ? sheet(spec) : spec.empty ? emptyPage(spec) : page(spec);
    var cls = 'tv dir-' + (spec.dir || 'A') + (spec.sheet ? ' sheet' : '');
    var h = '<div class="frame ' + cls + '" id="' + spec.id + '" data-skin="' + (spec.skin || 'aurora') + '" lang="' + spec.lang + '" style="' + vars + '">';
    h += body + (spec.sheet ? '' : bar(spec));
    if (S.CHECK) h += '<div class="check">' + esc(S.CHECK) + '</div>';
    return h + '</div>';
  };

  /* after insertion: hang each open list under its chip, as Browse does (underChip) */
  K.place = function (root) {
    Array.prototype.forEach.call(root.querySelectorAll('.pop'), function (p) {
      var f = p.parentNode, c = f.querySelector('[data-chip="' + p.getAttribute('data-under') + '"]');
      if (!c) return;
      var fr = f.getBoundingClientRect(), cr = c.getBoundingClientRect();
      p.style.left = Math.round(cr.left - fr.left) + 'px';
      p.style.top = Math.round(cr.bottom - fr.top + 12) + 'px';
    });
  };

  /* ---- the frames --------------------------------------------------------------------------- */
  var D = { lang: 'en', order: 'newest', group: 'five' };
  function f(o) { var r = {}; for (var k in D) r[k] = D[k]; for (var j in o) r[j] = o[j]; return r; }
  K.FRAMES = [
    f({ id: 'tv-A-01-default', dir: 'A', scroll: 'top', focus: 'tile:cw:0' }),
    f({ id: 'tv-B-01-default', dir: 'B', scroll: 'top', focus: 'tile:cw:0' }),
    f({ id: 'tv-A-02-group-list-open', dir: 'A', scroll: 'top', focus: 'opt:1', pop: 'group' }),
    f({ id: 'tv-A-02c-combined-button-open', dir: 'A', scroll: 'top', focus: 'opt:3', pop: 'both', combined: true }),
    f({ id: 'tv-A-03-year-middle', dir: 'A', group: 'year', scroll: 'b-2019', focus: 'tile:b-2019:0' }),
    f({ id: 'tv-A-04-oldest-decade-top', dir: 'A', order: 'oldest', group: 'decade', scroll: 'top', focus: 'chip-group' }),
    f({ id: 'tv-A-05-none', dir: 'A', group: 'none', scroll: 'b-all', focus: 'tile:b-all:0' }),
    f({ id: 'tv-A-06-bottom-undated', dir: 'A', scroll: 'end', focus: 'tile:b-undated:0' }),
    f({ id: 'tv-A-07-on-this-day', dir: 'A', otd: true, scroll: 'otd', focus: 'tile:otd:0' }),
    f({ id: 'tv-A-08-tile-sheet', dir: 'A', sheet: true }),
    f({ id: 'tv-A-09-empty', dir: 'A', empty: true, focus: 'tab:0' }),
    f({ id: 'tv-A-10-faroese', dir: 'A', lang: 'fo', otd: true, scroll: 'top', focus: 'chip-order' }),
    f({ id: 'tv-A-11-noir', dir: 'A', skin: 'noir', scroll: 'top', focus: 'tile:cw:0' }),
    f({ id: 'tv-A-12-midnight-list', dir: 'A', skin: 'midnight', scroll: 'top', focus: 'opt:1', pop: 'group' })
  ];

  window.TLTV = K;
})();
