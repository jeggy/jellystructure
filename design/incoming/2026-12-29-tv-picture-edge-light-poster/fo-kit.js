/* ================================================================================================
   fo-kit.js — builds the round's pictures from fo-data.js. It decides nothing: every size is the
   Kotlin's (fo-round.css), every word and stand-in is fo-data.js's.

   Everything that can take focus carries `.f`, a growth class (g-pic / g-ctl / g-row) and `data-f`;
   `.focused` on it is the whole of focus. The kit never draws an edge of its own.

   FOKit.frame(spec)    one 1920 × 1080 screen (spec from FO.FRAMES)
   FOKit.sheet(i)       the component sheet, page i
   FOKit.today()        the today strip
   FOKit.vars(skin)     a theme's custom properties, from FO.THEMES
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.FO, R = window.RAVILO, K = {};
  function esc(s) { return String(s == null ? '' : s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  function rgb(h) { h = h.replace('#', ''); return [0, 2, 4].map(function (i) { return parseInt(h.substr(i, 2), 16); }).join(','); }
  var t = S.t;

  K.vars = function (sk) {
    var c = S.THEMES[sk], m = S.motion('focus');
    return ['--bg:' + c.bg, '--bg-rgb:' + rgb(c.bg), '--surface:' + c.surface, '--sv:' + c.sv, '--sv-rgb:' + rgb(c.sv), '--card:' + c.card,
      '--acc:' + c.accent, '--acc-rgb:' + rgb(c.accent), '--acc-text:' + c.accent, '--acc-dim:' + c.accentDim, '--on-acc:' + c.onAccent, '--on-acc-dim:' + c.onAccentDim,
      '--ink:' + c.text, '--ink-rgb:' + rgb(c.text), '--face:' + c.ring /* FR-13: a focused control fills with the ring */, '--soft:' + c.soft, '--soft-rgb:' + rgb(c.soft), '--dim:' + c.dim, '--fg-rgb:255,255,255', '--tr:' + (c.r * 2) + 'px',
      '--caret:' + c.accentDim, '--ring:' + c.ring, '--ring-deep:' + c.ringDeep, '--shade:rgba(5,6,8,' + S.SHADE.a + ')', '--shade-d:' + (S.SHADE.depth * 2) + 'px', '--shade-b:' + (S.SHADE.blur * 2) + 'px', '--glow:' + c.glow, '--grad:linear-gradient(120deg,' + c.accent + ',' + c.acc2 + ')',
      '--m-focus:' + m.ms + 'ms', '--c-arrive:' + S.CURVE.arrive].join(';');
  };

  /* ---- icons: 24-box, round 2 px stroke ---------------------------------------------------------- */
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var I = {
    search: '<svg' + st + '><circle cx="11" cy="11" r="7"/><path d="M20 20l-4-4"/></svg>',
    chev: '<svg class="chev"' + st + '><path d="M9 6l6 6-6 6"/></svg>',
    tick: '<svg class="tick"' + st + ' stroke-width="3"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>',
    check: '<svg' + st + ' stroke-width="3"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>',
    play: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 4.5v15l13-7.5z" fill="currentColor"/></svg>',
    info: '<svg' + st + '><circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7.5v.01"/></svg>',
    swap: '<svg class="ic"' + st + '><path d="M7 7h11l-3-3M17 17H6l3 3"/></svg>',
    gear: '<svg class="ic"' + st + '><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/></svg>',
    out: '<svg class="ic"' + st + '><path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3M10 17l-5-5 5-5M5 12h11"/></svg>'
  };
  /* the narrow redraw: the secondary button's resting fill, `text` at REST_PICK % unless a frame says otherwise */
  K.rest = function (v) { return ';--rest-a:' + ((v || S.REST_PICK) / 100); };
  I.shuffle = '<svg' + st + '><path d="M16 4h4v4M4 20L20 4M20 16v4h-4M15 15l5 5M4 4l5 5"/></svg>';
  K.I = I;

  /* ---- focus plumbing --------------------------------------------------------------------------- */
  function isF(sp, name) { return !!sp && sp.f != null && [].concat(sp.f).indexOf(name) >= 0; }
  function F(sp, name) { return ' f' + (isF(sp, name) ? ' focused' : '') + '" data-f="' + name; }
  function sel(on) { return on ? ' sel' : ''; }

  /* ---- controls --------------------------------------------------------------------------------- */
  K.btn = function (sp, name, label, kind, icon, extra) {
    return '<div class="fo-btn g-ctl ' + kind + (extra ? ' ' + extra : '') + F(sp, name) + '">' + (icon ? I[icon] : '') + '<span>' + esc(label) + '</span></div>';
  };
  K.ib = function (sp, name, icon) { return '<div class="fo-ib g-ctl' + F(sp, name) + '">' + I[icon] + '</div>'; };
  K.av = function (sp, name, p, extra) {
    return '<div class="fo-av pic g-ctl' + (extra ? ' ' + extra : '') + F(sp, name) + '"><div class="art" style="background:' + p.color + '">' + esc(p.name.charAt(0)) + '</div></div>';
  };
  K.link = function (sp, name, label) { return '<div class="fo-link g-ctl' + F(sp, name) + '">' + esc(label) + '</div>'; };
  K.tab = function (sp, name, label, on) { return '<div class="fo-tab g-ctl' + sel(on) + F(sp, name) + '">' + esc(label) + '<i class="bar-mark"></i></div>'; };
  K.seg = function (sp, name, label, on) { return '<div class="fo-seg g-ctl' + sel(on) + F(sp, name) + '">' + esc(label) + '<i class="bar-mark"></i></div>'; };
  K.chip = function (sp, name, label, on, extra) { return '<div class="fo-chip g-ctl' + sel(on) + (extra ? ' ' + extra : '') + F(sp, name) + '">' + I.tick + '<span>' + esc(label) + '</span></div>'; };
  K.gchip = function (sp, name, label, lead) { return '<div class="fo-gchip g-ctl' + (lead ? ' lead' : '') + F(sp, name) + '"><span>' + esc(label) + '</span><span class="go">›</span></div>'; };
  K.spill = function (sp, name, label, on, watched) { return '<div class="fo-spill g-ctl' + sel(on) + F(sp, name) + '"><span>' + esc(label) + '</span>' + (watched ? '<span class="wck">' + I.check + '</span>' : '') + '<i class="bar-mark"></i></div>'; };
  K.date = function (sp, name, d) {
    var L = S.LANG;
    return '<div class="fo-date g-ctl' + F(sp, name) + '"><span class="wd">' + esc(S.DAYS[L][(d.w + 6) % 7]) + '</span><span class="d">' + d.d + '</span><span class="m">' + esc(S.MONTH[L]) + '</span><span class="c">' + d.n + '</span></div>';
  };
  K.row = function (sp, name, label, sub, on, icon) {
    return '<div class="fo-row g-row' + sel(on) + F(sp, name) + '">' + (icon ? I[icon] : '') + '<div class="tx"><div class="t1">' + esc(label) + '</div>' + (sub ? '<div class="t2">' + esc(sub) + '</div>' : '') + '</div>' + (on != null ? '<i class="radio"></i>' : '') + '</div>';
  };
  K.trow = function (sp, name, label, on) {
    return '<div class="fo-trow g-row' + F(sp, name) + '"><span class="lb">' + esc(label) + '</span><span class="sw ' + (on ? 'on' : 'off') + '"><i class="k"></i><span class="w">' + esc(t(on ? 'on' : 'off')) + '</span></span></div>';
  };
  K.pill = function (sp, name, label, on, swatch) {
    return '<div class="fo-pill g-ctl' + sel(on) + F(sp, name) + '">' + I.tick + (swatch ? '<i class="sw8" style="background:' + swatch + '"></i>' : '') + '<span>' + esc(label) + '</span></div>';
  };
  K.orow = function (sp, name, label) { return '<div class="fo-orow g-row' + F(sp, name) + '"><span class="lb">' + esc(label) + '</span>' + I.chev + '</div>'; };
  K.field = function (sp, name, text, ph, opts) {
    opts = opts || {};
    var body = text ? '<span' + (opts.pw ? ' class="dots"' : '') + '>' + esc(opts.pw ? '••••••••' : text) + '</span>' : '<span class="ph">' + esc(ph) + '</span>';
    if (text) body += '<i class="caret"></i>'; else body = '<i class="caret" style="margin:0 2px 0 0"></i>' + body;
    return '<div class="fo-field g-row' + (opts.search ? ' search' : '') + F(sp, name) + '"' + (opts.w ? ' style="width:' + opts.w + 'px"' : '') + '>' + (opts.search ? '<span class="gl">' + I.search + '</span>' : '') + body + '</div>';
  };
  K.syn = function (sp, name, text) { return '<div class="fo-syn g-row' + F(sp, name) + '">' + esc(text) + ' <span class="mo">' + esc(t('more')) + '</span></div>'; };

  /* ---- pictures ----------------------------------------------------------------------------------- */
  function light(bg) { return bg === S.NEAR_WHITE; }
  K.tile = function (sp, name, kind, title, sub, o) {
    o = o || {};
    var bg = o.bg || S.art(title), art = '<div class="art' + (light(bg) ? ' light' : '') + '" style="background:' + bg + '">';
    if (kind === 'poster' || kind === 'square') art += '<div class="ttl">' + esc(title) + '</div>';
    if (kind === 'land' || kind === 'upc') art += '<div class="ttl" style="bottom:' + (o.pct != null ? 40 : 22) + 'px">' + esc(title) + '</div>';
    if (o.pct != null) art += '<div class="prog"><i style="width:' + o.pct + '%"></i></div>';
    if (o.wm) art += '<span class="wm">' + esc(o.wm) + '</span>';
    if (o.pin) art += '<span class="pinmk">' + esc(t('pinned')) + '</span>';
    art += '</div>';
    return '<div class="pic ' + kind + ' g-pic' + (o.extra ? ' ' + o.extra : '') + F(sp, name) + '">' + art +
      '<div class="cap"><div class="t">' + esc(o.cap || title) + '</div>' + (sub ? '<div class="s">' + esc(sub) + '</div>' : '') + '</div></div>';
  };
  K.ep = function (sp, name, e, extra) {
    var art = '<div class="art" style="background:' + R.grad(e.title + e.n) + '"><span class="num">' + e.n + '</span>' +
      (e.pct >= 100 ? '<span class="wck">' + I.check + '</span>' : '') + (e.pct > 0 && e.pct < 100 ? '<div class="prog"><i style="width:' + e.pct + '%"></i></div>' : '') + '</div>';
    return '<div class="pic ep g-pic' + (extra ? ' ' + extra : '') + F(sp, name) + '">' + art + '<div class="cap"><div class="t">' + esc(e.title) + '</div><div class="s">S2 E' + e.n + ' · ' + e.mins + ' min</div></div></div>';
  };
  K.face = function (sp, name, kind, nm, sub, bg, extra) {
    var ini = nm.split(/\s+/).map(function (w) { return w.charAt(0); }).join('').slice(0, 2);
    return '<div class="pic round ' + kind + ' g-pic' + (extra ? ' ' + extra : '') + F(sp, name) + '"><div class="art" style="background:' + bg + '">' + esc(ini) + '</div>' +
      '<div class="cap"><div class="t">' + esc(nm) + '</div>' + (sub ? '<div class="s">' + esc(sub) + '</div>' : '') + '</div></div>';
  };
  K.seeall = function (sp, name, n) { return '<div class="fo-seeall g-pic' + F(sp, name) + '"><span class="ar">→</span><span class="lb">' + esc(t('seeAll')) + '</span><span class="ct">' + n + '</span></div>'; };
  K.chan = function (sp, name, c) {
    var ab = c.ch.split(/\s+/).map(function (w) { return w.charAt(0); }).join('').slice(0, 2);
    return '<div class="fo-chan g-ctl' + F(sp, name) + '"><span class="lg">' + esc(ab) + '</span><span class="tx"><div class="nm">' + esc(c.ch) + '</div><div class="no">' + c.num + ' · ' + esc(c.p[0][0]) + '</div></span></div>';
  };
  K.studio = function (sp, name, s) { return '<div class="fo-studio g-ctl' + F(sp, name) + '">' + esc(s.wm) + '</div>'; };
  K.genre = function (sp, name, g) { return '<div class="fo-genre g-ctl' + F(sp, name) + '">' + esc(g) + '</div>'; };
  K.gcell = function (sp, name, p, left, width, now) {
    var tm = p.tm;
    return '<div class="fo-gc g-row' + (now ? ' now' : '') + F(sp, name) + '" style="left:' + left + 'px;width:' + width + 'px"><div class="t">' + esc(p.t) + '</div><div class="tm">' +
      (now ? '<span class="nw">' + esc(t('now')) + '</span>' : '') + esc(tm) + '</div>' + (now ? '<div class="pb2"><i style="width:' + p.pct + '%"></i></div>' : '') + '</div>';
  };

  /* ---- the top bar ------------------------------------------------------------------------------- */
  var TABS = ['home', 'movies', 'series', 'discover', 'live', 'apps'];
  K.bar = function (sp, cur, over) {
    var h = '<div class="fo-bar' + (over ? ' over' : '') + '"><div class="fo-brand"><i></i>Ravilo</div><div class="fo-tabs">';
    TABS.forEach(function (k, i) { h += K.tab(sp, 'tab-' + i, t(k), k === cur); });
    h += '</div><div class="sp"></div><div class="clock">20:14</div><div class="right">' + K.ib(sp, 'bar-search', 'search') + K.av(sp, 'bar-avatar', S.VIEWER) + '</div></div>';
    return h;
  };

  /* ================================================================================================
     SCREENS — 1920 × 1080, the gutter 48 dp (96 px). Each returns the inside of a frame.
     ================================================================================================ */
  var SCR = {};
  function rowHead(txt, top) { return '<div class="hd" style="position:absolute;left:96px;top:' + top + 'px;font-size:40px;line-height:48px">' + esc(txt) + '</div>'; }
  function track(top, items, gap, left) {
    var h = '<div style="position:absolute;left:' + (left == null ? 96 : left) + 'px;top:' + top + 'px;display:flex;align-items:flex-start;white-space:nowrap">';
    if ((left == null || left === 96) && items.length) items[0] = items[0].replace('class="', 'class="edge-l ');
    items.forEach(function (it, i) { h += '<div style="flex:none;margin-left:' + (i ? gap : 0) + 'px">' + it + '</div>'; });
    return h + '</div>';
  }
  function pageHead(title, sub, top) {
    return '<div style="position:absolute;left:96px;top:' + (top || 150) + 'px"><div class="hd" style="font-size:64px;line-height:72px">' + esc(title) + '</div>' +
      (sub ? '<div style="font-size:28px;color:var(--soft);line-height:38px;margin-top:8px">' + esc(sub) + '</div>' : '') + '</div>';
  }

  SCR['home-rows'] = function (sp) {
    var h = K.bar(sp, 'home');
    /* Continue Watching, scrolled past: only its foot and captions show */
    h += track(-180, S.CONTINUE.map(function (c, i) { return K.tile(sp, 'c-' + i, 'land', c.t, t('minLeft', { n: c.left }), { pct: c.pct, cap: c.sub ? c.t + ' · ' + c.sub : c.t }); }), 36);
    h += rowHead('Newly Added', 272);
    h += track(344, S.POSTERS.map(function (p, i) { return K.tile(sp, 'p-row2-' + i, 'poster', p, String(S.YEARS[p] || '')); }), 36);
    h += rowHead('Nordic Noir', 1000);
    return h;
  };

  SCR['home-hero'] = function (sp) {
    var hh = S.HERO, h = '<div style="position:absolute;left:0;top:0;right:0;height:880px;background:' + R.grad('Nordvest hero') + '"></div>' +
      '<div style="position:absolute;left:0;top:0;right:0;height:880px;background:linear-gradient(90deg, rgba(var(--bg-rgb),.96) 0%, rgba(var(--bg-rgb),.8) 32%, rgba(var(--bg-rgb),.25) 66%, rgba(var(--bg-rgb),.05) 100%), linear-gradient(0deg, var(--bg) 2%, rgba(var(--bg-rgb),0) 40%)"></div>';
    h += K.bar(sp, 'home', true);
    h += '<div class="on-pic" style="position:absolute;left:96px;top:250px;width:1200px">' +
      '<div style="font-size:24px;font-weight:600;letter-spacing:4px;text-transform:uppercase;color:var(--acc-text);line-height:32px">Kringvarp Original</div>' +
      '<div class="hd" style="font-size:132px;line-height:136px;letter-spacing:-3px;margin:14px 0 18px">' + esc(hh.title) + '</div>' +
      '<div style="font-size:30px;color:var(--soft);line-height:40px;margin-bottom:18px">' + hh.year + ' · ' + esc(hh.genre) + ' · ' + hh.age + '+</div>' +
      '<div style="font-size:30px;color:var(--soft);line-height:44px;max-width:1000px;margin-bottom:40px">' + esc(hh.syn) + '</div>' +
      '<div style="display:flex">' + K.btn(sp, 'hero-play', t('play'), 'pri', 'play', 'edge-l') + '<div style="width:24px"></div>' + K.btn(sp, 'hero-more', t('moreInfo'), 'sec', 'info') + '</div></div>';
    h += rowHead('Continue Watching', 900);
    h += track(972, S.CONTINUE.map(function (c, i) { return K.tile(sp, 'c-' + i, 'land', c.t, '', { pct: c.pct }); }), 36);
    if (sp.menu) {
      var p = S.VIEWER;
      h += '<div class="fo-pm"><div class="head"><span class="av" style="background:' + p.color + '">' + esc(p.name.charAt(0)) + '</span><span><div class="nm">' + esc(p.name) + '</div><div class="sb">' + esc(S.HOST) + '</div></span></div><div class="div"></div>' +
        K.row(sp, 'pm-switch', t('switchProfile'), null, null, 'swap') + K.row(sp, 'pm-settings', t('settings'), null, null, 'gear') + K.row(sp, 'pm-out', t('signOut'), null, null, 'out') + '</div>';
    }
    return h;
  };

  /* the title page's hero, a series (SeriesTabsPage.kt:385-428 in TitlePageTabs.kt's TV layout): the
     backdrop fills the screen under the three scrims of DetailHeroScrims (HeroScrims.kt) — detailTint
     left to right, the head under the bar, detailFloor top to bottom; the hero is the screen less the
     150 dp peek, its text column 60 % wide, the buttons 18 dp under it and 12 dp off the hero's foot.
     The row: Resume (primary, 220 dp min, a progress line) · Shuffle · + My List · ⋯ More, 12 dp apart. */
  SCR.title = function (sp) {
    var tp = S.TITLE_PAGES[sp.bd], h = '';
    h += '<div style="position:absolute;left:0;top:0;right:0;bottom:0;background:' + tp.art + '"></div>';
    h += '<div style="position:absolute;left:0;top:0;right:0;bottom:0;background:linear-gradient(90deg, rgba(var(--bg-rgb),.88) 0%, rgba(var(--bg-rgb),.74) 35%, rgba(var(--bg-rgb),.30) 62%, rgba(var(--bg-rgb),0) 100%)"></div>';
    h += '<div style="position:absolute;left:0;top:0;right:0;height:200px;background:linear-gradient(180deg, rgba(var(--bg-rgb),.8), rgba(var(--bg-rgb),0))"></div>';
    h += '<div style="position:absolute;left:0;top:0;right:0;bottom:0;background:linear-gradient(180deg, rgba(var(--bg-rgb),0) 0%, rgba(var(--bg-rgb),.55) 45%, var(--bg) 100%)"></div>';
    h += K.bar(sp, 'series', true);
    /* the hero: 1080 − 300 = 780 px tall, 24 px foot */
    h += '<div class="on-pic" style="position:absolute;left:0;right:0;top:0;height:756px;display:flex;flex-direction:column;justify-content:flex-end">' +
      '<div style="width:60%;padding:0 96px;box-sizing:border-box">' +
        '<div class="hd" style="font-size:68px;line-height:80px">' + esc(tp.t) + '</div>' +
        '<div style="height:16px"></div>' +
        '<div style="display:flex;align-items:center;font-size:30px;font-weight:600;color:var(--soft);line-height:40px">' + tp.year +
          '<span style="margin:0 16px">·</span><span style="font-size:24px;font-weight:700;color:var(--ink);padding:0 12px;border-radius:8px;box-shadow:inset 0 0 0 2px rgba(var(--fg-rgb),.4);line-height:34px">' + tp.age + '</span>' +
          '<span style="margin:0 16px">·</span><span style="font-size:24px;font-weight:700;color:var(--ink);padding:0 12px;border-radius:8px;background:rgba(var(--fg-rgb),.14);line-height:34px">' + tp.q + '</span></div>' +
        '<div style="height:20px"></div>' +
        '<div style="font-size:30px;color:var(--soft);line-height:44px;max-width:1000px">' + esc(tp.syn) + '</div>' +
      '</div>' +
      '<div style="height:36px"></div>' +
      '<div style="display:flex;padding:0 96px">' +
        K.btn(sp, 'hero-resume', t('resumeEp', { resume: t('resume'), code: tp.code, n: tp.left }), 'pri prog-btn', null, 'edge-l').replace('</span></div>', '</span><i class="pl"><i style="width:' + tp.pct + '%"></i></i></div>') +
        '<div style="width:24px"></div>' + K.btn(sp, 'hero-shuffle', t('shuffle'), 'sec', 'shuffle') +
        '<div style="width:24px"></div>' + K.btn(sp, 'hero-list', '+ ' + t('myList'), 'sec') +
        '<div style="width:24px"></div>' + K.btn(sp, 'hero-more', '\u22ef ' + t('more'), 'sec', null, 'min120') +
      '</div></div>';
    /* the peek: the tab row and the top of the first season's episodes */
    h += '<div style="position:absolute;left:96px;top:828px;display:flex">' + K.tab({}, 'tt-0', t('episodes'), true) + '<div style="width:20px"></div>' + K.tab({}, 'tt-1', t('cast'), false) + '</div>';
    h += '<div style="position:absolute;left:96px;top:916px;display:flex">';
    for (var i = 0; i < 5; i++) h += '<div style="flex:none;width:400px;height:226px;border-radius:var(--tr);margin-right:36px;background:' + R.grad(tp.t + ' ep ' + i) + '"></div>';
    return h + '</div>';
  };

  /* the library grid: five columns from gutter to gutter; the first column grows from its left edge and
     the last from its right, so a tile grown 1.10 never crosses the gutter */
  SCR.grid = function (sp) {
    var bar = K.bar(sp, 'movies'), h = '';
    h += pageHead(t('movies'), '214 ' + t('movies').toLowerCase(), 140);
    var chips = S.GENRE_CHIPS.map(function (c, i) { return K.chip(sp, 'chip-' + i, c.k ? t('all') : c.n, !!c.sel); });
    chips.push('<div style="width:24px"></div>' + K.chip(sp, 'chip-sort', t('sort') + ': A–Á', false));
    h += track(300, chips, 16);
    var cols = 5, w = 310, gap = (1728 - cols * w) / (cols - 1);
    S.GRID.forEach(function (g, i) {
      var c = i % cols, r = Math.floor(i / cols);
      h += '<div style="position:absolute;left:' + (96 + c * (w + gap)).toFixed(1) + 'px;top:' + (420 + r * 620) + 'px">' + K.tile(sp, 'g-' + i, 'poster', g, String(S.YEARS[g] || 2015), { extra: c === 0 ? 'edge-l' : c === cols - 1 ? 'edge-r' : '' }) + '</div>';
    });
    /* the page scrolls under the bar; the motion page moves this layer, a still never does */
    return '<div class="fo-scroll">' + h + '</div>' + bar;
  };

  SCR.search = function (sp) {
    var h = K.bar(sp, null);
    h += '<div style="position:absolute;left:96px;top:160px;display:flex;align-items:center">' + K.field(sp, 'search-field', sp.typed, t('searchPh'), { search: true, w: 1100 }) +
      '<div style="width:24px"></div>' + K.link(sp, 'search-clear', t('clear')) + '</div>';
    if (sp.kb) {
      h += '<div style="position:absolute;left:96px;right:96px;bottom:40px;top:560px;border-radius:24px;box-shadow:inset 0 0 0 3px rgba(var(--fg-rgb),.14);display:flex;align-items:center;justify-content:center;color:var(--dim);font-size:26px">' + esc(t('keyboard')) + '</div>';
      h += '<div style="position:absolute;left:96px;top:300px;font-size:28px;color:var(--soft);line-height:38px">Nordvest · Fjollerne í Nord · Havets Fólk</div>';
    }
    if (sp.results) {
      var rs = ['Nordvest', 'Fjollerne í Nord', 'Havets Fólk', 'Nordic Noir'];
      var items = rs.slice(0, 3).map(function (r, i) { return K.tile(sp, 's-' + i, 'poster', r, String(S.YEARS[r] || 2021)); });
      items.push(K.seeall(sp, 's-all', 12));
      h += track(392, items, 36);
    }
    return h;
  };

  function discoverHead(sp, cur) {
    var segs = [['seg-net', 'networks'], ['seg-st', 'studios'], ['seg-ge', 'genres'], ['seg-co', 'coming'], ['seg-rq', 'request']];
    var h = '<div style="position:absolute;left:96px;top:146px"><div class="fo-segs">';
    segs.forEach(function (s) { h += K.seg(sp, s[0], t(s[1]), s[1] === cur); });
    return h + '</div></div>';
  }

  SCR.coming = function (sp) {
    var h = K.bar(sp, 'discover') + discoverHead(sp, 'coming');
    h += '<div style="position:absolute;left:96px;top:262px;font-size:28px;color:var(--soft);line-height:38px">' + esc(t('upSub')) + '</div>';
    h += track(324, [K.chip(sp, 'uc-0', t('upAll'), true), K.chip(sp, 'uc-1', t('upSeries'), false), K.chip(sp, 'uc-2', t('upMovies'), false)], 16);
    h += track(426, S.STRIP.map(function (d, i) { return K.date(sp, 'date-' + i, d); }), 16);
    h += rowHead(t('today'), 612);
    h += track(680, S.UPCOMING.map(function (u, i) { return K.tile(sp, 'up-' + i, 'upc', u.t, u.line + (u.when ? ' · ' + u.when : '')); }), 36);
    return h;
  };

  SCR.studios = function (sp) {
    var h = K.bar(sp, 'discover') + discoverHead(sp, 'studios');
    S.STUDIOS.forEach(function (s, i) {
      var c = i % 4, r = Math.floor(i / 4), gap = (1728 - 4 * 400) / 3;
      h += '<div style="position:absolute;left:' + (96 + c * (400 + gap)).toFixed(1) + 'px;top:' + (300 + r * 240) + 'px">' + K.studio(sp, 'st-' + i, s).replace('class="', 'class="' + (c === 0 ? 'edge-l ' : c === 3 ? 'edge-r ' : '')) + '</div>';
    });
    return h;
  };

  SCR.request = function (sp) {
    var h = K.bar(sp, 'discover') + discoverHead(sp, 'request');
    h += '<div style="position:absolute;left:96px;top:262px;font-size:28px;color:var(--soft);line-height:38px">' + esc(t('requestSub')) + '</div>';
    h += '<div style="position:absolute;left:96px;top:330px;width:1400px">';
    S.REQUESTS.forEach(function (r, i) {
      h += '<div style="display:flex;align-items:center;padding:20px 0;border-top:2px solid rgba(var(--fg-rgb),.07)">' +
        '<div style="width:112px;height:168px;border-radius:12px;flex:none;background:' + S.art(r.t) + '"></div>' +
        '<div style="flex:1;margin-left:32px"><div style="font-size:34px;font-weight:600;line-height:42px">' + esc(r.t) + '</div><div style="font-size:26px;color:var(--soft);line-height:36px">' + r.y + ' · ' + esc(r.k) + '</div></div>' +
        (r.st === 'req' ? K.btn(sp, 'rq-' + i, t('doRequest'), 'pri', null, 'sm') : '<div style="font-size:26px;color:var(--soft)">✓ Longu tøkt</div>') + '</div>';
    });
    return h + '</div>';
  };

  SCR.guide = function (sp) {
    var h = K.bar(sp, 'live');
    h += pageHead(t('guide'), null, 140);
    h += track(244, S.GUIDE_CATS.map(function (c, i) { return K.chip(sp, 'cat-' + i, c.n, !!c.sel); }), 16);
    var x0 = 96 + 340, W = 1920 - 96 - x0, ppm = W / 150, top = 360;
    h += '<div style="position:absolute;left:' + x0 + 'px;top:' + top + 'px;right:96px;height:40px">';
    S.GUIDE_TIMES.forEach(function (tm, i) { h += '<span style="position:absolute;left:' + (i * 30 * ppm) + 'px;font-size:24px;color:var(--soft);line-height:32px">' + tm + '</span>'; });
    h += '</div>';
    var nowX = x0 + S.GUIDE_NOW * ppm;
    S.GUIDE.forEach(function (c, ri) {
      var y = top + 52 + ri * 168;
      h += '<div style="position:absolute;left:96px;top:' + y + 'px;width:324px;height:156px;border-radius:12px;background:var(--surface);display:flex;align-items:center;padding:0 22px">' +
        '<span class="mono" style="font-size:24px;color:var(--soft);margin-right:16px">' + c.num + '</span><span style="font-size:26px;font-weight:600;line-height:32px">' + esc(c.ch) + '</span></div>';
      h += '<div style="position:absolute;left:' + x0 + 'px;top:' + y + 'px;width:' + W + 'px;height:156px">';
      c.p.forEach(function (p, pi) {
        var a = Math.max(p[1], 0), b = Math.min(p[1] + p[2], 150); if (b <= a) return;
        var st0 = 20 * 60 + p[1], en = st0 + p[2], hhmm = function (m) { m = m % 1440; return ('0' + Math.floor(m / 60)).slice(-2) + ':' + ('0' + m % 60).slice(-2); };
        h += K.gcell(sp, 'gc-' + ri + '-' + pi, { t: p[0], tm: hhmm(st0) + '–' + hhmm(en), pct: Math.round((S.GUIDE_NOW - p[1]) / p[2] * 100) }, a * ppm + 3, (b - a) * ppm - 6, !!p[3]);
      });
      h += '</div>';
    });
    /* the now line runs in the header only: across the cells it would strike through the titles */
    h += '<div style="position:absolute;left:' + nowX + 'px;top:' + (top + 2) + 'px;height:44px;width:4px;margin-left:-2px;border-radius:2px;background:var(--acc-text)"></div>';
    return h;
  };

  SCR.settings = function (sp) {
    var h = K.bar(sp, null), selTheme = sp.themeSel || 'aurora';
    h += pageHead(t('settings'), null, 140);
    var col = '<div style="position:absolute;left:96px;top:236px;width:1240px">';
    function sec(k, first) { return '<div style="font-size:24px;font-weight:600;letter-spacing:2px;text-transform:uppercase;color:var(--soft);line-height:32px;margin:' + (first ? 0 : 26) + 'px 0 14px">' + esc(t(k)) + '</div>'; }
    col += sec('appearance', true) + '<div class="fo-prow"><div class="pills">' +
      ['aurora', 'midnight', 'noir', 'graphite'].map(function (k) { var c = S.THEMES[k]; return K.pill(sp, 'theme-' + k, k.charAt(0).toUpperCase() + k.slice(1), k === selTheme, 'linear-gradient(135deg,' + c.accent + ' 50%,' + c.bg + ' 50%)'); }).join('') + '</div></div>';
    col += sec('language') + '<div class="fo-prow"><div class="pills">' + K.pill(sp, 'lang-fo', 'Føroyskt', true) + K.pill(sp, 'lang-da', 'Dansk', false) + K.pill(sp, 'lang-en', 'English', false) + '</div></div>';
    col += sec('playback') + K.trow(sp, 'set-autoplay', t('autoplay'), true) + '<div style="height:16px"></div>' + K.trow(sp, 'set-still', t('stillWatching'), false);
    col += sec('account') + '<div style="font-size:28px;color:var(--soft);line-height:38px;margin-bottom:12px">' + esc(t('signedIn', { name: S.VIEWER.name })) + ' · ' + esc(S.HOST) + '</div>' +
      '<div style="display:flex">' + '<div style="width:600px">' + K.orow(sp, 'set-pw', t('pwChange')) + '</div><div style="width:16px"></div><div style="width:600px">' + K.orow(sp, 'set-signout', t('signOut')) + '</div></div>';
    h += col + '</div>';
    if (sp.dialog) {
      h += '<div class="fo-scrim"><div class="fo-dialog"><div class="h">' + esc(t('signOutTitle')) + '</div><div class="b">' + esc(t('signOutBody')) + '</div><div class="acts">' +
        K.btn(sp, 'dlg-stay', t('signOutStay'), 'quiet') + K.btn(sp, 'dlg-out', t('signOut'), 'danger') + '</div></div></div>';
    }
    return h;
  };

  SCR.profiles = function (sp) {
    var h = '<div style="position:absolute;left:0;right:0;top:250px;text-align:center"><div class="hd" style="font-size:72px;line-height:80px">' + esc(t('who')) + '</div></div>';
    h += '<div style="position:absolute;left:0;right:0;top:440px;display:flex;justify-content:center">';
    S.PROFILES.forEach(function (p, i) { h += '<div style="margin:0 36px">' + K.face(sp, 'prof-' + i, 'prof', p.name, null, p.color) + '</div>'; });
    h += '<div style="margin:0 36px;width:260px;display:flex;flex-direction:column;align-items:center"><div class="fo-btn g-ctl quiet' + F(sp, 'prof-add') + '" style="width:192px;height:192px;border-radius:50%;padding:0;font-size:80px;font-weight:300">+</div></div>';
    return h + '</div>';
  };

  SCR.signin = function (sp) {
    var h = '<div style="position:absolute;left:0;right:0;top:110px;display:flex;justify-content:center"><div style="width:1040px;padding:64px 72px;border-radius:36px;background:var(--surface)">' +
      '<div class="hd" style="font-size:56px;line-height:64px">' + esc(t('signInTitle')) + '</div>' +
      '<div style="font-size:28px;color:var(--soft);line-height:40px;margin:10px 0 40px">' + esc(t('signInSub')) + '</div>' +
      '<div class="fo-label">' + esc(t('username')) + '</div>' + K.field(sp, 'si-user', sp.typed, t('username')) +
      '<div class="fo-label" style="margin-top:28px">' + esc(t('password')) + '</div>' + K.field(sp, 'si-pw', sp.pw ? 'x' : '', t('password'), { pw: true }) +
      '<div style="margin-top:44px;display:flex">' + K.btn(sp, 'si-go', t('signInTitle'), 'pri', null, 'wide') + '</div>' +
      '<div class="mono" style="font-size:22px;color:var(--soft);margin-top:28px;line-height:30px;text-align:center">' + esc(S.HOST) + '</div></div></div>';
    return h;
  };

  SCR.apps = function (sp) {
    var h = K.bar(sp, 'apps');
    h += pageHead(t('appsTitle'), t('appsSub'), 140);
    var gap = (1728 - 4 * 400) / 3;
    S.APPS.forEach(function (a, i) {
      var c = i % 4, r = Math.floor(i / 4);
      h += '<div style="position:absolute;left:' + (96 + c * (400 + gap)).toFixed(1) + 'px;top:' + (350 + r * 370) + 'px">' + K.tile(sp, 'app-' + i, 'app', a.n, null, { bg: a.g, wm: a.n.length > 12 ? '⚙' : a.n, pin: a.pin }) + '</div>';
    });
    return h;
  };

  SCR.series = function (sp) {
    var h = '<div style="position:absolute;left:0;top:0;right:0;height:300px;background:' + R.grad('Nordvest hero') + ';opacity:.35"></div><div style="position:absolute;left:0;top:0;right:0;height:300px;background:linear-gradient(0deg, var(--bg) 10%, rgba(var(--bg-rgb),.4))"></div>';
    h += '<div class="hd" style="position:absolute;left:96px;top:56px;font-size:40px;line-height:48px">' + esc(t('episodes')) + '</div>';
    h += track(130, [K.spill(sp, 'season-0', t('season') + ' 1', false, true), K.spill(sp, 'season-1', t('season') + ' 2', true), K.spill(sp, 'season-2', t('season') + ' 3', false),
      '<div style="width:2px;height:68px;background:rgba(var(--fg-rgb),.18);margin:0 8px"></div>', K.spill(sp, 'season-sh', t('shuffle'), false)], 24);
    /* the row has scrolled one card, as it does when the focus walks right: episode 2 rests on the gutter */
    h += track(256, S.EPISODES.slice(1).map(function (e, i) { return K.ep(sp, 'ep-' + (i + 1), e); }), 36);
    h += '<div class="hd" style="position:absolute;left:96px;top:' + 748 + 'px;font-size:40px;line-height:48px">' + esc(t('cast')) + '</div>';
    h += track(824, S.CAST.map(function (c, i) { return K.face(sp, 'cast-' + i, 'cast', c.n, c.r, R.grad(c.n)); }), 16);
    return h;
  };

  /* this round: four focus stops at once, so a control's fill and a picture's edge read side by side.
     A screen has one; the caption under the row says so. */
  SCR.system = function (sp) {
    var h = K.bar(sp, 'movies');
    var chips = S.GENRE_CHIPS.slice(0, 5).map(function (c, i) { return K.chip(sp, 'sys-chip-' + i, c.k ? t('all') : c.n, !!c.sel); });
    h += track(170, chips, 16);
    var items = S.SYSTEM_ROW.map(function (p, i) { return K.tile(sp, 'sys-p-' + i, 'poster', p, String(S.YEARS[p] || '')); });
    items.push(K.seeall(sp, 'sys-all', 24).replace('class="', 'class="edge-r '));
    h += track(320, items, 48);
    h += '<div style="position:absolute;right:96px;top:160px;display:flex;align-items:center">' + K.btn(sp, 'sys-btn2', t('trailer'), 'sec') + '<div style="width:24px"></div>' + K.btn(sp, 'sys-btn', t('play'), 'pri', 'play', 'edge-r') + '</div>';
    h += '<div class="fo-note">Five stops in focus at once, for comparison only — a screen holds one.</div>';
    return h;
  };

  /* ---- a frame ------------------------------------------------------------------------------------ */
  K.frame = function (sp) {
    return '<div class="fo-frame sf-tv still ' + (sp.pic === 'a' ? 'pa' : sp.pic === 'e' ? 'pe' : 'pb') + (sp.floor ? ' floor' : '') + (sp.dir ? ' d-' + sp.dir + (S.FIXED_THEMES.indexOf(sp.skin) >= 0 ? ' fixed-on' : '') : '') + '" id="' + sp.id + '" style="' + K.vars(sp.skin) + K.rest(sp.rest) + '">' + SCR[sp.scr](sp) + '</div>';
  };
  K.screen = function (sp) { return SCR[sp.scr](sp); };

  /* ================================================================================================
     THE SHEET — every kind, four states. A picture kind's states are: at rest · a · b.
     ================================================================================================ */
  var ON = { f: 'x' };   /* a spec whose focus is the sample's name */
  function S_(state) { return state === 'focus' || state === 'selFocus' || state === 'a' || state === 'b' ? ON : {}; }
  var CONT = S.CONTINUE[0];
  K.sample = function (kind, state, extra, single) {
    var sp = S_(state), on = state === 'sel' || state === 'selFocus', x = extra || '';
    function wrap(h) { return x ? h.replace('class="', 'class="' + x + ' ') : h; }
    switch (kind) {
      case 'primary': return wrap(K.btn(sp, 'x', t('play'), 'pri', 'play'));
      case 'secondary': return wrap(K.btn(sp, 'x', t('trailer'), 'sec'));
      case 'danger': return wrap(K.btn(sp, 'x', t('signOut'), 'danger'));
      case 'icon': return wrap(K.ib(sp, 'x', 'search'));
      case 'link': return wrap(K.link(sp, 'x', t('clear')));
      case 'hero': return '<div class="on-pic" style="padding:32px 36px;border-radius:24px;background:linear-gradient(90deg, rgba(10,12,19,.7), rgba(10,12,19,.2)), ' + R.grad('Nordvest hero') + ';display:flex">' + K.btn(sp, 'x', t('shuffle'), 'sec', 'shuffle') + '</div>';   /* the secondary: the primary on a picture is in every title-page frame */
      case 'chip': return wrap(K.chip(sp, 'x', 'Drama', on));
      case 'gchip': return wrap(K.gchip(sp, 'x', 'Crime', false));
      case 'season': return wrap(K.spill(sp, 'x', t('season') + ' 2', on));
      case 'tab': return wrap(K.tab(sp, 'x', t('movies'), on));
      case 'seg': return '<div class="fo-segs">' + wrap(K.seg(sp, 'x', t('coming'), on)) + '</div>';
      case 'date': return wrap(K.date(sp, 'x', S.STRIP[2]));
      case 'row': return '<div style="width:600px;padding:20px;border-radius:32px;background:var(--surface)">' + wrap(K.row(sp, 'x', 'Føroyskt', 'Mál', on)) + '</div>';
      case 'switch': return '<div style="zoom:.5;width:640px">' + wrap(K.trow(sp, 'x', t('autoplay'), true)) + '<div style="height:12px"></div>' + K.trow(single ? {} : sp, 'x', t('stillWatching'), false) + '</div>';
      case 'pills': return wrap(K.pill(sp, 'x', 'Midnight', on, 'linear-gradient(135deg,#19d6c6 50%,#04101a 50%)'));
      case 'opens': return '<div style="width:480px">' + wrap(K.orow(sp, 'x', t('signOut'))) + '</div>';
      case 'field': return '<div style="width:440px">' + wrap(K.field(sp, 'x', state === 'rest' ? '' : 'eyd', t('username'))) + '</div>';
      case 'search': return '<div style="width:440px">' + wrap(K.field(sp, 'x', 'Nordv', '', { search: true })) + '</div>';
      case 'poster': return wrap(K.tile(sp, 'x', 'poster', 'Arvur', '2023'));
      case 'land': return '<div style="zoom:.66">' + wrap(K.tile(sp, 'x', 'land', CONT.t, t('minLeft', { n: CONT.left }), { pct: CONT.pct, cap: CONT.t + ' · ' + CONT.sub })) + '</div>';
      case 'square': return '<div style="zoom:.8">' + wrap(K.tile(sp, 'x', 'square', 'Havets Fólk', 'Documentary')) + '</div>';
      case 'seeall': return wrap(K.seeall(sp, 'x', 24));
      case 'episode': return '<div style="zoom:.6">' + wrap(K.ep(sp, 'x', S.EPISODES[2])) + '</div>';
      case 'cast': return wrap(K.face(sp, 'x', 'cast', S.CAST[0].n, S.CAST[0].r, R.grad(S.CAST[0].n)));
      case 'avatar': return '<div style="zoom:.8">' + wrap(K.face(sp, 'x', 'prof', S.VIEWER.name, null, S.VIEWER.color)) + '</div>';
      case 'baravatar': return wrap(K.av(sp, 'x', S.VIEWER));
      case 'channel': return '<div style="zoom:.8">' + wrap(K.chan(sp, 'x', S.GUIDE[1])) + '</div>';
      case 'studio': return '<div style="zoom:.8">' + wrap(K.studio(sp, 'x', S.STUDIOS[0])) + '</div>';
      case 'genre': return '<div style="zoom:.8">' + wrap(K.genre(sp, 'x', 'Crime')) + '</div>';
      case 'app': return '<div style="zoom:.8">' + wrap(K.tile(sp, 'x', 'app', 'Varpið', null, { bg: S.APPS[1].g, wm: 'Varpið', pin: true })) + '</div>';
      case 'upcoming': return '<div style="zoom:.66">' + wrap(K.tile(sp, 'x', 'upc', 'Arvur', 'S2 E1 · Nýggj Spor · 20:30')) + '</div>';
      case 'guide': return '<div style="zoom:.58;position:relative;width:560px;height:156px">' +
        K.gcell({}, 'y', { t: 'Kvøldnýtíðindi', tm: '20:00–20:30', pct: 47 }, 0, 270, true) +
        K.gcell(sp, 'x', { t: 'Weather & Seas', tm: '20:30–21:00' }, 276, 270, false) + '</div>';
      case 'synopsis': return '<div style="width:620px;padding-left:24px">' + wrap(K.syn(sp, 'x', 'Divers find more than the wreck they were paid to forget.')) + '</div>';
      case 'dialog': return '<div style="zoom:.62;display:flex">' + wrap(K.btn(sp, 'x', t('signOutStay'), 'quiet')) + '<div style="width:20px"></div>' + K.btn({}, 'y', t('signOut'), 'danger') + '</div>';
    }
    return '';
  };

  /* the sheet's pages: the six groups, pictures split in two */
  K.SHEETS = (function () {
    var out = [];
    S.GROUPS.forEach(function (g) {
      var kinds = S.RULE.filter(function (r) { return r.group === g.id; });
      if (g.id === 'pics') {
        var pics = kinds.filter(function (r) { return r.pic; }), cards = kinds.filter(function (r) { return !r.pic; });
        out.push({ id: 'pictures', title: 'Pictures — the two answers', kinds: pics, pic: true });
        out.push({ id: 'cards', title: 'Cards that have a face', kinds: cards });
      } else out.push({ id: g.id, title: g.title, kinds: kinds });
    });
    return out;
  })();

  function growLabel(r) { return { pic: 'grows 1.10', ctl: 'grows 1.05', row: 'does not grow' }[r.grow]; }
  K.sheet = function (i) {
    var pg = K.SHEETS[i], h = '<div class="fo-sheet" id="sheet-' + ('0' + (i + 1)).slice(-2) + '-' + pg.id + '" style="' + K.vars('aurora') + K.rest() + '">';
    h += '<div class="sh-h">' + esc(pg.title) + '</div><div class="sh-sub">' + (pg.pic
      ? 'A picture has no face to turn white. <b>a</b> · one 3 dp white line flush inside the picture\'s own edge, no gap, no glow. <b>b</b> · the picture lifts on a shadow and its label becomes a white plate with dark text — no line anywhere. Both grow 1.10.'
      : 'At rest · in focus · selected · selected and in focus. In focus the face turns white and the label dark; nothing is drawn round it. A dash: the kind has no selected state.') + '</div>';
    h += '<div class="sh-tab' + (pg.pic ? ' pics' : '') + '"><div class="sh-r hd2"><div class="sh-k"></div>' +
      (pg.pic ? '<div class="sh-c">At rest</div><div class="sh-c">a · white edge</div><div class="sh-c">b · white caption</div>'
              : '<div class="sh-c">At rest</div><div class="sh-c">In focus</div><div class="sh-c">Selected</div><div class="sh-c">Selected, in focus</div>') + '</div>';
    pg.kinds.forEach(function (r) {
      h += '<div class="sh-r"><div class="sh-k"><div class="nm">' + esc(r.name) + '</div><div class="gw">' + growLabel(r) + ' · today ' + esc(r.today) + '</div></div>';
      if (pg.pic) {
        h += '<div class="sh-c">' + K.sample(r.id, 'rest') + '</div><div class="sh-c pa">' + K.sample(r.id, 'a') + '</div><div class="sh-c pb">' + K.sample(r.id, 'b') + '</div>';
      } else {
        h += '<div class="sh-c">' + K.sample(r.id, 'rest') + '</div><div class="sh-c pb">' + K.sample(r.id, 'focus') + '</div>';
        h += r.sel ? '<div class="sh-c">' + K.sample(r.id, 'sel') + '</div><div class="sh-c pb">' + K.sample(r.id, 'selFocus') + '</div>' : '<div class="sh-c empty"></div><div class="sh-c empty"></div>';
      }
      h += '</div>';
    });
    return h + '</div></div>';
  };

  /* ---- the today strip ------------------------------------------------------------------------- */
  K.today = function () {
    var h = '<div class="fo-sheet" id="today-01-before-after" style="' + K.vars('aurora') + '"><div class="sh-h">Today, and after the rule</div>' +
      '<div class="sh-sub">Six kinds, aurora, as the Kotlin draws them now and as the rule draws them. The middle column is what ships.</div>' +
      '<div class="sh-tab td-row"><div class="sh-r hd2"><div class="sh-k"></div><div class="sh-c">At rest</div><div class="sh-c">In focus, today</div><div class="sh-c">In focus, the rule</div></div>';
    S.TODAY.forEach(function (k) {
      var restSel = k.id === 'chip' ? 'sel' : 'rest', after = k.id === 'chip' ? 'selFocus' : (k.id === 'poster' || k.id === 'baravatar' ? 'b' : 'focus');
      var rest = K.sample(k.id, restSel), tdRest = k.id === 'chip' ? K.sample(k.id, 'sel', 'td-rest') : k.id === 'secondary' ? K.sample(k.id, 'rest', 'td-rest') : rest;
      var today = K.sample(k.id, k.id === 'chip' ? 'sel' : 'rest', 'td');
      h += '<div class="sh-r"><div class="sh-k"><div class="nm">' + esc(k.name) + '</div><div class="why">' + esc(k.today) + '</div><div class="wh">' + esc(k.where) + '</div></div>' +
        '<div class="sh-c">' + tdRest + '</div><div class="sh-c">' + today + '</div><div class="sh-c pb">' + K.sample(k.id, after, '', true) + '</div></div>';
    });
    return h + '</div></div>';
  };

  window.FOKit = K;
})();
