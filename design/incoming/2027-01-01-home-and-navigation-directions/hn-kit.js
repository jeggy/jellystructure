/* ================================================================================================
   hn-kit.js — builds every frame of the round from hn-data.js. No literal title, count or string.

   K.FRAMES        every frame, in order; `id` is the PNG's name (render-design.sh --all .fr, with
                   --prefix home-and-navigation-directions-): <today|A|B|C>-<nn>-<state>
   K.frame(spec)   one 1920×1080 TV screen
       dir     'today' | 'A' | 'B' | 'C'
       state   'open' | 'cw2' | 'deep' | 'nav' | 'movies' | 'discover' | 'profile' | 'music'
               | 'fresh' (a new viewer) | 'back' | 'loading'
       skin    'aurora' | 'noir'        floor   the Samsung floor (Samsung's nav set, no motion)
       s85     Screen scale 85 %        note    a design note drawn on the frame

   Everything that takes focus carries `.fx` (a control) or `.tile` (a picture); `.focused` on it is
   the whole of focus, drawn by the FOCUS block of hn-round.css and nowhere else.

   HOME IS A LIST OF BANDS, laid out top to bottom from the server's order, and the frame scrolls it
   so the focused band's title sits where the direction keeps it. How many rows fit is therefore
   measured, not drawn by hand.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.HN, K = {}, T = S.t;
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }

  /* ---- icons: 24-box, round 2.2 stroke -------------------------------------------------------- */
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var sf = ' viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"';
  var I = {
    play:     '<svg' + sf + '><path d="M7 4.5v15l12.5-7.5z"/></svg>',
    info:     '<svg' + st + '><circle cx="12" cy="12" r="9"/><path d="M12 11v6"/><circle cx="12" cy="7.6" r=".6" fill="currentColor"/></svg>',
    search:   '<svg' + st + '><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/></svg>',
    home:     '<svg' + st + '><path d="M4 11l8-6.5 8 6.5"/><path d="M6 9.5V20h12V9.5"/></svg>',
    movies:   '<svg' + st + '><rect x="3.5" y="4.5" width="17" height="15" rx="2.5"/><path d="M8 4.5v15M16 4.5v15M3.5 9h4.5M3.5 15h4.5M16 9h4.5M16 15h4.5"/></svg>',
    series:   '<svg' + st + '><rect x="3" y="6" width="18" height="12.5" rx="2.5"/><path d="M8.5 21h7M9 2.8l3 3 3-3"/></svg>',
    mylist:   '<svg' + st + '><path d="M6.5 3.5h11v17l-5.5-4-5.5 4z"/></svg>',
    discover: '<svg' + st + '><circle cx="12" cy="12" r="9"/><path d="M15.5 8.5l-2 5-5 2 2-5z"/></svg>',
    switchp:  '<svg' + st + '><circle cx="9" cy="8.5" r="3.5"/><path d="M3 19.5a6 6 0 0 1 12 0"/><path d="M17 8h4M19 6v4"/></svg>',
    settings: '<svg' + st + '><circle cx="12" cy="12" r="3"/><path d="M12 2.8v2.4M12 18.8v2.4M21.2 12h-2.4M5.2 12H2.8M18.5 5.5l-1.7 1.7M7.2 16.8l-1.7 1.7M18.5 18.5l-1.7-1.7M7.2 7.2 5.5 5.5"/></svg>',
    signout:  '<svg' + st + '><path d="M14 4.5h4.5v15H14"/><path d="M10 8l-4 4 4 4M6 12h9"/></svg>',
    chevD:    '<svg' + st + '><path d="M6 9.5l6 6 6-6"/></svg>'
  };
  function eq() { return '<span class="eq" aria-hidden="true"><i></i><i></i><i></i></span>'; }

  /* ---- colour per frame ----------------------------------------------------------------------- */
  function rgb(hex) { var n = parseInt(hex.slice(1), 16); return [n >> 16 & 255, n >> 8 & 255, n & 255].join(','); }
  function vars(spec) {
    var k = S.SKIN[spec.skin || 'aurora'];
    return '--ac:' + k.ac + ';--ac-rgb:' + rgb(k.ac) + ';--ring:' + k.ring + ';--dim:' + k.dim + ';--on-dim:' + k.onDim + ';--bg-rgb:' + k.bg + ';';
  }
  function f(spec, id) { return spec.focus === id ? ' focused' : ''; }

  /* ---- a title: logo stand-in, meta line, synopsis -------------------------------------------- */
  function logo(t, small) {
    var w = t.title.split(' ');
    var top = w.length > 1 ? w.slice(0, -1).join(' ') : '', last = w[w.length - 1];
    return '<h1 class="hlogo' + (top ? '' : ' one') + (small ? ' sm' : '') + '" role="img" aria-label="' + esc(t.title) + '">'
      + (top ? '<i>' + esc(top.toUpperCase()) + '</i>' : '') + '<b>' + esc(last) + '</b></h1>';
  }
  function sep() { return '<span class="hsep" aria-hidden="true">·</span>'; }
  function meta(t) {
    var p = [];
    if (t.year) p.push('<span class="pc">' + t.year + '</span>');
    if (t.rating) p.push('<span class="pc"><span class="age">' + esc(t.rating) + '</span></span>');
    var g = S.genresFor(t).slice(0, 2); if (g.length) p.push('<span class="pc">' + esc(g.join(', ')) + '</span>');
    if (t.badge && /4K|HDR/.test(t.badge)) p.push('<span class="pc"><span class="q">' + esc(t.badge) + '</span></span>');
    return '<div class="meta">' + p.join(sep()) + '</div>';
  }
  function syn(t) { var s = S.synFor(t); return s ? '<p class="syn">' + esc(s) + '</p>' : ''; }
  function inCW(t, spec) { if (spec && spec.state === 'fresh') return null; for (var i = 0; i < S.continueItems.length; i++) if (S.continueItems[i].title === t.title) return S.continueItems[i]; return null; }

  /* ---- pictures --------------------------------------------------------------------------------- */
  function scene(t, extra) { return '<div class="scene' + (extra ? ' ' + extra : '') + '" style="background:' + t.grad + '"></div>'; }

  /* ================================================================================================
     TILES
     ================================================================================================ */
  function cap(spec, a, b, nx) {
    return '<div class="cap"><div class="hct">' + esc(a) + '</div>' + (b ? '<div class="cm' + (nx ? ' nx' : '') + '">' + esc(b) + '</div>' : '') + '</div>';
  }
  function poster(spec, t, id) {
    var today = spec.dir === 'today';
    var g = S.genresFor(t)[0];
    return '<div class="ht hposter' + f(spec, id) + '" role="button" aria-label="' + esc(t.title) + '">'
      + '<div class="hp" style="width:' + S.POSTER[0] + 'px;height:' + S.POSTER[1] + 'px;background:' + t.grad + '"><span class="hpt">' + esc(t.title) + '</span>'
      + (t.badge ? '<span class="bdg">' + esc(t.badge) + '</span>' : '') + '</div>'
      + cap(spec, t.title, today ? '' : [t.year, g].filter(Boolean).join(' · ')) + '</div>';
  }
  function cwTile(spec, c, id) {
    var today = spec.dir === 'today', line = S.epLine(c.ep);
    if (c.next && !today) line = T('next_up') + ' · ' + line.replace(/ · .*$/, '');
    return '<div class="ht hland' + f(spec, id) + '" role="button" aria-label="' + esc(c.title) + '">'
      + '<div class="hp" style="width:' + S.LAND[0] + 'px;height:' + S.LAND[1] + 'px;background:' + c.grad + '"><span class="hpt">' + esc(c.title) + '</span>'
      + (c.pct > 0 ? '<span class="pg"><i style="width:' + c.pct + '%"></i></span>' : '') + '</div>'
      + cap(spec, c.title, line, c.next && !today) + '</div>';
  }
  function chanTile(spec, s, id) {
    return '<div class="ht chan' + f(spec, id) + '" role="button" aria-label="' + esc(s.name) + '">'
      + '<div class="hp" style="width:' + S.CHAN[0] + 'px;height:' + S.CHAN[1] + 'px;background:' + s.bg + '"><span class="hwm">' + s.wm + '</span></div></div>';
  }
  function liveTile(spec, x, id) {
    var L = window.LiveTV, p = x.now;
    return '<div class="ht hland hlive' + f(spec, id) + '" role="button" aria-label="' + esc(x.ch.name + ', ' + p.title) + '">'
      + '<div class="hp" style="width:' + S.LAND[0] + 'px;height:' + S.LAND[1] + 'px;background:' + x.ch.grad + '"><span class="chp">' + esc(x.ch.name) + '</span>'
      + '<span class="hpt">' + esc(p.title) + '</span><span class="pg"><i style="width:' + L.pct(p).toFixed(0) + '%"></i></span></div>'
      + cap(spec, p.title, x.ch.name + ' · ' + L.fmt(p.start) + '–' + L.fmt(p.end)) + '</div>';
  }
  function heroTile(spec, t, id) {   // C: the hero picks as a row
    return '<div class="ht hland' + f(spec, id) + '" role="button" aria-label="' + esc(t.title) + '">'
      + '<div class="hp" style="width:' + S.LAND[0] + 'px;height:' + S.LAND[1] + 'px;background:' + t.grad + '"><span class="hpt">' + esc(t.title) + '</span>'
      + (t.badge ? '<span class="rib">' + esc(t.badge) + '</span>' : '') + '</div></div>';
  }

  /* ================================================================================================
     HOME AS BANDS — the server's order: [hero] · channels · Continue Watching · On now
     (config.livetv.position 'after-continue') · the poster rows. C puts the hero picks in a row on top.
     ================================================================================================ */
  function capH(spec) { return spec.dir === 'C' ? 0 : spec.dir === 'today' ? 98 : 86; }
  function bands(spec) {
    var b = [], fresh = spec.state === 'fresh', ch = capH(spec);
    if (spec.dir === 'C') b.push({ k: 'featured', title: T('featured'), pic: S.LAND[1], items: S.hero, tile: heroTile });
    if (!fresh) {
      b.push({ k: 'channels', title: '', pic: S.CHAN[1], items: S.channels, tile: chanTile, nocap: true });
      b.push({ k: 'continue', title: T('row_continue'), pic: S.LAND[1], items: S.continueItems, tile: cwTile });
      b.push({ k: 'onnow', title: T('on_now'), pic: S.LAND[1], items: S.onNow, tile: liveTile });
    }
    S.posterRows.forEach(function (r) { b.push({ k: r.id, title: r.title, pic: S.POSTER[1], items: r.items, tile: poster }); });
    b.forEach(function (x) { x.h = (x.title ? 62 : 0) + x.pic + (x.nocap ? 0 : ch); });
    return b;
  }
  function bandHtml(spec, x, y) {
    var h = '<div class="band" data-band="' + x.k + '" style="top:' + y + 'px">';
    if (x.title) h += '<div class="hrt"><h2>' + esc(x.title) + '</h2></div>';
    h += '<div class="hrow">';
    x.items.slice(0, 7).forEach(function (it, i) { h += x.tile(spec, it, 'tile:' + x.k + ':' + i); });
    return h + '</div></div>';
  }
  /* where the focused band's title sits after a scroll: under the Slim bar (today, A); at the top (B);
     under the picture (C) */
  var PIN = { today: 96 + 34, A: 96 + 34, B: 64, C: 516 };

  function homeLayout(spec, H) {
    var bs = bands(spec), y, top, i;
    var focusBand = null;
    if (spec.focus && spec.focus.indexOf('tile:') === 0) focusBand = spec.focus.split(':')[1];
    var scrolledDeep = spec.scrollBand || null;
    var pinBand = scrolledDeep || focusBand;
    // stack
    y = spec.dir === 'C' ? PIN.C : H + 10;
    bs.forEach(function (x) { x.y = y; y += x.h + S.ROW_GAP; });
    var scroll = 0;
    if (pinBand) for (i = 0; i < bs.length; i++) if (bs[i].k === pinBand) {
      if (spec.dir === 'C') scroll = bs[i].y - PIN.C;
      else if (i > 0 || bs[i].y + bs[i].h > 1080) scroll = Math.max(0, bs[i].y - PIN[spec.dir]);
      top = i;
    }
    // the first band after the hero, with focus in it, scrolls only as far as the hero's foot needs
    return { bands: bs, scroll: scroll, focusIndex: top };
  }

  /* ================================================================================================
     THE BARS
     ================================================================================================ */
  function avatar() { return '<span class="av" style="background:' + S.VIEWER.color + '" role="img" aria-label="' + esc(S.VIEWER.name) + '">' + esc(S.VIEWER.initials) + '</span>'; }
  function todayBar(spec, slim) {
    var h = '<div class="bar td' + (slim ? ' slim' : '') + '"><div class="hbrand"><img src="../../ravilo/assets/brand/ravilo-mark.svg" alt=""><span>Ravilo</span></div><div class="tabs">';
    [['home', 'nav_home'], ['movies', 'nav_movies'], ['series', 'nav_series'], ['discover', 'nav_discover']].forEach(function (n) {
      h += '<span class="tab fx' + (n[0] === 'home' ? ' cur' : '') + f(spec, 'nav:' + n[0]) + '">' + esc(T(n[1])) + '</span>';
    });
    return h + '</div><div class="hr"><span class="ico fx' + f(spec, 'nav:search') + '" aria-label="' + esc(T('nav_search')) + '">' + I.search + '</span><span class="clk">' + S.CLOCK + '</span>' + avatar() + '</div></div>';
  }
  /* A and C: brand mark (not a stop) · Search · Home · Movies · Series · My List · Discover … [now playing] · clock · avatar */
  function newBar(spec, o) {
    var cur = o.cur || 'home';
    var h = '<div class="bar nb' + (o.slim ? ' slim' : '') + (o.over ? ' over' : '') + '"><div class="hbrand"><img src="../../ravilo/assets/brand/ravilo-mark.svg" alt=""></div><div class="tabs">';
    h += '<span class="ico srch fx' + f(spec, 'nav:search') + '" role="button" aria-label="' + esc(T('nav_search')) + '">' + I.search + '</span>';
    var items = [['home', 'nav_home'], ['movies', 'nav_movies'], ['series', 'nav_series'], ['mylist', 'nav_my_list']];
    if (!spec.floor) items.push(['discover', 'nav_discover']);
    items.forEach(function (n) { h += '<span class="tab fx' + (n[0] === cur ? ' cur' : '') + f(spec, 'nav:' + n[0]) + '">' + esc(T(n[1])) + '</span>'; });
    h += '</div><div class="hr">';
    if (spec.state === 'music') h += '<span class="npill fx' + f(spec, 'nav:np') + '">' + eq() + esc(T('now_playing')) + '</span>';
    return h + '<span class="clk">' + S.CLOCK + '</span><span class="fx" style="border-radius:50%">' + avatar() + '</span></div></div>';
  }
  /* B: the rail. Collapsed: icons; open: icons and words, the page behind a scrim */
  function railNav(spec, o) {
    var cur = o.cur || 'home', open = !!o.open;
    var items = [['search', 'nav_search', I.search], ['home', 'nav_home', I.home], ['movies', 'nav_movies', I.movies], ['series', 'nav_series', I.series],
      ['mylist', 'nav_my_list', I.mylist]];
    if (!spec.floor) items.push(['discover', 'nav_discover', I.discover]);
    var h = (open ? '<div class="rail-dim"></div>' : '') + '<nav class="rail-nav ' + (open ? 'hopen' : 'hrest') + '"><img class="hmark" src="../../ravilo/assets/brand/ravilo-mark.svg" alt=""><div class="items">';
    items.forEach(function (n) {
      h += '<div class="ri fx' + (n[0] === cur ? ' cur' : '') + f(spec, 'rail:' + n[0]) + '" role="button" aria-label="' + esc(T(n[1])) + '">' + n[2] + (open ? '<span>' + esc(T(n[1])) + '</span>' : '') + '</div>';
    });
    h += '</div><div class="foot">';
    if (spec.state === 'music') h += '<div class="ri np fx' + f(spec, 'rail:np') + '" role="button" aria-label="' + esc(T('now_playing')) + '">' + eq() + (open ? '<span>' + esc(T('now_playing')) + '</span>' : '') + '</div>';
    h += '<div class="ri hprof fx' + f(spec, 'rail:profile') + '" role="button" aria-label="' + esc(T('nav_profile')) + '">' + avatar() + (open ? '<span class="who">' + esc(S.VIEWER.name) + '<small>' + esc(T('nav_profile')) + '</small></span>' : '') + '</div>';
    return h + '</div></nav>';
  }
  function profileMenu(spec, style) {
    var rows = [['switchp', 'pm_switch'], ['settings', 'pm_settings'], ['signout', 'pm_sign_out']];
    var h = '<div class="panel" style="' + style + '" role="menu"><div class="who">' + avatar() + '<span>' + esc(S.VIEWER.name) + '</span></div>';
    rows.forEach(function (r, i) { h += '<div class="mrow fx' + f(spec, 'pm:' + i) + '" role="menuitem">' + I[r[0]] + '<span>' + esc(T(r[1])) + '</span></div>'; });
    return h + '</div>';
  }
  function shell(spec, o) {
    if (spec.dir === 'today') return todayBar(spec, o.slim);
    if (spec.dir === 'B') return '<div class="top-b"></div>' + railNav(spec, o) + '<div class="clock-b">' + S.CLOCK + '</div>';
    return newBar(spec, o);
  }

  /* ================================================================================================
     HEROES
     ================================================================================================ */
  function todayHero(spec, H, t) {
    var h = '<div class="band" style="top:0;height:' + H + 'px">' + scene(t) + '<div class="scrim tday"></div>';
    h += '<div class="td-hero" style="bottom:auto;top:' + (H - 420) + 'px">' + (t.badge ? '<span class="td-badge">' + esc(t.badge) + '</span>' : '')
      + '<div class="td-kick">' + esc(t.tagline) + '</div>' + logo(t, true)
      + '<div class="td-meta">' + t.year + ' · ' + esc(t.rating) + '</div><p class="td-syn">' + esc(S.synFor(t)) + '</p></div>';
    h += dots(spec, 'right:96px;top:' + (H - 60) + 'px', spec.focus === 'hero');
    return h + '</div>';
  }
  function dots(spec, pos, counting) {
    var h = '<div class="dots" style="' + pos + '" aria-hidden="true">';
    S.hero.forEach(function (_, i) { h += '<i' + (i === 0 ? ' class="cur"' : '') + '></i>'; });
    return h + '</div>';
  }
  function heroButtons(spec, t) {
    var c = inCW(t, spec), res = c && c.pct > 0;
    return '<div class="hacts"><div class="hbtn pri fx' + f(spec, 'hero-play') + '" role="button">' + I.play + '<span>' + esc(T(res ? 'resume' : 'play')) + '</span></div>'
      + '<div class="hbtn fx' + f(spec, 'hero-info') + '" role="button">' + I.info + '<span>' + esc(T('more_info')) + '</span></div></div>';
  }
  function leanHero(spec, H, t) {
    var h = '<div class="band" style="top:0;height:' + H + 'px">' + scene(t) + '<div class="scrim hhero"></div>';
    h += '<div class="hbody" style="top:' + (H - 40 - 432) + 'px">' + logo(t) + meta(t) + syn(t) + heroButtons(spec, t) + '</div>';
    h += dots(spec, 'right:96px;top:' + (H - 40 - 47) + 'px');
    return h + '</div>';
  }
  /* C: the top of Home is the focused title; before anything is focused, the first hero pick */
  function followTop(spec, t, c, loading) {
    var h = '<div class="band" style="top:0;left:0;right:0;height:100%">' + (loading ? '<div class="scene dim" style="background:' + loading.grad + '"></div>' : scene(t)) + '<div class="scrim follow"></div>';
    h += '<div class="hbody" style="top:128px;width:1000px">' + logo(t, true) + meta(t);
    if (c && c.pct > 0) h += '<div class="resline"><span class="bar"><i style="width:' + c.pct + '%"></i></span>' + esc(S.epLine(c.ep)) + '</div>';
    else if (c && c.next) h += '<div class="resline">' + esc(T('next_up') + ' · ' + S.epLine(c.ep).replace(/ · .*$/, '')) + '</div>';
    return h + syn(t) + '</div></div>';
  }

  /* ================================================================================================
     A HOME FRAME
     ================================================================================================ */
  function home(spec, W, H) {
    var heroH = Math.round(H * 0.56);
    var lay = homeLayout(spec, heroH), h = '', bs = lay.bands;
    var atTop = lay.scroll === 0;
    if (spec.dir === 'C') {
      // what the top shows: the focused tile's title (after the settle), or the first pick on opening
      var t = S.hero[0], c = null;
      if (spec.focus && spec.focus.indexOf('tile:') === 0) {
        var p = spec.focus.split(':'), band = bs.filter(function (x) { return x.k === p[1]; })[0], it = band.items[+p[2]];
        t = it.now ? { title: it.now.title, year: '', grad: it.ch.grad, tagline: it.ch.name } : it;
        if (band.k === 'continue') c = it;
      }
      if (spec.state === 'loading') {
        // focus has just moved one tile right: the words are the new title's, the picture still the last one's
        var row = bs.filter(function (x) { return x.k === 'new-movies'; })[0].items;
        h += followTop(spec, t, null, row[1]);
      } else h += followTop(spec, t, c);
      bs.forEach(function (x, i) { if (i >= lay.focusIndex || lay.focusIndex == null) h += bandHtml(spec, x, x.y - lay.scroll); });
      return h + newBar(spec, { slim: true, over: true });
    }
    if (atTop) h += spec.dir === 'today' ? todayHero(spec, heroH, S.hero[0]) : leanHero(spec, heroH, S.hero[0]);
    bs.forEach(function (x) { var y = x.y - lay.scroll; if (y < H && y + x.h > 0) h += bandHtml(spec, x, y); });
    var o = { slim: !atTop };
    if (spec.state === 'nav' && spec.dir === 'B') o.open = true;
    if (spec.state === 'profile' && spec.dir === 'B') o.open = true;
    h += shell(spec, o);
    return h;
  }

  /* ================================================================================================
     THE MOVIES PAGE and DISCOVER (Coming Soon)
     ================================================================================================ */
  function moviesPage(spec) {
    var h = '<div class="wash"></div>', cols = 5, top = -300;
    // the grid, scrolled so its second row is in view; the header has scrolled away with the first
    h += '<div class="pg-head" style="top:' + (top + 40) + 'px"><h1>' + esc(T('nav_movies')) + '</h1>'
      + ['f_genre', 'f_year', 'f_sort'].map(function (k) { return '<span class="chip fx">' + esc(T(k)) + I.chevD + '</span>'; }).join('') + '</div>';
    h += '<div class="hgrid" style="top:' + (top + 150) + 'px">';
    for (var r = 0; r < 3; r++) {
      h += '<div class="gr">';
      for (var c = 0; c < cols; c++) { var t = S.films[r * cols + c]; h += poster(spec, t, 'grid:' + r + ':' + c); }
      h += '</div>';
    }
    h += '</div>';
    return h + shell(spec, { slim: true, cur: 'movies' });
  }
  function discoverPage(spec) {
    var h = '<div class="wash"></div>', B = spec.dir === 'B';
    var top = B ? 48 : spec.dir === 'C' ? 130 : 150;
    h += '<div class="pg-head" style="top:' + top + 'px">';
    ['seg_coming', 'seg_networks', 'seg_studios', 'seg_genres', 'seg_request'].forEach(function (k, i) {
      h += '<span class="chip fx' + (i === 0 ? ' cur' : '') + f(spec, 'seg:' + i) + '">' + esc(T(k)) + '</span>';
    });
    h += '</div>';
    // every upcoming title in date order, three to a row; each caption carries its day
    var all = []; S.coming.forEach(function (d) { d.items.forEach(function (it) { all.push({ it: it, offset: d.offset }); }); });
    h += '<div class="hgrid" style="top:' + (top + 120) + 'px">';
    for (var r = 0; r * 3 < all.length && r < 2; r++) {
      h += '<div class="gr">';
      all.slice(r * 3, r * 3 + 3).forEach(function (x, i) {
        var it = x.it;
        var line = S.dayLabel(x.offset) + (it.ep ? ' · ' + S.epLine(it.ep) : '') + (it.time ? ' · ' + it.time : '');
        h += '<div class="ht hland' + f(spec, 'cs:' + r + ':' + i) + '" role="button"><div class="hp" style="width:' + S.LAND[0] + 'px;height:' + S.LAND[1] + 'px;background:' + it.grad + '"><span class="hpt">' + esc(it.title) + '</span>'
          + (it.progress ? '<span class="pg"><i style="width:' + it.progress + '%"></i></span>' : '') + '</div>' + cap(spec, it.title, line) + '</div>';
      });
      h += '</div>';
    }
    h += '</div>';
    return h + shell(spec, { slim: spec.dir === 'C', cur: 'discover' });
  }

  /* ================================================================================================
     ONE FRAME
     ================================================================================================ */
  K.frame = function (spec) {
    var W = spec.s85 ? 2259 : 1920, H = spec.s85 ? 1271 : 1080, h = '';
    var cls = 'fr dir-' + spec.dir + (spec.dir === 'today' ? ' td' : '') + (spec.floor ? ' floor' : '') + (spec.s85 ? ' s85' : '');
    h += '<div class="stg"><div class="wash"></div>';
    if (spec.state === 'movies') h += moviesPage(spec);
    else if (spec.state === 'discover') h += discoverPage(spec);
    else h += home(spec, W, H);
    if (spec.state === 'profile') {
      if (spec.dir === 'B') h += profileMenu(spec, 'left:540px;bottom:44px;width:560px');
      else h += profileMenu(spec, 'right:80px;top:128px;width:560px');
    }
    h += '</div>';
    if (spec.note) h += '<div class="note' + (spec.noteTop ? ' top' : '') + '">' + spec.note + '</div>';
    return '<section class="' + cls + '" id="' + spec.id + '" data-skin="' + (spec.skin || 'aurora') + '" style="' + vars(spec) + '">' + h + '</section>';
  };

  /* ================================================================================================
     THE FRAMES
     ================================================================================================ */
  var NOTES = {
    B01: '<b>NOTE</b> · The navigation\'s words show only while focus is in the rail: this hides the header while browsing, which the owner did not pick in the screen-scale round.',
    C01: '<b>NOTE</b> · About one row on screen (today ≈ 1.7). Tiles stay today\'s size; their captions move to the top of the screen. The hero picks are the first row.',
    A10: '<b>NOTE</b> · Back from the fourth row: the page glides to the top and focus lands on Play (today: on the hero). A second Back leaves Home, as today.',
    B10: '<b>NOTE</b> · Back from the fourth row: the page glides to the top, focus on Play. A second Back opens the rail on Home; a third leaves Home.',
    C10: '<b>NOTE</b> · Back from the fourth row: the rows glide back to the first, focus on its first tile, and the top shows that pick. A second Back leaves Home.',
    A12: '<b>NOTE</b> · Samsung floor: flex with margins, linear gradients, transform. No grid, blur, mask or backdrop-filter. Samsung has no Discover; the clock is new there.',
    B12: '<b>NOTE</b> · Samsung floor: the rail is flex with margins and a linear gradient; opening it is a width change with no animation. No Discover on Samsung.',
    C12: '<b>NOTE</b> · Samsung floor: the top is a crossfade of two gradient layers (opacity). No blur, mask or grid. No Discover on Samsung.',
    C14: '<b>NOTE</b> · Focus moved; the new backdrop has not arrived. The words change at once (after the 170 ms settle); the last picture stays, dimmed, until the new one fades in.',
    S85: '<b>NOTE</b> · Screen scale 85 %: layout ×0.85, text ×0.925.'
  };
  var STATES = [
    ['01', 'home-opened', 'open'], ['02', 'continue-second-tile', 'cw2'], ['03', 'deep-fourth-row', 'deep'], ['04', 'nav-on-movies', 'nav'],
    ['05', 'movies-page', 'movies'], ['06', 'discover-coming-soon', 'discover'], ['07', 'profile-open', 'profile'], ['08', 'music-playing', 'music'],
    ['09', 'new-viewer', 'fresh'], ['10', 'back-from-fourth-row', 'back']
  ];
  function focusFor(dir, state) {
    var firstHome = dir === 'C' ? 'tile:featured:0' : 'hero-play';
    switch (state) {
      case 'open': case 'music': case 'fresh': case 'back': return firstHome;
      case 'cw2': return 'tile:continue:1';
      case 'deep': return 'tile:new-movies:1';
      case 'nav': return dir === 'B' ? 'rail:movies' : 'nav:movies';
      case 'movies': return 'grid:1:2';
      case 'discover': return 'cs:0:0';
      case 'profile': return 'pm:0';
    }
  }
  var F = [
    { id: 'today-T1-home-opened', dir: 'today', state: 'open', focus: 'hero' },
    { id: 'today-T2-third-row', dir: 'today', state: 'deep', focus: 'tile:onnow:1' }
  ];
  ['A', 'B', 'C'].forEach(function (d) {
    STATES.forEach(function (s) {
      var spec = { id: d + '-' + s[0] + '-' + s[1], dir: d, state: s[2], focus: focusFor(d, s[2]) };
      if (d === 'B' && s[2] === 'nav') spec.scrollBand = 'new-movies';
      if (d === 'C' && s[0] === '01') spec.noteTop = true;
      var n = NOTES[d + s[0]]; if (n) spec.note = n;
      F.push(spec);
    });
    F.push({ id: d + '-11-noir', dir: d, state: 'open', focus: focusFor(d, 'open'), skin: 'noir' });
    F.push({ id: d + '-12-samsung-floor', dir: d, state: 'open', focus: focusFor(d, 'open'), floor: true, note: NOTES[d + '12'] });
    F.push({ id: d + '-13-scale-85', dir: d, state: 'open', focus: focusFor(d, 'open'), s85: true, note: NOTES.S85 });
  });
  F.push({ id: 'C-14-backdrop-loading', dir: 'C', state: 'loading', focus: 'tile:new-movies:2', note: NOTES.C14, noteTop: true });
  K.FRAMES = F;
  window.HNKit = K;
})();
