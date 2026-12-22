/* ================================================================================================
   tp-phone.js — the phone frames (21–24), 412 × 915 dp, from tp-data.js. It borrows the TV kit's
   rules (window.TPKit: the button label, the tab list, the season line's rules, the card's lines) so
   the phone and the TV cannot disagree about what a page says; only the layout is the phone's.

   P.frame(spec)
       t        TP.SERIES | TP.FILM
       tab      the open tab
       stick    true: the page has scrolled until the tab row sits under the top bar (it sticks there)
       tabScroll how far the tab row itself has scrolled sideways, in px
       sheet    'season' | 'more' | null
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP, K = window.TPKit, T = S.t, I = K.I, P = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  function isSeries(t) { return t.kind === 'series'; }

  function statusbar() {
    return '<div class="ph-sb"><span>' + S.CLOCK + '</span><span class="ic"><i class="sig"></i><i class="bat"></i></span></div>';
  }
  function appbar(solid) {
    return '<div class="ph-app' + (solid ? ' solid' : '') + '"><img class="mark" src="../../ravilo/assets/brand/ravilo-mark.svg" alt=""><span class="wm">Ravilo</span></div>';
  }
  function logo(t) {
    if (!t.logo) return '<h1 class="ph-name">' + esc(t.name) + '</h1>';
    return '<h1 class="ph-logo ' + t.logo.kind + '" role="img" aria-label="' + esc(t.name) + '"><i>' + esc(t.logo.parts[0]) + '</i><b>' + esc(t.logo.parts[1]) + '</b></h1>';
  }
  function meta(t) {
    var p = [];
    if (t.year) p.push('<span class="pc">' + t.year + '</span>');
    if (t.age) p.push('<span class="pc"><span class="ph-age">' + esc(t.age) + '</span></span>');
    if (t.imdb) p.push('<span class="pc"><span class="ph-imdb"><b>IMDb</b>' + esc(t.imdb.toFixed(1)) + '</span></span>');
    p.push('<span class="pc">' + esc(isSeries(t) ? T('n_seasons', { n: t.seasons.length }) : K.runtime(t)) + '</span>');
    if (t.quality) p.push('<span class="pc"><span class="ph-age">' + esc(t.quality) + '</span></span>');
    return '<div class="ph-meta">' + p.join('<span class="sep">·</span>') + '</div>';
  }
  /* the lean: the primary full width; My List · Trailer · More beneath it, each an icon over its word */
  function buttons(t) {
    var pg = K.progressOf(t);
    var h = '<div class="ph-pri" role="button">' + I.play + '<span>' + esc(K.primaryLabel(t)) + '</span>'
      + (pg != null ? '<span class="pg"><span class="pgt"></span><i style="width:' + pg + '%"></i></span>' : '') + '</div><div class="ph-irow">';
    h += '<div class="ph-ib" role="button">' + (t.inList ? I.check : I.plus) + '<span>' + esc(T(t.inList ? 'in_list' : 'my_list')) + '</span></div>';
    if (t.trailer) h += '<div class="ph-ib" role="button">' + I.trailer + '<span>' + esc(T('trailer')) + '</span></div>';
    if (K.moreItems(t).length) h += '<div class="ph-ib" role="button">' + I.more + '<span>' + esc(T('more')) + '</span></div>';
    return h + '</div>';
  }
  function tabs(spec, t) {
    var list = K.tabList(t), cur = spec.tab || list[0];
    var h = '<div class="ph-tabs" role="tablist"><div class="in" style="transform:translateX(' + (-(spec.tabScroll || 0)) + 'px)">';
    list.forEach(function (k) { h += '<div class="ph-tab' + (k === cur ? ' cur' : '') + '" role="tab">' + esc(T(K.TAB_WORD[k])) + '</div>'; });
    return h + '</div></div>';
  }
  /* ---- Episodes: the season line, then today's phone rail (320 dp cards, the toggle under each) -- */
  function seasonLine(t) {
    var s = K.shownSeason(t), h = '<div class="ph-sline">';
    if (t.seasons.length > 1) h += '<div class="ph-pill" role="button" aria-haspopup="listbox"><span>' + esc(T('season_n', { n: s })) + '</span>' + I.chevD + '</div>';
    h += '<span class="cnt">' + esc(K.seasonWatched(t, s)) + '</span><span class="sp"></span>';
    if (K.hasShuffle(t)) h += '<div class="ph-pill shuf" role="button">' + I.shuffle + '<span>' + esc(T('shuffle')) + '</span></div>';
    return h + '</div>';
  }
  function card(t, s, e) {
    var w = e.pct >= 100, h = '<div class="ph-col"><div class="ph-ep' + (w ? ' seen' : '') + '"><div class="st" style="background:' + K.stillBg(t, s, e) + '"><span class="num">' + e.n + '</span><span class="rt">' + esc(T('min', { n: e.mins })) + '</span>';
    if (K.isUpNext(t, s, e)) h += '<span class="rib">' + esc(T('up_next')) + '</span>';
    if (w) h += '<span class="wk">' + I.check + '</span>';
    if (e.pct > 0 && e.pct < 100) h += '<span class="pg"><i style="width:' + e.pct + '%"></i></span>';
    h += '</div><div class="tx"><div class="et">' + esc(K.cardTitle(t, s, e)) + '</div><div class="em">' + esc(K.cardSub(t, e)) + '</div><div class="eo">' + esc(e.desc) + '</div></div></div>';
    return h + '<div class="ph-tog' + (w ? ' on' : '') + '" role="switch" aria-checked="' + w + '">' + (w ? I.check : I.ring) + '<span>' + esc(T(w ? 'watched' : 'mark_watched')) + '</span></div></div>';
  }
  function rail(t, shift) {
    var s = K.shownSeason(t), h = '<div class="ph-rail" style="transform:translateX(' + (-(shift || 0) * 336) + 'px)">';
    K.railItems(t).forEach(function (it) { if (it.e) h += card(t, s, it.e); });
    return h + '</div>';
  }
  /* ---- Details: one column, About under the rest (the phone's About is one column today) ------- */
  function details(t) {
    var h = '<div class="ph-det">';
    if (t.genres.length) { h += '<div class="dl">' + esc(T('genres')) + '</div><div class="chips">'; t.genres.forEach(function (g) { h += '<span class="chip" role="link">' + esc(g) + '</span>'; }); h += '</div>'; }
    function lg(list) { return list.map(function (l) { return '<span class="lg"><span class="fi fi-' + l.cc + ' fl"></span>' + esc(l.label) + (l.sdh ? '<span class="ph-age sm">' + esc(T('sdh')) + '</span>' : '') + '</span>'; }).join(''); }
    if (t.audio) h += '<div class="dl">' + esc(T('audio')) + '</div><div class="lgs">' + lg(S.AUDIO) + '</div>';
    if (t.subs) h += '<div class="dl">' + esc(T('subtitles')) + '</div><div class="lgs">' + lg(S.SUBS) + '</div>';
    if (isSeries(t) && !t.finished && !t.newestFirst) h += '<div class="cnt2">' + esc(T('ep_watched', { watched: t.watched, total: t.total })) + '</div>';
    if (t.about.length) {
      h += '<h3 class="ph-h3">' + esc(T('about')) + '</h3><div class="about">';
      t.about.forEach(function (a) { h += '<div class="ar"><span class="al">' + esc(T(a[0])) + '</span><span class="av">' + esc(S.val(a[1])) + '</span></div>'; });
      h += '</div>';
    }
    return h + '</div>';
  }
  function related() {
    var h = '<div class="ph-posters">';
    S.RELATED.forEach(function (n) { h += '<div class="ph-poster" role="link"><span class="pp" style="background:' + S.grad(n) + '"></span><span class="pt">' + esc(n) + '</span></div>'; });
    return h + '</div>';
  }
  function body(spec, t) {
    var cur = spec.tab || K.tabList(t)[0];
    if (cur === 'eps') return seasonLine(t) + rail(t, spec.shift);
    if (cur === 'details') return details(t);
    return related();
  }
  /* ---- sheets: today's phone bottom sheet ------------------------------------------------------- */
  function sheet(spec, t) {
    if (!spec.sheet) return '';
    var h = '<div class="ph-scrim"></div><div class="ph-sheet" role="' + (spec.sheet === 'season' ? 'listbox' : 'menu') + '"><div class="grab"></div>';
    if (spec.sheet === 'season') {
      var s = K.shownSeason(t);
      t.seasons.forEach(function (_, i) {
        var k = i + 1, on = k === s;
        h += '<div class="ph-row' + (on ? ' sel' : '') + '" role="option"' + (on ? ' aria-selected="true"' : '') + '><span>' + esc(T('season_n', { n: k })) + '</span><span class="ph-sub">' + esc(K.seasonWatched(t, k)) + '</span><span class="ph-ck">' + (on ? I.check : '') + '</span></div>';
      });
    } else {
      K.moreItems(t).forEach(function (it) { h += '<div class="ph-row" role="menuitem"><span>' + esc(it[2]) + '</span></div>'; });
    }
    return h + '</div>';
  }

  P.frame = function (spec) {
    var t = spec.t;
    var h = '<div class="ph-frame" id="' + spec.id + '" data-skin="aurora"' + (spec.stick ? ' data-stick="1"' : '') + '>';
    h += '<div class="ph-page"><div class="ph-hero"><div class="ph-pic pic-' + t.pic + '"></div><div class="ph-scrimh"></div></div>'
      + '<div class="ph-body">' + logo(t) + meta(t) + (t.synopsis ? '<p class="ph-syn">' + esc(t.synopsis) + '</p>' : '') + buttons(t) + '</div>'
      + tabs(spec, t) + '<div class="ph-tbody">' + body(spec, t) + '</div></div>';
    h += statusbar() + appbar(spec.stick) + sheet(spec, t);
    return h + '</div>';
  };

  P.FRAMES = [
    { id: 'phone-21-series-opened', t: S.SERIES, tab: 'eps' },
    { id: 'phone-22-tabs-scrolled-details', t: S.SERIES, tab: 'details', stick: true, tabScroll: 96 },
    { id: 'phone-23-season-list-open', t: S.SERIES, tab: 'eps', stick: true, sheet: 'season' },
    { id: 'phone-24a-film-opened', t: S.FILM, tab: 'related' },
    { id: 'phone-24b-film-more-sheet', t: S.FILM, tab: 'related', sheet: 'more' }
  ];
  window.TPPhone = P;
})();
