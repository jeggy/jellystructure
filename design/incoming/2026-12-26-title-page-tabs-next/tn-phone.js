/* ================================================================================================
   tn-phone.js — round 5's phone frames, 412 × 915 dp (360 where named). The page is round 4's B as
   promoted (Pr.frame with dir 'b': Play, then My List and More as 52 dp icon buttons, the minutes
   under the line), built by the restored kit unchanged; this file then edits the built frame:

   · the flags line under the meta line (§2), from the TV kit's own K.flagStrip, so the phone and the
     TV cannot disagree about which flags show or what +N says
   · the open tab's body: Details in one column, More Like This as a 3-across poster grid, Cast & Crew
     as a list (§4), and Episodes as P1's vertical list or P2's row (§6)
   · the swipe (§6) and the tap's move (§5): two tab bodies side by side, the bar between two tabs

   PF.frame(spec)
       t, tab, w          the title, the open tab, the width (412)
       flags              'line' (drawn) | 'end' (the comparison) | 'none'
       eps                'p1' (the list) | 'p2' (today's row, the default)
       stick              the page scrolled until the tab row sits under the top bar
       scroll             dp the page has scrolled further than that
       drag               { from, to, p }  a finger part-way between two tabs (p: 0…1 of the width)
       anim               { from, to, p }  a tap's move, the TV's formula at the phone's 48 dp
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP, K = window.TPKit, P = window.DLPhone, Pr = window.Pr, T = S.t, I = K.I, PF = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  function isSeries(t) { return t.kind === 'series'; }
  PF.SLIDE = 48;   /* dp the incoming tab travels on the phone */

  /* ---- Details, one column (FR-18 item 5) ------------------------------------------------------ */
  function details(t) {
    var h = '<div class="ph-det">';
    if (t.synCut) h += '<p class="tn-pfull">' + esc(t.synopsis) + '</p>';
    if (t.genres.length) { h += '<div class="dl">' + esc(T('genres')) + '</div><div class="chips">'; t.genres.forEach(function (g) { h += '<span class="chip" role="link">' + esc(g) + '</span>'; }); h += '</div>'; }
    function lg(list) { return list.map(function (l) { return '<span class="lg">' + (l.cc ? '<span class="fi fi-' + l.cc + ' fl"></span>' : '<span class="fl tn-noflag"></span>') + esc(l.name || l.label) + (l.sdh ? '<span class="ph-age sm">' + esc(T('sdh')) + '</span>' : '') + '</span>'; }).join(''); }
    if (K.audioOf(t).length) h += '<div class="dl">' + esc(T('audio')) + '</div><div class="lgs">' + lg(K.audioOf(t)) + '</div>';
    if (K.subsOf(t).length) h += '<div class="dl">' + esc(T('subtitles')) + '</div><div class="lgs">' + lg(K.subsOf(t)) + '</div>';
    if (isSeries(t) && !t.finished && !t.newestFirst) h += '<div class="cnt2">' + esc(T('ep_watched', { watched: t.watched, total: t.total })) + '</div>';
    if (t.about.length) {
      h += '<h3 class="ph-h3">' + esc(T('about')) + '</h3><div class="about">';
      t.about.forEach(function (a) { h += '<div class="ar"><span class="al">' + esc(T(a[0])) + '</span><span class="av">' + esc(S.val(a[1])) + '</span></div>'; });
      h += '</div>';
    }
    return h + '</div>';
  }
  /* ---- More Like This: posters three across, inline-blocks --------------------------------------- */
  function posters() {
    var h = '<div class="tn-pgrid">';
    S.RELATED.forEach(function (n) { h += '<div class="tn-pp" role="link"><span class="pp" style="background:' + S.grad(n) + '"></span><span class="pt">' + esc(n) + '</span></div>'; });
    return h + '</div>';
  }
  /* ---- Cast & Crew: a list — the face, the name, the role; a row is the 64 dp target ------------- */
  function castList(t) {
    var h = '<div class="tn-clist">';
    t.cast.forEach(function (p) {
      h += '<div class="tn-cr" role="link"><span class="av" style="background:' + S.grad(p.n) + '">' + esc(S.initials(p.n)) + '</span><span class="tx"><span class="cn">' + esc(p.n) + '</span><span class="cr">' + esc(p.r) + '</span></span>' + I.chevR + '</div>';
    });
    return h + '</div>';
  }
  /* ---- P1: the episodes as a vertical list ------------------------------------------------------- */
  function epControl(s, e) {
    var d = S.dlOf(s, e), code = S.code(s, e.n);
    if (d.st === 'done') return '<div class="ph-edl done" role="button" aria-label="' + esc(T('dl_done')) + ' · ' + code + '">' + I.dlDone + '</div>';
    if (d.st === 'running') return '<div class="ph-edl run" role="button" aria-label="' + esc(code) + ' · ' + d.pct + '%"><i style="width:' + d.pct + '%"></i><span>' + esc(T('pct', { n: d.pct })) + '</span></div>';
    return '<div class="ph-edl" role="button" aria-label="' + esc(T('dl_ep_a11y', { code: code })) + '">' + I.dl + '</div>';
  }
  function epRow(t, s, e) {
    var w = e.pct >= 100, d = S.dlOf(s, e), up = K.isUpNext(t, s, e);
    var h = '<div class="tn-er' + (w ? ' seen' : '') + (up ? ' up' : '') + '"><div class="top" role="button"><div class="st" style="background:' + K.stillBg(t, s, e) + '"><span class="pic-ep"></span>';
    if (up) h += '<span class="rib">' + esc(T('up_next')) + '</span>';
    if (d.st === 'done') h += '<span class="ph-dlm' + (up ? ' up' : '') + '" role="img" aria-label="' + esc(T('dl_done')) + '">' + I.dlDone + '</span>';
    if (w) h += '<span class="wk">' + I.check + '</span>';
    if (e.pct > 0 && e.pct < 100) h += '<span class="pg"><i style="width:' + e.pct + '%"></i></span>';
    h += '</div><div class="tx"><div class="et">' + esc(K.cardTitle(t, s, e)) + '</div><div class="em">' + esc(T('min', { n: e.mins }) + ' · ' + S.aboutDate(e.air)) + '</div></div></div>'
      + '<div class="eo">' + esc(e.desc) + '</div>';
    var tog = '<div class="ph-tog' + (w ? ' on' : '') + '" role="switch" aria-checked="' + w + '">' + (w ? I.check : I.ring) + '<span>' + esc(T(w ? 'watched' : 'mark_watched')) + '</span></div>';
    return h + '<div class="ph-line tn-eline">' + tog + epControl(s, e) + '</div></div>';
  }
  function comingRow(t) {
    var n = t.next;
    return '<div class="tn-er coming" role="note"><div class="top"><div class="st"><span>' + esc(T('coming', { date: S.dayMonth(n.date) })) + '</span></div>'
      + '<div class="tx"><div class="et">' + esc(S.code(n.season, n.ep) + ' · ' + n.title) + '</div><div class="em">' + esc(T('coming', { date: S.dayMonth(n.date) })) + '</div></div></div></div>';
  }
  function epList(t) {
    var s = K.shownSeason(t), h = P.seasonLine({ dl: true }, t, 'icons') + '<div class="tn-elist">';
    K.railItems(t).forEach(function (it) { h += it.coming ? comingRow(t) : epRow(t, s, it.e); });
    return h + '</div>';
  }
  function bodyOf(spec, t, tab) {
    if (tab === 'eps') return spec.eps === 'p1' ? epList(t) : null;     /* null: keep the kit's row */
    if (tab === 'details') return details(t);
    if (tab === 'cast') return castList(t);
    return posters();
  }

  PF.frame = function (spec) {
    var t = spec.t, tab = spec.drag ? spec.drag.from : spec.anim ? spec.anim.to : (spec.tab || K.tabList(t)[0]);
    var html = Pr.frame({ id: spec.id, dir: 'b', t: t, tab: tab, w: spec.w, lang: spec.lang });
    var box = document.createElement('div'); box.innerHTML = html;
    var fr = box.firstChild;
    if (spec.w) fr.setAttribute('data-w', spec.w);
    /* §2 the flags */
    var fl = spec.flags || 'line', meta = fr.querySelector('.ph-meta');
    if (fl === 'line' && K.hasFlags(t)) meta.insertAdjacentHTML('afterend', '<div class="tn-pfline">' + K.flagStrip(t, 'ph') + '</div>');
    if (fl === 'end' && K.hasFlags(t)) meta.insertAdjacentHTML('beforeend', '<span class="sep">·</span><span class="pc">' + K.flagStrip(t, 'ph in-meta') + '</span>');
    /* the open tab's body */
    var tb = fr.querySelector('.ph-tbody'), mv = spec.drag || spec.anim;
    if (!mv) {
      var b = bodyOf(spec, t, tab); if (b != null) tb.innerHTML = b;
    } else {
      var list = K.tabList(t), dir = list.indexOf(mv.to) > list.indexOf(mv.from) ? 1 : -1, W = spec.w || 412, a, c, bar;
      if (spec.drag) {   /* the content follows the finger, 1 : 1, no fade */
        a = { x: -dir * W * mv.p, o: 1 }; c = { x: dir * W * (1 - mv.p), o: 1 }; bar = mv.p;
      } else {
        var m = K.motion(mv.p, dir), k = PF.SLIDE / S.SLIDE;
        a = { x: m.outX * k, o: m.outO }; c = { x: m.inX * k, o: m.inO }; bar = m.bar;
      }
      tb.innerHTML = '<div class="tn-panes">' + (a.o > 0.005 ? '<div class="tn-pane out" style="transform:translateX(' + a.x.toFixed(1) + 'px);opacity:' + a.o.toFixed(2) + '">' + bodyOf(spec, t, mv.from) + '</div>' : '')
        + '<div class="tn-pane in" style="transform:translateX(' + c.x.toFixed(1) + 'px);opacity:' + c.o.toFixed(2) + '">' + bodyOf(spec, t, mv.to) + '</div></div>';
      fr.setAttribute('data-bar', mv.from + ',' + mv.to + ',' + bar.toFixed(3));
    }
    /* the tab words carry their key, for the bar and the row's scroll */
    var keys = K.tabList(t);
    [].forEach.call(fr.querySelectorAll('.ph-tab'), function (el, i) { el.setAttribute('data-tab', keys[i]); });
    if (spec.stick) { fr.setAttribute('data-stick', '1'); fr.querySelector('.ph-app').classList.add('solid'); }
    if (spec.scroll) fr.setAttribute('data-scroll', spec.scroll);
    if (spec.finger) fr.insertAdjacentHTML('beforeend', '<span class="tn-finger" style="left:' + spec.finger[0] + 'px;top:' + spec.finger[1] + 'px"><i></i>' + (spec.finger[2] ? '<b style="width:' + spec.finger[2] + 'px"></b>' : '') + '</span>');
    return fr.outerHTML;
  };

  /* after layout: the stuck row, the page's scroll, the tab row's own scroll, the travelling bar */
  PF.layout = function (root) {
    (root || document).querySelectorAll('.ph-frame').forEach(function (fr) {
      var pg = fr.querySelector('.ph-page'), tabs = fr.querySelector('.ph-tabs');
      if (!pg || !tabs) return;
      var y = 0;
      if (fr.hasAttribute('data-stick')) y = 94 - tabs.offsetTop;
      var sc = +(fr.getAttribute('data-scroll') || 0);
      y -= sc;
      if (y) pg.style.transform = 'translateY(' + y + 'px)';
      /* stuck: the tab row stays under the top bar while the page scrolls on under it */
      if (sc && fr.hasAttribute('data-stick')) { tabs.style.transform = 'translateY(' + sc + 'px)'; tabs.style.zIndex = 20; }
      /* the row: keep the open tab (or the one the bar travels to) whole on screen */
      var W = fr.offsetWidth, inr = tabs.querySelector('.in'), barTo = (fr.getAttribute('data-bar') || '').split(',')[1];
      var target = barTo ? tabs.querySelector('[data-tab="' + barTo + '"]') : tabs.querySelector('.ph-tab.cur');
      if (target) { var over = target.offsetLeft + target.offsetWidth + 6 - W; if (over > 0) inr.style.transform = 'translateX(' + (-over) + 'px)'; }
      if (fr.hasAttribute('data-bar')) {
        var a = fr.getAttribute('data-bar').split(','), p = +a[2], A = tabs.querySelector('[data-tab="' + a[0] + '"]'), B = tabs.querySelector('[data-tab="' + a[1] + '"]');
        var cur = tabs.querySelector('.ph-tab.cur'); if (cur) cur.classList.add('nobar');
        var l = A.offsetLeft + 14 + (B.offsetLeft - A.offsetLeft) * p, w = A.offsetWidth - 28 + (B.offsetWidth - A.offsetWidth) * p;
        inr.insertAdjacentHTML('beforeend', '<i class="tn-pbar" style="left:' + l.toFixed(1) + 'px;width:' + w.toFixed(1) + 'px"></i>');
      }
    });
  };

  /* P2: the two swipe zones, read from the laid-out frame and drawn over a copy of it */
  PF.zones = function (fr) {
    var rail = fr.querySelector('.ph-rail'), body = fr.querySelector('.ph-tbody'), fb = fr.getBoundingClientRect();
    if (!rail) return;
    var r = rail.getBoundingClientRect(), b = body.getBoundingClientRect();
    var top = Math.max(94 + 48, b.top - fb.top), rt = r.top - fb.top - 6, rb = r.bottom - fb.top + 8;
    var h = '<div class="tn-zone tn-zt" style="top:' + top + 'px;height:' + (rt - top) + 'px"><span>swipe changes the tab</span></div>'
      + '<div class="tn-zone tn-zr" style="top:' + rt + 'px;height:' + (rb - rt) + 'px"><span>swipe scrolls the episodes</span></div>'
      + '<div class="tn-zone tn-zt" style="top:' + rb + 'px;height:' + (915 - rb) + 'px"><span>swipe changes the tab</span></div>';
    fr.insertAdjacentHTML('beforeend', h);
  };
  window.PF = PF;
})();
