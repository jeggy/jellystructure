/* ================================================================================================
   ts-kit.js — round 6's kit: round 5's tn-kit.js (eb5ba25c2) copied, with the changes marked R6:

   R6-1  spec.opt 's0' | 's1' | 's2' — all three are round 5's B (the first tab of a 2+ season series
         reads Season 2 ▾ and opens the season list):
           s0  B exactly as round 5 drew it: the season line keeps the count and Shuffle
           s1  Shuffle is a hero button, second in the row (after Another one on a Surprise me page);
               the TV draws no season line at all
           s2  Shuffle at the right end of the tab row, after a thin divider; no season line
   R6-2  s1 on a Surprise me page with a trailer: Trailer moves into More as its first row (the phone
         already does this, FR-18), so the row stays at five. spec.six draws the six-button row that
         this avoids, for the comparison
   R6-3  spec.lang draws a frame in 'da' or 'fo' (the shipped strings in tp-data.js)

   What follows is round 5's header, unchanged.
   ------------------------------------------------------------------------------------------------
   tn-kit.js — round 5's TV and computer kit. A FORK of round 2's tp-kit.js (e7042b2bd, restored by
   round 4 unchanged), because round 2's builders are closures and K.frame cannot be re-pointed from
   outside. Everything round 2 drew is drawn the same way; what round 5 changes is marked R5 below:

   R5-1  the tab order (§3): a series Episodes · Details · Cast & Crew · More Like This; a film
         Details · Cast & Crew · More Like This, so a film opens on Details
   R5-2  the audio and subtitle flags in the hero (§2): spec.flags 'line' (drawn, under the meta
         line) | 'end' (the comparison: at the meta line's end) | 'none'; per-title languages
         (t.audioL, t.subsL) also feed Details, so the hero and Details cannot disagree
   R5-3  More Like This and Cast & Crew as grids (§4), six across, in a window under the tab row;
         K.settle() scrolls a grid only as far as the focused row needs (DEB-10671's rule)
   R5-4  option B and A + B (§1): spec.opt 'b' | 'ab' — on a series with 2+ seasons the first tab
         reads Season 2 ▾, its list opens under the tab, and the season line keeps the count and
         Shuffle. Option A draws exactly the page round 2 drew; only the path through it differs
   R5-5  the tab animation (§5): spec.anim { from, to, p } draws both tabs' content mid-move, the
         outgoing one leaving to the side it lies on, the incoming one arriving from the other
   Everything else (the card, the toggle, the season list, the fold, focus) is round 2's.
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
    /* R5-2: the subtitle glyph — a speech box with two lines of text in it, not "CC" (a US mark) */
    subs:    '<svg class="tn-subg"' + st + ' stroke-width="2"><path d="M5 4.5h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-8l-4.5 3.5v-3.5H5a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z"/><path d="M7 9.5h6M15.5 9.5H17M7 13h3.5M13 13h4"/></svg>',
    chevR:   '<svg' + st + '><path d="M9.5 6l6 6-6 6"/></svg>',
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
    /* R5-2, the comparison: the flags as the meta line's last piece */
    if (flagsAt === 'end' && hasFlags(t)) p.push('<span class="pc">' + flagStrip(t, 'in-meta') + '</span>');
    return '<div class="tp-meta">' + p.join(dot()) + '</div>';
  }
  K.meta = meta;

  /* ================================================================================================
     R5-2 — the audio and subtitle flags in the hero. Audio first, each language its flag; then the
     subtitle glyph and the subtitle flags. A cap per group (S.FLAG_CAP: 4 audio, 5 subtitles) and an
     honest +N after it (R239 FR-1): N counts every language left, a language with no flag included.
     Within the cap, a language with no flag is passed over for the next one that has a flag, and it
     is counted in N. A group whose languages have no flag at all is its glyph and +N (R239 FR-2).
     One flag per LANGUAGE: an SDH track is a variant, not a language, and Details carries the badge.
     Flags are not a focus stop; the strip speaks as one sentence (FR-17).
     ================================================================================================ */
  var flagsAt = 'line';
  function audioOf(t) { return t.audioL || (t.audio ? S.AUDIO : []); }
  function subsOf(t) { return t.subsL || (t.subs ? S.SUBS : []); }
  K.audioOf = audioOf; K.subsOf = subsOf;
  function langsOnce(list) { var seen = {}, out = []; list.forEach(function (l) { if (!seen[l.name || l.label]) { seen[l.name || l.label] = 1; out.push(l); } }); return out; }
  function capped(list, cap) {
    var langs = langsOnce(list), shown = [];
    langs.forEach(function (l) { if (l.cc && shown.length < cap) shown.push(l); });
    return { shown: shown, more: langs.length - shown.length, all: langs };
  }
  K.capped = capped; K.langsOnce = langsOnce;
  function hasFlags(t) { return audioOf(t).length + subsOf(t).length > 0; }
  K.hasFlags = hasFlags;
  function flagGroup(g, cls) {
    var h = '';
    g.shown.forEach(function (l) { h += '<span class="fi fi-' + l.cc + ' ' + cls + '" aria-hidden="true"></span>'; });
    if (g.more) h += '<span class="tn-plus" aria-hidden="true">+' + g.more + '</span>';
    return h;
  }
  /* the spoken sentence: "Audio: Faroese, English. Subtitles: Faroese, Danish, English and 9 more." */
  function flagSpeech(a, s) {
    function names(g) { var n = g.shown.map(function (l) { return l.name || l.label; }); return n.join(', ') + (g.more ? ' ' + T('flags_more_a11y', { n: g.more }) : ''); }
    var out = [];
    if (a.all.length) out.push(T('audio') + ': ' + names(a));
    if (s.all.length) out.push(T('subtitles') + ': ' + names(s));
    return out.join('. ');
  }
  function flagStrip(t, c) {
    var a = capped(audioOf(t), S.FLAG_CAP.audio), s = capped(subsOf(t), S.FLAG_CAP.subs);
    var h = '<span class="tn-flags' + (c ? ' ' + c : '') + '" role="img" aria-label="' + esc(flagSpeech(a, s)) + '">';
    if (a.all.length) h += '<span class="grp au">' + flagGroup(a, 'tn-fl') + '</span>';
    if (s.all.length) h += '<span class="grp su">' + I.subs + flagGroup(s, 'tn-fl') + '</span>';
    return h + '</span>';
  }
  K.flagStrip = flagStrip; K.flagSpeech = flagSpeech;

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
  /* R6-2: Trailer leaves the row and leads More when the row would otherwise hold six */
  function trailerInMore(spec, t) { return !!(spec && spec.opt === 's1' && spec.surprise && t.trailer && hasShuffle(t) && !spec.six); }
  K.trailerInMore = trailerInMore;
  function moreItems(t, spec) {
    var a = [];
    if (trailerInMore(spec, t)) a.push(['trailer', I.trailer, T('trailer')]);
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
    /* R6-1: S1 — Shuffle is the row's second button (third on a Surprise me page), glyph and word */
    if (spec.opt === 's1' && hasShuffle(t)) h += btn(spec, 'shuffle', I.shuffle, T('shuffle'));
    h += btn(spec, 'list', t.inList ? I.check : I.plus, T(t.inList ? 'in_list' : 'my_list'));
    if (t.trailer && !trailerInMore(spec, t)) h += btn(spec, 'trailer', I.trailer, T('trailer'));
    if (moreItems(t, spec).length) h += '<div class="tp-more-wrap">' + btn(spec, 'more', I.more, T('more')) + (spec.panel === 'more' ? morePanel(spec, t) : '') + '</div>';
    return h + '</div>';
  }
  /* Continue Watching FR-6's TV panel: anchored to the row's upper edge, its right edge on More's */
  function morePanel(spec, t) {
    var h = '<div class="tp-panel tp-morep" role="menu">';
    moreItems(t, spec).forEach(function (it, i) { h += '<div class="tp-mrow fx' + f(spec, 'more-' + i) + '" role="menuitem">' + it[1] + '<span>' + esc(it[2]) + '</span></div>'; });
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
    if (spec.opt === 's1' || spec.opt === 's2') return '';   /* R6-1: no season line on the TV */
    var s = shownSeason(t), multi = t.seasons.length > 1 && !seasonTab(spec, t), cnt = !t.newestFirst, sh = hasShuffle(t);   /* R5-4: B moves the control into the tab */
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
    /* a language with no flag keeps its name, with an empty flag's place (R239: never dropped) */
    return list.map(function (l) { return '<span class="lg">' + (l.cc ? flag(l.cc) : '<span class="tp-flag tn-noflag" aria-hidden="true"></span>') + '<span>' + esc(l.name || l.label) + '</span>' + (l.sdh ? '<span class="tp-q sm">' + esc(T('sdh')) + '</span>' : '') + '</span>'; }).join('');
  }
  function hasDetails(t) { return !!(t.genres.length || audioOf(t).length || subsOf(t).length || t.about.length || t.synCut); }
  function details(spec, t) {
    var l = '';
    if (t.synCut) l += '<div class="dr"><p class="tp-full">' + esc(t.synopsis) + '</p></div>';
    if (t.genres.length) {
      l += '<div class="dr"><div class="dl">' + esc(T('genres')) + '</div><div class="tp-chips">';
      t.genres.forEach(function (g, i) { l += '<div class="tp-chip fx' + f(spec, 'genre-' + i) + '" role="link">' + esc(g) + '</div>'; });
      l += '</div></div>';
    }
    /* R5-2: the same per-title list the hero reads; Details keeps every language, its name and SDH */
    if (audioOf(t).length) l += '<div class="dr"><div class="dl">' + esc(T('audio')) + '</div><div class="lgs">' + langs(audioOf(t)) + '</div></div>';
    if (subsOf(t).length) l += '<div class="dr"><div class="dl">' + esc(T('subtitles')) + '</div><div class="lgs">' + langs(subsOf(t)) + '</div></div>';
    if (isSeries(t) && !t.finished && !t.newestFirst) l += '<div class="dr"><div class="cnt">' + esc(T('ep_watched', { watched: t.watched, total: t.total })) + '</div></div>';
    var r = '';
    if (t.about.length) {
      r = '<div class="tp-about"><h3 class="tp-h3">' + esc(T('about')) + '</h3><div class="gr">';
      t.about.forEach(function (a) { r += '<div class="ar"><span class="al">' + esc(T(a[0])) + '</span><span class="av">' + esc(S.val(a[1])) + '</span></div>'; });
      r += '</div></div>';
    }
    return '<section class="tp-details"><div class="cols">' + (l ? '<div class="l">' + l + '</div>' : '') + (r ? '<div class="r' + (l ? '' : ' solo') + '">' + r + '</div>' : '') + '</div></section>';
  }
  /* R5-3 — both tabs are a grid that goes downwards, six across, in inline-blocks with margins (no
     grid, no gap: the Samsung app draws the same CSS, FR-14). The grid sits in a window from under
     the tab row to the screen's foot (the DEB-10668 window); K.settle() moves it. .c0 is the first of a
     row and grows from its left edge, .c5 the last and grows from its right, so focus keeps the gutter. */
  function gridCls(i) { var c = i % S.GRID_N; return c === 0 ? ' c0' : c === S.GRID_N - 1 ? ' cl' : ''; }
  function castRow(spec, t) {
    var h = '<div class="tn-gwin"><div class="tn-grid tn-castg">';
    t.cast.forEach(function (p, i) {
      h += '<div class="tp-person tn-gi fx' + gridCls(i) + f(spec, 'cast-' + i) + '" role="link"><span class="ph" style="background:' + S.grad(p.n) + '">' + esc(S.initials(p.n)) + '</span>'
        + '<span class="pn">' + esc(p.n) + '</span><span class="pr">' + esc(p.r) + '</span></div>';
    });
    return h + '</div></div>';
  }
  function related(spec) {
    var h = '<div class="tn-gwin"><div class="tn-grid tn-postg">';
    S.RELATED.forEach(function (n, i) {
      h += '<div class="tp-poster tn-gi fx' + gridCls(i) + f(spec, 'rel-' + i) + '" role="link"><span class="pp" style="background:' + S.grad(n) + '"></span><span class="pt">' + esc(n) + '</span></div>';
    });
    return h + '</div></div>';
  }
  /* after layout: a grid scrolls only as far as it must to bring the focused item whole into its
     window, 24 px clear of the foot, and never further (DEB-10671's rule, turned downwards) */
  K.settle = function (root) {
    (root || document).querySelectorAll('.tn-gwin').forEach(function (w) {
      var g = w.firstChild, fo = g.querySelector('.focused');
      if (!fo) return;
      var wr = w.getBoundingClientRect(), fr = fo.getBoundingClientRect(), fr0 = fo.offsetTop;
      var need = fo.offsetTop + fo.offsetHeight + 24 - w.clientHeight;
      if (need > 0) {
        /* scroll by whole rows' tops, so the focused row's top lands where a row's top was */
        g.style.transform = 'translateY(' + (-need) + 'px)';
        w.setAttribute('data-scrolled', Math.round(need));
      }
    });
  };

  /* FR-5 — the tabs; a tab with nothing in it is not drawn */
  /* R5-1 — the owner's order: Episodes first on a series, then Details, Cast & Crew, More Like This */
  function tabList(t) {
    var a = [];
    if (isSeries(t)) a.push('eps');
    if (hasDetails(t)) a.push('details');
    if (t.cast.length) a.push('cast');
    if (t.related !== false) a.push('related');
    return a;
  }
  K.tabList = tabList;
  var TAB_WORD = { eps: 'episodes', related: 'related', cast: 'cast', details: 'details' };
  K.TAB_WORD = TAB_WORD;
  /* R5-4 — B and A + B: on a series with two or more seasons the first tab IS the season control */
  function seasonTab(spec, t) { return /^(b|ab|s0|s1|s2)$/.test(spec.opt || '') && isSeries(t) && t.seasons.length > 1; }
  K.seasonTab = seasonTab;
  function tabs(spec, t) {
    var list = tabList(t), cur = spec.anim ? spec.anim.to : (spec.tab || list[0]), h = '<div class="tp-tabs" role="tablist">';
    list.forEach(function (k) {
      var word = esc(T(TAB_WORD[k])), st = k === 'eps' && seasonTab(spec, t), x = '';
      if (st) {
        word = '<span>' + esc(T('season_n', { n: shownSeason(t) })) + '</span>' + I.chevD;
        x = ' aria-haspopup="listbox"';
      }
      h += '<div class="tp-tab fx' + (st ? ' tn-stab' : '') + (k === cur ? ' cur' : '') + f(spec, 'tab-' + k) + '" role="tab"' + x + (k === cur ? ' aria-selected="true"' : '') + ' data-tab="' + k + '">' + word
        + (st && spec.panel === 'drop' ? seasonList(spec, t) : '') + '</div>';
    });
    /* R6-1: S2 — Shuffle closes the tab row, after a thin divider. A pill, not a tab: it opens nothing */
    if (spec.opt === 's2' && isSeries(t) && hasShuffle(t)) h += '<span class="ts-div" aria-hidden="true"></span><div class="tp-pill shuf ts-tshuf fx' + f(spec, 'shuffle') + '" role="button">' + I.shuffle + '<span>' + esc(T('shuffle')) + '</span></div>';
    return h + '</div>';
  }
  function bodyOf(spec, t, cur) {
    if (cur === 'eps') return seasonLine(spec, t) + rail(spec, t);
    if (cur === 'details') return details(spec, t);
    if (cur === 'cast') return castRow(spec, t);
    return related(spec);
  }
  /* R5-5 — the move, 220 ms. The outgoing tab leaves first: in the first 45 % it slides 48 px toward
     the side it lies on and fades out. The incoming one starts at 25 %, slides S.SLIDE px in from the
     side IT lies on and fades in, both on an ease-out. So the two are never drawn over each other at
     full strength. p is the clock, 0…1; K.motion(p, dir) is the one formula (frames, strips, REPORT). */
  function easeOut(x) { return 1 - (1 - x) * (1 - x); }
  K.motion = function (p, dir) {
    var po = Math.min(1, p / 0.45), q = Math.max(0, Math.min(1, (p - 0.25) / 0.75)), e = easeOut(q);
    return { outX: -dir * 48 * po, outO: 1 - po, inX: dir * S.SLIDE * (1 - e), inO: e, bar: easeOut(Math.min(1, p / 0.8)) };
  };
  function tabBody(spec, t) {
    if (!spec.anim) return bodyOf(spec, t, spec.tab || tabList(t)[0]);
    var a = spec.anim, list = tabList(t), dir = list.indexOf(a.to) > list.indexOf(a.from) ? 1 : -1, m = K.motion(a.p, dir);
    return '<div class="tn-anim">'
      + (m.outO > 0.005 ? '<div class="tn-out" style="transform:translateX(' + m.outX.toFixed(1) + 'px);opacity:' + m.outO.toFixed(2) + '">' + bodyOf({ t: t, tab: a.from }, t, a.from) + '</div>' : '')
      + '<div class="tn-in" style="transform:translateX(' + m.inX.toFixed(1) + 'px);opacity:' + m.inO.toFixed(2) + '">' + bodyOf(spec, t, a.to) + '</div></div>';
  }

  /* ================================================================================================
     A frame.
     ================================================================================================ */
  K.frame = function (spec) {
    var lang0 = S.LANG; S.LANG = spec.lang || 'en';   /* R6-3 */
    var t = spec.t, view = spec.view || 'hero', list = tabList(t);
    var c = ['tp-frame', 'v-' + view, 'k-' + t.kind];
    if (spec.floor) c.push('floor');
    if (spec.desk) c.push('desk');
    if (spec.opt) c.push('opt-' + spec.opt);
    if (spec.six) c.push('ts-six');
    if (spec.scroll) c.push('scrolled');
    if (!list.length) c.push('notabs');
    if (!t.synopsis) c.push('nosyn');
    var h = '<div class="' + c.join(' ') + '" id="' + spec.id + '" lang="' + S.LANG + '" data-skin="' + (spec.skin || 'aurora') + '"' + vars(spec) + (spec.anim ? ' data-bar="' + spec.anim.from + ',' + spec.anim.to + ',' + K.motion(spec.anim.p, 1).bar.toFixed(3) + '"' : '') + '>';
    /* the computer, scrolled: the page moves up as one column (FR-13) */
    if (spec.scroll) h += '<div class="tn-page" style="transform:translateY(' + (-spec.scroll) + 'px)">';
    h += '<div class="tp-pic pic-' + t.pic + '"></div><div class="tp-scrim"></div>';
    if (view === 'hero') {
      flagsAt = spec.flags || 'line';
      h += topbar(spec) + '<div class="tp-hero">' + kicker(spec) + logo(t) + meta(t) + (flagsAt === 'line' && hasFlags(t) ? '<div class="tn-fline">' + flagStrip(t) + '</div>' : '') + status(t)
        + (t.synopsis ? '<p class="tp-syn">' + esc(t.synopsis) + '</p>' : '') + actions(spec, t) + '</div>';
      if (list.length) h += '<div class="tp-under">' + tabs(spec, t) + '<div class="tp-tabbody">' + tabBody(spec, t) + '</div></div>';
    } else {
      /* FR-11 — folded: the logo small with the meta line beside it, no top bar */
      flagsAt = 'none';   /* R5-2: the band keeps the logo and the meta line only */
      h += '<div class="tp-band">' + logo(t, 'mini') + meta(t) + '</div>';
      h += '<div class="tp-under">' + tabs(spec, t) + '<div class="tp-tabbody">' + tabBody(spec, t) + '</div></div>';
    }
    if (spec.scroll) h += '</div>';
    if (spec.cursor) h += '<span class="tp-cursor" style="left:' + spec.cursor[0] + 'px;top:' + spec.cursor[1] + 'px">' + I.cursor + '</span>';
    flagsAt = 'line';
    S.LANG = lang0;
    return h + '</div>';
  };

  /* round 2's frame list is not carried: round 5's frames are listed in its own pages */
  K.FRAMES = [];

  window.TPKit = K;
})();
