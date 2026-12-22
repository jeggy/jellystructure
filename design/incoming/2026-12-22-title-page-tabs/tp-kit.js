/* ================================================================================================
   tp-kit.js — builds every TV frame and the computer frame from tp-data.js. No literal title,
   count or sentence: every one is read from window.TP.

   K.FRAMES            every frame, in order; `id` is the PNG's name (render-design.sh --all, with
                       --prefix title-page-tabs-)
   K.frame(spec)       one 1920×1080 TV screen (or, with desk:true, the computer's 1440×900 window
                       drawn at 2 px per dp, 2880×1800)
       t       TP.SERIES | CUT | FINISHED | ONE | FOURTEEN | NEWEST | FILM | SPARSE | BARE
       view    'hero' (the page as it opens: focus on a button) | 'fold' (focus on a tab or below)
       tab     the open tab: 'eps' | 'related' | 'cast' | 'details' (default: the first drawn)
       focus   'primary' | 'another' | 'list' | 'trailer' | 'more' | 'tab-<k>' | 'drop' | 'shuffle'
               | 'drop-<n>' | 'e<n>' | 'tog-<n>' | 'genre-<i>' | 'cast-<i>' | 'rel-<i>' | 'more-<i>'
       panel   'more' | 'drop' | null
       shift   how many cards the row has scrolled by (default: the focused card in the second slot)
       surprise, skin, floor, desk

   Everything that can take focus carries `.fx`; `.focused` on it is the whole of focus, and the one
   treatment is tp-round.css § FOCUS. The kit never draws an edge of its own.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP, K = {}, T = S.t;
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }

  /* ---- icons: 24-box, round stroke ------------------------------------------------------------- */
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var sf = ' viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"';
  var I = {
    play:    '<svg' + sf + '><path d="M7 4.5v15l12.5-7.5z"/></svg>',
    plus:    '<svg' + st + '><path d="M12 5v14M5 12h14"/></svg>',
    check:   '<svg' + st + ' stroke-width="2.6"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>',
    ring:    '<svg' + st + '><circle cx="12" cy="12" r="8"/></svg>',
    trailer: '<svg' + st + '><rect x="3" y="5" width="18" height="14" rx="3"/><path d="M10 9.2v5.6l4.6-2.8z" fill="currentColor"/></svg>',
    more:    '<svg' + sf + '><circle cx="5" cy="12" r="2.1"/><circle cx="12" cy="12" r="2.1"/><circle cx="19" cy="12" r="2.1"/></svg>',
    dice:    '<svg' + st + '><rect x="4" y="4" width="16" height="16" rx="4"/><circle cx="9" cy="9" r="1.2" fill="currentColor"/><circle cx="15" cy="15" r="1.2" fill="currentColor"/><circle cx="15" cy="9" r="1.2" fill="currentColor"/><circle cx="9" cy="15" r="1.2" fill="currentColor"/></svg>',
    shuffle: '<svg' + st + '><path d="M4 7h3.5c5 0 5 10 10 10H20M4 17h3.5c1.8 0 2.9-1.3 3.8-3M14.7 10c.9-1.7 2-3 3.8-3H20M17.5 4.5 20 7l-2.5 2.5M17.5 14.5 20 17l-2.5 2.5"/></svg>',
    chevD:   '<svg' + st + '><path d="M6 9.5l6 6 6-6"/></svg>',
    search:  '<svg' + st + '><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/></svg>',
    restart: '<svg' + st + '><path d="M4.5 12a7.5 7.5 0 1 0 2.2-5.3"/><path d="M4.5 4.5v4h4"/></svg>',
    eye:     '<svg' + st + '><path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="2.8"/></svg>',
    hide:    '<svg' + st + '><path d="M4 4l16 16"/><path d="M9.9 5.8A9.7 9.7 0 0 1 12 5.5c6 0 9.5 6.5 9.5 6.5a16 16 0 0 1-2.9 3.6M6.3 7.6A15.6 15.6 0 0 0 2.5 12S6 18.5 12 18.5a9.3 9.3 0 0 0 4.2-1"/></svg>',
    /* DEB-2916 FR-12: a sort-descending glyph, never an arrow onto a line (that reads as download) */
    sortDesc:'<svg' + st + '><path d="M4 6h16M4 12h11M4 18h6"/></svg>',
    cursor:  '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 2.5v17.2l4.3-4.1 2.9 6.6 3-1.3-2.9-6.5h6z" fill="#fff" stroke="#0a0c13" stroke-width="1.4" stroke-linejoin="round"/></svg>'
  };
  K.I = I;

  /* ---- colour: the skin's accent, and the ink it takes (house rule: ink per fill) --------------- */
  var ACC = { aurora: '#7b6ef0', midnight: '#19d6c6', noir: '#f5b542' };
  var BGR = { aurora: '10,12,19', midnight: '4,16,26', noir: '8,8,7' };
  function rgb(hex) { var n = parseInt(hex.slice(1), 16); return [n >> 16 & 255, n >> 8 & 255, n & 255]; }
  function lin(c) { c /= 255; return c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4); }
  function lum(c) { return .2126 * lin(c[0]) + .7152 * lin(c[1]) + .0722 * lin(c[2]); }
  K.ratio = function (a, b) { var x = lum(rgb(a)) + .05, y = lum(rgb(b)) + .05; return x > y ? x / y : y / x; };
  K.inkFor = function (hex) { return K.ratio(hex, '#ffffff') >= K.ratio(hex, '#0a0c13') ? '#ffffff' : '#0a0c13'; };
  /* the Samsung floor frames carry no custom property at all: their CSS (tp-floor.css) has the
     aurora values written out, so the kit passes nothing in */
  function vars(spec) {
    if (spec.floor) return '';
    var skin = spec.skin || 'aurora', ac = ACC[skin];
    return ' style="--ac:' + ac + ';--ac-rgb:' + rgb(ac).join(',') + ';--ac-ink:' + K.inkFor(ac) + ';--bg-rgb:' + BGR[skin] + ';"';
  }

  /* ---- small pieces ----------------------------------------------------------------------------- */
  function f(spec, name) { return spec.focus === name ? ' focused' : ''; }
  function flag(cc) { return '<span class="fi fi-' + cc + ' tp-flag" aria-hidden="true"></span>'; }
  function isSeries(t) { return t.kind === 'series'; }
  function dot() { return '<span class="sep" aria-hidden="true">·</span>'; }

  function logo(t, c) {
    if (!t.logo) return '<h1 class="tp-name' + (c ? ' ' + c : '') + '">' + esc(t.name) + '</h1>';
    return '<h1 class="tp-logo ' + t.logo.kind + (c ? ' ' + c : '') + '" role="img" aria-label="' + esc(t.name) + '"><i>' + esc(t.logo.parts[0]) + '</i><b>' + esc(t.logo.parts[1]) + '</b></h1>';
  }
  function runtime(t) { var h = Math.floor(t.dur / 60), m = t.dur % 60; return h ? T('hm', { h: h, m: m }) : T('min', { n: m }); }
  K.runtime = runtime;

  /* FR-2 — one meta line; each piece its own box, so it wraps by pieces (R307) */
  function meta(t) {
    var p = [];
    if (t.year) p.push('<span class="pc">' + t.year + '</span>');
    if (t.age) p.push('<span class="pc"><span class="tp-age">' + esc(t.age) + '</span></span>');
    if (t.imdb) p.push('<span class="pc"><span class="tp-imdb"><b>IMDb</b>' + esc(t.imdb.toFixed(1)) + '</span></span>');
    p.push('<span class="pc">' + esc(isSeries(t) ? T('n_seasons', { n: t.seasons.length }) : runtime(t)) + '</span>');
    if (t.quality) p.push('<span class="pc"><span class="tp-q">' + esc(t.quality) + '</span></span>');
    return '<div class="tp-meta">' + p.join(dot()) + '</div>';
  }
  K.meta = meta;

  /* ---- FR-4 — the buttons ----------------------------------------------------------------------- */
  function primaryLabel(t) {
    if (t.finished) return T('start_over') + ' · ' + S.code(1, 1);
    if (t.newestFirst) {
      var ne = t.seasons[t.resume.season - 1][t.resume.ep - 1];
      return T('play_newest') + ' · ' + S.when(ne);
    }
    if (isSeries(t)) {
      var r = t.resume;
      if (r.fresh) return T('play') + ' · ' + S.code(r.season, r.ep);
      return T('resume_ep', { resume: T('resume'), code: S.code(r.season, r.ep), n: r.left });
    }
    if (t.at) return T('resume_left', { resume: T('resume'), n: t.left });
    return T('play');
  }
  K.primaryLabel = primaryLabel;
  function progressOf(t) {
    if (t.finished || t.newestFirst) return null;
    if (isSeries(t)) return t.resume && !t.resume.fresh ? t.resume.pct : null;
    return t.at ? +(t.at / 60 / t.dur * 100).toFixed(1) : null;
  }
  K.progressOf = progressOf;
  /* More: a film always (its Mark Watched); a series only with a Continue Watching item */
  function moreItems(t) {
    var a = [];
    if (!isSeries(t)) a.push(['mark', I.eye, T('mark_watched')]);
    if (t.inCW) a.push(['cw', I.hide, T('cw_remove')]);
    return a;
  }
  K.moreItems = moreItems;
  function btn(spec, id, icon, label, c) {
    return '<div class="tp-btn ' + (c || 'ghost') + ' fx' + f(spec, id) + '" role="button" data-k="' + id + '">' + icon + '<span>' + esc(label) + '</span></div>';
  }
  function actions(spec, t) {
    var p = progressOf(t), icon = t.finished ? I.restart : I.play;
    var h = '<div class="tp-acts"><div class="tp-btn pri fx' + f(spec, 'primary') + '" role="button" data-k="primary">' + icon + '<span>' + esc(primaryLabel(t)) + '</span>'
      + (p != null ? '<span class="pg" aria-hidden="true"><span class="pgt"></span><i style="width:' + p + '%"></i></span>' : '') + '</div>';
    if (spec.surprise) h += btn(spec, 'another', I.dice, T('another'));
    h += btn(spec, 'list', t.inList ? I.check : I.plus, T(t.inList ? 'in_list' : 'my_list'));
    if (t.trailer) h += btn(spec, 'trailer', I.trailer, T('trailer'));
    if (moreItems(t).length) h += '<div class="tp-more-wrap">' + btn(spec, 'more', I.more, T('more')) + (spec.panel === 'more' ? morePanel(spec, t) : '') + '</div>';
    return h + '</div>';
  }
  /* Continue Watching FR-6's TV panel: anchored to the row's upper edge, its right edge on More's */
  function morePanel(spec, t) {
    var h = '<div class="tp-panel tp-morep" role="menu">';
    moreItems(t).forEach(function (it, i) { h += '<div class="tp-mrow fx' + f(spec, 'more-' + i) + '" role="menuitem">' + it[1] + '<span>' + esc(it[2]) + '</span></div>'; });
    return h + '</div>';
  }

  /* ---- FR-3 — the status line ------------------------------------------------------------------- */
  function nextLine(t) { var n = t.next; return T('next_ep') + ' · ' + S.code(n.season, n.ep) + ' · ' + n.title + ' · ' + S.dayMonth(n.date); }
  K.nextLine = nextLine;
  function newestState(t) {
    var eps = t.seasons[t.seasons.length - 1], ne = eps[eps.length - 1], older = false;
    t.seasons.forEach(function (x) { x.forEach(function (e) { if (e !== ne && e.pct >= 100) older = true; }); });
    if (ne.pct >= 100) return 'caught';
    return older ? 'new' : null;
  }
  K.newestState = newestState;
  function status(t) {
    if (t.finished) {
      return '<div class="tp-status"><span class="done"><span class="ck" aria-hidden="true">' + I.check + '</span>' + esc(T('all_watched', { n: t.total })) + '</span>'
        + (t.next ? '<span class="nx"><span class="dotm" aria-hidden="true"></span>' + esc(nextLine(t)) + '</span>' : '') + '</div>';
    }
    if (t.newestFirst) {
      var st8 = newestState(t);
      return '<div class="tp-status"><span class="tp-spill" aria-label="' + esc(T('newest_a11y')) + '">' + I.sortDesc + '<span>' + esc(T('newest_first')) + '</span></span>'
        + (st8 === 'new' ? '<span class="tp-spill acc"><span>' + esc(T('new_episode')) + '</span></span>' : '') + '</div>';
    }
    return '';
  }
  function kicker(spec) { return spec.surprise ? '<div class="tp-kick">' + esc(T('surprise')) + '</div>' : ''; }

  /* ---- the top bar: drawn as shipped, not this round's; not drawn while folded (FR-11) ---------- */
  function topbar(spec) {
    var cur = isSeries(spec.t) ? 'nav_series' : 'nav_movies';
    var h = '<div class="tp-top"><div class="brand"><img class="mark" src="../../ravilo/assets/brand/ravilo-mark.svg" alt=""><span class="wm">Ravilo</span></div><div class="nav">';
    ['nav_home', 'nav_movies', 'nav_series', 'my_list'].forEach(function (k) { h += '<span class="ni' + (k === cur ? ' cur' : '') + '">' + esc(T(k)) + '</span>'; });
    return h + '</div><div class="r"><span class="si" aria-label="' + esc(T('nav_search')) + '">' + I.search + '</span>' + (spec.desk ? '' : '<span class="clk">' + S.CLOCK + '</span>') + '<span class="av">' + esc(S.VIEWER.charAt(0)) + '</span></div></div>';
  }

  /* ================================================================================================
     EPISODES (FR-7, FR-8) — today's card and today's toggle under it
     ================================================================================================ */
  function shownSeason(t) {
    if (t.shown) return t.shown;
    if (t.finished) return 1;
    return t.resume ? t.resume.season : 1;
  }
  K.shownSeason = shownSeason;
  function seasonWatched(t, s) {
    var eps = t.seasons[s - 1], w = 0; eps.forEach(function (e) { if (e.pct >= 100) w++; });
    return T('season_watched', { w: w, n: eps.length });
  }
  K.seasonWatched = seasonWatched;
  function hasShuffle(t) { return !t.newestFirst && t.total >= 9; }
  K.hasShuffle = hasShuffle;
  function stillBg(t, s, e) {
    var base = { series: 214, kids: 196, sea: 200 }[t.pic] || 210;
    var k = (s * 7 + e.n * 3) % 9, h = base + k * 3, l1 = 24 + k * 2.2, l2 = 10 + (k % 4) * 2;
    return 'linear-gradient(170deg, hsl(' + h + ' 38% ' + (l1 + 14) + '%) 0%, hsl(' + (h + 6) + ' 42% ' + l1 + '%) 46%, hsl(' + (h + 10) + ' 46% ' + l2 + '%) 100%)';
  }
  K.stillBg = stillBg;
  function isUpNext(t, s, e) { return !t.newestFirst && t.resume && t.resume.season === s && t.resume.ep === e.n; }
  function isNew(t, s, e) { return t.newestFirst && newestState(t) === 'new' && s === t.seasons.length && e.n === t.seasons[s - 1].length; }
  K.isUpNext = isUpNext; K.isNew = isNew;
  /* the card's main line: S02E03 · {title} (R350 FR-10); newest first: the title, its when under it */
  function cardTitle(t, s, e) { return t.newestFirst ? e.title : S.code(s, e.n) + ' · ' + e.title; }
  function cardSub(t, e) { return t.newestFirst ? S.when(e) : S.longDate(e.air); }
  K.cardTitle = cardTitle; K.cardSub = cardSub;
  function still(t, s, e) {
    var h = '<div class="st" style="background:' + stillBg(t, s, e) + '"><span class="pic-ep"></span>'
      + '<span class="num">' + e.n + '</span><span class="rt">' + esc(T('min', { n: e.mins })) + '</span>';
    if (isUpNext(t, s, e)) h += '<span class="rib">' + esc(T('up_next')) + '</span>';
    if (isNew(t, s, e)) h += '<span class="rib">' + esc(T('badge_new')) + '</span>';
    if (e.pct >= 100) h += '<span class="wk" role="img" aria-label="' + esc(T('watched')) + '">' + I.check + '</span>';
    if (e.pct > 0 && e.pct < 100) h += '<span class="pg"><i style="width:' + e.pct + '%"></i></span>';
    return h + '</div>';
  }
  function card(spec, t, s, e) {
    var w = e.pct >= 100;
    return '<div class="tp-col"><div class="tp-ep fx' + (w ? ' seen' : '') + f(spec, 'e' + e.n) + '" role="button">' + still(t, s, e)
      + '<div class="tx"><div class="et">' + esc(cardTitle(t, s, e)) + '</div><div class="em">' + esc(cardSub(t, e)) + '</div><div class="eo">' + esc(e.desc) + '</div></div></div>'
      + toggle(spec, e) + '</div>';
  }
  /* today's Watched toggle (R296), at this page's 26 px floor */
  function toggle(spec, e) {
    var w = e.pct >= 100;
    return '<div class="tp-tog fx' + (w ? ' on' : '') + f(spec, 'tog-' + e.n) + '" role="switch" aria-checked="' + w + '">'
      + (w ? I.check : I.ring) + '<span>' + esc(T(w ? 'watched' : 'mark_watched')) + '</span></div>';
  }
  /* the next episode that has not aired: a place, not a target */
  function comingCard(t) {
    var n = t.next;
    return '<div class="tp-col"><div class="tp-ep coming" role="note"><div class="st"><span class="cm">' + esc(T('coming', { date: S.dayMonth(n.date) })) + '</span></div>'
      + '<div class="tx"><div class="et">' + esc(S.code(n.season, n.ep) + ' · ' + n.title) + '</div></div></div></div>';
  }
  function railItems(t) {
    var s = shownSeason(t), eps = t.seasons[s - 1].slice(), out = [];
    if (t.newestFirst) eps.reverse();
    eps.forEach(function (e) { out.push({ e: e }); });
    var coming = !t.finished && t.next && s === t.seasons.length;
    /* newest first: the next episode leads the row, where the order says "next" (REPORT: a line
       where this frame and FR-7's "at the end" disagree) */
    if (coming) { if (t.newestFirst) out.unshift({ coming: true }); else out.push({ coming: true }); }
    return out;
  }
  K.railItems = railItems;
  function rail(spec, t) {
    var s = shownSeason(t), items = railItems(t), shift = spec.shift;
    if (shift == null) {
      shift = 0;
      var m = /^(?:e|tog-)(\d+)$/.exec(spec.focus || '');
      if (m) items.forEach(function (it, i) { if (it.e && it.e.n === +m[1]) shift = Math.max(0, i - 1); });
    }
    var h = '<div class="tp-railwin"><div class="tp-rail" style="transform:translateX(' + (-shift * 672) + 'px)">';
    /* the card at the gutter grows from its left edge (tp-round.css), so focus never leaves it */
    items.forEach(function (it, i) {
      var x = it.coming ? comingCard(t) : card(spec, t, s, it.e);
      h += i === shift ? x.replace('<div class="tp-col">', '<div class="tp-col lead">') : x;
    });
    return h + '</div></div>';
  }
  function seasonList(spec, t) {
    var s = shownSeason(t), n = t.seasons.length, h = '<div class="tp-panel tp-dropp' + (n > 8 ? ' long' : '') + '" role="listbox">';
    var rows = '';
    t.seasons.forEach(function (_, i) {
      var k = i + 1, on = k === s;
      rows += '<div class="tp-mrow fx' + (on ? ' sel' : '') + f(spec, 'drop-' + k) + '" role="option"' + (on ? ' aria-selected="true"' : '') + '><span>' + esc(T('season_n', { n: k }))
        + '</span>' + (t.newestFirst ? '' : '<span class="sub">' + esc(seasonWatched(t, k)) + '</span>') + '<span class="ckr" aria-hidden="true">' + (on ? I.check : '') + '</span></div>';
    });
    /* a long list scrolls inside itself, the focused row always on screen (FR-8) */
    if (n > 8) {
      var fk = +((spec.focus || '').split('-')[1] || s), off = Math.max(0, fk - 8) * 82;
      return h + '<div class="win"><div class="lst" style="transform:translateY(' + (-off) + 'px)">' + rows + '</div></div><div class="fade"></div></div>';
    }
    return h + rows + '</div>';
  }
  function seasonLine(spec, t) {
    var s = shownSeason(t), multi = t.seasons.length > 1, cnt = !t.newestFirst, sh = hasShuffle(t);
    if (!multi && !cnt && !sh) return '';                 /* a line with nothing in it is not drawn */
    var h = '<div class="tp-sline">';
    if (multi) {
      h += '<div class="tp-drop-wrap"><div class="tp-pill drop fx' + f(spec, 'drop') + '" role="button" aria-haspopup="listbox"><span>' + esc(T('season_n', { n: s })) + '</span>' + I.chevD + '</div>'
        + (spec.panel === 'drop' ? seasonList(spec, t) : '') + '</div>';
    }
    if (cnt) h += '<span class="tp-h2s' + (multi ? '' : ' first') + '">' + esc(seasonWatched(t, s)) + '</span>';
    h += '<span class="sp"></span>';
    if (sh) h += '<div class="tp-pill shuf fx' + f(spec, 'shuffle') + '" role="button">' + I.shuffle + '<span>' + esc(T('shuffle')) + '</span></div>';
    return h + '</div>';
  }

  /* ================================================================================================
     DETAILS (FR-9), CAST and MORE LIKE THIS (FR-10)
     ================================================================================================ */
  function langs(list) {
    return list.map(function (l) { return '<span class="lg">' + flag(l.cc) + '<span>' + esc(l.label) + '</span>' + (l.sdh ? '<span class="tp-q sm">' + esc(T('sdh')) + '</span>' : '') + '</span>'; }).join('');
  }
  function hasDetails(t) { return !!(t.genres.length || t.audio || t.subs || t.about.length || t.synCut); }
  function details(spec, t) {
    var l = '';
    if (t.synCut) l += '<div class="dr"><p class="tp-full">' + esc(t.synopsis) + '</p></div>';
    if (t.genres.length) {
      l += '<div class="dr"><div class="dl">' + esc(T('genres')) + '</div><div class="tp-chips">';
      t.genres.forEach(function (g, i) { l += '<div class="tp-chip fx' + f(spec, 'genre-' + i) + '" role="link">' + esc(g) + '</div>'; });
      l += '</div></div>';
    }
    if (t.audio) l += '<div class="dr"><div class="dl">' + esc(T('audio')) + '</div><div class="lgs">' + langs(S.AUDIO) + '</div></div>';
    if (t.subs) l += '<div class="dr"><div class="dl">' + esc(T('subtitles')) + '</div><div class="lgs">' + langs(S.SUBS) + '</div></div>';
    if (isSeries(t) && !t.finished && !t.newestFirst) l += '<div class="dr"><div class="cnt">' + esc(T('ep_watched', { watched: t.watched, total: t.total })) + '</div></div>';
    var r = '';
    if (t.about.length) {
      r = '<div class="tp-about"><h3 class="tp-h3">' + esc(T('about')) + '</h3><div class="gr">';
      t.about.forEach(function (a) { r += '<div class="ar"><span class="al">' + esc(T(a[0])) + '</span><span class="av">' + esc(S.val(a[1])) + '</span></div>'; });
      r += '</div></div>';
    }
    return '<section class="tp-details"><div class="cols">' + (l ? '<div class="l">' + l + '</div>' : '') + (r ? '<div class="r' + (l ? '' : ' solo') + '">' + r + '</div>' : '') + '</div></section>';
  }
  function castRow(spec, t) {
    var h = '<div class="tp-cast">';
    t.cast.forEach(function (p, i) {
      h += '<div class="tp-person fx' + f(spec, 'cast-' + i) + '" role="link"><span class="ph" style="background:' + S.grad(p.n) + '">' + esc(S.initials(p.n)) + '</span>'
        + '<span class="pn">' + esc(p.n) + '</span><span class="pr">' + esc(p.r) + '</span></div>';
    });
    return h + '</div>';
  }
  function related(spec) {
    var h = '<div class="tp-posters">';
    S.RELATED.forEach(function (n, i) {
      h += '<div class="tp-poster fx' + f(spec, 'rel-' + i) + '" role="link"><span class="pp" style="background:' + S.grad(n) + '"></span><span class="pt">' + esc(n) + '</span></div>';
    });
    return h + '</div>';
  }

  /* FR-5 — the tabs; a tab with nothing in it is not drawn */
  function tabList(t) {
    var a = [];
    if (isSeries(t)) a.push('eps');
    if (t.related !== false) a.push('related');
    if (t.cast.length) a.push('cast');
    if (hasDetails(t)) a.push('details');
    return a;
  }
  K.tabList = tabList;
  var TAB_WORD = { eps: 'episodes', related: 'related', cast: 'cast', details: 'details' };
  K.TAB_WORD = TAB_WORD;
  function tabs(spec, t) {
    var list = tabList(t), cur = spec.tab || list[0], h = '<div class="tp-tabs" role="tablist">';
    list.forEach(function (k) {
      h += '<div class="tp-tab fx' + (k === cur ? ' cur' : '') + f(spec, 'tab-' + k) + '" role="tab"' + (k === cur ? ' aria-selected="true"' : '') + '>' + esc(T(TAB_WORD[k])) + '</div>';
    });
    return h + '</div>';
  }
  function tabBody(spec, t) {
    var cur = spec.tab || tabList(t)[0];
    if (cur === 'eps') return seasonLine(spec, t) + rail(spec, t);
    if (cur === 'details') return details(spec, t);
    if (cur === 'cast') return castRow(spec, t);
    return related(spec);
  }

  /* ================================================================================================
     A frame.
     ================================================================================================ */
  K.frame = function (spec) {
    var t = spec.t, view = spec.view || 'hero', list = tabList(t);
    var c = ['tp-frame', 'v-' + view, 'k-' + t.kind];
    if (spec.floor) c.push('floor');
    if (spec.desk) c.push('desk');
    if (!list.length) c.push('notabs');
    if (!t.synopsis) c.push('nosyn');
    var h = '<div class="' + c.join(' ') + '" id="' + spec.id + '" data-skin="' + (spec.skin || 'aurora') + '"' + vars(spec) + '>';
    h += '<div class="tp-pic pic-' + t.pic + '"></div><div class="tp-scrim"></div>';
    if (view === 'hero') {
      h += topbar(spec) + '<div class="tp-hero">' + kicker(spec) + logo(t) + meta(t) + status(t)
        + (t.synopsis ? '<p class="tp-syn">' + esc(t.synopsis) + '</p>' : '') + actions(spec, t) + '</div>';
      if (list.length) h += '<div class="tp-under">' + tabs(spec, t) + '<div class="tp-tabbody">' + tabBody(spec, t) + '</div></div>';
    } else {
      /* FR-11 — folded: the logo small with the meta line beside it, no top bar */
      h += '<div class="tp-band">' + logo(t, 'mini') + meta(t) + '</div>';
      h += '<div class="tp-under">' + tabs(spec, t) + '<div class="tp-tabbody">' + tabBody(spec, t) + '</div></div>';
    }
    if (spec.cursor) h += '<span class="tp-cursor" style="left:' + spec.cursor[0] + 'px;top:' + spec.cursor[1] + 'px">' + I.cursor + '</span>';
    return h + '</div>';
  };

  /* ================================================================================================
     The round's frames — the brief's numbering, tv-01 … tv-20, desktop-25.
     ================================================================================================ */
  (function () {
    var s = S.SERIES, out = [];
    function add(id, x) { x.id = id; out.push(x); }
    var e3 = s.resume.ep, last = s.seasons[s.seasons.length - 1].length;
    add('tv-01-series-opened',        { t: s, focus: 'primary' });
    add('tv-02-tab-episodes',         { t: s, view: 'fold', tab: 'eps', focus: 'tab-eps' });
    add('tv-03-season-control',       { t: s, view: 'fold', tab: 'eps', focus: 'drop' });
    add('tv-04-season-list',          { t: s, view: 'fold', tab: 'eps', focus: 'drop-1', panel: 'drop' });
    add('tv-05-card-up-next',         { t: s, view: 'fold', tab: 'eps', focus: 'e' + e3 });
    add('tv-06-watched-toggle',       { t: s, view: 'fold', tab: 'eps', focus: 'tog-' + e3 });
    add('tv-07-row-end-coming',       { t: s, view: 'fold', tab: 'eps', focus: 'e' + last, shift: last - 1 });
    add('tv-08-one-season-shuffle',   { t: S.ONE, view: 'fold', tab: 'eps', focus: 'shuffle' });
    add('tv-09-more-like-this',       { t: s, view: 'fold', tab: 'related', focus: 'rel-1' });
    add('tv-10-cast-crew',            { t: s, view: 'fold', tab: 'cast', focus: 'cast-0' });
    add('tv-11-details',              { t: s, view: 'fold', tab: 'details', focus: 'genre-1' });
    add('tv-12-details-cut-synopsis', { t: S.CUT, view: 'fold', tab: 'details', focus: 'tab-details' });
    add('tv-13-film-opened',          { t: S.FILM, focus: 'primary' });
    add('tv-14-film-more-open',       { t: S.FILM, surprise: true, panel: 'more', focus: 'more-0' });
    add('tv-15-finished-series',      { t: S.FINISHED, focus: 'primary' });
    add('tv-16-newest-first',         { t: S.NEWEST, focus: 'primary' });
    add('tv-17a-sparse-one-tab',      { t: S.SPARSE, focus: 'primary' });
    add('tv-17b-sparse-no-tab',       { t: S.BARE, focus: 'primary' });
    add('tv-18-fourteen-seasons',     { t: S.FOURTEEN, view: 'fold', tab: 'eps', focus: 'drop-14', panel: 'drop' });
    add('tv-19a-noir',                { t: s, focus: 'primary', skin: 'noir' });
    add('tv-19b-midnight',            { t: s, focus: 'primary', skin: 'midnight' });
    add('tv-20a-samsung-floor-opened',      { t: s, focus: 'primary', floor: true });
    add('tv-20b-samsung-floor-season-list', { t: s, view: 'fold', tab: 'eps', focus: 'drop-1', panel: 'drop', floor: true });
    add('desktop-25-cast-crew-clicked', { t: s, desk: true, tab: 'cast', cursor: [704, 1262] });
    K.FRAMES = out;
  })();

  window.TPKit = K;
})();
