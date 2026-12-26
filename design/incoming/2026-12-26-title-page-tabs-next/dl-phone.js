/* ================================================================================================
   dl-phone.js — round 3's phone frames. Two builders, both reading round 2's tp-data.js + tp-kit.js
   (unchanged) and dl-data.js, so the drawn page and today's page cannot disagree about a title,
   a count or a word.

   B(spec)      the tabs page, round 2's tp-phone.js forked: what this round adds is the download
                item in the film's icon row, the season line's trailing controls, the downloaded
                mark on a still, and today's line under a card (toggle left, download control right).
       t        TP.SERIES | TP.FILM          w      412 | 360 (dp)
       dl       downloads allowed for the viewer
       stick    the page scrolled until the tab row sits under the top bar
       shiftPx  how far the episode rail has scrolled, in dp
   Today(spec)  today's phone page as shipped (SeriesDetailScreen.kt / MovieDetailScreen.kt), drawn
                as one tall picture: the hero is one screen tall today, so a 915 dp frame would show
                the hero alone. The first screen's end is marked beside the frame, on the canvas.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP, K = window.TPKit, T = S.t, I = K.I, P = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  function isSeries(t) { return t.kind === 'series'; }

  function statusbar() { return '<div class="ph-sb"><span>' + S.CLOCK + '</span><span class="ic"><i class="sig"></i><i class="bat"></i></span></div>'; }
  function appbar(solid) { return '<div class="ph-app' + (solid ? ' solid' : '') + '"><img class="mark" src="../../ravilo/assets/brand/ravilo-mark.svg" alt=""><span class="wm">Ravilo</span></div>'; }
  function logo(t) {
    if (!t.logo) return '<h1 class="ph-name">' + esc(t.name) + '</h1>';
    return '<h1 class="ph-logo ' + t.logo.kind + '" role="img" aria-label="' + esc(t.name) + '"><i>' + esc(t.logo.parts[0]) + '</i><b>' + esc(t.logo.parts[1]) + '</b></h1>';
  }

  /* ================================================================================================
     B — the tabs page
     ================================================================================================ */
  function meta(t) {
    var p = [];
    if (t.year) p.push('<span class="pc">' + t.year + '</span>');
    if (t.age) p.push('<span class="pc"><span class="ph-age">' + esc(t.age) + '</span></span>');
    if (t.imdb) p.push('<span class="pc"><span class="ph-imdb"><b>IMDb</b>' + esc(t.imdb.toFixed(1)) + '</span></span>');
    p.push('<span class="pc">' + esc(isSeries(t) ? T('n_seasons', { n: t.seasons.length }) : K.runtime(t)) + '</span>');
    if (t.quality) p.push('<span class="pc"><span class="ph-age">' + esc(t.quality) + '</span></span>');
    return '<div class="ph-meta">' + p.join('<span class="sep">·</span>') + '</div>';
  }
  /* the film's download item: today's five states, as an icon over its word */
  function dlItem(d) {
    var st = d.st;
    if (st === 'running') {
      var c = 2 * Math.PI * 12, on = c * d.pct / 100;
      return '<div class="ph-ib dl run" role="button" aria-label="' + esc(T('dl')) + ' · ' + d.pct + '%"><span class="ring"><svg viewBox="0 0 28 28" aria-hidden="true"><circle cx="14" cy="14" r="12" class="tr"/><circle cx="14" cy="14" r="12" class="ar" stroke-dasharray="' + on.toFixed(1) + ' ' + c.toFixed(1) + '"/></svg>'
        + '<i class="sq"></i></span><span>' + esc(T('pct', { n: d.pct })) + '</span></div>';
    }
    var g = { none: I.dl, queued: I.clock, done: I.dlDone, failed: I.warn }[st];
    var w = { none: 'dl', queued: 'dl_queued', done: 'dl_done', failed: 'dl_retry' }[st];
    return '<div class="ph-ib dl ' + st + '" role="button">' + g + '<span>' + esc(T(w)) + '</span></div>';
  }
  function dlStatus(d) {
    if (d.st === 'queued') return '<div class="ph-dlst">' + esc(T('dl_wifi')) + '</div>';
    if (d.st === 'failed') return '<div class="ph-dlst bad">' + esc(T('dl_failed')) + '</div>';
    return '';
  }
  function buttons(spec, t) {
    var pg = K.progressOf(t), d = spec.filmDl || S.FILM_DL;
    var h = '<div class="ph-pri" role="button">' + I.play + '<span>' + esc(K.primaryLabel(t)) + '</span>'
      + (pg != null ? '<span class="pg"><span class="pgt"></span><i style="width:' + pg + '%"></i></span>' : '') + '</div><div class="ph-irow">';
    h += '<div class="ph-ib" role="button">' + (t.inList ? I.check : I.plus) + '<span>' + esc(T(t.inList ? 'in_list' : 'my_list')) + '</span></div>';
    if (t.trailer) h += '<div class="ph-ib" role="button">' + I.trailer + '<span>' + esc(T('trailer')) + '</span></div>';
    /* a film's Download: fourth in the row, More stays last (it is the overflow, as on the TV) */
    if (spec.dl && !isSeries(t)) h += dlItem(d);
    if (K.moreItems(t).length) h += '<div class="ph-ib" role="button">' + I.more + '<span>' + esc(T('more')) + '</span></div>';
    return h + '</div>' + (spec.dl && !isSeries(t) ? dlStatus(d) : '');
  }
  function tabs(spec, t) {
    var list = K.tabList(t), cur = spec.tab || list[0];
    var h = '<div class="ph-tabs" role="tablist"><div class="in" style="transform:translateX(' + (-(spec.tabScroll || 0)) + 'px)">';
    list.forEach(function (k) { h += '<div class="ph-tab' + (k === cur ? ' cur' : '') + '" role="tab">' + esc(T(K.TAB_WORD[k])) + '</div>'; });
    return h + '</div></div>';
  }
  /* the season line. variant: 'icons' (drawn) | 'lean' (the brief's, one line, words) | 'two' (two lines) */
  function seasonLine(spec, t, variant) {
    var s = K.shownSeason(t), v = variant || 'icons', h = '<div class="ph-sline v-' + v + '">';
    if (t.seasons.length > 1) h += '<div class="ph-pill" role="button" aria-haspopup="listbox"><span>' + esc(T('season_n', { n: s })) + '</span>' + I.chevD + '</div>';
    h += '<span class="cnt">' + esc(K.seasonWatched(t, s)) + '</span><span class="sp"></span>';
    var dl = spec.dl, sh = K.hasShuffle(t);
    if (v === 'icons-nocount') h = h.replace(/<span class="cnt">[^<]*<\/span>/, '');
    if (v.indexOf('icons') === 0) {
      if (dl) h += '<div class="ph-icb" role="button" aria-label="' + esc(T('dl_season')) + '">' + I.dlSeason + '</div>';
      if (sh) h += '<div class="ph-icb" role="button" aria-label="' + esc(T('shuffle')) + '">' + I.shuffle + '</div>';
      return h + '</div>';
    }
    var acts = (dl ? '<div class="ph-pill act" role="button">' + I.dlSeason + '<span>' + esc(T('dl_season')) + '</span></div>' : '')
      + (sh ? '<div class="ph-pill act" role="button">' + I.shuffle + '<span>' + esc(T('shuffle')) + '</span></div>' : '');
    if (v === 'lean') return h + acts + '</div>';
    return h + '</div><div class="ph-sline2">' + acts + '</div>';
  }
  function epControl(s, e) {
    var d = S.dlOf(s, e), code = S.code(s, e.n);
    if (d.st === 'done') return '<div class="ph-edl done" role="button" aria-label="' + esc(T('dl_done')) + ' · ' + code + '">' + I.dlDone + '</div>';
    if (d.st === 'running') return '<div class="ph-edl run" role="button" aria-label="' + esc(code) + ' · ' + d.pct + '%"><i style="width:' + d.pct + '%"></i><span>' + esc(T('pct', { n: d.pct })) + '</span></div>';
    return '<div class="ph-edl" role="button" aria-label="' + esc(T('dl_ep_a11y', { code: code })) + '">' + I.dl + '</div>';
  }
  function card(spec, t, s, e) {
    var w = e.pct >= 100, d = S.dlOf(s, e), up = K.isUpNext(t, s, e);
    var h = '<div class="ph-col"><div class="ph-ep' + (w ? ' seen' : '') + '"><div class="st" style="background:' + K.stillBg(t, s, e) + '"><span class="num">' + e.n + '</span><span class="rt">' + esc(T('min', { n: e.mins })) + '</span>';
    if (up) h += '<span class="rib">' + esc(T('up_next')) + '</span>';
    if (spec.dl && d.st === 'done') h += '<span class="ph-dlm' + (up ? ' up' : '') + '" role="img" aria-label="' + esc(T('dl_done')) + '">' + I.dlDone + '</span>';
    if (w) h += '<span class="wk">' + I.check + '</span>';
    if (e.pct > 0 && e.pct < 100) h += '<span class="pg"><i style="width:' + e.pct + '%"></i></span>';
    h += '</div><div class="tx"><div class="et">' + esc(K.cardTitle(t, s, e)) + '</div><div class="em">' + esc(K.cardSub(t, e)) + '</div><div class="eo">' + esc(e.desc) + '</div></div></div>';
    var tog = '<div class="ph-tog' + (w ? ' on' : '') + '" role="switch" aria-checked="' + w + '">' + (w ? I.check : I.ring) + '<span>' + esc(T(w ? 'watched' : 'mark_watched')) + '</span></div>';
    /* downloads allowed: today's line under the card — the toggle left, the control flush right */
    if (spec.dl) return h + '<div class="ph-line">' + tog + epControl(s, e) + '</div></div>';
    return h + tog + '</div>';
  }
  function rail(spec, t) {
    var s = K.shownSeason(t), h = '<div class="ph-rail" style="transform:translateX(' + (-(spec.shiftPx || 0)) + 'px)">';
    K.railItems(t).forEach(function (it) { if (it.e) h += card(spec, t, s, it.e); });
    return h + '</div>';
  }
  function related() {
    var h = '<div class="ph-posters">';
    S.RELATED.forEach(function (n) { h += '<div class="ph-poster" role="link"><span class="pp" style="background:' + S.grad(n) + '"></span><span class="pt">' + esc(n) + '</span></div>'; });
    return h + '</div>';
  }
  function body(spec, t) {
    var cur = spec.tab || K.tabList(t)[0];
    if (cur === 'eps') return seasonLine(spec, t, spec.variant) + rail(spec, t);
    return related();
  }
  P.B = function (spec) {
    var t = spec.t, w = spec.w || 412;
    var h = '<div class="ph-frame" id="' + spec.id + '" style="width:' + w + 'px"' + (spec.stick ? ' data-stick="1"' : '') + '>';
    h += '<div class="ph-page"><div class="ph-hero"><div class="ph-pic pic-' + t.pic + '"></div><div class="ph-scrimh"></div></div>'
      + '<div class="ph-body">' + logo(t) + meta(t) + (t.synopsis ? '<p class="ph-syn">' + esc(t.synopsis) + '</p>' : '') + buttons(spec, t) + '</div>'
      + tabs(spec, t) + '<div class="ph-tbody">' + body(spec, t) + '</div></div>';
    return h + statusbar() + appbar(spec.stick) + '</div>';
  };
  P.seasonLine = seasonLine;
  P.dlItem = dlItem; P.dlStatus = dlStatus; P.buttons = buttons;

  /* ================================================================================================
     TODAY — the phone page as shipped (SeriesDetailScreen.kt, MovieDetailScreen.kt, EpisodeCard.kt,
     EpisodeDownload.kt, DownloadUi.kt). Sizes in the comments are the Kotlin's.
     ================================================================================================ */
  function tMeta(t) {
    var h = '<div class="td-meta"><span class="yr">' + t.year + '</span>';
    var c = S.CERT[t.age]; h += '<span class="td-cert"><i>' + c.region + '</i><b style="background:' + c.bg + ';color:' + c.ink + '">' + esc(t.age) + '</b></span>';
    if (t.imdb) h += '<span class="td-imdb"><b>★ IMDb</b><span>' + t.imdb.toFixed(1) + '</span></span>';
    if (!isSeries(t)) h += '<span class="yr">' + esc(T('min', { n: t.dur })) + '</span>';
    return h + '</div>';
  }
  function tGenres(t) {
    var h = '<div class="td-genres"><span class="gl">' + esc(T('genres')).toUpperCase() + '</span>';
    t.genres.forEach(function (g, i) { h += '<span class="td-gchip' + (i ? '' : ' first') + '">' + esc(g) + '</span>'; });
    return h + '</div>';
  }
  function tFlags() {
    function fl(list) { return list.map(function (l) { return '<span class="fi fi-' + l.cc + ' fl"></span>'; }).join(''); }
    return '<div class="td-flags"><span class="fl-l">' + esc(T('audio')).toUpperCase() + '</span>' + fl(S.AUDIO) + '<span class="dot">·</span><span class="fl-l">' + esc(T('subtitles')).toUpperCase() + '</span>' + fl(S.SUBS) + '</div>';
  }
  function tButtonsSeries(t) {
    var r = t.resume;
    return '<div class="td-acts"><span class="td-btn pri">' + esc(T('resume_short') + ' · ' + S.code(r.season, r.ep)) + '</span>'
      + '<span class="td-btn ghost">+ ' + esc(T('my_list')) + '</span>'
      + (t.trailer ? '<span class="td-btn ghost tr">▷ ' + esc(T('trailer')) + '</span>' : '')
      + '<span class="td-sq">⋯</span></div>';
  }
  function tDl(d) {
    var g = { none: I.dl, queued: I.clock, done: I.check, failed: I.warn }[d.st] || '';
    var w = d.st === 'running' ? T('pct', { n: d.pct }) : T({ none: 'dl', queued: 'dl_queued', done: 'dl_done', failed: 'dl_retry' }[d.st]);
    return '<span class="td-dl ' + d.st + '" data-fit="1">' + (d.st === 'running' ? '<i style="width:' + d.pct + '%"></i>' : g) + '<span>' + esc(w) + '</span></span>';
  }
  function tButtonsFilm(t) {
    /* Play takes what is left: window − 40 − Download − 44 − 20 (DownloadControlLayout.kt:33); the
       long label shows only with 36 dp to spare — fitted after layout by frames.html */
    return '<div class="td-acts film"><span class="td-btn pri" data-long="' + esc(T('resume_left', { resume: T('resume_short'), n: t.left })) + '" data-short="' + esc(T('resume_short')) + '">' + esc(T('resume_short')) + '</span>'
      + tDl(S.FILM_DL) + '<span class="td-sq">+</span>'
      + '<span class="td-btn ghost">' + esc(T('mark_watched')) + '</span><span class="td-btn ghost tr">▷ ' + esc(T('trailer')) + '</span><span class="td-sq">⋯</span></div>';
  }
  function tCard(t, s, e) {
    var w = e.pct >= 100, d = S.dlOf(s, e), up = K.isUpNext(t, s, e);
    var h = '<div class="td-col"><div class="td-ep' + (w ? ' seen' : '') + '"><div class="st" style="background:' + K.stillBg(t, s, e) + '"><span class="num">' + e.n + '</span><span class="rt">' + esc(T('min', { n: e.mins })) + '</span>';
    if (up) h += '<span class="rib">' + esc(T('up_next')) + '</span>';
    if (d.st === 'done') h += '<span class="ph-dlm' + (up ? ' up' : '') + '">' + I.dlDone + '</span>';
    if (w) h += '<span class="wk">' + I.check + '</span>';
    if (e.pct > 0 && e.pct < 100) h += '<span class="pg"><i style="width:' + e.pct + '%"></i></span>';
    h += '</div><div class="tx"><div class="et">' + esc(K.cardTitle(t, s, e)) + '</div><div class="em">' + esc(K.cardSub(t, e)) + '</div><div class="eo">' + esc(e.desc) + '</div></div></div>';
    h += '<div class="td-line"><span class="td-tog' + (w ? ' on' : '') + '">' + (w ? I.check : I.ring) + '<span>' + esc(T(w ? 'watched' : 'mark_watched')) + '</span></span>' + epControl(s, e).replace('ph-edl', 'ph-edl td') + '</div>';
    return h + '</div>';
  }
  function tSeasons(t) {
    var cur = K.shownSeason(t), h = '<div class="td-seasons">';
    t.seasons.forEach(function (eps, i) {
      var k = i + 1, w = 0; eps.forEach(function (e) { if (e.pct >= 100) w++; });
      h += '<span class="td-sp' + (k === cur ? ' sel' : '') + '"><span>' + esc(T('season_n', { n: k })) + '</span>';
      if (w === eps.length) h += '<span class="ok">' + I.check + '</span>';
      else if (w > 0) h += '<span class="wn">' + w + '/' + eps.length + '</span><i class="sl" style="width:' + Math.round(w / eps.length * 100) + '%"></i>';
      h += '</span>';
    });
    return h + '</div>';
  }
  function tCast(t) {
    var h = '<h3 class="td-h">' + esc(T('cast')) + '</h3><div class="td-cast">';
    t.cast.slice(0, 5).forEach(function (p) { h += '<div class="cm"><span class="av" style="background:' + S.grad(p.n) + '">' + esc(S.initials(p.n)) + '</span><span class="cn">' + esc(p.n) + '</span><span class="cr">' + esc(p.r) + '</span></div>'; });
    return h + '</div>';
  }
  P.Today = function (spec) {
    var t = spec.t, ser = isSeries(t), h = '<div class="td-shot" id="' + spec.id + '"><div class="ph-frame td" style="height:' + spec.h + 'px">';
    h += '<div class="td-hero"><div class="ph-pic pic-' + t.pic + '"></div><div class="td-scrim"></div><div class="td-col1">' + logo(t) + tMeta(t) + tGenres(t) + tFlags();
    if (ser) h += '<div class="td-cnt">' + esc(T('ep_watched', { watched: t.watched, total: t.total })) + '</div>';
    h += '<p class="td-syn' + (ser ? '' : ' l3') + '">' + esc(t.synopsis) + '</p><div class="td-more">' + esc(T('synopsis_more')) + '</div>';
    if (ser) {
      var r = t.resume, n = t.next;
      h += '<div class="td-kick">' + esc(S.code(r.season, r.ep) + ' · ' + r.title) + '</div>';
      if (n) h += '<div class="td-next"><i></i>' + esc(T('next_ep') + ' · ' + S.code(n.season, n.ep) + ' “' + n.title + '” · ' + S.dayMonth(n.date)) + '</div>';
      h += tButtonsSeries(t);
    } else h += tButtonsFilm(t);
    h += '</div></div>';
    if (ser) {
      var s = K.shownSeason(t), sw = 0; t.seasons[s - 1].forEach(function (e) { if (e.pct >= 100) sw++; });
      h += '<div class="td-eh"><h3>' + esc(T('episodes')) + '</h3><span>' + esc(T('eps_head_cnt', { w: sw, n: t.seasons[s - 1].length })) + '</span></div>'
        + '<div class="td-chips"><span class="td-chip">' + esc(T('dl_season')) + '</span><span class="td-chip">' + I.shuffle + '<span>' + esc(T('shuffle')) + '</span></span></div>'
        + tSeasons(t) + '<div class="td-rail">';
      t.seasons[s - 1].forEach(function (e) { h += tCard(t, s, e); });
      h += '</div>' + tCast(t);
    } else {
      h += '<h3 class="td-h">' + esc(T('about')) + '</h3><div class="td-about">';
      t.about.forEach(function (a) { h += '<div><span class="al">' + esc(T(a[0])) + '</span><span class="av">' + esc(S.val(a[1])) + '</span></div>'; });
      h += '</div>' + tCast(t) + '<h3 class="td-h">' + esc(T('related')) + '</h3>' + related();
    }
    h += statusbar() + appbar(false) + '</div>';
    /* the canvas note: where the first screen ends */
    h += '<div class="td-fold"><span>end of the first screen<br>915 dp</span></div>';
    return h + '</div>';
  };

  window.DLPhone = P;
})();
