/* ================================================================================================
   xt-music.js — music mode: the Kestrel Lane artist page and its Videos row, drawn three ways, one
   per FR-8 candidate, on the phone (412 dp) and the computer (1440 px). Kept in its own frame file
   (frames-music.html), because ravilo-music.css re-skins noir and midnight on the root.

     A  the concert with extras opens a small page: Play and its extras
     B  each extra sits beside its concert in the Videos row
     C  a More (⋯) on the concert's card opens a sheet (phone) or a menu (computer)

   In all three, Unplugged at the Lighthouse has no extras and plays straight from the row, as today.
   The cards are the shipped `.mu-vt` (ravilo-music.css): the title on the picture, the length in a
   chip, the kind and year under it. This round adds only what each candidate needs.
   ================================================================================================ */
(function () {
  'use strict';
  var X = window.XT, K = window.XTKit, I = K.I, esc = K.esc, M = {};
  var A = X.ARTIST, LIVE = A.concerts[0], UNPL = A.concerts[1];

  function len(m) { var h = Math.floor(m / 60), r = m % 60; return h ? h + ':' + (r < 10 ? '0' : '') + r + ':00' : r + ':00'; }

  /* the shipped concert card, with an optional second line and an optional ⋯ */
  function vt(c, o) {
    o = o || {};
    var n = c.extras.length;
    return '<div class="mu-vt xt-vt' + (o.cls ? ' ' + o.cls : '') + '" role="button" aria-label="' + esc(c.name + ', ' + X.hm(c.min) + (n && o.extrasLine ? ', ' + X.t('ed.n_extras', { n: n }) : '')) + '">'
      + '<div class="im" style="' + K.art(c.pic) + '">' + esc(c.name) + '<span class="d">' + len(c.min) + '</span>'
      + (o.more && n ? '<span class="xt-vmore" role="button" aria-label="' + esc(X.t('xt.more_for', { title: c.name })) + '">' + I.more + '</span>' : '') + '</div>'
      + '<div class="s">Concert film · ' + c.year + '</div>'
      + (o.extrasLine && n ? '<div class="xt-vx">' + esc(X.t('ed.n_extras', { n: n })) + (o.chev ? I.chevR : '') + '</div>' : '')
      + (o.cursor ? '<span class="xtr-cursor">' + I.cursor + '</span>' : '') + '</div>';
  }
  /* an extra as a card in the row (B): smaller, its name under the picture, never on it */
  function vx(e) {
    return '<div class="xt-vxc" role="button" aria-label="' + esc(K.a11y(e)) + '"><div class="im' + (e.pic ? '' : ' none') + '" style="' + K.art(e.pic) + '">' + K.picMarks(e) + '<span class="d">' + len(e.min) + '</span></div>'
      + '<div class="t">' + esc(e.name) + '</div><div class="s">' + esc(X.kind(e.kind)) + '</div></div>';
  }

  function videosRow(cand, o) {
    o = o || {};
    var h = '';
    if (cand === 'a') h = vt(LIVE, { extrasLine: true, chev: true, cursor: o.cursor }) + vt(UNPL);
    if (cand === 'b') h = '<div class="xt-tray" role="group" aria-label="' + esc(LIVE.name) + '">' + vt(LIVE) + LIVE.extras.map(vx).join('') + '</div>' + vt(UNPL);
    if (cand === 'c') h = vt(LIVE, { more: true, extrasLine: true, cursor: o.cursor }) + vt(UNPL);
    return '<div class="mu-sec">' + esc(X.t('music.videos')) + '</div><div class="mu-track xt-track"' + (o.scroll ? ' style="transform:translateX(-' + o.scroll + 'px)"' : '') + '>' + h + '</div>';
  }

  /* the content above the Videos row that this round does not touch */
  function fold(txt) { return '<div class="xt-fold"><span class="xtr-tag">' + txt + '</span></div>'; }

  /* ---------------------------------------------------------------------------------------------- */
  /* PHONE                                                                                           */
  function pNav() {
    var h = '<nav class="xt-pnav">';
    K.MUSIC_NAV.forEach(function (it) { h += '<div class="bn' + (it[0] === 'Library' ? ' on' : '') + '"><span class="p">' + I[it[1]] + '</span><b>' + it[0] + '</b></div>'; });
    return h + '</nav>';
  }
  function pArtist(cand, o) {
    return '<div class="mu-ahead xt-ahead"><div class="bgf" style="' + K.art([A.hue, 320]) + '"></div><span class="mu-dback xt-dback-b" aria-label="Back">' + I.back + '</span>'
      + '<div class="img" style="' + K.art([A.hue, 340]) + '">KL</div><div class="mu-dt">' + esc(A.name) + '</div></div>'
      + '<div class="mu-dbody"><div class="mu-dacts"><button class="pri">' + I.play + esc(X.t('music.play_all')) + '</button><button>' + I.shuffle + 'Shuffle</button></div>'
      + fold('Albums · Top songs — unchanged, not drawn')
      + videosRow(cand, o) + '</div>';
  }
  M.phone = function (id, cand, o) {
    o = o || {};
    var body = o.page ? pPage() : pArtist(cand, o);
    var h = '<div class="xtr-frame xt-phone xt-mu" id="' + id + '">' + K.status() + '<div class="xt-pscroll">' + body + '</div>' + pNav();
    if (o.sheet) h += pSheet();
    if (o.note) h += '<div class="xtr-pin small">' + o.note + '</div>';
    return h + '</div>';
  };

  /* A — the small page: the concert's picture, Play, and its extras */
  function pPage() {
    return '<div class="xt-cpage"><div class="pic" style="' + K.art(LIVE.pic) + '"><span class="mu-dback xt-dback-b" aria-label="Back">' + I.back + '</span></div>'
      + '<div class="mu-dbody"><div class="mu-dt">' + esc(LIVE.name) + '</div>'
      + '<div class="mu-dm"><span>' + esc(A.name) + '</span><span>·</span><span>' + LIVE.year + '</span><span>·</span><span>' + X.hm(LIVE.min) + '</span></div>'
      + '<div class="mu-dacts"><button class="pri">' + I.play + esc(X.t('action.play')) + '</button></div>'
      + '<div class="mu-sec">' + esc(X.t('xt.tab')) + '</div><div class="xt-plist flush">' + LIVE.extras.map(function (e) { return K.pRow(e); }).join('') + '</div>'
      + '</div></div>';
  }

  /* C — the More sheet */
  function pSheet() {
    return '<div class="xt-scrim"></div><div class="xt-sheetp" role="dialog" aria-label="' + esc(LIVE.name) + '"><i class="grab"></i>'
      + '<div class="xt-shd"><span class="th" style="' + K.art(LIVE.pic) + '"></span><div><div class="t">' + esc(LIVE.name) + '</div><div class="s">' + esc(A.name) + ' · ' + LIVE.year + ' · ' + X.hm(LIVE.min) + '</div></div></div>'
      + '<div class="xt-srow play">' + I.play + esc(X.t('action.play')) + '</div>'
      + '<div class="xt-slab">' + esc(X.t('xt.sheet_extras')) + '</div>'
      + LIVE.extras.map(function (e) { return K.pRow(e, 'en', { cls: 'insheet' }); }).join('') + '</div>';
  }

  /* ---------------------------------------------------------------------------------------------- */
  /* COMPUTER                                                                                        */
  M.desk = function (id, cand, o) {
    o = o || {};
    var h = '<div class="xtr-frame xt-desk xt-mu" id="' + id + '">' + K.dSide(K.MUSIC_NAV, 'Library', true) + '<main class="xt-dmain">';
    if (o.page) {
      h += '<div class="xt-dcp"><div class="crumb">' + I.back + esc(A.name) + '</div><div class="top"><span class="pic" style="' + K.art(LIVE.pic) + '"></span><div>'
        + '<div class="k">Concert film · ' + LIVE.year + '</div><div class="h1">' + esc(LIVE.name) + '</div><div class="by">' + esc(A.name) + ' · ' + X.hm(LIVE.min) + '</div>'
        + '<div class="btns"><span class="bt pri">' + I.play + esc(X.t('action.play')) + '</span></div></div></div>'
        + '<div class="rh">' + esc(X.t('xt.tab')) + '</div><div class="xt-dgrid music">' + LIVE.extras.map(function (e) { return K.dCard(e); }).join('') + '</div></div>';
    } else {
      h += '<div class="xt-darh"><span class="img" style="' + K.art([A.hue, 340]) + '">KL</span><div><div class="k">Artist</div><div class="h1">' + esc(A.name) + '</div>'
        + '<div class="btns"><span class="bt pri">' + I.play + esc(X.t('music.play_all')) + '</span><span class="bt">' + I.shuffle + 'Shuffle</span></div></div></div>'
        + '<div class="xt-dpad">' + fold('Top songs · Albums — unchanged, not drawn') + videosRow(cand, o) + '</div>';
      if (o.menu) h += dMenu();
    }
    return h + '</main></div>';
  };
  function dMenu() {
    return '<div class="xt-dmenu" role="menu" aria-label="' + esc(LIVE.name) + '">'
      + '<div class="xt-srow play">' + I.play + esc(X.t('action.play')) + '<span class="mt">' + X.hm(LIVE.min) + '</span></div><div class="div"></div>'
      + '<div class="xt-slab">' + esc(X.t('xt.sheet_extras')) + '</div>'
      + LIVE.extras.map(function (e) { return '<div class="xt-srow x"><span class="th' + (e.pic ? '' : ' none') + '" style="' + K.art(e.pic) + '"></span><span class="nm">' + esc(e.name) + '<small>' + esc(X.kind(e.kind)) + ' · ' + X.mins(e.min) + '</small></span></div>'; }).join('')
      + '</div>';
  }

  window.XTMusic = M;
}());
