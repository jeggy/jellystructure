/* ================================================================================================
   xt-kit.js — the round's builders. Every frame is a string of HTML built from xt-data.js, so the
   TV, the phone, the computer and music mode cannot disagree about a name, a kind or a minute.

   PREFIXES
     xtr-*   canvas furniture (captions, annotations, the frame box). Promotes to nothing.
     xt-*    the proposal. `design/ravilo/` is reference only (no Gradle task reads it), so these
             rules are the specification the Compose is built from, not CSS that ships.

   UNITS
     TV frames are the 1920 × 1080 stage in stage px (1 dp = 2 px). Phone frames are 412 dp wide and
     computer frames 1440 px wide, both in CSS px, rendered at --scale 2.

   FOCUS (TV). The shipping rule (one-focus-look-on-the-tv… FR-13 over FR-1, FR-7): a FACE (a tab, a
   button) fills with the theme's focusRing and its label is #0a0c13; a PICTURE (an extra's card, the
   plain card that stands in for a missing picture included) grows 1.10 and takes one 3 dp line in the
   same focusRing colour, flush inside its edge, its label as it rests. The two are one colour.
   ================================================================================================ */
(function () {
  'use strict';
  var X = window.XT, K = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  K.esc = esc;

  /* ---- icons: 24 box, round stroke. The nine kind icons are this round's; the rest are the house's -- */
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var sf = ' viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"';
  var I = {
    trailer:    '<svg' + st + '><rect x="3" y="5" width="18" height="14" rx="3"/><path d="M10 9.2v5.6l4.6-2.8z" fill="currentColor"/></svg>',
    featurette: '<svg' + st + '><path d="M12 3.6l2.5 5.2 5.7.8-4.1 4 1 5.7L12 16.6l-5.1 2.7 1-5.7-4.1-4 5.7-.8z"/></svg>',
    behind:     '<svg' + st + '><path d="M4 10.5h16v8a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 18.5z"/><path d="M4 10.5l-.5-2.9a1.5 1.5 0 0 1 1.2-1.7l12.6-2.2a1.5 1.5 0 0 1 1.7 1.2l.5 2.6z"/><path d="M8.4 5.3l2.4 3.6M13.4 4.4l2.4 3.6"/></svg>',
    deleted:    '<svg' + st + '><circle cx="6.5" cy="7" r="2.6"/><circle cx="6.5" cy="17" r="2.6"/><path d="M8.7 8.5L20 17M8.7 15.5L20 7"/></svg>',
    interview:  '<svg' + st + '><rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21M8.5 21h7"/></svg>',
    scene:      '<svg' + st + '><rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7.5 4v16M16.5 4v16M3 9h4.5M3 15h4.5M16.5 9H21M16.5 15H21"/></svg>',
    short:      '<svg' + st + '><circle cx="12" cy="12" r="8.5"/><circle cx="12" cy="7.6" r="1.7"/><circle cx="12" cy="16.4" r="1.7"/><circle cx="7.6" cy="12" r="1.7"/><circle cx="16.4" cy="12" r="1.7"/></svg>',
    clip:       '<svg' + st + '><path d="M7 3v14h14"/><path d="M3 7h14v14"/></svg>',
    extra:      '<svg' + st + '><circle cx="12" cy="12" r="8.5"/><path d="M10.3 8.7v6.6l5.2-3.3z" fill="currentColor"/></svg>',
    play:       '<svg' + sf + '><path d="M7 4.5v15l12.5-7.5z"/></svg>',
    plus:       '<svg' + st + ' stroke-width="2.2"><path d="M12 5v14M5 12h14"/></svg>',
    more:       '<svg' + sf + '><circle cx="5" cy="12" r="2.1"/><circle cx="12" cy="12" r="2.1"/><circle cx="19" cy="12" r="2.1"/></svg>',
    check:      '<svg' + st + ' stroke-width="3"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>',
    search:     '<svg' + st + ' stroke-width="2.2"><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/></svg>',
    shuffle:    '<svg' + st + '><path d="M4 7h3.5c5 0 5 10 10 10H20M4 17h3.5c1.8 0 2.9-1.3 3.8-3M14.7 10c.9-1.7 2-3 3.8-3H20M17.5 4.5 20 7l-2.5 2.5M17.5 14.5 20 17l-2.5 2.5"/></svg>',
    back:       '<svg' + st + ' stroke-width="2.4"><path d="M14.5 5.5L8 12l6.5 6.5"/></svg>',
    chevR:      '<svg' + st + ' stroke-width="2.4"><path d="M9.5 6l6 6-6 6"/></svg>',
    home:       '<svg' + st + '><path d="M4 11l8-6.5 8 6.5v8.5a1 1 0 0 1-1 1h-4.5v-6h-5v6H5a1 1 0 0 1-1-1z"/></svg>',
    library:    '<svg' + st + '><path d="M5 4v16M10 4v16M15 4.5l4.5 15"/></svg>',
    books:      '<svg' + st + '><path d="M4 18V6.5A2.5 2.5 0 0 1 6.5 4H20v13H6.5A2.5 2.5 0 0 0 4 19.5 2.5 2.5 0 0 0 6.5 22H20"/></svg>',
    film:       '<svg' + st + '><rect x="3" y="5" width="18" height="14" rx="2.5"/><path d="M3 9.5h18M8 5v4.5M16 5v4.5"/></svg>',
    tv:         '<svg' + st + '><rect x="3" y="5" width="18" height="12" rx="2"/><path d="M8 21h8M12 17v4"/></svg>',
    bookmark:   '<svg' + st + '><path d="M6.5 4h11v16.5L12 16.5 6.5 20.5z"/></svg>',
    cursor:     '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 2.5v17.2l4.3-4.1 2.9 6.6 3-1.3-2.9-6.5h6z" fill="#fff" stroke="#0a0c13" stroke-width="1.4" stroke-linejoin="round"/></svg>'
  };
  K.I = I;

  /* ---- a stand-in picture: two hues, a light from the upper left, a dark floor -------------------- */
  function art(pic) {
    if (!pic) return '';
    var a = pic[0], b = pic[1];
    return 'background:radial-gradient(90% 80% at 26% 22%, hsla(' + a + ',70%,66%,.55), transparent 62%),'
      + 'linear-gradient(180deg, transparent 52%, rgba(4,5,9,.42) 100%),'
      + 'linear-gradient(155deg, hsl(' + a + ',46%,36%), hsl(' + b + ',42%,15%));';
  }
  K.art = art;

  function kindMeta(e, lang) { return esc(X.kind(e.kind, lang)) + '<span class="xt-sep" aria-hidden="true"> · </span>' + X.mins(e.min); }
  function a11y(e, lang) {
    var s = X.t('xt.card_a11y', { name: e.name, kind: X.kind(e.kind, lang), min: e.min }, lang);
    if (e.p) s += ', ' + X.t('xt.card_a11y_started', { pct: Math.round(e.p * 100) }, lang);
    if (e.w) s += ', ' + X.t('action.watched', null, lang);
    return s;
  }
  K.a11y = a11y;

  /* the marks that sit ON a picture: the progress bar (started) and the played ✓ (watched) */
  function picMarks(e) {
    var h = '';
    if (!e.pic) h += '<span class="xt-noart">' + I[e.kind] + '</span>';
    if (e.p) h += '<span class="xt-bar"><i style="width:' + Math.round(e.p * 100) + '%"></i></span>';
    if (e.w) h += '<span class="xt-wck">' + I.check + '</span>';
    return h;
  }
  K.picMarks = picMarks;

  function tabLabel(k, lang) {
    if (k === 'extras') return X.t('xt.tab', null, lang);
    if (k === 'details') return lang === 'da' ? X.DA_DETAILS : X.t('detail.details');
    if (k === 'episodes') return X.t('detail.episodes', null, lang);
    if (k === 'cast') return X.t('detail.cast', null, lang);
    return X.t('section.related', null, lang);
  }
  K.tabLabel = tabLabel;
  function groupHead(g, title, lang) { return g.head === 'series' ? esc(title.name) : esc(X.t('detail.season_n', { n: g.head }, lang)); }

  /* ================================================================================================
     TV — the 1920 stage
     ================================================================================================ */
  function tvVars(skin) {
    var c = X.THEMES[skin];
    function rgb(h) { var n = parseInt(h.slice(1), 16); return (n >> 16 & 255) + ',' + (n >> 8 & 255) + ',' + (n & 255); }
    return '--bg:' + c.bg + ';--bg-rgb:' + rgb(c.bg) + ';--sv:' + c.sv + ';--card:' + c.card + ';--acc:' + c.accent + ';--acc-dim:' + c.accentDim
      + ';--on-acc-dim:' + c.onAccentDim + ';--ink:' + c.text + ';--ink-rgb:' + rgb(c.text) + ';--soft:' + c.soft + ';--dim:' + c.dim + ';--ring:' + c.ring + ';';
  }

  /* layouts. GRID: four across, 396 × 223, 48 apart so a card grown 1.10 from the gutter never meets its neighbour, running downwards (the lean). ROW: three across at 533 × 300, 64 apart, the fourth peeking (was 544 ×
     306 and the fourth peeking, a row like the Episodes row (drawn for comparison). */
  var TVL = {
    grid: { w: 396, h: 223, gap: 48, cols: 4, rowGap: 48 },
    row:  { w: 533, h: 300, gap: 64, cols: 99, rowGap: 48 }
  };
  var CAP_H = 14 + 2 * 38 + 34;            /* caption: 14 top, two name lines, the kind line */
  var HEAD_H = 72;                          /* a season heading: 34 px type in a 72 px band */

  function tvCard(e, x, y, L, focus, edge) {
    var f = focus === e.id;
    return '<div class="xt-tcard pic f' + (f ? ' focused' : '') + (edge ? ' ' + edge : '') + '" style="left:' + x + 'px;top:' + y + 'px;width:' + L.w + 'px"'
      + ' role="button" aria-label="' + esc(a11y(e)) + '" data-id="' + e.id + '">'
      + '<div class="art' + (e.pic ? '' : ' none') + '" style="height:' + L.h + 'px;' + art(e.pic) + '">' + picMarks(e) + '</div>'
      + '<div class="cap"><div class="t">' + esc(e.name) + '</div><div class="s">' + kindMeta(e) + '</div></div></div>';
  }

  /* the Extras tab's content, laid out from the top of the tab window */
  function tvExtras(title, spec) {
    var L = TVL[spec.layout || 'grid'], y = 30, h = '', heads = title.groups.length > 1;
    title.groups.forEach(function (g) {
      if (heads) { h += '<div class="xt-thead" style="top:' + y + 'px">' + groupHead(g, title) + '</div>'; y += HEAD_H; }
      g.items.forEach(function (e, i) {
        var col = i % L.cols, row = Math.floor(i / L.cols);
        var last = L.cols < 99 ? col === L.cols - 1 : i === g.items.length - 1;   /* a row's last card rests on the right gutter once scrolled in */
        h += tvCard(e, 96 + col * (L.w + L.gap), y + row * (L.h + CAP_H + L.rowGap), L, spec.focus, col === 0 ? 'edge-l' : last ? 'edge-r' : '');
      });
      y += Math.ceil(g.items.length / L.cols) * (L.h + CAP_H + L.rowGap);
    });
    return '<div class="xt-twin-in" style="transform:translateY(' + (-(spec.scroll || 0)) + 'px)">' + h + '</div>';
  }

  /* Details is not this round's: its content is drawn as quiet blocks so the tab row can be read */
  function tvDetailsBlocks() {
    return '<div class="xt-twin-in"><div class="xt-blocks" style="top:40px"><i style="width:980px"></i><i style="width:860px"></i><i style="width:420px"></i>'
      + '<span class="xtr-tag">Details — unchanged, not this round</span></div></div>';
  }

  function tvTabs(title, spec, lang) {
    var h = '<div class="xt-ttabs" role="tablist">';
    title.tabs.forEach(function (k) {
      var sel = spec.open === k, foc = spec.focus === 'tab:' + k;
      h += '<div class="xt-ttab f' + (sel ? ' sel' : '') + (foc ? ' focused' : '') + '" role="tab" aria-selected="' + sel + '">' + esc(tabLabel(k, lang)) + '<i class="bar-mark"></i></div>';
    });
    return h + '</div>';
  }

  function tvLogo(title, size) {
    return '<div class="xt-logo" style="font-size:' + size + 'px" role="img" aria-label="' + esc(title.name) + '"><i>' + esc(title.logo[0]) + '</i><b>' + esc(title.logo[1]) + '</b></div>';
  }
  function tvMeta(title) {
    var p = [];
    if (title.year) p.push(title.year);
    p.push(title.kind === 'series' ? title.seasons + ' seasons' : X.hm(title.dur));
    return '<div class="xt-tmeta">' + p.join('<span class="xt-sep" aria-hidden="true"> · </span>') + '</div>';
  }

  K.tv = function (spec) {
    var title = spec.title, folded = spec.state !== 'open';
    var h = '<div class="xtr-frame xt-tv' + (folded ? ' folded' : ' open') + '" id="' + spec.id + '" data-skin="' + (spec.skin || 'aurora') + '" style="' + tvVars(spec.skin || 'aurora') + '">';
    /* the backdrop: a harbour at dusk, gradients only */
    h += '<div class="xt-tback"></div><div class="xt-tscrim"></div>';
    if (!folded) {
      h += '<div class="xt-tbar"><span class="brand"><i></i>Ravilo</span><span class="nav">Home</span><span class="nav sel">Movies</span><span class="nav">Series</span><span class="nav">My List</span>'
        + '<span class="sp"></span><span class="ib">' + I.search + '</span><span class="clock">21:14</span><span class="av">E</span></div>';
      h += '<div class="xt-thero">' + tvLogo(title, 112) + tvMeta(title)
        + '<div class="xt-tbtns"><div class="xt-tbtn pri f edge-l' + (spec.focus === 'play' ? ' focused' : '') + '">' + I.play + 'Play</div>'
        + '<div class="xt-tbtn sec f">' + I.plus + 'My List</div><div class="xt-tbtn sec f">' + I.trailer + 'Trailer</div><div class="xt-tbtn sec f">' + I.more + 'More</div></div></div>';
    } else {
      h += '<div class="xt-tband">' + tvLogo(title, 54) + tvMeta(title) + '</div>';
    }
    h += '<div class="xt-ttabrow">' + tvTabs(title, spec) + '</div>';
    h += '<div class="xt-twin">' + (spec.open === 'extras' ? tvExtras(title, spec) : tvDetailsBlocks()) + '</div>';
    if (spec.note) h += '<div class="xtr-pin">' + spec.note + '</div>';
    return h + '</div>';
  };

  /* the kind sheet: nine icons, each as the plain card draws it, with en / da / fo */
  K.kindSheet = function (id) {
    var h = '<div class="xtr-frame xt-sheet" id="' + id + '" style="' + tvVars('aurora') + '"><div class="xt-sh-h">The nine kinds — the plain card each draws when an extra has no picture, and its label in en · da · fo</div><div class="xt-sh-g">';
    X.KINDS.forEach(function (k) {
      h += '<div class="xt-sh-c"><div class="art none">' + '<span class="xt-noart">' + I[k] + '</span></div>'
        + '<div class="t">' + esc(X.kind(k)) + '</div><div class="s">' + esc(X.kind(k, 'da')) + ' · ' + esc(X.kind(k, 'fo')) + '</div></div>';
    });
    return h + '</div></div>';
  };

  /* ================================================================================================
     PHONE — 412 dp. The title page, the Extras tab as a list (thumbnail and words)
     ================================================================================================ */
  function status() {
    return '<div class="xt-pstatus"><span>21:14</span><span class="ic"><svg width="16" height="12" viewBox="0 0 16 12"><path d="M15 1v10H1z" fill="currentColor"/></svg>'
      + '<svg width="24" height="12" viewBox="0 0 24 12"><rect x=".75" y=".75" width="20" height="10.5" rx="2.5" fill="none" stroke="currentColor" stroke-width="1.5"/><rect x="3" y="3" width="13" height="6" rx="1" fill="currentColor"/><rect x="22" y="4" width="1.5" height="4" rx=".7" fill="currentColor"/></svg></span></div>';
  }
  K.status = status;

  /* one extra as a phone row: 16:9 thumbnail on the left, the name (two lines at most) and the kind */
  function pRow(e, lang, o) {
    o = o || {};
    return '<div class="xt-prow' + (o.cls ? ' ' + o.cls : '') + '" role="button" aria-label="' + esc(a11y(e, lang)) + '">'
      + '<div class="th' + (e.pic ? '' : ' none') + '" style="' + art(e.pic) + '">' + picMarks(e) + '</div>'
      + '<div class="tx"><div class="t">' + esc(e.name) + '</div><div class="s">' + kindMeta(e, lang) + '</div></div></div>';
  }
  K.pRow = pRow;

  function pTabs(title, open, lang) {
    var h = '<div class="xt-ptabs" role="tablist">';
    title.tabs.forEach(function (k) { h += '<div class="xt-ptab' + (open === k ? ' sel' : '') + '" role="tab">' + esc(tabLabel(k, lang)) + '</div>'; });
    return h + '</div>';
  }
  function pList(title, lang) {
    var h = '<div class="xt-plist">', heads = title.groups.length > 1;
    title.groups.forEach(function (g) {
      if (heads) h += '<div class="xt-phead">' + groupHead(g, title, lang) + '</div>';
      g.items.forEach(function (e) { h += pRow(e, lang); });
    });
    return h + '</div>';
  }

  K.phone = function (spec) {
    var title = spec.title, lang = spec.lang || 'en';
    var h = '<div class="xtr-frame xt-phone" id="' + spec.id + '">' + status() + '<div class="xt-pscroll">';
    if (spec.at === 'top') {
      h += '<div class="xt-phero"><div class="bk" style="' + art([212, 240]) + '"></div><div class="lock"><i></i>Ravilo</div>'
        + '<div class="xt-plogo"><i>' + esc(title.logo[0]) + '</i> <b>' + esc(title.logo[1]) + '</b></div>'
        + '<div class="xt-pmeta">' + (title.year ? title.year + '<span class="xt-sep"> · </span>' : '') + (title.kind === 'series' ? title.seasons + ' seasons' : X.hm(title.dur)) + '</div>'
        + '<div class="xt-pbtns"><div class="pri">' + I.play + esc(X.t('action.play', null, lang)) + '</div><div class="sq" aria-label="My List">' + I.plus + '</div><div class="sq" aria-label="More">' + I.more + '</div></div></div>';
    } else {
      h += '<div class="xt-pbtns tail"><div class="pri">' + I.play + esc(X.t('action.play', null, lang)) + '</div><div class="sq">' + I.plus + '</div><div class="sq">' + I.more + '</div></div>';
    }
    h += pTabs(title, 'extras', lang) + pList(title, lang);
    if (spec.note) h += '<div class="xtr-pin small">' + spec.note + '</div>';
    return h + '</div></div>';
  };

  /* ================================================================================================
     COMPUTER — 1440 px. The film's Extras tab as a grid, the pointer on a card
     ================================================================================================ */
  function dSide(items, on, music) {
    var h = '<aside class="xt-dside"><div class="brand"><i></i>Ravilo</div>';
    if (music) h += '<div class="xt-dmode"><span>Films &amp; series</span><span class="on">Music</span></div>';
    items.forEach(function (it) { h += '<div class="it' + (it[0] === on ? ' on' : '') + '">' + I[it[1]] + it[0] + '</div>'; });
    return h + '</aside>';
  }
  K.dSide = dSide;
  var FILM_NAV = [['Home', 'home'], ['Movies', 'film'], ['Series', 'tv'], ['My List', 'bookmark'], ['Search', 'search']];
  var MUSIC_NAV = [['Home', 'home'], ['Library', 'library'], ['Search', 'search'], ['Audiobooks', 'books']];
  K.MUSIC_NAV = MUSIC_NAV;

  function dCard(e, hover) {
    return '<div class="xt-dcard' + (hover ? ' hover' : '') + '" role="button" aria-label="' + esc(a11y(e)) + '"><div class="art' + (e.pic ? '' : ' none') + '" style="' + art(e.pic) + '">' + picMarks(e)
      + '<span class="xt-dplay">' + I.play + '</span></div><div class="t">' + esc(e.name) + '</div><div class="s">' + kindMeta(e) + '</div>'
      + (hover ? '<span class="xtr-cursor">' + I.cursor + '</span>' : '') + '</div>';
  }
  K.dCard = dCard;

  K.desk = function (spec) {
    var title = spec.title;
    var h = '<div class="xtr-frame xt-desk" id="' + spec.id + '">' + dSide(FILM_NAV, 'Movies') + '<main class="xt-dmain">'
      + '<div class="xt-dback" style="' + art([212, 240]) + '"></div>'
      + '<div class="xt-dhero"><div class="xt-dlogo"><i>' + esc(title.logo[0]) + '</i> <b>' + esc(title.logo[1]) + '</b></div><div class="xt-dmeta">' + title.year + ' · ' + X.hm(title.dur) + '</div>'
      + '<div class="xt-dbtns"><span class="b pri">' + I.play + 'Play</span><span class="b">' + I.plus + 'My List</span><span class="b">' + I.trailer + 'Trailer</span><span class="b">' + I.more + 'More</span></div></div>'
      + '<div class="xt-dtabs">' + title.tabs.map(function (k) { return '<span class="' + (k === 'extras' ? 'sel' : '') + '">' + esc(tabLabel(k)) + '</span>'; }).join('') + '</div>'
      + '<div class="xt-dgrid">';
    title.groups[0].items.forEach(function (e) { h += dCard(e, spec.hover === e.id); });
    return h + '</div></main></div>';
  };

  window.XTKit = K;
}());
