/* ================================================================================================
   cx-kit.js — the round's builders: a title page's Collection tab on the TV, the Samsung app, the
   phone and the computer. Every frame is a string of HTML built from xt-data.js + cx-data.js.

   PREFIXES
     cxr-*   canvas furniture (captions, the marks sheet's labels). Promotes to nothing.
     cx-*    the proposal. `design/ravilo/` is reference only, so these rules are the specification
             the Compose and the Samsung CSS are built from, not CSS that ships.
     xt-*    the Extras round's classes (xt-round.css, copied unchanged): the TV page's chrome, the
             phone's hero and tab row, the computer's sidebar. Reused, not restated.

   THE TILE is the shipped More Like This tile (tabs spec FR-24, TitleGrid.kt, Tile.kt):
     TV      278 px wide, 10 px padding, 12 px apart, six across in 1728 px; a 258 × 387 poster, the
             title at 26 px textSecondary Medium with an ellipsis; rows 20 px apart.
     focus   a picture (one-focus-look FR-7): the poster grows 1.10 from its edge nearest the gutter
             and takes one 3 dp (6 px) line in focusRing flush inside its edge; the title rests.
     marks   the watched ✓ (badgeWatched, a 24 dp disc, top end) and a watched poster resting dimmed
             by black at 38 % (R142) and full in focus; the progress bar 4 dp flush along the foot,
             the accent on the accent at 20 %.
   ================================================================================================ */
(function () {
  'use strict';
  var X = window.XT, XK = window.XTKit, I = XK.I, esc = XK.esc, G = X.G, K = {};
  I.hand = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 11.2V4.6a1.6 1.6 0 0 1 3.2 0v5.2l.1-1.3a1.6 1.6 0 0 1 3.2.2v1.4a1.6 1.6 0 0 1 3.1.4v1a1.6 1.6 0 0 1 3 .7v4.3c0 3.4-2.6 6.2-6 6.2h-1.6c-2 0-3.5-.8-4.7-2.4L4.6 15a1.7 1.7 0 0 1 2.5-2.2z" fill="#fff" stroke="#0a0c13" stroke-width="1.3" stroke-linejoin="round"/></svg>';
  I.caret = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6.5 9.5 12 15l5.5-5.5"/></svg>';

  /* ---- a stand-in poster: a sky, a horizon, a sea and one lamp. Generated, never a real poster --- */
  function poster(pic) {
    var a = pic[0], b = pic[1], lx = pic[2], ly = pic[3];
    return 'background:'
      + 'radial-gradient(circle at ' + lx + '% ' + ly + '%, rgba(255,236,186,1) 0, rgba(255,226,160,.95) 1.6%, rgba(255,196,110,.38) 3%, rgba(255,196,110,0) 13%),'
      + 'linear-gradient(180deg, rgba(0,0,0,0) 55%, rgba(255,214,150,.22) 56%, rgba(0,0,0,0) 61%),'
      + 'linear-gradient(180deg, hsl(' + a + ',42%,64%) 0%, hsl(' + a + ',38%,40%) 55.5%, hsl(' + b + ',44%,26%) 55.5%, hsl(' + b + ',50%,9%) 100%);';
  }
  K.poster = poster;

  function tvVars(skin) {
    var c = X.THEMES[skin];
    function rgb(h) { var n = parseInt(h.slice(1), 16); return (n >> 16 & 255) + ',' + (n >> 8 & 255) + ',' + (n & 255); }
    var pr = X.PROGRESS[skin];
    return '--bg:' + c.bg + ';--bg-rgb:' + rgb(c.bg) + ';--sv:' + c.sv + ';--card:' + c.card + ';--acc:' + c.accent + ';--acc-dim:' + c.accentDim
      + ';--on-acc-dim:' + c.onAccentDim + ';--ink:' + c.text + ';--ink-rgb:' + rgb(c.text) + ';--soft:' + c.soft + ';--dim:' + c.dim + ';--ring:' + c.ring
      + ';--pfill:' + pr[0] + ';--ptrack:' + pr[1] + ';--rad:' + X.RADIUS[skin] + 'px;';
  }
  K.tvVars = tvVars;

  /* ---- words ------------------------------------------------------------------------------------ */
  function collWord(colls, lang) { return X.t(colls.length > 1 ? 'detail.collections' : 'detail.collection', null, lang); }
  function tabLabel(k, page, colls, lang) {
    if (k === 'coll') return esc(collWord(colls, lang));
    if (k === 'episodes') return page.seasons > 1 ? esc(X.t('detail.season_n', { n: 2 }, lang)) + '<span class="cx-caret">' + I.caret + '</span>' : esc(X.t('detail.episodes', null, lang));
    if (k === 'extras') return esc(X.t('xt.tab', null, lang));
    if (k === 'details') return esc(X.t('detail.details', null, lang));
    if (k === 'cast') return esc(X.t('detail.cast', null, lang));
    return esc(X.t('section.related', null, lang));
  }
  /* FR-4: A, directly after Details (the lean) · B, just before More Like This */
  function tabsFor(page, colls, order) {
    var t = page.kind === 'series' ? ['episodes', 'details'] : ['details'];
    var rest = order === 'b' ? ['extras', 'cast', 'coll', 'related'] : ['coll', 'extras', 'cast', 'related'];
    return t.concat(rest.filter(function (k) { return k !== 'coll' || colls.length; }));
  }
  K.tabsFor = tabsFor;
  function a11y(m, page, lang, marked) {
    var s = m.name;
    if (marked) s += ', ' + X.t('detail.collection_this_title', null, lang);
    if (m.p) s += ', ' + X.t('xt.card_a11y_started', { pct: Math.round(m.p * 100) }, lang);
    if (m.w) s += ', ' + X.t('action.watched', null, lang);
    return s;
  }
  function headHtml(c, items, spec, cls) {
    var n = items.length, lang = spec.lang;
    var h = '<div class="' + cls + '" role="heading" aria-level="3"' + (spec.q3 === 'b' ? ' aria-label="' + esc(X.t('detail.collection_count_a11y', { name: c.name, n: n }, lang)) + '"' : '') + '>' + esc(c.name);
    if (spec.q3 === 'b') h += '<span class="cx-count"><span class="cx-dot" aria-hidden="true"> · </span>' + esc(X.t('detail.collection_count', { n: n }, lang)) + '</span>';
    return h + '</div>';
  }
  /* which members are drawn: Q2 A keeps the opened title in its place, Q2 B leaves it out */
  function drawn(c, page, spec) { return spec.q2 === 'b' ? c.items.filter(function (m) { return m.id !== page.id; }) : c.items; }

  /* the marks on a poster, and the opened title's mark (Q2; `mark` picks the sheet's variants) */
  function marks(m, focused, mark, plateWord) {
    var h = '';
    if (m.w && !focused) h += '<i class="cx-dimw"></i>';
    if (mark === 'dim' && !focused) h += '<i class="cx-dimw"></i>';
    if (mark === 'outline') h += '<i class="cx-outl"></i>';
    if (mark === 'plate') h += '<span class="cx-plate">' + esc(plateWord) + '</span>';
    if (m.p && !m.w) h += '<span class="cx-bar"><i style="width:' + Math.round(m.p * 100) + '%"></i></span>';
    if (m.w) h += '<span class="cx-wck">' + I.check + '</span>';
    return h;
  }

  /* ================================================================================================
     TV — the 1920 stage
     ================================================================================================ */
  function tvTile(m, x, y, o) {
    var word = X.t('detail.collection_this_title', null, o.lang);
    return '<div class="cx-tile f' + (o.focused ? ' focused' : '') + (o.edge ? ' ' + o.edge : '') + '"' + (o.abs ? ' style="left:' + x + 'px;top:' + y + 'px"' : '')
      + ' role="link" aria-label="' + esc(a11y(m, null, o.lang, o.mark)) + '">'
      + '<div class="pp" style="' + poster(m.pic) + '">' + marks(m, o.focused, o.mark, word) + '</div>'
      + '<div class="pt">' + esc(m.name) + '</div>'
      + (o.mark === 'word' ? '<div class="pm">' + esc(word) + '</div>' : '') + '</div>';
  }
  K.tvTile = tvTile;

  /* the tab's content, laid out from the top of the tab window; returns the html and the scroll */
  function tvColls(page, colls, spec) {
    var y = G.top, h = '', fi = null;
    colls.forEach(function (c, ci) {
      var items = drawn(c, page, spec), headY = y;
      h += headHtml(c, items, spec, 'xt-thead cx-thead" style="top:' + y + 'px');
      y += G.head;
      for (var r = 0; r * G.cols < items.length; r++) {
        var row = items.slice(r * G.cols, r * G.cols + G.cols);
        var hasMark = spec.q2 !== 'b' && row.some(function (m) { return m.id === page.id; });
        var rowH = G.pad + G.ph + G.cap + (spec.lines2 ? 34 : 0) + (hasMark ? G.mark : 0) + G.pad;
        row.forEach(function (m, col) {
          var key = 't:' + ci + ':' + m.id, f = spec.focus === key;
          if (f) fi = { sec: ci, row: r, top: y, bottom: y + rowH, headY: headY };
          h += tvTile(m, 96 + col * (G.tile + G.gap), y, { abs: true, focused: f, lang: spec.lang, edge: col === 0 ? 'edge-l' : col === G.cols - 1 ? 'edge-r' : '',
            mark: spec.q2 !== 'b' && m.id === page.id ? (spec.mark || 'word') : null });
        });
        y += rowH + G.rowGap;
      }
      y += 16;
    });
    /* the window (FR-24 + DEB-11501 FR-7): a section's heading travels with it — entering a later
       section scrolls its heading to the window's top; inside a section, only as far as the row needs */
    var s = 0;
    if (spec.scroll != null) s = spec.scroll;
    else if (fi) {
      if (fi.sec > 0) s = fi.headY - G.top;
      s = Math.max(s, fi.bottom + G.foot - G.win);
    }
    return { html: h, scroll: s };
  }

  /* the Samsung app: each row its own box of inline-blocks with margins (tabs spec FR-14), in flow */
  function samColls(page, colls, spec) {
    var h = '';
    colls.forEach(function (c, ci) {
      var items = drawn(c, page, spec);
      h += headHtml(c, items, spec, 'cx-shead');
      for (var r = 0; r * G.cols < items.length; r++) {
        h += '<div class="cx-srow">';
        items.slice(r * G.cols, r * G.cols + G.cols).forEach(function (m, col) {
          var f = spec.focus === 't:' + ci + ':' + m.id;
          h += tvTile(m, 0, 0, { focused: f, lang: spec.lang, edge: col === 0 ? 'edge-l grid-first' : col === G.cols - 1 ? 'edge-r grid-last' : '',
            mark: spec.q2 !== 'b' && m.id === page.id ? 'word' : null });
        });
        h += '</div>';
      }
    });
    return h;
  }

  function tvLogo(page, size, twoLines) {
    return '<div class="xt-logo cx-logo' + (twoLines ? ' two' : '') + '" style="font-size:' + size + 'px" role="img" aria-label="' + esc(page.name) + '"><i>' + esc(page.logo[0]) + '</i><b>' + esc(page.logo[1]) + '</b></div>';
  }
  function meta(page, lang) {
    return page.year + '<span class="xt-sep" aria-hidden="true"> · </span>' + (page.kind === 'series' ? page.seasons + ' seasons' : X.hm(page.dur));
  }

  K.tv = function (spec) {
    var page = spec.page, colls = spec.colls || [], lang = spec.lang || 'en', skin = spec.skin || 'aurora', folded = spec.state !== 'open';
    spec.lang = lang;
    var tabs = tabsFor(page, colls, spec.order);
    var h = '<div class="xtr-frame xt-tv cx-tv' + (folded ? ' folded' : ' open') + (spec.sam ? ' cx-sam' : '') + (spec.lines2 ? ' cx-two' : '') + '" id="' + spec.id + '" data-skin="' + skin + '" style="' + tvVars(skin) + '">';
    h += '<div class="xt-tback"></div><div class="xt-tscrim"></div>';
    if (!folded) {
      h += '<div class="xt-tbar"><span class="brand"><i></i>Ravilo</span><span class="nav' + (page.kind === 'film' ? ' sel' : '') + '">Movies</span><span class="nav' + (page.kind === 'series' ? ' sel' : '') + '">Series</span><span class="nav">Home</span><span class="nav">My List</span>'
        + '<span class="sp"></span><span class="ib">' + I.search + '</span><span class="clock">21:14</span><span class="av">E</span></div>';
      h += '<div class="xt-thero cx-thero">' + tvLogo(page, 84, true) + '<div class="xt-tmeta">' + meta(page, lang) + '</div>'
        + '<div class="xt-tbtns"><div class="xt-tbtn pri f edge-l' + (spec.focus === 'play' ? ' focused' : '') + '">' + I.play + esc(X.t('action.play', null, lang)) + '</div>'
        + '<div class="xt-tbtn sec f">' + I.plus + 'My List</div><div class="xt-tbtn sec f">' + I.more + 'More</div></div></div>';
    } else {
      h += '<div class="xt-tband">' + tvLogo(page, 44) + '<div class="xt-tmeta">' + meta(page, lang) + '</div></div>';
    }
    h += '<div class="xt-ttabrow"><div class="xt-ttabs" role="tablist">';
    tabs.forEach(function (k) {
      var sel = spec.open === k, foc = spec.focus === 'tab:' + k;
      h += '<div class="xt-ttab f' + (sel ? ' sel' : '') + (foc ? ' focused' : '') + (k === 'coll' && spec.markTab ? ' cx-new' : '') + '" role="tab" aria-selected="' + sel + '">' + tabLabel(k, page, colls, lang) + '<i class="bar-mark"></i></div>';
    });
    h += '</div></div>';
    if (spec.open === 'coll') {
      if (spec.sam) h += '<div class="xt-twin"><div class="cx-swin">' + samColls(page, colls, spec) + '</div></div>';
      else { var g = tvColls(page, colls, spec); h += '<div class="xt-twin"><div class="xt-twin-in" style="transform:translateY(' + (-g.scroll) + 'px)">' + g.html + '</div></div>'; }
    } else {
      h += '<div class="xt-twin"><div class="xt-twin-in"><div class="xt-blocks" style="top:40px"><i style="width:980px"></i><i style="width:860px"></i><i style="width:420px"></i>'
        + '<span class="xtr-tag">' + esc(spec.openTag || 'Details — unchanged, not this round') + '</span></div></div></div>';
    }
    if (spec.note) h += '<div class="xtr-pin">' + spec.note + '</div>';
    return h + '</div>';
  };

  /* ---- Q2's marks sheet: the opened title marked four ways, beside its focused neighbour --------- */
  K.marksSheet = function (id, skin) {
    var T = X.T, page = X.PAGES.under, OPTS = [
      ['word', 'A1 · a word under the title (recommended)', 'Says what it is. Nothing on the poster changes, so it cannot meet NEW, the ✓ or the bar. Costs one line under one tile.'],
      ['plate', 'A2 · a plate on the poster', 'Reads, but the top corners are taken: NEW and the episode badge sit top-left, the ✓ top-right (R249). A fourth badge on a shared corner.'],
      ['dim', 'A3 · the poster dimmed', 'Reads as watched: the shipped tile already dims a watched poster (R142), as Harbour Lights is dimmed beside it.'],
      ['outline', 'A4 · an outline', 'Reads as focus: two outlined posters side by side, and a D-pad user sees two targets.']
    ];
    var h = '<div class="xtr-frame xt-tv cx-sheet" id="' + id + '" data-skin="' + skin + '" style="' + tvVars(skin) + '"><div class="cxr-sh-h">The opened title in its own collection — four ways to mark it, each beside Harbour Lights (watched) and Landfall (focused)</div>';
    OPTS.forEach(function (o) {
      h += '<div class="cxr-sh-g"><div class="cxr-sh-t">' + esc(o[1]) + '</div><div class="cxr-sh-s">' + esc(o[2]) + '</div><div class="cxr-sh-row">';
      [T.hl, T.under, T.land].forEach(function (m, i) {
        h += tvTile(m, 0, 0, { focused: i === 2, mark: m.id === page.id ? o[0] : null, lang: 'en' });
      });
      h += '</div></div>';
    });
    return h + '</div>';
  };

  /* ================================================================================================
     PHONE — 412 dp
     ================================================================================================ */
  function pTile(m, o) {
    var word = X.t('detail.collection_this_title', null, o.lang);
    return '<div class="cx-pp' + (o.last ? ' last' : '') + '" role="link" aria-label="' + esc(a11y(m, null, o.lang, o.mark)) + '">'
      + '<div class="pp" style="' + poster(m.pic) + '">' + marks(m, false, o.mark, word) + '</div>'
      + '<div class="pt">' + esc(m.name) + '</div>' + (o.mark === 'word' ? '<div class="pm">' + esc(word) + '</div>' : '') + '</div>';
  }
  function pTabs(page, colls, spec) {
    var h = '<div class="xt-ptabs cx-ptabs" role="tablist">';
    tabsFor(page, colls, spec.order).forEach(function (k) {
      if (k === 'episodes') { h += '<div class="xt-ptab" role="tab">' + esc(X.t('detail.episodes', null, spec.lang)) + '</div>'; return; }
      h += '<div class="xt-ptab' + (k === 'coll' ? ' sel' : '') + '" role="tab">' + tabLabel(k, page, colls, spec.lang) + '</div>';
    });
    return h + '</div>';
  }
  K.phone = function (spec) {
    var page = spec.page, colls = spec.colls, lang = spec.lang = spec.lang || 'en';
    var h = '<div class="xtr-frame xt-phone cx-phone' + (spec.lines2 ? ' cx-two' : '') + '" id="' + spec.id + '"' + (spec.anchor ? ' data-anchor="1"' : '') + '>' + XK.status() + '<div class="xt-pscroll"><div class="cx-pcol">';
    h += '<div class="xt-phero"><div class="bk" style="' + poster(page.id === 'under' ? X.T.under.pic : X.T.salt.pic) + '"></div><div class="lock"><i></i>Ravilo</div>'
      + '<div class="xt-plogo"><i>' + esc(page.logo[0]) + '</i> <b>' + esc(page.logo[1]) + '</b></div>'
      + '<div class="xt-pmeta">' + meta(page, lang) + '</div>'
      + '<div class="xt-pbtns"><div class="pri">' + I.play + esc(X.t('action.play', null, lang)) + '</div><div class="sq" aria-label="My List">' + I.plus + '</div><div class="sq" aria-label="More">' + I.more + '</div></div></div>';
    h += pTabs(page, colls, spec) + '<div class="cx-pbody">';
    colls.forEach(function (c, ci) {
      var items = drawn(c, page, spec);
      h += headHtml(c, items, spec, 'cx-phead' + (ci === 1 ? ' anchor' : ''));
      h += '<div class="cx-pgrid">';
      items.forEach(function (m, i) { h += pTile(m, { lang: lang, last: i % 3 === 2, mark: spec.q2 !== 'b' && m.id === page.id ? 'word' : null }); });
      h += '</div>';
    });
    h += '</div></div>';
    if (spec.anchor) h += '<div class="cx-pstuck">' + pTabs(page, colls, spec) + '</div>';
    if (spec.note) h += '<div class="xtr-pin small">' + spec.note + '</div>';
    return h + '</div></div>';
  };

  /* ================================================================================================
     COMPUTER — 1440 px (Ravilo Web and the desktop)
     ================================================================================================ */
  K.desk = function (spec) {
    var page = spec.page, colls = spec.colls, lang = spec.lang = 'en';
    var h = '<div class="xtr-frame xt-desk cx-desk" id="' + spec.id + '">' + XK.dSide([['Home', 'home'], ['Movies', 'film'], ['Series', 'tv'], ['My List', 'bookmark'], ['Search', 'search']], 'Movies')
      + '<main class="xt-dmain"><div class="xt-dback" style="' + poster(X.T.under.pic) + '"></div>'
      + '<div class="xt-dhero"><div class="xt-dlogo"><i>' + esc(page.logo[0]) + '</i> <b>' + esc(page.logo[1]) + '</b></div><div class="xt-dmeta">' + meta(page, lang) + '</div>'
      + '<div class="xt-dbtns"><span class="b pri">' + I.play + 'Play</span><span class="b">' + I.plus + 'My List</span><span class="b">' + I.more + 'More</span></div></div>'
      + '<div class="xt-dtabs">' + tabsFor(page, colls, spec.order).map(function (k) { return '<span class="' + (k === 'coll' ? 'sel' : '') + '">' + tabLabel(k, page, colls, lang) + '</span>'; }).join('') + '</div>';
    colls.forEach(function (c) {
      var items = drawn(c, page, spec);
      h += '<div class="cx-dsec">' + headHtml(c, items, spec, 'cx-dhead') + '<div class="cx-dgrid">';
      items.forEach(function (m) {
        var mk = spec.q2 !== 'b' && m.id === page.id, word = X.t('detail.collection_this_title', null, lang);
        h += '<div class="cx-dp" role="link" aria-label="' + esc(a11y(m, null, lang, mk)) + '"><div class="pp" style="' + poster(m.pic) + '">' + marks(m, false, mk ? 'word' : null, word) + '</div>'
          + '<div class="pt">' + esc(m.name) + '</div>' + (mk ? '<div class="pm">' + esc(word) + '</div>' : '')
          + (spec.hover === m.id ? '<span class="cxr-hand">' + I.hand + '</span>' : '') + '</div>';
      });
      h += '</div></div>';
    });
    return h + '</main></div>';
  };

  window.CXKit = K;
}());
