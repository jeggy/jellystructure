/* ================================================================================================
   primary.js — round 4. Draws each direction by building round 3's page with the kit's own
   builder (DLPhone.B, unchanged), then rearranging only the primary button and the icon row. So
   everything outside the button is round 3's page as the owner picked it, byte for byte.

   Pr.frame({ id, dir: 'a'|'b'|'c', t, w, lang, sheet })   one 915 dp phone frame
   Pr.strip(dir, rows)                                      the widths strip for one direction
   Pr.fit()                                                 after layout: the label rules below

   The label is FR-4's, split at ' · ' into the verb (.v), the code (.c) and the minutes (.m). No
   word is new; the caption under a button is fd.min_left, shipped in en, da and fo.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP, K = window.TPKit, P = window.DLPhone, T = S.t, I = K.I, Pr = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  function lang(l, f) { var o = S.LANG; S.LANG = l || 'en'; try { return f(); } finally { S.LANG = o; } }
  function isSeries(t) { return t.kind === 'series'; }

  /* fd.min_left — shipped (i18n/*.json), copied here */
  S.STR.min_left = { src: 'shipped', key: 'fd.min_left', en: '{n} min left', da: '{n} min tilbage', fo: '{n} min eftir' };
  /* the film at Play: round 2's film, not started */
  S.FILM_PLAY = Object.assign({}, S.FILM, { at: 0 });

  function mins(t) {
    if (K.progressOf(t) == null) return null;
    return isSeries(t) ? t.resume.left : t.left;
  }
  /* the label's parts: the verb, then the code (if any), then the minutes (if any) */
  function parts(t) {
    var a = K.primaryLabel(t).split(' · '), m = mins(t) != null ? a.pop() : null;
    return { v: a[0], c: a.slice(1).join(' · '), m: m };
  }
  function labelHtml(dir, p) {
    var c = p.c ? '<span class="c">' + (dir === 'c' ? '' : ' · ') + esc(p.c) + '</span>' : '';
    var m = p.m ? '<span class="m">' + (dir === 'c' && !p.c ? '' : ' · ') + esc(p.m) + '</span>' : '';
    if (dir === 'c' && (c || m)) return '<span class="lb"><span class="v">' + esc(p.v) + '</span><span class="l2">' + c + m + '</span></span>';
    return '<span class="lb"><span class="v">' + esc(p.v) + '</span>' + c + m + '</span>';
  }

  /* B's icon buttons: the icon row's items without their words, each with its spoken name */
  function ib(icon, name, cls) { return '<div class="pr-ib' + (cls ? ' ' + cls : '') + '" role="button" aria-label="' + esc(name) + '">' + icon + '</div>'; }
  function bLine(spec, t, p) {
    var h = '<div class="pr-line">__PRI__' + ib(t.inList ? I.check : I.plus, T(t.inList ? 'in_list' : 'my_list'));
    if (spec.dl && !isSeries(t)) h += ib(I.dl, T('dl'));
    h += ib(I.more, T('more')) + '</div>';
    if (p.m) h += '<div class="pr-cap">' + esc(T('min_left', { n: mins(t) })) + '</div>';
    return h;
  }

  /* rebuild the primary and its row inside a frame's HTML string */
  function rework(html, dir, spec, t) {
    var p = parts(t), pg = K.progressOf(t);
    var pri = '<div class="ph-pri" role="button" aria-label="' + esc(K.primaryLabel(t)) + '">' + (t.finished ? I.restart : I.play) + labelHtml(dir, p)
      + (pg != null ? '<span class="pg"><span class="pgt"></span><i style="width:' + pg + '%"></i></span>' : '') + '</div>';
    var from = html.indexOf('<div class="ph-pri"'), irow = html.indexOf('<div class="ph-irow">', from);
    /* find the icon row's own close by counting its divs */
    var end, depth = 0, i = irow;
    for (;;) {
      var o = html.indexOf('<div', i), c = html.indexOf('</div>', i);
      if (o !== -1 && o < c) { depth++; i = o + 4; } else { depth--; i = c + 6; if (depth === 0) break; }
    }
    end = i;
    var row = html.slice(irow, end), mid;
    if (dir === 'b') mid = bLine(spec, t, p).replace('__PRI__', pri);
    else mid = pri + (dir === 'a' && p.m ? '<div class="pr-cap" hidden>' + esc(T('min_left', { n: mins(t) })) + '</div>' : '') + row;
    return html.slice(0, from) + mid + html.slice(end);
  }

  function sheet(t) {
    var rows = [[I.trailer, T('trailer'), 'new']];
    if (!isSeries(t)) rows.push([I.eye, T('mark_watched')]);
    if (t.inCW) rows.push([I.hide, T('cw_remove')]);
    var h = '<div class="pr-dim"></div><div class="pr-sheet" role="menu"><div class="hd"></div>';
    rows.forEach(function (r) { h += '<div class="rw' + (r[2] ? ' ' + r[2] : '') + '" role="menuitem">' + r[0] + '<span>' + esc(r[1]) + '</span></div>'; });
    return h + '</div>';
  }

  Pr.frame = function (spec) {
    return lang(spec.lang, function () {
      var h = P.B({ id: spec.id, t: spec.t, tab: spec.tab || K.tabList(spec.t)[0], dl: spec.dl !== false, w: spec.w });
      if (!spec.dir) return h;
      h = h.replace('class="ph-frame"', 'class="ph-frame dir-' + spec.dir + '" data-w="' + (spec.w || 412) + '"');
      h = rework(h, spec.dir, { dl: spec.dl !== false }, spec.t);
      if (spec.sheet) h = h.replace(/<\/div>$/, sheet(spec.t) + '</div>');
      return h;
    });
  };

  /* the widths strip: the button and its row alone, per width and language */
  Pr.strip = function (dir, id, title, sub, rows) {
    var h = '<div class="cv-strip pr-strip" id="' + id + '"><h2>' + esc(title) + '</h2><p class="cv-sub">' + esc(sub) + '</p>';
    rows.forEach(function (r) {
      var body = lang(r.lang, function () { return rework(P.buttons({ dl: r.dl }, r.t), dir, { dl: r.dl }, r.t); });
      h += '<div class="cv-row"><div class="cv-lab"><b>' + esc(r.label) + '</b><span class="m">' + r.w + ' dp · ' + r.lang + '</span><span class="fit"></span></div>'
        + '<div class="cv-ph dir-' + dir + '" data-w="' + r.w + '" style="width:' + r.w + 'px"><div class="ph-body">' + body + '</div></div></div>';
    });
    return h + '</div>';
  };

  /* after layout. A: a label wider than 248 dp, or one that does not fit, drops its minutes to the caption.
     Every direction: record the button's width and whether its label fits, for the strip and REPORT */
  var A_CAP = 248;
  Pr.fit = function () {
    document.querySelectorAll('.dir-a .ph-pri').forEach(function (b) {
      if (b.querySelector('.m') && (b.getBoundingClientRect().width > A_CAP + 0.5 || b.scrollWidth > b.clientWidth + 0.5)) {
        b.classList.add('tight');
        var cap = b.parentNode.querySelector('.pr-cap'); if (cap) cap.hidden = false;
      }
    });
    document.querySelectorAll('.dir-c .ph-pri').forEach(function (b) { if (b.querySelector('.l2')) b.classList.add('two'); });
    /* B: a label that does not fit beside the icons takes C's two lines — the verb over the code */
    document.querySelectorAll('.dir-b .ph-pri').forEach(function (b) {
      var lb = b.querySelector('.lb'), c = lb.querySelector('.c');
      if (!c || lb.scrollWidth <= lb.clientWidth + 0.5) return;
      var l2 = document.createElement('span'); l2.className = 'l2'; l2.textContent = c.textContent.replace(/^ · /, '');
      c.replaceWith(l2); b.classList.add('two');
    });
    var out = [];
    document.querySelectorAll('.dir-a, .dir-b, .dir-c').forEach(function (fr) {
      var b = fr.querySelector('.ph-pri'), lb = b && b.querySelector('.lb');
      if (!b) return;
      var bw = b.getBoundingClientRect().width, over = false;
      [lb].concat([].slice.call(b.querySelectorAll('.l2'))).forEach(function (x) { if (x && x.scrollWidth > x.clientWidth + 0.5) over = true; });
      /* the label's own width against the room inside the button */
      var cs = getComputedStyle(b), room = bw - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight) - 29;
      if (lb && lb.getBoundingClientRect().width > room + 0.5) over = true;
      var lab = fr.parentNode.querySelector('.cv-lab .fit');
      if (lab && fr.classList.contains('cv-ph')) {
        lab.className = 'fit ' + (over ? 'bad' : 'ok');
        lab.textContent = (over ? 'does not fit · ' : 'button ') + Math.round(bw) + ' dp' + (b.classList.contains('tight') ? ' · minutes under it' : '');
      }
      out.push({ id: fr.id || (fr.parentNode.querySelector('.cv-lab b') || {}).textContent, w: fr.getAttribute('data-w'), button: Math.round(bw), over: over, tight: b.classList.contains('tight') });
    });
    window.PR_FIT = out;
    /* each strip states, from the DOM, the smallest text and the smallest target its direction draws */
    ['a', 'b', 'c'].forEach(function (d) {
      var fs = 99, tw = 999, th = 999, all = document.querySelectorAll('.dir-' + d);
      all.forEach(function (fr) {
        fr.querySelectorAll('.ph-pri, .ph-irow, .pr-line, .pr-cap, .pr-sheet').forEach(function (z) {
          [z].concat([].slice.call(z.querySelectorAll('*'))).forEach(function (e) {
            if (e.namespaceURI !== 'http://www.w3.org/1999/xhtml' || !e.childNodes.length) return;
            var txt = [].some.call(e.childNodes, function (n) { return n.nodeType === 3 && n.textContent.trim(); });
            if (txt) fs = Math.min(fs, parseFloat(getComputedStyle(e).fontSize));
            if (e.getAttribute('role') === 'button' || e.getAttribute('role') === 'menuitem') {
              var r = e.getBoundingClientRect(); if (r.width * r.height < tw * th) { tw = r.width; th = r.height; }
            }
          });
        });
      });
      var sub = document.querySelector('[id$="-' + d + '-widths"] .cv-sub');
      if (sub) sub.insertAdjacentHTML('afterend', '<p class="cv-sub"><b>Measured from the DOM, every ' + d.toUpperCase() + ' frame and row:</b> smallest text ' + fs + ' sp · smallest target ' + Math.round(tw) + ' × ' + Math.round(th) + ' dp.</p>');
    });
  };

  window.Pr = Pr;
})();
