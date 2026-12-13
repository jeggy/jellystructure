/* ================================================================================================
   sr-kit.js — builds every frame from window.SR and nothing else.

   THE MARKUP IS THE SHIPPED MARKUP. Every element, class and attribute order below is copied from
   the production source or the mockup it specifies, so a picture here is the production layout and
   not a re-interpretation of it:

     the page, its groups and its D-pad order
                        ravilo-ui/src/commonMain/kotlin/dev/jellystructure/ravilo/ui/screens/
                        SearchScreen.kt  (the Column: title row + Clear, the 60 dp field, the
                        genres group, the People group, Recent searches, the count line, the
                        LazyVerticalGrid; `searchZoneBelow`/`searchZoneAbove` for the order)
     the request tile   .../screens/RequestScreen.kt (`RequestTile`, `requestSubline`,
                        `discoverStatusLabel`, `discoverStatusColor`)
     the shared tile    .../components/Tile.kt (POSTER_W 155 / POSTER_H 232, DESK_POSTER_W 138)
     the TV markup      design/ravilo/ravilo-app.js (`renderSearch`, `tile`, `buildGridRows`,
                        the app bar) over design/ravilo/ravilo.css
     the phone markup   design/ravilo/mobile/ravilo-phone.js (`renderSearch`, `tile`, `rowHTML`)
                        over design/ravilo/mobile/ravilo-phone.css
     the desktop shell  design/ravilo/desktop/ravilo-desktop.js (`sideHTML`, `header`, the `.po`
                        poster, `.pad`/`.rh`/`.grid`) over design/ravilo/desktop-directions.css

   WHAT EACH OPTION CHANGES — the whole of the Kotlin cost, in one place:

     A  the title grid is capped at two rows on the Search page and its last cell becomes a
        `See all titles` tile; the Request group is appended after it. Two changes to
        SearchScreen.kt: a cap on `items` and a new group below.
     B  the Request group is inserted between the People group and the title grid, and the title
        grid is untouched. One change: a new group, and one line in `searchZoneBelow`.
     C  exactly A with the cap at one row. No further difference of any kind — same markup, same
        classes, same strings; `SR.OPTIONS.c.titleRows` is the only thing that differs.

   SVG ids ARE MINTED FROM A COUNTER. A document here holds several frames and the app bar's
   jellyfish is a `url(#…)` paint server: PROCESS.md's trap is that Chromium will not resolve one
   defined inside a display:none subtree, and a duplicated id resolves to the FIRST match in the
   document. `uid()` below is why neither can happen. Frame ids are the PNG names and are set in
   frames.html.

   NO INTERACTIVITY, NO TIMERS, NO ANIMATION. Focus is the shipped `.focused` class, placed by the
   frame's own spec, because a D-pad has no hover and no `:focus-visible` (SKILL-house.md).
   ================================================================================================ */
(function () {
  'use strict';

  var S = window.SR;
  var lang = 'en';
  var n = 0;
  function uid(p) { n += 1; return 'sr-' + p + '-' + n; }
  function esc(s) { return String(s).replace(/[&<>"]/g, function (c) { return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]; }); }
  function t(key, vars) {
    var e = S.STR[key]; if (!e) return '«' + key + '»';
    var s = e[lang] || e.en;
    if (vars) Object.keys(vars).forEach(function (k) { s = s.split('{' + k + '}').join(vars[k]); });
    return s;
  }

  /* The status badge a request tile draws, or '' for the two statuses that draw none.
     RequestScreen.kt: DOWNLOADING appends the amount after a " · "; NOT_REQUESTED draws nothing. */
  function badge(e) {
    var b = S.BADGE[e.status];
    if (!b) return '';
    var words = b[lang] || b.en;
    if (e.status === 'downloading' && e.amount) words += ' · ' + e.amount;
    return '<div class="sr-badge" style="background:' + b.colour + 'eb">' + esc(words) + '</div>';
  }

  /* requestSubline: year  ·  genre  ·  ★rating, joined exactly as the Kotlin joins it. */
  function subline(e) {
    return [e.year, e.genre, e.rating ? '★' + e.rating : null]
      .filter(Boolean).join('  ·  ');
  }

  /* ==============================================================================================
     The TV — design/ravilo/ravilo.css
     ============================================================================================ */

  function tvMark() {
    var g = uid('jelly');
    return '<svg class="mark" viewBox="12 20 76 76" aria-hidden="true">'
      + '<defs><linearGradient id="' + g + '" x1="0" y1="0" x2="1" y2="1">'
      + '<stop offset="0" stop-color="var(--accent)"/><stop offset="1" stop-color="var(--accent-2)"/></linearGradient></defs>'
      + '<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#' + g + ')"/>'
      + '<g stroke="url(#' + g + ')" stroke-width="4.5" stroke-linecap="round" fill="none">'
      + '<path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/>'
      + '<path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/>'
      + '<path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/>'
      + '<path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/>'
      + '</g></svg>';
  }

  function tvAppbar(viewer) {
    return '<div class="appbar">'
      + '<div class="brand">' + tvMark() + '<span class="wm">Ravilo</span></div>'
      + '<div class="topnav">'
      +   '<div class="navitem">' + esc(t('nav_home')) + '</div>'
      +   '<div class="navitem">' + esc(t('nav_films')) + '</div>'
      +   '<div class="navitem">' + esc(t('nav_series')) + '</div>'
      +   '<div class="navitem">' + esc(t('nav_discover')) + '</div>'
      + '</div>'
      + '<div class="right">'
      +   '<div class="search-ic focused"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="7"></circle><line x1="16.5" y1="16.5" x2="21" y2="21"></line></svg></div>'
      +   '<div class="clock">20:14</div>'
      +   '<div class="avatar">' + esc(viewer.initials) + '</div>'
      + '</div></div>';
  }

  /* A library title's poster tile, as ravilo-app.js `tile()` draws it in a `.grid-row`. */
  function tvTitleTile(it, i, focused) {
    return '<div class="tile poster' + (focused ? ' focused' : '') + '">'
      + '<div class="art"><div class="grad" style="background:' + S.grad((i * 47 + 205) % 360) + '"></div>'
      +   '<div class="tt">' + esc(it.title) + '</div></div>'
      + '<div class="label">' + esc(it.title) + '</div>'
      + '<div class="sub">' + esc(it.year + ' · ' + it.genre) + '</div></div>';
  }

  /* The See all cell. `.tile.seeall` is ravilo.css's own component (line 724); the only thing this
     round adds is which words it carries. */
  function tvSeeAll(label, count, focused) {
    return '<div class="tile poster seeall' + (focused ? ' focused' : '') + '">'
      + '<div class="art"><div class="sa-ic">→</div><div class="sa-tx">' + esc(label) + '</div>'
      +   (count ? '<div class="sa-n">' + count + '</div>' : '') + '</div></div>';
  }

  /* A request tile: the shipped RequestTile. Same poster box as a library tile — deliberately, so
     the two groups' posters line up down the page; the LazyRow's own 155 dp tile would be narrower
     than the grid's cell and the groups would read as two unrelated pages. */
  function tvRequestTile(e, i, focused) {
    return '<div class="tile poster' + (focused ? ' focused' : '') + '">'
      + '<div class="art"><div class="grad" style="background:' + S.grad((i * 71 + 24) % 360) + '"></div>'
      +   '<div class="tt">' + esc(e.title) + '</div>' + badge(e) + '</div>'
      + '<div class="label">' + esc(e.title) + '</div>'
      + '<div class="sub">' + esc(subline(e)) + '</div></div>';
  }

  /* FR-4's failure: ONE line in the group's place, with Try again, and it never takes focus. */
  function tvFailure(focused) {
    return '<div class="sr-fail" data-zone="failure">'
      + '<span class="sr-fail-tx">' + esc(t('failed_line')) + '</span>'
      + '<span class="sr-fail-btn' + (focused ? ' focused' : '') + '">' + esc(t('try_again')) + '</span>'
      + '</div>';
  }

  function tvRequestGroup(query, state, focusIdx) {
    /* NO HEADING in the failed state, and the round changed this after looking at the picture.
       The first render drew "Available to request" directly over "Couldn't check what you can
       request." — the heading asserts the thing the line underneath says it could not establish,
       and at three metres the two read as one contradictory sentence. FR-4 asks for "one line in
       the group's place", and the group's place includes its heading: the line names its own
       subject, so the heading adds nothing but the contradiction. */
    if (state === 'failed') {
      return '<div class="crow sr-crow">' + tvFailure(false) + '</div>';
    }
    var r = S.requestRow(query, 'tv');
    if (!r.items.length) return '';
    var cells = r.items.map(function (e, i) { return tvRequestTile(e, i, focusIdx === i); }).join('');
    /* No count on the request group's See all cell, deliberately. `.tile.seeall`'s `.sa-n` means
       "this many MORE", which is what the title grid's capped cell carries; the request group's
       See all opens the request search screen, where the answer is however many that service
       returns for the query and never a number this page knows. The first render printed the
       group's own total there and it read as "4 more" beside four tiles that were all of them. */
    cells += tvSeeAll(t('see_all'), null, focusIdx === r.items.length);
    return '<div class="crow sr-crow"><div class="crow-head"><h2>' + esc(t('group')) + '</h2></div>'
      + '<div class="pgrid"><div class="grid-row" data-zone="request">' + cells + '</div></div></div>';
  }

  function tvTitleGroup(query, opt, focusRow) {
    var g = S.titleGrid(query, 'tv', opt);
    if (!g.items.length) return '';
    var rows = [], i;
    for (i = 0; i < g.items.length; i += g.cols) {
      var slice = g.items.slice(i, i + g.cols);
      var cells = slice.map(function (it, j) {
        return tvTitleTile(it, i + j, focusRow === (i / g.cols) && j === 0);
      }).join('');
      /* The See all titles cell closes the LAST capped row, so the grid stays rectangular. */
      if (g.truncated && i + g.cols >= g.items.length) cells += tvSeeAll(t('see_all_titles'), g.hidden, false);
      rows.push('<div class="grid-row" data-zone="titles">' + cells + '</div>');
    }
    return '<div class="pgrid">' + rows.join('') + '</div>';
  }

  /* The count line. DEB-5842 FR-4 + this spec's FR-4: "No results for …" shows only when the
     library's groups AND the Request group are all empty; a failure draws no count at all. */
  function tvCountLine(query, state) {
    var lib = (S.LIBRARY[query] || []).length;
    var req = S.requestRow(query, 'tv').total;
    /* The count is the LIBRARY's, and the library's groups are unaffected by a request-service
       failure (FR-2, FR-4) — so the count stays. The first render of this round blanked it on
       `failed`, which is DEB-5835 FR-4's rule for a failed LIBRARY search and not this one: here
       the library answered and only the request service did not. */
    if (lib) return esc(lib === 1 ? t('result_one') : t('results', { n: lib }));
    /* No library result. "No results for …" needs every group empty (FR-4) — a drawn failure line
       is not an empty Request group, and neither are request results. */
    if (state === 'failed' || req) return '';
    return esc(t('empty', { q: query }));
  }

  /* One TV frame. `spec` names the query, the option, the viewer, the state and where focus is. */
  function tvScreen(spec) {
    var viewer = S.VIEWERS[spec.viewer || 'anna'];
    var showRequest = viewer.mayRequest;
    var o = S.OPTIONS[spec.opt];
    var req = showRequest ? tvRequestGroup(spec.query, spec.state, spec.focus === 'tile' ? 0 : -1) : '';
    var titles = tvTitleGroup(spec.query, spec.opt, spec.focus === 'titles' ? 0 : -1);
    var body = o.requestAbove ? req + titles : titles + req;
    /* EVERY TV frame is drawn at its full page height with the 1080 fold marked, and not cropped
       to 1080. The first render of this round cropped them, and the crop hid the finding: at the
       TV's own tile size the Request group is BELOW the fold even when the library found three
       titles — the press that reaches it is also the press that scrolls it into view. A 1080 crop
       would have shown an empty page under the library's results and proved the opposite of what
       is true. The fold line is canvas; the product draws no such line. */
    /* The fold's LABEL sits in a canvas gutter beside the stage, not on it. The first render put
       it inside the stage at the right edge and it landed on top of the See all titles cell —
       canvas annotation covering the very thing the frame is about. The dashed line still crosses
       the picture, because the line is the information; the words are not. */
    return '<div class="sr-tv"><div class="sr-stage tall" data-skin="aurora">'
      + tvAppbar(viewer)
      + '<div class="sr-screen"><div class="searchscreen">'
      +   '<div class="gridhead"><h1>' + esc(t('search')) + '</h1>'
      +     '<span class="sr-clear">' + esc(t('clear')) + '</span></div>'
      +   '<div class="searchbar' + (spec.focus === 'field' ? ' focused' : '') + '">'
      +     '<span class="sic">⌕</span><span class="sq">' + esc(spec.query) + '<span class="sr-caret"></span></span></div>'
      +   '<div class="gridhead small sr-count"><h2>' + tvCountLine(spec.query, spec.state) + '</h2></div>'
      +   body
      +   '<div class="sr-end"></div>'
      + '</div></div>'
      + '<div class="sr-fold"></div>'
      + '</div><div class="sr-foldlab"><span>1080<br>THE FOLD</span></div></div>';
  }

  /* ==============================================================================================
     The phone — design/ravilo/mobile/ravilo-phone.css
     ============================================================================================ */

  function phoneTile(it, i) {
    return '<div class="tile"><div class="poster" style="background:' + S.grad((i * 47 + 205) % 360) + '">'
      + '<span class="ini">' + esc(it.title) + '</span></div>'
      + '<div class="tlabel">' + esc(it.title) + '</div>'
      + '<div class="tsub">' + esc(it.year + ' · ' + it.genre) + '</div></div>';
  }
  function phoneRequestTile(e, i) {
    return '<div class="tile"><div class="poster" style="background:' + S.grad((i * 71 + 24) % 360) + '">'
      + '<span class="ini">' + esc(e.title) + '</span>' + badge(e) + '</div>'
      + '<div class="tlabel">' + esc(e.title) + '</div>'
      + '<div class="tsub">' + esc(subline(e)) + '</div></div>';
  }
  function phoneSeeAll(label, count) {
    return '<div class="tile"><div class="poster sr-seeall"><span class="sa-ic">→</span>'
      + '<span class="sa-tx">' + esc(label) + '</span>'
      + (count ? '<span class="sa-n">' + count + '</span>' : '') + '</div></div>';
  }

  function phoneRequestGroup(query, state) {
    /* No heading in the failed state, for the reason tvRequestGroup gives. */
    if (state === 'failed') return tvFailure(false);
    var r = S.requestRow(query, 'phone');
    if (!r.items.length) return '';
    var cells = r.items.map(function (e, i) { return phoneRequestTile(e, i); }).join('')
      + phoneSeeAll(t('see_all'), null);
    return '<div class="sr-ph-head">' + esc(t('group')) + '</div>'
      + '<div class="txgrid">' + cells + '</div>';
  }

  function phoneScreen(spec) {
    var viewer = S.VIEWERS[spec.viewer || 'anna'];
    var o = S.OPTIONS[spec.opt];
    var g = S.titleGrid(spec.query, 'phone', spec.opt);
    var titles = g.items.length
      ? '<div class="txgrid">' + g.items.map(phoneTile).join('')
        + (g.truncated ? phoneSeeAll(t('see_all_titles'), g.hidden) : '') + '</div>'
      : '';
    var req = viewer.mayRequest ? phoneRequestGroup(spec.query, spec.state) : '';
    var body = o.requestAbove ? req + titles : titles + req;
    return '<div class="sr-phone" data-skin="aurora">'
      + '<div class="sr-ph-screen">'
      +   '<div class="statusbar"><span>9:41</span><span class="ic"></span></div>'
      +   '<div class="sr-ph-scroll">'
      +     '<div class="appbar"><div class="brand">' + tvMark() + '<span class="wm">Ravilo</span></div></div>'
      +     '<div class="srch"><div class="fld">'
      +       '<svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="M20.5 20.5l-4.2-4.2"/></svg>'
      +       '<span class="sr-ph-q">' + esc(spec.query) + '</span>'
      +       '<span class="clr">' + esc(t('clear')) + '</span></div></div>'
      +     '<div class="srchmeta">' + tvCountLine(spec.query, spec.state) + '</div>'
      +     body
      +     '<div style="height:30px"></div>'
      +   '</div>'
      +   '<nav class="sr-ph-nav"><b>' + esc(t('nav_home')) + '</b><b>' + esc(t('nav_library')) + '</b>'
      +     '<b class="on">' + esc(t('search')) + '</b><b>' + esc(t('nav_discover')) + '</b>'
      +     '<b>' + esc(t('nav_profile')) + '</b></nav>'
      + '</div></div>';
  }

  /* ==============================================================================================
     The desktop — design/ravilo/desktop-directions.css + desktop/ravilo-desktop.css
     R337: the window's search field is the SIDEBAR's, and the page has no field of its own
     (SearchScreen.kt `externalQuery`). The frame therefore draws the whole window, as the brief
     asks, and the query sits in `.sfield`.
     ============================================================================================ */

  function deskPoster(it, i, request) {
    var sub = request ? subline(it) : (it.year + ' · ' + it.genre);
    return '<div class="po"><div class="a" style="background:' + S.grad((i * (request ? 71 : 47) + (request ? 24 : 205)) % 360) + '">'
      + '<span style="position:relative">' + esc(it.title) + '</span>'
      + (request ? badge(it) : '') + '</div>'
      + '<div class="t">' + esc(it.title) + '</div><div class="s">' + esc(sub) + '</div></div>';
  }
  function deskSeeAll(label, count) {
    return '<div class="po"><div class="a sr-seeall"><span class="sa-ic">→</span>'
      + '<span class="sa-tx">' + esc(label) + '</span>'
      + (count ? '<span class="sa-n">' + count + '</span>' : '') + '</div></div>';
  }

  function deskScreen(spec) {
    var viewer = S.VIEWERS[spec.viewer || 'anna'];
    var o = S.OPTIONS[spec.opt];
    /* A computer's grid takes as many of its own 138 px tiles as fit (SearchScreen.kt's
       GridCells.Adaptive(138.dp)), so the row length is the window's, not a configured count.
       `.grid` in desktop-directions.css is the same rule: auto-fill, minmax(150px, 1fr). */
    var all = S.LIBRARY[spec.query] || [];
    var cap = o.titleRows ? o.titleRows * 6 : 0;
    var shown = cap && all.length > cap ? all.slice(0, cap - 1) : all;
    var trunc = shown.length < all.length;
    /* The library's count is a SECONDARY line, not a heading. SearchScreen.kt draws it at 13 sp in
       `colors.textSecondary` on a computer; the first render of this round put it in `.rh h4`,
       which is 18 px Space Grotesk 700 — the same weight and size as the Request group's heading,
       so "3 results" competed with "Available to request" as a peer. The library's results are the
       page's default content and have no heading of their own; only the Request group does. */
    var titles = shown.length
      ? '<div class="sr-desk-count">' + esc(t('results', { n: all.length })) + '</div>'
        + '<div class="grid">' + shown.map(function (it, i) { return deskPoster(it, i, false); }).join('')
        + (trunc ? deskSeeAll(t('see_all_titles'), all.length - shown.length) : '') + '</div>'
      : '';
    var req = '';
    if (viewer.mayRequest) {
      /* No heading in the failed state, for the reason tvRequestGroup gives. */
      if (spec.state === 'failed') {
        req = tvFailure(false);
      } else {
        var r = S.requestRow(spec.query, 'desk');
        if (r.items.length) {
          req = '<div class="rh"><h4>' + esc(t('group')) + '</h4></div>'
            + '<div class="grid">' + r.items.map(function (e, i) { return deskPoster(e, i, true); }).join('')
            + deskSeeAll(t('see_all'), null) + '</div>';
        }
      }
    }
    var body = o.requestAbove ? req + titles : titles + req;
    return '<div class="sr-win" data-skin="aurora">'
      + '<aside class="gside sr-side">'
      +   '<div class="ghb"><span class="tt">Ravilo</span></div>'
      +   '<div class="seg"><b class="on">Video</b><b>Music</b></div>'
      +   '<div class="sfield sr-sfield"><span class="sr-sic">⌕</span><span>' + esc(spec.query) + '</span></div>'
      +   '<div class="nav">'
      +     '<a>' + esc(t('nav_home')) + '</a><a>' + esc(t('nav_films')) + '</a>'
      +     '<a>' + esc(t('nav_series')) + '</a><a>' + esc(t('nav_discover')) + '</a>'
      +   '</div>'
      +   '<div class="sr-who"><span class="sr-av">' + esc(viewer.initials) + '</span>'
      +     '<div><div class="sr-nm">' + esc(viewer.name) + '</div><div class="sr-sub">' + esc(t('nav_profile')) + '</div></div></div>'
      + '</aside>'
      + '<div class="main"><div class="ghb center"><span class="tt">' + esc(t('search')) + '</span></div>'
      +   '<div class="sr-main-scroll"><div class="pad">' + body + '<div style="height:24px"></div></div></div>'
      + '</div></div>';
  }

  /* ==============================================================================================
     Canvas — annotation band and the press ladder. DARK INK on the light-gray backdrop
     (PROCESS.md's canvas rule); light text only inside the dark frames above.
     ============================================================================================ */

  function band(spec) {
    var rows = (spec.notes || []).map(function (x) {
      return '<span class="sr-note' + (x.warn ? ' warn' : '') + '">' + x.text + '</span>';
    }).join('');
    return '<div class="sr-band">'
      + '<div class="sr-band-h"><b>' + esc(spec.title) + '</b>'
      +   '<span class="sr-tag">' + esc(spec.tag) + '</span></div>'
      + '<div class="sr-band-notes">' + rows + '</div></div>';
  }

  /* The D-pad press ladder: how many Downs from the field reach the Request group, for every
     combination of groups the page can draw, under each option. No library content appears — the
     cells name GROUPS, which is what the ladder is about, so nothing here is stand-in data. */
  function pressLadder() {
    var combos = [
      { k: 'titles only (1 row)',             g: ['titles'] },
      { k: 'titles only (3 rows: “night”)',   g: ['titles', 'titles', 'titles'] },
      { k: 'genres + titles (1 row)',         g: ['genres', 'titles'] },
      { k: 'genres + titles (3 rows)',        g: ['genres', 'titles', 'titles', 'titles'] },
      { k: 'genres + people + titles (1 row)', g: ['genres', 'people', 'titles'] },
      { k: 'genres + people + titles (3 rows)', g: ['genres', 'people', 'titles', 'titles', 'titles'] },
      { k: 'request results only (“harbour”)', g: [] }
    ];
    var opts = ['a', 'b', 'c'];
    var head = '<tr><th>What the search found</th>'
      + opts.map(function (o) { return '<th>' + S.OPTIONS[o].name + '</th>'; }).join('') + '</tr>';
    var body = combos.map(function (c) {
      var cells = opts.map(function (ok) {
        var o = S.OPTIONS[ok];
        /* Every group above the Request group is one Down; the title grid contributes one Down
           per DRAWN row, which is where the cap does its work. */
        var titleRows = c.g.filter(function (g) { return g === 'titles'; }).length;
        var others = c.g.length - titleRows;
        var drawnRows = o.titleRows ? Math.min(titleRows, o.titleRows) : titleRows;
        var presses = o.requestAbove ? others + 1 : others + drawnRows + 1;
        var ok2 = presses <= 3;
        return '<td class="' + (ok2 ? 'ok' : 'bad') + '">' + presses + '</td>';
      }).join('');
      return '<tr><th class="k">' + esc(c.k) + '</th>' + cells + '</tr>';
    }).join('');
    return '<table class="sr-ladder">' + head + body + '</table>';
  }

  window.SRKit = {
    setLang: function (l) { lang = l; },
    t: t, esc: esc, band: band, pressLadder: pressLadder,
    tvScreen: tvScreen, phoneScreen: phoneScreen, deskScreen: deskScreen,
    requestSubline: subline, badge: badge
  };
})();
