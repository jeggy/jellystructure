/* ================================================================================================
   tp-kit.js — builds every frame of the round from tp-data.js. No literal title, count or string.

   K.FRAMES            every frame, in order; `id` is the PNG's name (render-design.sh --all)
   K.frame(spec)       one 1920×1080 TV screen
       dir     'today' | 'A' | 'B' | 'C'
       t       TP.SERIES | TP.FINISHED | TP.FILM | TP.SPARSE
       view    'hero' (the page as it opens) | 'eps' (scrolled to the episodes) | 'details'
       focus   'primary' | 'e<n>' | 'pill-<n>' | 'drop-<n>' | 'menu-<n>' | 'tick-<n>' | 'genre-<n>'
               | 'cast-<n>' | 'more-<n>'
       panel   'more' | 'hold' | 'drop' | null
       tab     B's open tab: 'eps' | 'related' | 'cast' | 'details'
       surprise, skin, floor, titleColour

   Everything that can take focus carries `.fx`; `.focused` on it is the whole of focus. The one
   treatment is in tp-round.css under FOCUS and nowhere else, so a different pick on the focus look is
   one edit there and a re-render. The kit never draws an edge of its own.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP, K = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  var T = S.t;

  /* ---- icons: 24-box, round 2 px stroke, every one carries its own fill/stroke ------------------ */
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var sf = ' viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"';
  var I = {
    play:    '<svg' + sf + '><path d="M7 4.5v15l12.5-7.5z"/></svg>',
    plus:    '<svg' + st + '><path d="M12 5v14M5 12h14"/></svg>',
    check:   '<svg' + st + ' stroke-width="2.6"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>',
    trailer: '<svg' + st + '><rect x="3" y="5" width="18" height="14" rx="3"/><path d="M10 9.2v5.6l4.6-2.8z" fill="currentColor"/></svg>',
    more:    '<svg' + sf + '><circle cx="5" cy="12" r="2.1"/><circle cx="12" cy="12" r="2.1"/><circle cx="19" cy="12" r="2.1"/></svg>',
    dice:    '<svg' + st + '><rect x="4" y="4" width="16" height="16" rx="4"/><circle cx="9" cy="9" r="1.2" fill="currentColor"/><circle cx="15" cy="15" r="1.2" fill="currentColor"/><circle cx="15" cy="9" r="1.2" fill="currentColor"/><circle cx="9" cy="15" r="1.2" fill="currentColor"/></svg>',
    shuffle: '<svg' + st + '><path d="M4 7h3.5c5 0 5 10 10 10H20M4 17h3.5c1.8 0 2.9-1.3 3.8-3M14.7 10c.9-1.7 2-3 3.8-3H20M17.5 4.5 20 7l-2.5 2.5M17.5 14.5 20 17l-2.5 2.5"/></svg>',
    chevD:   '<svg' + st + '><path d="M6 9.5l6 6 6-6"/></svg>',
    search:  '<svg' + st + '><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/></svg>',
    restart: '<svg' + st + '><path d="M4.5 12a7.5 7.5 0 1 0 2.2-5.3"/><path d="M4.5 4.5v4h4"/></svg>',
    eye:     '<svg' + st + '><path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="2.8"/></svg>',
    hide:    '<svg' + st + '><path d="M4 4l16 16"/><path d="M9.9 5.8A9.7 9.7 0 0 1 12 5.5c6 0 9.5 6.5 9.5 6.5a16 16 0 0 1-2.9 3.6M6.3 7.6A15.6 15.6 0 0 0 2.5 12S6 18.5 12 18.5a9.3 9.3 0 0 0 4.2-1"/></svg>'
  };
  K.I = I;

  /* ---- colour: the accent (skin or title), and the ink it takes (house rule: ink per fill) ------- */
  var ACC = { aurora: '#7b6ef0', midnight: '#19d6c6', noir: '#f5b542' };
  var BGR = { aurora: '10,12,19', midnight: '4,16,26', noir: '8,8,7' };
  function rgb(hex) { var n = parseInt(hex.slice(1), 16); return [n >> 16 & 255, n >> 8 & 255, n & 255]; }
  function lin(c) { c /= 255; return c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4); }
  function lum(c) { return .2126 * lin(c[0]) + .7152 * lin(c[1]) + .0722 * lin(c[2]); }
  function ratio(a, b) { var x = lum(a) + .05, y = lum(b) + .05; return x > y ? x / y : y / x; }
  K.ratio = function (h1, h2) { return ratio(rgb(h1), rgb(h2)); };
  var DARK = '#0a0c13', WHITE = '#ffffff';
  K.inkFor = function (hex) { return K.ratio(hex, WHITE) >= K.ratio(hex, DARK) ? WHITE : DARK; };
  function vars(spec) {
    var skin = spec.skin || 'aurora';
    var ac = spec.titleColour && spec.t.colour ? spec.t.colour : ACC[skin];
    return '--ac:' + ac + ';--ac-rgb:' + rgb(ac).join(',') + ';--ac-ink:' + K.inkFor(ac) + ';--bg-rgb:' + BGR[skin] + ';';
  }

  /* ---- small pieces ----------------------------------------------------------------------------- */
  function f(spec, name) { return spec.focus === name ? ' focused' : ''; }
  function pic(kind, extra) { return '<div class="tp-pic pic-' + kind + (extra ? ' ' + extra : '') + '"></div>'; }
  function flag(cc) { return '<span class="fi fi-' + cc + ' tp-flag" aria-hidden="true"></span>'; }
  function isSeries(t) { return t.kind === 'series'; }
  function dot() { return '<span class="sep" aria-hidden="true">·</span>'; }

  /* what the title is: its logo, or its name as text (R303) */
  function logo(t, c) {
    if (!t.logo) return '<h1 class="tp-name' + (c ? ' ' + c : '') + '">' + esc(t.name) + '</h1>';
    return '<h1 class="tp-logo ' + t.logo.kind + (c ? ' ' + c : '') + '" role="img" aria-label="' + esc(t.name) + '"><i>' + esc(t.logo.parts[0]) + '</i><b>' + esc(t.logo.parts[1]) + '</b></h1>';
  }
  function ageBadge(t) { return t.age ? '<span class="tp-age">' + esc(t.age) + '</span>' : ''; }
  function imdbChip(t) { return t.imdb ? '<span class="tp-imdb"><b>' + esc(T('imdb')) + '</b>' + esc(t.imdb.toFixed(1)) + '</span>' : ''; }
  function runtime(t) { var h = Math.floor(t.dur / 60), m = t.dur % 60; return h ? T('hm', { h: h, m: m }) : T('min', { n: m }); }

  /* The one meta line. Each piece is its own box, so it wraps by pieces, never inside one (R307). */
  function meta(t, today) {
    var p = [];
    if (t.year) p.push('<span class="pc">' + t.year + '</span>');
    if (t.age) p.push('<span class="pc">' + ageBadge(t) + '</span>');
    if (t.imdb) p.push('<span class="pc">' + imdbChip(t) + '</span>');
    if (!today) {
      p.push('<span class="pc">' + esc(isSeries(t) ? T('n_seasons', { n: t.seasons.length }) : runtime(t)) + '</span>');
      if (t.quality) p.push('<span class="pc"><span class="tp-q">' + esc(t.quality) + '</span></span>');
    }
    return p.length ? '<div class="tp-meta">' + p.join(dot()) + '</div>' : '';
  }
  function syn(t, today, clamp) {
    if (!t.synopsis) return '';
    return '<p class="tp-syn' + (clamp ? ' c' + clamp : '') + '">' + esc(t.synopsis) + '</p>';
  }

  /* ---- buttons ---------------------------------------------------------------------------------- */
  function primaryLabel(t, today) {
    if (t.finished) return T('start_over') + ' · ' + (today ? S.codeToday(1, 1) : S.code(1, 1));
    if (isSeries(t)) {
      var r = t.resume;
      if (today) return T('resume') + ' · ' + S.codeToday(r.season, r.ep);
      return T('resume_ep', { resume: T('resume'), code: S.code(r.season, r.ep), n: r.left });
    }
    if (t.at) return T('resume_left', { resume: T('resume'), n: t.left });
    return T('play');
  }
  function progressOf(t) {
    if (t.finished) return null;
    if (isSeries(t)) return t.resume ? t.resume.pct : null;
    return t.at ? +(t.at / 60 / t.dur * 100).toFixed(1) : null;
  }
  function btn(spec, id, icon, label, c) {
    return '<div class="tp-btn ' + (c || 'ghost') + ' fx' + f(spec, id) + '" role="button" data-k="' + id + '">' + icon + '<span>' + esc(label) + '</span></div>';
  }
  function primary(spec, t) {
    var p = progressOf(t), icon = t.finished ? I.restart : I.play;
    return '<div class="tp-btn pri fx' + f(spec, 'primary') + '" role="button" data-k="primary">' + icon + '<span>' + esc(primaryLabel(t, false)) + '</span>'
      + (p != null ? '<span class="pg" aria-hidden="true"><span class="pgt"></span><i style="width:' + p + '%"></i></span>' : '') + '</div>';
  }
  /* More holds whatever is not a first press: a film's Mark Watched, and the Continue Watching item.
     A series not in Continue Watching has nothing to put there, so it has no More. */
  function moreItems(t) {
    var a = [];
    if (!isSeries(t)) a.push(['mark', I.eye, T('mark_watched')]);
    if (t.inCW) a.push(['cw', I.hide, T('cw_remove')]);
    return a;
  }
  function actions(spec, t, vertical) {
    var h = '<div class="tp-acts' + (vertical ? ' v' : '') + '">' + primary(spec, t);
    if (spec.surprise) h += btn(spec, 'another', I.dice, T('another'));
    h += btn(spec, 'list', t.inList ? I.check : I.plus, T(t.inList ? 'in_list' : 'my_list'));
    if (t.trailer) h += btn(spec, 'trailer', I.trailer, T('trailer'));
    if (moreItems(t).length) h += '<div class="tp-more-wrap">' + btn(spec, 'more', I.more, T('more')) + (spec.panel === 'more' ? morePanel(spec, t, vertical) : '') + '</div>';
    return h + '</div>';
  }
  function morePanel(spec, t, side) {
    var h = '<div class="tp-panel tp-morep' + (side ? ' side' : '') + '" role="menu">';
    moreItems(t).forEach(function (it, i) {
      h += '<div class="tp-mrow fx' + f(spec, 'more-' + i) + '" role="menuitem">' + it[1] + '<span>' + esc(it[2]) + '</span></div>';
    });
    return h + '</div>';
  }

  /* the finished series' status, said once (R343 FR-2), and the next episode beside it */
  function nextLine(t) {
    var n = t.next;
    return T('next_line', { label: T('next_ep'), code: S.code(n.season, n.ep), title: n.title, date: S.dayMonth(n.date) });
  }
  function status(t) {
    if (!t.finished) return '';
    return '<div class="tp-status"><span class="done"><span class="ck" aria-hidden="true">' + I.check + '</span>' + esc(T('all_watched', { n: t.total })) + '</span>'
      + (t.next ? '<span class="nx"><span class="dotm" aria-hidden="true"></span>' + esc(nextLine(t)) + '</span>' : '') + '</div>';
  }
  function kicker(spec) { return spec.surprise ? '<div class="tp-kick">' + esc(T('surprise')) + '</div>' : ''; }

  /* ---- the top bar: drawn as shipped (ravilo.css .appbar), not this round's ---------------------- */
  function topbar(spec) {
    var cur = isSeries(spec.t) ? 'nav_series' : 'nav_movies';
    var h = '<div class="tp-top"><div class="brand"><img class="mark" src="../../ravilo/assets/brand/ravilo-mark.svg" alt=""><span class="wm">Ravilo</span></div><div class="nav">';
    ['nav_home', 'nav_movies', 'nav_series', 'my_list'].forEach(function (k) { h += '<span class="ni' + (k === cur ? ' cur' : '') + '">' + esc(T(k)) + '</span>'; });
    return h + '</div><div class="r"><span class="si" aria-label="' + esc(T('nav_search')) + '">' + I.search + '</span><span class="clk">' + S.CLOCK + '</span><span class="av">' + esc(S.VIEWER.charAt(0)) + '</span></div></div>';
  }

  /* ================================================================================================
     EPISODES
     ================================================================================================ */
  function seasonOf(t) {
    if (t.finished) return 1;
    return t.resume ? t.resume.season : 1;
  }
  function epFacts(e) { return T('min', { n: e.mins }) + ' · ' + S.longDate(e.air); }
  /* a still: the title's own scene, a different hour per episode (no artwork, no random hue) */
  function stillBg(t, s, e) {
    var k = (s * 7 + e.n * 3) % 9, h = 208 + k * 3, l1 = 24 + k * 2.2, l2 = 10 + (k % 4) * 2;
    return 'linear-gradient(170deg, hsl(' + h + ' 38% ' + (l1 + 14) + '%) 0%, hsl(' + (h + 6) + ' 42% ' + l1 + '%) 46%, hsl(' + (h + 10) + ' 46% ' + l2 + '%) 100%)';
  }
  function isUpNext(t, s, e) { return t.resume && t.resume.season === s && t.resume.ep === e.n; }
  function still(t, s, e, extra) {
    var h = '<div class="st" style="background:' + stillBg(t, s, e) + '">' + '<span class="pic-ep"></span>';
    if (isUpNext(t, s, e)) h += '<span class="rib">' + esc(T('up_next')) + '</span>';
    if (e.pct >= 100) h += '<span class="wk" role="img" aria-label="' + esc(T('watched')) + '">' + I.check + '</span>';
    if (e.pct > 0 && e.pct < 100) h += '<span class="pg"><i style="width:' + e.pct + '%"></i></span>';
    return h + (extra || '') + '</div>';
  }
  /* A and B: a card. In focus the whole card turns into the white face, the still sitting inside it. */
  function card(spec, t, s, e) {
    var own = spec.panel === 'hold' && spec.holdOn === e.n;
    return '<div class="tp-ep fx' + f(spec, 'e' + e.n) + (own ? ' owner' : '') + '" role="button">' + still(t, s, e)
      + '<div class="tx"><div class="et">' + esc(e.n + ' · ' + e.title) + '</div><div class="em">' + esc(epFacts(e)) + '</div><div class="eo">' + esc(e.desc) + '</div></div>'
      + (spec.panel === 'hold' && spec.holdOn === e.n ? holdMenu(spec, e) : '') + '</div>';
  }
  /* the card for the next episode that has not aired: not focusable, it plays nothing */
  function comingCard(t) {
    var n = t.next;
    return '<div class="tp-ep coming"><div class="st"><span class="cm">' + esc(T('coming', { date: S.dayMonth(n.date) })) + '</span></div>'
      + '<div class="tx"><div class="et">' + esc(S.code(n.season, n.ep) + ' · ' + n.title) + '</div><div class="em">' + esc(T('next_ep')) + '</div></div></div>';
  }
  function rail(spec, t) {
    var s = seasonOf(t), eps = t.seasons[s - 1], h = '<div class="tp-rail' + (spec.panel === 'hold' ? ' held' : '') + '">';
    eps.forEach(function (e) { h += card(spec, t, s, e); });
    if (t.next && s === t.seasons.length) h += comingCard(t);
    return h + '</div>';
  }
  function holdMenu(spec, e) {
    var rows = [['menu-0', I.restart, T('start_over')], ['menu-1', e.pct >= 100 ? I.hide : I.eye, T(e.pct >= 100 ? 'mark_unwatched' : 'mark_watched')]];
    var h = '<div class="tp-panel tp-hold" role="menu"><div class="mh">' + esc(e.n + ' · ' + e.title) + '</div>';
    rows.forEach(function (r) { h += '<div class="tp-mrow fx' + f(spec, r[0]) + '" role="menuitem">' + r[1] + '<span>' + esc(r[2]) + '</span></div>'; });
    return h + '</div>';
  }
  function holdHint(spec) {
    if (!/^e\d/.test(spec.focus || '')) return '';
    return '<div class="tp-hint"><kbd>' + esc(T('hold_ok')) + '</kbd><span>' + esc(T('hold_hint').replace(T('hold_ok') + ' ', '')) + '</span></div>';
  }
  function seasonWatched(t, s) {
    var eps = t.seasons[s - 1], w = 0; eps.forEach(function (e) { if (e.pct >= 100) w++; });
    return T('season_watched', { w: w, n: eps.length });
  }
  /* A and C: the season pills, with Shuffle last after a divider (R343 FR-5). OK selects; focus alone does not. */
  function pills(spec, t) {
    var cur = seasonOf(t), h = '<div class="tp-pills" role="tablist">';
    t.seasons.forEach(function (_, i) {
      var n = i + 1, on = n === cur;
      h += '<div class="tp-pill fx' + (on ? ' sel' : '') + f(spec, 'pill-' + n) + '" role="tab"' + (on ? ' aria-selected="true"' : '') + '>' + esc(T('season_n', { n: n })) + '</div>';
    });
    return h + '<span class="div" aria-hidden="true"></span><div class="tp-pill shuf fx' + f(spec, 'shuffle') + '" role="button">' + I.shuffle + '<span>' + esc(T('shuffle')) + '</span></div></div>';
  }
  function epsHead(spec, t) {
    var s = seasonOf(t);
    return '<div class="tp-h2row"><h2 class="tp-h2">' + esc(T('episodes')) + '</h2><span class="tp-h2s">' + esc(T('season_n', { n: s }) + ' · ' + seasonWatched(t, s)) + '</span></div>';
  }
  /* B: one season control that is not a second tab row — a single button that opens a short list */
  function seasonDrop(spec, t) {
    var s = seasonOf(t), h = '<div class="tp-sline"><div class="tp-drop-wrap"><div class="tp-pill drop fx' + f(spec, 'drop') + '" role="button" aria-haspopup="listbox">'
      + '<span>' + esc(T('season_n', { n: s })) + '</span>' + I.chevD + '</div>';
    if (spec.panel === 'drop') {
      h += '<div class="tp-panel tp-dropp" role="listbox">';
      t.seasons.forEach(function (_, i) {
        var n = i + 1, on = n === s;
        h += '<div class="tp-mrow fx' + (on ? ' sel' : '') + f(spec, 'drop-' + n) + '" role="option"' + (on ? ' aria-selected="true"' : '') + '><span>' + esc(T('season_n', { n: n }))
          + '</span><span class="sub">' + esc(seasonWatched(t, n)) + '</span>' + (on ? '<span class="ckr" aria-hidden="true">' + I.check + '</span>' : '') + '</div>';
      });
      h += '</div>';
    }
    return h + '</div><span class="tp-h2s">' + esc(seasonWatched(t, s)) + '</span><span class="sp"></span>'
      + '<div class="tp-pill shuf fx' + f(spec, 'shuffle') + '" role="button">' + I.shuffle + '<span>' + esc(T('shuffle')) + '</span></div></div>';
  }

  /* C: the vertical list of episodes, and a ✓ at each row's end reached with Right */
  function listRow(spec, t, s, e) {
    var w = e.pct >= 100, foc = spec.focus === 'tick-' + e.n;
    return '<div class="tp-row"><div class="tp-li fx' + f(spec, 'e' + e.n) + '" role="button">' + still(t, s, e)
      + '<div class="tx"><div class="et">' + esc(e.n + ' · ' + e.title) + '</div><div class="em">' + esc(epFacts(e)) + '</div><div class="eo">' + esc(e.desc) + '</div></div></div>'
      + '<div class="tp-tick fx' + (w ? ' on' : '') + (foc ? ' focused' : '') + '" role="switch" aria-checked="' + w + '" aria-label="' + esc(T(w ? 'mark_unwatched' : 'mark_watched')) + '">'
      + I.check + (foc ? '<span>' + esc(T(w ? 'mark_unwatched' : 'mark_watched')) + '</span>' : '') + '</div></div>';
  }
  function cList(spec, t) {
    var s = seasonOf(t), eps = t.seasons[s - 1];
    var h = '<div class="tp-cpane"><div class="tp-chead">' + pills(spec, t) + '<span class="tp-h2s">' + esc(seasonWatched(t, s)) + '</span></div><div class="tp-list">';
    eps.slice(0, 5).forEach(function (e) { h += listRow(spec, t, s, e); });
    return h + '</div></div>';
  }

  /* ================================================================================================
     DETAILS, ABOUT, CAST, MORE LIKE THIS
     ================================================================================================ */
  function langs(list) {
    return list.map(function (l) { return '<span class="lg">' + flag(l.cc) + '<span>' + esc(l.label) + '</span>' + (l.sdh ? '<span class="tp-q sm">' + esc(T('sdh')) + '</span>' : '') + '</span>'; }).join('');
  }
  function aboutGrid(t) {
    var h = '<div class="tp-about"><h3 class="tp-h3">' + esc(T('about')) + '</h3><div class="gr">';
    t.about.forEach(function (r) { h += '<div class="ar"><span class="al">' + esc(T(r[0])) + '</span><span class="av">' + esc(S.val(r[1])) + '</span></div>'; });
    return h + '</div></div>';
  }
  /* the Details block (A, C) and B's Details tab: genres stay focusable, they lead to the genre's page */
  function details(spec, t, noHead) {
    var l = '<div class="l">';
    if (t.genres.length) {
      l += '<div class="dr"><div class="dl">' + esc(T('genres')) + '</div><div class="tp-chips">';
      t.genres.forEach(function (g, i) { l += '<div class="tp-chip fx' + f(spec, 'genre-' + i) + '" role="link">' + esc(g) + '</div>'; });
      l += '</div></div>';
    }
    if (t.audio) l += '<div class="dr"><div class="dl">' + esc(T('audio')) + '</div><div class="lgs">' + langs(S.AUDIO) + '</div></div>';
    if (t.subs) l += '<div class="dr"><div class="dl">' + esc(T('subtitles')) + '</div><div class="lgs">' + langs(S.SUBS) + '</div></div>';
    if (isSeries(t)) l += '<div class="dr"><div class="cnt">' + (t.finished ? '<span class="ck">' + I.check + '</span>' + esc(T('all_watched', { n: t.total })) : esc(T('ep_watched', { watched: t.watched, total: t.total }))) + '</div></div>';
    l += '</div>';
    /* nothing to put on the left (the sparse title): About takes the block alone */
    if (l === '<div class="l"></div>') l = '';
    return '<section class="tp-details">' + (noHead ? '' : '<h2 class="tp-h2">' + esc(T('details')) + '</h2>') + '<div class="cols">' + l + '<div class="r' + (l ? '' : ' solo') + '">' + aboutGrid(t) + '</div></div></section>';
  }
  function castRow(spec, t, noHead) {
    var h = '<section class="tp-sec">' + (noHead ? '' : '<h2 class="tp-h2">' + esc(T('cast')) + '</h2>') + '<div class="tp-cast">';
    t.cast.forEach(function (p, i) {
      h += '<div class="tp-person fx' + f(spec, 'cast-' + i) + '" role="link"><span class="ph" style="background:' + S.grad(p.n) + '">' + esc(S.initials(p.n)) + '</span>'
        + '<span class="pn">' + esc(p.n) + '</span><span class="pr">' + esc(p.r) + '</span></div>';
    });
    return h + '</div></section>';
  }
  function related(spec, noHead) {
    var h = '<section class="tp-sec">' + (noHead ? '' : '<h2 class="tp-h2">' + esc(T('related')) + '</h2>') + '<div class="tp-posters">';
    S.RELATED.forEach(function (n, i) {
      h += '<div class="tp-poster fx' + f(spec, 'rel-' + i) + '" role="link"><span class="pp" style="background:' + S.grad(n) + '"><span class="pt">' + esc(n) + '</span></span></div>';
    });
    return h + '</div></section>';
  }

  /* ================================================================================================
     TODAY — what MovieDetailScreen / SeriesDetailScreen draw on a TV now, at today's sizes
     ================================================================================================ */
  function todayHero(spec, t) {
    var h = '<div class="td-hero">' + (spec.surprise ? '<div class="td-kick">' + esc(T('surprise')) + '</div>' : '') + logo(t, 'td');
    h += meta(t, true).replace('tp-meta', 'tp-meta td');
    if (t.genres.length) {
      h += '<div class="td-genres"><span class="td-lab">' + esc(T('genres').toUpperCase()) + '</span>';
      t.genres.slice(0, 4).forEach(function (g) { h += '<span class="td-chip">' + esc(g) + '</span>'; });
      h += '</div>';
    }
    h += '<div class="td-flags"><span class="td-lab">' + esc(T('audio').toUpperCase()) + '</span>' + S.AUDIO.map(function (a) { return flag(a.cc); }).join('')
      + '<span class="td-lab second">' + esc(T('subtitles').toUpperCase()) + '</span>' + S.SUBS.slice(0, 2).map(function (a) { return flag(a.cc); }).join('') + '<span class="td-plus">+1</span></div>';
    if (isSeries(t)) h += '<div class="td-count">' + esc(T('ep_watched', { watched: t.watched, total: t.total })) + '</div>';
    h += '<div class="td-syn"><p>' + esc(t.synopsis) + '</p><span class="td-moresyn">' + esc(T('more_syn')) + '</span></div>';
    if (isSeries(t)) {
      h += '<div class="td-up">' + esc(S.codeToday(t.resume.season, t.resume.ep) + ' · ' + t.resume.title) + '</div>';
      h += '<div class="td-next"><span class="dotm"></span>' + esc(T('next_ep') + ' · ' + S.codeToday(t.next.season, t.next.ep) + ' "' + t.next.title + '" · ' + S.dayMonth(t.next.date)) + '</div>';
    }
    h += '<div class="td-acts"><span class="td-btn pri focused">' + I.play + esc(isSeries(t) ? primaryLabel(t, true) : T('resume_left', { resume: T('resume'), n: t.left })) + '</span>';
    if (spec.surprise) h += '<span class="td-btn ghost">' + I.dice + esc(T('another')) + '</span>';
    if (!isSeries(t)) h += '<span class="td-btn ghost">' + esc(T('mark_watched')) + '</span>';
    h += '<span class="td-btn ghost">' + esc('+ ' + T('my_list')) + '</span>';
    if (t.trailer) h += '<span class="td-btn ghost">' + esc('▷ ' + T('trailer')) + '</span>';
    if (t.inCW) h += '<span class="td-btn ghost dots" aria-label="' + esc(T('more')) + '">' + I.more + '</span>';
    return h + '</div></div>';
  }
  function todaySeason(t, s) { var eps = t.seasons[s - 1], w = 0; eps.forEach(function (e) { if (e.pct >= 100) w++; }); return w + ' / ' + eps.length + ' watched'; }
  function todayBelow(t) {
    if (isSeries(t)) {
      var s = t.resume.season;
      var h = '<div class="td-below"><div class="td-eh">' + esc(T('episodes')) + '<span>' + esc(todaySeason(t, s)) + '</span></div><div class="td-pills">';
      t.seasons.forEach(function (_, i) { h += '<span class="td-pill' + (i + 1 === s ? ' sel' : '') + '">' + esc(T('season_n', { n: i + 1 })) + '</span>'; });
      return h + '<span class="td-div"></span><span class="td-pill">' + esc(T('shuffle')) + '</span></div></div>';
    }
    return '<div class="td-below"><div class="td-eh">' + esc(T('about')) + '</div></div>';
  }

  /* ================================================================================================
     A frame.
     ================================================================================================ */
  K.frame = function (spec) {
    var t = spec.t, d = spec.dir, view = spec.view || 'hero';
    var c = ['tp-frame', 'dir-' + d, 'v-' + view, 'k-' + t.kind];
    if (spec.floor) c.push('floor');
    if (spec.titleColour) c.push('tc');
    if (!t.logo && !t.synopsis && view === 'hero') c.push('sparse');
    var h = '<div class="' + c.join(' ') + '" id="' + spec.id + '" data-skin="' + (spec.skin || 'aurora') + '" style="' + vars(spec) + '">';
    h += pic(t.id === 'finished' ? 'series' : t.id) + '<div class="tp-scrim"></div>';

    if (d === 'today') {
      h += topbar(spec) + todayHero(spec, t) + todayBelow(t);
      return h + '</div>';
    }

    var mini = '<div class="tp-mini">' + logo(t, 'mini') + meta(t) + '</div>';

    if (d === 'C' && view === 'hero') {
      h += topbar(spec) + '<div class="tp-ccol">' + kicker(spec) + logo(t) + meta(t) + status(t) + syn(t, false, 3) + actions(spec, t, true) + '</div>';
      if (isSeries(t)) h += cList(spec, t);
      else h += '<div class="tp-cpeek">' + related(spec) + '</div>';
      return h + '</div>';
    }

    if (view === 'hero') {
      h += topbar(spec) + '<div class="tp-hero">' + kicker(spec) + logo(t) + meta(t) + status(t) + syn(t, false, 2) + actions(spec, t) + '</div>';
      if (d === 'B') h += tabs(spec, t) + '<div class="tp-peek">' + tabBody(spec, t) + '</div>';
      else h += '<div class="tp-peek">' + (isSeries(t) ? epsHead(spec, t) + pills(spec, t) + rail(spec, t) : details(spec, t)) + '</div>';
      return h + '</div>';
    }

    /* scrolled */
    h += mini;
    if (d === 'B') {
      h += '<div class="tp-bpage">' + tabs(spec, t) + '<div class="tp-tabbody">' + tabBody(spec, t) + '</div></div>';
    } else if (view === 'eps') {
      h += '<div class="tp-page">' + epsHead(spec, t) + pills(spec, t) + rail(spec, t) + holdHint(spec) + '<div class="tp-after">' + details(spec, t) + '</div></div>';
    } else {
      h += '<div class="tp-page">' + details(spec, t) + castRow(spec, t) + related(spec) + '</div>';
    }
    return h + '</div>';
  };

  /* B · the tab row, and the one tab's content under it */
  /* a tab with nothing in it is not drawn: the sparse title has no Cast */
  function tabList(t) { return (isSeries(t) ? ['eps'] : []).concat(['related']).concat(t.cast.length ? ['cast'] : []).concat(['details']); }
  var TAB_WORD = { eps: 'episodes', related: 'related', cast: 'cast', details: 'details' };
  function tabs(spec, t) {
    var cur = spec.tab || tabList(t)[0], h = '<div class="tp-tabs" role="tablist">';
    tabList(t).forEach(function (k) {
      h += '<div class="tp-tab fx' + (k === cur ? ' cur' : '') + f(spec, 'tab-' + k) + '" role="tab"' + (k === cur ? ' aria-selected="true"' : '') + '>' + esc(T(TAB_WORD[k])) + '</div>';
    });
    return h + '</div>';
  }
  function tabBody(spec, t) {
    var cur = spec.tab || tabList(t)[0];
    if (cur === 'eps') return seasonDrop(spec, t) + rail(spec, t) + holdHint(spec);
    if (cur === 'details') return details(spec, t, true);
    if (cur === 'cast') return castRow(spec, t, true);
    return related(spec, true);
  }

  /* ================================================================================================
     The round's frames.
     ================================================================================================ */
  (function () {
    var out = [], s = S.SERIES, fl = S.FILM, fin = S.FINISHED, sp = S.SPARSE;
    out.push({ id: 'today-01-series-opened', dir: 'today', t: s });
    out.push({ id: 'today-06-film-busiest', dir: 'today', t: fl, surprise: true });
    ['A', 'B', 'C'].forEach(function (d) {
      var A = d === 'A', B = d === 'B', C = d === 'C';
      var e3 = s.resume.ep;
      var rows = [
        ['01-series-opened', { t: s, focus: 'primary' }],
        ['02-focus-resume-episode', C ? { t: s, focus: 'e' + e3 } : { t: s, view: 'eps', tab: 'eps', focus: 'e' + e3 }],
        ['03-changing-season', C ? { t: s, focus: 'pill-1' } : A ? { t: s, view: 'eps', focus: 'pill-1' } : { t: s, view: 'eps', tab: 'eps', panel: 'drop', focus: 'drop-1' }],
        ['04-marking-watched', C ? { t: s, focus: 'tick-' + e3 } : { t: s, view: 'eps', tab: 'eps', panel: 'hold', holdOn: e3, focus: 'menu-1' }],
        ['05-film-opened', { t: fl, focus: 'primary' }],
        ['06-film-busiest', { t: fl, surprise: true, focus: 'primary' }],
        ['07-rest-of-page', B ? { t: s, view: 'details', tab: 'details', focus: 'genre-1' } : { t: s, view: 'details', focus: 'genre-1' }],
        ['08-panel-open', B ? { t: s, view: 'details', tab: 'cast', focus: 'cast-0' } : { t: fl, panel: 'more', focus: 'more-0' }],
        ['09-finished-series', { t: fin, focus: 'primary' }],
        ['10-sparse-title', { t: sp, focus: 'primary' }],
        ['11-noir', { t: s, focus: 'primary', skin: 'noir' }],
        ['12-samsung-floor', { t: s, focus: 'primary', floor: true }],
        ['13-title-colour-series', { t: s, focus: 'primary', titleColour: true }],
        ['14-title-colour-film', { t: fl, focus: 'primary', titleColour: true }]
      ];
      rows.forEach(function (r) { var x = r[1]; x.dir = d; x.id = d + '-' + r[0]; out.push(x); });
    });
    K.FRAMES = out;
  })();

  window.TPKit = K;
})();
